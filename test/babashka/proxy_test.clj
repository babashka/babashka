(ns babashka.proxy-test
  (:require
   [babashka.test-utils :as test-utils]
   [clojure.edn :as edn]
   [clojure.test :as test :refer [deftest is testing]]))

(defn bb [& args]
  (edn/read-string
   {:readers *data-readers*
    :eof nil}
   (apply test-utils/bb nil (map str args))))

(def code
  '(do
     (require '[clojure.core.protocols])
     (require '[clojure.datafy :as d])
     (defn auto-deref
       "If value implements IDeref, deref it, otherwise return original."
       [x]
       (if (instance? clojure.lang.IDeref x)
         @x
         x))
     (defn proxy-deref-map
       {:added "1.0"}
       [m]
       (proxy [clojure.lang.APersistentMap clojure.lang.IMeta clojure.lang.IObj clojure.core.protocols.Datafiable]
           []
         (iterator []
           ::TODO)
         (containsKey [k] (contains? m k))
         (entryAt [k] (when (contains? m k) (proxy [clojure.lang.AMapEntry] []
                                              (key [] k)
                                              (val [] (auto-deref (get m k))))))
         (valAt ([k] (auto-deref (get m k)))
           ([k default] (auto-deref (get m k default))))
         (cons [v] (proxy-deref-map (conj m v)))
         (count [] (count m))
         (assoc [k v] (proxy-deref-map (assoc m k v)))
         (without [k] (proxy-deref-map (dissoc m k)))
         (seq [] (map (fn [[k v]](proxy [clojure.lang.AMapEntry] []
                                   (key [] k)
                                   (val [] (auto-deref (get m k))))) m))
         (withMeta [md] (proxy-deref-map (with-meta m md)))
         (meta [] (meta m))

         (datafy [] {:datafied true})))
     (let [m (proxy-deref-map
              {:a (delay 1)
               :b (delay 2)
               :c 3})]
       [(:a m)
        (:b m)
        (:c m)
        (contains? m :c)
        (find m :c)
        (-> (conj m [:d (delay 5)])
            :d)
        (count m)
        (-> (assoc m :d (delay 5))
            :d)
        (-> (dissoc m :a)
            (contains? :a))
        (seq m)
        (meta (with-meta m {:a 1}))
        (d/datafy m)
        (instance? clojure.lang.APersistentMap m)
        (instance? java.io.FilenameFilter m)
        ,])))

(require 'clojure.pprint)

(deftest APersistentMap-proxy-test
  (is (= [1 2 3 true [:c 3]
          5 3 5 false
          '([:a 1] [:b 2] [:c 3])
          {:a 1}
          {:datafied true}
          true
          false]
         (bb (with-out-str (clojure.pprint/pprint code))))))

(deftest proxy-with-protocol-test
  (is (= {:method "hello world"
          :satisfies true}
         (bb '(do
                (defprotocol MyProto
                  (my-method [this x]))
                (def obj
                  (proxy [clojure.lang.APersistentMap clojure.lang.IMeta clojure.lang.IObj MyProto] []
                    (my-method [x] (str "hello " x))
                    (valAt ([k] (get {:a 1} k)) ([k d] (get {:a 1} k d)))
                    (iterator [] (.iterator {}))
                    (containsKey [k] (contains? {:a 1} k))
                    (entryAt [k] nil)
                    (count [] 1)
                    (assoc [k v] nil)
                    (without [k] nil)
                    (seq [] nil)
                    (equiv [other] false)
                    (empty [] nil)
                    (cons [elem] nil)
                    (meta [] nil)
                    (withMeta [m] nil)))
                {:method (my-method obj "world")
                 :satisfies (satisfies? MyProto obj)})))))

(deftest Object-proxy-test
  (is (= {:equals-threw true
          :hash 42
          :str "custom"}
         (bb '(let [obj (proxy [Object] []
                          (equals [other] (throw (Exception. "Boom!")))
                          (hashCode [] 42)
                          (toString [] "custom"))]
                {:equals-threw (try (.equals obj :anything) false
                                    (catch Exception _ true))
                 :hash (.hashCode obj)
                 :str (.toString obj)})))))

(deftest proxy-super-test
  (testing "Object proxy-super"
    (is (= {:starts-with-prefix true
            :hashcode-gt-999 true
            :equals-self true
            :not-equals-other true}
           (bb '(let [obj (proxy [Object] []
                            (toString [] (str "prefix:" (proxy-super toString)))
                            (hashCode [] (+ 1000 (proxy-super hashCode)))
                            (equals [other] (proxy-super equals other)))]
                  {:starts-with-prefix (.startsWith (.toString obj) "prefix:")
                   :hashcode-gt-999 (> (.hashCode obj) 999)
                   :equals-self (.equals obj obj)
                   :not-equals-other (not (.equals obj (Object.)))}))))))

;; This test verifies that proxy classes are registered in custom-reflect-map
;; so method calls on `this` resolve against the proxy class (not java.util.Map
;; via public-class). Without this, proxy-super and interface method calls fail.
(deftest proxy-interface-method-on-this-test
  (testing "calling .meta on this resolves through proxy class hierarchy"
    (is (= "{:works true}"
           (bb '(let [m (proxy [clojure.lang.APersistentMap clojure.lang.IMeta clojure.lang.IObj] []
                          (iterator [] (.iterator {}))
                          (containsKey [k] false)
                          (entryAt [k] nil)
                          (valAt ([k] nil) ([k d] d))
                          (count [] 0)
                          (assoc [k v] nil)
                          (without [k] nil)
                          (seq [] nil)
                          (meta [] {:works true})
                          (withMeta [md] nil)
                          (toString [] (str (.meta this))))]
                  (.toString m)))))))

(deftest proxy-super-APersistentMap-test
  (testing "proxy-super cons delegates to APersistentMap.cons which calls assoc"
    (is (= {:assoc-called [:a 1]}
           (bb '(let [m (proxy [clojure.lang.APersistentMap clojure.lang.IMeta clojure.lang.IObj] []
                          (iterator [] (.iterator {}))
                          (containsKey [k] false)
                          (entryAt [k] nil)
                          (valAt ([k] nil) ([k d] d))
                          (cons [v] (proxy-super cons v))
                          (count [] 0)
                          (assoc [k v] {:assoc-called [k v]})
                          (without [k] nil)
                          (seq [] nil)
                          (meta [] nil)
                          (withMeta [md] nil))]
                  (conj m [:a 1])))))))

(deftest APersistentMap-AutoCloseable-proxy-test
  (testing "with-open closes an APersistentMap proxy with AutoCloseable"
    (is (= [42 nil [:closed]]
           (bb '(let [closed (atom [])
                      out (with-open [result (proxy [clojure.lang.APersistentMap java.lang.AutoCloseable] []
                                               (valAt [key] (get {:out 42} key))
                                               (close [] (swap! closed conj :closed)))]
                            [(:out result) (meta result)])]
                  (conj out @closed))))))
  (testing "type of an APersistentMap proxy with AutoCloseable and no meta method returns its class"
    (is (true? (bb '(class? (type (proxy [clojure.lang.APersistentMap java.lang.AutoCloseable] []
                                    (valAt ([k] 42) ([k d] 42)))))))))
  (testing "an APersistentMap proxy with IMeta, IObj and AutoCloseable reads meta and closes"
    (is (= [{:a 1} [:closed]]
           (bb '(let [closed (atom [])
                      m (proxy [clojure.lang.APersistentMap clojure.lang.IMeta clojure.lang.IObj java.lang.AutoCloseable] []
                          (meta [] {:a 1})
                          (close [] (swap! closed conj :closed)))]
                  (.close m)
                  [(meta m) @closed])))))
  (testing "close on an APersistentMap proxy without a close method throws"
    (is (= "Method not implemented: close"
           (bb '(let [m (proxy [clojure.lang.APersistentMap clojure.lang.IMeta clojure.lang.IObj] []
                          (valAt ([k] nil) ([k d] d)))]
                  (try (.close ^java.lang.AutoCloseable m)
                       (catch UnsupportedOperationException e (ex-message e)))))))))

(deftest PipedInputStream-PipedOutputStream-proxy-test
  (is (= {:available 1
          :read-result -1
          :byte-read 10
          :array-read '(0 0 0 0 0 0 10 0 0 0 0 0 0 0 0 0)
          :instance? true}
         (bb (with-out-str
               (clojure.pprint/pprint
                '(let [ins (proxy [java.io.PipedInputStream] []
                            (available [] 1)
                            (close [] nil)
                            (read
                              ([] 10)
                              ([byte-arr off len]
                               (aset byte-arr off (byte 10))
                               -1))
                            (receive [b]
                              nil))
                       arr (byte-array 16)
                       ]
                   {:available (.available ins)
                    :read-result (.read ins arr 6 2)
                    :byte-read (.read ins)
                    :array-read (seq arr)
                    :instance? (instance? java.io.PipedInputStream ins)}))))))

  (is (= {:instance? true
          :arr '(1 2 3 4 5 0 0 0)
          :arr2 '(10)}
         (bb (with-out-str
               (clojure.pprint/pprint
                '(let [arr (byte-array 8)
                       arr2 (byte-array 1)
                       outs (proxy [java.io.PipedOutputStream] []
                             (close [] nil)
                             (connect [sink] nil)
                             (flush [] nil)
                             (write
                               ([b] (aset arr2 0 (byte b)))
                               ([byte-arr off len]
                                (doseq [n (range len)]
                                  (aset arr n (aget byte-arr (+ off n)))))))]
                   (.write outs (int 10))
                   (.write outs (byte-array [0 0 0 1 2 3 4 5 0 0 0]) 3 5)
                   {:instance? (instance? java.io.PipedOutputStream outs)
                    :arr (seq arr)
                    :arr2 (seq arr2)})))))))

(deftest writer-test
  (testing "binding *out* to a proxied Writer, which println and prn write to"
    ;; println and prn end lines with the platform newline, so normalize
    ;; before comparing
    (is (= {:out "hello\n{:a 1}\n" :flushed true :closed true}
           (update
            (bb (with-out-str
                  (clojure.pprint/pprint
                   '(let [chunks (atom [])
                          flushed (atom false)
                          closed (atom false)
                          w (proxy [java.io.Writer] []
                              (write [s] (swap! chunks conj s))
                              (flush [] (reset! flushed true))
                              (close [] (reset! closed true)))]
                      (binding [*out* w]
                        (println "hello")
                        (prn {:a 1}))
                      (.close w)
                      {:out (apply str @chunks)
                       :flushed @flushed
                       :closed @closed}))))
            :out test-utils/normalize))))
  (testing "a three-argument write, the signature the JDK calls with a char array"
    (is (= "abc"
           (bb (with-out-str
                 (clojure.pprint/pprint
                  '(let [sb (StringBuilder.)
                         w (proxy [java.io.Writer] []
                             (write
                               ([x] (.append sb (str x)))
                               ([cbuf off len] (.append sb (String. cbuf off len))))
                             (flush [])
                             (close []))]
                     (.write w (char-array [\a \b \c]) 0 3)
                     (str sb))))))))
  (testing "append returns the writer and reaches write when it is not implemented"
    (is (= {:appended "xy" :same-writer true}
           (bb (with-out-str
                 (clojure.pprint/pprint
                  '(let [sb (StringBuilder.)
                         w (proxy [java.io.Writer] []
                             (write [s] (.append sb (str s)))
                             (flush [])
                             (close []))]
                     {:appended (do (.append w \x) (.append w "y") (str sb))
                      :same-writer (identical? w (.append w ""))})))))))
  (testing "interop on a proxied Reader finds read, not only the Closeable methods"
    (is (= [\a 2]
           (bb (with-out-str
                 (clojure.pprint/pprint
                  '(let [r (proxy [java.io.Reader] []
                             (read
                               ([] (int \a))
                               ([cbuf] 1)
                               ([cbuf off len] 2))
                             (close []))]
                     [(char (.read r)) (.read r (char-array 4) 0 4)])))))))
  (testing "an implemented append is used instead"
    (is (= "APPENDED:z"
           (bb (with-out-str
                 (clojure.pprint/pprint
                  '(let [sb (StringBuilder.)
                         w (proxy [java.io.Writer] []
                             (write [s] (.append sb (str s)))
                             (append [x] (.append sb (str "APPENDED:" x)))
                             (flush [])
                             (close []))]
                     (.append w \z)
                     (str sb)))))))))

(deftest Socket-proxy-test
  (testing "connect passes another address to proxy-super"
    (is (= {:targets ["a.invalid" "b.invalid"] :received ["hi" "hi"]}
           (bb '(with-open [server (java.net.ServerSocket. 0 5 (java.net.InetAddress/getLoopbackAddress))]
                  (let [targets (atom [])
                        send-to (fn [host f]
                                  (with-open [socket (proxy [java.net.Socket] []
                                                       (connect
                                                         ([target] (.connect this target 0))
                                                         ([target timeout]
                                                          (swap! targets conj (.getHostString target))
                                                          (proxy-super connect (.getLocalSocketAddress server) timeout))))]
                                    (f socket (java.net.InetSocketAddress/createUnresolved host 443))
                                    (with-open [accepted (.accept server)]
                                      (.write (.getOutputStream socket) (.getBytes "hi"))
                                      (.shutdownOutput socket)
                                      (slurp (.getInputStream accepted)))))
                        received [(send-to "a.invalid" (fn [socket target] (.connect socket target)))
                                  (send-to "b.invalid" (fn [socket target] (.connect socket target 1000)))]]
                    {:targets @targets :received received}))))))
  (testing "each override is called"
    (is (= '[bind shutdownInput shutdownOutput [setSoTimeout 5] close [true true true] 42 "in" "out" "socket"]
           (bb '(let [calls (atom [])
                      in (java.io.ByteArrayInputStream. (.getBytes "in"))
                      out (java.io.ByteArrayOutputStream.)
                      socket (proxy [java.net.Socket] []
                               (bind [_] (swap! calls conj 'bind) nil)
                               (shutdownInput [] (swap! calls conj 'shutdownInput) nil)
                               (shutdownOutput [] (swap! calls conj 'shutdownOutput) nil)
                               (setSoTimeout [timeout] (swap! calls conj ['setSoTimeout timeout]) nil)
                               (close [] (swap! calls conj 'close) nil)
                               (isBound [] true)
                               (getPort [] 42)
                               (isConnected [] true)
                               (isClosed [] true)
                               (getInputStream [] in)
                               (getOutputStream [] out)
                               (toString [] "socket"))]
                  (.bind socket nil)
                  (.shutdownInput socket)
                  (.shutdownOutput socket)
                  (.setSoTimeout socket 5)
                  (.close socket)
                  (.write (.getOutputStream socket) (.getBytes "out"))
                  (conj @calls
                        [(.isConnected socket) (.isClosed socket) (.isBound socket)]
                        (.getPort socket)
                        (slurp (.getInputStream socket))
                        (str out)
                        (str socket)))))))
  (testing "methods without an override keep the behavior of Socket"
    (is (= {:before [false false] :bound true :received "hi" :after [true true] :string "Socket[unconnected]"}
           (bb '(with-open [server (java.net.ServerSocket. 0 5 (java.net.InetAddress/getLoopbackAddress))]
                  (let [socket (proxy [java.net.Socket] [java.net.Proxy/NO_PROXY])
                        string (str socket)
                        before [(.isConnected socket) (.isClosed socket)]]
                    (.bind socket (java.net.InetSocketAddress. (java.net.InetAddress/getLoopbackAddress) 0))
                    (let [bound (.isBound socket)]
                      (.connect socket (.getLocalSocketAddress server) 1000)
                      (with-open [accepted (.accept server)]
                        (.write (.getOutputStream accepted) (.getBytes "hi"))
                        (.shutdownOutput accepted)
                        (let [received (slurp (.getInputStream socket))]
                          (.close socket)
                          {:before before :bound bound :received received :string string
                           :after [(.isConnected socket) (.isClosed socket)]})))))))))
  (testing "a host and port as constructor arguments throw UnsupportedOperationException"
    (is (true? (bb '(try (proxy [java.net.Socket] ["localhost" 1]) false
                         (catch UnsupportedOperationException _ true)))))))

(deftest SSLSocketFactory-proxy-test
  (testing "each override is called"
    (is (= {:calls [[] ["localhost" 443] [nil nil true] [nil "localhost" 443 true]]
            :suites [["default"] ["supported"]]
            :string "factory"}
           (bb '(let [calls (atom [])
                      result (java.net.Socket.)
                      call (fn [& args] (swap! calls conj (vec args)) result)
                      factory (proxy [javax.net.ssl.SSLSocketFactory] []
                                (getDefaultCipherSuites [] (into-array String ["default"]))
                                (getSupportedCipherSuites [] (into-array String ["supported"]))
                                (toString [] "factory")
                                (createSocket
                                  ([] (call))
                                  ([a b] (call a b))
                                  ([a b c] (call a b c))
                                  ([a b c d] (call a b c d))))]
                  (.createSocket factory)
                  (.createSocket factory "localhost" 443)
                  (.createSocket factory ^java.net.Socket (identity nil) ^java.io.InputStream (identity nil) true)
                  (.createSocket factory ^java.net.Socket (identity nil) "localhost" 443 true)
                  {:calls @calls
                   :suites [(vec (.getDefaultCipherSuites factory)) (vec (.getSupportedCipherSuites factory))]
                   :string (str factory)})))))
  (testing "an abstract method without an override throws UnsupportedOperationException"
    (is (= "createSocket"
           (bb '(try (.createSocket (proxy [javax.net.ssl.SSLSocketFactory] []) "localhost" 443)
                     (catch UnsupportedOperationException e (ex-message e))))))))
