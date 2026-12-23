#!/usr/bin/env bb
;; babashka.impl.mvn.settings: what resolution reads from settings.xml, and
;; mirror matching after Maven's DefaultMirrorSelector.
;; Run: ./bb -cp resources/src/babashka script/mvn_oracle/settings_test.clj
(ns settings-test
  (:require [babashka.fs :as fs]
            [babashka.impl.mvn.repo :as repo]
            [babashka.impl.mvn.settings :as settings]
            [clojure.test :as t :refer [deftest is testing]]
            [clojure.tools.deps.extensions :as ext]
            [clojure.tools.deps.extensions.maven]
            [clojure.tools.deps.util.session :as session]))

(def settings-xml
  "<settings>
     <servers>
       <server><id>nexus</id><username>${env.PATH}</username><password>secret</password>
         <configuration><httpHeaders><property><name>Job-Token</name><value>${env.PATH}</value></property></httpHeaders></configuration>
       </server>
     </servers>
     <mirrors>
       <mirror><id>internal</id><url>https://nexus.example.com/maven2</url><mirrorOf>*,!clojars</mirrorOf></mirror>
     </mirrors>
     <proxies>
       <proxy><id>corp</id><active>true</active><protocol>https</protocol><host>proxy.example.com</host><port>3128</port><nonProxyHosts>localhost|*.example.com</nonProxyHosts></proxy>
       <proxy><id>off</id><active>false</active><protocol>http</protocol><host>old.example.com</host><port>8080</port></proxy>
     </proxies>
     <profiles>
       <profile>
         <id>always</id>
         <activation><activeByDefault>true</activeByDefault></activation>
         <repositories><repository><id>always-repo</id><url>https://always.example.com/</url></repository></repositories>
         <properties><foo>bar</foo></properties>
       </profile>
       <profile>
         <id>listed</id>
         <repositories><repository><id>listed-repo</id><url>https://listed.example.com/</url></repository></repositories>
       </profile>
       <profile>
         <id>dormant</id>
         <repositories><repository><id>dormant-repo</id><url>https://dormant.example.com/</url></repository></repositories>
       </profile>
     </profiles>
     <activeProfiles><activeProfile>listed</activeProfile></activeProfiles>
   </settings>")

(def parsed (settings/parse settings-xml))

(deftest parse-test
  (is (= {:username (System/getenv "PATH") :password "secret" :headers {"Job-Token" (System/getenv "PATH")}}
         (get-in parsed [:servers "nexus"])))
  (is (= [{:id "internal" :url "https://nexus.example.com/maven2" :mirror-of "*,!clojars" :mirror-of-layouts nil}] (:mirrors parsed)))
  (is (= [{:id "corp" :active true :protocol "https" :host "proxy.example.com" :port 3128
           :username nil :password nil :non-proxy-hosts "localhost|*.example.com"}
          {:id "off" :active false :protocol "http" :host "old.example.com" :port 8080
           :username nil :password nil :non-proxy-hosts nil}]
         (:proxies parsed)))
  (is (= ["listed"] (:active-profiles parsed)))
  (is (= {"foo" "bar"} (get-in parsed [:profiles "always" :properties])))
  (is (true? (get-in parsed [:profiles "always" :active-by-default]))))

(deftest boolean-case-test
  (testing "booleans ignore case, as Maven's settings reader parses them"
    (let [parsed (settings/parse "<settings><proxies><proxy><id>p</id><active>FALSE</active><host>h</host></proxy></proxies><profiles><profile><id>p</id><activation><activeByDefault>TRUE</activeByDefault></activation></profile></profiles></settings>")]
      (is (false? (:active (first (:proxies parsed)))))
      (is (true? (get-in parsed [:profiles "p" :active-by-default])))))
  (testing "a proxy without active is active"
    (is (true? (:active (first (:proxies (settings/parse "<settings><proxies><proxy><id>p</id><host>h</host></proxy></proxies></settings>")))))))
  (testing "a proxy without port has port 8080"
    (is (= 8080 (:port (first (:proxies (settings/parse "<settings><proxies><proxy><id>p</id><host>h</host></proxy></proxies></settings>"))))))))

(deftest active-profile-repositories-test
  (is (= [{:id "always-repo" :url "https://always.example.com/"}
          {:id "listed-repo" :url "https://listed.example.com/"}]
         (settings/active-profile-repositories parsed))))

(deftest interpolate-test
  (is (= "x" (settings/interpolate "x")))
  (is (nil? (settings/interpolate nil)))
  (is (= (System/getProperty "user.home") (settings/interpolate "${user.home}")))
  (is (= "${no.such.property}" (settings/interpolate "${no.such.property}"))))

(deftest mirror-for-test
  (let [central {:id "central" :url "https://repo1.maven.org/maven2/"}
        clojars {:id "clojars" :url "https://repo.clojars.org/"}
        local {:id "local" :url "file:///tmp/repo/"}
        insecure {:id "insecure" :url "http://repo.example.com/"}
        m (fn [pattern] [{:id "m" :url "https://m/" :mirror-of pattern}])]
    (testing "id, wildcard, exclusion"
      (is (some? (settings/mirror-for (m "central") central)))
      (is (nil? (settings/mirror-for (m "central") clojars)))
      (is (some? (settings/mirror-for (m "*") clojars)))
      (is (nil? (settings/mirror-for (m "*,!clojars") clojars)))
      (is (some? (settings/mirror-for (m "*,!clojars") central))))
    (testing "external:* skips file and localhost repositories"
      (is (some? (settings/mirror-for (m "external:*") central)))
      (is (nil? (settings/mirror-for (m "external:*") local)))
      (is (nil? (settings/mirror-for (m "external:*") {:id "l" :url "http://localhost:8080/"}))))
    (testing "external:http:* only matches plain http"
      (is (some? (settings/mirror-for (m "external:http:*") insecure)))
      (is (nil? (settings/mirror-for (m "external:http:*") central))))
    (testing "the first matching mirror wins"
      (is (= "first" (:id (settings/mirror-for [{:id "first" :url "https://a/" :mirror-of "central"}
                                                {:id "second" :url "https://b/" :mirror-of "*"}]
                                               central)))))))

(def matches-pattern? #'settings/matches-pattern?)
(def external? #'settings/external?)
(def matches-layout? #'settings/matches-layout?)

(defn- repo
  ([id] (repo id (str "http://" id)))
  ([id url] {:id id :url url}))

(deftest external-url-test
  (testing "external"
    (doseq [url ["http://somehost" "http://somehost:9090/somepath" "ftp://somehost" "http://192.168.101.1" "http://"]]
      (is (external? (repo "foo" url)) url)))
  (testing "local"
    (doseq [url ["http://localhost:8080" "http://127.0.0.1:9090" "file://localhost/somepath"
                 "file://localhost/D:/somepath" "http://localhost" "http://127.0.0.1"
                 "file:///somepath" "file://D:/somepath" "FILE:///somepath"]]
      (is (not (external? (repo "foo" url))) url)))
  (testing "localhost is a host, not a substring"
    (is (external? (repo "foo" "http://localhost.example.com/")))
    (is (external? (repo "foo" "https://repo.example.com/localhost/")))))

(deftest patterns-test
  (doseq [[id pattern] [["a" "*"] ["a" "*,"] ["a" ",*,"] ["a" "a"] ["a" "a,"] ["a" ",a,"]
                        ["a" "a,b"] ["b" "a,b"] ["a" "*,b"] ["a" "*,!b"] ["c" "*,!a"] ["c" "!a,*"]]]
    (is (matches-pattern? pattern (repo id)) (pr-str id pattern)))
  (doseq [[id pattern] [["b" "a"] ["b" "a,"] ["b" ",a"] ["b" ",a,"] ["c" "a,b"] ["a" "*,!a"] ["a" "!a,*"]
                        ["c" "!a,!c"] ["d" "!a,!c*"]]]
    (is (not (matches-pattern? pattern (repo id))) (pr-str id pattern))))

(deftest patterns-with-external-test
  (let [local (repo "a" "http://localhost")]
    (is (matches-pattern? "*" local))
    (is (not (matches-pattern? "external:*" local)))
    (is (matches-pattern? "external:*,a" local))
    (is (not (matches-pattern? "external:*,!a" local)))
    (is (matches-pattern? "a,external:*" local))
    (is (not (matches-pattern? "!a,external:*" local)))
    (is (not (matches-pattern? "!a,external:*" (repo "c" "http://localhost"))))
    (is (matches-pattern? "!a,external:*" (repo "c" "http://somehost")))))

(deftest layout-pattern-test
  (doseq [pattern [nil "" "*" "default" "legacy,default" "default,legacy"]]
    (is (matches-layout? pattern "default") (pr-str pattern)))
  (doseq [pattern ["legacy" "legacy,!default" "!default,legacy" "*,!default" "!default,*"]]
    (is (not (matches-layout? pattern "default")) (pr-str pattern))))

(defn- mirror
  ([id mirror-of url] (mirror id mirror-of nil url))
  ([id mirror-of layouts url] {:id id :mirror-of mirror-of :mirror-of-layouts layouts :url url}))

(deftest mirror-lookup-test
  (let [a (mirror "a" "a" "http://a")
        b (mirror "b" "b" "http://b")
        c (mirror "c" "*" "http://wildcard")]
    (testing "by id"
      (is (= a (settings/mirror-for [a b] (repo "a" "http://a.a"))))
      (is (= b (settings/mirror-for [a b] (repo "b" "http://a.a"))))
      (is (nil? (settings/mirror-for [a b] (repo "c" "http://c.c")))))
    (testing "wildcard"
      (is (= a (settings/mirror-for [a b c] (repo "a" "http://a.a"))))
      (is (= c (settings/mirror-for [a b c] (repo "c" "http://c.c")))))))

(deftest mirror-first-match-test
  (let [a2 (mirror "a2" "a,b" "http://a2")
        a (mirror "a" "a" "http://a")
        a3 (mirror "a" "a" "http://a3")
        b (mirror "b" "b" "http://b")
        c (mirror "c" "d,e" "http://de")
        c2 (mirror "c" "*" "http://wildcard")
        c3 (mirror "c" "e,f" "http://ef")
        mirrors [a2 a a3 b c c2 c3]]
    (testing "an exact id beats an earlier pattern"
      (is (= a (settings/mirror-for mirrors (repo "a" "http://a.a"))))
      (is (= b (settings/mirror-for mirrors (repo "b" "http://a.a")))))
    (testing "the first matching pattern wins"
      (is (= c2 (settings/mirror-for mirrors (repo "c" "http://c.c"))))
      (is (= c (settings/mirror-for mirrors (repo "d" "http://d"))))
      (is (= c (settings/mirror-for mirrors (repo "e" "http://e"))))
      (is (= c2 (settings/mirror-for mirrors (repo "f" "http://f")))))))

(deftest mirror-layout-test
  (let [a (mirror "a" "a" nil "http://a")
        b (mirror "b" "a" "p2" "http://b")
        c (mirror "c" "*" nil "http://c")
        d (mirror "d" "*" "p2" "http://d")]
    (is (= a (settings/mirror-for [a] (repo "a"))))
    (is (nil? (settings/mirror-for [b] (repo "a"))))
    (is (= c (settings/mirror-for [c] (repo "a"))))
    (is (nil? (settings/mirror-for [d] (repo "a"))))))

(deftest server-headers-test
  (testing "a mirrored repository takes the headers of the mirror's server"
    (let [s (settings/parse (str "<settings><servers><server><id>corp</id><configuration><httpHeaders>"
                                 "<property><name>Private-Token</name><value>t</value></property>"
                                 "</httpHeaders></configuration></server></servers>"
                                 "<mirrors><mirror><id>corp</id><url>https://mirror.example.com/</url><mirrorOf>private</mirrorOf></mirror></mirrors></settings>"))]
      (is (= {"Private-Token" "t"} (:headers (repo/remote-repo s ["private" {:url "https://private.example.com/"}]))))
      (is (nil? (:headers (repo/remote-repo s ["other" {:url "https://other.example.com/"}])))))))

(deftest server-aliases-test
  (testing "the aliases b and c have the credentials of server a"
    (let [{:keys [servers]} (settings/parse (str "<settings><servers><server><id>a</id><username>u</username><password>p</password>"
                                                 "<aliases><alias>b</alias><alias>c</alias></aliases></server></servers></settings>"))]
      (is (= #{"a" "b" "c"} (set (keys servers))))
      (is (= {:username "u" :password "p"} (servers "a") (servers "b") (servers "c"))))))

(deftest server-credentials-test
  (let [s (settings/parse (str "<settings><servers>"
                               "<server><id>key</id><privateKey>/k</privateKey><passphrase>pp</passphrase></server>"
                               "<server><id>pass</id><password>p</password></server>"
                               "<server><id>env</id><username>u</username><password>${env.BB_TEST_UNSET_TOKEN}</password></server>"
                               "<server><id>bare</id></server>"
                               "</servers></settings>"))
        credentials #(:credentials (repo/remote-repo s [% {:url "https://example.com/"}]))]
    (testing "a server's private key and passphrase are credentials"
      (is (= {:private-key "/k" :passphrase "pp"} (credentials "key"))))
    (testing "a password without a username gives credentials without :auth"
      (is (= {:password "p"} (credentials "pass")))
      (is (nil? (:auth (repo/remote-repo s ["pass" {:url "https://example.com/"}])))))
    (testing "an unset ${env.BB_TEST_UNSET_TOKEN} password goes into :auth as written"
      (is (= ["u" "${env.BB_TEST_UNSET_TOKEN}"] (:auth (repo/remote-repo s ["env" {:url "https://example.com/"}])))))
    (testing "a server with only an id has no credentials"
      (is (nil? (credentials "bare"))))))

(deftest caller-servers-test
  (let [nexus {"nexus" {:url "https://nexus.example.com/" :username "u" :password "p"}}
        auth (fn [settings servers [id url]]
               (:auth (repo/remote-repo (assoc settings :caller-servers servers) [id {:url url}])))]
    (testing "a caller's server applies to the repository with its id and URL"
      (is (= ["u" "p"] (auth {} nexus ["nexus" "https://nexus.example.com/"]))))

    (testing "a URL without a trailing slash is the same repository"
      (is (= ["u" "p"] (auth {} nexus ["nexus" "https://nexus.example.com"]))))

    (testing "the same id at another URL gets no :auth"
      (is (nil? (auth {} nexus ["nexus" "https://other.example.com/"]))))

    (testing "another id at the same URL gets no :auth"
      (is (nil? (auth {} nexus ["other" "https://nexus.example.com/"]))))

    (testing "a caller's password a{b}c is not decrypted"
      (is (= ["u" "a{b}c"] (auth {} (assoc-in nexus ["nexus" :password] "a{b}c")
                                 ["nexus" "https://nexus.example.com/"]))))

    (testing "settings.xml wins over a caller's server with the same id"
      (is (= ["su" "sp"] (auth {:servers {"nexus" {:username "su" :password "sp"}}} nexus
                               ["nexus" "https://nexus.example.com/"]))))

    (testing "an entry without :url gets no :auth"
      (is (nil? (auth {} (update nexus "nexus" dissoc :url) ["nexus" "https://nexus.example.com/"]))))

    (testing "a mirror gets no :auth from a caller's server for the mirrored id"
      (is (nil? (auth {:mirrors [{:id "mir" :url "https://mirror.example.com/" :mirror-of "*"}]} nexus
                      ["nexus" "https://nexus.example.com/"]))))))

(deftest mirror-policy-test
  (let [s (settings/parse "<settings><mirrors><mirror><id>mir</id><url>https://mirror.example.com/</url><mirrorOf>*</mirrorOf></mirror></mirrors></settings>")
        merged (fn [a b] (repo/remote-repos {"central" (assoc a :url "https://a.example.com/")
                                             "clojars" (assoc b :url "https://b.example.com/")}
                                            s))]
    (testing "two repositories behind one mirror are one repository"
      (is (= ["mir"] (map :id (merged {} {}))))
      (is (= ["central" "clojars"] (:mirrored (first (merged {} {}))))))
    (testing "one enabled repository enables the mirror"
      (is (true? (get-in (first (merged {:snapshots {:enabled false}} {})) [:snapshots :enabled])))
      (is (true? (get-in (first (merged {} {:snapshots {:enabled false}})) [:snapshots :enabled])))
      (is (false? (get-in (first (merged {:snapshots {:enabled false}} {:snapshots {:enabled false}})) [:snapshots :enabled]))))
    (testing "the mirror ignores the update policy of a disabled repository"
      (is (= :daily (get-in (first (merged {:snapshots {:enabled false :update :always}} {})) [:snapshots :update]))))
    (testing "two enabled repositories merge into the more frequent update policy"
      (is (= {:enabled true :update :always :checksum :warn}
             (:releases (first (merged {:releases {:update :never}} {:releases {:update :always}})))))
      (is (= {:enabled true :update 5 :checksum :warn}
             (:releases (first (merged {:releases {:update 5}} {:releases {:update :daily}}))))))
    (let [checksum (fn [a b] (get-in (first (merged {:releases a} {:releases b})) [:releases :checksum]))
          disabled (fn [policy] {:enabled false :checksum policy})]
      (doseq [[a b expected] [[{:checksum :fail} {:checksum :ignore} :fail]
                              [{:checksum :fail} {:checksum :warn} :fail]
                              [{:checksum :warn} {:checksum :ignore} :warn]
                              [{:checksum :ignore} {:checksum :fail} :ignore]
                              [{:checksum :warn} {:checksum :fail} :warn]
                              [{:checksum :ignore} {:checksum :warn} :ignore]
                              [{:checksum :fail} {:checksum :fail} :fail]
                              [(disabled :fail) {:checksum :ignore} :fail]
                              [(disabled :fail) {:checksum :warn} :fail]
                              [(disabled :ignore) {:checksum :fail} :fail]
                              [{:checksum :fail} (disabled :ignore) :fail]]]
        (testing (str "repositories with releases " a " and " b " merge into checksum policy " expected)
          (is (= expected (checksum a b)))))
      (testing "aether.remoteRepositoryManager.rawRepositoryChecksumPolicyDowngrade applies the more lenient checksum policy"
        (System/setProperty "aether.remoteRepositoryManager.rawRepositoryChecksumPolicyDowngrade" "true")
        (try
          (is (= :ignore (checksum {:checksum :fail} {:checksum :ignore})))
          (is (= :ignore (checksum (disabled :fail) {:checksum :ignore})))
          (finally (System/clearProperty "aether.remoteRepositoryManager.rawRepositoryChecksumPolicyDowngrade")))))
    (testing "a :mvn/repos entry keeps its policies over a settings profile repository with the same id"
      (let [profile (settings/parse (str "<settings><profiles><profile><id>p</id><repositories>"
                                         "<repository><id>central</id><url>https://other.example.com/</url></repository>"
                                         "</repositories></profile></profiles><activeProfiles><activeProfile>p</activeProfile></activeProfiles></settings>"))
            repos (repo/remote-repos {"central" {:url "https://a.example.com/" :releases {:update :never}}} profile)]
        (is (= ["central"] (map :id repos)))
        (is (= :never (get-in (first repos) [:releases :update])))))
    (testing "a mirrored repository keeps its policies over a second one with the same original id"
      (let [repos (repo/remote-repos {"central" {:url "https://a.example.com/" :releases {:update :never}}}
                                     (assoc s :profiles {"p" {:repositories [{:id "central" :url "https://other.example.com/"}]}}
                                            :active-profiles ["p"]))]
        (is (= ["mir"] (map :id repos)))
        (is (= :never (get-in (first repos) [:releases :update])))))))

(deftest header-property-test
  (let [parse (fn [props]
                (settings/parse (str "<settings><servers><server><id>s</id><configuration><httpHeaders>"
                                     props "</httpHeaders></configuration></server></servers></settings>")))]
    (testing "header names are interpolated like values"
      (is (= {(str "X-" (System/getProperty "user.name")) "v"}
             (get-in (parse "<property><name>X-${user.name}</name><value>v</value></property>") [:servers "s" :headers]))))
    (testing "a blank value reads as an empty string"
      (doseq [value ["<value></value>" "<value> </value>"]]
        (is (= {"X" ""} (get-in (parse (str "<property><name>X</name>" value "</property>")) [:servers "s" :headers]))
            value)))
    (testing "a property with a blank name is left out"
      (is (nil? (get-in (parse "<property><name></name><value>v</value></property>") [:servers "s" :headers]))))
    (testing "of names that differ only in case, the last property wins"
      (is (= {"x" "b"} (get-in (parse "<property><name>X</name><value>a</value></property><property><name>x</name><value>b</value></property>")
                               [:servers "s" :headers]))))
    (testing "a property without a name or value element is an error"
      (doseq [props ["<property><value>v</value></property>" "<property><name>n</name></property>"]]
        (is (thrown-with-msg? clojure.lang.ExceptionInfo #"^Invalid httpHeaders property for server s in settings.xml"
                              (parse props))
            props)))))

(deftest settings-file-test
  (fs/with-temp-dir [dir {}]
    (let [write (fn [file id]
                  (fs/create-dirs (fs/parent (fs/file dir file)))
                  (spit (fs/file dir file) (str "<settings><servers><server><id>" id "</id></server></servers></settings>")))
          server-ids (fn [props]
                       (let [props (into {"user.home" (str dir)} (map (fn [[k v]] [k (str (fs/path dir v))])) props)
                             old (into {} (map (fn [k] [k (System/getProperty k)])) (keys props))]
                         (try
                           (doseq [[k v] props] (System/setProperty k v))
                           (vec (keys (:servers (settings/read-settings))))
                           (finally
                             (doseq [[k v] old]
                               (if v (System/setProperty k v) (System/clearProperty k)))))))]
      (write ".m2/settings.xml" "home")
      (write "conf/settings.xml" "conf")
      (write "other.xml" "other")
      (testing "settings are read from ~/.m2 by default"
        (is (= ["home"] (server-ids {}))))
      (testing "maven.user.conf replaces ~/.m2"
        (is (= ["conf"] (server-ids {"maven.user.conf" "conf"}))))
      (testing "maven.user.settings takes precedence over maven.user.conf"
        (is (= ["other"] (server-ids {"maven.user.settings" "other.xml"})))
        (is (= ["other"] (server-ids {"maven.user.settings" "other.xml" "maven.user.conf" "conf"}))))
      (testing "a missing file gives empty settings"
        (is (= [] (server-ids {"maven.user.settings" "none.xml"})))
        (is (= [] (server-ids {"maven.user.settings" "none.xml" "maven.user.conf" "conf"})))
        (is (= [] (server-ids {"maven.user.conf" "none"})))))))

(deftest local-repository-test
  (testing "localRepository in settings.xml is ignored"
    (fs/with-temp-dir [home {}]
      (fs/create-dirs (fs/file home ".m2"))
      (spit (fs/file home ".m2" "settings.xml") "<settings><localRepository>/elsewhere</localRepository></settings>")
      (let [real-home (System/getProperty "user.home")]
        (System/setProperty "user.home" (str home))
        (try
          (session/with-session
            (is (= (str (fs/path home ".m2" "repository"))
                   (:base (ext/lib-location 'g/a {:mvn/version "1"} {})))))
          (finally (System/setProperty "user.home" real-home)))))))

(let [{:keys [fail error]} (t/run-tests 'settings-test)]
  (System/exit (if (zero? (+ fail error)) 0 1)))
