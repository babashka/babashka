(ns babashka.print-deps-test
  (:require [babashka.deps :as deps]
            [babashka.fs :as fs]
            [babashka.test-utils :refer [bb]]
            [borkdude.rewrite-edn :as r]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [rewrite-clj.node :as n]
            [sci.core :as sci]))


(deftest bundled-deps-file-test
  (testing "the bundled deps.edn contains only :deps"
    (is (= [:deps] (keys (edn/read-string (slurp "resources/META-INF/babashka/deps.edn")))))))

(deftest print-deps-test
  (let [deps (bb nil "print-deps" "--format" "deps")]
    (testing "printed deps map can be read by Clojure"
      (let [tmp-dir (fs/create-temp-dir)]
        (spit (fs/file tmp-dir "deps.edn") deps)
        (let [cp (sci/with-out-str
                   (deps/clojure ["-Spath"] {:dir (str tmp-dir)}))]
          (is (str/includes? cp "babashka.curl")))
        (fs/delete-tree tmp-dir)))

    (testing "versions match the submodules"
      (doseq [[lib dir] {'babashka/fs "fs"
                         'babashka/process "process"
                         'org.babashka/ffi "ffi"}
              :let [{:keys [major minor release]} (edn/read-string (slurp (str dir "/version.edn")))]]
        (is (= (str/join "." [major minor release])
               (get-in (edn/read-string deps) [:deps lib :mvn/version]))
            lib)))

    (testing "keys in dep map are sorted"
      (let [values-sorted? (fn [xs] (= xs (sort xs)))
            deps-edn-str-deps-keys (fn [s]
                                     (->> (r/get (r/parse-string s) :deps)
                                          n/child-sexprs
                                          (partition 2)
                                          (map first)))]
        (is (values-sorted? (deps-edn-str-deps-keys deps)))))))
