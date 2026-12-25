(ns babashka.impl.mvn.pom
  "POM parsing and the effective model: profiles, inheritance,
  interpolation, dependency management with BOM imports, relocation. After
  Maven's DefaultModelBuilder, for what dependency resolution needs; Apache
  License 2.0, see NOTICE.md."
  {:no-doc true}
  (:require [babashka.fs :as fs]
            [babashka.impl.mvn.coords :as coords]
            [babashka.impl.mvn.env :as env]
            [babashka.impl.mvn.xml :as x]
            [clojure.string :as str]))

;; Parsing

(defn- gav [el]
  {:group (x/child-text el "groupId")
   :artifact (x/child-text el "artifactId")
   :version (x/child-text el "version")})

(defn- exclusion [el]
  (gav el))

(defn- dependency [el]
  {:group (x/child-text el "groupId")
   :artifact (x/child-text el "artifactId")
   :version (x/child-text el "version")
   :type (or (x/child-text el "type") "jar")
   :classifier (x/child-text el "classifier")
   :scope (x/child-text el "scope")
   :system-path (x/child-text el "systemPath")
   :optional (x/child-text el "optional")
   :exclusions (mapv exclusion (some-> (x/child el "exclusions") (x/children "exclusion")))})

(defn- dependency-key [{:keys [group artifact type classifier]}]
  [group artifact (or type "jar") classifier])

(defn- merge-duplicates
  "Returns one item of coll per key, in the place of the first item with that
  key. Keeps the last item if last-wins? is true, or the first."
  [key-fn last-wins? coll]
  (let [[order by-key]
        (reduce (fn [[order by-key] item]
                  (let [k (key-fn item)]
                    (cond (not (contains? by-key k)) [(conj order k) (assoc by-key k item)]
                          last-wins? [order (assoc by-key k item)]
                          :else [order by-key])))
                [[] {}]
                coll)]
    (mapv by-key order)))

(defn- parse-managed [el]
  (mapv dependency (x/children el "dependency")))

(defn- parse-dependencies [el]
  (merge-duplicates dependency-key true (parse-managed el)))

(defn- properties [el]
  (into {} (for [p (x/elements el)]
             [(x/tag-name p) (or (x/text p) "")])))

(defn- repository-policy [el]
  (when el
    {:enabled (x/child-text el "enabled")
     :update (x/child-text el "updatePolicy")
     :checksum (x/child-text el "checksumPolicy")}))

(defn- repositories [el]
  (mapv (fn [r] {:id (x/child-text r "id") :url (x/child-text r "url")
                 :releases (repository-policy (x/child r "releases"))
                 :snapshots (repository-policy (x/child r "snapshots"))})
        (x/children el "repository")))

(defn- activation [el]
  (when el
    {:active-by-default (x/child-text el "activeByDefault")
     :jdk (x/child-text el "jdk")
     :os (when-let [os (x/child el "os")]
           {:name (x/child-text os "name")
            :family (x/child-text os "family")
            :arch (x/child-text os "arch")
            :version (x/child-text os "version")})
     :property (when-let [p (x/child el "property")]
                 {:name (x/child-text p "name")
                  :value (x/child-text p "value")})
     :file (when-let [f (x/child el "file")]
             {:exists (x/child-text f "exists")
              :missing (x/child-text f "missing")})}))

(defn- profile [el]
  {:id (x/child-text el "id")
   :activation (activation (x/child el "activation"))
   :properties (or (some-> (x/child el "properties") properties) {})
   :dependencies (or (some-> (x/child el "dependencies") parse-dependencies) [])
   :dependency-management (or (some-> (x/child el "dependencyManagement") (x/child "dependencies") parse-managed) [])
   :repositories (or (some-> (x/child el "repositories") repositories) [])})

(defn- build [el]
  (when el
    {:source-directory (x/child-text el "sourceDirectory")
     :resources (mapv #(x/child-text % "directory")
                      (some-> (x/child el "resources") (x/children "resource")))
     :plugins (mapv (fn [p]
                      {:group (x/child-text p "groupId")
                       :artifact (x/child-text p "artifactId")
                       :executions
                       (mapv (fn [e]
                               {:goals (mapv x/text (some-> (x/child e "goals") (x/children "goal")))
                                :sources (mapv x/text (some-> (x/child e "configuration") (x/child "sources") (x/children "source")))
                                ;; the plugin's <resource><directory>, or the
                                ;; bare text tools.deps reads
                                :resources (mapv #(or (x/child-text % "directory") (x/text %))
                                                 (some-> (x/child e "configuration") (x/child "resources") (x/children "resource")))})
                             (some-> (x/child p "executions") (x/children "execution")))})
                    (some-> (x/child el "plugins") (x/children "plugin")))}))

(defn- raw-key
  "Returns the texts of el's children joined with a colon. tags is a sequence
  of a tag and the value if that child is absent, or nil to leave it out."
  [el tags]
  (->> (for [[tag default] tags]
         (if-let [c (x/child el tag)] (or (x/text c) "") default))
       (remove nil?)
       (str/join ":")))

(defn- first-duplicate [ks]
  (second (reduce (fn [[seen] k]
                    (if (contains? seen k) (reduced [seen k]) [(conj seen k)]))
                  [#{}]
                  ks)))

(def ^:private unique-declarations
  (let [dependency [["groupId"] ["artifactId"] ["type" "jar"] ["classifier"]]
        plugin [["groupId" "org.apache.maven.plugins"] ["artifactId"]]]
    [[["dependencies"] "dependency" dependency]
     [["dependencyManagement" "dependencies"] "dependency" dependency]
     [["build" "plugins"] "plugin" plugin]
     [["build" "pluginManagement" "plugins"] "plugin" plugin]]))

(defn- check-duplicates
  "Throws an ex-info with :type ::invalid if the POM or one of its profiles
  declares a dependency or plugin twice."
  [root]
  (doseq [[prefix el] (cons ["" root]
                            (for [p (x/children (x/child root "profiles") "profile")]
                              [(str "profiles.profile[" (or (x/child-text p "id") "default") "].") p]))
          [path tag tags] unique-declarations
          :let [duplicate (first-duplicate (map #(raw-key % tags) (x/children (reduce x/child el path) tag)))]
          :when duplicate]
    (throw (ex-info (str "'" prefix (str/join "." path) "." tag "' must be unique but found duplicate " duplicate ".")
                    {:type ::invalid}))))

(defn- check-relative-path
  "Throws an ex-info with :type ::invalid if the relativePath of the parent
  contains one of the characters :\"<>|?*."
  [parent]
  (when-let [c (some->> (x/child-text parent "relativePath") reverse (some (set ":\"<>|?*")))]
    (throw (ex-info (str "'parent.relativePath' must not contain any of these characters :\"<>|?* but found " c)
                    {:type ::invalid}))))

(defn parse
  "Returns the raw model of a POM.
  Throws an ex-info with :type ::unreadable if the text does not parse.
  Throws an ex-info with :type ::invalid if strict is true and the POM
  declares a dependency or plugin twice or has an invalid relativePath."
  [s & {:keys [strict]}]
  (let [root (try (x/parse s)
                  (catch Exception e
                    (throw (ex-info (ex-message e) {:type ::unreadable} e))))
        parent (x/child root "parent")]
    (when strict
      (when parent (check-relative-path parent))
      (check-duplicates root))
    (merge (gav root)
           {:model-version (x/child-text root "modelVersion")
            :packaging (or (x/child-text root "packaging") "jar")
            :name (x/child-text root "name")
            :parent (when parent
                      (assoc (gav parent) :relative-path (x/child-text parent "relativePath")))
            :properties (or (some-> (x/child root "properties") properties) {})
            :dependencies (or (some-> (x/child root "dependencies") parse-dependencies) [])
            :dependency-management (or (some-> (x/child root "dependencyManagement") (x/child "dependencies") parse-managed) [])
            :repositories (or (some-> (x/child root "repositories") repositories) [])
            :profiles (mapv profile (some-> (x/child root "profiles") (x/children "profile")))
            :licenses (mapv (fn [l] {:name (x/child-text l "name") :url (x/child-text l "url")})
                            (some-> (x/child root "licenses") (x/children "license")))
            :relocation (some-> (x/child root "distributionManagement") (x/child "relocation") gav)
            :build (build (x/child root "build"))})))

(defn with-source
  "Returns the result of calling f.
  Prefixes the message of an ex-info with :type ::unreadable, ::invalid or
  ::unresolvable that f throws with source.
  source is a description of the POM, or a delay of one."
  [source f]
  (try (f)
       (catch clojure.lang.ExceptionInfo e
         (if (#{::unreadable ::invalid ::unresolvable} (:type (ex-data e)))
           (throw (ex-info (str "Error in " (force source) ": " (ex-message e)) (ex-data e) e))
           (throw e)))))

;; Profiles

(defn- negated [s]
  (if (str/starts-with? s "!") [true (subs s 1)] [false s]))

;; Activation, after Maven's profile activators. `props` looks a property
;; up by name: the JVM's, and the environment as env.NAME, what the Maven
;; CLI and MIMA hand the model builder.

(defn- jdk-tokens
  "The first three numbers of a JDK version the way Maven compares them:
  every character outside digits, dots, underscores and dashes dropped,
  split on those, padded with zeros. Throws on a non-number."
  [s]
  (let [s (str/replace s #"[^\d._-]" "")
        tokens (str/split s #"[._-]")]
    (mapv #(Integer/parseInt %) (take 3 (concat tokens (repeat "0"))))))

(defn- jdk-bound [token]
  (cond (str/starts-with? token "[") {:value (str/trim (subs token 1)) :closed true}
        (str/starts-with? token "(") {:value (str/trim (subs token 1)) :closed false}
        (str/ends-with? token "]") {:value (str/trim (subs token 0 (dec (count token)))) :closed true}
        (str/ends-with? token ")") {:value (str/trim (subs token 0 (dec (count token)))) :closed false}
        (= "" token) {:value "" :closed false}))

(defn- jdk-relation
  "-1, 0 or 1 for `version` against a range bound, Maven's getRelationOrder."
  [version {:keys [value closed]} left?]
  (if (= "" value)
    (if left? 1 -1)
    (let [c (compare (jdk-tokens version) (jdk-tokens value))]
      (cond (not (zero? c)) c
            (not closed) (if left? -1 1)
            :else 0))))

(defn- jdk-in-range? [version range]
  (let [bounds (keep jdk-bound (str/split range #","))
        [lower upper] (if (< (count bounds) 2)
                        (conj (vec bounds) {:value "99999999" :closed false})
                        bounds)
        left (jdk-relation version lower true)]
    (cond (zero? left) true
          (neg? left) false
          :else (<= (jdk-relation version upper false) 0))))

(defn- jdk-active?
  "Maven's JdkVersionProfileActivator: a `!` negates a prefix match, a
  range compares three numeric tokens, an unparsable version is inactive."
  [spec version]
  (cond (str/blank? version) false
        (str/starts-with? spec "!") (not (str/starts-with? version (subs spec 1)))
        (re-find #"^[\[(]" spec) (try (jdk-in-range? version spec)
                                      (catch NumberFormatException _ false))
        :else (str/starts-with? version spec)))

(def ^:private path-separator (System/getProperty "path.separator"))

(defn- os-family?
  "plexus-utils Os.isFamily for a lower-cased OS name; a family Maven does
  not know matches as a substring of the name."
  [family os-name]
  (case family
    "windows" (str/includes? os-name "windows")
    "os/2" (str/includes? os-name "os/2")
    "netware" (str/includes? os-name "netware")
    "dos" (and (= ";" path-separator)
               (not (os-family? "netware" os-name))
               (not (os-family? "windows" os-name))
               (not (os-family? "win9x" os-name)))
    "mac" (str/includes? os-name "mac")
    "tandem" (str/includes? os-name "nonstop_kernel")
    "unix" (and (= ":" path-separator)
                (not (os-family? "openvms" os-name))
                (or (not (os-family? "mac" os-name)) (str/ends-with? os-name "x")))
    "win9x" (and (os-family? "windows" os-name)
                 (some #(str/includes? os-name %) ["95" "98" "me" "ce"]))
    "z/os" (or (str/includes? os-name "z/os") (str/includes? os-name "os/390"))
    "os/400" (str/includes? os-name "os/400")
    "openvms" (str/includes? os-name "openvms")
    (str/includes? os-name family)))

(defn- os-match? [expected actual]
  (let [[not? v] (negated (str/lower-case expected))
        active (= v actual)]
    (if not? (not active) active)))

(defn- os-active?
  "Maven's OperatingSystemProfileActivator against the os.name, os.arch and
  os.version `props` give; a version may be `regex:` followed by a pattern."
  [{:keys [name family arch version]} props]
  (let [actual (fn [k default] (str/lower-case (or (props k) (System/getProperty k) default)))
        os-name (actual "os.name" "")
        os-arch (actual "os.arch" "")
        os-version (actual "os.version" "")]
    (and (or (some? name) (some? family) (some? arch) (some? version))
         (or (nil? family)
             (let [[not? f] (negated (str/lower-case family))
                   active (os-family? f os-name)]
               (if not? (not active) active)))
         (or (nil? name) (os-match? name os-name))
         (or (nil? arch) (os-match? arch os-arch))
         (or (nil? version)
             (if (str/starts-with? version "regex:")
               (some? (re-matches (re-pattern (subs version (count "regex:"))) os-version))
               (os-match? version os-version))))))

(defn- property-value [name]
  (if (str/starts-with? name "env.")
    (env/getenv (subs name 4))
    (System/getProperty name)))

(defn- property-active?
  "Maven's PropertyProfileActivator: with a value, that value (or its `!`
  negation) must equal the property's; without, the property must be
  non-empty, `!` on the name negating that."
  [{:keys [name value]} props]
  (let [[not-name? name] (negated (or name ""))]
    (if (str/blank? name)
      false
      (let [actual (props name)]
        (if (and value (pos? (count value)))
          (let [[not-value? v] (negated value)
                eq (= v actual)]
            (if not-value? (not eq) eq))
          (let [present (and (some? actual) (pos? (count actual)))]
            (if not-name? (not present) present)))))))

(defn- file-active? [{:keys [exists missing]} basedir]
  (when basedir
    (let [path #(str/replace % #"\$\{(project\.)?basedir\}" (constantly (str basedir)))
          f (fn [p] (let [p (path p)] (if (fs/absolute? p) p (str (fs/path basedir p)))))]
      (cond
        exists (fs/exists? (f exists))
        missing (not (fs/exists? (f missing)))
        :else false))))

(defn- explicitly-active? [{:keys [activation]} basedir props]
  (when activation
    (let [{:keys [jdk os property file]} activation]
      (and (or jdk os property file)
           (or (nil? jdk) (jdk-active? jdk (props "java.version")))
           (or (nil? os) (os-active? os props))
           (or (nil? property) (property-active? property props))
           (or (nil? file) (file-active? file basedir))))))

(defn- restricted?
  "Returns true if external is true, unless the system property
  maven.model.dependencyInterpolation.full is true."
  [external]
  (and external
       (not (Boolean/parseBoolean (System/getProperty "maven.model.dependencyInterpolation.full")))))

(defn- active-profiles
  "Returns the profiles activated by jdk, os, property or file, or the
  activeByDefault profiles if there are none.
  Ignores profiles with a file activation if external is true."
  [{:keys [profiles]} basedir external]
  (let [profiles (cond->> profiles
                   (restricted? external) (remove #(get-in % [:activation :file])))
        explicit (filter #(explicitly-active? % basedir property-value) profiles)]
    (if (seq explicit)
      explicit
      (filter #(x/true-text? (get-in % [:activation :active-by-default])) profiles))))

;; Merging, after ModelMerger. Target entries keep their place, source
;; entries with new keys are appended. A dominant source replaces target
;; entries with the same key.

(defn- merge-by-key
  "Adds the items of source to target. An item of source replaces the one with
  the same key in target if dominant? is true.
  Of duplicates in target the last one wins, or all are kept if source is empty."
  [target source key-fn dominant?]
  (if (empty? source)
    target
    (merge-duplicates key-fn dominant? (concat (merge-duplicates key-fn true target) source))))

(defn- inject-profile [model {:keys [properties dependencies dependency-management repositories]}]
  (-> model
      (update :properties merge properties)
      (update :dependencies merge-by-key dependencies dependency-key true)
      (update :dependency-management merge-by-key dependency-management dependency-key true)
      ;; a profile's repositories go first
      (update :repositories #(merge-by-key repositories % :id false))))

(defn- inject-profiles [model {:keys [basedir external]}]
  (reduce inject-profile model (active-profiles model basedir external)))

(defn- inherit [child parent]
  (-> child
      (update :group #(or % (:group parent)))
      (update :version #(or % (:version parent)))
      (assoc :properties (merge (:properties parent) (:properties child)))
      (update :dependencies merge-by-key (:dependencies parent) dependency-key false)
      (update :dependency-management merge-by-key (:dependency-management parent) dependency-key false)
      (update :repositories merge-by-key (:repositories parent) :id false)
      (update :licenses #(if (seq %) % (:licenses parent)))))

;; Interpolation

(defn- model-values
  "Returns model expression values in :basedir, :prefixed and :unprefixed maps."
  [{:keys [group artifact version packaging name parent]} basedir]
  (let [fields (into {} (filter val) {"groupId" group "artifactId" artifact
                                      "version" version "packaging" packaging "name" name})]
    {:basedir (when basedir {"basedir" (str basedir) "project.basedir" (str basedir)})
     :prefixed (merge (into {} (for [[k v] fields, prefix ["project." "pom."]] [(str prefix k) v]))
                      (when parent
                        {"project.parent.groupId" (:group parent)
                         "project.parent.artifactId" (:artifact parent)
                         "project.parent.version" (:version parent)}))
     :unprefixed (merge fields
                        (when parent
                          {"parent.version" (:version parent)
                           "parent.groupId" (:group parent)
                           "parent.artifactId" (:artifact parent)}))}))

(defn- naked-expression
  "Returns `k` without a leading pom. or project. prefix, as plexus's
  PrefixAwareRecursionInterceptor compares expressions."
  [k]
  (if-let [prefix (first (filter #(str/starts-with? k %) ["pom." "project."]))]
    (let [s (subs k (count prefix))]
      (cond-> s (str/starts-with? s ".") (subs 1)))
    k))

(defn- safe-expression?
  "Returns true if a POM from a repository can read the system property k."
  [k]
  (or (some #(str/starts-with? k %) ["java." "os." "maven."])
      (contains? #{"file.separator" "path.separator" "line.separator" "revision" "changelist" "sha1"} k)))

(def ^:private default-properties
  {"project.build.sourceEncoding" "UTF-8"
   "project.reporting.outputEncoding" "UTF-8"
   "project.build.outputTimestamp" "1980-02-01T00:00:00Z"})

(def ^:private default-values
  {"maven.repo.central" "https://repo.maven.apache.org/maven2"})

(defn- interpolator
  "Returns a function that resolves expressions in Maven's order: basedir,
  project. and pom. model expressions, the POM's properties,
  default-properties, system properties and the environment, unprefixed
  model expressions, then default-values.
  Resolves only safe-expression? system properties if external is true."
  [model basedir external]
  (let [{dirs :basedir :keys [prefixed unprefixed]} (model-values model basedir)
        properties (:properties model)
        restricted (restricted? external)
        lookup (fn [k] (or (get dirs k) (get prefixed k) (get properties k) (get default-properties k)
                           (when (or (not restricted) (safe-expression? k))
                             (property-value k))
                           (get unprefixed k) (get default-values k)))]
    (fn interpolate
      ([s] (interpolate s []))
      ([s trail]
       (if (and (string? s) (str/includes? s "${"))
         (str/replace s #"\$\{([^}]+)\}"
                      (fn [[whole k]]
                        (let [naked (naked-expression k)]
                          (when-let [i (first (keep-indexed #(when (= naked %2) %1) trail))]
                            ;; plexus-interpolation's InterpolationCycleException
                            (throw (ex-info (str "Resolving expression: '" whole "': "
                                                 "Detected the following recursive expression cycle in '" k "': ["
                                                 (str/join ", " (subvec trail i)) "]")
                                            {:type ::invalid :expression k})))
                          (let [v (lookup k)]
                            (if (some? v) (interpolate (str v) (conj trail naked)) whole)))))
         s)))))

(defn- interpolate-dependency [f d]
  (-> d
      (update :group f) (update :artifact f) (update :version f)
      (update :type f) (update :classifier f) (update :scope f) (update :optional f)
      (update :exclusions #(mapv (fn [e] (-> e (update :group f) (update :artifact f))) %))))

(defn- interpolate-properties
  "Interpolates the properties one at a time, in the order of java.util.Properties.
  A property reads the interpolated values of the ones before it."
  [model {:keys [basedir external]}]
  (reduce (fn [model [k v]]
            (cond-> model
              (str/includes? v "${")
              (assoc-in [:properties k] ((interpolator model basedir external) v))))
          model
          (doto (java.util.Properties.) (.putAll (:properties model)))))

(defn- interpolate-model [model {:keys [basedir external] :as ctx}]
  (let [model (interpolate-properties model ctx)
        f (interpolator model basedir external)]
    (-> model
        (update :group f) (update :artifact f) (update :version f) (update :packaging f)
        (update :dependencies #(mapv (partial interpolate-dependency f) %))
        (update :dependency-management #(mapv (partial interpolate-dependency f) %))
        (update :repositories #(mapv (fn [r] (update r :url f)) %))
        (update :licenses #(mapv (fn [l] (-> l (update :name f) (update :url f))) %))
        (update :relocation #(when % (-> % (update :group f) (update :artifact f) (update :version f)))))))

;; Effective model

(defn- import? [{:keys [scope type]}]
  (and (= "import" scope) (= "pom" type)))

(declare effective-model)

(defn- gav-key [{:keys [group artifact version]}]
  [group artifact version])

(defn coordinates
  "The group, artifact and version of a raw model. A POM that leaves out its
  group or version inherits them from its parent."
  [{:keys [group artifact version parent]}]
  [(or group (:group parent)) artifact (or version (:version parent))])

(defn- model-id
  "The groupId:artifactId:version of a model or dependency."
  [model]
  (str/join ":" (coordinates model)))

(defn- version-references-parent?
  "Whether version is an expression for the POM's own or its parent's version."
  [version]
  (contains? #{"${pom.version}" "${project.version}" "${pom.parent.version}" "${project.parent.version}"}
             version))

(defn- lineage
  "The raw models with profiles injected, child first, up the parent chain.
  read-pom gets the directory of the POM that declares the parent as
  :basedir, nil for a POM from a repository. Only parents from a
  repository are cached, a parent on disk is read again. A parent version
  range matches a parent on disk first, otherwise resolve-version picks the
  version. Each model's :parent holds the version used."
  [raw {:keys [read-pom resolve-version basedir cache] :as ctx}]
  (loop [model (inject-profiles raw ctx)
         dir basedir
         file (when basedir (str (fs/file basedir "pom.xml")))
         acc []
         seen #{(coordinates raw)}]
    (let [{:keys [parent]} model]
      (when-let [field (and parent (first (filter #(empty? (get parent %)) [:group :artifact :version])))]
        ;; DefaultModelValidator's raw model parent checks
        (throw (ex-info (str "'parent." ({:group "groupId" :artifact "artifactId" :version "version"} field) "' is missing.")
                        {:type ::invalid :parent parent})))
      (when (and parent (seen (gav-key parent)))
        (throw (ex-info (str "The parents form a cycle: "
                             (str/join " -> " (concat (map model-id (conj acc model)) [(str/join ":" (gav-key parent))])))
                        {:type ::invalid :parent parent})))
      (if parent
        (let [read (fn [p]
                     (let [found (read-pom (assoc p :basedir dir) (:repositories model))]
                       (cond (map? found) (update found :version #(or % (:version p)))
                             found {:text found :version (:version p)})))
              found (or (when-not dir (get @cache [:raw (gav-key parent)]))
                        (read parent)
                        (when (and resolve-version (coords/version-range? (:version parent)))
                          (read (assoc parent :version (resolve-version parent (:repositories model))))))
              {parent-dir :basedir :keys [text]} found
              parent-raw (cond parent-dir (with-source (str "parent POM " (:file found)) #(parse text :strict true))
                               text (parse text)
                               :else (:raw found))]
          (when-not parent-raw
            (throw (ex-info (str "Could not find parent POM " (:group parent) ":" (:artifact parent) ":" (:version parent))
                            {:type ::unresolvable :parent parent})))
          (when (and (coords/version-range? (:version parent))
                     (or (nil? (:version model)) (version-references-parent? (:version model))))
            (throw (ex-info (str "Version must be a constant @ "
                                 (str/join ":" (remove nil? [(or (:group model) (:group parent)) (:artifact model) (:version model)]))
                                 (when file (str ", " file)))
                            {:type ::invalid :artifact (:artifact model) :version (:version model) :file file})))
          (when-not parent-dir
            (swap! cache assoc [:raw (gav-key parent)] {:raw parent-raw :version (:version found)}))
          ;; Maven checks every parent's profile activation against the project being built
          (recur (inject-profiles parent-raw ctx)
                 parent-dir
                 (:file found)
                 (conj acc (assoc-in model [:parent :version] (:version found)))
                 (conj seen (gav-key parent))))
        (conj acc model)))))

(defn- import-managed
  "dependencyManagement with import-scoped BOMs replaced by their managed
  dependencies. The POM's own entries win over imports, earlier imports win
  over later."
  [managed {:keys [read-pom import-chain] :as ctx} repositories]
  (let [bom-managed (fn [dep]
                      (let [id (model-id dep)]
                        (when (some #{id} import-chain)
                          (throw (ex-info (str "The dependencies of type=pom and with scope=import form a cycle: "
                                               (str/join " -> " (conj import-chain id)))
                                          {:type ::invalid :bom dep})))
                        (if-let [bom (some-> (read-pom dep repositories) parse)]
                          (:dependency-management (effective-model bom (assoc ctx :basedir nil :external true :coords dep)))
                          (throw (ex-info (str "Could not find BOM " (:group dep) ":" (:artifact dep) ":" (:version dep))
                                          {:type ::unresolvable :bom dep})))))]
    (if (some import? managed)
      (merge-duplicates dependency-key false
                        (concat (merge-duplicates dependency-key true (remove import? managed))
                                (into [] (comp (filter import?) (mapcat bom-managed)) managed)))
      managed)))

(defn- apply-management
  "Returns deps with a missing version, scope or exclusions taken from the
  first entry in managed that has one."
  [deps managed]
  (let [by-key (group-by dependency-key managed)]
    (mapv (fn [dep]
            (reduce (fn [dep m]
                      (-> dep
                          (update :version #(or % (:version m)))
                          (update :scope #(or % (:scope m)))
                          (update :exclusions #(if (seq %) % (:exclusions m)))))
                    dep
                    (get by-key (dependency-key dep))))
          deps)))

(defn- check-versions
  "Throws an ex-info with :type ::invalid if one of deps has no version."
  [deps]
  (when-let [{:keys [group artifact type classifier]} (first (filter (comp str/blank? :version) deps))]
    (throw (ex-info (str "'dependencies.dependency.version' for "
                         (str/join ":" (remove nil? [group artifact (or type "jar") classifier]))
                         " is missing.")
                    {:type ::invalid}))))

(defn- check-names
  "Throws an ex-info with :type ::invalid if the version of the model or the
  id of one of its repositories is not allowed."
  [{:keys [version repositories]}]
  (let [invalid! (fn [field message]
                   (throw (ex-info (str "'" field "' " message) {:type ::invalid})))
        check (fn [field value]
                (when (some (set "\\/:\"<>|?*") value)
                  (invalid! field (str "must not contain any of these characters \\/:\"<>|?* but is '" value "'."))))]
    (check "version" version)
    (when (and version (str/ends-with? version "SNAPSHOT") (not (str/ends-with? version "-SNAPSHOT")))
      (invalid! "version" (str "must end with -SNAPSHOT but is '" version "'.")))
    (doseq [{:keys [id]} repositories]
      (check "repositories.repository.id" id)
      (when (= "local" id)
        (invalid! "repositories.repository.id" "must not be 'local'.")))))

(defn effective-model
  "The effective model for a raw one. ctx: :read-pom, a function of a gav
  map and the repositories the POM declares that returns POM text, a map of
  :text, :basedir, :version and :file for a POM read from disk, or nil,
  :resolve-version, a function of a parent gav map with a version range and
  the repositories the POM declares that returns a concrete version,
  :cache, an atom, :basedir for a local POM, :external, true for a POM from
  a repository, and :coords, the gav map the POM was requested with. The
  cache keys on :coords, or on :basedir and :pom-file for a local POM.
  Without either the model is not cached.
  Throws an ex-info with :type ::invalid if a dependency has no version, or
  if :external is not true and the version or a repository id is not allowed."
  [raw {:keys [cache basedir coords pom-file external] :as ctx}]
  (let [k (cond coords [:effective (gav-key coords)]
                basedir [:effective-local basedir pom-file])]
    (or (when k (get @cache k))
        (let [models (lineage raw ctx)
              assembled (reduce #(inherit %2 %1) (rseq models))
              model (interpolate-model assembled ctx)
              managed (import-managed (:dependency-management model)
                                      (update ctx :import-chain (fnil conj []) (model-id model))
                                      (:repositories model))
              model (-> model
                        (assoc :dependency-management managed)
                        (update :dependencies apply-management managed))]
          (when-not external (check-names model))
          (check-versions (:dependencies model))
          (when k (swap! cache assoc k model))
          model))))

(defn dependencies
  "The dependencies of an effective model, scope defaulted, optional as a
  boolean."
  [model]
  (mapv (fn [{:keys [scope optional] :as d}]
          (assoc d
                 :scope (or scope "compile")
                 :optional (x/true-text? optional)))
        (:dependencies model)))
