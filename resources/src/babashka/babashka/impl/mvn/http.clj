(ns babashka.impl.mvn.http
  "Repository downloads and checksum verification."
  {:no-doc true}
  (:require [babashka.fs :as fs]
            [babashka.http-client :as http]
            [clojure.java.io :as io]
            [clojure.string :as str])
  (:import [java.net InetSocketAddress Proxy Socket URI URL]
           [java.security MessageDigest]
           [java.util Base64]
           [javax.net.ssl HttpsURLConnection SSLContext SSLSocketFactory]))

;; One write per line, so parallel downloads do not interleave words.
(defn- printerrln [& xs]
  (binding [*out* *err*]
    (print (str (str/join " " xs) "\n"))
    (flush)))

(def ^:private clients (atom {}))

(defn- client-for
  "Returns an http client that goes through proxy, or connects directly if proxy is nil.
  follow-redirects is :normal or :never.
  Returns the same client for the same arguments."
  [{:keys [host port] :as proxy} follow-redirects]
  (let [k [proxy follow-redirects]]
    (or (get @clients k)
        (let [client (http/client (if proxy
                                    {:proxy {:host host :port port} :follow-redirects follow-redirects}
                                    (assoc http/default-client-opts :follow-redirects follow-redirects)))]
          (swap! clients assoc k client)
          client))))

(defn- basic-auth-header [user password]
  (str "Basic " (.encodeToString (Base64/getEncoder) (.getBytes (str user ":" password) "UTF-8"))))

(defn- read-response-head
  "Reads from in up to and including the first empty line.
  Returns a map with :status and :headers, or nil if the response is invalid or exceeds 64 KB."
  [^java.io.InputStream in]
  (let [sb (StringBuilder.)]
    (loop []
      (let [c (.read in)]
        (when-not (or (neg? c) (= 65536 (.length sb)))
          (.append sb (char c))
          (if (and (= 10 c) (str/ends-with? sb "\r\n\r\n"))
            (let [[status-line & lines] (str/split-lines (str sb))]
              (when-let [[_ status] (re-find #"^HTTP/\S+ (\d{3})( |$)" status-line)]
                {:status (parse-long status)
                 :headers (into {}
                                (map (fn [line]
                                       (let [[k v] (str/split line #":" 2)]
                                         [(str/lower-case k) (str/trim (str v))])))
                                lines)}))
            (recur)))))))

(defn- open-tunnel
  "Asks the proxy at the other end of socket for a tunnel to target.
  Throws ExceptionInfo with the response as ::refusal if the proxy refuses."
  [^Socket socket ^InetSocketAddress target {:keys [host port username password]}]
  (let [target-host (.getHostString target)
        address (str (if (str/includes? target-host ":") (str "[" target-host "]") target-host)
                     ":" (.getPort target))
        out (.getOutputStream socket)]
    (.write out (.getBytes (str "CONNECT " address " HTTP/1.1\r\n"
                                "Host: " address "\r\n"
                                "Proxy-Authorization: " (basic-auth-header username password) "\r\n\r\n")
                           "ISO-8859-1"))
    (.flush out)
    (let [{:keys [status headers]} (read-response-head (.getInputStream socket))]
      (cond
        (nil? status)
        (throw (java.io.IOException. (str "invalid response to CONNECT from proxy " host ":" port)))
        (not (<= 200 status 299))
        (throw (ex-info (str "proxy " host ":" port " refused a tunnel to " address)
                        {::refusal {:status status :headers (dissoc headers "location") :proxy (str host ":" port)}}))))))

(defn- tunnel-socket [{:keys [host port] :as proxy-config}]
  (proxy [Socket] [Proxy/NO_PROXY]
    (connect
      ([target] (.connect ^Socket this target 0))
      ([target timeout]
       (proxy-super connect (InetSocketAddress. ^String host (int port)) (int timeout))
       (try
         (.setSoTimeout ^Socket this timeout)
         (open-tunnel this target proxy-config)
         (.setSoTimeout ^Socket this 0)
         (catch Throwable e
           (.close ^Socket this)
           (throw e)))))))

(defn- tunnel-socket-factory [proxy-config]
  (let [tls (.getSocketFactory (SSLContext/getDefault))
        ;; HttpsURLConnection calls these arities after a failed tunnel, to connect without the proxy.
        direct #(throw (java.io.IOException. "direct connection not allowed"))]
    (proxy [SSLSocketFactory] []
      (getDefaultCipherSuites [] (.getDefaultCipherSuites tls))
      (getSupportedCipherSuites [] (.getSupportedCipherSuites tls))
      (createSocket
        ([] (tunnel-socket proxy-config))
        ([_host _port] (direct))
        ([a b c d]
         (if (instance? Socket a)
           (.createSocket tls ^Socket a ^String b (int c) (boolean d))
           (direct)))))))

(def ^:private tunnels (atom {}))

(defn- tunnel-for
  "Returns the socket factory for https through proxy, one per proxy for the process, or nil if proxy has no credentials."
  [{:keys [username password] :as proxy}]
  (when (and username password)
    (or (get @tunnels proxy)
        (let [tunnel (tunnel-socket-factory proxy)]
          (get (swap! tunnels #(merge {proxy tunnel} %)) proxy)))))

;; The bundled tools.deps; script/vendor_bundled_sources.clj keeps it current.
(def ^:private tools-deps-version "0.33.1664")

(defn- user-agent
  "Returns the user agent from the system property aether.transport.http.userAgent or
  aether.connector.userAgent, or babashka/<version> tools.deps/<version> by default."
  []
  (or (System/getProperty "aether.transport.http.userAgent")
      (System/getProperty "aether.connector.userAgent")
      (str "babashka/" (or (System/getProperty "babashka.version") "unknown")
           " tools.deps/" tools-deps-version)))

(defn- root-message
  "Returns the message of the innermost cause, or nil."
  [^Throwable e]
  (let [root (loop [t e] (if-let [c (.getCause t)] (recur c) t))]
    (.getMessage root)))

(defn- config-values
  "Returns the values of the system properties key.<repo-id> and key, in that order, skipping unset ones."
  [key repo-id]
  (keep #(System/getProperty %) (cond->> [key] repo-id (cons (str key "." repo-id)))))

(defn- config-long
  "Returns the first numeric value of key.<repo-id> and key, or default if neither is numeric."
  [key repo-id default]
  (or (some parse-long (config-values key repo-id)) default))

(defn- origin-scoped-headers?
  "Returns true if the configured headers of repo-id are sent only to the origin of the repository.
  Reads the system property aether.transport.http.originScopedHeaders, overridable per repository with a .<repo-id> suffix."
  [repo-id]
  (Boolean/parseBoolean (or (first (config-values "aether.transport.http.originScopedHeaders" repo-id)) "true")))

(defn- request-opts
  "Returns request options for a repository's :repo-id, :auth, :proxy and :headers."
  [{:keys [repo-id auth headers] {:keys [username password] :as proxy} :proxy}]
  (let [proxy-auth? (and username password)
        scoped? (and (seq headers) (origin-scoped-headers? repo-id))
        manual? (or proxy-auth? scoped?)]
    (cond-> {:as :stream
             :throw false
             :timeout 120000
             :headers (merge (when-not (some #(.equalsIgnoreCase "User-Agent" ^String %) (keys headers))
                               {"User-Agent" (user-agent)})
                             headers)}
      auth (assoc :basic-auth auth)
      (or proxy manual?) (assoc :client (client-for proxy (if manual? :never :normal)))
      manual? (assoc :manual-redirects true)
      scoped? (assoc :scoped-headers true)
      proxy-auth? (assoc :tunnel (tunnel-for proxy)
                         :proxy-authorization (basic-auth-header username password)))))

(defn- retry-config
  "Returns the :count, :interval, :interval-max and :codes of the retries for repo-id.
  Reads the aether.transport.http.retryHandler system properties, each overridable per repository with a .<repo-id> suffix.
  Throws IllegalArgumentException for a negative number or a code that is not an integer."
  [repo-id]
  (let [prefix "aether.transport.http.retryHandler."
        cnt (config-long (str prefix "count") repo-id 3)
        interval (config-long (str prefix "interval") repo-id 5000)
        interval-max (config-long (str prefix "intervalMax") repo-id 300000)
        codes-key (str prefix "serviceUnavailable")
        codes (or (first (config-values codes-key repo-id)) "429,502,503,504")]
    (doseq [[n v] [["count" cnt] ["interval" interval] ["intervalMax" interval-max]]]
      (when (neg? v)
        (throw (IllegalArgumentException. (str prefix n " value must be >= 0")))))
    {:count cnt
     :interval interval
     :interval-max interval-max
     :codes (into #{}
                  (comp (map str/trim) (remove str/blank?)
                        (map #(or (parse-long %)
                                  (throw (IllegalArgumentException.
                                          (str "Illegal HTTP codes for " codes-key
                                               " (list of integers): " codes))))))
                  (str/split codes #","))}))

(def ^:private http-date-patterns
  ["EEE, dd MMM yyyy HH:mm:ss zzz" "EEE, dd-MMM-yy HH:mm:ss zzz" "EEE MMM d HH:mm:ss yyyy"])

(defn- parse-http-date
  "Returns the epoch milliseconds of an HTTP date, or nil if s does not start with one.
  Reads a two-digit year as 2000 to 2099 and ignores the weekday."
  [s]
  (let [s (if (and (> (count s) 1) (str/starts-with? s "'") (str/ends-with? s "'"))
            (subs s 1 (dec (count s)))
            s)]
    (some (fn [pattern]
            (let [f (doto (java.text.SimpleDateFormat. ^String pattern java.util.Locale/US)
                      (.setTimeZone (java.util.TimeZone/getTimeZone "GMT"))
                      (.set2DigitYearStart (java.util.Date. 946684800000)))
                  pos (java.text.ParsePosition. 0)
                  date (.parse f ^String s pos)]
              (when (pos? (.getIndex pos))
                (.getTime ^java.util.Date date))))
          http-date-patterns)))

(defn- retry-wait
  "Returns the milliseconds to wait before attempt n+1 of a request, at most :interval-max.
  retry-after is the Retry-After header in seconds or as an HTTP date, or nil if absent.
  Without a readable retry-after the wait is n times :interval."
  [retry-after n {:keys [interval interval-max]}]
  (min interval-max
       (or (when retry-after
                   (if (str/includes? retry-after ":")
                     (some-> (parse-http-date retry-after) (- (System/currentTimeMillis)) (max 0))
                     (some-> (parse-long retry-after) (* 1000))))
                 (* n interval))))

;; HttpTimeoutException is the JDK client's counterpart of a socket timeout.
(def ^:private final-failures
  #{"java.io.InterruptedIOException" "java.net.UnknownHostException" "java.net.ConnectException"
    "java.net.NoRouteToHostException" "javax.net.ssl.SSLException" "java.net.http.HttpTimeoutException"})

(defn- retriable?
  "Returns true if a request that failed with e is sent again."
  [^Throwable e]
  (and (instance? java.io.IOException e)
       (not-any? #(contains? final-failures (.getName ^Class %)) (cons (class e) (supers (class e))))))

(defn- tunnel-request
  "Sends a request for an https URL through :tunnel without following redirects.
  Returns a map with :status, :headers and :body.
  Returns the response of the proxy with its host and port as :proxy if it refuses the tunnel."
  [{:keys [method uri headers basic-auth as timeout tunnel]}]
  (let [^HttpsURLConnection conn (.openConnection (URL. uri) Proxy/NO_PROXY)]
    (doto conn
      (.setSSLSocketFactory tunnel)
      (.setInstanceFollowRedirects false)
      (.setUseCaches false)
      (.setConnectTimeout timeout)
      (.setReadTimeout timeout)
      (.setRequestMethod (str/upper-case (name method)))
      (.setRequestProperty "Accept" "*/*"))
    (when-let [[user pass] basic-auth]
      (.setRequestProperty conn "Authorization"
                           (basic-auth-header user pass)))
    (doseq [[k v] headers]
      (.setRequestProperty conn (name k) (str v)))
    (try
      (let [status (.getResponseCode conn)
            body (if (< status 400) (.getInputStream conn) (.getErrorStream conn))]
        {:status status
         :headers (into {}
                        (keep (fn [[k vs]]
                                (when k
                                  [(str/lower-case k) (if (= 1 (count vs)) (first vs) (vec vs))])))
                        (.getHeaderFields conn))
         :body (if (= :string as)
                 (if body (with-open [in body] (slurp in)) "")
                 body)})
      (catch Exception e
        (or (some (comp ::refusal ex-data) (take-while some? (iterate ex-cause e)))
            (throw e))))))

(defn- scheme [^URI uri]
  (some-> (.getScheme uri) str/lower-case))

(defn- origin
  "Returns the scheme, host and port of uri."
  [^URI uri]
  (let [port (.getPort uri)]
    [(scheme uri)
     (some-> (.getHost uri) str/lower-case)
     (if (neg? port) (case (scheme uri) "https" 443 "http" 80 port) port)]))

(defn- same-origin?
  "Returns true if a and b have the same scheme, host and port.
  Returns false if the host of a or b is nil."
  [^URI a ^URI b]
  (boolean (and (.getHost a) (.getHost b) (= (origin a) (origin b)))))

(defn- redirect
  "Returns the request that follows response, or nil if response is not a redirect or redirects from https to http.
  request is the first request and uri is the URL that sent response.
  Drops :basic-auth from a request to another origin than the first one.
  Drops the configured headers as well if :scoped-headers is true."
  [{:keys [scoped-headers] :as request} uri {:keys [status headers]}]
  (when-let [location (and (#{301 302 303 307 308} status) (get headers "location"))]
    (let [from (URI. uri)
          to (.resolve from (str location))]
      (when (or (= (scheme from) (scheme to)) (= "https" (scheme to)))
        (cond-> (assoc request :uri (str to))
          (not (same-origin? (URI. (:uri request)) to))
          (-> (dissoc :basic-auth)
              (update :headers (if scoped-headers
                                 (constantly {"User-Agent" (user-agent)})
                                 #(into {} (remove (fn [[k _]] (#{"authorization" "cookie"} (str/lower-case (name k))))) %)))))))))

(def ^:private max-redirects 4)

(defn- close-body [{:keys [body]}]
  (when (instance? java.io.Closeable body)
    (.close ^java.io.Closeable body)))

(defn- send-once
  "Sends request and follows redirects."
  [{:keys [tunnel proxy-authorization manual-redirects] :as first-request}]
  (if-not manual-redirects
    (http/request first-request)
    (loop [request first-request
           redirects 0]
      (let [response (if (and tunnel (= "https" (scheme (URI. (:uri request)))))
                       (tunnel-request request)
                       (http/request (cond-> (dissoc request :tunnel :proxy-authorization)
                                       proxy-authorization
                                       (assoc-in [:headers "Proxy-Authorization"] proxy-authorization))))
            next-request (when (< redirects max-redirects)
                           (try (redirect first-request (:uri request) response)
                                (catch Exception e
                                  (close-body response)
                                  (throw e))))]
        (if next-request
          (do (close-body response)
              (recur next-request (inc redirects)))
          response)))))

;; The JDK client retries once by itself if a connection closes before any response byte.
(defn- send-request
  "Sends request, and sends it again after an I/O failure up to cnt times."
  [request cnt]
  (loop [n 1]
    (let [result (try (send-once request)
                      (catch Exception e
                        (if (and (<= n cnt) (retriable? e))
                          ::failed
                          (throw e))))]
      (if (= ::failed result)
        (recur (inc n))
        result))))

(defn- send-with-retries
  "Sends request for the repository repo-id, and sends it again after a response with one of the retry codes.
  Returns the last response."
  [request repo-id]
  (let [{cnt :count codes :codes :as config} (retry-config repo-id)]
    (loop [n 1]
      (let [{:keys [status headers] :as response} (send-request request cnt)
            wait (when (and (<= n cnt) (contains? codes status))
                   (retry-wait (get headers "retry-after") n config))]
        (if wait
          (do (close-body response)
              (when (pos? wait)
                (Thread/sleep (long wait)))
              (recur (inc n)))
          response)))))

(defn- request!
  "A request with a transport failure reported as Aether reports it: what
  could not be transferred, from which repository, and why. An unresolved
  host has no message of its own, so the host stands in."
  [method url {:keys [repo-id repo-url label] :as opts}]
  (try
    (send-with-retries (assoc opts :method method :uri url) repo-id)
    (catch Exception e
      (let [base (if (and label (str/ends-with? url label))
                   (subs url 0 (- (count url) (count label)))
                   url)
            why (or (root-message e) (.getHost (java.net.URI. url)))]
        (throw (ex-info (str "Could not transfer " (or label url)
                             " from " (or repo-id base) " (" (or repo-url base) "): " why)
                        {:url url :repo-id repo-id} e))))))

(defn- file-url? [url]
  (str/starts-with? url "file:"))

(defn- file-url->path
  "Converts a file: URL to a decoded file path.
  Falls back to the literal path if URI conversion fails."
  [url]
  (or (try (str (java.nio.file.Paths/get (java.net.URI. url)))
           (catch Exception _ nil))
      (-> url (str/replace-first #"^file:(//)?" "") (str/replace #"^/+" "/"))))

(defn- status-error [url {:keys [status proxy]}]
  (ex-info (str "HTTP " status " for " url (when proxy (str " from proxy " proxy)))
           {:url url :status status}))

(def ^:private max-checksum-chars 8192)

(defn- read-checksum-text
  "Returns the first characters of in, at most one more than max-checksum-chars."
  [in]
  (with-open [r (io/reader in)]
    (let [size (inc max-checksum-chars)
          buf (char-array size)]
      (loop [off 0]
        (let [n (if (< off size) (.read r buf off (- size off)) -1)]
          (if (neg? n)
            (String. buf 0 off)
            (recur (+ off n))))))))

(defn fetch-checksum-text
  "Returns the contents of the checksum file at url as a string, or nil if the file is absent.
  Reads at most 8193 characters."
  [url opts]
  (if (file-url? url)
    (let [f (file-url->path url)]
      (when (fs/exists? f) (read-checksum-text (fs/file f))))
    (let [{:keys [status body] :as response} (request! :get url (merge (request-opts opts) (select-keys opts [:repo-id :repo-url :label])))]
      (try
        (cond
          (= 200 status) (read-checksum-text body)
          (#{404 410} status) nil
          :else (throw (status-error url response)))
        (finally
          (when (instance? java.io.Closeable body)
            (.close ^java.io.Closeable body)))))))

(defn- included-checksums
  "Returns the checksums in the response headers of a file as [extension algorithm checksum] vectors, sha1 first.
  Reads SHA1{...} in the ETag, and the headers x-checksum-, x-goog-meta-checksum- and x-amz-meta-checksum- followed by sha1 or md5, in that order of precedence."
  [headers]
  (let [named (fn [prefix]
                (not-empty (into []
                                 (keep (fn [[ext algorithm suffix]]
                                         (when-let [value (get headers (str prefix suffix))]
                                           [ext algorithm value])))
                                 [[".sha1" "SHA-1" "sha1"] [".md5" "MD5" "md5"]])))]
    (or (when-let [etag (get headers "etag")]
          (let [start (str/index-of etag "SHA1{")
                end (when start (str/index-of etag "}" (+ start 5)))]
            (when end
              [[".sha1" "SHA-1" (subs etag (+ start 5) end)]])))
        (named "x-checksum-")
        (named "x-goog-meta-checksum-")
        (named "x-amz-meta-checksum-"))))

(defn- fetch-to-file
  "Writes the contents of url to dest and prints the download on stderr.
  Returns a map with the :included checksums of the response, or nil if the file is absent."
  [url dest {:keys [repo-id repo-url label] :as opts}]
  (if (file-url? url)
    (let [f (file-url->path url)]
      (when (fs/exists? f)
        (printerrln "Downloading:" label "from" repo-id)
        (fs/copy f dest {:replace-existing true})
        {}))
    (let [{:keys [status body headers] :as response} (request! :get url (assoc (request-opts opts) :repo-id repo-id :repo-url repo-url :label label))]
      ;; Close the response body for every status.
      (try
        (cond
          (= 200 status) (do (printerrln "Downloading:" label "from" repo-id)
                             (io/copy body (io/file dest))
                             {:included (included-checksums headers)})
          (#{404 410} status) nil
          :else (throw (status-error url response)))
        (finally
          (when (instance? java.io.Closeable body)
            (.close ^java.io.Closeable body)))))))

(defn- hex [^bytes bs]
  (apply str (map #(format "%02x" (bit-and % 0xff)) bs)))

(defn- digest [algorithm file]
  (let [md (MessageDigest/getInstance algorithm)
        buf (byte-array 8192)]
    (with-open [in (io/input-stream file)]
      (loop []
        (let [n (.read in buf)]
          (when (pos? n)
            (.update md buf 0 n)
            (recur)))))
    (hex (.digest md))))

(defn- parse-checksum
  "Returns the checksum in the text of a checksum file, or nil if its first non-blank line does not end within 8192 characters.
  Reads the last word of a \"name = sum\" line and the first word of any other."
  [text]
  (let [long? (> (count text) max-checksum-chars)
        lines (cond-> (str/split (subs text 0 (min (count text) max-checksum-chars)) #"[\r\n]" -1)
                long? pop)
        line (or (some #(not-empty (str/trim %)) lines)
                 (when-not long? ""))]
    (when line
      (if (re-matches #".+= [0-9A-Fa-f]+" line)
        (subs line (inc (str/last-index-of line " ")))
        (if-let [i (str/index-of line " ")]
          (subs line 0 i)
          line)))))

(defn- remote-checksum
  "Returns [extension algorithm checksum] of the sha1 published next to url, or of the md5 if no sha1 is published.
  Returns nil if neither is published.
  Treats a failed request or an unreadable checksum file as not published."
  [url opts]
  (some (fn [[ext algorithm]]
          (when-let [checksum (some-> (try (fetch-checksum-text (str url ext) opts)
                                           (catch Exception _ nil))
                                      parse-checksum)]
            [ext algorithm checksum]))
        [[".sha1" "SHA-1"] [".md5" "MD5"]]))

(defn- verify
  "Checks a downloaded file against every included checksum, or against the checksum published next to url if included is empty.
  Returns nil under the :ignore policy.
  Returns a map with the published :checksums by file extension.
  The map has :message and :data if the file fails the check, and :retry true for a checksum mismatch."
  [url file included {:keys [checksum label] :or {checksum :warn} :as opts}]
  (when-not (= :ignore checksum)
    (let [published (or (seq included) (some-> (remote-checksum url opts) vector))
          checksums (into {} (map (fn [[ext _ checksum]] [ext checksum])) published)
          mismatch (some (fn [[_ algorithm expected]]
                           (let [actual (digest algorithm file)]
                             (when-not (.equalsIgnoreCase ^String expected actual)
                               {:url url :expected expected :actual actual})))
                         published)]
      (cond
        (empty? published)
        {:message (str "Checksum validation failed for " label ", no checksums available")
         :data {:url url}}

        mismatch
        {:checksums checksums :retry true
         :message (str "Checksum validation failed for " label ", expected " (:expected mismatch) " but is " (:actual mismatch))
         :data mismatch}

        :else
        {:checksums checksums}))))

(defn temp-file
  "Returns a path next to file named file.<random>.tmp."
  [file]
  ;; unique across processes started together
  (str file "." (java.util.UUID/randomUUID) ".tmp"))

(def ^:private windows? (fs/windows?))

(defn move-into-place!
  "Moves tmp over file atomically. On Windows writes it into file in place,
  as Aether does, since replacing a file another process holds open fails
  there. Deletes tmp."
  [tmp file]
  (try
    (if windows?
      (with-open [in (io/input-stream (fs/file tmp))
                  out (io/output-stream (fs/file file))]
        (io/copy in out))
      (fs/move tmp file {:atomic-move true :replace-existing true}))
    (finally
      (fs/delete-if-exists tmp))))

(defn- fetch-verified
  "Downloads url to tmp and verifies it. Downloads once more after a checksum mismatch.
  Returns the map from verify, {} under the :ignore policy, or nil if the file is absent.
  Throws under the :fail policy if the last download fails verification."
  [url tmp {:keys [checksum] :as opts}]
  (loop [trial 0]
    (when-let [{:keys [included]} (fetch-to-file url tmp opts)]
      (let [{:keys [message data retry] :as result} (verify url tmp included opts)]
        (cond
          (and retry (zero? trial)) (do (printerrln message)
                                        (recur 1))
          (and message (= :fail checksum)) (throw (ex-info message data))
          :else (do (when message (printerrln message))
                    (or result {})))))))

(defn download!
  "Downloads url to dest atomically and verifies the checksum using opts.
  Writes the published checksums of an accepted file next to dest, as dest.sha1 and dest.md5.
  Returns dest, or nil when the file is absent.
  opts: :auth [user pass], :proxy, :headers, :checksum :warn/:fail/:ignore, :repo-id,
  :repo-url and :label for messages."
  [url dest opts]
  (let [dest (str dest)
        tmp (temp-file dest)]
    (fs/create-dirs (fs/parent dest))
    (try
      (when-let [{:keys [checksums]} (fetch-verified url tmp opts)]
        (move-into-place! tmp dest)
        (doseq [[ext checksum] checksums]
          (let [sidecar (str dest ext)
                tmp (temp-file sidecar)]
            (spit tmp checksum)
            (move-into-place! tmp sidecar)))
        dest)
      (finally
        (fs/delete-if-exists tmp)))))
