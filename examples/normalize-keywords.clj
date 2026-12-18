(ns normalize-keywords
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.edn :as edn]
            [rewrite-clj.node :as node]
            [rewrite-clj.zip :as z]))

(def code (first *command-line-args*))

(defn findings [file-path]
  (->> (p/shell {:out :string :continue true}
                "clj-kondo" "--config" "{:output {:format :edn :analysis {:keywords true}}}"
                "--lint" file-path)
       :out
       edn/read-string
       :analysis
       :keywords
       (filter (some-fn :alias :auto-resolved))
       (sort-by (juxt :row :col))
       (partition-by (juxt :row :col))
       (map first)
       seq))

(defn finding->keyword [{:keys [:ns :name]}]
  (keyword (str ns) (str name)))

(defn remove-locs [zloc findings]
  (loop [zloc zloc
         findings (seq findings)]
    (if findings
      (let [{:keys [:row :col] :as finding} (first findings)
            node (z/node zloc)
            m (meta node)]
        (if (and (= row (:row m))
                 (= col (:col m)))
          (let [k (finding->keyword finding)
                zloc (z/replace zloc (node/coerce k))]
            (recur zloc (next findings)))
          (recur (z/next zloc) findings)))
      (str (z/root zloc)))))

(doseq [f (if (fs/directory? code)
            (fs/glob code "**.{clj,cljc,cljd,cljs,cljx}")
            [code])
        :let [file-path (str f)]]
  (when-let [findings' (findings file-path)]
    (prn (format "Rewriting %s" file-path))
    (spit file-path (remove-locs (z/of-file file-path) findings'))))
