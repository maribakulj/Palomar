(ns palomar.stated-numbers-test
  "The numbers a record states for its agents decide a reconciliation
   before their names do (ADR 0210)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.agent-cluster :as ac]
            [palomar.agent-equivalence :as eq]
            [palomar.api :as api]
            [palomar.mentions :as mentions]))

(defn- field [[tag & sfs]]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(defn- bib
  "INTERMARC records, one per field of an agent."
  [& fields]
  (:records
   (api/pivot :intermarc {}
              (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">"
                   (apply str (map-indexed
                               (fn [i f]
                                 (str "<mxc:record format=\"INTERMARC\" type=\"Bibliographic\" id=\"ark:/12148/cb3000000" i "x\">"
                                      "<mxc:leader>     cam  22     n  450 </mxc:leader>"
                                      "<mxc:controlfield tag=\"001\">FRBNF3000000" i "0000000</mxc:controlfield>"
                                      (field f) (field ["245" "a" (str "Titre " i)]) "</mxc:record>"))
                               fields))
                   "</mxc:collection>"))))

(defn- entry [n label & {:as more}] (merge {:id (eq/bnf-ark n) :label label :variants [] :entity-type "person"} more))

(def ^:private brassens "11895032")
(def ^:private other "12345678")

(defn- decided [records pool & [opts]] (:decisions (api/reconcile records pool (merge {:engine :probabilistic} opts))))

(deftest two-numbers-of-one-source-are-never-one-person
  (let [pool [(entry brassens "Dupont, Jean")]
        recs (bib ["100" "3" other "a" "Dupont" "m" "Jean"] ["100" "a" "Dupont" "m" "Jean"])]
    (testing "a homonym the BnF gives another record is rejected, the same name without a number is proposed"
      (is (= [[:rejected 0 1] [:propose 1 0]]
             (map (juxt :decision (comp count :proposals) :rejected) (decided recs pool)))))
    (testing "explain says so"
      (let [x (api/reconcile-explain recs pool (:mention (first (decided recs pool))))]
        (is (= :another-authority-number (:reason (first (:candidates x)))))
        (is (str/includes? (api/format-explanation x) "BnF"))))
    (testing "nor does the historical engine propose it, unless a record gives the name no number"
      (is (empty? (:decisions (api/reconcile (take 1 recs) pool {:engine :historical}))))
      (is (= 1 (count (:decisions (api/reconcile recs pool {:engine :historical}))))))
    (testing "nor are they one cluster, even through the mention that could be either"
      (let [cs (:clusters (api/reconcile-clusters recs pool))]
        (is (= 2 (count cs)))))))

(deftest one-number-is-one-person-whatever-the-name
  (let [pool [(entry brassens "Molière" :dates nil) (entry other "Molière")]
        recs (bib ["100" "3" brassens "a" "Poquelin" "m" "Jean-Baptiste"])
        d    (first (decided recs pool))
        p    (first (:proposals d))]
    (is (= :propose (:decision d)))
    (is (= [(eq/bnf-ark brassens) :stated] ((juxt :authority-id :basis) p)))
    (is (not-any? #(= (eq/bnf-ark other) (:authority-id %)) (:proposals d)))
    (is (str/includes? (api/format-reconciliation (api/reconcile recs pool {:engine :probabilistic})) "stated number"))
    (is (str/includes? (:why (api/reconcile-explain recs pool (:mention d))) "states this authority's number"))
    (let [c (first (:clusters (api/reconcile-clusters recs pool)))]
      (is (= [(eq/bnf-ark brassens) [:stated]] [(:authority c) (map :basis (:links c))])))))

(deftest a-stated-number-that-is-contradicted-is-for-review
  (testing "by the life dates"
    (let [d (first (decided (bib ["100" "3" brassens "a" "Dupont" "m" "Jean" "d" "1950-...."])
                            [(entry brassens "Dupont, Jean" :dates {:birth {:text "1802" :from 1802 :to 1802}})]))]
      (is (= [:review :stated-number-contradicted] [(:decision d) (:review-reason (first (:proposals d)))]))
      (is (= :incompatible-dates (:contradicted-by (first (:proposals d)))))))
  (testing "by another source's number"
    (let [recs (bib ["100" "3" brassens "1" "ISNI0000000121400562" "a" "Dupont" "m" "Jean"])
          pool [(entry brassens "Dupont, Jean" :isni ["0000000418677351"])]
          d    (first (decided recs pool))]
      (is (= [:review :stated-number-contradicted] [(:decision d) (:review-reason (first (:proposals d)))]))
      (is (string? (api/format-explanation (api/reconcile-explain recs pool (:mention d))))))))

(deftest an-isni-is-read-as-a-number-of-its-own-source
  (let [recs (bib ["100" "1" "ISNI0000000121400562" "a" "Dupont" "m" "Jean"])]
    (is (= :propose (:decision (first (decided recs [(entry brassens "Tout autre" :isni ["0000000121400562"])])))))
    (is (= :rejected (:decision (first (decided recs [(entry brassens "Dupont, Jean" :isni ["0000000418677351"])])))))
    (is (= :propose (:decision (first (decided recs [(entry brassens "Dupont, Jean")]))))
        "a source that numbers one alone says nothing")))

(deftest several-entries-of-one-number-are-for-review
  (let [d (first (decided (bib ["100" "1" "ISNI0000000121400562" "a" "Dupont" "m" "Jean"])
                          [(entry brassens "Dupont, Jean" :isni ["0000000121400562"])
                           (entry other "Dupond, J." :isni ["0000000121400562"])]))]
    (is (= [:competing :competing] (map :review-reason (:proposals d))))))

(deftest the-mentions-of-one-number-are-one-cluster-without-an-entry
  (let [recs (bib ["100" "3" other "a" "Poquelin" "m" "Jean-Baptiste"] ["700" "3" other "a" "Molière"]
                  ["100" "3" "11111111" "a" "Molière"])
        cs   (:clusters (api/reconcile-clusters recs [(entry brassens "Hugo, Victor")]))]
    (is (= [1 2] (sort (map (comp count :members) cs))))
    (is (= #{(eq/bnf-ark other) (eq/bnf-ark "11111111")} (set (map :authority (mapcat :links cs)))))
    (is (string? (api/format-clusters (api/reconcile-clusters recs [(entry brassens "Hugo, Victor")]))))))

(deftest a-dollar-3-is-the-number-of-the-source-that-made-the-record
  (let [one #(first (mentions/batch [%]))]
    (is (= (eq/bnf-ark brassens) (:authority-record (one (first (bib ["100" "3" brassens "a" "Dupont"]))))))
    (testing "a UNIMARC record that is not the BnF's: whose number its $3 is, it does not say"
      (let [r (first (:records (api/pivot :unimarc {} (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" type=\"Bibliographic\" id=\"X1\"><leader>     cam0 22     n  450 </leader>"
                                                           "<controlfield tag=\"001\">X1</controlfield>"
                                                           "<datafield tag=\"200\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">T</subfield></datafield>"
                                                           "<datafield tag=\"700\" ind1=\" \" ind2=\"1\"><subfield code=\"3\">" brassens
                                                           "</subfield><subfield code=\"a\">Dupont</subfield></datafield></record>"))))]
        (is (= "Dupont" (:name (one r))))
        (is (nil? (:authority-record (one r))))))))

(deftest a-cluster-never-holds-two-numbers-of-one-source
  (let [res (ac/cluster {:items {"a" {:numbers {"bnf" #{"1"}}} "b" {:numbers {"bnf" #{"2"}}} "x" {}}
                         :links [{:a "a" :b "x" :basis :propose :weight 9.0} {:a "b" :b "x" :basis :propose :weight 8.0}]})]
    (is (= [:distinct-authority-numbers] (map (comp :reason :violation) (:refused res))))
    (is (= 2 (count (:clusters res))))))
