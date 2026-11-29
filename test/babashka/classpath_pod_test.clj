(ns babashka.classpath-pod-test
  "Tests for classpath pod manifest discovery (babashka#1291): a dependency
  (wrapper library) that ships a pod manifest at
  META-INF/babashka/pods/manifests/<pod-name>/manifest.edn makes its pod
  namespaces requirable without the consumer declaring :pods in bb.edn, and
  makes (babashka.pods/load-pod 'sym) work without a :version."
  (:require
   [babashka.fs :as fs]
   [babashka.test-utils :as tu]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]))

(defn- wrapper-dir!
  "Creates a fake wrapper library directory containing:
   - resources/META-INF/babashka/pods/manifests/test/classpath-pod/manifest.edn
     with a file: artifact URL pointing at an executable shell script
   - bin/classpath-pod, the 'executable' which runs the fake pod
     (test-resources/test/classpath_pod.clj) from the babashka checkout via
     the clojure CLI
   Returns [dir resources-dir] — resources-dir is the classpath entry."
  []
  (let [dir (fs/create-temp-dir {:prefix "bb1291-wrapper"})
        resources-dir (fs/file dir "resources")
        manifest-dir (fs/create-dirs
                       (fs/file resources-dir "META-INF" "babashka" "pods"
                                "manifests" "test" "classpath-pod"))
        bin-dir (fs/create-dirs (fs/file dir "bin"))
        ^java.io.File script (fs/file bin-dir "classpath-pod")
        repo-dir (System/getProperty "user.dir") ;; babashka checkout
        manifest-file (fs/file manifest-dir "manifest.edn")]
    (spit script
          (str "#!/bin/sh\n"
               "cd \"" repo-dir "\"\n"
               "BABASHKA_POD=true exec clojure -M:classpath-pod \"$@\"\n"))
    (.setExecutable script true)
    (spit manifest-file
          {:pod/name 'test/classpath-pod
           :pod/version "0.0.1"
           :pod/namespaces '[test.classpath-pod]
           :pod/artifacts
           [{:os/name (System/getProperty "os.name")
             :os/arch (System/getProperty "os.arch")
             :artifact/url (str "file://" (.getAbsolutePath script))
             :artifact/executable "classpath-pod"}]})
    [dir resources-dir]))

(deftest classpath-pod-test
  (if (= "true" (System/getenv "BABASHKA_CLASSPATH_POD_TEST"))
    (let [[_wrapper-dir resources-dir] (wrapper-dir!)
          cp (str resources-dir)]
      (testing "requiring a pod namespace provided by a classpath manifest works"
        (let [out (tu/bb nil "-cp" cp "-e"
                         "(require (quote [test.classpath-pod :as p])) (println (p/greet \"world\"))")]
          (is (str/includes? out "hello from classpath pod"))))
      (testing "load-pod with a bare symbol (no version) resolves via the manifest"
        (let [out (tu/bb nil "-cp" cp "-e"
                         "(babashka.pods/load-pod (quote test/classpath-pod)) (require (quote test.classpath-pod)) (println ((resolve (quote test.classpath-pod/greet)) :hi))")]
          (is (str/includes? out "hello from classpath pod"))))
      (testing "without a manifest the old error message is preserved"
        ;; note: bb-native ignores an {:err ...} option and reports stderr via
        ;; the ex-info it throws, so we read the message/ex-data instead of a
        ;; StringWriter, which only works on the JVM
        (let [e (try
                  (tu/bb nil "-e"
                         "(babashka.pods/load-pod (quote test/not-on-classpath))")
                  (catch Exception e e))]
          (is (some? e))
          (is (str/includes? (str (when e (or (:stderr (ex-data e)) (.getMessage e))))
                             "Version or path must be provided")))))
    (println "Skipping classpath pod test because BABASHKA_CLASSPATH_POD_TEST isn't set to true.")))
