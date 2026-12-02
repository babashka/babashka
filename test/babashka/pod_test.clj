(ns babashka.pod-test
  (:require [babashka.fs :as fs]
            [babashka.main :as main]
            [babashka.pods.impl.resolver :as resolver]
            [babashka.test-utils :as tu]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.test :as t :refer [deftest is]])
  (:import [java.util.zip ZipEntry ZipOutputStream]))

(deftest pod-test
  (if (= "true" (System/getenv "BABASHKA_POD_TEST"))
    (let [native? tu/native?
          windows? main/windows?
          sw (java.io.StringWriter.)
          res (apply tu/bb {:err sw}
                     (cond-> ["-f" "test-resources/pod.clj"]
                       native?
                       (conj "--native")
                       windows?
                       (conj "--windows")))
          err (str sw)]
      (is (= "6\n1\n2\n3\n4\n5\n6\n7\n8\n9\n\"Illegal arguments / {:args (1 2 3)}\"\n(\"hello\" \"print\" \"this\" \"debugging\" \"message\")\ntrue\n" res))
      (when-not tu/native?
        (is (= "(\"hello\" \"print\" \"this\" \"error\")\n" (tu/normalize err))))
      (is (= {:a 1 :b 2}
             (edn/read-string
              (apply tu/bb nil (cond-> ["-f" "test-resources/pod.clj" "--json"]
                                 native?
                                 (conj "--native")
                                 windows?
                                 (conj "--windows")))))))
    (println "Skipping pod test because BABASHKA_POD_TEST isn't set to true.")))

(defn- classpath-pod-fixture [dir]
  (let [repo (System/getProperty "user.dir")
        cmd (if tu/native?
              (str repo "/bb test-resources/pod.clj --run-as-pod")
              "lein bb test-resources/pod.clj --run-as-pod")
        zip (io/file dir "test-pod.zip")
        _ (with-open [zos (ZipOutputStream. (io/output-stream zip))]
            (.putNextEntry zos (ZipEntry. "test-pod"))
            (.write zos (.getBytes (str "#!/bin/sh\ncd " repo " && exec " cmd "\n")))
            (.closeEntry zos))
        manifest {:pod/name 'org.babashka/classpath-test-pod
                  :pod/version "0.0.1"
                  :pod/artifacts [{:os/name ".*"
                                   :os/arch ".*"
                                   :artifact/url (str (io/as-url zip))
                                   :artifact/executable "test-pod"
                                   :artifact/hash (str "sha256:" (resolver/sha256 zip))}]}
        cp-dir (io/file dir "cp")
        f (io/file cp-dir resolver/manifest-prefix "org.babashka/classpath-test-pod/0.0.1/manifest.edn")]
    (io/make-parents f)
    (spit f (pr-str manifest))
    {:cp-dir (str cp-dir)
     :manifest manifest}))

(deftest classpath-pod-test
  (if (and (= "true" (System/getenv "BABASHKA_CLASSPATH_POD_TEST"))
           (not main/windows?))
    (let [dir (fs/create-temp-dir)
          {:keys [cp-dir manifest]} (classpath-pod-fixture (str dir))
          executable (io/file (resolver/data-dir manifest) "test-pod")]
      (t/testing "prepare downloads a pod from a classpath manifest"
        (tu/bb nil "--classpath" cp-dir "prepare")
        (is (fs/executable? executable)))
      (t/testing "load-pod with a version loads a pod from a classpath manifest"
        (is (= "6\n"
               (tu/bb nil "--classpath" cp-dir "-e"
                      "(require '[babashka.pods :as pods])
                       (pods/load-pod 'org.babashka/classpath-test-pod \"0.0.1\")
                       (require '[pod.test-pod :as tp])
                       (prn (tp/add-sync 1 2 3))")))))
    (println "Skipping classpath pod test because BABASHKA_CLASSPATH_POD_TEST isn't set to true.")))
