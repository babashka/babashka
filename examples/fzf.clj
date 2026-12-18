(require '[babashka.process :as p])

(defn fzf [s]
  (:out @(p/process {:in s :err :inherit :out :string} "fzf" "-m")))

(fzf (slurp *in*))
