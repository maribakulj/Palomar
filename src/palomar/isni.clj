(ns palomar.isni
  "The IRI of the identity an ISNI names.

   It is made of an ISNI only: fifteen digits and the check character they give
   (ISO 7064 MOD 11-2), which `agent-equivalence/identifier-key` reads. Another
   scheme's identifier (`IdKantar 506205`), a wrong check character and a number
   of zeros name no identity, and no IRI is made of them: two agents that share
   a placeholder are not one."
  (:require [clojure.string :as str]
            [palomar.agent-equivalence :as eq]
            [palomar.model :as model]))

(def base "https://isni.org/isni/")

(defn iri
  "The ISNI URI of the value `v` of an identifier subfield, or nil when it is no
   valid ISNI."
  [v]
  (when-let [k (eq/identifier-key v)]
    (when-let [[_ n] (re-matches #"isni:(.{16})" k)]
      (when-not (re-matches #"0{15}." n) (str base n)))))

(defn unread
  "The warning that the identifier `v` a source gives the person it names first
   is no ISNI: no identity is made of it, and the value stays one of the
   agent's identifiers, as written."
  [record-id source-field v]
  (model/diagnostic {:severity :warning :code :identity/no-isni :subject record-id
                     :message  (str (name source-field) " " (pr-str (str/trim (str v)))
                                    " is no valid ISNI: the person is not identified by it")
                     :detail   {:source-field source-field :value v}}))
