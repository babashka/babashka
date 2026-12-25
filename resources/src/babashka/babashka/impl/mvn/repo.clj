(ns babashka.impl.mvn.repo
  "Artifact resolution and local repository caching."
  {:no-doc true}
  (:require [babashka.fs :as fs]
            [babashka.impl.mvn.cipher :as cipher]
            [babashka.impl.mvn.coords :as coords]
            [babashka.impl.mvn.env :as env]
            [babashka.impl.mvn.http :as http]
            [babashka.impl.mvn.metadata :as metadata]
            [babashka.impl.mvn.settings :as settings]
            [babashka.impl.mvn.tracking :as tracking]
            [clojure.string :as str]))

(def standard-repos
  {"central" {:url "https://repo1.maven.org/maven2/"}
   "clojars" {:url "https://repo.clojars.org/"}})

(defn- policy
  ":enabled default true, :update :daily :always :never or minutes,
  :checksum :warn :fail :ignore."
  [name {:keys [enabled update checksum]
         :or {enabled true, update :daily, checksum :warn}}]
  (when-not (#{:warn :fail :ignore} checksum)
    (throw (ex-info (format "Invalid checksum policy: %s on repository: %s" checksum name)
                    {:name name :enabled enabled :update update :checksum checksum})))
  {:enabled enabled :update update :checksum checksum})

(defn- with-slash [url]
  (if (str/ends-with? url "/") url (str url "/")))

(defn- proxy-for
  "The proxy for url, its password decrypted the way a server's is."
  [settings url]
  (when-let [p (settings/proxy-for settings url)]
    (cond-> p
      (:password p) (update :password cipher/decrypt-password))))

(defn- check-http!
  "Throws for an http: :mvn/repos entry unless CLOJURE_CLI_ALLOW_HTTP_REPO is
  set."
  [[_ {:keys [url] :as config}]]
  (when (and (str/starts-with? url "http:") (nil? (env/getenv "CLOJURE_CLI_ALLOW_HTTP_REPO")))
    (throw (ex-info (str "Invalid repo url (http not supported): " url) (or config {})))))

(defn- caller-server
  "Returns the entry of servers with the id and URL of repo, or nil if none
  names both."
  [servers repo]
  (when-let [server (get servers (:id repo))]
    (when-let [url (:url server)]
      (when (= (with-slash url) (:url repo))
        server))))

(defn remote-repo
  "One repository map from a :mvn/repos entry, with the mirror, auth and
  proxy from settings applied.
  :caller-servers in settings is a map of repository id to :url, :username
  and :password, used for an id without a server in settings.xml."
  [{:keys [mirrors servers caller-servers] :as settings} [name {:keys [url snapshots releases]}]]
  (let [repo {:id name :url (with-slash url) :display-url url}
        mirror (settings/mirror-for mirrors repo)
        repo (if mirror
               {:id (:id mirror) :url (with-slash (:url mirror)) :display-url (:url mirror) :mirrored [name]}
               repo)
        from-settings (get servers (:id repo))
        {:keys [username password private-key passphrase headers]}
        (or from-settings (caller-server caller-servers repo))
        ;; only settings.xml holds encrypted passwords
        decrypt #(if from-settings (cipher/decrypt-password %) %)
        credentials (cond-> {}
                      username (assoc :username username)
                      password (assoc :password (decrypt password))
                      private-key (assoc :private-key private-key)
                      (and private-key passphrase) (assoc :passphrase (decrypt passphrase)))]
    ;; Check the repository URL after applying mirrors.
    (when (str/starts-with? (:url repo) "s3:")
      (throw (ex-info (str "S3 repository " (:id repo) " (" (:url repo) ") requires the JVM resolver."
                           " Set BABASHKA_DEPS_RESOLVER=jvm.")
                      {:repo (:id repo) :url (:url repo)})))
    (cond-> (assoc repo
                   :releases (policy name (or releases {}))
                   :snapshots (policy name (or snapshots {})))
      username (assoc :auth [username (:password credentials)])
      (seq credentials) (assoc :credentials credentials)
      (seq headers) (assoc :headers headers)
      (proxy-for settings (:url repo)) (assoc :proxy (proxy-for settings (:url repo))))))

(defn remote-repos
  "Ordered repositories: central, clojars, then the rest, then the
  repositories from active settings profiles."
  [{:strs [central clojars] :as repos} settings]
  (let [entries (concat [["central" central] ["clojars" clojars]]
                        (dissoc repos "central" "clojars")
                        (map (fn [{:keys [id url]}] [id {:url url}])
                             (settings/active-profile-repositories settings)))]
    (reduce (fn [repos repo]
              (if-let [i (first (keep-indexed #(when (= (:id %2) (:id repo)) %1) repos))]
                (let [mirrored (:mirrored (nth repos i))
                      added (remove (set mirrored) (:mirrored repo))]
                  (if (and (seq mirrored) (seq added))
                    (-> repos
                        (update-in [i :releases] metadata/merge-mirrored-policy (:releases repo))
                        (update-in [i :snapshots] metadata/merge-mirrored-policy (:snapshots repo))
                        (update-in [i :mirrored] into added))
                    repos))
                (conj repos repo)))
            []
            (into []
                  (comp (remove (fn [[_ config]] (nil? config)))
                        (map (fn [entry]
                               (check-http! entry)
                               (remote-repo settings entry))))
                  entries))))

(defn user-local-repo
  "Returns .m2/repository under the current user.home."
  []
  (str (fs/path (System/getProperty "user.home") ".m2" "repository")))

(def default-local-repo (user-local-repo))

(defn local-repo
  "Returns :mvn/local-repo, else .m2/repository under the current user.home.
  Ignores localRepository in settings.xml, as the JVM tools.deps does."
  [{:keys [mvn/local-repo]}]
  (or local-repo (user-local-repo)))

(defn- tracking-key
  "Returns <id>-<sha1 of the configured URL> for repo."
  [repo]
  (let [url (or (:display-url repo) (:url repo))
        sha1 (.digest (java.security.MessageDigest/getInstance "SHA-1") (.getBytes ^String url "UTF-8"))]
    (str (coords/path-segment (:id repo)) "-" (format "%040x" (BigInteger. 1 sha1)))))

(defn- record-remote!
  "Writes to _remote.repositories that file-name came from the repository with tracking key repo-key."
  [dir file-name repo-key]
  (let [line (str file-name ">" repo-key "=")]
    (tracking/update-tracking-file! (fs/file dir "_remote.repositories")
                           (fn [existing]
                             (cond
                               (str/includes? existing line) existing
                               (or (= "" existing) (str/ends-with? existing "\n")) (str existing line "\n")
                               :else (str existing "\n" line "\n"))))))

(defn- tracked-ids
  "The repository ids _remote.repositories lists for file-name, \"\" for a
  locally installed file. nil when the file is not listed."
  [dir file-name]
  (when-let [text (tracking/read-tracking-file (fs/file dir "_remote.repositories"))]
    (let [props (java.util.Properties.)
          prefix (str file-name ">")]
      (.load props (java.io.StringReader. text))
      (not-empty (into #{} (keep #(when (str/starts-with? % prefix) (subs % (count prefix)))) (keys props))))))

(defn- cached-available?
  "Returns true if the cached file is not listed, installed locally, or listed for one of repos.
  An entry names a repository as <id> or as <id>-<sha1 of its url>."
  [dir file-name repos]
  (let [ids (into #{} (mapcat (juxt identity #(str/replace % #"-[0-9a-f]{40}$" "")))
                  (tracked-ids dir file-name))]
    (or (empty? ids)
        (contains? ids "")
        (boolean (some #(contains? ids (coords/path-segment (:id %))) repos)))))

(defn- download!
  "Downloads the file named remote-name in the artifact's directory of repo
  to dest. Returns dest, nil when the repository does not have it."
  [repo artifact remote-name dest policy]
  (let [rel (str (coords/version-dir artifact) "/" remote-name)]
    (when (http/download! (str (:url repo) rel) dest
                          {:auth (:auth repo)
                           :proxy (:proxy repo)
                           :headers (:headers repo)
                           :checksum (get-in repo [policy :checksum])
                           :repo-id (:id repo)
                           :repo-url (:display-url repo)
                           :label rel})
      (record-remote! (str (fs/parent dest)) (str (fs/file-name dest)) (tracking-key repo))
      dest)))

(defn cached?
  "Returns true if file is the cached file of artifact in the local repository.
  Returns false if the path on disk is spelled differently, such as in another case.
  The system property aether.lrm.enhanced.verifyRealPath set to false accepts another spelling."
  [file artifact]
  (and (fs/exists? file)
       (or (not (Boolean/parseBoolean (System/getProperty "aether.lrm.enhanced.verifyRealPath" "true")))
           (str/ends-with? (fs/unixify (fs/real-path file))
                           (str "/" (coords/version-dir artifact) "/" (fs/file-name file))))))

(defn enabled-repos
  "Returns the repos enabled for policy, :releases or :snapshots."
  [repos policy]
  (filter #(get-in % [policy :enabled]) repos))

(defn- resolve-remote!
  "Returns dest, or nil if the file is unavailable.
  Uses the cached file if it is available from the repos enabled for policy.
  Downloads it from the first of those repos that has it otherwise."
  [repos artifact dest policy]
  (let [file-name (str (fs/file-name dest))
        repos (enabled-repos repos policy)]
    (if (and (cached? dest artifact)
             (cached-available? (str (fs/parent dest)) file-name repos))
      dest
      (some #(download! % artifact file-name dest policy) repos))))

(defn- copy-build!
  "Copies the build file over dest when their length or last-modified time
  differ and gives dest the build's time, as Aether's snapshot
  normalization does. Returns dest."
  [build dest]
  (let [b (fs/file build)
        d (fs/file dest)]
    (when (or (not= (.length b) (.length d))
              (not= (.lastModified b) (.lastModified d)))
      (let [tmp (http/temp-file dest)]
        (fs/copy build tmp {:replace-existing true})
        (http/move-into-place! tmp dest)
        (fs/set-last-modified-time dest (fs/last-modified-time build))))
    dest))

(defn- resolve-build!
  "Returns dest holding the timestamped build version, kept under its own
  name, cached or downloaded from repos, or nil when unavailable.
  Returns nil if none of repos is enabled for snapshots."
  [repos artifact version dest]
  (let [dir (str (fs/parent dest))
        build-name (coords/file-name (assoc artifact :version version))
        build (str (fs/file dir build-name))]
    (when (and (seq (enabled-repos repos :snapshots))
               (resolve-remote! repos artifact build :snapshots))
      (copy-build! build dest)
      (doseq [repo-key (disj (or (tracked-ids dir build-name) #{}) "")]
        (record-remote! dir (str (fs/file-name dest)) repo-key))
      dest)))

(defn- resolve-snapshot!
  "Returns dest holding the build metadata/resolve-snapshot picks, or nil
  when unavailable."
  [local-repo repos artifact dest]
  (let [{:keys [version repo]} (metadata/resolve-snapshot local-repo repos artifact)]
    (cond
      (nil? repo) (resolve-remote! [] artifact dest :snapshots)
      (= :none repo) (resolve-remote! repos artifact dest :snapshots)
      :else (resolve-build! [repo] artifact version dest))))

(defn resolve-file!
  "The artifact's file in the local repository, downloaded from the first
  repository that has it. nil when none does. A cached file from a
  repository outside repos is downloaded again. A -SNAPSHOT version follows
  the newest metadata, including the local repository's. A timestamped build
  resolves as named.
  Throws if a coordinate is not usable in a path."
  [local-repo repos {:keys [version] :as artifact}]
  (coords/validate! artifact)
  (let [dest (str (fs/path local-repo (coords/local-relative-path artifact)))]
    #_{:clj-kondo/ignore [:locking-suspicious-lock]}
    (locking (tracking/lock-for dest)
      (cond
        (str/ends-with? version "-SNAPSHOT") (resolve-snapshot! local-repo repos artifact dest)
        (coords/snapshot? version) (resolve-build! repos artifact version dest)
        :else (resolve-remote! repos artifact dest :releases)))))
