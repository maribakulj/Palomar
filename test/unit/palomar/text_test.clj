(ns palomar.text-test
  "`text/norm`, the matching form of a string: it drops the marks a script
   writes at will, and keeps those that are letters of the word (ADR 0212)."
  (:require [clojure.test :refer [are deftest is testing]]
            [palomar.text :as text]))

(deftest a-mark-that-carries-the-word-is-kept
  (testing "two words that differ by a vowel sign, a voicing mark or a nukta stay two"
    (are [a b] (not= (text/norm a) (text/norm b))
      "किरण" "करुण"                              ; Devanagari vowel signs
      "ハハ" "パパ"                                ; Japanese voicing: mother, papa
      "かとう" "がとう"
      "கலை" "காலை"                               ; Tamil
      "মা" "মি"                                   ; Bengali
      "มา" "มี"                                    ; Thai
      "ខ្មែរ" "ខ្មារ"))                             ; Khmer
  (testing "one word has one form, composed or not, full width or half width"
    (is (= (text/norm "が") (text/norm "か\u3099")))
    (is (= (text/norm "パパ") (text/norm "ﾊﾟﾊﾟ")))
    (is (= (text/norm "क़") (text/norm "क\u093c")))))

(deftest a-diacritic-written-at-will-is-dropped-as-before
  (are [in out] (= out (text/norm in))
    "Éàç, Dvořák"  "eac dvorak"
    "Nguyễn"       "nguyen"
    "Ἀθῆναι"       "αθηναι"
    "Йогурт Ёлка"  "иогурт елка"
    "İstanbul"     "istanbul"
    "ʿAbd al-Raḥmān" "ʿabd al rahman"
    ;; Arabic and Hebrew vowel points are left out of ordinary writing
    "مُحَمَّد"        "محمد"
    "שָׁלוֹם"        "שלום"))
