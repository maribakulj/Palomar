(ns palomar.plugins.relators
  "The responsibility a MARC-family source attests for each agent occurrence,
   kept on the canonical floor (ADR 0071).

   A mapping gives each agent occurrence a `:canon/role` by its field (1XX
   `:creator`, 7XX `:contributor`): what the record's structure says. What
   the source says the agent did — its `$4` relator codes, a MARC21 `$e`
   term — is another statement: an editor in a 100 is still an editor. This
   step reads it from the occurrence (`mentions/attested-relators`) and
   states it, asserted, on the agent's canonical fragment as one
   `:canon/relator` per code, evidenced by the field it was read in:

     frag —:canon/agent→ \"Dupont, Jean\"
     frag —:canon/role→ :creator
     frag —:canon/relator→ \"edt\"

   The code is MARC21's (`aut`, `trl`, `edt`); a UNIMARC or INTERMARC code
   with no equivalent Palomar states stays in its scheme (`unimarc:340`).
   What the relator means for the creation of a Work or an Expression is the
   creation step's interpretation (`palomar.plugins.creation`); the relator
   itself is kept whatever that interpretation makes of it."
  (:require [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]))

(defn- agent-fragments
  "Native field fragment -> the canonical agent fragments read from it (a
   `:canon/agent` on a fragment, evidenced by that field)."
  [record]
  (reduce (fn [m {:keys [subject predicate value] :as a}]
            (if (and (= :canon/agent predicate) (string? value) (not= subject (:id record)))
              (reduce #(update %1 %2 (fnil conj #{}) subject) m (keep :fragment (model/evidence-of a)))
              m))
          {} (:assertions record)))

(defn- runner
  "One `:canon/relator` claim per relator code an agent occurrence of
   `record` attests, on the canonical fragment read from its field."
  [record]
  (let [frags (agent-fragments record)]
    (vec (for [m     (mentions/mentions record)
               :when (= :agent (:type m))
               :let  [codes (mentions/attested-relators m)
                      evs   (get-in m [:source :evidence])]
               :when (seq codes)
               f     (sort-by str (mapcat #(get frags (:fragment %)) evs))
               c     codes]
           {:kind  :assertion
            :value (model/assertion {:subject f :predicate :canon/relator :value c :status :asserted
                                     :provenance (model/provenance {:pass :normalize :rule :rule.relators/attested
                                                                    :evidence (vec evs)})})}))))

(def rule
  "The compiled `:normalize` rule that keeps each agent occurrence's
   attested relators on the floor."
  (rules/compiled-rule {:id :rule.relators/attested :phase :normalize :runner runner}))

(defn add-relators
  "`record`, normalised, with the relators its agent occurrences attest (see
   the ns doc)."
  [record]
  (:record (runtime/run-phase record [rule] :normalize)))
