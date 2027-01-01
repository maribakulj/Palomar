(ns palomar.text
  "Shared string operations whose result never depends on the machine.

   `lower`, `upper` and `fmt` work in the root locale: `clojure.string`'s case
   functions and `format` read the JVM's default one, under which a code or a
   term is not recognised (Turkish folds `I` to a dotless `ı`) or a date is
   written in other digits (Arabic). `palomar.locale-test` refuses the others
   under `src/`.

   `norm` is the normalisation of identity keys and clustering: one source of
   truth, so that the WEMI-derivation and projection Work keys and the
   entity-resolution evals agree."
  (:require [clojure.string :as str]))

(defn lower
  "`s` lower-cased in the root locale."
  [s]
  (.toLowerCase (str s) java.util.Locale/ROOT))

(defn upper
  "`s` upper-cased in the root locale."
  [s]
  (.toUpperCase (str s) java.util.Locale/ROOT))

(defn fmt
  "`args` formatted by `pattern` (`java.util.Formatter`) in the root locale:
   ASCII digits and a decimal point."
  [pattern & args]
  (String/format java.util.Locale/ROOT pattern (to-array args)))

(def ^:private marks-dropped
  "The combining marks `norm` drops: those that qualify a letter of the
   Latin, Greek or Cyrillic script, and the vowel points Arabic, Hebrew and
   Syriac leave out of ordinary writing. Any other mark is a letter of its
   word (an Indic, Thai or Khmer vowel sign, a nukta, a virama), and so are
   the Japanese voicing marks, which Unicode gives to no one script."
  #"[\p{M}&&[\p{IsInherited}\p{IsCommon}\p{IsLatin}\p{IsGreek}\p{IsCyrillic}\p{IsArabic}\p{IsHebrew}\p{IsSyriac}]&&[^\u3099\u309A]]+")

(defn norm
  "Normalise `s` for diacritic-, case- and punctuation-insensitive matching:
   lower-case in the root locale (never the JVM's default: a Turkish locale
   would fold `I` to a dotless `ı`), NFKD-decompose, drop the diacritics
   (`marks-dropped`; so a dotted capital `İ`, lower-cased to `i` and a
   combining dot, is a plain `i`), drop what is no letter, mark of a word or
   digit (Unicode-aware, so non-Latin scripts survive), collapse internal
   whitespace, trim. Used for Work/Expression keys (`intermarc.wemi`,
   `lrmoo.project`) and the ER evals, so they stay byte-identical."
  [s]
  (-> (java.text.Normalizer/normalize (lower s) java.text.Normalizer$Form/NFKD)
      (str/replace marks-dropped "")
      (str/replace #"[^\p{L}\p{M}\p{N} ]" " ")
      (str/replace #"\s+" " ")
      str/trim))
