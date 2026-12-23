(ns babashka.impl.mvn.cipher
  "Encrypted passwords in settings.xml, as tools.deps reads them: the
  legacy format of plexus-cipher and plexus-sec-dispatcher 2.0, which MIMA
  wires into Maven's settings decrypter. A password is a {...} blob: base64
  of an 8-byte salt, one byte of pad length, then AES/CBC/PKCS5 ciphertext.
  Key and IV are the SHA-256 digest of password and salt. The master
  password lives in settings-security.xml, encrypted the same way under the
  fixed password settings.security. After plexus-cipher and
  plexus-sec-dispatcher, Apache License 2.0, see NOTICE.md."
  {:no-doc true}
  (:require [babashka.fs :as fs]
            [babashka.impl.mvn.env :as env]
            [babashka.impl.mvn.xml :refer [child-text]]
            [clojure.string :as str])
  (:import [java.security MessageDigest]
           [java.util Arrays Base64]
           [javax.crypto Cipher]
           [javax.crypto.spec IvParameterSpec SecretKeySpec]))

(def ^:private master-key "settings.security")

;; DefaultPlexusCipher's ENCRYPTED_STRING_PATTERN: a blob is the text between
;; an unescaped { and the next unescaped }, surrounded by anything.
(def ^:private encrypted-re #"(?s).*?[^\\]?\{(.*?[^\\])\}.*")

(defn- encrypted?
  "True when s carries a {...} blob. A bare {} or escaped braces do not."
  [s]
  (boolean (and s (re-matches encrypted-re s))))

(defn- undecorate [s]
  (second (re-matches encrypted-re s)))

(defn- decrypt
  "The plaintext of a bare blob, without braces, under password."
  [^String blob ^String password]
  (let [all (.decode (Base64/getDecoder) blob)
        total (alength all)
        salt (Arrays/copyOfRange all 0 8)
        pad-len (aget all 8)
        ciphertext (Arrays/copyOfRange all 9 (- total pad-len))
        digest (doto (MessageDigest/getInstance "SHA-256")
                 (.update (.getBytes password "UTF-8"))
                 (.update salt 0 8))
        key-and-iv (.digest digest)
        cipher (doto (Cipher/getInstance "AES/CBC/PKCS5Padding")
                 (.init Cipher/DECRYPT_MODE
                        (SecretKeySpec. (Arrays/copyOfRange key-and-iv 0 16) "AES")
                        (IvParameterSpec. (Arrays/copyOfRange key-and-iv 16 32))))]
    (String. (.doFinal cipher ciphertext) "UTF-8")))

(defn- security-file
  "Returns the system property settings.security, or the path of settings-security.xml in the Maven user directory by default."
  []
  (or (System/getProperty "settings.security")
      (env/user-conf-file "settings-security.xml")))

(defn- read-master
  "The encrypted master from a settings-security.xml, following one
  <relocation> the way SecUtil does."
  [path]
  (let [root (babashka.impl.mvn.xml/parse (slurp path))]
    (if-let [relocation (child-text root "relocation")]
      (let [target (str (fs/path (fs/parent path) relocation))]
        (some-> (babashka.impl.mvn.xml/parse (slurp target)) (child-text "master")))
      (child-text root "master"))))

(defn master-password
  "The decrypted master password from file. Throws with a reason when the
  file is missing or has no master."
  [file]
  (when-not (fs/exists? file)
    (throw (ex-info (str "Cannot decrypt: " file " does not exist") {:file file})))
  (let [master (read-master file)]
    (when (str/blank? master)
      (throw (ex-info (str "Cannot decrypt: no master password in " file) {:file file})))
    (if (encrypted? master)
      (decrypt (undecorate master) master-key)
      master)))

(defn decrypt-password
  "Returns the plaintext of the {...} blob in s.
  Returns s if the blob is absent or does not decrypt.
  file is the settings-security.xml path, or the default one if absent."
  ([s] (decrypt-password s {}))
  ([s {:keys [file]}]
   (if-not (encrypted? s)
     s
     (try
       (decrypt (undecorate s) (master-password (or file (security-file))))
       (catch Exception _ s)))))
