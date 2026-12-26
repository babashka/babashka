;; Generates the key stores for ssl-context-test: bb test-resources/ssl/generate.clj
(require '[babashka.fs :as fs]
         '[babashka.process :as p])

(def ssl-dir (fs/parent *file*))
(def server-store (str (fs/path ssl-dir "server.p12")))
(def ca-store (str (fs/path ssl-dir "ca.p12")))

(defn keytool [& args]
  (apply p/shell "keytool" args))

(defn store [file]
  ["-keystore" file "-storetype" "PKCS12" "-storepass" "changeit"])

(defn genkeypair [file alias cn & args]
  (apply keytool "-genkeypair" "-alias" alias "-keyalg" "EC" "-groupname" "secp256r1"
         "-dname" (str "CN=" cn) (concat args (store file))))

(def hundred-years ["-validity" "36500"])
(def expired ["-startdate" "2020/01/01 00:00:00" "-validity" "1"])

(fs/with-temp-dir [tmp {}]
  (let [ca-keys (str (fs/path tmp "ca-keys.p12"))
        ca-cert (str (fs/path tmp "ca.crt"))
        sign (fn [alias host validity]
               (let [csr (str (fs/path tmp (str alias ".csr")))
                     crt (str (fs/path tmp (str alias ".crt")))]
                 (genkeypair server-store alias host)
                 (apply keytool "-certreq" "-alias" alias "-file" csr (store server-store))
                 (apply keytool "-gencert" "-alias" "ca" "-infile" csr "-outfile" crt
                        "-ext" (str "SAN=dns:" host) (concat validity (store ca-keys)))
                 (apply keytool "-importcert" "-noprompt" "-alias" alias "-file" crt
                        (store server-store))))]
    (run! fs/delete-if-exists [server-store ca-store])
    (apply genkeypair ca-keys "ca" "bb-test-ca" "-ext" "bc:c" hundred-years)
    (apply keytool "-exportcert" "-alias" "ca" "-file" ca-cert (store ca-keys))
    (apply keytool "-importcert" "-noprompt" "-alias" "ca" "-file" ca-cert (store ca-store))
    (apply keytool "-importcert" "-noprompt" "-alias" "ca" "-file" ca-cert (store server-store))
    (sign "valid" "localhost" hundred-years)
    (sign "expired" "localhost" expired)
    (sign "wrong-host" "example.com" hundred-years)
    (apply genkeypair server-store "self-signed" "localhost" "-ext" "SAN=dns:localhost" hundred-years)
    (apply keytool "-delete" "-alias" "ca" (store server-store))))
