#!/usr/bin/env bb

(ns image-viewer
  (:require [babashka.cli :as cli]
            [babashka.fs :as fs]
            [clojure.java.browse :as browse]
            [clojure.string :as str]
            [org.httpkit.server :as server])
  (:import [java.net URLDecoder URLEncoder]))

(def opts (cli/parse-opts *command-line-args*
                          {:spec {:port {:desc "Port for HTTP server" :alias :p :default 8090 :coerce :long}
                                  :dir {:desc "Directory to scan for images" :alias :d :default "."}}}))
(def port (:port opts))
(def dir (:dir opts))

(def image-exts #{"jpg" "jpeg" "png" "gif" "svg"})

(def images
  (->> (fs/glob dir "**")
       (filter #(and (fs/regular-file? %)
                     (image-exts (some-> (fs/extension %) str/lower-case))))
       vec))

(def image-count (count images))

(defn page [n]
  (let [prev (max 0 (dec n))
        next (min (inc n) (dec image-count))
        file-path (str (fs/canonicalize (nth images n)))
        encoded-file-path (URLEncoder/encode file-path)]
    {:body (format "
<!DOCTYPE html>
<html>
<head>
<meta charset=\"utf-8\"/>
<script>
window.onkeydown=function(e) {
  switch (e.key) {
    case \"ArrowLeft\":
      window.location.href=\"/%s\"; break;
    case \"ArrowRight\":
      window.location.href=\"/%s\"; break;
  }
}
</script>
</head>
<body>
Navigation: use left/right arrow keys
<p>%s</p>
<div>
<img style=\"max-height: 90vh; margin: auto; display: block;\" src=\"assets/%s\"/>
</div>
<div>
</div>
</body>

</html>" prev next file-path encoded-file-path)}))

(server/run-server
 (fn [{:keys [:uri]}]
   (cond
    ;; serve the file
    (str/starts-with? uri "/assets")
      (let [f (fs/file (-> (str/replace uri "assets" "")
                            (URLDecoder/decode)))]
        {:body f})
    ;; serve html
    (re-matches #"/[0-9]+" uri)
      (let [n (-> (str/replace uri "/" "")
                  (Integer/parseInt))]
        (page n))
    ;; favicon.ico, etc
    :else
      {:status 404}))
 {:port port})

(browse/browse-url (format "http://localhost:%s/0" port))

@(promise)
