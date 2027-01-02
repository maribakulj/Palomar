(ns palomar.plugins.undated-test
  "A transcribed formula for no date (\"s.d.\", \"[n.d.]\", \"(s. d.)\",
   \"o.J.\") bounds no time: no time-span is made of it, in the RDF view or
   in Linked Art (ADR 0150), as a formula for no place names no place
   (ADR 0114). A date is still one."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.events :as events]))

(defn- marcxml [c]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">t1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Paris :</subfield><subfield code=\"c\">" c "</subfield></datafield>"
       "</record></collection>"))

(deftest a-formula-for-no-date-is-no-date
  (doseq [f ["s.d." "[n.d.]" "(s. d.)" "[s.d.]" "o.J." "s.a." "[date of publication not identified]" "sans date"
             "undated" "[Undated]" "[date unknown]" "[s.f.]" "[sin fecha]" "[fecha de publicación no identificada]"]]
    (is (events/undated? f) f))
  (doseq [d ["1985" "undated, 1985?" "sf" "[1985?]" "c1985." "sd" "nd" "s.d. [1985]"]]
    (is (not (events/undated? d)) d)))

(deftest no-time-span-is-made-of-it
  (doseq [f ["[n.d.]" "s.d." "(s. d.)" "undated" "[s.f.]"] to [:ntriples :linked-art]]
    (testing [f to]
      (let [src (marcxml f) out (:output (convert/convert {:from :marc21 :to to :source src}))]
        (is (not (str/includes? out "E52_Time-Span")) out)
        (is (not (str/includes? out "TimeSpan")) out)
        (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source src}))))))))

(deftest a-date-is-still-a-time-span
  (is (str/includes? (:output (convert/convert {:from :marc21 :to :linked-art :source (marcxml "1985.")})) "TimeSpan")))
