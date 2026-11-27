(ns test.classpath-pod
  "Minimal fake pod executable used by babashka tests for classpath manifest
  discovery (babashka#1291). Speaks the pod protocol over stdin/stdout in EDN
  format and exposes the test.classpath-pod namespace."
  (:refer-clojure :exclude [read read-string])
  (:require [bencode.core :as bencode]
            [clojure.edn :as edn])
  (:import [java.io PushbackInputStream])
  (:gen-class))

(defn- write [v]
  (bencode/write-bencode System/out v)
  (flush))

(defn- read-string [^"[B" v]
  (String. v))

(defn- run-pod []
  (let [in (PushbackInputStream. System/in)]
    (loop []
      (let [message (try (bencode/read-bencode in)
                         (catch java.io.EOFException _
                           ::EOF))]
        (when-not (identical? ::EOF message)
          (let [op (keyword (read-string (get message "op")))]
            (case op
              :describe
              (do (write {"format" "edn"
                          "namespaces"
                          [{"name" "test.classpath-pod"
                            "vars" [{"name" "greet"}]}]
                          "ops" {"shutdown" {}}})
                  (recur))
              :invoke
              (let [var (symbol (read-string (get message "var")))
                    id (get message "id")
                    args (some-> (get message "args") read-string edn/read-string)]
                (case var
                  test.classpath-pod/greet
                  (write {"value" (pr-str (str "hello from classpath pod, args: "
                                               (pr-str args)))
                          "id" id
                          "status" ["done"]}))
                (recur))
              :shutdown (System/exit 0))))))))

(defn -main [& _args]
  (if (= "true" (System/getenv "BABASHKA_POD"))
    (run-pod)
    (do (binding [*out* *err*]
          (println "test.classpath-pod is a pod; load it via babashka.pods"))
        (System/exit 1))))
