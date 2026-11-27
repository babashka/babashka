(ns babashka.main
  {:no-doc true}
  (:refer-clojure :exclude [error-handler])
  (:require
   [aaaa-this-has-to-be-first.because-patches]
   [babashka.deps :as bdeps]
   [babashka.fs :as fs]
   [babashka.impl.bencode :refer [bencode-namespace]]
   [babashka.impl.cheshire :refer [cheshire-core-namespace
                                   cheshire-factory-namespace
                                   cheshire-generate-namespace]]
   [babashka.impl.classes :as classes :refer [classes-namespace]]
   [babashka.impl.classpath :as cp :refer [classpath-namespace]]
   [babashka.impl.cli :as cli]
   [babashka.impl.clojure.core :as core :refer [core-extras]]
   [babashka.impl.clojure.core.async :refer [async-namespace
                                             async-protocols-namespace]]
   [babashka.impl.clojure.instant :as instant]
   [babashka.impl.clojure.java.browse :refer [browse-namespace]]
   [babashka.impl.clojure.java.javadoc :refer [javadoc-namespace]]
   [babashka.impl.clojure.java.io :refer [io-namespace]]
   [babashka.impl.clojure.java.process :refer [cjp-namespace]]
   [babashka.impl.clojure.java.shell :refer [shell-namespace]]
   [babashka.impl.clojure.main :as clojure-main :refer [demunge]]
   [babashka.impl.clojure.repl :refer [repl-namespace]]
   [babashka.impl.clojure.math :refer [math-namespace]]
   [babashka.impl.clojure.reflect :refer [reflect-namespace]]
   [babashka.impl.clojure.stacktrace :refer [stacktrace-namespace]]
   [babashka.impl.clojure.tools.reader :refer [reader-namespace]]
   [babashka.impl.clojure.tools.reader-types :refer [edn-namespace
                                                     reader-types-namespace]]
   [babashka.impl.clojure.zip :refer [zip-namespace]]
   [babashka.impl.common :as common]
   [babashka.impl.core :as bbcore]
   [babashka.impl.curl :refer [curl-namespace]]
   [babashka.impl.data :as data]
   [babashka.impl.data-json :refer [data-json-namespace]]
   [babashka.impl.datafy :refer [datafy-namespace]]
   [babashka.impl.deps :as deps :refer [deps-namespace]]
   [babashka.impl.edamame :refer [edamame-namespace]]
   [babashka.impl.error-handler :refer [error-handler]]
   [babashka.impl.features :as features]
   [babashka.impl.ffi :refer [ffi-namespace]]
   [babashka.impl.fs :refer [fs-namespace]]
   [babashka.impl.http-client :refer [http-client-namespace
                                      http-client-websocket-namespace
                                      http-client-interceptors-namespace]]
   [babashka.impl.markdown :as md]
   [babashka.impl.nrepl-server :refer [nrepl-server-namespace sci-helpers-namespace]]
   [babashka.impl.pods :as pods]
   [babashka.impl.pprint :refer [pprint-namespace]]
   [babashka.impl.print-deps :as print-deps]
   [babashka.impl.process :refer [process-namespace]]
   [babashka.impl.terminal :refer [terminal-namespace]]
   [babashka.impl.protocols :refer [protocols-namespace]]
   [babashka.impl.deftype :as bb-deftype :refer [deftype-fn]]
   [babashka.impl.proxy :refer [proxy-fn]]
   [babashka.impl.reify2 :refer [reify-fn]]
   [babashka.impl.repl :as repl]
   [babashka.impl.rewrite-clj :as rewrite]
   [babashka.impl.sci :refer [sci-core-namespace]]
   [babashka.impl.server :refer [clojure-core-server-namespace]]
   [babashka.impl.socket-repl :as socket-repl]
   [babashka.impl.tasks :as tasks :refer [tasks-namespace]]
   [babashka.impl.tools-deps :as tools-deps]
   [babashka.impl.test :as t]
   [babashka.impl.tools.cli :refer [tools-cli-namespace]]
   [babashka.impl.uberscript :as uberscript]
   [babashka.nrepl.server :as nrepl-server]
   [babashka.wait :refer [wait-namespace]]
   [clojure.edn :as edn]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [edamame.core :as edamame]
   [sci.addons :as addons]
   [sci.core :as sci]
   [sci.ctx-store :as ctx-store]
   [sci.impl.copy-vars :as sci-copy-vars]
   [sci.impl.io :as sio]
   [sci.impl.namespaces :as sci-namespaces]
   [sci.impl.parser]
   [sci.impl.types :as sci-types])
  (:gen-class))

(def windows? (fs/windows?))

;; The root deps.edn patch, see babashka.impl.tools-deps.

(if-not windows?
  (do ;; see https://github.com/oracle/graal/issues/1784
    (require 'babashka.impl.pipe-signal-handler)
    (let [handle-pipe! (resolve 'babashka.impl.pipe-signal-handler/handle-pipe!)]
      (def handle-pipe! @handle-pipe!))
    (let [pipe-signal-received? (resolve 'babashka.impl.pipe-signal-handler/pipe-signal-received?)]
      (def pipe-signal-received? @pipe-signal-received?))
    ;; JVM_FindSignal called:  Unimplemented
    (require 'babashka.impl.sigint-handler)
    (def handle-sigint! @(resolve 'babashka.impl.sigint-handler/handle-sigint!)))
  (do
    (def handle-pipe! (constantly nil))
    (def pipe-signal-received? (constantly false))
    (def handle-sigint! (constantly nil))))

(def signal-ns {'pipe-signal-received? (sci/copy-var pipe-signal-received? (sci/create-ns 'babashka.signal nil))})

(sci/alter-var-root sci/in (constantly *in*))
(sci/alter-var-root sci/out (constantly *out*))
(sci/alter-var-root sci/err (constantly *err*))
(sci/alter-var-root sci/read-eval (constantly *read-eval*))

(set! *warn-on-reflection* true)
;; To detect problems when generating the image, run:
;; echo '1' | java -agentlib:native-image-agent=config-output-dir=/tmp -jar target/babashka-xxx-standalone.jar '...'
;; with the java provided by GraalVM.

(def version common/version)

(def build-commit-sha (or (System/getenv "BABASHKA_SHA") ""))

(defn parse-version [version]
  (mapv #(Integer/parseInt %)
        (-> version
            (str/replace "-SNAPSHOT" "")
            (str/split #"\."))))
(def version-data (parse-version version))

(defn print-version []
  (println (str "babashka v" version)))

(defn command? [x]
  (case x
    ("clojure"
     "version"
     "help"
     "doc"
     "tasks"
     "run"
     "uberjar"
     "uberscript"
     "repl"
     "socket-repl"
     "nrepl-server"
     "describe"
     "print-deps"
     "prepare") true
    false))

(defn print-error [& msgs]
  (binding [*out* *err*]
    (apply println msgs)))

(def option-table
  "bb's global and evaluation options, once: the help text renders them and
  shell completion offers them, so the two cannot drift apart. `:section`
  `:other` is not rendered, those are spelled out under Help."
  [{:section :global :flags ["-cp" "--classpath"] :doc "Classpath to use. Overrides bb.edn classpath."}
   {:section :global :flags ["--debug"] :doc "Print debug information and internal stacktrace in case of exception."}
   {:section :global :flags ["--init"] :arg "<file>" :doc "Load file after any preloads and prior to evaluation/subcommands."}
   {:section :global :flags ["--config"] :arg "<file>" :doc "Replace bb.edn with file. Defaults to bb.edn adjacent to invoked file or bb.edn in current dir. Relative paths are resolved relative to bb.edn."}
   {:section :global :flags ["--deps-root"] :arg "<dir>" :doc "Treat dir as root of relative paths in config."}
   {:section :global :flags ["--prn"] :doc "Print result via clojure.core/prn"}
   {:section :global :flags ["--force-exit"] :doc "Force exiting even when non-daemon threads are still running"}
   {:section :global :flags ["-Sforce"] :doc "Force recalculation of the classpath (don't use the cache)"}
   {:section :global :flags ["-Sdeps"] :doc "Deps data to use as the last deps file to be merged"}
   {:section :global :flags ["-f" "--file"] :arg "<path>" :doc "Run file"}
   {:section :global :flags ["--jar"] :arg "<path>" :doc "Run uberjar"}
   {:section :eval :flags ["-e" "--eval"] :arg "<expr>" :doc "Evaluate an expression."}
   {:section :eval :flags ["-m" "--main"] :arg "<ns|var>" :doc "Call the -main function from a namespace or call a fully qualified var."}
   {:section :eval :flags ["-x" "--exec"] :arg "<var>" :doc "Call the fully qualified var. Args are parsed by babashka CLI."}
   {:section :other :flags ["--version"] :doc "Print the current version of babashka."}
   {:section :other :flags ["--help" "-h"] :doc "Print this help text."}])

(defn- render-opts
  "The lines for one section of the help text, docs aligned on `col`."
  [section col]
  (->> option-table
       (filter #(= section (:section %)))
       (map (fn [{:keys [flags arg doc]}]
              (let [label (str "  " (str/join ", " flags) (when arg (str " " arg)))]
                (str label (apply str (repeat (max 1 (- col (count label))) \space)) doc))))
       (str/join "\n")))

(defn option-completions
  "`[flag doc]` for every option worth offering on a dash-prefixed word."
  []
  (for [{:keys [flags doc]} option-table
        flag flags]
    [flag doc]))

(defn print-help []
  (println (str "Babashka v" version))
  (println (str "
Usage: bb [svm-opts] [global-opts] [eval opts] [cmdline args]
or:    bb [svm-opts] [global-opts] file [cmdline args]
or:    bb [svm-opts] [global-opts] task [cmdline args]
or:    bb [svm-opts] [global-opts] subcommand [subcommand opts] [cmdline args]

Substrate VM opts:

  -D<property>=<value>     Set a system property (e.g. -Dx.y=99).
  -Xmx<size>[g|G|m|M|k|K]  Set a maximum heap size (e.g. -Xmx256M to limit the heap to 256MB).
  -XX:PrintFlags=          Print all Substrate VM options.

Global opts:

" (render-opts :global 20) "

Help:

  help, -h or -?     Print this help text.
  version            Print the current version of babashka.
  describe           Print an EDN map with information about this version of babashka.
  doc <var|ns>       Print docstring of var or namespace. Requires namespace if necessary.

Evaluation:

" (render-opts :eval 23) "

REPL:

  repl                 Start REPL.
  repl --connect [addr] Connect to an nREPL server. Reads .nrepl-port by default.
  socket-repl  [addr]  Start a socket REPL. Address defaults to localhost:1666.
  nrepl-server [addr]  Start nREPL server. Address defaults to localhost:1667.

Tasks:

  tasks       Print list of available tasks.
  run <task>  Run task. See run --help for more details.

Clojure:

  clojure [args...]  Invokes clojure. Takes same args as the official clojure CLI.

Packaging:

  uberscript <file> [eval-opt]  Collect all required namespaces from the classpath into a single file. Accepts additional eval opts, like `-m`.
  uberjar    <jar>  [eval-opt]  Similar to uberscript but creates jar file.
  prepare                       Download deps & pods defined in bb.edn and cache their metadata. Only an optimization, this will happen on demand when needed.

In- and output flags (only to be used with -e one-liners):

  -i                 Bind *input* to a lazy seq of lines from stdin.
  -I                 Bind *input* to a lazy seq of EDN values from stdin.
  -o                 Write lines to stdout.
  -O                 Write EDN values to stdout.
  --stream           Stream over lines or EDN values from stdin. Combined with -i or -I *input* becomes a single value per iteration.

Tooling:

  print-deps [--format <deps | classpath>]: prints a deps.edn map or classpath
    with built-in deps and deps from bb.edn.

File names take precedence over subcommand names.
Remaining arguments are bound to *command-line-args*.
Use -- to separate script command line args from bb command line args.
When no eval opts or subcommand is provided, the implicit subcommand is repl.")))

(defn print-doc [ctx command-line-args]
  (let [arg (first command-line-args)
        tasks (:tasks @common/bb-edn)]
    (if (or (when-let [s (tasks/doc-from-task
                          ctx
                          tasks
                          (get tasks (symbol arg)))]
              [(do (println "-------------------------")
                   (println arg)
                   (println "Task")
                   (println s)
                   true) 0])
            (sci/eval-string* ctx (format "
(when (or (resolve '%1$s)
          (if (simple-symbol? '%1$s)
            (try (require '%1$s) true
              (catch Exception e nil))
            (try (requiring-resolve '%1$s) true
              (catch Exception e nil))))
 (clojure.repl/doc %1$s)
 true)" arg)))
      [nil 0]
      [nil 1])))

(defn print-run-help []
  (println (str/trim "
bb run [opts] <task>: run a task.

Supported options:

  --prn:      print task result using prn.
  --parallel: executes task dependencies in parallel when possible.

Use bb run --help to show this help output.
")))

(def ^:private libffi-version-fn
  ;; Resolved at build time, like the other feature namespaces. A resolve at
  ;; run time makes the Clojure compiler reachable and grows the image by
  ;; 30MB.
  (when features/libffi?
    @(resolve 'babashka.ffi.impl.libffi-version/version)))

(defn- libffi-version
  "Returns the linked libffi version.
  Returns nil on the JVM or when the binary has no libffi."
  []
  (when (and libffi-version-fn
             (System/getProperty "org.graalvm.nativeimage.imagecode"))
    (try (libffi-version-fn)
         (catch Throwable _ nil))))

(defn print-describe []
  (println
   (format
    (str/trim "
{:babashka/version   \"%s\"
 :git/sha            \"%s\"
 :libffi/version     %s
 :feature/csv        %s
 :feature/java-nio   %s
 :feature/java-time  %s
 :feature/xml        %s
 :feature/yaml       %s
 :feature/jdbc       %s
 :feature/postgresql %s
 :feature/sqlite %s
 :feature/hsqldb     %s
 :feature/oracledb   %s
 :feature/httpkit-client %s
 :feature/lanterna %s
 :feature/core-match %s
 :feature/hiccup     %s
 :feature/test-check %s
 :feature/spec-alpha %s
 :feature/selmer %s
 :feature/logging %s
 :feature/priority-map %s}")
    version
    build-commit-sha
    (pr-str (libffi-version))
    features/csv?
    features/java-nio?
    features/java-time?
    features/xml?
    features/yaml?
    features/jdbc?
    features/postgresql?
    features/sqlite?
    features/hsqldb?
    features/oracledb?
    features/httpkit-client?
    features/lanterna?
    features/core-match?
    features/hiccup?
    features/test-check?
    features/spec-alpha?
    features/selmer?
    features/logging?
    features/priority-map?)))

(defn read-file [file]
  (let [f (io/file file)]
    (if (and (not (str/blank? file)) (.exists f))
      (as-> (slurp file) x
        ;; remove shebang
        (str/replace x #"^#!.*" ""))
      (throw (Exception. (str "File does not exist: " file))))))

(defn load-file* [f]
  (let [f (io/file f)
        s (slurp f)]
    (sci/with-bindings {sci/ns @sci/ns
                        sci/file (.getAbsolutePath f)}
      (sci/eval-string* (common/ctx) s))))

(defn start-socket-repl! [address ctx]
  (socket-repl/start-repl! address ctx))

(defn start-nrepl! [address]
  (let [opts (nrepl-server/parse-opt address)
        {:keys [port]} (babashka.impl.nrepl-server/start-server! opts)]
    (when port
      (fs/delete-on-exit ".nrepl-port")
      (spit ".nrepl-port" port)))
  (binding [*out* *err*]
    (println "For more info visit: https://book.babashka.org/#_nrepl"))
  ;; hang until SIGINT
  @(promise))

(def aliases
  (cond->
      '{str clojure.string
        set clojure.set
        tools.cli clojure.tools.cli
        edn clojure.edn
        wait babashka.wait
        signal babashka.signal
        shell clojure.java.shell
        io clojure.java.io
        json cheshire.core
        curl babashka.curl
        fs babashka.fs
        bencode bencode.core
        deps babashka.deps
        async clojure.core.async}
    features/xml? (assoc 'xml 'clojure.data.xml)
    features/yaml? (assoc 'yaml 'clj-yaml.core)
    features/jdbc? (assoc 'jdbc 'next.jdbc)
    features/csv? (assoc 'csv 'clojure.data.csv)
    features/transit? (assoc 'transit 'cognitect.transit)))

;;(def ^:private server-ns-obj (sci/create-ns 'clojure.core.server nil))

(def input-var (sci/new-dynamic-var '*input*))

(def clojure-main-ns (sci/create-ns 'clojure.main))

(defn catvec [& xs]
  (into [] cat xs))

(def main-var (sci/new-var 'main nil {:ns clojure-main-ns}))

(def ^:private input
  (reify
    sci-types/Eval
    (eval [_ _ctx _bindings]
      (force @input-var))))

(defn- intern-input! [ctx]
  (swap! (:env ctx) assoc-in [:namespaces 'user '*input*] input))

(def namespaces
  (cond->
      {'clojure.core core-extras
       'clojure.tools.cli tools-cli-namespace
       'clojure.java.shell shell-namespace
       'babashka.core bbcore/core-namespace
       'babashka.impl.deftype (let [dns (sci/create-ns 'babashka.impl.deftype nil)]
                                {'->scimap (sci/copy-var bb-deftype/->scimap dns)})
       'babashka.nrepl.server nrepl-server-namespace
       'babashka.nrepl.impl.sci sci-helpers-namespace
       'babashka.wait wait-namespace
       'babashka.signal signal-ns
       'clojure.java.io io-namespace
       'cheshire.core cheshire-core-namespace
       'cheshire.factory cheshire-factory-namespace
       'cheshire.generate cheshire-generate-namespace
       'clojure.data.json data-json-namespace
       'clojure.data data/data-namespace
       'clojure.instant instant/instant-namespace
       'clojure.stacktrace stacktrace-namespace
       'clojure.zip zip-namespace
       'clojure.repl repl-namespace
       'clojure.main {:obj clojure-main-ns
                      'demunge (sci/copy-var demunge clojure-main-ns)
                      'repl-requires (sci/copy-var clojure-main/repl-requires clojure-main-ns)
                      'repl (sci/new-var 'repl
                                         (fn [& opts]
                                           (let [opts (apply hash-map opts)]
                                             (repl/start-repl! (common/ctx) opts))) {:ns clojure-main-ns})
                      'with-bindings (sci/copy-var clojure-main/with-bindings clojure-main-ns)
                      'repl-caught (sci/copy-var repl/repl-caught clojure-main-ns)
                      'repl-read (sci/new-var 'repl-read
                                              (fn [request-prompt request-exit]
                                                (repl/repl-read (common/ctx) @sci/in request-prompt request-exit))
                                              {:ns clojure-main-ns})
                      'with-read-known (sci/copy-var clojure-main/with-read-known clojure-main-ns)
                      'root-cause (sci/copy-var clojure-main/root-cause clojure-main-ns)
                      'ex-triage (sci/copy-var clojure-main/ex-triage clojure-main-ns)
                      'skip-if-eol (sci/copy-var clojure-main/skip-if-eol clojure-main-ns)
                      'main main-var}
       'clojure.test t/clojure-test-namespace
       'clojure.math math-namespace
       'clojure.java.process cjp-namespace
       'babashka.classpath classpath-namespace
       'babashka.classes classes-namespace
       'clojure.pprint pprint-namespace
       'babashka.curl curl-namespace
       'babashka.fs fs-namespace
       'babashka.pods pods/pods-namespace
       'bencode.core bencode-namespace
       'clojure.java.browse browse-namespace
       'clojure.java.javadoc javadoc-namespace
       'clojure.datafy datafy-namespace
       'clojure.core.protocols protocols-namespace
       'babashka.process process-namespace
       'babashka.ffi ffi-namespace
       'babashka.terminal terminal-namespace
       'clojure.core.server clojure-core-server-namespace
       'babashka.deps deps-namespace
       'babashka.tasks tasks-namespace
       'clojure.tools.reader.edn edn-namespace
       'clojure.tools.reader.reader-types reader-types-namespace
       'clojure.tools.reader reader-namespace
       'clojure.core.async async-namespace
       'clojure.core.async.impl.protocols async-protocols-namespace
       'clojure.reflect reflect-namespace
       'rewrite-clj.node rewrite/node-namespace
       'rewrite-clj.paredit rewrite/paredit-namespace
       'rewrite-clj.parser rewrite/parser-namespace
       'rewrite-clj.zip rewrite/zip-namespace
       'rewrite-clj.zip.subedit rewrite/subedit-namespace
       'clojure.core.rrb-vector (if features/rrb-vector?
                                  @(resolve 'babashka.impl.rrb-vector/rrb-vector-namespace)
                                  {'catvec (sci/copy-var catvec
                                                         (sci/create-ns 'clojure.core.rrb-vector))})
       'edamame.core edamame-namespace
       'sci.core sci-core-namespace
       'babashka.cli cli/cli-namespace
       'babashka.http-client http-client-namespace
       'babashka.http-client.websocket http-client-websocket-namespace
       'babashka.http-client.interceptors http-client-interceptors-namespace
       'nextjournal.markdown md/markdown-namespace
       'nextjournal.markdown.utils md/markdown-utils-namespace}
    features/xml? (assoc 'clojure.data.xml @(resolve 'babashka.impl.xml/xml-namespace)
                         'clojure.data.xml.event @(resolve 'babashka.impl.xml/xml-event-namespace)
                         'clojure.data.xml.tree @(resolve 'babashka.impl.xml/xml-tree-namespace)
                         'clojure.data.xml.jvm.parse @(resolve 'babashka.impl.xml/xml-jvm-parse-namespace))
    features/yaml? (assoc 'clj-yaml.core @(resolve 'babashka.impl.yaml/yaml-namespace)
                          'flatland.ordered.map @(resolve 'babashka.impl.ordered/ordered-map-ns)
                          'flatland.ordered.set @(resolve 'babashka.impl.ordered/ordered-set-ns))
    features/jdbc? (assoc 'next.jdbc @(resolve 'babashka.impl.jdbc/njdbc-namespace)
                          'next.jdbc.sql @(resolve 'babashka.impl.jdbc/next-sql-namespace)
                          'next.jdbc.result-set @(resolve 'babashka.impl.jdbc/result-set-namespace))
    features/csv? (assoc 'clojure.data.csv @(resolve 'babashka.impl.csv/csv-namespace))
    true (assoc 'clojure.tools.deps.specs tools-deps/specs-namespace)
    features/transit? (assoc 'cognitect.transit @(resolve 'babashka.impl.transit/transit-namespace))
    features/datascript? (assoc 'datascript.core @(resolve 'babashka.impl.datascript/datascript-namespace)
                                'datascript.db @(resolve 'babashka.impl.datascript/datascript-db-namespace))
    features/httpkit-client? (assoc 'org.httpkit.client @(resolve 'babashka.impl.httpkit-client/httpkit-client-namespace)
                                    'org.httpkit.sni-client @(resolve 'babashka.impl.httpkit-client/sni-client-namespace))
    features/httpkit-server? (assoc 'org.httpkit.server @(resolve 'babashka.impl.httpkit-server/httpkit-server-namespace))
    features/lanterna? (assoc 'lanterna.screen @(resolve 'babashka.impl.lanterna/lanterna-screen-namespace)
                              'lanterna.terminal @(resolve 'babashka.impl.lanterna/lanterna-terminal-namespace)
                              'lanterna.constants @(resolve 'babashka.impl.lanterna/lanterna-constants-namespace))
    features/core-match? (assoc 'clojure.core.match @(resolve 'babashka.impl.match/core-match-namespace))
    features/hiccup? (-> (assoc 'hiccup.core @(resolve 'babashka.impl.hiccup/hiccup-namespace))
                         (assoc 'hiccup2.core @(resolve 'babashka.impl.hiccup/hiccup2-namespace))
                         (assoc 'hiccup.util @(resolve 'babashka.impl.hiccup/hiccup-util-namespace))
                         (assoc 'hiccup.compiler @(resolve 'babashka.impl.hiccup/hiccup-compiler-namespace)))
    ;; ensure load before babashka.impl.clojure.spec.alpha for random patch!
    features/test-check? (assoc 'clojure.test.check.random
                                @(resolve 'babashka.impl.clojure.test.check/random-namespace)
                                'clojure.test.check.generators
                                @(resolve 'babashka.impl.clojure.test.check/generators-namespace)
                                'clojure.test.check.rose-tree
                                @(resolve 'babashka.impl.clojure.test.check/rose-tree-namespace)
                                'clojure.test.check.properties
                                @(resolve 'babashka.impl.clojure.test.check/properties-namespace)
                                'clojure.test.check
                                @(resolve 'babashka.impl.clojure.test.check/test-check-namespace)
                                ;; it's better to load this from source by adding the clojure.test.check dependency
                                #_#_'clojure.test.check.clojure-test
                                @(resolve 'babashka.impl.clojure.test.check/test-check-clojure-test-namespace))
    features/spec-alpha? (-> (assoc ;; spec
                              'clojure.spec.alpha @(resolve 'babashka.impl.spec/spec-namespace)
                              'clojure.spec.gen.alpha @(resolve 'babashka.impl.spec/gen-namespace)
                              'clojure.spec.test.alpha @(resolve 'babashka.impl.spec/test-namespace)))
    features/selmer? (assoc 'selmer.parser
                            @(resolve 'babashka.impl.selmer/selmer-parser-namespace)
                            'selmer.tags
                            @(resolve 'babashka.impl.selmer/selmer-tags-namespace)
                            'selmer.filters
                            @(resolve 'babashka.impl.selmer/selmer-filters-namespace)
                            'selmer.util
                            @(resolve 'babashka.impl.selmer/selmer-util-namespace)
                            'selmer.validator
                            @(resolve 'babashka.impl.selmer/selmer-validator-namespace))
    features/logging? (assoc 'taoensso.timbre @(resolve 'babashka.impl.logging/timbre-namespace)
                             'taoensso.timbre.appenders.core @(resolve 'babashka.impl.logging/timbre-appenders-namespace)
                             'taoensso.encore @(resolve 'babashka.impl.logging/encore-namespace)
                             'taoensso.truss @(resolve 'babashka.impl.logging/truss-namespace)
                             'clojure.tools.logging
                             @(resolve 'babashka.impl.logging/tools-logging-namespace)
                             'clojure.tools.logging.impl
                             @(resolve 'babashka.impl.logging/tools-logging-impl-namespace)
                             'clojure.tools.logging.readable
                             @(resolve 'babashka.impl.logging/tools-logging-readable-namespace))
    features/priority-map? (assoc 'clojure.data.priority-map
                                  @(resolve 'babashka.impl.priority-map/priority-map-namespace))))

(def edn-readers (cond-> {}
                   features/yaml?
                   (assoc 'ordered/map @(resolve 'flatland.ordered.map/ordered-map)
                          'ordered/set @(resolve 'flatland.ordered.set/ordered-set))
                   features/xml?
                   (assoc 'xml/ns @(resolve 'clojure.data.xml.name/uri-symbol)
                          'xml/element @(resolve 'clojure.data.xml.node/tagged-element))))

;; also put the edn readers into *data-readers*
(sci/alter-var-root core/data-readers into edn-readers)

(defn edn-seq*
  [^java.io.BufferedReader rdr]
  (let [edn-val (edn/read {:eof ::EOF :readers edn-readers :default tagged-literal} rdr)]
    (when (not (identical? ::EOF edn-val))
      (cons edn-val (lazy-seq (edn-seq* rdr))))))

(defn edn-seq
  [in]
  (edn-seq* in))

(defn shell-seq [in]
  (line-seq (java.io.BufferedReader. in)))

(defn parse-run-opts [opts-map args]
  (loop [opts-map opts-map
         args (seq args)]
    (if args
      (let [fst (first args)]
        (case fst
          "--help"
          (recur (assoc opts-map :run true :run-help true)
                 (next args))
          "--parallel"
          (recur (assoc opts-map :parallel-tasks true)
                 (next args))
          "--prn"
          (let [args (next args)]
            (recur (assoc opts-map :prn true)
                   args))
          ;; default
          (assoc opts-map :run fst :command-line-args (next args))))
      opts-map)))

(defn- parse-print-deps-opts
  [opts-map args]
  (loop [opts-map (assoc opts-map :print-deps true)
         args (seq args)]
    (if args
      (let [fst (first args)]
        (case fst
          "--format"
          (recur (assoc opts-map :print-deps-format (second args))
                 (nnext args))
          opts-map))
      opts-map)))

(defn parse-args [args opts-map]
  (loop [options args
         opts-map opts-map]
    (if options
      (let [opt (first options)]
        (case opt
          ("--") (assoc opts-map :command-line-args (next options))
          ("--clojure") (assoc opts-map :clojure true
                               :command-line-args (rest options))
          ("--version" "-version") {:version true}
          ("--help" "-h" "-?" "help")
          {:help true
           :command-line-args (rest options)}
          ("--doc")
          {:doc true
           :command-line-args (rest options)}
          ;; renamed to --debug
          ("--verbose") (recur (next options)
                               (assoc opts-map
                                      :verbose? true))
          ("--describe") (recur (next options)
                                (assoc opts-map
                                       :describe? true))
          ("--stream") (recur (next options)
                              (assoc opts-map
                                     :stream? true))
          ("-i") (recur (next options)
                        (assoc opts-map
                               :shell-in true))
          ("-I") (recur (next options)
                        (assoc opts-map
                               :edn-in true))
          ("-o") (recur (next options)
                        (assoc opts-map
                               :shell-out true :prn true))
          ("-O") (recur (next options)
                        (assoc opts-map
                               :edn-out true :prn true))
          ("-io") (recur (next options)
                         (assoc opts-map
                                :shell-in true
                                :shell-out true))
          ("-iO") (recur (next options)
                         (assoc opts-map
                                :shell-in true
                                :edn-out true))
          ("-Io") (recur (next options)
                         (assoc opts-map
                                :edn-in true
                                :shell-out true))
          ("-IO") (recur (next options)
                         (assoc opts-map
                                :edn-in true
                                :edn-out true))
          ("--classpath", "-cp")
          (let [options (next options)]
            (recur (next options)
                   (assoc opts-map :classpath (first options))))
          ("--uberscript")
          (let [options (next options)]
            (recur (next options)
                   (assoc opts-map
                          :uberscript (first options))))
          ("--uberjar")
          (let [options (next options)]
            (recur (next options)
                   (assoc opts-map
                          :uberjar (first options))))
          ("--repl")
          (let [options (next options)
                [connect options] (if (= "--connect" (first options))
                                    (let [options (next options)
                                          addr (first options)]
                                      (if (and addr (not (str/starts-with? addr "-")))
                                        [addr (next options)]
                                        [true options]))
                                    [nil options])]
            (recur options
                   (cond-> (assoc opts-map :repl true)
                     connect (assoc :repl-connect connect))))
          ("--socket-repl")
          (let [options (next options)
                opt (first options)
                opt (when (and opt (not (str/starts-with? opt "-")))
                      opt)
                options (if opt (next options)
                            options)]
            (recur options
                   (assoc opts-map
                          :socket-repl (or opt "1666"))))
          ("--nrepl-server")
          (let [options (next options)
                opt (first options)
                opt (when (and opt (not (str/starts-with? opt "-")))
                      opt)
                options (if opt (next options)
                            options)]
            (recur options
                   (assoc opts-map
                          :nrepl (or opt "1667"))))
          ("--eval", "-e")
          (let [options (next options)
                opts-map (assoc opts-map :prn true)]
            (recur (next options)
                   (update opts-map :expressions (fnil conj []) (first options))))
          ("--main", "-m")
          (let [options (next options)]
            (assoc opts-map :main (first options)
                   :command-line-args (if (= "--" (second options))
                                        (nthrest options 2)
                                        (rest options))))
          ("--exec", "-x")
          (let [options (next options)]
            (assoc opts-map :exec (first options)
                   :command-line-args (if (= "--" (second options))
                                        (nthrest options 2)
                                        (rest options))))
          ("--run")
          (parse-run-opts opts-map (next options))
          ("--tasks")
          (assoc opts-map :list-tasks true
                 :command-line-args (next options))
          ("--print-deps")
          (parse-print-deps-opts opts-map (next options))
          ("--prepare")
          (let [options (next options)]
            (recur options
                   (assoc opts-map :prepare true)))
          ;; fallback
          (if (and opts-map
                   (some opts-map [:file :jar :socket-repl :expressions :main :run]))
            (assoc opts-map
                   :command-line-args options)
            (let [trimmed-opt (str/triml opt)
                  c (first trimmed-opt)]
              (case c
                (\( \{ \[ \* \@ \#)
                (-> opts-map
                    (assoc :prn true)
                    (update :expressions (fnil conj []) (first options))
                    (assoc :command-line-args (next options)))
                (assoc opts-map
                       (if (str/ends-with? opt ".jar")
                         :jar
                         :file) opt
                       :command-line-args (next options)))))))
      opts-map)))

(defn parse-global-opts [options]
  (loop [options (seq options)
         opts-map {}]
    (if options
      (case (first options)
        ("--classpath" "-cp") (recur (nnext options) (assoc opts-map :classpath (second options)))

        ("--debug"
         "--verbose")
        ;; renamed to --debug
        (recur (next options) (assoc opts-map :debug true))

        ("--init")
        (recur (nnext options) (assoc opts-map :init (second options)))

        ("--force" "-Sforce")
        (recur (next options) (assoc opts-map :force? true))

        ("-Sdeps")
        (recur (nnext options) (assoc opts-map :merge-deps (second options)))

        ("--config")
        (recur (nnext options) (assoc opts-map :config (second options)))

        ("--deps-root")
        (recur (nnext options) (assoc opts-map :deps-root (second options)))
        ("--prn")
        (recur (next options) (assoc opts-map :prn true))
        ("--force-exit")
        (recur (next options) (assoc opts-map :force-exit true))
        ("-f" "--file")
        (recur (nnext options) (assoc opts-map :file (second options)))
        ("-jar" "--jar")
        (recur (nnext options) (assoc opts-map :jar (second options)))
        [options opts-map])
      [options opts-map])))

(defn parse-file-opt
  [options opts-map]
  (let [opt (first options)]
    (if (and opt (not (str/blank? opt))
             (fs/exists? opt)
             (not (fs/directory? opt)))
      [nil (assoc opts-map
                  (if (str/ends-with? opt ".jar")
                    :jar :file) opt
                  :command-line-args (next options))]
      [options opts-map])))

(defn parse-opts
  ([options] (parse-opts options nil))
  ([options opts-map]
   (let [opt (first options)
         task-map (:tasks @common/bb-edn)
         tasks (into #{} (map str) (keys task-map))]
     (when-let [commands (seq (filter (fn [task]
                                        (and (command? task)
                                             (not (:override-builtin (get task-map (symbol task))))))
                                      tasks))]
       (binding [*out* *err*]
         (println "[babashka] WARNING: task(s)" (str/join ", " (map #(format "'%s'" %) commands)) "override built-in command(s). Use :override-builtin true to disable warning.")))
     (if-not opt opts-map
             ;; FILE > TASK > SUBCOMMAND
             (cond
               (and (not (or (:file opts-map)
                             (:jar opts-map)))
                    (.isFile (io/file opt)))
               (parse-file-opt options opts-map)
               (contains? tasks opt)
               (assoc opts-map
                      :run opt
                      :command-line-args (next options))
               (command? opt)
               (recur (cons (str "--" opt) (next options)) opts-map)

               :else
               (parse-args options opts-map))))))

(def env (atom {}))

(def pod-namespaces (volatile! {}))

(defn download-only?
  "If we're preparing pods for another OS / arch, don't try to run them."
  []
  (let [env-os-name (System/getenv "BABASHKA_PODS_OS_NAME")
        env-os-name-present? (not (str/blank? env-os-name))
        sys-os-name (System/getProperty "os.name")
        env-os-arch (System/getenv "BABASHKA_PODS_OS_ARCH")
        env-os-arch-present? (not (str/blank? env-os-arch))
        sys-os-arch (System/getProperty "os.arch")]
    (when @common/debug
      (binding [*out* *err*]
        (println "System OS name:" sys-os-name)
        (when env-os-name-present? (println "BABASHKA_PODS_OS_NAME:" env-os-name))
        (println "System OS arch:" sys-os-arch)
        (when env-os-arch-present? (println "BABASHKA_PODS_OS_ARCH:" env-os-arch))))
    (cond
      env-os-name-present? (not= env-os-name sys-os-name)
      env-os-arch-present? (not= env-os-arch sys-os-arch))))

(defn file-write-allowed?
  "For output file of uberscript/uberjar, allow writing of jar files
   and files that are empty/don't exist."
  [path]
  (or (= "jar" (fs/extension path))
      (not (fs/exists? path))))

(def seen-urls (atom nil))

(defn read-data-readers [url]
  (edamame/parse-string (slurp url)
                        {:read-cond :allow
                         :features #{:bb :clj}
                         :eof nil}))

;; data_readers.clj of the bundled cider-nrepl debugger
(def ^:private bundled-data-readers
  '{dbg cider.nrepl.middleware.debug/debug-reader
    break cider.nrepl.middleware.debug/breakpoint-reader
    dbg! cider.nrepl.middleware.debug/debug-on-exception-reader
    break! cider.nrepl.middleware.debug/break-on-exception-reader})

(defn readers-fn
  "Lazy reading of data reader functions"
  [ctx t]
  (or (@core/data-readers t)
      (default-data-readers t)
      (when (simple-symbol? t)
        (when-let [the-var (sci/resolve ctx t)]
          (some-> the-var meta :sci.impl.record/map-constructor)))
      (when-let [f @sci.impl.parser/default-data-reader-fn]
        (fn [form]
          (f t form)))
      (let [;; urls is a vector for equality check
            urls (vec (.getURLs ^java.net.URLClassLoader @cp/the-url-loader))
            parsed-resources (or (get @seen-urls urls)
                                 (let [^java.net.URLClassLoader cl @cp/the-url-loader
                                       resources (concat (enumeration-seq (.getResources cl "data_readers.clj"))
                                                         (enumeration-seq (.getResources cl "data_readers.cljc")))
                                       parsed-resources (apply merge (map read-data-readers resources))
                                       _ (swap! seen-urls assoc urls parsed-resources)]
                                   parsed-resources))]
        (when-let [var-sym (or (get parsed-resources t) (get bundled-data-readers t))]
          (when-let [the-var (sci/resolve ctx var-sym)]
            (sci/eval-form ctx (list 'clojure.core/var-set core/data-readers (list 'quote (assoc @core/data-readers t the-var))))
            the-var)))))

(defn- set-daemon-agent-executor
  "Set Clojure's send-off agent executor (also affects futures). This is almost
  an exact rewrite of the Clojure's executor, but the Threads are created as
  daemons."
  []
  (let [thread-counter (atom 0)
        thread-factory (reify java.util.concurrent.ThreadFactory
                         (newThread [_ runnable]
                           (let [name (format "CLI-agent-send-off-pool-%d"
                                              (first (swap-vals! thread-counter inc)))]
                             (doto (Thread. runnable)
                               (.setDaemon true) ;; DIFFERENT
                               (.setName name)))))
        executor (java.util.concurrent.Executors/newCachedThreadPool thread-factory)]
    (set-agent-send-off-executor! executor)
    (vreset! common/solo-executor executor)))

(defn- bundled-first
  "True for a namespace whose bundled source wins over a jar on the
  classpath: the spec.alpha bb ships, which a spec jar cannot replace;
  all of tools.deps and gitlibs, so a jar of either cannot mix its
  version with the bundled one or bring Maven in; and the tools.build
  tasks bb stands in for. A directory on the classpath still wins."
  [namespace]
  (let [n (str namespace)]
    (or (contains? '#{clojure.spec.alpha clojure.spec.gen.alpha clojure.spec.test.alpha
                      clojure.tools.deps clojure.tools.gitlibs
                      clojure.tools.build.tasks.install clojure.tools.build.tasks.javac}
                   namespace)
        (str/starts-with? n "clojure.tools.deps.")
        (str/starts-with? n "clojure.tools.gitlibs.")
        (= "nrepl" n)
        (str/starts-with? n "nrepl.")
        (str/starts-with? n "babashka.nrepl.impl.")
        ;; the inspector's engine, patched; a cider-nrepl jar brings orchard
        (str/starts-with? n "orchard.")
        ;; the debugger, patched
        (str/starts-with? n "cider.nrepl."))))

(defn- bundled-source
  "The bundled source of namespace, or nil. The image holds each file
  gzipped, see BundledSourcesFeature; on the JVM they are plain."
  [namespace]
  (some (fn [rp]
          (let [rp (str "src/babashka/" rp)]
            (if-let [gz (io/resource (str rp ".gz") common/jvm-loader)]
              (let [url (str gz)]
                {:file (subs url 0 (- (count url) 3))
                 :source (slurp (java.util.zip.GZIPInputStream. (io/input-stream gz)))})
              (when-let [url (io/resource rp common/jvm-loader)]
                {:file (str url)
                 :source (slurp url)}))))
        (cp/resource-paths namespace)))

(defn- uberjar!
  "Builds an uberjar with tools.build's uber task: the bundled one, or the
  one a tools.build dependency on the classpath brings."
  [ctx params]
  (sci/eval-form ctx '(require 'clojure.tools.build.api))
  (sci/eval-form ctx (list 'clojure.tools.build.api/uber (list 'quote params))))

(defn exec [cli-opts]
  (with-bindings {clojure.lang.Compiler/LOADER @cp/the-url-loader}
    (-> (Thread/currentThread) (.setContextClassLoader @cp/the-url-loader))
    (sci/binding [core/warn-on-reflection @core/warn-on-reflection
                  core/unchecked-math @core/unchecked-math
                  core/data-readers @core/data-readers
                  sci/ns @sci/ns
                  sci/print-length @sci/print-length
                  ;; when adding vars here, also add them to repl.clj and nrepl_server.clj
                  ]
      (let [{:keys [shell-in edn-in shell-out edn-out
                    file command-line-args
                    expressions stream? init
                    repl socket-repl nrepl
                    debug classpath force?
                    main uberscript
                    jar uberjar clojure
                    doc run list-tasks
                    print-deps prepare
                    completion
                    force-exit]
             exec-fn :exec
             print-result? :prn}
            cli-opts
            _ (when debug (vreset! common/debug true))
            _ (do ;; set properties
                (when main (System/setProperty "babashka.main" main))
                ;; TODO: what about exec here?
                (System/setProperty "babashka.version" version))
            read-next (fn [*in*]
                        (if (pipe-signal-received?)
                          ::EOF
                          (if stream?
                            (if shell-in (or (read-line) ::EOF)
                                (edn/read {:readers edn-readers
                                           :default tagged-literal
                                           :eof ::EOF} *in*))
                            (delay (cond shell-in
                                         (shell-seq *in*)
                                         edn-in
                                         (edn-seq *in*)
                                         :else
                                         (edn/read {:readers edn-readers
                                                    :default tagged-literal} *in*))))))
            uberscript-sources (atom ())
            classpath (or classpath
                          (System/getenv "BABASHKA_CLASSPATH"))
            _ (when classpath
                (cp/add-classpath classpath))
            abs-path (when file
                       (let [abs-path (.getAbsolutePath (io/file file))]
                         (sci/alter-var-root sci/file (constantly abs-path))
                         (System/setProperty "babashka.file" abs-path)
                         abs-path))
            _ (when jar
                (cp/add-classpath jar))
            load-fn (fn [{:keys [namespace reload ctx]}]
                      (let [loader @cp/the-url-loader]
                        (or
                         (when ;; ignore built-in namespaces when uberscripting, unless with :reload
                             (and uberscript
                                  (not reload)
                                  (or (contains? namespaces namespace)
                                      (contains? sci-namespaces/namespaces namespace)))
                           "")
                         ;; pod namespaces go before namespaces from source,
                         ;; unless reload is used
                         (when-not reload
                           (when-let [pod (get @pod-namespaces namespace)]
                             (if uberscript
                               (do
                                 (swap! uberscript-sources conj
                                        (format
                                         "(babashka.pods/load-pod '%s \"%s\" '%s)\n"
                                         (:pod-spec pod) (:version (:opts pod))
                                         (dissoc (:opts pod)
                                                 :version :metadata)))
                                 {})
                               (pods/load-pod (:pod-spec pod) (:opts pod)))))
                         (when loader
                           (when-let [res (cp/source-for-namespace loader namespace nil)]
                             ;; a bundled-first namespace from a jar loses to the bundled source if bb ships one
                             ;; a directory on the classpath always wins
                             (if-let [bundled (and (bundled-first namespace)
                                                   (= "jar" (.getProtocol ^java.net.URL (cp/source-for-namespace loader namespace true)))
                                                   (bundled-source namespace))]
                               bundled
                               (if uberscript
                               (do (swap! uberscript-sources conj (:source res))
                                   (uberscript/uberscript {:ctx (common/ctx)
                                                           :expressions [(:source res)]})
                                   {})
                               res))))
                         (bundled-source namespace)
                         ;; classpath pod manifest discovery (babashka#1291): a
                         ;; dependency may ship a wrapper with a pod manifest;
                         ;; only consulted on a namespace miss so that there is
                         ;; no classpath scanning cost on startup
                         (when-not reload
                           (when-let [[pod-name manifest]
                                      (pods/find-classpath-manifest-for-namespace
                                       namespace)]
                             (let [pod-spec (symbol pod-name)]
                               (if uberscript
                                 (do
                                   (swap! uberscript-sources conj
                                          (format
                                           "(babashka.pods/load-pod '%s \"%s\" '{:cache true})\n"
                                           pod-spec (:pod/version manifest)))
                                   {})
                                 (pods/load-pod pod-spec {:cache true
                                                          :manifest manifest})))))
                         (case namespace
                           clojure.core.specs.alpha
                           (binding [*out* *err*]
                             (println "[babashka] WARNING: clojure.core.specs.alpha is removed from the classpath, unless you explicitly add the dependency."))
                           (when-not (sci/find-ns ctx namespace)
                             (let [file (str/replace (namespace-munge namespace) "." "/")]
                               (throw (new java.io.FileNotFoundException (format "Could not locate %s.bb, %s.clj or %s.cljc on classpath." file file file)))))))))
            main (if (and jar (not main))
                   (when-let [res (cp/getResource
                                   (cp/new-loader [jar])
                                   ["META-INF/MANIFEST.MF"] {:url? true})]
                     (cp/main-ns res))
                   main)
            ;; TODO: pull more of these values to compile time
            opts {:aliases aliases
                  :namespaces (assoc-in namespaces ['clojure.core 'load-file] (sci-copy-vars/new-var 'load-file load-file*))
                  :env env
                  :features #{:bb :clj}
                  :classes classes/class-map
                  :imports classes/imports
                  :load-fn load-fn
                  :uberscript uberscript
                  ;; :readers core/data-readers
                  :reify-fn reify-fn
                  :proxy-fn proxy-fn
                  :deftype-fn deftype-fn
                  :unrestricted true
                  :readers #(readers-fn (common/ctx) %)}
            opts (addons/future opts)
            sci-ctx (sci/init opts)
            _ (ctx-store/reset-ctx! sci-ctx)
            preloads (some-> (System/getenv "BABASHKA_PRELOADS") (str/trim))
            _ (when preloads
                (sci/binding [sci/file "<preloads>"]
                  (try
                    (sci/eval-string* sci-ctx preloads)
                    (catch Throwable e
                      (error-handler e {:debug debug
                                        :preloads preloads
                                        :init init
                                        :loader @cp/the-url-loader})))))
            ;; when classpath isn't set, we calculate it from bb.edn, if
            ;; present. After the context exists: with tools.deps in the
            ;; image the resolver runs interpreted, through the context.
            _ (when-not classpath
                (when-let [bb-edn @common/bb-edn]
                  (try (deps/add-deps bb-edn {:force force?})
                       (catch Exception e
                         ;; what make-classpath2 prints when it runs in its own java
                         (binding [*out* *err*]
                           (println "Error building classpath." (ex-message e))
                           (when-not (instance? clojure.lang.IExceptionInfo e)
                             (.printStackTrace e)))
                         (System/exit 1)))))
            _ (when-let [pod-coords (:pods @common/bb-edn)]
                (when-let [pod-metadata (pods/load-pods-metadata
                                         pod-coords {:download-only (download-only?)})]
                  (vreset! pod-namespaces pod-metadata)))
            ;; bb prepare also pre-caches pods discovered through wrapper
            ;; manifests on the classpath (babashka#1291)
            _ (when prepare
                (when-let [pod-metadata (seq (pods/load-classpath-pods-metadata
                                              {:download-only (download-only?)}))]
                  (vswap! pod-namespaces merge pod-metadata)))
            [expressions exit-code]
            (cond expressions [expressions nil]
                  main
                  (let [sym (symbol main)
                        ns? (namespace sym)
                        ns (or ns? sym)
                        var-name (if ns?
                                   (name sym)
                                   "-main")]
                    [[(format "(ns user (:require [%1$s])) (apply %1$s/%2$s *command-line-args*)"
                              ns var-name)] nil])
                  exec-fn
                  (let [sym (symbol exec-fn)]
                    [[(cli/exec-fn-snippet sym)] nil])
                  completion
                  [[(tasks/completion-program
                     sci-ctx
                     (assoc completion :run run :command-line-args command-line-args
                            :global-opts (option-completions)))] nil]
                  run (if (:run-help cli-opts)
                        [(print-run-help) 0]
                        (do
                          (System/setProperty "babashka.task" (str run))
                          (tasks/assemble-task run
                                               (:parallel-tasks cli-opts))))
                  file (try [[(read-file file)] nil]
                            (catch Exception e
                              (error-handler e {:expression expressions
                                                :debug debug
                                                :preloads preloads
                                                :init init
                                                :loader @cp/the-url-loader}))))
            expression (str/join " " expressions) ;; this might mess with the locations...
            exit-code
            ;; handle --init
            (if exit-code exit-code
                (do (when init
                      (try
                        (load-file* init)
                        (catch Throwable e
                          (error-handler e {:expression expression
                                            :debug debug
                                            :preloads preloads
                                            :init init
                                            :loader @cp/the-url-loader}))))
                    nil))
            ;; socket REPL is start asynchronously. when no other args are
            ;; provided, a normal REPL will be started as well, which causes the
            ;; process to wait until SIGINT
            _ (when socket-repl (start-socket-repl! socket-repl sci-ctx))
            exit-code
            (or exit-code
                (second
                 (cond doc (print-doc sci-ctx command-line-args)
                       repl (sci/binding [core/command-line-args command-line-args]
                              [(if-let [target (:repl-connect cli-opts)]
                                 (repl/start-connected-repl! sci-ctx (nrepl-server/parse-connect target))
                                 (repl/start-repl! sci-ctx))
                               0])
                       nrepl [(start-nrepl! nrepl) 0]
                       uberjar [nil 0]
                       list-tasks [(tasks/list-tasks sci-ctx) 0]
                       print-deps [(print-deps/print-deps (:print-deps-format cli-opts)) 0]
                       prepare [nil 0]
                       uberscript
                       [nil (do (uberscript/uberscript {:ctx sci-ctx
                                                        :expressions expressions})
                                0)]
                       expressions
                       ;; execute code
                       (sci/binding [sci/file abs-path]
                         (intern-input! sci-ctx)
                         (try
                           ;; when evaluating expression(s), add in repl-requires so things like
                           ;; pprint and dir are available
                           (sci/eval-form sci-ctx `(apply require (quote ~clojure-main/repl-requires)))
                           (loop []
                             (let [in (read-next *in*)]
                               (if (identical? ::EOF in)
                                 [nil 0] ;; done streaming
                                 (let [res [(let [res
                                                  (sci/binding [sci/file (or @sci/file "NO_SOURCE_PATH")
                                                                input-var in
                                                                core/command-line-args command-line-args]
                                                    (sci/eval-string* sci-ctx expression))]
                                              ;; return value printing
                                              (when (and (some? res)
                                                         print-result?)
                                                (if-let [pr-f (cond shell-out println
                                                                    edn-out sio/prn)]
                                                  (if (sequential? res)
                                                    (doseq [l res
                                                            :while (not (pipe-signal-received?))]
                                                      (pr-f l))
                                                    (pr-f res))
                                                  (sio/prn res)))) 0]]
                                   (if stream?
                                     (recur)
                                     res)))))
                           (catch Throwable e
                             (error-handler e {:expression expression
                                               :debug debug
                                               :preloads preloads
                                               :loader @cp/the-url-loader}))))
                       clojure [nil (if-let [proc (bdeps/clojure command-line-args)]
                                      (-> @proc :exit)
                                      0)]
                       :else (sci/binding [core/command-line-args command-line-args]
                               [(repl/start-repl! sci-ctx) 0])))
                1)]
        (flush)
        (when uberscript
          (if (file-write-allowed? uberscript)
            (do
              (spit uberscript "") ;; reset file
              (doseq [s (distinct @uberscript-sources)]
                (spit uberscript s :append true))
              (spit uberscript preloads :append true)
              (spit uberscript expression :append true))
            (throw (Exception. (str "Uberscript target file '" uberscript
                                    "' exists and is not empty. Overwrite prohibited.")))))
        (when uberjar
          (let [cp (cp/get-classpath)]
            (cond
              (not (file-write-allowed? uberjar))
              (throw (Exception. (str "Uberjar target file '" uberjar
                                      "' exists and is not empty. Overwrite prohibited.")))
              (not cp)
              (throw (Exception. "The uberjar task needs a classpath."))
              :else
              (fs/with-temp-dir [tmp {}]
                (let [pods (:pods @common/bb-edn)
                      bb-edn-dir (fs/file tmp "bb-edn")
                      class-dir (fs/file tmp "classes")
                      ;; one pseudo-lib keeps the classpath order, which
                      ;; decides the first-wins conflicts; bb.edn goes first
                      paths (cond->> (remove str/blank? (str/split cp (re-pattern (java.util.regex.Pattern/quote cp/path-sep))))
                              pods (cons (str bb-edn-dir)))]
                  (fs/create-dirs class-dir)
                  (when pods
                    (let [f (fs/file bb-edn-dir "META-INF" "bb.edn")]
                      (fs/create-dirs (fs/parent f))
                      (spit f (pr-str {:pods pods}))))
                  (uberjar! sci-ctx {:basis {:libs {'babashka/uberjar {:paths (vec paths)}}}
                                     :class-dir (str class-dir)
                                     :uber-file (str (fs/absolutize uberjar))
                                     :main main
                                     ;; Preserve depstar's exclusions.
                                     :exclude ["project.clj" "LICENSE" "COPYRIGHT" "\\.keep"
                                               ".*\\.pom$" "module-info\\.class$"
                                               "(?i)META-INF/.*\\.(?:MF|SF|RSA|DSA)"
                                               "(?i)META-INF/(?:INDEX\\.LIST|DEPENDENCIES|NOTICE|LICENSE)(?:\\.txt)?"]}))))))
        {:exit exit-code
         :force-exit force-exit}))))

(defn exec-without-deps [cli-opts]
  (let [{version-opt :version
         :keys [help describe?
                force-exit]} cli-opts]
    (cond
      version-opt (print-version)
      help        (print-help)
      describe?   (print-describe))
    {:exit 0
     :force-exit force-exit}))

(defn satisfies-min-version? [min-version]
  (let [[major-current minor-current patch-current] version-data
        [major-min minor-min patch-min] (parse-version min-version)]
    (or (> major-current major-min)
        (and (= major-current major-min)
             (or (> minor-current minor-min)
                 (and (= minor-current minor-min)
                      (>= patch-current patch-min)))))))

(defn read-bb-edn [string]
  (try
    (let [rdr (java.io.PushbackReader. (java.io.StringReader. string))
          opts {:default tagged-literal :eof ::eof}
          val (edn/read opts rdr)]
      (if (identical? ::eof val)
        nil
        (if (not (identical? ::eof (edn/read opts rdr)))
          (throw (ex-info "bb.edn should contain zero or one form, but contains more than one" {}))
          val)))
    (catch clojure.lang.ExceptionInfo e (throw e))
    (catch java.lang.RuntimeException e
      (if (re-find #"No dispatch macro for: \"" (.getMessage e))
        (throw (ex-info "Invalid regex literal found in EDN config, use re-pattern instead" {}))
        (do (binding [*out* *err*]
              (println "Error during loading bb.edn:"))
            (throw e))))))

(def process-properties
  (try
    (Class/forName "org.graalvm.nativeimage.ProcessProperties")
    (catch Exception _ nil)))

(defn native-image-executable-name
  "Migrated from ProcessHandle current info to ProcessProperties since this worked
  better with sandbox which didn't let you inspect processes."
  []
  (when process-properties
    (try
      (-> (.getMethod ^Class process-properties "getExecutableName" (make-array Class 0))
          (.invoke nil (object-array 0)))
      (catch Exception _ nil))))

(defn zip? [f]
  (try
    (with-open [_ (java.util.zip.ZipFile. (fs/file f))] true)
    (catch Exception _ false)))

(defn binary-invoked-as-jar []
  (when-let [bin (native-image-executable-name)]
    (let [fname (fs/file-name bin)]
      (cond
        (= "bb" fname) false
        (and windows? (= "bb.exe" fname)) false
        (zip? bin) bin))))

(defn resolve-symbolic-link [f]
  (if (and f (fs/exists? f))
    (try
      (str (fs/real-path f))
      (catch Exception _
        f))
    f))

(defn deps-not-needed [opts]
  (let [fast-path-opts [:version :help :describe?]]
    (some #(contains? opts %) fast-path-opts)))

(defn parse-completion-args
  "Parse a completion callback (`args` start with the completions sentinel):
  `complete --shell <sh> -- <line>` or `snippet --shell <sh>`. Returns
  `{:sub :shell :completed :partial}`. `:completed` is the user's line minus the
  word being completed (`:partial`); it is fed back through bb's normal arg
  parsing so every global option (`--config`, `--deps-root`, `-cp`, ...) is
  honored, then the last word is completed against that state."
  [args]
  (let [[_ sub & more] args
        ;; bb's own options end at `--`; everything after it is the user's line
        ;; and may contain the same words
        ours (take-while #(not= "--" %) more)
        shell (second (drop-while #(not= "--shell" %) ours))
        ;; powershell can't pass an empty fresh-word token (PS 5.1 drops empty
        ;; args), so its snippet sends --fresh true instead; treat it as a
        ;; trailing empty word like babashka.cli's completions-command does
        fresh? (= "true" (second (drop-while #(not= "--fresh" %) ours)))
        user-toks (vec (rest (drop-while #(not= "--" %) more)))
        user-toks (cond-> user-toks fresh? (conj ""))]
    {:sub sub
     :shell shell
     :completed (vec (butlast user-toks))
     :partial (or (last user-toks) "")}))

(defn main [& args]
  (set-daemon-agent-executor)
  (let [bin-jar (binary-invoked-as-jar)
        args (if bin-jar
               (list* "--jar" bin-jar "--" args)
               args)
        [args opts] (parse-global-opts args)
        ;; Completion callback: the user's line arrives as tokens after `--`.
        ;; Re-run global-opt parsing over those completed words too, so any
        ;; global option the user typed (--config, --deps-root, -cp, ...) loads
        ;; the right bb.edn and identifies the task; the partial word (the one
        ;; being typed) is completed later, against that state.
        completion (when (= "org.babashka.cli/completions" (first args))
                     (parse-completion-args args))
        [args opts] (if completion
                      (let [[cargs copts] (parse-global-opts (:completed completion))]
                        [cargs (merge opts copts)])
                      [args opts])
        opts (cond-> opts completion (assoc :completion completion))
        [args {:keys [config merge-deps debug] :as opts}]
        (if-not (or (:file opts)
                    (:jar opts))
          (parse-file-opt args opts)
          [args opts])
        {:keys [jar file]} opts
        abs-path resolve-symbolic-link
        config (cond
                 config (if (fs/exists? config) (abs-path config)
                            (when debug
                              (binding [*out* *err*]
                                (println "[babashka] WARNING: config file does not exist:" config))
                              nil))
                 jar (let [jar (resolve-symbolic-link jar)]
                       (some->> [jar] cp/new-loader (cp/resource "META-INF/bb.edn") .toString))
                 :else (if (and file (fs/exists? file))
                         ;; file relative to bb.edn
                         (let [file (abs-path file) ;; follow symlink
                               rel-bb-edn (fs/file (fs/parent file) "bb.edn")]
                           (if (fs/exists? rel-bb-edn)
                             (abs-path rel-bb-edn)
                             ;; fall back to local bb.edn
                             (when (fs/exists? "bb.edn")
                               (abs-path "bb.edn"))))
                         ;; default to local bb.edn
                         (when (fs/exists? "bb.edn")
                           (abs-path "bb.edn"))))
        bb-edn (when (or config merge-deps)
                 (when config (System/setProperty "babashka.config" config))
                 (let [raw-string (when config (slurp config))
                       edn (when config (read-bb-edn raw-string))
                       edn (if merge-deps
                             (deps/merge-deps [edn (read-bb-edn merge-deps)])
                             edn)
                       edn (assoc edn
                                  :raw raw-string
                                  :file config)
                       edn (if-let [deps-root (or (:deps-root opts)
                                                  (some-> config fs/parent))]
                             (assoc edn :deps-root deps-root)
                             edn)
                       edn (tasks/join-docs edn)]
                   (vreset! common/bb-edn edn)))
        opts (parse-opts args opts)
        ;; A completion callback must never run what is on the line being
        ;; completed. The completed words go through the normal parsing above so
        ;; that global options like --config point completion at the right
        ;; bb.edn, but everything that would evaluate, start or write something
        ;; is dropped here: an -e expression, --init, a subcommand like clojure
        ;; or nrepl-server, uberjar post-processing, --help/--version output.
        ;; Whitelisting is the safe direction, since a mode left in would run on
        ;; a keystroke, before the user has pressed enter. Keyed off the
        ;; completion local, with :completion re-attached after select-keys:
        ;; some options replace the whole opts map rather than adding to it
        opts (if completion
               (assoc (select-keys opts [:run :command-line-args
                                         :classpath :config :deps-root :merge-deps
                                         :force? :debug])
                      :completion completion)
               opts)
        min-bb-version (:min-bb-version bb-edn)]
    (System/setProperty "java.class.path" "")
    (when min-bb-version
      (when-not (satisfies-min-version? min-bb-version)
        (binding [*out* *err*]
          (println (str "WARNING: this project requires babashka "
                        min-bb-version " or newer, but you have: " version)))))
    (if (deps-not-needed opts)
      (exec-without-deps opts)
      (exec opts))))

(defn fix-user-home!
  "Sets user.home from $HOME when the OS did not supply a home directory.

  The JVM does this in java_props_md.c, native images do not and leave
  user.home as \"?\" when getpwuid does not resolve the user.
  See https://github.com/babashka/babashka/issues/1918."
  []
  (let [home (System/getProperty "user.home")]
    (when (or (nil? home) (< (count home) 2))
      (when-let [env-home (System/getenv "HOME")]
        (when-not (str/blank? env-home)
          (System/setProperty "user.home" env-home))))))

(defn -main
  [& args]
  (fix-user-home!)
  (handle-pipe!)
  (handle-sigint!)
  (if-let [dev-opts (System/getenv "BABASHKA_DEV")]
    (let [{:keys [:n]} (if (= "true" dev-opts) {:n 1}
                           (edn/read-string dev-opts))
          last-iteration (dec n)]
      (dotimes [i n]
        (if (< i last-iteration)
          (with-out-str (apply main args))
          (do (apply main args)
              (binding [*out* *err*]
                (println "ran" n "times"))))))
    (let [{:keys [exit force-exit]} (apply main args)]
      ;; On musl, the process doesn't exit after script execution without this.
      ;; On non-musl it's redundant but harmless.
      ;; See https://github.com/oracle/graal/issues/12116
      ;; Note: this prevents sci/future from working after script execution
      ;; (e.g. nREPL client handlers), which is why babashka.nrepl uses plain Threads.
      (shutdown-agents)
      (when (or (not (zero? exit))
                force-exit)
        (System/exit exit)))))

(sci/alter-var-root main-var (constantly -main))
;;;; Scratch

(comment)
