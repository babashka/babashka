#!/usr/bin/env bb

;; NOTE
;;
;; For more information on the current scene on support for
;; particular GraalVM versions, look here: https://www.graalvm.org/downloads/
;;
;; There are 4 CE(Community Editions) being supported by GraalVM
;; GraalVM Community Edition 20.1.0 based on OpenJDK 8u252
;; GraalVM Community Edition 20.1.0 based on OpenJDK 11.0.7
;; GraalVM Community Edition 19.3.2 based on OpenJDK 8u252
;; GraalVM Community Edition 19.3.2 based on OpenJDK 11.0.7
;;
;; Currently we use GraalVM java19-20.1.0

(ns bump-graal-version
  (:require [babashka.http-client :as http]
            [cheshire.core :as json]
            [clojure.string :as str]
            [clojure.tools.cli :as cli]))

(defn display-help []
  (println (->> [""
                 "This is a script that should be run when you'd"
                 "you'd like to bump the GraalVM/java version for bb."
                 ""
                 "The following options are available:"
                 "(-g, --graal)  - to specify the GraalVM version"
                 "(-j, --java)   - to specify the java version"
                 ""
                 "Use it by providing one or 2 command line arguments"
                 "i.e the version you'd want to upgrade it to and/or the java version"
                 ""
                 "./bump_graal_version.clj -g 19.3.2 (the new version)"
                 "or"
                 "./bump_graal_version.clj -g 19.3.2 --java java19"
                 "(for GraalVM java19-19.3.2)"
                 ""]
                (str/join \newline))))

(def files-to-edit
  ["Dockerfile"
   "doc/dev.md"
   "doc/build.md"
   ".github/workflows/build.yml"
   ".github/workflows/build-windows.yml"
   ".circleci/script/gen_ci.clj"
   "project.clj"
   "script/bump_graal_version.clj"
   "script/install-graalvm"
   ])

;; We might have to keep changing these from
;; time to time whenever the version is bumped
;;
;; OR
;;
;; We could have them as environment variables
(def current-graal-version "25.6.5.1")

(def cl-options
  [["-g" "--graal VERSION" "graal version"]
   ["-j" "--java VERSION" "java version"]
   ["-h" "--help"]])

(def cl-args
  (:options (cli/parse-opts *command-line-args* cl-options)))

(defn is-valid-bump?
  [_version _valid-bumps]
  true)

(defn replace-current
  [file current new]
  (let [file-contents (slurp file)]
    (str/replace file-contents current new)))

(defn bump-current
  [current new]
  (doseq [file files-to-edit]
    (let [exec-res (replace-current file current new)]
      (try (spit file exec-res)
           (catch Exception e (str "There was an error: " (.getMessage e)))
           (finally
             (println "Done with : " file))))))

(defn print-artifacts
  "Prints the url and sha256 of each Linux build of version, for script/install-graalvm."
  [version]
  (doseq [arch ["amd64" "aarch64"]
          :let [resp (http/get "https://gds.oracle.com/api/20220101/artifacts"
                               {:query-params {"productId" "D53FAE8052773FFAE0530F15000AA6C6"
                                               "displayName" "Oracle GraalVM"
                                               "status" "PUBLISHED"
                                               "metadata" ["isBase:True" "edition:ee" "os:linux"
                                                           (str "arch:" arch) (str "version:" version)]}})]
          {:keys [id checksum]} (:items (json/parse-string (:body resp) true))]
    (println (str "linux-" arch) (str "https://gds.oracle.com/api/20220101/artifacts/" id "/content") checksum)))

(defn show-error
  [err-version]
  (println "This is not a valid version: " err-version))

(defn exec-script
  [args]
  (when (empty? args)
    (display-help))
  (let [new-graal-version (:graal args)]
    (when (not (nil? new-graal-version))
      (if (is-valid-bump? new-graal-version nil)
        (do
          (println "Performing Graal bump...")
          (bump-current current-graal-version new-graal-version)
          (println "Update the urls and checksums in script/install-graalvm:")
          (print-artifacts new-graal-version))
        (show-error new-graal-version)))))

(exec-script cl-args)
