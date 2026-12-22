(ns babashka.impl.generate-resources
  {:no-doc true}
  (:require [babashka.fs :as fs]
            [babashka.impl.classes :as classes]
            [clojure.edn :as edn]
            [clojure.pprint :as pprint]))

(defn- generate-deps-file []
  (let [deps (-> (slurp "deps.edn")
                 edn/read-string
                 (select-keys [:deps])
                 (update :deps #(into (sorted-map) %)))
        file (fs/file "resources" "META-INF" "babashka" "deps.edn")]
    (fs/create-dirs (fs/parent file))
    (spit file (binding [*print-namespace-maps* false]
                 (with-out-str (pprint/pprint deps))))))

(defn generate-resources [& _]
  (classes/generate-reflection-file)
  (generate-deps-file))
