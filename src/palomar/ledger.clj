(ns palomar.ledger
  "The ledger of an export: for each fact a record states, where the export
   wrote it, or the loss that says why it did not (ADR 0168).

   An exporter that writes on one side and declares its losses on the other
   leaves the fidelity audit to guess which loss accounts for which absent
   value, by comparing fields and strings. Here the exporter says it, fact
   by fact, in the pass that writes: a written piece names the facts it
   writes, a loss names the facts it is about (`about`), and `ledger` puts
   the two together.

   A ledger is a claim, never evidence. The audit
   (`palomar.fidelity.ledger-audit`) goes to each place the ledger names,
   reads what the output says there, and compares it with the fact; a fact
   the ledger does not mention is a silent loss.

   A fact is `[subject predicate value]`, an assertion without its
   provenance. A place is opaque here: the target's reader knows it.")

(defn fact
  "Assertion `a` as a fact, `[subject predicate value]`."
  [{:keys [subject predicate value]}]
  [subject predicate value])

(defn about
  "Loss diagnostic `loss` naming the `facts` it accounts for. They travel as
   metadata: they say which assertions the loss is about, not something more
   of the loss, and two losses that say the same stay equal."
  [loss facts]
  (vary-meta loss update ::facts (fnil into #{}) facts))

(defn facts-of
  "The facts `loss` names (`about`), or nil: a loss of the record as a whole
   (a collapse, an indicator) names none, and accounts for no fact."
  [loss]
  (::facts (meta loss)))

(defn ledger
  "`{fact {:at [place …] :through [fact …] :losses [loss …]}}` from the
   `pieces` an export wrote, `[place facts]` each, the facts that are
   written `through` others, `[fact others]` each (a native field, by the
   canonical fact read from it), and its `losses`. A fact in none of them has
   no entry."
  [pieces through losses]
  (as-> {} m
    (reduce (fn [m [place facts]] (reduce #(update-in %1 [%2 :at] (fnil conj []) place) m facts)) m pieces)
    (reduce (fn [m [f others]] (update-in m [f :through] (fnil into []) others)) m through)
    (reduce (fn [m loss] (reduce #(update-in %1 [%2 :losses] (fnil conj []) loss) m (facts-of loss))) m losses)))
