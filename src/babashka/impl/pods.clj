(ns babashka.impl.pods
  {:no-doc true}
  (:require
   [babashka.fs :as fs]
   [babashka.impl.classpath :as cp]
   [babashka.impl.common :refer [bb-edn ctx]]
   [babashka.pods.classpath-manifest :as cm]
   [babashka.pods.sci :as pods]
   [clojure.edn :as edn]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [sci.core :as sci]))

(defn load-pods-metadata [pods-map opts]
  (reduce-kv
    (fn [pod-namespaces pod-spec coord]
      (merge pod-namespaces
             (condp #(contains? %2 %1) coord
               :version
               (pods/load-pod-metadata pod-spec
                                       (merge opts {:cache true}
                                              (select-keys coord [:version :cache])))

               :path
               (pods/load-pod-metadata (-> @bb-edn :file io/file)
                                       pod-spec
                                       (merge opts {:cache true}
                                              (select-keys coord [:path :cache])))

               (throw (IllegalArgumentException.
                        (str (-> coord keys first)
                             " is not a supported pod coordinate type. "
                             "Use :version for registry-hosted pods or :path "
                             "for pods on your local filesystem."))))))
    {} pods-map))

;;;; Classpath pod manifests (babashka#1291)
;;
;; A library that requires a pod can ship a wrapper with a pod manifest as a
;; classpath resource at
;;   META-INF/babashka/pods/manifests/<fully/qualified/pod-name>/manifest.edn
;; in the pod-registry manifest format, optionally extended with
;;   :pod/namespaces [pod.some.namespace ..]
;; which lists the namespaces the pod provides. This allows requiring pod
;; namespaces from code in dependencies without the consumer declaring :pods.
;;
;; Scanning happens at most once per distinct classpath and only when a
;; namespace cannot be resolved any other way, so there is no startup cost.

(defn- strip-manifest-path
  "Strips the well-known manifest prefix and trailing /manifest.edn from a
  (slash-separated) resource path, returning the fully qualified pod name."
  [path]
  (some-> path
          (as-> p
            (if (str/starts-with? p cm/manifest-resource-path-prefix)
              (subs p (count cm/manifest-resource-path-prefix))
              p))
          (str/replace #"/manifest\.edn$" "")
          (not-empty)))

(defn- manifest-urls-from-loader*
  "Scans the URLs of the dynamic classpath loader for pod manifest resources.
  Only inspects directory entries and .jar files with java.nio/java.util.zip,
  to avoid URLConnection differences in the native image."
  [loader]
  (let [prefix cm/manifest-resource-path-prefix
        suffix "/manifest.edn"]
    (mapcat
      (fn [^java.net.URL url]
        (when (and url (= "file" (.getProtocol url)))
          (let [f (fs/file (.toURI url))]
            (cond
              (and (fs/directory? f) (fs/readable? f))
              (keep (fn [p]
                      (let [pod-name (some-> f (fs/relativize p)
                                             str
                                             (str/replace fs/file-separator "/")
                                             (strip-manifest-path))]
                        (when pod-name
                          (some-> p fs/file (.toURI) (.toURL)))))
                    (fs/glob f (str prefix "**" suffix)))

              (= "jar" (some-> f fs/extension str))
              (try
                (with-open [zis (java.util.zip.ZipInputStream.
                                 (io/input-stream f))]
                  (loop [acc []]
                    (if-let [^java.util.zip.ZipEntry entry (.getNextEntry zis)]
                      (let [^String name (.getName entry)
                            pod-name (when (and (not (.isDirectory entry))
                                                (str/starts-with? name prefix)
                                                (str/ends-with? name suffix))
                                       (strip-manifest-path name))]
                        (recur (if pod-name
                                 (conj acc (java.net.URL.
                                            (str "jar:file:" (.getAbsolutePath f)
                                                 "!/" name)))
                                 acc)))
                      acc)))
                (catch Exception _ nil))

              :else nil))))
      (some-> loader ^java.net.URLClassLoader .getURLs))))

(def ^:private manifest-scan-cache
  "Cached result of manifest-urls-from-loader*, keyed by the java.class.path
  property (which babashka.impl.classpath/add-classpath keeps up to date), so
  repeated namespace misses do not rescan the classpath."
  (atom nil))

(defn- manifest-urls-from-loader
  [loader]
  (let [cp-str (cp/get-classpath)
        cached @manifest-scan-cache]
    (if (and cached (= cp-str (first cached)))
      (second cached)
      (let [urls (manifest-urls-from-loader* loader)]
        (reset! manifest-scan-cache [cp-str urls])
        urls))))

(defn find-classpath-manifests
  "Returns a seq of [pod-name-string manifest-url] pairs for every pod
  manifest found on the (dynamic) classpath."
  ([] (find-classpath-manifests @cp/the-url-loader))
  ([loader]
   (keep (fn [^java.net.URL url]
           (try
             (let [m (edn/read-string (slurp url))
                   pod-name (some-> m :pod/name str)]
               (when pod-name [pod-name url]))
             (catch Exception _ nil)))
         (manifest-urls-from-loader loader))))

(defn find-classpath-manifest
  "Returns the pod manifest for the pod with fully qualified name `pod-qsym`
  (a symbol like io.github.babashka/fswatcher) that is available on the
  classpath, or nil. Scans babashka's dynamic classpath (deps.edn/bb.edn
  deps, BABASHKA_CLASSPATH, --classpath) and falls back to io/resource for
  plain-JVM hosts."
  [pod-qsym]
  (or (some (fn [[pod-name url]]
              (when (= (str pod-qsym) pod-name)
                (try (edn/read-string (slurp url))
                     (catch Exception _ nil))))
            (find-classpath-manifests))
      (cm/find-manifest pod-qsym)))

(defn find-classpath-manifest-for-namespace
  "Finds the classpath pod manifest that declares namespace `namespace` (a
  symbol) in its :pod/namespaces. Returns [pod-name-string manifest] or nil.
  Only called when a namespace could not be resolved any other way, so the
  classpath scan cost is only paid on a namespace miss, never on startup."
  [namespace]
  (some (fn [[pod-name url]]
          (try
            (let [manifest (edn/read-string (slurp url))]
              (when (some #(= (str namespace) (str %)) (:pod/namespaces manifest))
                [pod-name manifest]))
            (catch Exception _ nil)))
        (find-classpath-manifests)))

(defn load-classpath-pods-metadata
  "Pre-caches pod metadata for every pod whose wrapper manifest is found on
  the classpath. Returns a map in the same shape as load-pods-metadata, for
  merging into the pod-namespaces lookup. Used by bb prepare."
  [opts]
  (reduce (fn [acc [pod-name url]]
            (let [qsym (some-> pod-name symbol)
                  manifest (try (edn/read-string (slurp url))
                                (catch Exception _ nil))]
              (if-not (and qsym manifest)
                acc
                (try
                  (merge acc
                         (pods/load-pod-metadata (some-> @bb-edn :file io/file)
                                                 qsym
                                                 (merge opts
                                                        {:cache true
                                                         :version (:pod/version manifest)
                                                         :manifest manifest})))
                  (catch Exception e
                    (binding [*out* *err*]
                      (println (format "Warning: could not preload pod %s from classpath manifest: %s"
                                       pod-name (ex-message e))))
                    acc)))))
          {}
          (find-classpath-manifests)))

(defn load-pod
  "Like babashka.pods/load-pod, but when a qualified pod symbol is given
  without :version or :path, a pod manifest shipped on the classpath by a
  wrapper library is discovered and passed along (babashka#1291). The scan
  uses babashka's own dynamic classpath loader, so it works regardless of how
  io/resource is bound in the host."
  ([pod-spec] (load-pod pod-spec nil nil))
  ([pod-spec version-or-opts]
   (if (string? version-or-opts)
     (load-pod pod-spec version-or-opts nil)
     (load-pod pod-spec nil version-or-opts)))
  ([pod-spec version opts]
   (let [opts (if (string? version)
                (assoc (or opts {}) :version version)
                (or opts {}))
         opts (cond-> opts
                (and (qualified-symbol? pod-spec)
                     (not (:version opts))
                     (not (:path opts))
                     (not (:manifest opts)))
                (assoc :manifest (find-classpath-manifest pod-spec)))]
     (pods/load-pod (ctx) pod-spec opts))))

(def podns (sci/create-ns 'babashka.pods nil))

(def pods-namespace
  {'load-pod (sci/copy-var load-pod podns)
   'invoke (sci/copy-var pods/invoke podns)
   'unload-pod (sci/copy-var pods/unload-pod podns)
   'add-transit-read-handler! (sci/copy-var pods/add-transit-read-handler! podns)
   'add-transit-write-handler! (sci/copy-var pods/add-transit-write-handler! podns)
   'set-default-transit-write-handler! (sci/copy-var pods/set-default-transit-write-handler! podns)})
