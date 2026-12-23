(ns babashka.impl.mvn.env
  "The environment of the resolve. A resolve can run with an environment
  of its own, given through :env and :extra-env on babashka.deps/add-deps,
  so the process environment is only the default."
  {:no-doc true}
  (:require [babashka.fs :as fs]))

(def getenv
  "Returns the value of the environment variable name, or nil."
  (fn [name] (System/getenv name)))

(defn user-conf-file
  "Returns the path of file-name in the directory from the system property maven.user.conf, or in ~/.m2 by default."
  [file-name]
  (str (if-let [dir (System/getProperty "maven.user.conf")]
         (fs/path dir file-name)
         (fs/path (System/getProperty "user.home") ".m2" file-name))))
