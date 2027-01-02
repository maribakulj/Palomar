(ns palomar.plugins.links
  "The addresses a bibliographic record gives for its resource: the 856 of a MARC
   format, the `url` of MODS.

   Such a field does not say whether what is found there is the resource (an
   online journal), a digital copy of it (a print of Gallica) or the site that
   offers it. What is written of an address says no more: a relation in Dublin
   Core, a text about the resource in RDF."
  (:require [palomar.model :as model]))

(defn address?
  "Whether `v` is an address on the web."
  [v]
  (boolean (and (string? v) (re-find #"(?i)^(?:https?|ftp)://\S+$" v))))

(defn- bibliographic? [record]
  (some #(when (keyword? (:predicate %)) (#{"intermarc" "unimarc" "marc21" "mods"} (namespace (:predicate %)))) (:assertions record)))

(defn addresses
  "The assertions of `record` that give an address of its resource."
  [record]
  (when (bibliographic? record)
    (filter #(and (= :canon/digital-object (:predicate %)) (= (:id record) (:subject %)) (model/in-force? %) (address? (:value %))) (:assertions record))))
