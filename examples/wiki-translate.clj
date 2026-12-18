#!/usr/bin/env bb
;; by Janne Himanka shared on Clojurians Slack
(require '[babashka.http-client :as http])
(import '[java.net URLDecoder]
        '[org.jsoup Jsoup])

(defn wiki-title [href]
  (URLDecoder/decode (last (.split href "/wiki/")) "UTF-8"))

(let [url (str "https://en.wikipedia.org/wiki/" (first *command-line-args*))
      doc (Jsoup/parse (:body (http/get url)))]
  (if (.selectFirst doc "#disambigbox")
    (doseq [a (.select doc ".mw-parser-output li > a[href*=/wiki/]")]
      (println (wiki-title (.attr a "href"))))
    (some-> (.selectFirst doc "a[hreflang=nl]") (.attr "href") wiki-title println)))
