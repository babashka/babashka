(ns babashka.java-security-test
  (:require
   [babashka.fs :as fs]
   [babashka.test-utils :as test-utils]
   [clojure.edn :as edn]
   [clojure.test :as test :refer [deftest is]]))

(defn bb [expr]
  (edn/read-string (apply test-utils/bb nil [(str expr)])))

(defn signature [algo]
  (clojure.walk/postwalk-replace {::algo algo}
    '(defn signature [^String s]
       (let [algorithm (java.security.MessageDigest/getInstance ::algo)
             digest    (.digest algorithm (.getBytes s))
             size      (get {"SHA-256" 64} ::algo 32)]
         (format (str "%0" size "x") (java.math.BigInteger. 1 digest))))))

(deftest java-security-test
  (is (= "49f68a5c8493ec2c0bf489821c21fc3b" (bb (list 'do (signature "MD5") '(signature "hi")))))
  (is (= "c22b5f9178342609428d6f51b2c5af4c0bde6a42" (bb (list 'do (signature "SHA-1") '(signature "hi")))))
  (is (= "8f434346648f6b96df89dda901c5176b10a6d83961dd3c1ac88b59b2dc327aa4" (bb (list 'do (signature "SHA-256") '(signature "hi")))))
  (is (= "035afb1672de25549287fa4f6c108c1269c2a1d2390bf069520a95d1fec25e85" (bb (list 'do (signature "SHA-256") '(signature "654321f5fab07590a9e77e19ac4ccf53c8ab05f232b197432b62f2ec0677651bfc4c04"))))))

(deftest java-security-key-test
  (test/testing "a generated EC public key is an instance of java.security.Key"
    (is (true? (bb '(let [kpg (doto (java.security.KeyPairGenerator/getInstance "EC")
                                (.initialize 256))
                          k (.getPublic (.generateKeyPair kpg))]
                      (instance? java.security.Key k)))))))

(deftest embedded-trust-store-test
  (when test-utils/native?
    (let [fingerprints
          ;; A string rather than a quoted form, so that the KeyStore hint that
          ;; picks the .init overload survives
          (bb "(let [tmf (javax.net.ssl.TrustManagerFactory/getInstance
                          (javax.net.ssl.TrustManagerFactory/getDefaultAlgorithm))
                     _   (.init tmf ^java.security.KeyStore (identity nil))
                     tm  (first (.getTrustManagers tmf))]
                 (set (for [cert (.getAcceptedIssuers ^javax.net.ssl.X509TrustManager tm)]
                        (format \"%064x\"
                                (java.math.BigInteger.
                                 1 (.digest (java.security.MessageDigest/getInstance \"SHA-256\")
                                            (.getEncoded cert)))))))")]
      (test/testing "AAA Certificate Services and emSign ECC Root CA - G3 stay trusted"
        (is (contains? fingerprints "d7a7a0fb5d7e2731d771e9484ebcdef71d5f0c3e0a2948782bc83ee0ea699ef4"))
        (is (contains? fingerprints "86a1ecba089c4a8d3bbe2734c612ba341d813e043cf9e8a862cd5c57a36bbe6b"))))))

(defn check-server-trusted [pem]
  (bb (format "(let [tmf (javax.net.ssl.TrustManagerFactory/getInstance
                          (javax.net.ssl.TrustManagerFactory/getDefaultAlgorithm))
                     _   (.init tmf ^java.security.KeyStore (identity nil))
                     tm  ^javax.net.ssl.X509TrustManager (first (.getTrustManagers tmf))
                     cf  (java.security.cert.CertificateFactory/getInstance \"X.509\")]
                 (for [cert (with-open [in (clojure.java.io/input-stream %s)]
                              (doall (.generateCertificates cf in)))]
                   (try (.checkServerTrusted tm (into-array java.security.cert.X509Certificate [cert]) \"ECDHE_RSA\")
                        :accepted
                        (catch Exception e
                          (if (re-find #\"Untrusted\" (str (ex-message e) (some-> e ex-cause ex-message)))
                            :untrusted
                            (ex-message e))))))"
              (pr-str (str (fs/absolutize pem))))))

(deftest reencoded-emudhra-cross-signs-test
  (when test-utils/native?
    (let [results (check-server-trusted "test-resources/emudhra-reencoded-cross-signs.pem")]
      (test/testing "re-encoded eMudhra cross-signs are untrusted"
        (is (= 8 (count results)))
        (is (every? #{:untrusted} results))))))

(deftest jdk-blocked-certs-test
  (when test-utils/native?
    (test/testing "a certificate in the JDK blocked.certs is untrusted"
      (is (= [:untrusted] (check-server-trusted "test-resources/jdk-blocked-digisign.pem"))))
    (test/testing "the USERTrust ECC cross-sign from AAA Certificate Services is not untrusted"
      (let [results (check-server-trusted "test-resources/usertrust-ecc-aaa-cross-sign.pem")]
        (is (= 1 (count results)))
        (is (not-any? #{:untrusted} results))))))

(deftest compromised-emudhra-chains-test
  (when test-utils/native?
    (doseq [host ["dv-g3b-emudhra" "dv-g3b-aaa-emudhra"]]
      (test/testing (str host " gets no HTTP status")
        (is (not (number? (bb (format "(try (:status (babashka.http-client/get \"https://%s.we-have-a-problem.com/\")) (catch Exception _ :rejected))" host)))))))))
