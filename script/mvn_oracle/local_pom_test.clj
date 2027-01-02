#!/usr/bin/env bb
;; :local/root projects with a pom.xml whose parents are on disk.
;; Run: ./bb -cp resources/src/babashka script/mvn_oracle/local_pom_test.clj
(ns local-pom-test
  (:require [babashka.classpath :as cp]
            [babashka.deps :as deps]
            [babashka.fs :as fs]
            [clojure.string :as str]
            [clojure.test :as t :refer [deftest is testing]]
            [clojure.tools.deps :as tools.deps]
            [clojure.tools.deps.extensions.pom :as ext.pom]
            [clojure.tools.deps.util.session :as session]))

(defn- pom [& body]
  (str "<project><modelVersion>4.0.0</modelVersion>" (apply str body) "</project>"))

(defn- file-repo!
  "A file: repository with example/<artifact> 1.0.0. Returns its URL."
  [dir artifact]
  (let [d (fs/file dir "example" artifact "1.0.0")]
    (fs/create-dirs d)
    (spit (fs/file d (str artifact "-1.0.0.pom"))
          (pom "<groupId>example</groupId><artifactId>" artifact "</artifactId><version>1.0.0</version>"))
    (spit (fs/file d (str artifact "-1.0.0.jar")) "PK")
    ;; a file URL the way java writes one, so it holds on Windows too
    (str (.toURI (fs/file dir)))))

(defn- on-classpath? [jar]
  (some #(str/ends-with? % jar) (cp/split-classpath (cp/get-classpath))))

;; add-deps keeps resolving the libs it already added, so the tests share one
;; repository, the projects stay on disk until every test has run, and each
;; test uses its own names
(def ^:private tmp (fs/create-temp-dir))

(def ^:private repos
  {"local" {:url (do (file-repo! (fs/file tmp "repo") "managed")
                     (file-repo! (fs/file tmp "repo") "unprofiled")
                     (file-repo! (fs/file tmp "repo") "ranged")
                     (file-repo! (fs/file tmp "repo") "outside")
                     (file-repo! (fs/file tmp "repo") "profiled"))}})

(def ^:private local-repo (str (fs/file tmp "m2")))

(deftest duplicate-dependency-test
  (let [text (pom "<groupId>example</groupId><artifactId>duplicate</artifactId><version>1</version><dependencies>"
                  "<dependency><groupId>example</groupId><artifactId>managed</artifactId><version>1.0.0</version></dependency>"
                  "<dependency><groupId>example</groupId><artifactId>managed</artifactId><version>1.0.0</version></dependency>"
                  "</dependencies>")
        dir (fs/file tmp "duplicate")
        jar (fs/file tmp "duplicate.jar")]
    (fs/create-dirs (fs/file dir "META-INF"))
    (spit (fs/file dir "pom.xml") text)
    (spit (fs/file dir "META-INF" "pom.xml") text)
    (fs/zip jar [(fs/file dir "META-INF")] {:root (str dir)})
    (doseq [root [dir jar]]
      (testing (str "a :local/root of " (fs/file-name root) " with a duplicate dependency fails")
        (is (thrown-with-msg? Exception #"must be unique but found duplicate example:managed:jar"
                              (deps/add-deps {:deps {'example/duplicate {:local/root (str root)}}
                                              :mvn/repos repos
                                              :mvn/local-repo local-repo
                                              :deps-resolver :bb}
                                             {:force true})))))))

(deftest invalid-pom-message-test
  (let [duplicate (apply str "<dependencies>" (concat (repeat 2 "<dependency><groupId>g</groupId><artifactId>a</artifactId><version>1</version></dependency>") ["</dependencies>"]))
        dir (fs/file tmp "invalid-message")
        child (fs/file dir "child")
        message (fn [root]
                  (try (deps/add-deps {:deps {'example/invalid {:local/root (str root)}} :mvn/repos repos :mvn/local-repo local-repo :deps-resolver :bb}
                                      {:force true})
                       nil
                       (catch Exception e (ex-message e))))
        problem "'dependencies.dependency' must be unique but found duplicate g:a:jar."
        file #(str (fs/canonicalize (fs/file % "pom.xml")))]
    (fs/create-dirs child)
    (spit (fs/file dir "pom.xml") (pom "<groupId>example</groupId><artifactId>invalid</artifactId><version>1</version><packaging>pom</packaging>" duplicate))
    (spit (fs/file child "pom.xml") (pom "<parent><groupId>example</groupId><artifactId>invalid</artifactId><version>1</version></parent><artifactId>child</artifactId>"))
    (testing "the message names the coordinates and file of the POM"
      (is (= (str "Error in POM example:invalid:1 (" (file dir) "): " problem) (message dir))))
    (testing "the message names the file of the parent on disk"
      (is (= (str "Error in POM example:child:1 (" (file child) "): Error in parent POM " (file dir) ": " problem) (message child))))
    (testing "the message names the file of a POM and a parent on disk that do not parse"
      (spit (fs/file dir "pom.xml") "<project>")
      (is (str/starts-with? (message dir) (str "Error in POM " (file dir) ": ")))
      (is (str/starts-with? (message child) (str "Error in POM example:child:1 (" (file child) "): Error in parent POM " (file dir) ": "))))))

(deftest grandparent-on-disk-test
  (testing "each parent's relativePath resolves from the directory of the POM that declares it"
    (let [dir (fs/file tmp "grandparent")
          root (fs/file dir "project")
          child (fs/file root "parent" "child")]
      (fs/create-dirs child)
      (spit (fs/file root "pom.xml")
            (pom "<groupId>example</groupId><artifactId>grandparent</artifactId><version>1</version><packaging>pom</packaging>"
                 "<dependencyManagement><dependencies>"
                 "<dependency><groupId>example</groupId><artifactId>managed</artifactId><version>1.0.0</version></dependency>"
                 "</dependencies></dependencyManagement>"))
      (spit (fs/file root "parent" "pom.xml")
            (pom "<parent><groupId>example</groupId><artifactId>grandparent</artifactId><version>1</version></parent>"
                 "<artifactId>parent</artifactId><packaging>pom</packaging>"))
      (spit (fs/file child "pom.xml")
            (pom "<parent><groupId>example</groupId><artifactId>parent</artifactId><version>1</version></parent>"
                 "<artifactId>child</artifactId>"
                 "<dependencies><dependency><groupId>example</groupId><artifactId>managed</artifactId></dependency></dependencies>"))
      (deps/add-deps {:deps {'example/child {:local/root (str child)}}
                      :mvn/repos repos
                      :mvn/local-repo local-repo
                      :deps-resolver :bb}
                     {:force true})
      (is (on-classpath? "managed-1.0.0.jar")))))

(defn- profile-project!
  "A parent with a profile activated by a marker file, adding example/<dep>,
  and a child below it. Returns the child's directory."
  [dir id dep]
  (let [parent (fs/file dir "project" "parent")
        child (fs/file parent "child")]
    (fs/create-dirs child)
    (spit (fs/file parent "pom.xml")
          (pom "<groupId>example</groupId><artifactId>" id "-parent</artifactId><version>1</version><packaging>pom</packaging>"
               "<profiles><profile><id>marker</id><activation><file><exists>marker</exists></file></activation>"
               "<dependencies><dependency><groupId>example</groupId><artifactId>" dep "</artifactId><version>1.0.0</version></dependency></dependencies>"
               "</profile></profiles>"))
    (spit (fs/file child "pom.xml")
          (pom "<parent><groupId>example</groupId><artifactId>" id "-parent</artifactId><version>1</version></parent>"
               "<artifactId>" id "-child</artifactId>"))
    child))

(deftest parent-profile-activation-test
  (testing "a parent's file activation checks the directory of the project being built"
    (let [child (profile-project! (fs/file tmp "profile-on") "profile-on" "profiled")]
      (spit (fs/file child "marker") "")
      (deps/add-deps {:deps {'example/profile-on-child {:local/root (str child)}}
                      :mvn/repos repos
                      :mvn/local-repo local-repo
                      :deps-resolver :bb}
                     {:force true})
      (is (on-classpath? "profiled-1.0.0.jar"))))
  (testing "a marker only next to the parent leaves the profile off"
    (let [child (profile-project! (fs/file tmp "profile-off") "profile-off" "unprofiled")]
      (spit (fs/file (fs/parent child) "marker") "")
      (deps/add-deps {:deps {'example/profile-off-child {:local/root (str child)}}
                      :mvn/repos repos
                      :mvn/local-repo local-repo
                      :deps-resolver :bb}
                     {:force true})
      (is (not (on-classpath? "unprofiled-1.0.0.jar"))))))

(deftest parent-range-on-disk-test
  (testing "a parent on disk within the version range is used without the repositories"
    (let [parent (fs/file tmp "range" "project")
          child (fs/file parent "child")]
      (fs/create-dirs child)
      (spit (fs/file parent "pom.xml")
            (pom "<groupId>example</groupId><artifactId>range-parent</artifactId><version>2</version><packaging>pom</packaging>"
                 "<dependencyManagement><dependencies>"
                 "<dependency><groupId>example</groupId><artifactId>ranged</artifactId><version>1.0.0</version></dependency>"
                 "</dependencies></dependencyManagement>"))
      (spit (fs/file child "pom.xml")
            (pom "<parent><groupId>example</groupId><artifactId>range-parent</artifactId><version>[1,3)</version></parent>"
                 "<artifactId>range-child</artifactId><version>1</version>"
                 "<dependencies><dependency><groupId>example</groupId><artifactId>ranged</artifactId></dependency></dependencies>"))
      (deps/add-deps {:deps {'example/range-child {:local/root (str child)}}
                      :mvn/repos repos
                      :mvn/local-repo local-repo
                      :deps-resolver :bb}
                     {:force true})
      (is (on-classpath? "ranged-1.0.0.jar")))))

(deftest parent-outside-range-on-disk-test
  (testing "the repositories supply the parent when the one on disk is outside the version range"
    (let [project (fs/file tmp "outside" "project")
          child (fs/file project "child")
          published (fs/file tmp "repo" "example" "outside-parent")]
      (fs/create-dirs child)
      (fs/create-dirs (fs/file published "2"))
      (spit (fs/file project "pom.xml")
            (pom "<groupId>example</groupId><artifactId>outside-parent</artifactId><version>5</version><packaging>pom</packaging>"
                 "<dependencyManagement><dependencies>"
                 "<dependency><groupId>example</groupId><artifactId>outside</artifactId><version>9.9.9</version></dependency>"
                 "</dependencies></dependencyManagement>"))
      (spit (fs/file published "2" "outside-parent-2.pom")
            (pom "<groupId>example</groupId><artifactId>outside-parent</artifactId><version>2</version><packaging>pom</packaging>"
                 "<dependencyManagement><dependencies>"
                 "<dependency><groupId>example</groupId><artifactId>outside</artifactId><version>1.0.0</version></dependency>"
                 "</dependencies></dependencyManagement>"))
      (spit (fs/file published "maven-metadata.xml")
            (str "<metadata><groupId>example</groupId><artifactId>outside-parent</artifactId><versioning>"
                 "<versions><version>2</version></versions>"
                 "</versioning></metadata>"))
      (spit (fs/file child "pom.xml")
            (pom "<parent><groupId>example</groupId><artifactId>outside-parent</artifactId><version>[1,3)</version></parent>"
                 "<artifactId>outside-child</artifactId><version>1</version>"
                 "<dependencies><dependency><groupId>example</groupId><artifactId>outside</artifactId></dependency></dependencies>"))
      (deps/add-deps {:deps {'example/outside-child {:local/root (str child)}}
                      :mvn/repos repos
                      :mvn/local-repo local-repo
                      :deps-resolver :bb}
                     {:force true})
      (is (on-classpath? "outside-1.0.0.jar")))))

(deftest constant-version-on-disk-test
  (testing "a project without a version fails under a parent version range"
    (let [project (fs/file tmp "constant" "project")
          child (fs/file project "child")]
      (fs/create-dirs child)
      (spit (fs/file project "pom.xml")
            (pom "<groupId>example</groupId><artifactId>constant-parent</artifactId><version>2</version><packaging>pom</packaging>"))
      (spit (fs/file child "pom.xml")
            (pom "<parent><groupId>example</groupId><artifactId>constant-parent</artifactId><version>[1,3)</version></parent>"
                 "<artifactId>constant-child</artifactId>"))
      (is (= (str "Error in POM example:constant-child:[1,3) (" (fs/canonicalize (fs/file child "pom.xml")) "): "
                  "Version must be a constant @ example:constant-child, " (fs/canonicalize (fs/file child "pom.xml")))
             (try (deps/add-deps {:deps {'example/constant-child {:local/root (str child)}}
                                  :mvn/repos repos
                                  :mvn/local-repo local-repo
                                  :deps-resolver :bb}
                                 {:force true})
                  nil
                  (catch Exception e (ex-message e))))))))

(deftest parent-from-standard-repos-test
  (let [dir (fs/file tmp "standard-repos")
        central (fs/file dir "central")
        published (fs/file central "example" "central-parent" "1")
        project (fs/file dir "project")
        jar (fs/file dir "project.jar")
        settings (fs/file dir "settings.xml")
        text (pom "<parent><groupId>example</groupId><artifactId>central-parent</artifactId><version>1</version></parent>"
                  "<artifactId>central-child</artifactId>")
        config (fn [repos]
                 {:mvn/repos repos :mvn/local-repo (str (fs/create-temp-dir {:dir dir}))})
        resolve-root (fn [root repos]
                       (session/with-session
                         (keys (tools.deps/resolve-deps
                                (assoc (config repos) :deps {'example/central-child {:local/root (str root)}})
                                nil))))]
    (fs/create-dirs published)
    (fs/create-dirs (fs/file project "META-INF"))
    (spit (fs/file published "central-parent-1.pom")
          (pom "<groupId>example</groupId><artifactId>central-parent</artifactId><version>1</version><packaging>pom</packaging>"))
    (spit (fs/file project "pom.xml") text)
    (spit (fs/file project "META-INF" "pom.xml") text)
    (fs/zip jar [(fs/file project "META-INF")] {:root (str project)})
    (spit settings (str "<settings><mirrors><mirror><id>m</id><mirrorOf>central</mirrorOf><url>"
                        (.toURI (fs/file central)) "</url></mirror></mirrors></settings>"))
    (System/setProperty "maven.user.settings" (str settings))
    (try
      (doseq [root [project jar]]
        (testing (str "a :local/root of " (fs/file-name root) " finds its parent in central if :mvn/repos omits central")
          (is (= ['example/central-child] (resolve-root root nil)))
          (is (= ['example/central-child] (resolve-root root {"other" {:url (str (.toURI (fs/file dir)))}}))))
        (testing (str "a :local/root of " (fs/file-name root) " fails if central is nil in :mvn/repos")
          (is (thrown-with-msg? Exception #"Could not find parent POM example:central-parent:1"
                                (resolve-root root {"central" nil "clojars" nil})))))
      (testing "read-model-file finds the parent in central if :mvn/repos omits central"
        (is (= "central-child"
               (:artifact (session/with-session
                            (ext.pom/read-model-file (fs/file project "pom.xml") (config nil)))))))
      (testing "a parent read from central for a :local/root is not used for a :mvn/version dependency if :mvn/repos omits central"
        (let [other (fs/file dir "other")
              published (fs/file other "example" "central-dep" "1")
              config (config {"other" {:url (str (.toURI other))}})]
          (fs/create-dirs published)
          (spit (fs/file published "central-dep-1.pom") (str/replace text "central-child" "central-dep"))
          (spit (fs/file published "central-dep-1.jar") "PK")
          (session/with-session
            (is (= ['example/central-child]
                   (keys (tools.deps/resolve-deps (assoc config :deps {'example/central-child {:local/root (str project)}}) nil))))
            (is (thrown-with-msg? Exception #"Could not find parent POM example:central-parent:1"
                                  (tools.deps/resolve-deps (assoc config :deps {'example/central-dep {:mvn/version "1"}}) nil))))))
      (finally (System/clearProperty "maven.user.settings")))))

(let [{:keys [fail error]} (t/run-tests 'local-pom-test)]
  (fs/delete-tree tmp)
  (System/exit (if (zero? (+ fail error)) 0 1)))
