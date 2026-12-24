#!/usr/bin/env bb
;; babashka.impl.mvn.cipher against vectors made by plexus-cipher and
;; plexus-sec-dispatcher 2.0 on the JVM (cipher_vectors.clj).
;; Run: ./bb -cp resources/src/babashka script/mvn_oracle/cipher_test.clj
(ns cipher-test
  (:require [babashka.fs :as fs]
            [babashka.impl.mvn.cipher :as cipher]
            [clojure.edn :as edn]
            [clojure.test :as t :refer [deftest is testing]]))

(def vectors (edn/read-string (slurp "script/mvn_oracle/cipher-vectors.edn")))

(defn- security-file
  "A settings-security.xml with the vectors' master blob, in dir."
  [dir]
  (let [f (fs/file dir "settings-security.xml")]
    (spit f (str "<settingsSecurity><master>" (:master-blob vectors) "</master></settingsSecurity>"))
    (str f)))

(deftest master-test
  (fs/with-temp-dir [dir {}]
    (is (= (:master vectors) (cipher/master-password (security-file dir))))))

(deftest relocation-test
  (fs/with-temp-dir [dir {}]
    (security-file dir)
    (let [f (fs/file dir "relocated.xml")]
      (spit f "<settingsSecurity><relocation>settings-security.xml</relocation></settingsSecurity>")
      (is (= (:master vectors) (cipher/master-password (str f)))))))

(deftest decrypt-password-test
  (fs/with-temp-dir [dir {}]
    (let [file (security-file dir)]
      (doseq [{:keys [plain blob dispatcher in-text]} (:cases vectors)]
        (testing (pr-str plain)
          (is (= dispatcher (cipher/decrypt-password blob {:file file})))
          (is (= in-text (cipher/decrypt-password (str "before " blob " after") {:file file})))))
      (testing "plain text passes through, as do escaped braces"
        (is (= (:not-encrypted vectors) (cipher/decrypt-password "plain-password" {:file file})))
        (is (= (:escaped-braces vectors) (cipher/decrypt-password "\\{not-a-blob\\}" {:file file})))
        (is (nil? (cipher/decrypt-password nil {:file file})))))))

(deftest undecryptable-password-test
  (fs/with-temp-dir [dir {}]
    (let [blob (:blob (first (:cases vectors)))
          missing (str (fs/file dir "nope.xml"))
          no-master (str (fs/file dir "empty.xml"))
          wrong-master (str (fs/file dir "wrong.xml"))]
      (spit no-master "<settingsSecurity/>")
      (spit wrong-master (str "<settingsSecurity><master>{" (subs (:master-blob vectors) 1 20) "}</master></settingsSecurity>"))
      (testing "a missing settings-security.xml returns the password as written"
        (is (= blob (cipher/decrypt-password blob {:file missing})))
        (is (= "${env.UNSET}" (cipher/decrypt-password "${env.UNSET}" {:file missing}))))
      (testing "a settings-security.xml without a master returns the password as written"
        (is (= blob (cipher/decrypt-password blob {:file no-master}))))
      (testing "a wrong master returns the password as written"
        (is (= blob (cipher/decrypt-password blob {:file wrong-master}))))
      (testing "{[type=foo]abc} and {abc} return the password as written"
        (is (= "{[type=foo]abc}" (cipher/decrypt-password "{[type=foo]abc}" {:file (security-file dir)})))
        (is (= "{abc}" (cipher/decrypt-password "{abc}" {:file (security-file dir)})))))))

(deftest plexus-vectors-test
  (testing "DefaultPlexusCipherTest"
    (is (= "my testing phrase"
           (#'cipher/decrypt "LFulS0pAlmMHpDtm+81oPcqctcwpco5p4Fo7640/gqDRifCahXBefG4FxgKcu17v" "testtest"))))
  (testing "PBECipherTest"
    (is (= "veryOpenText" (#'cipher/decrypt "ibeHrdCOonkH7d7YnH7sarQLbwOk1ljkkM/z8hUhl4c=" "testtest"))))
  (testing "SecUtilTest: a password under a master under settings.security"
    (fs/with-temp-dir [dir {}]
      (let [f (fs/file dir "settings-security.xml")]
        (spit f "<settingsSecurity><master>{1wQaa6S/o8MH7FnaTNL53XmhT5O0SEGXQi3gC49o6OY=}</master></settingsSecurity>")
        (is (= "testtest" (cipher/decrypt-password "{BteqUEnqHecHM7MZfnj9FwLcYbdInWxou1C929Txa0A=}" {:file (str f)})))))))

(deftest braces-test
  (let [no-braces "This is a test"
        normal "Comment {This is a test} other comment with a: }"
        escaped "\\{This is a test\\}"
        mixed "Comment {foo\\{This is a test\\}} other comment with a: }"]
    (testing "encrypted?"
      (is (not (#'cipher/encrypted? no-braces)))
      (is (#'cipher/encrypted? normal))
      (is (not (#'cipher/encrypted? escaped)))
      (is (#'cipher/encrypted? mixed)))
    (testing "undecorate"
      (is (= no-braces (#'cipher/undecorate normal)))
      (is (= (str "foo\\{" no-braces "\\}") (#'cipher/undecorate mixed)))
      (is (= "aaa" (#'cipher/undecorate "{aaa}"))))))

(deftest user-conf-test
  (testing "maven.user.conf selects the directory of settings-security.xml"
    (fs/with-temp-dir [dir {}]
      (System/setProperty "maven.user.conf" (str dir))
      (try
        (is (= (security-file dir) (#'cipher/security-file)))
        (testing "and settings.security takes precedence over maven.user.conf"
          (System/setProperty "settings.security" "other.xml")
          (is (= "other.xml" (#'cipher/security-file))))
        (finally (System/clearProperty "maven.user.conf")
                 (System/clearProperty "settings.security"))))))

(let [{:keys [fail error]} (t/run-tests 'cipher-test)]
  (System/exit (if (zero? (+ fail error)) 0 1)))
