#!/usr/bin/env bb
;; babashka.impl.mvn.http on file: repositories: encoded and bare paths, misses.
;; Run: ./bb -cp resources/src/babashka script/mvn_oracle/http_test.clj
(ns http-test
  (:require [babashka.fs :as fs]
            [babashka.http-client :as http-client]
            [babashka.impl.mvn.http :as http]
            [clojure.string :as str]
            [clojure.test :as t :refer [deftest is testing]]
            [org.httpkit.server :as server]))

(deftest file-url-test
  (fs/with-temp-dir [dir {}]
    (let [repo (fs/file dir "my repo")
          f (fs/file repo "a" "b.pom")]
      (fs/create-dirs (fs/parent f))
      (spit f "<project/>")
      (testing "a well-formed URL with the space encoded"
        (is (= "<project/>" (http/fetch-checksum-text (str (.toURI (fs/file repo)) "a/b.pom") {}))))
      (testing "the same URL with a bare space, as a user types it in :mvn/repos"
        (is (= "<project/>" (http/fetch-checksum-text (str "file://" repo "/a/b.pom") {}))))
      (testing "a miss is nil, not an error"
        (is (nil? (http/fetch-checksum-text (str "file://" repo "/a/nope.pom") {}))))
      (testing "download! keeps the encoding too"
        (let [dest (fs/file dir "out.pom")]
          (is (= (str dest) (http/download! (str (.toURI (fs/file repo)) "a/b.pom") dest {:checksum :ignore})))
          (is (str/includes? (slurp dest) "project")))))))

(defn- gzip [s]
  (let [out (java.io.ByteArrayOutputStream.)]
    (with-open [zip (java.util.zip.GZIPOutputStream. out)]
      (.write zip (.getBytes ^String s "UTF-8")))
    (java.io.ByteArrayInputStream. (.toByteArray out))))

(defn- with-redirecting-repo
  "Calls f with a function of a file and options.
  The function returns the contents of the file and the requests as [server file token authorization]."
  [f]
  (let [seen (atom [])
        ports (atom {})
        start (fn [id]
                (let [stop (server/run-server
                            (fn [{:keys [uri headers]}]
                              (swap! seen conj [id uri (get headers "job-token") (get headers "authorization")])
                              (let [url #(str "http://" %1 ":" (get @ports %2) %3)
                                    location (get {[:repo "/same.pom"] "/a.pom"
                                                   [:repo "/port.pom"] (url "localhost" :other "/a.pom")
                                                   [:repo "/host.pom"] (url "127.0.0.1" :other "/a.pom")
                                                   [:repo "/back.pom"] (url "localhost" :other "/back.pom")
                                                   [:other "/back.pom"] (url "LOCALHOST" :repo "/a.pom")
                                                   [:repo "/4.pom"] "/3.pom"
                                                   [:repo "/3.pom"] "/2.pom"
                                                   [:repo "/2.pom"] "/same.pom"
                                                   [:repo "/5.pom"] "/4.pom"
                                                   [:repo "/two.pom"] ["/a.pom" "/same.pom"]
                                                   [:repo "/gzip.pom"] "/a.pom"}
                                                  [id uri])]
                                (cond
                                  location {:status 302 :body "moved"
                                            :headers (cond-> {"Location" location}
                                                       (= "/gzip.pom" uri) (assoc "Content-Encoding" "gzip"))}
                                  (= "/gzipped.pom" uri) {:status 200 :body (gzip "pom")
                                                          :headers {"Content-Encoding" "gzip"}}
                                  :else {:status 200 :body "pom"})))
                            {:port 0 :legacy-return-value? false})]
                  (swap! ports assoc id (server/server-port stop))
                  stop))
        servers (mapv start [:repo :other])]
    (try
      (f (fn [file opts]
           (reset! seen [])
           [(http/fetch-checksum-text (str "http://localhost:" (:repo @ports) file) (merge {:repo-id "r"} opts))
            @seen]))
      (finally (run! server/server-stop! servers)))))

(deftest redirect-headers-test
  (with-redirecting-repo
    (fn [fetch]
      (let [opts {:headers {"Job-Token" "secret"} :auth ["u" "p"]}
            basic "Basic dTpw"
            property "aether.transport.http.originScopedHeaders"]
        (testing "a redirect to the same origin keeps the configured headers"
          (is (= ["pom" [[:repo "/same.pom" "secret" basic] [:repo "/a.pom" "secret" basic]]]
                 (fetch "/same.pom" opts))))
        (testing "a redirect to another port drops the configured headers"
          (is (= ["pom" [[:repo "/port.pom" "secret" basic] [:other "/a.pom" nil nil]]]
                 (fetch "/port.pom" opts))))
        (testing "a redirect to another host drops the configured headers"
          (is (= ["pom" [[:repo "/host.pom" "secret" basic] [:other "/a.pom" nil nil]]]
                 (fetch "/host.pom" opts))))
        (testing "a redirect back to the repository restores the configured headers"
          (is (= ["pom" [[:repo "/back.pom" "secret" basic] [:other "/back.pom" nil nil] [:repo "/a.pom" "secret" basic]]]
                 (fetch "/back.pom" opts))))
        (doseq [[property value token] [[property "false" "secret"]
                                        [(str property ".r") "false" "secret"]
                                        [(str property ".x") "false" nil]
                                        [property "true" nil]]]
          (testing (str property "=" value)
            (System/setProperty property value)
            (try
              (is (= ["pom" [[:repo "/host.pom" "secret" "Bearer t"] [:other "/a.pom" token (when token "Bearer t")]]]
                     (fetch "/host.pom" {:headers {"Job-Token" "secret" "Authorization" "Bearer t"}})))
              (is (= ["pom" [[:repo "/host.pom" "secret" basic] [:other "/a.pom" token nil]]]
                     (fetch "/host.pom" opts)))
              (finally (System/clearProperty property)))))))))

(deftest redirect-without-headers-test
  (with-redirecting-repo
    (fn [fetch]
      (testing "a redirect to the same origin keeps the credentials"
        (is (= ["pom" [[:repo "/same.pom" nil "Basic dTpw"] [:repo "/a.pom" nil "Basic dTpw"]]]
               (fetch "/same.pom" {:auth ["u" "p"]}))))
      (testing "a redirect to another host drops the credentials"
        (is (= ["pom" [[:repo "/host.pom" nil "Basic dTpw"] [:other "/a.pom" nil nil]]]
               (fetch "/host.pom" {:auth ["u" "p"]}))))
      (testing "a redirect with 2 Location headers uses the first one"
        (is (= ["/two.pom" "/a.pom"] (map second (second (fetch "/two.pom" {}))))))
      (testing "a redirect with Content-Encoding gzip and a plain body succeeds"
        (is (= "pom" (first (fetch "/gzip.pom" {})))))
      (testing "HTTP 200 with Content-Encoding gzip returns the unpacked file"
        (is (= "pom" (first (fetch "/gzipped.pom" {})))))
      (testing "a request follows 4 redirects"
        (is (= ["/4.pom" "/3.pom" "/2.pom" "/same.pom" "/a.pom"]
               (map second (second (fetch "/4.pom" {}))))))
      (testing "a request fails after 4 redirects"
        (is (thrown-with-msg? Exception #"HTTP 302" (fetch "/5.pom" {})))))))

(deftest invalid-redirect-test
  (testing "a redirect to an invalid URL fails and closes the response body"
    (let [closed (atom 0)
          body (proxy [java.io.InputStream] []
                 (read ([] -1) ([_] -1) ([_ _ _] -1))
                 (close [] (swap! closed inc)))]
      (with-redefs [http-client/request (fn [_] {:status 302 :headers {"location" "http://exa mple/x"} :body body})]
        (is (thrown-with-msg? Exception #"Could not transfer .*Illegal character"
                              (http/fetch-checksum-text "http://localhost/a.pom" {:repo-id "r"})))
        (is (= 1 @closed))))))

(let [{:keys [fail error]} (t/run-tests 'http-test)]
  (System/exit (if (zero? (+ fail error)) 0 1)))
