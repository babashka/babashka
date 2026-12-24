#!/usr/bin/env bb
;; Downloads from https repositories through a proxy that requires Basic auth.
;; Run: ./bb -cp resources/src/babashka script/mvn_oracle/proxy_tunnel_test.clj
(ns proxy-tunnel-test
  (:require [babashka.http-client :as http-client]
            [babashka.impl.mvn.http :as http]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :as t :refer [deftest is testing]])
  (:import [java.net InetAddress ServerSocket Socket]
           [java.security KeyStore]
           [javax.net.ssl KeyManagerFactory SSLContext SSLSocket]))

;; keytool -genkeypair -alias repo -keyalg EC -groupname secp256r1 -validity 36500 -dname CN=repo.invalid -ext SAN=dns:repo.invalid,dns:cdn.invalid,dns:repo.1a,dns:cdn.1a -storetype PKCS12 -storepass changeit
(def key-store "script/mvn_oracle/proxy-tunnel-test.p12")

(System/setProperty "javax.net.ssl.trustStore" key-store)
(System/setProperty "javax.net.ssl.trustStorePassword" "changeit")
(System/setProperty "javax.net.ssl.trustStoreType" "PKCS12")

(def user "proxyuser")

;; proxyuser:tunnelpw
(def proxy-auth "Basic cHJveHl1c2VyOnR1bm5lbHB3")

(def ^:private server-context
  (delay
    (let [password (.toCharArray "changeit")
          ks (KeyStore/getInstance "PKCS12")
          kmf (KeyManagerFactory/getInstance (KeyManagerFactory/getDefaultAlgorithm))]
      (with-open [in (io/input-stream key-store)]
        (.load ks in password))
      (.init kmf ks password)
      (doto (SSLContext/getInstance "TLS")
        (.init (.getKeyManagers kmf) nil nil)))))

(defn- read-head
  "Returns the request line and a map of the headers, or nil at the end of in."
  [in]
  (let [read-line* (fn []
                     (loop [sb (StringBuilder.)]
                       (let [c (.read in)]
                         (cond
                           (= 10 c) (str/trimr (str sb))
                           (neg? c) nil
                           :else (recur (.append sb (char c)))))))]
    (when-let [line (read-line*)]
      [line (into {}
                  (map (fn [l] (let [[k v] (str/split l #":\s*" 2)] [(str/lower-case k) v])))
                  (take-while seq (repeatedly read-line*)))])))

(defn- write-response [out {:keys [status headers body]}]
  (let [bs (.getBytes (str body) "UTF-8")]
    (.write out (.getBytes (str "HTTP/1.1 " status " x\r\n"
                                (apply str (map (fn [[k v]] (str k ": " v "\r\n")) headers))
                                "Content-Length: " (alength bs) "\r\n\r\n")
                           "UTF-8"))
    (.write out bs)
    (.flush out)))

(defn- serve-tunnel [^Socket s requests refusals handler]
  (let [[line headers] (read-head (.getInputStream s))
        authority (second (str/split line #" "))
        refusal (ffirst (swap-vals! refusals rest))]
    (swap! requests conj {:connect authority :auth (get headers "proxy-authorization")})
    (cond
      refusal
      (write-response (.getOutputStream s) refusal)
      (not= proxy-auth (get headers "proxy-authorization"))
      (write-response (.getOutputStream s)
                      {:status 407 :headers {"Proxy-Authenticate" "Basic realm=\"proxy\""}})
      :else
      (do
        (.write (.getOutputStream s) (.getBytes "HTTP/1.1 200 OK\r\n\r\n"))
        (with-open [^SSLSocket tls (.createSocket (.getSocketFactory @server-context) s nil true)]
          (.setUseClientMode tls false)
          (loop []
            (when-let [[line headers] (read-head (.getInputStream tls))]
              (let [[method uri] (str/split line #" ")
                    request {:method method :url (str "https://" (str/replace authority ":443" "") uri)
                             :authorization (get headers "authorization") :token (get headers "job-token")}]
                (swap! requests conj request)
                (write-response (.getOutputStream tls) (cond-> (handler request) (= "HEAD" method) (dissoc :body)))
                (recur)))))))))

(defn- with-tunnel-proxy
  "Calls f with the port of a proxy that requires proxyuser:tunnelpw and an atom of its requests.
  handler answers the requests inside the tunnel.
  refusals are the first responses to CONNECT."
  [{:keys [handler refusals]} f]
  (let [ss (ServerSocket. 0 50 (InetAddress/getLoopbackAddress))
        requests (atom [])
        refusals (atom refusals)]
    (future
      (try
        (while true
          (let [s (.accept ss)]
            (future
              (try (serve-tunnel s requests refusals handler)
                   (catch java.io.IOException _)
                   (finally (.close s))))))
        (catch java.net.SocketException _)))
    (try
      (f (.getLocalPort ss) requests)
      (finally (.close ss)))))

(defn- tunnel-opts [port]
  {:proxy {:host "127.0.0.1" :port port :username user :password "tunnelpw"}
   :label "a.pom" :repo-id "tunneled"})

(defn- proxied-get [port]
  (:status (http-client/get "https://repo.invalid/a.pom"
                            {:throw false
                             :client (http-client/client {:proxy {:host "127.0.0.1" :port port}
                                                          :authenticator {:user user :pass "tunnelpw"}})})))

(deftest tunnel-test
  (with-tunnel-proxy
    {:handler (fn [{:keys [url]}]
                (if (= "https://repo.invalid/a.pom" url)
                  {:status 200 :body "pom"}
                  {:status 404 :body "missing"}))}
    (fn [port requests]
      (testing "a JDK client used before the resolver does not prevent a download"
        (is (= 407 (proxied-get port)))
        (is (= "pom" (http/fetch-checksum-text "https://repo.invalid/a.pom" (tunnel-opts port)))))
      (testing "the resolver does not change which credentials a JDK client sends"
        (is (= 407 (proxied-get port)))
        (is (nil? (System/getProperty "jdk.http.auth.tunneling.disabledSchemes"))))
      (testing "an HTTPS:// repository URL goes through the tunnel"
        (is (= "pom" (http/fetch-checksum-text "HTTPS://repo.invalid/a.pom" (tunnel-opts port)))))
      (testing "HTTP 404 reports an absent file"
        (is (nil? (http/fetch-checksum-text "https://repo.invalid/b.pom" (tunnel-opts port)))))
      (testing "sequential requests share a tunnel"
        (is (= 1 (count (filter #(= proxy-auth (:auth %)) @requests)))))
      (testing "20 parallel requests return the file"
        (is (= (repeat 20 "pom")
               (doall (pmap (fn [_] (http/fetch-checksum-text "https://repo.invalid/a.pom" (tunnel-opts port)))
                            (range 20)))))))))

(deftest tunnel-redirect-test
  (with-tunnel-proxy
    {:handler (fn [{:keys [url]}]
                (case url
                  "https://repo.invalid/same.pom" {:status 302 :headers {"Location" "/a.pom"}}
                  "https://repo.invalid/upper.pom" {:status 302 :headers {"Location" "HTTPS://repo.invalid/a.pom"}}
                  "https://repo.invalid/port.pom" {:status 302 :headers {"Location" "https://repo.invalid:443/a.pom"}}
                  "https://repo.1a/r.pom" {:status 302 :headers {"Location" "https://cdn.1a/a.pom"}}
                  "https://repo.invalid/other.pom" {:status 302 :headers {"Location" "https://cdn.invalid/a.pom"}}
                  "https://repo.invalid/http.pom" {:status 302 :headers {"Location" "http://repo.invalid/a.pom"}}
                  "https://repo.invalid/loop.pom" {:status 302 :headers {"Location" "/loop.pom"}}
                  {:status 200 :body "pom"}))}
    (fn [port requests]
      (let [fetch (fn [file]
                    (reset! requests [])
                    (http/fetch-checksum-text (str "https://repo.invalid/" file)
                                (assoc (tunnel-opts port) :auth ["u" "p"])))
            seen (fn [] (keep (fn [{:keys [url authorization]}] (when url [url authorization])) @requests))]
        (testing "a redirect to the same host keeps the repository credentials"
          (is (= "pom" (fetch "same.pom")))
          (is (= [["https://repo.invalid/same.pom" "Basic dTpw"] ["https://repo.invalid/a.pom" "Basic dTpw"]] (seen))))
        (testing "a redirect from https:// to HTTPS:// on the same host keeps the repository credentials"
          (is (= "pom" (fetch "upper.pom")))
          (is (= [["https://repo.invalid/upper.pom" "Basic dTpw"] ["https://repo.invalid/a.pom" "Basic dTpw"]] (seen))))
        (testing "a redirect to port 443 on the same host keeps the repository credentials"
          (is (= "pom" (fetch "port.pom")))
          (is (= [["https://repo.invalid/port.pom" "Basic dTpw"] ["https://repo.invalid/a.pom" "Basic dTpw"]] (seen))))
        (testing "a redirect from repo.1a to cdn.1a drops the repository credentials and the configured headers"
          (reset! requests [])
          (is (= "pom" (http/fetch-checksum-text "https://repo.1a/r.pom"
                                                 (assoc (tunnel-opts port) :auth ["u" "p"] :headers {"Job-Token" "secret"}))))
          (is (= [["https://repo.1a/r.pom" "Basic dTpw" "secret"] ["https://cdn.1a/a.pom" nil nil]]
                 (keep (fn [{:keys [url authorization token]}] (when url [url authorization token])) @requests))))
        (testing "a redirect to another host drops the repository credentials"
          (is (= "pom" (fetch "other.pom")))
          (is (= [["https://repo.invalid/other.pom" "Basic dTpw"] ["https://cdn.invalid/a.pom" nil]] (seen))))
        (testing "a redirect to another host drops the configured headers"
          (reset! requests [])
          (is (= "pom" (http/fetch-checksum-text "https://repo.invalid/other.pom"
                                                 (assoc (tunnel-opts port) :headers {"Job-Token" "secret"}))))
          (is (= [["https://repo.invalid/other.pom" "secret"] ["https://cdn.invalid/a.pom" nil]]
                 (keep (fn [{:keys [url token]}] (when url [url token])) @requests))))
        (testing "a redirect to http fails"
          (is (thrown-with-msg? Exception #"HTTP 302" (fetch "http.pom"))))
        (testing "an endless redirect fails after 5 requests"
          (is (thrown-with-msg? Exception #"HTTP 302" (fetch "loop.pom")))
          (is (= 5 (count (seen)))))))))

(defn- fetch-with-refusals
  "Returns the file or the error message with PORT as the port of the proxy, and the number of CONNECT requests.
  interval is the retry interval in milliseconds."
  [refusals interval]
  (System/setProperty "aether.transport.http.retryHandler.interval" (str interval))
  (try
    (with-tunnel-proxy
      {:refusals refusals :handler (fn [_] {:status 200 :body "pom"})}
      (fn [port requests]
        [(try (http/fetch-checksum-text "https://repo.invalid/a.pom" (tunnel-opts port))
              (catch Exception e (str/replace (ex-message e) (str port) "PORT")))
         (count (filter :connect @requests))]))
    (finally (System/clearProperty "aether.transport.http.retryHandler.interval"))))

(deftest tunnel-refusal-test
  (doseq [status [403 407 500]]
    (testing (str "HTTP " status " to CONNECT fails after 1 request")
      (is (= [(str "HTTP " status " for https://repo.invalid/a.pom from proxy 127.0.0.1:PORT") 1]
             (fetch-with-refusals [{:status status}] 0)))))
  (doseq [status [429 502 503 504]]
    (testing (str "HTTP " status " to CONNECT opens another tunnel")
      (is (= ["pom" 2] (fetch-with-refusals [{:status status}] 0))))
    (testing (str "HTTP " status " to every CONNECT fails after 4 requests")
      (is (= [(str "HTTP " status " for https://repo.invalid/a.pom from proxy 127.0.0.1:PORT") 4]
             (fetch-with-refusals (repeat 4 {:status status}) 0)))))
  (testing "Retry-After of a refusal takes precedence over the retry interval"
    (is (= ["pom" 2]
           (fetch-with-refusals [{:status 503 :headers {"Retry-After" "0"}}] 400000))))
  (testing "a redirect from the proxy is not followed"
    (is (= ["HTTP 302 for https://repo.invalid/a.pom from proxy 127.0.0.1:PORT" 1]
           (fetch-with-refusals [{:status 302 :headers {"Location" "https://cdn.invalid/a.pom"}}] 0)))))

(deftest repository-status-test
  (testing "HTTP 403 from the repository reports the URL without the proxy"
    (with-tunnel-proxy
      {:handler (fn [_] {:status 403})}
      (fn [port _]
        (is (thrown-with-msg? Exception #"HTTP 403 for https://repo.invalid/a.pom$"
                              (http/fetch-checksum-text "https://repo.invalid/a.pom" (tunnel-opts port))))))))

(deftest tunnel-failure-test
  (with-tunnel-proxy
    {:handler (fn [_] {:status 200 :body "pom"})}
    (fn [port requests]
      (testing "a wrong password is sent once"
        (is (thrown-with-msg? Exception #"HTTP 407 for https://repo.invalid/a.pom from proxy 127.0.0.1:\d+$"
                              (http/fetch-checksum-text "https://repo.invalid/a.pom"
                                          (assoc-in (tunnel-opts port) [:proxy :password] "wrong"))))
        (is (= 1 (count @requests))))
      (testing "a certificate for another host fails"
        (is (thrown-with-msg? Exception #"wrong.invalid"
                              (http/fetch-checksum-text "https://wrong.invalid/a.pom" (tunnel-opts port))))
        (is (not-any? :url @requests))))))

(let [{:keys [fail error]} (t/run-tests 'proxy-tunnel-test)]
  (shutdown-agents)
  (System/exit (if (zero? (+ fail error)) 0 1)))
