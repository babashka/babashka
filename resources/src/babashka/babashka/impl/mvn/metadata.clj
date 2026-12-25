(ns babashka.impl.mvn.metadata
  "maven-metadata.xml: the versions of an artifact, and the timestamped
  file behind a SNAPSHOT version. Cached in the local repository under
  Aether's names, maven-metadata-<repoId>.xml, with the update policy."
  {:no-doc true}
  (:require [babashka.fs :as fs]
            [babashka.impl.mvn.coords :as coords]
            [babashka.impl.mvn.http :as http]
            [babashka.impl.mvn.tracking :as tracking]
            [babashka.impl.mvn.version :as version]
            [babashka.impl.mvn.xml :as x]
            [clojure.tools.deps.util.session :as session])
  (:import [java.security MessageDigest]))

(defn- check-tokens!
  "Throws if a version in root is .. or contains a slash, backslash, colon or control character."
  [root]
  (let [versioning (x/child root "versioning")
        snapshot (x/child versioning "snapshot")]
    (doseq [token (concat [(x/child-text root "version")
                           (x/child-text versioning "latest")
                           (x/child-text versioning "release")
                           (x/child-text snapshot "timestamp")]
                          (map x/text (some-> (x/child versioning "versions") (x/children "version")))
                          (map #(x/child-text % "value")
                               (some-> (x/child versioning "snapshotVersions") (x/children "snapshotVersion"))))]
      (when (coords/invalid-component? token)
        (throw (ex-info (str "Metadata contains an invalid version token: '" token "'") {:token token}))))))

(defn- parse-artifact-metadata [s]
  (let [root (x/parse s)
        _ (check-tokens! root)
        versioning (x/child root "versioning")]
    {:latest (x/child-text versioning "latest")
     :release (x/child-text versioning "release")
     ;; an empty <version/> element, which a local install can write, is not a version
     :versions (into [] (keep x/text) (some-> (x/child versioning "versions") (x/children "version")))}))

(defn parse-snapshot-metadata
  "The versioning of a snapshot's maven-metadata.xml: :last-updated,
  :snapshot with :timestamp and :build-number when the element is present,
  and :snapshot-versions with :classifier, :extension, :value and :updated."
  [s]
  (let [root (x/parse s)
        _ (check-tokens! root)
        versioning (x/child root "versioning")
        snapshot (x/child versioning "snapshot")]
    {:last-updated (x/child-text versioning "lastUpdated")
     :snapshot (when snapshot
                 {:timestamp (x/child-text snapshot "timestamp")
                  :build-number (some-> (x/child-text snapshot "buildNumber") parse-long)})
     :snapshot-versions (mapv (fn [sv]
                                {:classifier (x/child-text sv "classifier")
                                 :extension (x/child-text sv "extension")
                                 :value (x/child-text sv "value")
                                 :updated (x/child-text sv "updated")})
                              (some-> (x/child versioning "snapshotVersions") (x/children "snapshotVersion")))}))

(defn- local-midnight-millis []
  (-> (java.time.LocalDate/now) (.atStartOfDay (java.time.ZoneId/systemDefault)) .toInstant .toEpochMilli))

(defn- stale?
  "Returns true if the update at millis has expired under the policy.
  The :daily policy expires at local midnight. Numeric policies specify minutes."
  [millis {:keys [update]}]
  (cond
    (= :always update) true
    (= :never update) false
    (= :daily update) (> (local-midnight-millis) millis)
    :else (> (- (System/currentTimeMillis) (* 60000 (long update))) millis)))

(defn- auth-digest
  "Returns the Aether authentication digest of credentials, or \"\" if credentials is empty.
  credentials is a map with optional :username, :password, :private-key and :passphrase."
  [{:keys [username password private-key passphrase]}]
  (if (or username password private-key)
    (let [md (MessageDigest/getInstance "SHA-1")
          string (fn [^String k ^String v]
                   (when v
                     (.update md (.getBytes k "UTF-8"))
                     (.update md (.getBytes v "UTF-8"))))
          secret (fn [^String k ^String v]
                   (when v
                     (.update md (.getBytes k "UTF-8"))
                     (.update md (.getBytes v "UTF-16BE"))))]
      (string "username" username)
      (secret "password" password)
      (when private-key
        (string "privateKey.path" private-key)
        (secret "privateKey.passphrase" passphrase))
      (apply str (map #(format "%02x" (bit-and % 0xff)) (.digest md))))
    ""))

(defn- repo-key [{:keys [id url credentials proxy]}]
  (str (when proxy
         (str (auth-digest proxy) "@" (:host proxy) ":" (:port proxy) ">"))
       (auth-digest credentials) "@default-" id "-" url))

(defn- transfer-key [file repo]
  (str (fs/file-name file) "/" (repo-key repo)))

(defn- session-checks
  "Returns the atom with the update checks done in this tools.deps session."
  []
  (session/retrieve ::checks #(atom #{})))

(defn- session-key [file repo]
  (str (fs/absolutize file) "|" (repo-key repo)))

(defn- status-file [file]
  (fs/file (fs/parent file) "resolver-status.properties"))

(defn- load-properties ^java.util.Properties [text]
  (doto (java.util.Properties.)
    (.load (java.io.StringReader. (or text "")))))

(defn- last-updated
  "Returns the timestamp for key, or 1 for an unknown timestamp."
  [^java.util.Properties props key]
  (or (some-> (.getProperty props (str key ".lastUpdated")) parse-long) 1))

(defn- update-required?
  "Returns true if file requires a metadata update from repo.
  local-updated is the installed metadata's modification time in milliseconds, or 0 if absent."
  [file repo policy local-updated]
  (if (and (pos? local-updated) (not (stale? local-updated policy)))
    false
    (let [props (load-properties (tracking/read-tracking-file (status-file file)))
          data-key (str (fs/file-name file))
          error (.getProperty props (str data-key ".error"))
          exists (fs/exists? file)
          updated (cond
                    (and (nil? error) (not exists)) 0
                    (seq error) (last-updated props (transfer-key file repo))
                    :else (last-updated props data-key))]
      (cond
        (zero? updated) true
        (contains? @(session-checks) (session-key file repo)) false
        :else (or (stale? updated policy) (not exists))))))

(defn- touch!
  "Records a transfer result in resolver-status.properties.
  error is nil for success, \"\" for missing metadata, or an error message."
  [file repo error]
  (let [data-key (str (fs/file-name file))
        transfer-key (transfer-key file repo)
        now (str (System/currentTimeMillis))]
    (swap! (session-checks) conj (session-key file repo))
    (fs/create-dirs (fs/parent file))
    (tracking/update-tracking-file!
     (status-file file)
     (fn [text]
       (let [props (load-properties text)
             out (java.io.ByteArrayOutputStream.)]
         (cond
           (nil? error) (doto props
                          (.remove (str data-key ".error"))
                          (.setProperty (str data-key ".lastUpdated") now)
                          (.remove (str transfer-key ".lastUpdated")))
           (= "" error) (doto props
                          (.setProperty (str data-key ".error") "")
                          (.setProperty (str data-key ".lastUpdated") now)
                          (.remove (str transfer-key ".lastUpdated")))
           :else (doto props
                   (.setProperty (str data-key ".error") error)
                   (.remove (str data-key ".lastUpdated"))
                   (.setProperty (str transfer-key ".lastUpdated") now)))
         (.store props out "NOTE: This is a Maven Resolver internal implementation file, its format can be changed without prior notice.")
         (.toString out "ISO-8859-1"))))))

(defn- cached-text!
  "Returns metadata from repo for rel, with caching and checksum verification under policy.
  Returns cached metadata on transfer failure.
  If the repository reports missing metadata, deletes the cached copy and returns nil.
  Holds the lock of the cached copy, so no thread reads it while another writes it."
  [local-repo {:keys [id url display-url auth proxy headers] :as repo} rel policy local-updated]
  (let [file (fs/file local-repo rel (str "maven-metadata-" (coords/path-segment id) ".xml"))
        cached #(when (fs/exists? file) (slurp file))]
    #_{:clj-kondo/ignore [:locking-suspicious-lock]}
    (locking (tracking/lock-for file)
      (if (update-required? file repo policy local-updated)
        (let [[found error]
              (try [(http/download! (str url rel "/maven-metadata.xml") file
                                    {:auth auth :proxy proxy :headers headers :checksum (:checksum policy)
                                     :repo-id id :repo-url display-url :label (str rel "/maven-metadata.xml")})]
                   (catch Exception e [nil e]))]
          (cond
            error
            (do (touch! file repo (or (not-empty (ex-message error)) (.getSimpleName (class error))))
                (cached))

            (nil? found)
            (do (try (fs/delete-if-exists file)
                     ;; Aether ignores a failed delete
                     (catch Exception _ nil))
                (touch! file repo "")
                nil)

            :else
            (do (touch! file repo nil)
                (cached))))
        (cached)))))

(defn- parsed
  "Returns (parse text), or nil if text is nil or parsing fails."
  [parse text]
  (when text
    (try (parse text)
         (catch Exception _ nil))))

(defn- update-minutes [update]
  (case update
    :always 0
    :daily 1440
    :never Integer/MAX_VALUE
    update))

(def ^:private checksum-strictness {:ignore 0 :warn 1 :fail 2})

(defn- merge-policy
  "Returns the merged policy of a and b.
  If one is disabled, the other applies.
  If both are enabled, the more frequent update policy and the more lenient checksum policy apply."
  [a b]
  (cond
    (not (:enabled b)) a
    (not (:enabled a)) b
    :else {:enabled true
           :update (min-key update-minutes (:update a) (:update b))
           :checksum (min-key checksum-strictness (:checksum a) (:checksum b))}))

(defn merge-mirrored-policy
  "Returns the merged policy of a and b, two repositories behind one mirror.
  If one is disabled, the other applies.
  If both are enabled, the more frequent update policy applies.
  The checksum policy is at least as strict as the one of a.
  If the system property aether.remoteRepositoryManager.rawRepositoryChecksumPolicyDowngrade is true, b can make it more lenient."
  [a b]
  (cond-> (merge-policy a b)
    (not (Boolean/getBoolean "aether.remoteRepositoryManager.rawRepositoryChecksumPolicyDowngrade"))
    (update :checksum #(max-key checksum-strictness % (:checksum a)))))

(defn- release-or-snapshot-policy
  "Returns the merged policy of releases and snapshots.
  If both are enabled, the less frequent update policy and the stricter checksum policy apply.
  If the system property aether.remoteRepositoryManager.natureMergeWeakestUpdatePolicy is true, the more frequent update policy applies.
  If the system property aether.remoteRepositoryManager.natureMergeWeakestChecksumPolicy is true, the more lenient checksum policy applies."
  [releases snapshots]
  (let [both? (and (:enabled releases) (:enabled snapshots))]
    (cond-> (merge-policy releases snapshots)
      (and both? (not (Boolean/getBoolean "aether.remoteRepositoryManager.natureMergeWeakestUpdatePolicy")))
      (assoc :update (max-key update-minutes (:update releases) (:update snapshots)))
      (and both? (not (Boolean/getBoolean "aether.remoteRepositoryManager.natureMergeWeakestChecksumPolicy")))
      (assoc :checksum (max-key checksum-strictness (:checksum releases) (:checksum snapshots))))))

(defn- metadata-policy
  "Returns the policy of repo for metadata of nature, or nil if repo is disabled for nature.
  nature is :release, :snapshot or :release-or-snapshot."
  [{:keys [releases snapshots]} nature]
  (let [policy (case nature
                 :release releases
                 :snapshot snapshots
                 :release-or-snapshot (release-or-snapshot-policy releases snapshots))]
    (when (:enabled policy)
      policy)))

(defn versions
  "All versions of the artifact across the enabled repositories and the
  local repository's maven-metadata-local.xml, in Maven order, with :latest
  and :release from the first repository that names them.
  nature is :release-or-snapshot by default, or :release."
  ([local-repo repos artifact] (versions local-repo repos artifact :release-or-snapshot))
  ([local-repo repos artifact nature]
   (coords/validate! artifact)
   (let [rel (coords/artifact-dir artifact)
         installed (let [f (fs/file local-repo rel "maven-metadata-local.xml")]
                     (when (fs/exists? f)
                       (parsed parse-artifact-metadata (slurp f))))
         served? (fn [repo version]
                   (get-in repo [(if (coords/snapshot? version) :snapshots :releases) :enabled]))
         found (concat (keep (fn [repo]
                               (when-let [policy (metadata-policy repo nature)]
                                 (some-> (parsed parse-artifact-metadata (cached-text! local-repo repo rel policy 0))
                                         (update :versions #(filterv (partial served? repo) %)))))
                             repos)
                       (when installed [installed]))]
     {:versions (->> found
                     (mapcat :versions)
                     distinct
                     (sort version/compare-versions)
                     vec)
      :latest (some :latest found)
      :release (some :release found)})))

(defn- merge-info
  "Stores version under key when key has no entry or updated is later than
  the entry's."
  [infos key updated version repo]
  (let [info (get infos key)]
    (if (or (nil? info) (and updated (pos? (compare updated (:updated info)))))
      (assoc infos key {:updated (or updated "") :version version :repo repo})
      infos)))

(defn- snapshot-key [classifier extension]
  (str (or classifier "") ":" (or extension "")))

(defn- merge-versioning
  "Adds the entries of one metadata file to infos, keyed by classifier and
  extension, plus a generic entry from <snapshot> when the file lists no
  snapshot versions."
  [infos {:keys [last-updated snapshot snapshot-versions]} version repo]
  (let [infos (reduce (fn [infos {:keys [classifier extension value updated]}]
                        (if (seq value)
                          (merge-info infos (snapshot-key classifier extension) updated value repo)
                          infos))
                      infos
                      snapshot-versions)
        {:keys [timestamp build-number]} snapshot]
    (if (and snapshot (empty? snapshot-versions))
      (merge-info infos :snapshot last-updated
                  (if (and timestamp build-number (pos? build-number))
                    (str (subs version 0 (- (count version) (count "-SNAPSHOT"))) "-" timestamp "-" build-number)
                    version)
                  repo)
      infos)))

(defn- local-versioning
  "The versioning of the local repository's maven-metadata-local.xml for a
  snapshot version, nil without one. A build number there resets the entry
  to a local copy."
  [local-repo rel]
  (let [f (fs/file local-repo rel "maven-metadata-local.xml")]
    (when (fs/exists? f)
      (when-let [{:keys [snapshot] :as versioning} (parsed parse-snapshot-metadata (slurp f))]
        (if (some-> snapshot :build-number pos?)
          {:last-updated (:last-updated versioning) :snapshot {} :snapshot-versions []}
          versioning)))))

(defn resolve-snapshot
  "Returns the build of a -SNAPSHOT artifact with the newest metadata entry
  for its classifier and extension, across the local repository and the
  enabled repositories, as {:version v :repo r}. :repo is nil for the local
  repository. Returns the base version with :repo :none when no metadata
  names a build."
  [local-repo repos {:keys [version classifier extension] :as artifact}]
  (let [rel (coords/version-dir artifact)
        key (snapshot-key classifier extension)
        installed (fs/file local-repo rel "maven-metadata-local.xml")
        local-updated (if (fs/exists? installed) (.toMillis (fs/last-modified-time installed)) 0)
        infos (reduce (fn [infos repo]
                        (if-let [versioning (when-let [policy (metadata-policy repo :snapshot)]
                                              (parsed parse-snapshot-metadata (cached-text! local-repo repo rel policy local-updated)))]
                          (merge-versioning infos versioning version repo)
                          infos))
                      (if-let [versioning (local-versioning local-repo rel)]
                        (merge-versioning {} versioning version nil)
                        {})
                      repos)
        generic (get infos :snapshot)
        specific (get infos key)
        chosen (if (or (nil? specific)
                       (and generic
                            (pos? (compare (:updated generic) (:updated specific)))
                            (not= (:repo generic) (:repo specific))))
                 generic
                 specific)]
    (or (some-> chosen (select-keys [:version :repo]))
        {:version version :repo :none})))
