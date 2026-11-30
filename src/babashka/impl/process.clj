(ns babashka.impl.process
  {:no-doc true}
  (:require [babashka.process :as process]
            [babashka.process.pprint]
            [sci.core :as sci :refer [copy-var]]))

(def tns (sci/create-ns 'babashka.process nil))

(def defaults (sci/copy-var process/*defaults* tns))

(defn process* [& args]
  (binding [process/*defaults* @defaults]
    (apply process/process* args)))
(alter-meta! #'process* merge (select-keys (meta #'process/process*) [:doc :arglists]))

(defn process [& args]
  (binding [process/*defaults* @defaults]
    (apply process/process args)))
(alter-meta! #'process merge (select-keys (meta #'process/process) [:doc :arglists]))

(defn pb [& args]
  (binding [process/*defaults* @defaults]
    (apply process/pb args)))
(alter-meta! #'pb merge (select-keys (meta #'process/pb) [:doc :arglists]))

(defn sh [& args]
  (binding [process/*defaults* @defaults]
    (apply process/sh args)))
(alter-meta! #'sh merge (select-keys (meta #'process/sh) [:doc :arglists]))

(defn shell [& args]
  (binding [process/*defaults* @defaults]
    (apply process/shell args)))
(alter-meta! #'shell merge (select-keys (meta #'process/shell) [:doc :arglists]))

(defn exec [& args]
  (binding [process/*defaults* @defaults]
    (apply process/exec args)))
(alter-meta! #'exec merge (select-keys (meta #'process/exec) [:doc :arglists]))

(def process-namespace
  (merge (sci/copy-ns babashka.process tns
                      {:exclude [*defaults* process process* pb sh shell exec]})
         {'*defaults* defaults
          'process (copy-var process tns)
          'process* (copy-var process* tns)
          'pb (copy-var pb tns)
          'sh (copy-var sh tns)
          'shell (copy-var shell tns)
          'exec (copy-var exec tns)}))
