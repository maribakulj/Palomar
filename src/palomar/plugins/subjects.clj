(ns palomar.plugins.subjects
  "The subjects a MARC-family record states, lifted to the canonical floor
   (ADR 0075).

   A subject is an indexing assertion: the record says what the resource is
   about, or what form it has, in a vocabulary. Each subject field of the
   source (`fields`) becomes one canonical fragment, referenced from the
   record by `:canon/subject`, that carries the heading and its coords:

     record —:canon/subject→ frag
     frag —:canon/subject→ \"France -- History -- 1789-1799.\"
     frag —:canon/subject-kind→ :topic
     frag —:canon/subject-relation→ :about
     frag —:canon/subject-scheme→ \"lcsh\"
     frag —:canon/subject-id→ \"http://id.loc.gov/authorities/subjects/sh85051403\"
     frag —:canon/subject-subdivision→ {:order 1 :kind :topic :text \"History\"}
     frag —:canon/subject-subdivision→ {:order 2 :kind :period :text \"1789-1799.\"}

   The heading is the field's main part (its subfields before the first
   subdivision, joined) and then each subdivision, joined by ` -- `. Every
   claim is asserted and evidenced by the field it was read in. A subject
   field is never an agent occurrence of the record (`palomar.mentions` reads
   no subject field)."
  (:require [clojure.string :as str]
            [palomar.model :as model]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]))

(def ^:private marc21-schemes
  "MARC21 second indicator -> the Subject Heading and Term Source Code it
   names; 7 is `$2`, 4 and blank name none."
  {"0" "lcsh" "1" "lcshac" "2" "mesh" "3" "nal" "5" "cash" "6" "rvm"})

(def ^:private marc21-653-kinds
  "MARC21 653 (an uncontrolled index term): the second indicator says what
   the term names."
  {"0" :topic "1" :person "2" :corporate "3" :meeting "4" :period "5" :place "6" :genre})

(def fields
  "Format -> subject tag -> how to read the field: `:kind` (a keyword, or a
   function of the field's locator), `:relation`, the subdivision codes and
   their kinds, the codes that are not part of the heading, the scheme (a
   function of the locator and its first `$2`), the id code, the source code,
   and the separator of the main part's subfields."
  (let [marc21-scheme (fn [{:keys [ind2]} s2] (if (= "7" ind2) s2 (marc21-schemes ind2)))
        marc21 {:subdivisions {"v" :form "x" :topic "y" :period "z" :place}
                :control      #{"0" "1" "2" "3" "4" "5" "6" "8" "e"}
                :scheme       marc21-scheme
                :id           "0"
                :source       "5"
                :join         " "}
        unimarc {:subdivisions {"j" :form "x" :topic "y" :place "z" :period}
                 :control      #{"2" "3" "5" "6" "7" "8" "9" "4"}
                 :scheme       (fn [_ s2] s2)
                 :id           "3"
                 :join         ", "}]
    {:marc21
     (into {}
           (map (fn [[tag m]] [tag (merge marc21 {:relation :about} m)]))
           {"600" {:kind (fn [{:keys [ind1]}] (if (= "3" ind1) :family :person))}
            "610" {:kind :corporate}
            "611" {:kind :meeting}
            "630" {:kind :work}
            "647" {:kind :event}
            "648" {:kind :period}
            "650" {:kind :topic}
            "651" {:kind :place}
            "653" {:kind (fn [{:keys [ind2]}] (get marc21-653-kinds ind2 :topic))
                   :scheme (constantly nil)}
            "655" {:kind :genre :relation :form}})
     :unimarc
     (into {}
           (map (fn [[tag m]] [tag (merge unimarc {:relation :about} m)]))
           {"600" {:kind :person}
            "601" {:kind (fn [{:keys [ind1]}] (if (= "1" ind1) :meeting :corporate))}
            "602" {:kind :family}
            "604" {:kind :work}
            "605" {:kind :work}
            "606" {:kind :topic}
            "607" {:kind :place}
            "608" {:kind :genre :relation :form}
            "610" {:kind :topic :scheme (constantly nil)}})}))

(defn- text [s] (some-> s str/trim not-empty))

(defn read-field
  "The subject the field at `locator` states, read by `spec` (an entry of
   `fields`): `{:heading :kind :relation :scheme :id :source :subdivisions}`,
   or nil when it names nothing."
  [spec {:keys [subfields] :as locator}]
  (let [{:keys [subdivisions control scheme id source join relation kind]} spec
        sfs   (keep (fn [[c v]] (when-let [t (text v)] [c t])) subfields)
        [main rest] (split-with (fn [[c _]] (not (contains? subdivisions c))) sfs)
        main  (keep (fn [[c v]] (when-not (contains? control c) v)) main)
        subs  (map-indexed (fn [i [c v]] {:order (inc i) :kind (subdivisions c) :text v})
                           (filter (fn [[c _]] (contains? subdivisions c)) rest))
        first-of (fn [code] (some (fn [[c v]] (when (= code c) v)) sfs))]
    (when (seq main)
      {:heading      (str/join " -- " (cons (str/join join main) (map :text subs)))
       :kind         (if (keyword? kind) kind (kind locator))
       :relation     relation
       :scheme       (scheme locator (first-of "2"))
       :id           (when id (first-of id))
       :source       (when source (first-of source))
       :subdivisions subs})))

(defn- runner
  "One canonical subject fragment per subject field of `record`, for
   source format `fmt`."
  [fmt record]
  (let [specs (get fields fmt)
        rid   (:id record)]
    (vec
     (apply concat
            (map-indexed
             (fn [n {fid :id loc :locator}]
               (when-let [{:keys [heading kind relation scheme id source subdivisions]} (read-field (get specs (:tag loc)) loc)]
                 (let [sid (model/mint-fragment-id rid [:canon/subject n])
                       ev  [{:fragment fid :selector {:type :xpath :value (str "*[local-name()='datafield'][@tag='" (:tag loc) "'][" (inc (:occurrence loc)) "]")}}]
                       claim (fn [s p v] {:kind  :assertion
                                          :value (model/assertion {:subject s :predicate p :value v :status :asserted
                                                                   :provenance (model/provenance {:pass :normalize :rule :rule.subjects/attested
                                                                                                  :evidence ev})})})]
                   (concat
                    [{:kind :fragment :value (model/fragment {:id sid :source [:normalize :canon/subject n]})}
                     (claim rid :canon/subject (model/reference sid))
                     (claim sid :canon/subject heading)
                     (claim sid :canon/subject-kind kind)
                     (claim sid :canon/subject-relation relation)]
                    (when scheme [(claim sid :canon/subject-scheme scheme)])
                    (when id [(claim sid :canon/subject-id id)])
                    (when source [(claim sid :canon/subject-source source)])
                    (for [s subdivisions] (claim sid :canon/subject-subdivision (model/structured s)))))))
             (filter #(contains? specs (get-in % [:locator :tag])) (:fragments record)))))))

(defn rule
  "The compiled `:normalize` rule that lifts the subject fields of a record
   of format `fmt` (`:marc21`, `:unimarc`) to the floor."
  [fmt]
  (rules/compiled-rule {:id :rule.subjects/attested :phase :normalize :runner (partial runner fmt)}))

(def ^:private rules-by-format
  (into {} (map (fn [fmt] [fmt (rule fmt)])) (keys fields)))

(defn add-subjects
  "`record`, normalised, with the subjects of its format `fmt` on the floor
   (see the ns doc)."
  [fmt record]
  (:record (runtime/run-phase record [(rules-by-format fmt)] :normalize)))

(def ^:private subfield-codes
  (map str (concat "abcdefghijklmnopqrstuvwxyz" "0123456789")))

(defn- native [fmt tag code] (keyword (name fmt) (str "f" tag "_" code)))

(def heading-natives
  "The native subfields a subject heading joins (`:marc21/f650_a`,
   `:unimarc/f606_x`…): each value is written as a part of the heading."
  (set (for [[fmt specs] fields
             [tag {:keys [control]}] specs
             code subfield-codes
             :when (not (contains? control code))]
         (native fmt tag code))))

(def native-targets
  "Native subject subfield -> the canonical fields the subject step lifts it
   to: a heading part to `:canon/subject`, the scheme code (`$2`) to
   `:canon/subject-scheme`, the id to `:canon/subject-id`, the source to
   `:canon/subject-source`."
  (merge (into {} (map (fn [p] [p #{:canon/subject}])) heading-natives)
         (into {} (for [[fmt specs] fields
                        [tag {:keys [id source]}] specs
                        [code target] (cond-> {"2" :canon/subject-scheme}
                                        id     (assoc id :canon/subject-id)
                                        source (assoc source :canon/subject-source))]
                    [(native fmt tag code) #{target}]))))
