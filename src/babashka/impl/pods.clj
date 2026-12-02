(ns babashka.impl.pods
  {:no-doc true}
  (:refer-clojure :exclude [read])
  (:require
   [babashka.fs :as fs]
   [babashka.impl.classpath :as cp]
   [babashka.impl.common :refer [bb-edn ctx]]
   [babashka.pods.impl.resolver :as resolver]
   [babashka.pods.sci :as pods]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [sci.core :as sci])
  (:import [java.util.zip ZipEntry ZipFile]))

(defn load-pod
  ([pod-spec] (load-pod pod-spec nil))
  ([pod-spec version opts] (load-pod pod-spec (assoc opts :version version)))
  ([pod-spec opts]
   (pods/load-pod (ctx) pod-spec
                  (merge {:resource-fn cp/resource}
                         (if (string? opts) {:version opts} opts)))))

(defn load-pods-metadata [pods-map opts]
  (reduce-kv
    (fn [pod-namespaces pod-spec coord]
      (merge pod-namespaces
             (condp #(contains? %2 %1) coord
               :version
               (pods/load-pod-metadata pod-spec
                                       (merge opts {:cache true
                                                   :resource-fn cp/resource}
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

(defn- manifest-coord [rel-path]
  (let [[ns-part name-part version file-name] (str/split rel-path #"/")]
    (when (= "manifest.edn" file-name)
      [(symbol ns-part name-part) version])))

(defn- classpath-manifest-coords [root]
  (cond
    (fs/directory? root)
    (let [base (fs/path root resolver/manifest-prefix)]
      (when (fs/directory? base)
        (keep #(manifest-coord (str/join "/" (map str (fs/components (fs/relativize base %)))))
              (fs/glob base "*/*/*/manifest.edn"))))
    (and (fs/regular-file? root) (str/ends-with? (str root) ".jar"))
    (with-open [zf (ZipFile. (fs/file root))]
      (let [prefix (str resolver/manifest-prefix "/")]
        (into []
              (keep (fn [^ZipEntry e]
                      (let [n (.getName e)]
                        (when (str/starts-with? n prefix)
                          (manifest-coord (subs n (count prefix)))))))
              (enumeration-seq (.entries zf)))))))

(defn prepare-classpath-pods!
  "Downloads every pod with a manifest under META-INF/babashka/pods/manifests on the classpath."
  []
  (doseq [^java.net.URL url (.getURLs ^java.net.URLClassLoader @cp/the-url-loader)
          [qsym version] (classpath-manifest-coords (fs/path (.toURI url)))]
    (resolver/resolve qsym version false cp/resource)))

(def podns (sci/create-ns 'babashka.pods nil))

(def pods-namespace
  {'load-pod (sci/copy-var load-pod podns)
   'invoke (sci/copy-var pods/invoke podns)
   'unload-pod (sci/copy-var pods/unload-pod podns)
   'add-transit-read-handler! (sci/copy-var pods/add-transit-read-handler! podns)
   'add-transit-write-handler! (sci/copy-var pods/add-transit-write-handler! podns)
   'set-default-transit-write-handler! (sci/copy-var pods/set-default-transit-write-handler! podns)})
