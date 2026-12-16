(ns babashka.classpath-test
  (:require
   [babashka.fs :as fs]
   [babashka.test-utils :as tu]
   [clojure.edn :as edn]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [clojure.test :as t :refer [deftest is testing]]))

(defn bb [input & args]
  (edn/read-string (apply tu/bb (when (some? input) (str input)) (map str args))))

(def path-sep (System/getProperty "path.separator"))

(deftest bundled-first-test
  ;; spec.alpha, tools.deps and gitlibs from a jar on the classpath cannot
  ;; load in bb, so the bundled sources beat a jar; a directory on the
  ;; classpath is a deliberate override and wins; and a namespace under
  ;; those prefixes that bb does not ship comes from the classpath
  (let [dir (fs/create-temp-dir)
        jar-src (fs/file dir "jar-src")
        cp-dir (fs/file dir "cp")]
    (doseq [path ["clojure/spec/alpha.clj" "clojure/tools/deps.clj" "clojure/tools/deps/extensions/maven.clj"]]
      (fs/create-dirs (fs/parent (fs/file jar-src path)))
      (spit (fs/file jar-src path) "(throw (Exception. \"jar version loaded\"))"))
    (spit (fs/file jar-src "clojure" "tools" "deps" "unshipped.clj")
          "(ns clojure.tools.deps.unshipped) (def x :from-jar)")
    ;; :root is matched against entries with forward slashes, so on
    ;; Windows it has to be given that way
    (fs/zip (fs/file dir "shadow.jar") [(str jar-src)] {:root (fs/unixify jar-src)})
    (fs/create-dirs (fs/file cp-dir "clojure" "tools" "build" "tasks"))
    (fs/create-dirs (fs/file cp-dir "clojure" "tools" "gitlibs"))
    (spit (fs/file cp-dir "clojure" "tools" "build" "tasks" "javac.clj")
          "(ns clojure.tools.build.tasks.javac) (def javac :from-directory)")
    (spit (fs/file cp-dir "clojure" "tools" "gitlibs" "extra.clj")
          "(ns clojure.tools.gitlibs.extra) (def x 1)")
    (is (= [true :from-directory 1 :from-jar]
           (bb nil "--prn" "--classpath" (str (fs/file dir "shadow.jar") fs/path-separator cp-dir)
               "(require '[clojure.spec.alpha :as s] 'clojure.tools.deps 'clojure.tools.deps.extensions.maven 'clojure.tools.build.tasks.javac 'clojure.tools.gitlibs.extra 'clojure.tools.deps.unshipped) [(s/valid? int? 1) clojure.tools.build.tasks.javac/javac clojure.tools.gitlibs.extra/x clojure.tools.deps.unshipped/x]")))
    (testing "an unshipped namespace from a jar loads with :reload"
      (is (= :from-jar
             (bb nil "--prn" "--classpath" (str (fs/file dir "shadow.jar"))
                 "(require 'clojure.tools.deps.unshipped) (require 'clojure.tools.deps.unshipped :reload) clojure.tools.deps.unshipped/x"))))))

(deftest bundled-fallback-test
  ;; tools.build and the tools.namespace pieces its compile-clj uses load
  ;; from the binary when nothing on the classpath has them, and a jar that
  ;; has them wins, so a project's tools.build version is the one it gets
  (is (= [true true]
         (bb nil "--prn"
             "(require 'clojure.tools.build.api 'clojure.tools.namespace.find) [(some? (resolve 'clojure.tools.build.api/uber)) (some? (resolve 'clojure.tools.namespace.find/find-namespaces))]")))
  (let [dir (fs/create-temp-dir)
        jar-src (fs/file dir "jar-src")
        api (fs/file jar-src "clojure" "tools" "build" "api.clj")]
    (fs/create-dirs (fs/parent api))
    (spit api "(ns clojure.tools.build.api) (def version :from-jar)")
    (fs/zip (fs/file dir "tools-build.jar") [(str jar-src)] {:root (fs/unixify jar-src)})
    (is (= :from-jar
           (bb nil "--prn" "--classpath" (str (fs/file dir "tools-build.jar"))
               "(require 'clojure.tools.build.api) clojure.tools.build.api/version")))))

(deftest required-namespace-file-test
  (let [dir (fs/file (fs/create-temp-dir) "my proj")
        src (fs/file dir "file_ns.clj")
        path (.getPath src)]
    (fs/create-dirs dir)
    (spit src "(ns file-ns) (def file *file*) (defn f [])")
    (testing "a namespace required from a directory gets the load-file path as *file* and :file"
      (is (= [path path path]
             (bb nil "--prn" "--classpath" (str dir)
                 (format "(require 'file-ns) [file-ns/file (:file (meta #'file-ns/f)) (do (load-file %s) file-ns/file)]"
                         (pr-str path))))))))

(deftest classpath-test
  (is (= :my-script/bb
         (bb nil "--prn" "--classpath" "test-resources/babashka/src_for_classpath_test"
             "(require '[my-script :as ms]) (ms/foo)")))
  (is (= "hello from foo\n"
         (tu/bb nil "--prn" "--classpath" "test-resources/babashka/src_for_classpath_test/foo.jar"
                "(require '[foo :as f]) (f/foo)")))
  (is (thrown-with-msg? Exception #"not locate"
         (tu/bb nil
                "(require '[foo :as f])"))))

(deftest babashka-classpath-test
  (is (= "test-resources"
         (bb nil "--classpath" "test-resources"
             "(require '[babashka.classpath :as cp]) (cp/get-classpath)")))
  (is (= (str/join path-sep ["test-resources" "foobar"])
        (bb nil "--classpath" "test-resources"
            "(require '[babashka.classpath :as cp]) (cp/add-classpath \"foobar\") (cp/get-classpath)")))
  (is (= ["foo" "bar"]
         (bb nil "--classpath" (str/join path-sep ["foo" "bar"])
           "(require '[babashka.classpath :as cp]) (cp/split-classpath (cp/get-classpath))"))))

(deftest classpath-env-test
  ;; for this test you have to set `BABASHKA_CLASSPATH` to test-resources/babashka/src_for_classpath_test/env
  ;; and `BABASHKA_PRELOADS` to "(require '[env-ns])"
  (when (System/getenv "BABASHKA_CLASSPATH_TEST")
    (println (System/getenv "BABASHKA_CLASSPATH"))
    (is (= "env!" (bb nil "(env-ns/foo)")))))

(deftest main-test
  (is (= "(\"1\" \"2\" \"3\" \"4\")\n"
         (tu/bb nil "--prn" "--classpath" "test-resources/babashka/src_for_classpath_test" "-m" "my.main" "1" "2" "3" "4")))
  (testing "system property"
    (is (= "\"my.main2\""
           (str/trim (tu/bb nil "--prn" "--classpath" "test-resources/babashka/src_for_classpath_test" "-m" "my.main2"))))))

(deftest error-while-loading-test
  (is (true?
         (bb nil "--classpath" "test-resources/babashka/src_for_classpath_test"
                "
(try
  (require '[ns-with-error])
  (catch Exception nil))
(nil? (resolve 'ns-with-error/x))"))))

(deftest resource-test
  (let [tmp-file (java.io.File/createTempFile "icon" ".png")]
    (.deleteOnExit tmp-file)
    (bb nil "--classpath" "logo" "-e" (format "(io/copy (io/input-stream (io/resource \"icon.png\")) (io/file \"%s\"))"
                                        (tu/escape-file-paths (.getPath tmp-file))))
    (is (= (.length (io/file "logo" "icon.png"))
           (.length tmp-file))))
  (testing "No exception on absolute path"
    (is (nil? (bb nil "(io/resource \"/tmp\")"))))
  (testing "Reading a resource from a .jar file"
    (is (= "true"
           (str/trim
            (tu/bb nil "--classpath" "test-resources/babashka/src_for_classpath_test/foo.jar"
                   "(pos? (count (slurp (io/resource \"foo.clj\")))) "))))))

(deftest classloader-test
  (let [url
        (tu/bb nil "--classpath" "test-resources/babashka/src_for_classpath_test/foo.jar"
               "(first (map str (.getURLs (clojure.lang.RT/baseLoader))))")]
    (is (str/includes? url "file:"))
    (is (str/includes? url "foo.jar")))
  (let [url
        (tu/bb nil "--classpath" "test-resources/babashka/src_for_classpath_test/foo.jar"
               "(defn- get-resources [path ^ClassLoader loader]
                  (-> (or loader (.getContextClassLoader (Thread/currentThread)))
                  (.getResources path)
                  (enumeration-seq)))
                (first (get-resources \"foo.clj\" nil))")]
    (is (str/includes? url "file:"))
    (is (str/includes? url "foo.jar")))
  (let [results (tu/bb nil "--classpath" "test-resources/babashka/src_for_classpath_test/foo.jar"
               "(map some? [(.getResource (clojure.lang.RT/baseLoader) \"foo.clj\")
                 (.getResourceAsStream (clojure.lang.RT/baseLoader) \"foo.clj\")
                 (.getResources (clojure.lang.RT/baseLoader) \"foo.clj\")])")]
    (is (= [true true true] (edn/read-string results)))))

(deftest reader-tag-test
  (is (= [[3 2 1] [1 2 3]]
         (bb nil "--classpath" "test-resources/babashka/src_for_classpath_test"
             "(require 'reader) [#r/reverse [1 2 3] #r/distinct [1 1 2 3]]"))))
