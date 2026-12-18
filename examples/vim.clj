#!/usr/bin/env bb
(require '[babashka.fs :as fs]
         '[babashka.process :as p])

(defn vim [file]
  (p/shell "vim" file))

(def readme
  (let [f "README.md"]
    (when-not (fs/exists? f)
      (vim f))
    (slurp f)))

(println readme)
