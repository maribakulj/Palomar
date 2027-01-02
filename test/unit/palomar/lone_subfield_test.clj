(ns palomar.lone-subfield-test
  "No subfield is read and then forgotten: each one a mapping names, alone in a
   field of its own, is in the output or is declared lost, in every target."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.marc-source :as s]
            [palomar.plugins.export-coverage :as coverage]))

(def ^:private title {:marc21 ["24510" "a" "Base title"] :unimarc ["200  " "a" "Base title"] :intermarc ["245  " "a" "Base title"]})

(defn- value
  "A value that is of no other field; one of no code where a code is wanted."
  [tag] (case tag ("041" "101") "xx" "102" "99" "Zqx 1"))

(defn- alone [fmt tag code] (s/record fmt ((s/source fmt) (title fmt) [(str tag "  ") code (value tag)])))

(def ^:private subfields
  (sort (for [p (keys coverage/native-targets)
              :let [[_ tag code] (re-matches #"f(\d{3})_(.)" (name p))] :when tag]
          [(keyword (namespace p)) tag code])))

(defn- unaccounted
  "What the audit of `r` in `to` has no account of, of any layer."
  [to r]
  (let [a (s/audit to r)]
    (concat (:unaccounted a) (:unaccounted (:roles a)) (:unaccounted (:relations a)) (:undeclared a))))

(deftest every-subfield-read-is-written-or-declared-lost
  (is (< 1000 (count subfields)))
  (is (= {} (into {} (for [[to fs] (group-by first (apply concat (pmap (fn [[fmt tag code :as f]]
                                                                         (let [r (alone fmt tag code)]
                                                                           (for [to s/targets :when (seq (unaccounted to r))] [to f])))
                                                                       subfields)))]
                       [to (map second fs)])))))

(defn- told?
  "Whether the text `v` of native field `p` is in the output of `r` in `to`, or is
   declared lost, by its text or by its field."
  [to r p v]
  (boolean (or (str/includes? (s/output to r) v) (some #(or (= p %) (str/includes? (str %) v)) (s/lost to r)))))

(deftest those-once-forgotten-are-told
  (testing "by the text itself, and not by the audit alone"
    (doseq [[fmt field v] [[:intermarc ["309  " "v" "IFF17 EDELINCK (Jean), 50"] "IFF17 EDELINCK (Jean), 50"]
                           [:intermarc ["321  " "u" "Zqx"] "Zqx"] [:intermarc ["321  " "v" "Zqx"] "Zqx"] [:intermarc ["321  " "x" "Zqx"] "Zqx"]
                           [:intermarc ["100  " "e" "Zqx"] "Zqx"] [:intermarc ["265  " "c" "Zqx"] "Zqx"]
                           [:unimarc ["321  " "c" "Zqx"] "Zqx"]
                           [:unimarc ["610  " "x" "Zqx"] "Zqx"] [:unimarc ["610  " "j" "Zqx"] "Zqx"]
                           [:marc21 ["653  " "v" "Zqx"] "Zqx"] [:marc21 ["653  " "y" "Zqx"] "Zqx"] [:marc21 ["653  " "z" "Zqx"] "Zqx"]
                           [:marc21 ["650 0" "x" "Zqx"] "Zqx"]]
            :let [r (s/record fmt ((s/source fmt) (title fmt) field))]
            to s/targets]
      (is (told? to r (keyword (name fmt) (str "f" (subs (first field) 0 3) "_" (second field))) v) (str fmt field " " to)))))

;; --- a value that another field has too ------------------------------------------

(def ^:private lettered
  "The `subfields` that may hold any text."
  (remove (fn [[_ tag _]] (#{"041" "101" "102"} tag)) subfields))

(defn- native [fmt tag code] (keyword (name fmt) (str "f" tag "_" code)))

(deftest a-value-of-another-field-is-not-this-one-s
  (testing "a subfield a target does not write and declares lost is declared lost too when its text is the title's"
    (is (= [] (vec (apply concat
                          (pmap (fn [[fmt tag code :as f]]
                                  (let [with (fn [v] (s/record fmt ((s/source fmt) (title fmt) [(str tag "  ") code v])))
                                        own  (with (value tag)) echo (with "Base title") p (native fmt tag code)]
                                    (for [to s/targets :when (and (contains? (s/lost to own) p) (not (str/includes? (s/output to own) (value tag))) (not (contains? (s/lost to echo) p)))] [to f])))
                                lettered)))))))

(deftest the-audit-sees-a-value-only-another-field-wrote
  (doseq [[fmt field p] [[:unimarc ["606  " "a" "Aides" "5" "Base title"] :unimarc/f606_5]
                         [:unimarc ["225  " "a" "Aides" "z" "Base title"] :unimarc/f225_z]
                         [:intermarc ["100  " "a" "Hugo" "r" "Base title"] :intermarc/f100_r]]
          :let [r       (s/record fmt ((s/source fmt) (title fmt) field))
                export  convert/export-records
                silent  (fn [& args] (update (apply export args) :loss (partial remove #(= p (:loss/source-field (:detail %))))))]
          to [:dc :mods :linked-art :ntriples]]
    (testing (str field " " to)
      (is (contains? (s/lost to r) p))
      (is (= :faithful (s/verdict to r)))
      (is (not= :faithful (with-redefs [convert/export-records silent] (s/verdict to r)))))))

(deftest a-subfield-of-a-code-of-two-letters-is-told
  (testing "as any the source misspells: written, or declared lost by its own code"
    (is (= [] (vec (for [[fmt tags] {:intermarc ["100" "245" "260" "300" "606" "615" "619" "676" "700" "999"]
                                     :unimarc   ["200" "210" "215" "300" "606" "615" "700" "999"]
                                     :marc21    ["100" "245" "260" "500" "650" "653" "999"]}
                         tag tags code ["yy" "ab" "aa"]
                         :let [r (s/record fmt ((s/source fmt) (title fmt) [(str tag "  ") "a" "Zorg" code "Qwert"]))]
                         to s/targets
                         :when (not (and (told? to r (native fmt tag code) "Qwert") (= :faithful (s/verdict to r))))]
                     [fmt tag code to]))))))

(deftest an-invalid-language-code-is-declared
  (let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["0411 " "a" "eng" "h" "en"]))]
    (doseq [to s/targets]
      (testing (str to)
        (is (or (= :marc21 to) (some (s/lost to r) ["en" :marc21/f041_h])))
        (is (= :faithful (s/verdict to r)))))))

(deftest an-agent-is-of-its-own-field
  (testing "a field with no name is no agent, and lends nothing to the next"
    (let [r (s/record :intermarc (s/intermarc ["245  " "a" "T"] ["100  " "m" "Gustave"] ["100  " "a" "Hugo" "m" "Victor"]))]
      (is (= ["Hugo, Victor"] (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (:value %)) (:assertions r))))
      (doseq [to s/targets] (is (= :faithful (s/verdict to r)) (str to))))))
