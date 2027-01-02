(ns palomar.plugins.lrmoo.described
  "The view of a record whose resource is no publication: a performance, or a
   made thing (`content/described-class`).

     E7 Activity           -R33-> \"Coriolan : drame\"
     E22 Human-Made Object -R33-> \"[Couronne : accessoire de costume]\"

   Neither is a Manifestation, which is a product of publication, nor embodies an
   Expression: LRMoo's F3 and F2 would say that the thing exists to carry a
   content. The record seldom says which Work a performance performed, and the
   F31 Performance LRMoo has for one that does adds nothing the activity does not
   say. The node has the title, the identifiers and the notes of the record, the
   statements of its description (`palomar.plugins.lrmoo.description`) and its
   agents (`palomar.plugins.contributions`)."
  (:require [palomar.model :as model]
            [palomar.plugins.content :as content]
            [palomar.plugins.statements :as statements]))

(defn productions
  "The productions of rule `rule` that state the node of `record` and its title, in
   brackets when the cataloguer made it; nil for a record of a publication."
  [record rule]
  (when-let [cls (content/described-class record)]
    (let [rid   (:id record)
          prov  (model/provenance {:pass :infer :rule rule :derivation [rid]})
          k     [(str rid)]
          id    (model/mint-entity-id cls k)
          title (some #(when (and (= :canon/title (:predicate %)) (string? (:value %)) (model/in-force? %)) (:value %)) (:assertions record))
          made? (some statements/supplied? (statements/of-area record :title))]
      (cond-> [{:kind :entity :value (model/entity {:id id :kind cls :key k :provenance prov})}]
        title (conj {:kind :assertion
                     :value (model/assertion {:subject id :predicate :lrmoo/R33_has_string :value (cond-> title made? statements/bracketed)
                                              :status :asserted :provenance prov})})))))
