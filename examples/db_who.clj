(ns db-who
  (:require [babashka.process :as p]
            [clojure.pprint :as pp]
            [clojure.string :as str]))
(defn tsv->maps [tsv]
  (let [lines (str/split-lines tsv)
        [headers & rows] (map #(str/split % #"\t") lines)]
    (map #(zipmap headers %) rows)))

(-> (p/shell {:out :string} "mysql" "--column-names" "-e" "select user, program_name from sys.session;")
  :out tsv->maps pp/print-table)
