(ns babashka.run-all-libtests
  (:require
   [babashka.classpath :as cp :refer [add-classpath]]
   [babashka.core :refer [windows?]]
   [babashka.fs :as fs]
   [babashka.process :refer [sh shell]]
   [clojure.edn :as edn]
   [clojure.java.io :as io]
   [clojure.spec.test.alpha :as st]
   [clojure.string :as str]
   [clojure.test :as t :refer [*report-counters*]]))

;; Windows limits a command line to 32767 characters, so run-in-own-process
;; passes the classpath in a file.
(some-> (System/getenv "BABASHKA_LIBTEST_CLASSPATH_FILE") slurp add-classpath)

(def orig-spec-checking-fn @#'st/spec-checking-fn)

#_(defmethod t/report :begin-test-var [m]
  (prn m))

(defmethod t/report :end-test-var [_m]
  (when-let [rc *report-counters*]
    (let [{:keys [:fail :error]} @rc]
      (when (and (= "true" (System/getenv "BABASHKA_FAIL_FAST"))
                 (or (pos? fail) (pos? error)))
        (println "=== Failing fast")
        (System/exit 1)))))

(def ns-args (set (map symbol *command-line-args*)))

(def status (atom {}))

(defn test-namespace? [ns]
  (or (empty? ns-args)
      (contains? ns-args ns)))

(defn- filter-vars!
  [ns filter-fn]
  (doseq [[_name var] (ns-publics ns)]
    (when (:test (meta var))
      (when (not (filter-fn var))
        (alter-meta! var #(-> %
                              (assoc ::test (:test %))
                              (dissoc :test)))))))

(defn test-namespaces [& namespaces]
  (let [namespaces (seq (filter test-namespace? namespaces))]
    (when (seq namespaces)
      (let [namespaces namespaces]
        (doseq [n namespaces]
          (let [orchestra? (str/starts-with? (str n) "orchestra")]
            (if orchestra?
              nil ;; (alter-var-root #'st/spec-checking-fn (constantly ot/spec-checking-fn))
              (alter-var-root #'st/spec-checking-fn (constantly orig-spec-checking-fn)))
            (when-not orchestra?
              (require n)
              (when (and (= 'cloverage.report.console-test n) (windows?))
                (println "Skipping console-test/check-print-table on Windows (line ending mismatch)")
                (alter-meta! (resolve 'cloverage.report.console-test/check-print-table) assoc :skip-bb true))
              (when (and (= 'clojure.data.json-test n) (windows?))
                (println "Skipping data.json-test/pretty-print-nonescaped-unicode on Windows (line ending mismatch)")
                (alter-meta! (resolve 'clojure.data.json-test/pretty-print-nonescaped-unicode) assoc :skip-bb true))
              (doseq [v ('{clojure.tools.build.tasks.test-uber [test-conflicts-but-files]
                           compliment.sources.t-namespaces [ns-completion]
                           compojure.response-test [render-test]
                           compojure.route-test [files-route head-method resources-route]
                           lambdaisland.regal.parse-test [whitespace-round-trip]
                           reitit.ring-test [file-resource-handler-test]} n)]
                (alter-meta! (ns-resolve n v) assoc :skip-bb true))
              (when (windows?)
                (doseq [v ('{compliment.sources.t-class-members [literals-inference-test]
                             compliment.sources.t-resources [resources-test]
                             compojure.core-test [request-destructuring]} n)]
                  (alter-meta! (ns-resolve n v) assoc :skip-bb true)))
              (when (= 'promesa.tests.core-test n)
                (prn :os.arch (System/getProperty "os.arch"))
                (prn :os.name (System/getProperty "os.name"))
                (when (and (#{"x86_64" "amd64"} (System/getProperty "os.arch"))
                           (= "Mac OS X" (System/getProperty "os.name"))
                           )
                  (println "Disabling flaky promesa tests on macOS")
                  (doseq [v (vals (ns-interns (find-ns n)))]
                    (alter-meta! v assoc :flaky true))))
              (filter-vars! (find-ns n) #(-> % meta ((some-fn :skip-bb
                                                              ;; upstream libs mark tests that need
                                                              ;; the network with :integration
                                                              :integration
                                                              :test-check-slow
                                                              :flaky))
                                             not))
              (let [m (apply t/run-tests [n])]
                (swap! status (fn [status]
                                (merge-with + status (dissoc m :type))))))))))))

(defn- native? []
  (= "native" (System/getenv "BABASHKA_TEST_ENV")))

(defn- isolated?
  "Returns true if lib is marked :isolated and this is a full run, natively or outside Windows."
  [lib]
  (and (empty? ns-args)
       (or (native?) (not (windows?)))
       (:isolated (get (edn/read-string (slurp (io/resource "bb-tested-libs.edn"))) lib))))

(defn- run-in-own-process
  "Runs namespaces through this script in a new bb process.
  Returns the status of that run."
  [namespaces]
  (let [status-file (str (fs/create-temp-file))
        classpath-file (str (fs/create-temp-file))
        bb-cmd (if (native?)
                 [(str (fs/file (System/getProperty "user.dir") "bb"))]
                 ["clojure" "-M:babashka/dev"])]
    (spit classpath-file (cp/get-classpath))
    ;; An empty BABASHKA_CLASSPATH puts the working directory on the classpath.
    (apply shell {:continue true :env (-> (into {} (System/getenv))
                                          (dissoc "BABASHKA_CLASSPATH")
                                          (assoc "BABASHKA_LIBTEST_STATUS_FILE" status-file
                                                 "BABASHKA_LIBTEST_CLASSPATH_FILE" classpath-file))}
           (concat bb-cmd ["-f" "test-resources/lib_tests/babashka/run_all_libtests.clj"]
                   (map str namespaces)))
    (or (edn/read-string (slurp status-file)) {:fail 1})))

;; Standard test-runner for libtests
(let [lib-tests (edn/read-string (slurp (io/resource "bb-tested-libs.edn")))
      test-nss (atom [])
      isolated-nss (atom [])]
  (doseq [[libname {tns :test-namespaces skip-windows :skip-windows
                    :keys [test-paths git-url
                           git-sha flaky]}] lib-tests]
    (let [git-dir (format ".gitlibs/libs/%s/%s" libname git-sha)
          git-dir (fs/file (fs/home) git-dir)]
      (when (and (seq test-paths) (not (fs/exists? git-dir)))
        (println "Fetching" libname "at" git-sha)
        (sh "git" "clone" (str git-url) (str git-dir))
        (sh "git" "-C" (str git-dir) "checkout" git-sha))
      (doseq [p test-paths]
        (add-classpath (str (fs/file git-dir p)))))
    (when-not (and skip-windows (windows?))
      (cond flaky (println "Skipping" tns "because it's marked flaky")
            (isolated? libname) (when (seq tns) (swap! isolated-nss conj tns))
            :else (swap! test-nss into tns))))
  ;; Bind *ns* to prevent libs from mutating it as a side effect (e.g.
  ;; cloverage's instrument evals (ns ...) forms from sample files).
  (binding [*ns* *ns*]
    (apply test-namespaces @test-nss))
  (doseq [nss @isolated-nss]
    (swap! status #(merge-with + % (run-in-own-process nss)))))

;; Non-standard tests - These are tests with unusual setup around test-namespaces

;;;; doric

(defn test-doric-cyclic-dep-problem
  []
  (require '[doric.core :as d])
  ((resolve 'doric.core/table) [:a :b] [{:a 1 :b 2}]))

(when (test-namespace? 'doric.test.core)
  (test-doric-cyclic-dep-problem))

;;;; babashka.process
;; test built-in babashka.process
(test-namespaces 'babashka.process-test)

(when (= "native" (System/getenv "BABASHKA_TEST_ENV"))
  ;; test babashka.process from source
  #_{:clj-kondo/ignore [:duplicate-require]}
  (require '[babashka.process] :reload)
  (System/setProperty "babashka.process.test.reload" "true")
  (test-namespaces 'babashka.process-test 'babashka.process-exec-test))

;;;; babashka.ffi
;; The library ships its own suite; run it against the built-in namespace.
;; Unlike babashka.process, this one cannot be reloaded from source here: it
;; is a skin over java.lang.foreign, and those classes are not exposed to the
;; interpreter, so a :reload throws on the Arena import. The submodule source
;; is covered by being compiled into the binary under test.
(test-namespaces 'babashka.ffi-test)

;;;; clerk (native only - needs to run from Clerk's checkout dir)
;; Clerk tests shell out to a bb process in Clerk's gitlibs checkout.
;; The missing-hashes test is skipped: Clerk's analyzer treats files under
;; .gitlibs/ differently — it uses the git SHA as a stable hash instead of
;; re-analyzing the file (analyzer.clj ~line 552). This skips a macro
;; re-expansion that the test relies on to produce a "missing hash" scenario.
(let [clerk-nss (filter #(str/starts-with? (str %) "nextjournal.clerk.") ns-args)]
  (when (or (empty? ns-args) (seq clerk-nss))
    (if-not (= "native" (System/getenv "BABASHKA_TEST_ENV"))
      (println "Skipping Clerk tests (native only, set BABASHKA_TEST_ENV=native)")
      (let [git-sha (get-in (edn/read-string (slurp (io/resource "bb-tested-libs.edn")))
                          ['io.github.nextjournal/clerk :git-sha])
            git-dir (str (fs/file (fs/home) (format ".gitlibs/libs/io.github.nextjournal/clerk/%s" git-sha)))
            bb-cmd (str (fs/file (System/getProperty "user.dir") "bb"))
            test-script (str (fs/file git-dir "test_bb_libtests.clj"))
            clerk-ns-args (mapv str clerk-nss)]
      (spit test-script
            (str "(babashka.deps/add-deps '{:deps {nubank/matcher-combinators {:mvn/version \"3.5.1\"}
                                              org.clojure/test.check {:mvn/version \"1.1.1\"}
                                              io.github.cognitect-labs/test-runner {:git/tag \"v0.5.1\" :git/sha \"dfb30dd\"}}})\n"
                 "(babashka.classpath/add-classpath \"test\")\n"
                 "(require '[nextjournal.clerk.analyzer-test])\n"
                 "(alter-meta! (resolve 'nextjournal.clerk.analyzer-test/missing-hashes) assoc :skip-bb true)\n"
                 "(apply (requiring-resolve 'cognitect.test-runner/-main) \"-e\" \":skip-bb\""
                 (apply str (map #(str " \"-n\" \"" % "\"") clerk-ns-args))
                 " nil)"))
      (println "Running Clerk tests in" git-dir)
      (let [{:keys [exit]} (shell {:dir git-dir :continue true :env (dissoc (into {} (System/getenv)) "BABASHKA_CLASSPATH")} bb-cmd "-f" test-script)]
        (if (zero? exit)
          (swap! status update :test (fnil inc 0))
          (swap! status update :fail (fnil inc 0))))))))


;;;; nrepl
;; nREPL's own suite against the bundled server, from the checkout pinned in
;; bb-tested-libs.edn. Three of its test files need changes that sci can read.
;; Those copies live next to this one under nrepl/, each deviation marked
;; BB-TEST-PATCH, and they shadow the checkout. Everything else loads from the
;; checkout unchanged.

(def nrepl-namespaces
  '[nrepl.core-test
    nrepl.middleware.session-test
    nrepl.middleware.interruptible-eval-test
    nrepl.middleware.load-file-test
    nrepl.describe-test
    nrepl.edn-test
    nrepl.sanity-test
    nrepl.response-test
    nrepl.middleware-test
    nrepl.misc-test
    nrepl.util.lookup-test
    nrepl.middleware.print-test
    nrepl.transport-test])

(def nrepl-skipped
  "Upstream tests that need what the image does not have: Clojure's
  DynamicClassLoader, a JVMTI agent to stop a thread, GregorianCalendar, JVM
  frame names, and a var for every public (babashka's user/*input* is a value).
  read-timeout leaves 100ms between the client's poll and a 1100ms eval, which
  a slow CI machine overruns. concurrent-message-handling leaves 500ms between
  two evals, which a stall on the macOS Intel runner overruns."
  '{nrepl.core-test [concurrent-message-handling
                     hotloading-common-classloader-test
                     non-interruptible-stop-thread
                     read-timeout
                     session-*out*-writer-length-translation]
    nrepl.middleware.interruptible-eval-test [preserves-source-location-test]
    nrepl.util.lookup-test [bencode-test]})

(let [nrepl-nss (filter #(str/starts-with? (str %) "nrepl.") ns-args)]
  (when (and (or (empty? ns-args) (seq nrepl-nss))
             (not (windows?)))
    (if-not (= "native" (System/getenv "BABASHKA_TEST_ENV"))
      (println "Skipping nREPL's own tests (native only, set BABASHKA_TEST_ENV=native)")
      ;; the standard run above cloned the checkout and put its :test-paths on
      ;; the classpath, where our copies shadow the files we had to change
      (let [{:keys [git-sha]} (get (edn/read-string (slurp (io/resource "bb-tested-libs.edn")))
                                   'nrepl/nrepl)
            checkout (fs/file (fs/home) ".gitlibs" "libs" "nrepl" "nrepl" git-sha)
            nss (if (seq nrepl-nss) nrepl-nss nrepl-namespaces)]
        ;; core_test resolves its sample files against this
        (System/setProperty "nrepl.basedir" (str checkout))
        ;; babashka does not ship nrepl.spec, which core_test registers specs from
        (load-file (str (fs/file checkout "src" "clojure" "nrepl" "spec.clj")))
        (binding [*ns* *ns*
                  ;; the fixture set!s these, which needs a thread binding
                  *print-length* nil
                  *print-level* nil]
          (run! require nss)
          (doseq [[ns vars] nrepl-skipped
                  v vars]
            (some-> (find-ns ns) (ns-resolve v) (alter-meta! assoc :skip-bb true)))
          (doseq [n nss]
            (filter-vars! (find-ns n) #(-> % meta ((some-fn :skip-bb :flaky)) not))
            (swap! status (fn [st] (merge-with + st (dissoc (t/run-tests n) :type))))))))))

;;;; cider-nrepl
;; cider-nrepl's middleware suites against the bundled middleware, from the checkout pinned in bb-tested-libs.edn. Its src stays off
;; the classpath because a directory there would shadow the bundled cider.nrepl
;; namespaces. Three test files need changes. Their copies live under cider/,
;; each deviation marked BB-TEST-PATCH.

(def cider-nrepl-namespaces
  '[cider.nrepl.middleware.util.instrument-test
    cider.nrepl.middleware.debug-test
    cider.nrepl.middleware.debug-integration-test
    cider.nrepl.middleware.track-state-test
    cider.nrepl.middleware.test-test
    cider.nrepl.middleware.test.extensions-test
    cider.nrepl.middleware.inspect-test
    cider.nrepl.middleware.stacktrace-test
    cider.nrepl.middleware.apropos-test
    cider.nrepl.middleware.classify-symbols-test
    cider.nrepl.middleware.classpath-test
    cider.nrepl.middleware.clojuredocs-test
    cider.nrepl.middleware.enlighten-test
    cider.nrepl.middleware.macroexpand-test
    cider.nrepl.middleware.ns-test
    cider.nrepl.middleware.profile-test
    cider.nrepl.middleware.resource-test
    cider.nrepl.middleware.spec-test
    cider.nrepl.middleware.trace-test
    cider.nrepl.middleware.undef-test
    cider.nrepl.middleware.version-test])

(def cider-nrepl-skipped
  "Upstream tests that assert JVM specifics: the exact reify* expansion, an
  abort! that keeps the eval running, cider-nrepl's fn printing, and stepping
  into nrepl.server, whose bundled source var-code cannot read. test-all runs
  the project's tests, and the checkout is outside the working directory.
  test-output-test and display-namespaces-option-test expect \\n, and println
  and pprint write \\r\\n on Windows.
  bb bundles clojure.core and cider-nrepl as sources outside jars, keeps no
  :inline metadata on vars and does not ship the ClojureDocs export. The
  ClojureScript tests need a compiler env.
  The native run puts no project directory on the classpath for ns-load-all
  to load. resources-list-test expects / in paths, and Windows paths use \\."
  (cond-> '{cider.nrepl.middleware.util.instrument-test [instrument-reify-test]
            cider.nrepl.middleware.debug-test [abort-without-session-thread-test]
            cider.nrepl.middleware.debug-integration-test [debug-expression-test
                                                           step-in-to-function-in-jar-test]
            cider.nrepl.middleware.test-test [only-smoke-test-run-test-deprecated
                                              deprecated-ops-test]
            cider.nrepl.middleware.ns-test [ns-path-integration-test
                                            deprecated-ops-test
                                            ns-vars-including-privates-test
                                            ns-vars-with-meta-integration-test
                                            ns-vars-with-meta-including-privates-test
                                            resolve-missing-cljs-env-test
                                            resolve-alias-integration-test]
            cider.nrepl.middleware.classify-symbols-test [classify-symbols-test]
            cider.nrepl.middleware.clojuredocs-test [clojuredocs-refresh-cache-integration-test
                                                     deprecated-ops-test]}
    (windows?) (-> (update 'cider.nrepl.middleware.test-test conj 'test-output-test)
                   (update 'cider.nrepl.middleware.resource-test (fnil conj []) 'resources-list-test)
                   (update 'cider.nrepl.middleware.macroexpand-test (fnil conj []) 'display-namespaces-option-test))
    (native?) (update 'cider.nrepl.middleware.ns-test conj 'ns-load-all-integration-test)))

(let [cider-nss (filter #(str/starts-with? (str %) "cider.nrepl.") ns-args)]
  (when (or (empty? ns-args) (seq cider-nss))
    (if (isolated? 'cider/cider-nrepl)
      (swap! status #(merge-with + % (run-in-own-process cider-nrepl-namespaces)))
      (let [nss (if (seq cider-nss) cider-nss cider-nrepl-namespaces)]
        (binding [*ns* *ns*]
          (run! require nss)
          (doseq [[ns vars] cider-nrepl-skipped
                  v vars]
            (some-> (find-ns ns) (ns-resolve v) (alter-meta! assoc :skip-bb true)))
          (doseq [n nss]
            (filter-vars! (find-ns n) #(-> % meta ((some-fn :skip-bb :flaky)) not))
            (swap! status (fn [st] (merge-with + st (dissoc (t/run-tests n) :type))))))))))

;;;; final exit code

(let [{:keys [:test :fail :error] :as m} @status]
  (prn m)
  (some-> (System/getenv "BABASHKA_LIBTEST_STATUS_FILE") (spit (pr-str m)))
  (when-not (pos? (or test 0))
    (System/exit 1))
  (if (pos? (+ (or fail 0) (or error 0)))
    (System/exit 1)
    (System/exit 0)))
