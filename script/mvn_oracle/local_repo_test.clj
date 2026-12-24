#!/usr/bin/env bb
;; babashka.impl.mvn.repo's use of cached files against maven-resolver 2.0.27's EnhancedLocalRepositoryManagerTest.
;; Run: ./bb -cp resources/src/babashka script/mvn_oracle/local_repo_test.clj
(ns local-repo-test
  (:require [babashka.fs :as fs]
            [babashka.impl.mvn.coords :as coords]
            [babashka.impl.mvn.repo :as repo]
            [clojure.string :as str]
            [clojure.test :as t :refer [deftest is testing]]
            [clojure.tools.deps.extensions :as ext]
            [clojure.tools.deps.extensions.maven]
            [clojure.tools.deps.util.session :as session]))

(def ^:private artifact {:group "g" :artifact "a" :version "1" :extension "jar"})

(defn- remote [id url & {:keys [enabled] :or {enabled true}}]
  {:id id :url url
   :releases {:enabled enabled :update :daily :checksum :warn}
   :snapshots {:enabled enabled :update :daily :checksum :warn}})

(defn- file-remote [id dir & opts]
  (fs/create-dirs dir)
  (apply remote id (str (.toURI (fs/file dir))) opts))

(defn- cache!
  "Writes g/a/1/a-1.jar to local with these _remote.repositories lines, no
  such file when lines is nil. Returns the version directory."
  [local lines]
  (let [d (fs/file local "g" "a" "1")]
    (fs/create-dirs d)
    (spit (fs/file d "a-1.jar") "cached")
    (when lines
      (spit (fs/file d "_remote.repositories") (str/join "\n" (cons "#NOTE: This is a Maven Resolver internal implementation file" lines))))
    d))

(defn- publish! [root]
  (let [d (fs/file root "g" "a" "1")]
    (fs/create-dirs d)
    (spit (fs/file d "a-1.jar") "remote")))

(deftest cached-file-test
  (fs/with-temp-dir [dir {}]
    (let [empty-repo (file-remote "local" (fs/file dir "empty"))
          full-root (fs/file dir "full")
          _ (publish! full-root)
          full-repo (file-remote "local" full-root)
          resolve (fn [local repos] (repo/resolve-file! (str local) repos artifact))]
      (testing "testFindUntrackedFile: a file without _remote.repositories is used"
        (let [local (fs/file dir "untracked")]
          (cache! local nil)
          (is (some? (resolve local [empty-repo])))))
      (testing "tracking is per file: an entry for the POM leaves the jar untracked"
        (let [local (fs/file dir "pom-only")]
          (cache! local ["a-1.pom>other="])
          (is (some? (resolve local [empty-repo])))))
      (testing "testFindLocalArtifact: a locally installed file is used"
        (let [local (fs/file dir "installed")]
          (cache! local ["a-1.jar>="])
          (is (some? (resolve local [empty-repo])))))
      (testing "testFindRemoteArtifact: a file from a requested repository is used"
        (let [local (fs/file dir "requested")]
          (cache! local ["a-1.jar>local="])
          (is (some? (resolve local [empty-repo])))))
      (testing "testDoNotFindDifferentContext: a file from another repository is not used"
        (let [local (fs/file dir "other")]
          (cache! local ["a-1.jar>other="])
          (is (nil? (resolve local [empty-repo])))))
      (testing "a file from another repository is downloaded again from a requested repository"
        (let [local (fs/file dir "verified")
              d (cache! local ["a-1.jar>other="])]
          (is (some? (resolve local [full-repo])))
          (is (= "remote" (slurp (fs/file d "a-1.jar"))))
          (is (str/includes? (slurp (fs/file d "_remote.repositories")) (str "a-1.jar>" (#'repo/tracking-key full-repo) "=")))
          (is (str/includes? (slurp (fs/file d "_remote.repositories")) "a-1.jar>other="))))
      (testing "a repository with releases disabled is not asked"
        (let [local (fs/file dir "disabled")]
          (cache! local ["a-1.jar>other="])
          (is (nil? (resolve local [(file-remote "local" full-root :enabled false)]))))))))

(defn- cache-version!
  "Writes file-name to the directory of g/a at base-version in local, tracked for ids."
  [local base-version file-name ids]
  (let [d (fs/file local "g" "a" base-version)]
    (fs/create-dirs d)
    (spit (fs/file d file-name) "cached")
    (spit (fs/file d "_remote.repositories") (str/join (map #(str file-name ">" % "=\n") ids)))
    d))

(deftest enabled-repository-test
  (fs/with-temp-dir [dir {}]
    (doseq [[version base-version policy other-policy] [["1" "1" :releases :snapshots]
                                                        ["1-SNAPSHOT" "1-SNAPSHOT" :snapshots :releases]
                                                        ["1-20240102.000000-2" "1-SNAPSHOT" :snapshots :releases]]
            :let [file-name (str "a-" version ".jar")
                  timestamped? (not= version base-version)
                  full (fs/file dir (str "full-" version))
                  _ (cache-version! full base-version file-name [])
                  _ (spit (fs/file full "g" "a" base-version file-name) "remote")
                  r (file-remote "r" (fs/file dir "empty"))
                  s (file-remote "s" (fs/file dir "empty"))
                  off #(assoc-in % [policy :enabled] false)
                  content (fn [ids repos]
                            (let [local (fs/file dir (str (gensym "local")))]
                              (cache-version! local base-version file-name ids)
                              (session/with-session
                                (some-> (repo/resolve-file! (str local) repos (assoc artifact :version version)) slurp))))]]
      (testing (str "version " version)
        (testing "a file from x is unavailable without repositories"
          (is (nil? (content ["x"] []))))
        (testing (str "a file from r is unavailable with " policy " of r disabled")
          (is (nil? (content ["r"] [(off r)])))
          (is (nil? (content ["r"] [(off r) s]))))
        (testing (str "a file from r is downloaded from s with " policy " of r disabled")
          (is (= "remote" (content ["r"] [(off r) (file-remote "s" full)]))))
        (testing (str "a file from r is used with " other-policy " of r disabled")
          (is (= "cached" (content ["r"] [(assoc-in r [other-policy :enabled] false)]))))
        (testing (str "a file from r and s is used with " policy " of r disabled")
          (is (= "cached" (content ["r" "s"] [(off r) s]))))
        (testing (str "an installed file is " (if timestamped? "unavailable" "used") " without an enabled repository")
          (is (= (when-not timestamped? "cached") (content [""] [])))
          (is (= (when-not timestamped? "cached") (content [""] [(off r)]))))))))

(deftest local-metadata-snapshot-test
  (fs/with-temp-dir [dir {}]
    (let [r (file-remote "r" (fs/file dir "empty"))
          resolve (fn [id]
                    (let [local (fs/file dir (str (gensym "local")))
                          d (cache-version! local "1-SNAPSHOT" "a-1-SNAPSHOT.jar" [id])]
                      (spit (fs/file d "maven-metadata-local.xml")
                            (str "<metadata><groupId>g</groupId><artifactId>a</artifactId><version>1-SNAPSHOT</version><versioning>"
                                 "<lastUpdated>20240102000000</lastUpdated><snapshot><localCopy>true</localCopy></snapshot></versioning></metadata>"))
                      (session/with-session
                        (try (ext/coord-paths 'g/a {:mvn/version "1-SNAPSHOT"} :mvn
                                              {:mvn/repos {"central" nil "clojars" nil "r" {:url (:url r)}} :mvn/local-repo (str local)})
                             (catch Exception e (ex-message e))))))]
      (testing "an installed snapshot named by maven-metadata-local.xml is used"
        (is (= ["a-1-SNAPSHOT.jar"] (map fs/file-name (resolve "")))))
      (testing "a snapshot from r named by maven-metadata-local.xml is present, but unavailable"
        (is (= (str "The following artifacts could not be resolved: g:a:jar:1-SNAPSHOT (present, but unavailable): "
                    "Could not find artifact g:a:jar:1-SNAPSHOT")
               (resolve "r")))))))

(deftest real-path-test
  (fs/with-temp-dir [dir {}]
    (let [local (fs/file dir "local")
          empty-repo (file-remote "local" (fs/file dir "empty"))
          resolve (fn [overrides] (repo/resolve-file! (str local) [empty-repo] (merge artifact overrides)))
          property "aether.lrm.enhanced.verifyRealPath"]
      (cache! local nil)
      (testing "a cached file is found with the same case"
        (is (some? (resolve {}))))
      (doseq [overrides [{:group "G"} {:artifact "A"} {:extension "JAR"}]]
        (testing (str "a cached file is absent for " overrides)
          (is (nil? (resolve overrides)))))
      (testing "a cached snapshot is absent for another case"
        (let [d (fs/file local "g" "a" "1-SNAPSHOT")]
          (fs/create-dirs d)
          (spit (fs/file d "a-1-SNAPSHOT.jar") "cached")
          (session/with-session
            (is (some? (resolve {:version "1-SNAPSHOT"})))
            (is (nil? (resolve {:version "1-SNAPSHOT" :group "G"}))))))
      (testing "a cached file is found through a local repository path with .."
        (is (some? (repo/resolve-file! (str (fs/file dir "empty" ".." "local")) [empty-repo] artifact))))
      (when (fs/exists? (fs/file dir "LOCAL"))
        (testing (str property "=false finds a cached file with another case")
          (System/setProperty property "false")
          (try
            (is (some? (resolve {:group "G"})))
            (finally (System/clearProperty property))))))))

(deftest tracking-key-test
  (fs/with-temp-dir [dir {}]
    (let [sha (fn [c] (apply str (repeat 40 c)))
          empty-repo (file-remote "local" (fs/file dir "empty"))
          resolve (fn [entry repo]
                    (let [local (fs/file dir (str (gensym "local")))]
                      (cache! local [(str "a-1.jar>" entry "=")])
                      (repo/resolve-file! (str local) [repo] artifact)))]
      (testing "local with the SHA-1 of another URL is the repository local"
        (is (some? (resolve (str "local-" (sha "a")) empty-repo))))
      (testing "local-x with a SHA-1 is not the repository local"
        (is (nil? (resolve (str "local-x-" (sha "a")) empty-repo))))
      (testing "a-COLON-b is the repository a:b"
        (is (some? (resolve "a-COLON-b" (assoc empty-repo :id "a:b")))))
      (testing "a:b is not the repository a:b"
        (is (nil? (resolve "a\\:b" (assoc empty-repo :id "a:b")))))
      (testing "local with 40 uppercase characters is not the repository local"
        (is (nil? (resolve (str "local-" (sha "A")) empty-repo))))
      (testing "the key is the id and the SHA-1 of the URL as configured"
        (is (= "b-327c3fda87ce286848a574982ddd0b7c7487f816"
               (#'repo/tracking-key {:id "b" :url "https://example.com/" :display-url "https://example.com"}))))
      (testing "the key of a/b:c is a-SLASH-b-COLON-c"
        (is (= "a-SLASH-b-COLON-c" (coords/path-segment "a/b:c"))))
      (testing "an entry goes on its own line after a line without a newline"
        (let [d (fs/file dir "lines")]
          (fs/create-dirs d)
          (spit (fs/file d "_remote.repositories") "a-1.pom>x=")
          (#'repo/record-remote! (str d) "a-1.jar" "y")
          (is (= "a-1.pom>x=\na-1.jar>y=\n" (slurp (fs/file d "_remote.repositories")))))))))

(deftest pom-from-other-repository-test
  (testing "an artifact whose POM is cached from another repository resolves without its dependencies"
    (fs/with-temp-dir [dir {}]
      (let [local (fs/file dir "local")
            d (fs/file local "g" "b" "1")]
        (fs/create-dirs d)
        (spit (fs/file d "b-1.pom")
              (str "<project><modelVersion>4.0.0</modelVersion><groupId>g</groupId><artifactId>b</artifactId><version>1</version>"
                   "<dependencies><dependency><groupId>g</groupId><artifactId>c</artifactId><version>1</version></dependency></dependencies></project>"))
        (spit (fs/file d "_remote.repositories") "b-1.pom>other=\n")
        (fs/create-dirs (fs/file dir "empty"))
        (binding [*err* (java.io.StringWriter.)]
          (session/with-session
            (is (= [] (ext/coord-deps 'g/b {:mvn/version "1"} :mvn
                                      {:mvn/repos {"local" {:url (str (.toURI (fs/file dir "empty")))}}
                                       :mvn/local-repo (str local)})))))))))

(deftest not-found-message-test
  (fs/with-temp-dir [dir {}]
    (let [local (fs/file dir "local")
          empty-url (str (.toURI (fs/file dir "empty")))
          message (fn [repos]
                    (session/with-session
                      (try (ext/coord-paths 'g/a {:mvn/version "1"} :mvn {:mvn/repos repos :mvn/local-repo (str local)}) nil
                           (catch Exception e (ex-message e)))))]
      (fs/create-dirs (fs/file dir "empty"))
      (testing "a local file not confirmed by a listed repository is present, but unavailable"
        (cache! local ["a-1.jar>other="])
        (is (= (str "The following artifacts could not be resolved: g:a:jar:1 (present, but unavailable): Could not find artifact g:a:jar:1 in local (" empty-url ")")
               (message {"central" nil "clojars" nil "local" {:url empty-url}}))))
      (testing "a timestamped build without repositories is absent"
        (cache-version! local "1-SNAPSHOT" "a-1-20240102.000000-2.jar" ["r"])
        (is (= (str "The following artifacts could not be resolved: g:a:jar:1-20240102.000000-2 (absent): "
                    "Could not find artifact g:a:jar:1-20240102.000000-2")
               (session/with-session
                 (try (ext/coord-paths 'g/a {:mvn/version "1-20240102.000000-2"} :mvn {:mvn/repos {"central" nil "clojars" nil} :mvn/local-repo (str local)})
                      (catch Exception e (ex-message e)))))))
      (testing "without repositories the message ends after the artifact"
        (fs/delete (fs/file local "g" "a" "1" "a-1.jar"))
        (is (= "The following artifacts could not be resolved: g:a:jar:1 (absent): Could not find artifact g:a:jar:1"
               (message {"central" nil "clojars" nil})))))))

(def ^:private snapshot-metadata
  "<metadata modelVersion=\"1.1.0\"><groupId>g</groupId><artifactId>a</artifactId><version>1.0-SNAPSHOT</version><versioning>
  <snapshot><timestamp>20240102.000000</timestamp><buildNumber>2</buildNumber></snapshot><lastUpdated>20240102000000</lastUpdated>
  <snapshotVersions><snapshotVersion><extension>jar</extension><value>1.0-20240102.000000-2</value><updated>20240102000000</updated></snapshotVersion></snapshotVersions>
  </versioning></metadata>")

(deftest snapshot-not-found-message-test
  (fs/with-temp-dir [dir {}]
    (let [empty-url (str (.toURI (fs/file dir "empty")))
          meta-url (str (.toURI (fs/file dir "meta")))
          version-dir #(fs/file % "g" "a" "1.0-SNAPSHOT")
          message (fn [local repos]
                    (session/with-session
                      (try (ext/coord-paths 'g/a {:mvn/version "1.0-SNAPSHOT"} :mvn {:mvn/repos repos :mvn/local-repo (str local)}) nil
                           (catch Exception e (ex-message e)))))
          expected #(str "The following artifacts could not be resolved: g:a:jar:1.0-SNAPSHOT (" % "): "
                         "Could not find artifact g:a:jar:1.0-20240102.000000-2 in b (" meta-url ")")
          both {"central" nil "clojars" nil "a" {:url empty-url} "b" {:url meta-url}}]
      (fs/create-dirs (fs/file dir "empty"))
      (fs/create-dirs (version-dir (fs/file dir "meta")))
      (spit (fs/file (version-dir (fs/file dir "meta")) "maven-metadata.xml") snapshot-metadata)
      (testing "a -SNAPSHOT names the build and the repository its metadata picks"
        (is (= (expected "absent") (message (fs/file dir "local1") both))))
      (testing "a -SNAPSHOT file without the build is absent"
        (let [local (fs/file dir "local2")]
          (fs/create-dirs (version-dir local))
          (spit (fs/file (version-dir local) "a-1.0-SNAPSHOT.jar") "cached")
          (is (= (expected "absent") (message local both)))))
      (testing "the build cached from another repository is present, but unavailable"
        (let [local (fs/file dir "local3")]
          (fs/create-dirs (version-dir local))
          (spit (fs/file (version-dir local) "a-1.0-20240102.000000-2.jar") "cached")
          (spit (fs/file (version-dir local) "_remote.repositories") "a-1.0-20240102.000000-2.jar>c=\n")
          (is (= (expected "present, but unavailable")
                 (message local {"central" nil "clojars" nil "b" {:url meta-url}}))))))))

(let [{:keys [fail error]} (t/run-tests 'local-repo-test)]
  (System/exit (if (zero? (+ fail error)) 0 1)))
