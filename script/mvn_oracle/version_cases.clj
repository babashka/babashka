#!/usr/bin/env bb
;; Extracts the assertions of maven-resolver's GenericVersionTest.java and
;; version-comparison.csv into version-cases.edn: [:lt a b], [:eq a b],
;; [:gt a b] and [:sequence v ...].
;; Run: bb script/mvn_oracle/version_cases.clj path/to/GenericVersionTest.java path/to/version-comparison.csv
(require '[clojure.data.csv :as csv]
         '[clojure.string :as str])

(def src (slurp (first *command-line-args*)))

(def comparisons
  (for [[_ a op b] (->> (str/split-lines (slurp (second *command-line-args*)))
                              (remove #(str/starts-with? % "#"))
                              (str/join "\n")
                              csv/read-csv
                              rest)]
    [(keyword (str/lower-case (str/trim op))) (str/trim a) (str/trim b)]))

(def orders
  (for [[_ op a b] (re-seq #"assertOrder\(X_(LT|EQ|GT)_Y, \"([^\"]*)\", \"([^\"]*)\"\)" src)]
    [(keyword (str/lower-case op)) a b]))

(def sequences
  (for [[_ args] (re-seq #"(?s)assertSequence\(([^;]*?)\);" src)]
    (into [:sequence] (map second (re-seq #"\"([^\"]*)\"" args)))))

(let [cases (vec (concat comparisons orders sequences))]
  (spit "script/mvn_oracle/version-cases.edn"
        (str ";; From maven-resolver-util's GenericVersionTest, see version_cases.clj.\n"
             (pr-str cases) "\n"))
  (println (+ (count comparisons) (count orders)) "orders," (count sequences) "sequences"))
