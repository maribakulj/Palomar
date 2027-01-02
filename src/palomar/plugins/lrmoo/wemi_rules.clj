(ns palomar.plugins.lrmoo.wemi-rules
  "The floor WEMI chain written as `:construct` rules (ADR 0035): the data
   form of what `palomar.plugins.lrmoo.project` computes, for a record with
   one title and at most one creator.

   - the Manifestation is minted from the record id and carries the
     transcribed title, `:asserted` (it is transcription);
   - the Expression is the record's own (ADR 0070), keyed by the record and
     the matching form of the uniform title, else the title; it carries that
     string, and the Manifestation embodies it, `:asserted`;
   - the Work, only when there is a creator, is keyed by the creator and that
     form, carries the string and is realised in the Expression.

   A creator is an agent whose role is `:creator`; an agent whose role the
   source does not state is none (ADR 0130).

   `project` stays the production path. Three of its choices are not
   expressible in a triple-pattern language without an order-dependent
   builtin, which ADR 0002 rules out: the *first* of several titles, the
   *first* of several creators, and a single title language joining the
   Expression key; and it attaches the titles' source evidence (ADR 0031) to
   the strings. A fourth reads what no floor triple holds: the part of a
   uniform title that names the work (not its language, nor \"Selections\"),
   which the subfield codes of its source field tell (ADR 0155). Three more
   follow the source's fields (ADR 0222, 0226): the authority numbers of the
   creator, which join the key of the Work; the Expression of a UNIMARC record,
   keyed by the transcribed title whatever its uniform title; and the Work a BnF
   record links in its 500 `$3`. An equivalence test (`wemi-rules-test`) shows
   the two agree on every fixture record those choices do not touch."
  (:require [palomar.rules :as rules]))

(def ^:private key-title
  "The string that keys the Work and Expression: the uniform title, else the
   transcribed one."
  '(or ?ut ?t))

(def ^:private expression
  "The record's own Expression."
  (list 'mint :lrmoo/F2_Expression :record '?r (list 'norm key-title)))

(def ^:private chain
  "The Work of a record whose creator is `?agent`."
  [[(list 'mint :lrmoo/F1_Work '?agent (list 'norm key-title)) :lrmoo/R3_is_realised_in expression]
   [(list 'mint :lrmoo/F1_Work '?agent (list 'norm key-title)) :lrmoo/R33_has_string key-title]])

(def ^:private titled
  "The record's transcribed title and, if any, its uniform title."
  ['[?r :canon/title ?t] '(string? ?t)
   '(optional [?r :canon/uniform-title ?ut] (string? ?ut))])

(def rules
  "The WEMI chain as `:infer` rules (see the ns doc)."
  [{:id      :rule.lrmoo.wemi/manifestation
    :phase   :infer
    :doc     "Every record is embodied by a Manifestation, which carries its transcribed title."
    :match   ['[?r :meta/id ?r] '(optional [?r :canon/title ?t] (string? ?t))]
    :produce {:construct ['(mint :lrmoo/F3_Manifestation (str ?r))
                          ['(mint :lrmoo/F3_Manifestation (str ?r)) :lrmoo/R33_has_string '?t {:status :asserted}]]}}

   {:id      :rule.lrmoo.wemi/expression
    :phase   :infer
    :doc     "A titled record's Manifestation embodies an Expression of its own (ADR 0070): keyed by the record and the title, which identifies nothing across records (ADR 0041); stated, as every Manifestation embodies one."
    :match   (into ['[?r :meta/id ?r]] titled)
    :produce {:construct [['(mint :lrmoo/F3_Manifestation (str ?r)) :lrmoo/R4_embodies expression {:status :asserted}]
                          [expression :lrmoo/R33_has_string key-title]]}}

   {:id      :rule.lrmoo.wemi/stated-creator
    :phase   :infer
    :doc     "A Work keyed by the agent whose role is :creator, realised in the record's Expression."
    :match   (into ['[?r :meta/id ?r]] (concat titled ['[?r :canon/agent (ref ?f)] '[?f :canon/role :creator]
                                                       '[?f :canon/agent ?agent] '(string? ?agent)]))
    :produce {:construct chain}}])

(def compiled
  "`rules`, compiled."
  (rules/compile-rules rules))
