(ns build
  "The installable artefact (remediation 2026-12, C4): a versioned uberjar
   that runs `palomar.cli` with `java -jar`, its SHA-256, and a minimal SBOM
   of the resolved dependencies in CycloneDX JSON.

     clojure -T:build uber                       ; target/palomar-<v>-standalone.jar
     clojure -T:build uber :aliases '[:sandbox]' ; with the sandbox's git overrides

   The version is `PALOMAR_VERSION` (a release tag sets it), else
   `0.1.<commits>-dev`. The jar carries `palomar/build.edn` (`{:version
   :commit :dependencies}`), which a run manifest reads: an uberjar has no
   Clojure CLI basis to name its libraries from (`palomar.manifest`)."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.tools.build.api :as b]))

(def lib 'io.github.maribakulj/palomar)
(def class-dir "target/build/classes")

(defn- version []
  (or (some-> (System/getenv "PALOMAR_VERSION") str/trim (str/replace #"^v" "") not-empty)
      (str "0.1." (b/git-count-revs nil) "-dev")))

(defn- commit []
  (or (some-> (b/git-process {:git-args "rev-parse HEAD"}) str/trim not-empty) "unknown"))

(defn- coordinate
  "What a resolved library is, as `palomar.manifest/dependencies` names it."
  [coord]
  (select-keys coord [:mvn/version :git/sha :git/tag :local/root]))

(defn- purl
  "The package URL of library `lib` at `coord`: Maven for a Maven coordinate,
   GitHub for a git one (`io.github.owner/repo` or its `:git/url`)."
  [lib coord]
  (let [g (namespace lib) n (name lib)]
    (cond
      (:mvn/version coord) (str "pkg:maven/" g "/" n "@" (:mvn/version coord))
      (:git/sha coord)     (let [url  (:git/url coord)
                                 [o r] (if-let [[_ o r] (some->> url (re-find #"github\.com[/:]([^/]+)/([^/.]+)"))]
                                         [o r]
                                         [(str/replace g #"^io\.github\." "") n])]
                             (str "pkg:github/" o "/" r "@" (:git/sha coord)))
      :else                nil)))

(defn sbom
  "A minimal CycloneDX 1.5 SBOM of `libs` (a basis' `:libs`) for Palomar at
   `version`: one library component per resolved library, with its version and
   package URL."
  [libs version]
  {:bomFormat    "CycloneDX"
   :specVersion  "1.5"
   :version      1
   :metadata     {:component {:type    "application"
                              :name    "palomar"
                              :group   (namespace lib)
                              :version version
                              :purl    (str "pkg:github/maribakulj/palomar@" version)}
                  :tools     {:components [{:type "application" :name "tools.build" :group "org.clojure"}]}}
   :components   (vec (for [[l coord] (sort-by (comp str key) libs)
                            :let [p (purl l coord)]]
                        (cond-> {:type    "library"
                                 :group   (namespace l)
                                 :name    (name l)
                                 :version (or (:mvn/version coord) (:git/tag coord) (:git/sha coord) "local")}
                          p (assoc :purl p :bom-ref p))))})

(defn- sha256 [f]
  (let [md (java.security.MessageDigest/getInstance "SHA-256")]
    (with-open [in (java.security.DigestInputStream. (io/input-stream f) md)]
      (let [buf (byte-array 65536)] (while (pos? (.read in buf)))))
    (.formatHex (java.util.HexFormat/of) (.digest md))))

(defn clean [_]
  (b/delete {:path "target/build"})
  (doseq [f (.listFiles (io/file "target"))
          :when (re-matches #"palomar-.*-standalone\.jar(\.sha256)?|palomar-.*\.cdx\.json" (.getName ^java.io.File f))]
    (b/delete {:path (str f)})))

(defn uber
  "Build the uberjar, its `.sha256` (as `sha256sum` writes it) and its SBOM
   (`.cdx.json`) under target/. `:aliases` adds aliases to the basis (the
   sandbox's `:sandbox`)."
  [{:keys [aliases]}]
  (clean nil)
  (let [v       (version)
        basis   (b/create-basis {:project "deps.edn" :aliases (vec aliases)})
        jar     (format "target/palomar-%s-standalone.jar" v)
        libs    (:libs basis)
        info    {:version      v
                 :commit       (commit)
                 :dependencies (into (sorted-map) (for [[l c] libs] [l (coordinate c)]))}]
    (b/copy-dir {:src-dirs ["src" "resources"] :target-dir class-dir})
    (io/make-parents (io/file class-dir "palomar" "build.edn"))
    (spit (io/file class-dir "palomar" "build.edn") (pr-str info))
    (b/compile-clj {:basis basis :ns-compile '[palomar.cli] :class-dir class-dir})
    (b/uber {:class-dir class-dir :uber-file jar :basis basis :main 'palomar.cli})
    (spit (str jar ".sha256") (str (sha256 jar) "  " (.getName (io/file jar)) "\n"))
    (spit (format "target/palomar-%s.cdx.json" v)
          (str (json/write-str (sbom libs v) :escape-slash false) "\n"))
    (println (str "built " jar " (" v ", " (count libs) " libraries)"))))
