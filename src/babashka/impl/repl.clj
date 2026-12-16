(ns babashka.impl.repl
  {:no-doc true}
  (:require
   [babashka.fs :as fs]
   [babashka.impl.clojure.core :as core-extras]
   [babashka.impl.clojure.main :as m]
   [babashka.impl.common :as common]
   [babashka.impl.nrepl.sci :as sci-helpers]
   [babashka.terminal :as terminal]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [clojure.tools.reader.reader-types :as r]
   [edamame.core :as edamame]
   [sci.core :as sci]
   [sci.impl.interpreter :refer [eval-form]]
   [sci.impl.io :as sio]
   [sci.impl.parser :as parser]
   [sci.impl.utils :as utils])
  (:import
   [org.jline.keymap KeyMap]
   [org.jline.reader LineReader LineReaderBuilder EndOfFileException UserInterruptException
    Parser Parser$ParseContext ParsedLine CompletingParsedLine EOFError
    Completer Candidate Highlighter Widget Reference]
   [org.jline.terminal TerminalBuilder]
   [org.jline.reader.impl LineReaderImpl]
   [sun.misc Signal SignalHandler]
   [org.jline.utils AttributedString AttributedStringBuilder AttributedStyle]))

(set! *warn-on-reflection* true)

(defn repl-caught
  "Default :caught hook for repl"
  [^Throwable e]
  (sci/with-bindings {sci/out @sci/err}
    (let [e (if (and (:clojure.error/phase (ex-data e))
                     (str/blank? (.getMessage e))
                     (ex-cause e))
              (ex-cause e)
              e)
          d (ex-data e)
          sci-error? (identical? :sci/error (:type d))
          ;; Use the first non-built-in sci frame for a plain exception's location.
          {:keys [:file :line :column]} (if sci-error?
                                          d
                                          (some #(when-not (:sci/built-in %) %) (sci/stacktrace e)))
          ex-name (if sci-error?
                    (some-> ^Throwable (ex-cause e)
                            .getClass .getName)
                    (.getName (class e)))
          ex-message (when-let [m (.getMessage e)]
                       (when-not (str/blank? m)
                         m))]
      (sio/println (str ex-name
                        (when ex-message
                          (str (when ex-name ": ")
                               ex-message))
                        (when file
                          (str
                           (when (or ex-name ex-message)
                             " ")
                           "[at " file
                           (when line
                             (str ":" line ":" column)) "]"))))
      (sio/flush))))

(defn skip-if-eol
  "Inspired by skip-if-eol from clojure.main."
  [s]
  (let [c (r/read-char s)]
    (when-not (= \newline c)
      (r/unread s c))))

(defn- bb-version []
  (str/trim (slurp (io/resource "BABASHKA_VERSION" common/jvm-loader))))

(defn- print-repl-help []
  (sci/with-bindings {sci/out @sci/err}
    (sio/println "    Docs: (doc function-name-here)
          (find-doc \"part-of-name-here\")
          C-x C-d
  Source: (source function-name-here)
 Javadoc: (javadoc java-object-or-class-here)
    Exit: C-d or :repl/exit or :repl/quit
 Results: Stored in vars *1, *2, *3, an exception in *e
  Submit: C-x C-m (force accept line)")))

(defn- print-banner []
  (.println System/err (str "Babashka v" (bb-version) "\nType :repl/help for help")))

(defn repl-read [sci-ctx in-stream _request-prompt request-exit]
  (if (nil? (r/peek-char in-stream))
    request-exit
    (let [v (parser/parse-next sci-ctx in-stream)]
      (skip-if-eol in-stream)
      (cond
        (or (identical? :repl/quit v)
            (identical? :repl/exit v))
        request-exit
        (identical? :repl/help v)
        (do (print-repl-help)
            (recur sci-ctx in-stream _request-prompt request-exit))
        :else v))))

(defn repl-eval [sci-ctx form]
  (sci/with-bindings {sci/file "<repl>"
                      sci/*1 *1
                      sci/*2 *2
                      sci/*3 *3
                      sci/*e *e}
    (eval-form sci-ctx form)))

(defn repl
  "REPL with predefined hooks for attachable socket server."
  ([sci-ctx] (repl sci-ctx nil))
  ([sci-ctx {:keys [:init :read :eval :need-prompt :prompt :flush :print :caught]}]
   (let [in @sci/in]
     (sci/binding [core-extras/warn-on-reflection @core-extras/warn-on-reflection
                   core-extras/unchecked-math @core-extras/unchecked-math
                   core-extras/data-readers @core-extras/data-readers
                   sci/ns @sci/ns
                   sci/print-length @sci/print-length]
       (m/repl
        :init (or init
                  (fn []
                    (print-banner)
                    (eval-form sci-ctx `(apply require (quote ~m/repl-requires)))))
        :read (or read
                  (fn [request-prompt request-exit]
                    (repl-read sci-ctx in request-prompt request-exit)))
        :eval (or eval (fn [form] (repl-eval sci-ctx form)))
        :need-prompt (or need-prompt (fn [] true))
        :prompt (or prompt #(sio/printf "%s=> " (utils/current-ns-name)))
        :flush (or flush sio/flush)
        :print (or print sio/prn)
        :caught (or caught repl-caught))))))

(defn- parsed-line
  "Creates a CompletingParsedLine for JLine."
  ^CompletingParsedLine [^String line cursor]
  (reify CompletingParsedLine
    (word [_] "")
    (wordCursor [_] 0)
    (wordIndex [_] 0)
    (words [_] [])
    (line [_] line)
    (cursor [_] cursor)
    (escape [_ candidate _complete] (str candidate))
    (rawWordCursor [_] 0)
    (rawWordLength [_] 0)))

(defn word-at-cursor
  "Extracts the word being completed at the cursor position.
   Returns [word word-start] or nil if no word found.
   Word characters in Clojure: alphanumeric, -, _, ?, !, *, +, =, <, >, /, ., :, '"
  [^String line ^long cursor]
  (let [word-char? (fn [c]
                     (or (Character/isLetterOrDigit ^char c)
                         (contains? #{\- \_ \? \! \* \+ \= \< \> \/ \. \: \'} c)))]
    (when (pos? cursor)
      (let [start (loop [i (dec cursor)]
                    (if (or (neg? i) (not (word-char? (.charAt line i))))
                      (inc i)
                      (recur (dec i))))
            word (when (< start cursor) (subs line start cursor))]
        (when (and word (pos? (count word)))
          [word start])))))

(defn enclosing-fn
  "Returns the function name for the innermost unclosed ( before cursor, or nil.
   Only returns a name when cursor is past the function name."
  [^String line ^long cursor]
  (let [s (subs line 0 (min cursor (.length line)))
        stripped (loop [s s]
                  (let [s' (str/replace s #"\([^()]*\)" "")]
                    (if (= s s') s (recur s'))))
        last-open (str/last-index-of stripped "(")]
    (when last-open
      (second (re-find #"^\s*(\S+)\s" (subs stripped (inc ^int last-open)))))))

(defn- completing-parsed-line
  "Creates a CompletingParsedLine with word information for completions."
  ^CompletingParsedLine [^String line ^long cursor word ^long word-start]
  (let [word-cursor (- cursor word-start)]
    (reify CompletingParsedLine
      (word [_] word)
      (wordCursor [_] word-cursor)
      (wordIndex [_] 0)
      (words [_] [word])
      (line [_] line)
      (cursor [_] cursor)
      (escape [_ candidate _complete] (str candidate))
      (rawWordCursor [_] word-cursor)
      (rawWordLength [_] (count word)))))

(defn- clojure-completer
  "Creates a JLine Completer using `completions-fn`."
  [completions-fn]
  (reify Completer
    (complete [_ _ parsed-line candidates]
      (let [word (.word ^ParsedLine parsed-line)]
        (when (and word (pos? (count word)))
          (let [{:keys [completions]} (completions-fn word)]
            (doseq [{:keys [candidate ns type]} completions]
              (.add ^java.util.List candidates
                    (Candidate.
                     candidate          ; value - what gets inserted
                     candidate          ; display - what's shown in menu
                     nil                ; group
                     (when (or ns type) ; descr - description shown
                       (case type
                         "class" "c"
                         ("static-method" "static-field") "s"
                         ("method" "field") "m"
                         "constructor" "ctor"
                         "keyword" nil
                         (str (when type type)
                              (when (and type ns) " ")
                              (when ns ns))))
                     nil                ; suffix
                     nil                ; key
                     false)))))))))    ; complete - add space after?

(defn- clojuredocs-url
  "Returns a clojuredocs.org URL for clojure.* vars, nil otherwise."
  [ns name]
  (when (and ns name (str/starts-with? (str ns) "clojure."))
    (str "https://clojuredocs.org/" ns "/" (str/replace (str name) #"\?$" "_q"))))

(defn- format-doc-body
  "Formats the doc body (everything after the header line)."
  [{:keys [ns name arglists doc macro]}]
  (str (when ns (str ns "/"))
       name
       (when macro "\nMacro")
       "\n"
       (when arglists (str (pr-str arglists) "\n"))
       (when doc (str "  " doc "\n"))))

(defn format-doc
  "Formats a metadata map as a doc string, like Clojure's (doc ...) output."
  [{:keys [ns name] :as m}]
  (str (if-let [url (clojuredocs-url ns name)]
         (str url "\n")
         "-------------------------\n")
       (format-doc-body m)))

(def ^:private post-field
  (delay
    (doto (.getDeclaredField LineReaderImpl "post")
      (.setAccessible true))))

(def ^:private anchor-style
  (delay (-> AttributedStyle/DEFAULT (.faint) (.foreground 39))))

(def ^:private doc-style
  (delay (.foreground AttributedStyle/DEFAULT 222)))

(def ^:private separator-style
  (delay (.foreground AttributedStyle/DEFAULT 243)))

(defn- format-doc-attributed
  "Builds a colored AttributedString for the doc display."
  ^AttributedString [{:keys [ns name] :as m}]
  (let [^AttributedStringBuilder asb (AttributedStringBuilder.)
        url (clojuredocs-url ns name)]
    (if url
      (.styled asb ^AttributedStyle @anchor-style (str url "\n"))
      (.styled asb ^AttributedStyle @separator-style "-------------------------\n"))
    (.styled asb ^AttributedStyle @doc-style ^String (format-doc-body m))
    (.toAttributedString asb)))

(def ^:private eldoc-ns-style
  (delay (-> AttributedStyle/DEFAULT (.faint) (.foreground 123))))

(def ^:private eldoc-name-style
  (delay (-> AttributedStyle/DEFAULT (.faint) (.foreground 178))))

(defn- format-eldoc-attributed
  "Builds a one-line colored AttributedString for eldoc display."
  ^AttributedString [{:keys [ns name arglists]}]
  (let [^AttributedStringBuilder asb (AttributedStringBuilder.)]
    (when ns
      (.styled asb ^AttributedStyle @eldoc-ns-style ^String (str ns))
      (.styled asb ^AttributedStyle @separator-style "/"))
    (.styled asb ^AttributedStyle @eldoc-name-style ^String (str name))
    (when arglists
      (.styled asb ^AttributedStyle @separator-style ": ")
      (.styled asb ^AttributedStyle @separator-style ^String (pr-str arglists)))
    (.toAttributedString asb)))

(defn- set-post [^LineReaderImpl line-reader ^AttributedString as]
  (.set ^java.lang.reflect.Field @post-field line-reader
        (when as
          (reify java.util.function.Supplier
            (get [_] as)))))

(defn common-prefix
  "Returns the longest common prefix of a collection of strings."
  ^String [strs]
  (let [first-str (first strs)]
    (if (or (nil? first-str) (= 1 (count strs)))
      (or first-str "")
      (let [len (count first-str)]
        (loop [i 0]
          (if (and (< i len)
                   (every? #(and (< i (count %))
                                 (= (.charAt ^String first-str i)
                                    (.charAt ^String % i)))
                           (rest strs)))
            (recur (inc i))
            (subs first-str 0 i)))))))

(defn compute-tail-tip
  "Computes the ghost text for autosuggestion given a word and completion candidates.
   Returns the suffix beyond what's typed, or empty string."
  ^String [^String word candidates]
  (let [matching (->> candidates (filterv #(str/starts-with? % word)))
        prefix (common-prefix matching)]
    (if (> (count prefix) (count word))
      (subs prefix (count word))
      "")))

(defn- update-tail-tip
  "Sets the tail tip to the common completion prefix beyond what's typed.
   Only computes when cursor is at end of buffer (where JLine renders it)."
  [completions-fn ^LineReaderImpl line-reader]
  (try
    (let [buf (.getBuffer line-reader)
          cursor (.cursor buf)]
      (if (< cursor (.length buf))
        (.setTailTip line-reader "")
        (let [line (str buf)]
          (if-let [[word _] (word-at-cursor line cursor)]
            (let [{:keys [completions]} (completions-fn word)
                  candidates (mapv :candidate completions)
                  tip (compute-tail-tip word candidates)]
              (.setTailTip line-reader tip))
            (.setTailTip line-reader "")))))
    (catch Exception _ nil)))

(defn- update-eldoc
  "Computes eldoc for the current buffer and sets/clears the post field."
  [lookup-fn ^LineReaderImpl line-reader cache]
  (try
    (let [buf (.getBuffer line-reader)
          line (str buf)
          cursor (.cursor buf)
          fn-name (enclosing-fn line cursor)
          [cached-name cached-result] @cache
          m (if (= fn-name cached-name)
              cached-result
              (let [result (when fn-name (lookup-fn fn-name))]
                (reset! cache [fn-name result])
                result))]
      (set-post line-reader (when (:arglists m) (format-eldoc-attributed m))))
    (catch Exception _ nil)))

(defn- wrap-widget
  "Wraps a named widget with before/after hooks."
  [^LineReaderImpl line-reader ^String widget-name before after]
  (let [^Widget original (.get (.getWidgets line-reader) widget-name)]
    (.put (.getWidgets line-reader) widget-name
          (reify Widget
            (apply [_]
              (when before (before))
              (let [result (.apply original)]
                (when after (after))
                result))))))

(defn- doc-at-point-widget
  "Creates a JLine Widget that displays documentation for the symbol at cursor.
   Shows doc below the prompt, waits for any keypress, clears doc and replays the key."
  [lookup-fn ^LineReaderImpl line-reader]
  (reify Widget
    (apply [_]
      (let [buf (.getBuffer line-reader)
            line (str buf)
            cursor (.cursor buf)]
        (when-let [[word _] (word-at-cursor line cursor)]
          (when-let [m (lookup-fn word)]
            (set-post line-reader (format-doc-attributed m))
            (.redisplay line-reader)
            (.readBinding line-reader (.getKeys line-reader) nil)
            (set-post line-reader nil)
            (when-let [s (.getLastBinding line-reader)]
              (.runMacro line-reader s)))))
      true)))

(defn- tail-tip-highlighter
  "Creates a JLine Highlighter that appends the tail tip in faint style
  if the reader is reading and the cursor is at the end of the buffer."
  ^Highlighter []
  (reify Highlighter
    (highlight [_ reader buffer]
      (let [tip (.getTailTip reader)
            buf (.getBuffer reader)]
        (if (and (.isReading reader) (seq tip) (= (.cursor buf) (.length buf)))
          (-> (AttributedStringBuilder.)
              (.append ^String buffer)
              (.styled (.faint AttributedStyle/DEFAULT) ^String tip)
              (.toAttributedString))
          (AttributedString. ^String buffer))))))

(defn- register-widgets
  "Registers custom widgets and key bindings on the LineReader."
  [^LineReader line-reader {:keys [completions lookup]} force-accept?]
  (.put (.getWidgets line-reader) LineReader/CALLBACK_FINISH
        (reify Widget
          (apply [_]
            (.setTailTip line-reader "")
            true)))
  (.put (.getWidgets line-reader) "clojure-doc-at-point"
        (doc-at-point-widget lookup line-reader))
  (let [^KeyMap km (.get (.getKeyMaps line-reader) LineReader/EMACS)]
    (.bind km (Reference. "clojure-doc-at-point")
           (str (KeyMap/ctrl \X) (KeyMap/ctrl \D))))
  ;; Force accept: C-x C-m submits even when mid-expression
  (let [^Widget accept-line (.get (.getWidgets line-reader) LineReader/ACCEPT_LINE)]
    (.put (.getWidgets line-reader) "clojure-force-accept-line"
          (reify Widget
            (apply [_]
              (vreset! force-accept? true)
              (.apply accept-line)))))
  (let [^KeyMap km (.get (.getKeyMaps line-reader) LineReader/EMACS)]
    (.bind km (Reference. "clojure-force-accept-line")
           (str (KeyMap/ctrl \X) (KeyMap/ctrl \M))))
  ;; Enter in the middle of buffer inserts newline, at the end evaluates
  (let [^Widget accept-line (.get (.getWidgets line-reader) LineReader/ACCEPT_LINE)]
    (.put (.getWidgets line-reader) LineReader/ACCEPT_LINE
          (reify Widget
            (apply [_]
              (let [buf (.getBuffer ^LineReaderImpl line-reader)]
                (if (< (.cursor buf) (.length buf))
                  (do (.write buf (int \newline)) true)
                  (.apply accept-line)))))))
  (let [cache (atom [nil nil])
        after (fn []
                (update-eldoc lookup line-reader cache)
                (update-tail-tip completions line-reader))
        clear-tip #(.setTailTip ^LineReaderImpl line-reader "")]
    (wrap-widget line-reader LineReader/SELF_INSERT nil after)
    (wrap-widget line-reader LineReader/BACKWARD_DELETE_CHAR nil after)
    (wrap-widget line-reader LineReader/EXPAND_OR_COMPLETE clear-tip after)
    ;; Clear stale ghost text on cursor movement
    (doseq [w [LineReader/FORWARD_CHAR LineReader/BACKWARD_CHAR
               LineReader/UP_LINE_OR_HISTORY LineReader/DOWN_LINE_OR_HISTORY
               LineReader/BEGINNING_OF_LINE LineReader/END_OF_LINE]]
      (wrap-widget line-reader w nil clear-tip))))

(defn- local-parser
  "Reads forms the way the REPL evaluates them, in the sci context."
  [sci-ctx]
  (fn [reader] (parser/parse-next sci-ctx reader)))

(def ^:private remote-parse-opts
  "Reads any Clojure without the server's aliases or data readers: enough
  to tell a complete form from an unfinished one, the server does the real
  read."
  (edamame/normalize-opts {:all true
                           :read-cond :allow
                           :features #{:clj :bb}
                           :auto-resolve (fn [alias] (if (= :current alias) 'user alias))
                           :readers (fn [tag] (fn [v] (tagged-literal tag v)))
                           :syntax-quote {:resolve-symbol identity}}))

(defn- remote-parser [reader]
  (edamame/parse-next reader remote-parse-opts))

(defn- try-parse-next
  "Try to parse the next form from reader. Returns :ok, :incomplete, or :error."
  [parse-fn reader]
  (try
    (parse-fn reader)
    :ok
    (catch Exception e
      (let [msg (ex-message e)]
        (if (and msg (str/includes? msg "EOF"))
          :incomplete
          :error)))))

(defn- complete-source?
  "Like `complete-form?`, with the parse function given."
  [parse-fn s]
  (if (str/blank? s)
    false
    (let [reader (r/source-logging-push-back-reader s)]
      (loop [found-any false]
        (let [c (r/read-char reader)]
          (cond
            (nil? c) found-any
            (Character/isWhitespace ^Character c) (recur found-any)
            :else
            (do
              (r/unread reader c)
              (case (try-parse-next parse-fn reader)
                :ok (recur true)
                :incomplete false
                :error true))))))))

(defn complete-form?
  "Returns true if s contains only complete Clojure forms with no trailing incomplete form.
   Returns false if empty/whitespace-only or if there's an incomplete form at the end.
   Returns true for syntax errors (e.g., unmatched delimiter) since the input is 'complete' enough to evaluate."
  [sci-ctx s]
  (complete-source? (local-parser sci-ctx) s))

(defn- jline-parser
  "Creates a JLine Parser that detects incomplete Clojure forms.
   Throws EOFError for incomplete input, allowing JLine to handle multi-line editing."
  ^Parser [parse-fn force-accept?]
  (reify Parser
    (^ParsedLine parse [_this ^String line ^int cursor ^Parser$ParseContext context]
      (if (identical? context Parser$ParseContext/COMPLETE)
        ;; For completions, return parsed line with word information
        (if-let [[word start] (word-at-cursor line cursor)]
          (completing-parsed-line line cursor word start)
          (parsed-line line cursor))
        ;; For accept-line, check if form is complete
        (if (or @force-accept? (complete-source? parse-fn line))
          (do (vreset! force-accept? false)
              (parsed-line line cursor))
          (throw (EOFError. -1 -1 "Incomplete Clojure form")))))))

(defn- jline-reader
  "Creates a JLine LineReader for interactive input with persistent history."
  ^org.jline.reader.LineReader [parse-fn helpers]
  (let [terminal (-> (TerminalBuilder/builder)
                     (.system true)
                     (.build))
        force-accept? (volatile! false)
        history-file (if-let [f (some-> (System/getenv "BABASHKA_REPL_HISTORY")
                                        fs/path)]
                       (if (fs/directory? f)
                         (fs/path f "bb_repl_history")
                         f)
                       (fs/path (fs/home) ".bb_repl_history"))
        reader (-> (LineReaderBuilder/builder)
                   (.terminal terminal)
                   (.parser (jline-parser parse-fn force-accept?))
                   (.completer (clojure-completer (:completions helpers)))
                   (.highlighter (tail-tip-highlighter))
                   (.variable org.jline.reader.LineReader/HISTORY_FILE history-file)
                   (.variable org.jline.reader.LineReader/SECONDARY_PROMPT_PATTERN "%P #_=> ")
                   ;; disable JLine treating backslashes as escapes
                   (.option org.jline.reader.LineReader$Option/DISABLE_EVENT_EXPANSION true)
                   (.build))]
    (register-widgets reader helpers force-accept?)
    reader))

(defn- local-helpers
  "Returns completion and lookup functions for the SCI context."
  [sci-ctx]
  {:completions #(sci-helpers/completions sci-ctx %)
   :lookup #(sci-helpers/lookup sci-ctx %)})

(defn- read-remaining
  "Read remaining characters from a reader into a string."
  [reader]
  (let [sb (StringBuilder.)]
    (loop []
      (let [c (r/read-char reader)]
        (if (nil? c)
          (str sb)
          (do (.append sb c)
              (recur)))))))

(defn- parse-form
  "Parses the next form from `input`. Returns [:form form remaining source],
  where source is the form's text, or nil for empty or whitespace-only input."
  [parse-fn input]
  (let [reader (r/source-logging-push-back-reader input)]
    (loop []
      (let [c (r/read-char reader)]
        (cond
          (nil? c) nil
          (Character/isWhitespace ^Character c) (recur)
          :else (do
                  (r/unread reader c)
                  (let [form (parse-fn reader)
                        remaining (read-remaining reader)
                        source (str/trim (subs input 0 (- (count input) (count remaining))))]
                    [:form form remaining source])))))))

(defn- jline-read
  "Read function for m/repl that uses JLine for input.
   JLine handles multi-line editing via the Clojure parser.
   First Ctrl+C or Ctrl+D on empty prompt shows warning, second exits."
  [parse-fn ^org.jline.reader.LineReader line-reader input-buffer ctrl-c-pending
   {:keys [ns-name source?] :or {ns-name utils/current-ns-name}}
   request-prompt request-exit]
  (try
    (when-let [[_ form remaining source]
               (or
                ;; First check if there's buffered input from previous read (multiple forms on one line)
                (when-not (str/blank? @input-buffer)
                  (let [buf @input-buffer]
                    (reset! input-buffer "")
                    (parse-form parse-fn buf)))
                ;; Read new input - JLine handles ALL multi-line via our parser
                (let [prompt (str (ns-name) "=> ")
                      input (.readLine line-reader prompt)]
                  (parse-form parse-fn input)))]
      (reset! input-buffer remaining)
      (reset! ctrl-c-pending false)
      (cond
        (or (identical? :repl/quit form)
            (identical? :repl/exit form))
        request-exit
        (identical? :repl/help form)
        (do (print-repl-help) request-prompt)
        source? source
        :else form))
    (catch EndOfFileException _
      ;; Ctrl+D on empty line: exit immediately. JLine only throws
      ;; EndOfFileException when the buffer is empty, so no further check needed.
      request-exit)
    (catch UserInterruptException e
      (let [partial-line (.getPartialLine e)]
        (reset! input-buffer "")
        (when (instance? LineReaderImpl line-reader)
          (.setTailTip ^LineReaderImpl line-reader ""))
        (cond
          ;; Second consecutive Ctrl+C on empty prompt - exit
          (and (= "" partial-line) @ctrl-c-pending)
          request-exit

          ;; First Ctrl+C on empty prompt - show warning
          (= "" partial-line)
          (do
            (reset! ctrl-c-pending true)
            (sio/println "(To exit, press Ctrl+C again or Ctrl+D or type :repl/exit)")
            request-prompt)

          ;; Ctrl+C with partial input - clear and continue (resets pending)
          :else
          (do
            (reset! ctrl-c-pending false)
            request-prompt))))))

(defn repl-with-line-reader
  "REPL using a JLine LineReader for interactive input.
   Exposed for testing with mock LineReaders."
  [sci-ctx line-reader opts]
  (let [input-buffer (atom "")
        ctrl-c-pending (atom false)
        parse-fn (or (:parse-fn opts) (local-parser sci-ctx))]
    (repl sci-ctx
          (merge opts
                 {:need-prompt (constantly false)  ;; JLine handles prompting
                  :prompt (constantly nil)         ;; No-op, JLine handles prompting
                  :read (fn [request-prompt request-exit]
                          (jline-read parse-fn line-reader input-buffer ctrl-c-pending opts request-prompt request-exit))
                  :eval (or (:eval opts) (fn [form] (repl-eval sci-ctx form)))
                  :print (or (:print opts) sio/prn)}))))

(defn- repl-with-jline
  "REPL using JLine for interactive line editing and history."
  [sci-ctx opts]
  (repl-with-line-reader sci-ctx (jline-reader (local-parser sci-ctx) (local-helpers sci-ctx)) opts))

;;;; nREPL client

(defn- source-read
  "Reads lines until a complete form is available and returns its source text.
  Returns `request-exit` at EOF or for :repl/quit and :repl/exit.
  Prints help and returns `request-prompt` for :repl/help.
  An unfinished form at EOF is reported as a read error."
  [parse-fn in input-buffer request-prompt request-exit]
  (loop [text @input-buffer]
    (reset! input-buffer "")
    (let [res (try (parse-form parse-fn text)
                   (catch Exception e e))]
      (cond
        (vector? res)
        (let [[_ form remaining source] res]
          (reset! input-buffer remaining)
          (cond (or (identical? :repl/quit form) (identical? :repl/exit form)) request-exit
                (identical? :repl/help form) (do (print-repl-help) request-prompt)
                :else source))
        ;; a syntax error, reported once
        (and (instance? Exception res)
             (not (str/includes? (str (ex-message res)) "EOF")))
        (throw res)
        (nil? (r/peek-char in))
        (if (instance? Exception res) (throw res) request-exit)
        :else
        (recur (str text (when (seq text) "\n") (r/read-line in)))))))

(defn- plain-line-reader
  "A line reader for the server's stdin requests: no Clojure parsing, no
  completion, a line is a line."
  ^LineReader [^LineReader line-reader]
  (-> (LineReaderBuilder/builder)
      (.terminal (.getTerminal line-reader))
      (.option org.jline.reader.LineReader$Option/DISABLE_EVENT_EXPANSION true)
      (.build)))

(defn- stdin-read-input
  "Reads a line for the server's stdin request from `stdin-reader`: nil at
  EOF, ::interrupted on Ctrl-C."
  [^LineReader stdin-reader]
  (try (.readLine stdin-reader "")
       (catch EndOfFileException _ nil)
       (catch UserInterruptException _ ::interrupted)))

(defn connect-client
  "Connects to the nREPL server specified by `target`."
  [sci-ctx target]
  (let [connect (sci/eval-string* sci-ctx "(require 'babashka.nrepl.impl.client) babashka.nrepl.impl.client/connect")]
    (connect target)))

(defn- reply-handler
  "Prints a reply as it arrives. A `need-input` reply reads a line with
  `read-input` and sends it, EOF as an empty string."
  [client read-input]
  (fn [{:keys [out err value status]}]
    (when out (sio/print out) (sio/flush))
    (when err
      (sci/with-bindings {sci/out @sci/err}
        (sio/print err) (sio/flush)))
    (when value (sio/println value))
    (when (some #{"need-input"} status)
      (let [line (read-input)]
        (if (identical? ::interrupted line)
          ((:interrupt client))
          ((:stdin client) (if line (str line "\n") "")))))
    (when (some #{"interrupted"} status)
      (sci/with-bindings {sci/out @sci/err}
        (sio/println "Interrupted")))))

(defn- remote-eval
  "Evaluates `code` on the server and prints replies as they arrive.
  Ctrl-C interrupts evaluation on the server.
  Returns :interrupted if the evaluation was interrupted, :error if it threw,
  or nil. With `skip-nil?`, nil values are not printed."
  ([client read-input code] (remote-eval client read-input code false))
  ([client read-input code skip-nil?]
   (let [signal (Signal. "INT")
         handler (reify SignalHandler (handle [_ _] ((:interrupt client))))
         previous (Signal/handle signal handler)
         on-reply (reply-handler client read-input)
         outcome (volatile! nil)]
     (try ((:eval client) code (fn [{:keys [status value] :as reply}]
                                 (cond (some #{"interrupted"} status) (vreset! outcome :interrupted)
                                       (and (some #{"eval-error"} status) (nil? @outcome)) (vreset! outcome :error))
                                 (on-reply (cond-> reply
                                             (and skip-nil? (= "nil" value)) (dissoc :value)))))
          @outcome
          (finally (Signal/handle signal previous))))))

(defn- connected-opts
  "The REPL hooks for `client`, connected to `target`."
  [client {:keys [host port socket]}]
  (let [ns-name #(deref (:ns client))
        {:keys [versions]} (:describe client)]
    {:init (fn []
                      (.println System/err
                                (str "Connected to nREPL server at " (or socket (str host ":" port))
                                     (when-let [v (get versions "nrepl")] (str ", nREPL " v))
                                     (when-let [v (get versions "clojure")] (str ", Clojure " v))
                                     (when-let [v (get versions "babashka")] (str ", babashka " v))
                                     "\nType :repl/help for help")))
     :ns-name ns-name
     :source? true
     :parse-fn remote-parser
     :print (fn [_] nil)
     :prompt #(sio/printf "%s=> " (ns-name))}))

(defn connected-repl-with-line-reader
  "The connected REPL over `line-reader`, the server's stdin requests read
  from `stdin-reader`. Exposed for testing with mock readers."
  [sci-ctx client target line-reader stdin-reader]
  (let [read-input #(stdin-read-input stdin-reader)]
    (repl-with-line-reader sci-ctx line-reader
                           (assoc (connected-opts client target)
                                  :eval #(remote-eval client read-input %)))))

(defn start-connected-repl!
  "Starts a REPL connected to the nREPL server specified by `target`.
  Accepts a map with :host and :port, or :socket for a Unix domain socket."
  [sci-ctx target]
  (let [client (connect-client sci-ctx target)
        opts (connected-opts client target)]
    (try
      (if (terminal/tty? :stdin)
        (let [line-reader (jline-reader remote-parser (select-keys client [:completions :lookup]))]
          (connected-repl-with-line-reader sci-ctx client target line-reader (plain-line-reader line-reader)))
        (let [input-buffer (atom "")
              in @sci/in
              read-input #(when (some? (r/peek-char in)) (r/read-line in))]
          (repl sci-ctx (assoc opts
                               :eval #(remote-eval client read-input %)
                               :read (fn [request-prompt request-exit]
                                       (source-read remote-parser in input-buffer request-prompt request-exit))))))
      (finally ((:close client))))))

(defn eval-connected!
  "Evaluates `code` on the nREPL server specified by `target` and prints the
  output and the non-nil values. Returns the exit code, which is 130 if the
  evaluation was interrupted, 1 if it threw and 0 if it did not."
  [sci-ctx target code]
  (let [client (connect-client sci-ctx target)
        in @sci/in
        read-input #(when (some? (r/peek-char in)) (r/read-line in))]
    (try (case (remote-eval client read-input code true)
           :interrupted 130
           :error 1
           0)
         (finally ((:close client))))))

(defn start-repl!
  ([sci-ctx] (start-repl! sci-ctx nil))
  ([sci-ctx opts]
   (if (and (terminal/tty? :stdin)
            (not (:read opts)))
     (repl-with-jline sci-ctx opts)
     (repl sci-ctx opts))))

;;;; Scratch

(comment
  (def in (-> (java.io.StringReader. "(+ 1 2 3)") clojure.lang.LineNumberingPushbackReader.))
  (r/peek-char in)
  (r/read-char in))
