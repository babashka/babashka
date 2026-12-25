#!/usr/bin/env bb
;; babashka.impl.mvn.pom's interpolation against the cases of
;; maven-model-builder's AbstractModelInterpolatorTest (Maven 3.10.3) that
;; concern what resolution reads: versions, properties, repository urls.
;; Run: ./bb -cp resources/src/babashka script/mvn_oracle/interpolation_test.clj
(ns interpolation-test
  (:require [babashka.impl.mvn.pom :as pom]
            [clojure.test :as t :refer [deftest is testing]]))

(defn- model
  "The effective model of a parentless POM with `body`, no repository."
  ([body] (model body nil))
  ([body basedir]
   (pom/effective-model (pom/parse (str "<project><modelVersion>4.0.0</modelVersion>"
                                        "<groupId>org.test</groupId><artifactId>foo</artifactId><version>3.8.1</version>"
                                        body "</project>"))
                        {:read-pom (constantly nil) :cache (atom {}) :basedir basedir})))

(defn- dep-version [m] (:version (first (:dependencies m))))
(defn- dep [v] (str "<dependencies><dependency><groupId>g</groupId><artifactId>a</artifactId><version>" v "</version></dependency></dependencies>"))

(deftest dependency-version-test
  (testing "testShouldInterpolateDependencyVersionToSetSameAsProjectVersion"
    (is (= "3.8.1" (dep-version (model (dep "${version}")))))
    (is (= "3.8.1" (dep-version (model (dep "${project.version}")))))
    (is (= "3.8.1" (dep-version (model (dep "${pom.version}"))))))
  (testing "testShouldNotInterpolateDependencyVersionWithInvalidReference"
    (is (= "${something}" (dep-version (model (dep "${something}"))))))
  (testing "testTwoReferences"
    (is (= "foo-3.8.1" (dep-version (model (dep "${artifactId}-${version}"))))))
  (testing "the POM's name resolves and an unset name stays literal"
    (is (= "1" (dep-version (model (str "<name>1</name>" (dep "${project.name}"))))))
    (is (= "${name}" (dep-version (model (dep "${name}")))))))

(defn- property [m k] (get (:properties m) k))

(deftest properties-test
  (testing "testShouldNotThrowExceptionOnReferenceToNonExistentValue"
    (is (= "${test}/somepath" (property (model "<properties><p>${test}/somepath</p></properties>") "p"))))
  (testing "testShouldNotThrowExceptionOnReferenceToValueContainingNakedExpression"
    (is (= "test/somepath" (property (model "<properties><test>test</test><p>${test}/somepath</p></properties>") "p"))))
  (testing "testShouldThrowExceptionOnRecursiveScmConnectionReference"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo
                          #"^Resolving expression: '\$\{p\}': Detected the following recursive expression cycle in 'p': \[p\]$"
                          (model "<properties><p>${p}/somepath</p></properties>"))))
  (testing "a cycle compares expressions without their pom. and project. prefixes"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo
                          #"cycle in '(pom\.)?p': \[p\]$"
                          (model "<properties><p>${pom.p}</p><pom.p>${p}</pom.p></properties>")))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo
                          #"cycle in '(project\.)?p': \[p\]$"
                          (model "<properties><p>${project.p}</p><project.p>${p}</project.p></properties>"))))
  (testing "a dependency can use a property whose value is the project. or pom. expression of the same name"
    (doseq [[properties expression version] [["<p>${project.p}</p><project.p>7</project.p>" "${p}" "7"]
                                             ["<project.p>${p}</project.p><p>7</p>" "${project.p}" "7"]
                                             ["<p>${pom.p}</p><pom.p>7</pom.p>" "1.${p}" "1.7"]
                                             ["<version>${project.version}</version>" "${version}" "3.8.1"]
                                             ["<foo.version>${version}</foo.version><version>${project.version}</version>" "${foo.version}" "3.8.1"]]]
      (testing (str properties " " expression)
        (is (= version (dep-version (model (str "<properties>" properties "</properties>" (dep expression)))))))))
  (testing "a property whose value is an unknown project. expression of the same name fails"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo
                          #"cycle in 'project.p': \[p\]$"
                          (model (str "<properties><p>${project.p}</p></properties>" (dep "${p}"))))))
  (testing "testEnvars"
    ;; HOME is not set on Windows, so any plainly named variable will do
    (let [[k v] (first (filter (fn [[k v]] (and (seq v) (re-matches #"[A-Za-z_][A-Za-z0-9_]*" k)))
                               (System/getenv)))]
      (is (= v (property (model (str "<properties><outputDirectory>${env." k "}</outputDirectory></properties>"))
                         "outputDirectory")))))
  (testing "testEnvarExpressionThatEvaluatesToNullReturnsTheLiteralString"
    (is (= "${env.DOES_NOT_EXIST}" (property (model "<properties><p>${env.DOES_NOT_EXIST}</p></properties>") "p"))))
  (testing "testExpressionThatEvaluatesToNullReturnsTheLiteralString"
    (is (= "${DOES_NOT_EXIST}" (property (model "<properties><p>${DOES_NOT_EXIST}</p></properties>") "p"))))
  (testing "a property chain resolves through every step"
    (is (= "1.2.3" (property (model "<properties><a>1.2.3</a><b>${a}</b><c>${b}</c></properties>") "c")))))

(defn- with-property [k v f]
  (System/setProperty k v)
  (try (f) (finally (System/clearProperty k))))

(deftest external-test
  (let [external (fn [body]
                   (pom/effective-model (pom/parse (str "<project><groupId>g</groupId><artifactId>a</artifactId><version>1</version>" body "</project>"))
                                        {:read-pom (constantly nil) :cache (atom {}) :external true}))
        resolved (fn [expression] (property (external (str "<properties><p>" expression "</p></properties>")) "p"))
        file-profile (str "<profiles><profile><id>f</id><activation><activeByDefault>true</activeByDefault><file><missing>/none</missing></file></activation>"
                          "<properties><q>1</q></properties></profile></profiles>")]
    (testing "${env.PATH}, ${user.home} and ${bb.test} stay literal"
      (with-property "bb.test" "1"
        #(doseq [expression ["${env.PATH}" "${user.home}" "${bb.test}"]]
           (is (= expression (resolved expression))))))
    (testing "${java.version}, ${os.name}, ${maven.bb.test}, ${revision}, ${changelist}, ${sha1} and the separators resolve"
      (is (= (System/getProperty "java.version") (resolved "${java.version}")))
      (is (= (System/getProperty "os.name") (resolved "${os.name}")))
      (doseq [k ["file.separator" "path.separator" "line.separator"]]
        (is (= (System/getProperty k) (resolved (str "${" k "}")))))
      (with-property "maven.bb.test" "1" #(is (= "1" (resolved "${maven.bb.test}"))))
      (doseq [k ["revision" "changelist" "sha1"]]
        (with-property k "2" #(is (= "2" (resolved (str "${" k "}")))))))
    (testing "${maven.repo.central} is the URL of Maven Central by default"
      (is (= "https://repo.maven.apache.org/maven2" (resolved "${maven.repo.central}"))))
    (testing "${project.build.sourceEncoding}, ${project.reporting.outputEncoding} and ${project.build.outputTimestamp} have a default"
      (is (= "UTF-8" (resolved "${project.build.sourceEncoding}")))
      (is (= "UTF-8" (resolved "${project.reporting.outputEncoding}")))
      (is (= "1980-02-01T00:00:00Z" (resolved "${project.build.outputTimestamp}"))))
    (testing "the default of ${project.build.sourceEncoding} takes precedence over a system property"
      (with-property "project.build.sourceEncoding" "ISO-8859-1"
        #(do (is (= "UTF-8" (property (model "<properties><p>${project.build.sourceEncoding}</p></properties>") "p")))
             (with-property "maven.model.dependencyInterpolation.full" "true"
               (fn [] (is (= "UTF-8" (resolved "${project.build.sourceEncoding}"))))))))
    (testing "the system property maven.repo.central takes precedence over the default"
      (with-property "maven.repo.central" "https://example.com" #(is (= "https://example.com" (resolved "${maven.repo.central}")))))
    (testing "a property of the POM takes precedence over the default"
      (is (= "ISO-8859-1" (property (external "<properties><project.build.sourceEncoding>ISO-8859-1</project.build.sourceEncoding><p>${project.build.sourceEncoding}</p></properties>") "p"))))
    (testing "a profile with a file activation is inactive"
      (is (nil? (property (external file-profile) "q"))))
    (testing "maven.model.dependencyInterpolation.full true resolves ${user.home} and activates the file profile"
      (with-property "maven.model.dependencyInterpolation.full" "true"
        (fn []
          (is (= (System/getProperty "user.home") (resolved "${user.home}")))
          (is (= "1" (property (external file-profile) "q"))))))
    (testing "a BOM imported by a local POM leaves ${user.home} literal"
      (let [bom (str "<project><groupId>g</groupId><artifactId>bom</artifactId><version>1</version><dependencyManagement>"
                     (dep "${user.home}") "</dependencyManagement></project>")
            local (str "<dependencyManagement><dependencies><dependency><groupId>g</groupId><artifactId>bom</artifactId><version>1</version>"
                       "<type>pom</type><scope>import</scope></dependency></dependencies></dependencyManagement>"
                       "<dependencies><dependency><groupId>g</groupId><artifactId>a</artifactId></dependency></dependencies>")]
        (is (= "${user.home}"
               (dep-version (pom/effective-model
                             (pom/parse (str "<project><groupId>g</groupId><artifactId>l</artifactId><version>1</version>" local "</project>"))
                             {:read-pom (constantly bom) :cache (atom {}) :basedir "/none"}))))))))

(deftest basedir-test
  (testing "testBasedir"
    (is (= "file://localhost/myBasedir/temp-repo"
           (:url (first (:repositories (model "<repositories><repository><id>r</id><url>file://localhost/${basedir}/temp-repo</url></repository></repositories>" "myBasedir")))))))
  (testing "testShouldInterpolateUnprefixedBasedirExpression, project.basedir too"
    (is (= "/test/path/x" (property (model "<properties><p>${project.basedir}/x</p></properties>" "/test/path") "p"))))
  (testing "no basedir, a repository POM: the expression stays"
    (is (= "${basedir}/x" (property (model "<properties><p>${basedir}/x</p></properties>") "p")))))

(let [{:keys [fail error]} (t/run-tests 'interpolation-test)]
  (System/exit (if (zero? (+ fail error)) 0 1)))
