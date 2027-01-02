(ns palomar.one-verdict-test
  "`audit` and `convert --guard` judge an output alike, for every target: a fault
   put in an output is found by both."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.marc-source :as s]))

(def ^:private source
  (s/unimarc ["2001 " "a" "Un titre"] ["210  " "a" "Paris" "c" "Minuit" "d" "1998"]
             ["700 1" "a" "Hugo" "b" "Victor" "f" "1802-1885" "4" "070"]
             ["702 1" "a" "Dupont" "b" "Jean" "f" "1911-1990" "4" "730"]))

(defn- swapped [a b] (fn [out] (str/replace out (re-pattern (str a "|" b)) {a b b a})))

(def ^:private faults
  "Target -> the faults put in its output."
  {:ntriples   [(swapped "1802" "1911") (swapped "Minuit" "Maxuit")]
   :linked-art [(swapped "Auteur" "Traducteur") (swapped "Minuit" "Maxuit")]
   :dc         [(swapped "1802-1885" "1911-1990") (swapped "dc:creator" "dc:contributor")]
   :mods       [(swapped "1802-1885" "1911-1990") (swapped ">aut<" ">trl<")]
   :marc21     [(swapped "1802-1885" "1911-1990") (swapped ">aut<" ">trl<") (swapped "Minuit" "Maxuit")]})

(deftest both-find-a-fault
  (is (= (set s/targets) (set (keys faults))))
  (doseq [[to fs] faults [i f] (map-indexed vector fs)
          :let [export convert/export-records]]
    (testing (str to " " i)
      (with-redefs [convert/export-records (fn ([t rs] (update (export t rs) :output f)) ([t rs o] (update (export t rs o) :output f)))]
        (let [r (s/record :unimarc source)]
          (is (not= :faithful (s/verdict to r)))
          (is (not= :faithful (fidelity/verdict (fidelity/audit {:from :unimarc :to to :source source :export {:with-proposals? false}})))))))))

(def ^:private contradictions
  "Target -> a fault its audit finds only by what the source's fields contradict."
  {:ntriples   #(str/replace % "\"1998\"" "\"cop. 1998\"")
   :linked-art #(str/replace % "1998" "cop. 1998")
   :dc         #(str/replace % "</metadata>" "<dc:contributor>s.n.</dc:contributor></metadata>")
   :mods       #(str/replace % #"<dateIssued>1998</dateIssued>" "<copyrightDate>1998</copyrightDate>")
   :marc21     #(str/replace % #"(<controlfield tag=\"008\">.{6})." "$1c")})

(deftest both-say-what-is-misattributed
  (doseq [[to f] contradictions :let [export convert/export-records]]
    (testing to
      (with-redefs [convert/export-records (fn ([t rs] (update (export t rs) :output f)) ([t rs o] (update (export t rs o) :output f)))]
        (let [own (:misattributed (s/audit to (s/record :unimarc source)))]
          (is (seq own))
          (is (= own (:misattributed (fidelity/audit {:from :unimarc :to to :source source :export {:with-proposals? false}})))))))))

(deftest both-pass-a-faithful-one
  (let [r (s/record :unimarc source)]
    (doseq [to s/targets]
      (is (= :faithful (s/verdict to r) (fidelity/verdict (fidelity/audit {:from :unimarc :to to :source source :export {:with-proposals? false}}))) (str to)))))
