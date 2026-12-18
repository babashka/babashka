#!/usr/bin/env bb

;; to run with clojure: clojure -Sdeps '{:deps {babashka/fs {:mvn/version "0.5.35"} org.babashka/cli {:mvn/version "0.12.92"}}}' -M examples/tree.clj src
;; to run with babashka: examples/tree.clj src

(ns tree
  "Tree command, inspired by https://github.com/lambdaisland/birch."
  (:require [babashka.cli :as cli]
            [babashka.fs :as fs]))

(def I-branch "│   ")

(def T-branch "├── ")

(def L-branch "└── ")

(def SPACER   "    ")

(defn file-tree
  [path]
  (let [dir? (fs/directory? path)]
    (cond->
     {:name (str (fs/file-name path))
      :type (if dir? "directory" "file")}
      dir? (assoc :contents
                  (map file-tree (fs/list-dir path))))))

(defn render-tree
  [{:keys [:name :contents]}]
  (cons name
        (mapcat
         (fn [child index]
           (let [subtree (render-tree child)
                 last? (= index (dec (count contents)))
                 prefix-first (if last? L-branch T-branch)
                 prefix-rest  (if last? SPACER I-branch)]
             (cons (str prefix-first (first subtree))
                   (map #(str prefix-rest %) (next subtree)))))
         contents
         (range))))

(defn stats
  [file-tree]
  (apply merge-with +
         {:total 1
          :directories (case (:type file-tree)
                         "directory" 1
                         0)}
         (map stats (:contents file-tree))))

(def spec {:edn {:desc "Output tree as EDN" :alias :E :coerce :boolean}})

(defn -main [& args]
  (let [{:keys [opts args]} (cli/parse-args args {:spec spec})
        path (fs/path (or (first args) "."))
        tree (file-tree path)
        {:keys [total directories]}
        (stats tree)]
    (if (:edn opts)
      (prn tree)
      (do
        (doseq [l (render-tree tree)]
          (println l))
        (println)
        (println
         (str directories " directories, " (- total directories) " files"))))))

(apply -main *command-line-args*)

;;;; Scratch

(comment
  (-main "src" "-e" "-c"))
