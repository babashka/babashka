#!/usr/bin/env bb

;; Usage: examples/sqlite.clj <paths>

(require '[babashka.deps :as deps]
         '[babashka.process :as p]
         '[clojure.edn :as edn]
         '[clojure.pprint :refer [print-table]])

(deps/add-deps '{:deps {io.github.babashka/babashka.sqlite
                        {:git/sha "54ec86f48144f88c5fe2722ea3a8737f28cc22e7"}}})

(require '[babashka.sqlite :as sq])

(defn analysis [paths]
  (-> (apply p/shell {:out :string :continue true}
             "clj-kondo" "--config" "{:output {:format :edn :analysis true}}"
             "--lint" paths)
      :out
      edn/read-string
      :analysis))

(defn analysis->db! [db {:keys [var-definitions var-usages]}]
  (sq/execute! db "create table vars (ns text, name text, filename text, row int, col int)")
  (sq/execute! db "create table var_usages (\"from\" text, \"to\" text, name text, filename text, row int, col int)")
  (sq/with-transaction db
    (doseq [{:keys [ns name filename row col]} var-definitions]
      (sq/execute! db ["insert into vars values (?, ?, ?, ?, ?)"
                       (str ns) (str name) filename row col]))
    (doseq [{:keys [from to name filename row col]} var-usages]
      (sq/execute! db ["insert into var_usages values (?, ?, ?, ?, ?, ?)"
                       (str from) (str to) (str name) filename row col]))))

(def unused-vars "
select distinct * from vars v
where (v.ns, v.name) not in
(select vu.\"to\", vu.name from var_usages vu)")

(sq/with-conn [db nil]
  (analysis->db! db (analysis *command-line-args*))
  (print-table (sq/query db unused-vars)))
