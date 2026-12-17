# Person reconciliation in an open world — O5 replayed against a large authority extract

O5 ([`person-reconciliation-external.md`](./person-reconciliation-external.md))
tested four frozen engines on 566 transcribed mentions from BnF records. Its
pool held the right authority for every linked mention: the generation recall
of every Fellegi-Sunter engine was 1.000, and no engine ever met a namesake the
corpus had not brought. That is a closed world. A catalogue reconciled against
a national authority file is not one.

This replay asks the open-world question of
[`model-promotion.md`](./model-promotion.md), section 4: with the same
mentions, the same labels and the same frozen engines, what happens when the
pool also holds a large extract of an authority file, defined without looking
at the corpus? The protocol below was written and frozen (`freeze.edn`) before
any extract was fetched. **It has not been run yet**: the extract is fetched
outside the development container (see "Runbook").

The machine-readable protocol is
`test/fixtures/er-gold/bnf-open-world/protocol.edn`; the harness is
`palomar.eval.person-reconciliation-open-world`.

## Protocol

### The mentions and their labels

O5's scored mentions, labels and hand labels, unchanged, read by O5's
`load-benchmark`. The run refuses to start unless they are the files O5's
`labels-freeze.edn` recorded. They are reused because none of the four engines
was fitted, tuned or changed after O5's run: O5 changed no default and no
model. The labels say who each mention is; the pool is what changes.

### The extract

The GND (Deutsche Nationalbibliothek, CC0), in lobid's JSON lines format, the
one `palomar authorities index` reads:

- **primary**: every differentiated person record of the GND
  (`https://lobid.org/gnd/search?q=*&filter=type:DifferentiatedPerson&format=jsonl`),
  chosen by its record type alone;
- **fallback**, only if the primary fetch fails three times or its index does
  not fit in 64 GB of disk, the reason written first: every differentiated
  person the GND assigns to France (geographic area code `XA-FR`).

No name, period or person of the test defines the extract. It holds
namesakes the corpus never mentions, and records of the test's own persons
under other identifiers. The dump's and the index's SHA-256, its size and
lines, the URL and the time are written in `fetch-log.edn`; the run refuses
another index.

### The pool and the engines

The pool is O5's (in its order), then every extract entry (in index order),
with its id, label, variants and dates. The extract's `sameAs` links are kept
for the adjudication; no engine reads them.

The engines are O5's four, frozen by the same SHA-256: (a) N3's Jaccard at
0.5, the name as transcribed; (b) M2 as shipped; (c) N3 as shipped (O4 rules,
G 12); (d) M2 with a gap of 6 bits. Name order, the call, the ties and the
refusal are O5's. Each engine compares a mention with the open pool's entries
that share one of its blocking keys (`authority-index/blocking-keys`), which
is every entry it could score: the proposals are those of the full scan. The
Fellegi-Sunter engines read the open pool's statistics (surname frequencies,
pool size), prepared once per engine.

### The adjudication of a link to an extract entry

A mention's **accepted ids** are its truth, every extract entry whose BnF
`sameAs` (the eight digits after `ark:/12148/cb`) holds its truth (the same
person under another identifier), and every extract entry a hand settled as
the same person.

- A link to an extract entry whose BnF numbers hold the truth is **correct**.
- A link to an extract entry whose BnF numbers name another person (none is
  the truth; or, for a no-match mention, one is an O5 pool entry) is a
  **false merge**.
- Every other link to an extract entry is **unsettled**. After the run, the
  harness lists the (mention, entry) pairs, sorted, with no engine named
  (`to-adjudicate`). A hand settles each `:same` or `:different`, reading the
  mention's record and the GND record only, by O5's hand rule.
  `adjudication.edn` holds the answers, `adjudication-freeze.edn` their
  SHA-256. A no-match mention settled `:same` with an entry is relabelled
  linked, that entry its truth, for every engine.

The figures are given in two readings: **pessimistic** (an unsettled link is a
false merge) and **settled** (the hand's answers). The decisions read the
settled figures.

### The metrics

O5's figures, overall and per stratum, with an accepted id standing for the
truth: precision, recall, false merges, abstention, no-match abstention,
reviews per mention, reviews holding the truth, generation recall, ties. Also,
per engine: the links to extract entries by adjudication, and the mean number
of candidates per mention. Intervals: Wilson 95 %, and O5's person-cluster
bootstrap (clusters by person or no-match name, 2 000 replicates, seed
20261112, percentile 95 %).

### The decision rules, written in advance

1. **Power**: O5's (at least 100 linked mentions and 20 persons).
2. **O5's rules** (the gap for M2, N3 against M2, each Fellegi-Sunter engine
   against the Jaccard), on the settled figures.
3. **N3 promotion safety** (`model-promotion.md`, section 3), N3 against M2,
   settled figures: false merges (c) ≤ (b); the person-cluster lower bound of
   (c)'s precision ≥ 0.95; the person-cluster lower bound of recall (c) −
   recall (b) above 0.02. It holds when all three hold; else it fails, and the
   run says which.
4. **The open world's cost**: per engine, the false merges the extract added,
   reported.
5. **No default changes** here. A rule that holds is evidence for a review
   under `model-promotion.md`, section 6.

### A single run

`run-once!` scores the mentions once and writes `run.edn`: the times, the
index's SHA-256, every engine's rows (mention, link, adjudication,
candidates), the pessimistic figures and the pairs to adjudicate. It refuses
to run twice. The settled figures are computed from `run.edn` and
`adjudication.edn` alone: nothing is scored again.

## Runbook

Run outside the development container, on a machine with network access to
`lobid.org`, a JDK 21, the Clojure CLI, about 30 GB of free disk for the
primary extract and a heap of at least 16 GB for the run (the open pool is
held in memory). Every step writes a file under
`test/fixtures/er-gold/bnf-open-world/`; commit each one as it is written, so
the history shows the order.

1. **Check the freeze.** `freeze.edn` is committed with this protocol. The
   harness's test `the-freeze-holds` must pass:

   ```bash
   clojure -M:test/unit -n palomar.eval.person-reconciliation-open-world-test
   ```

2. **Count, then fetch the extract.** First the count, from lobid's JSON
   (`totalItems`), then the lines:

   ```bash
   curl -s 'https://lobid.org/gnd/search?q=*&filter=type:DifferentiatedPerson&format=json&size=1' | python3 -c 'import json,sys; print(json.load(sys.stdin)["totalItems"])'
   ```

   ```bash
   curl -sS --retry 3 -o gnd-persons.jsonl 'https://lobid.org/gnd/search?q=*&filter=type:DifferentiatedPerson&format=jsonl'
   ```

   If the fetch fails three times, write why, and fetch the fallback URL of
   `protocol.edn` instead.

3. **Index it**, with the fetch date:

   ```bash
   clojure -M:run authorities index gnd-persons.jsonl --out gnd-persons.idx --built 2026-12-20
   ```

4. **Record the fetch** (in a REPL with the test paths, `clojure -M:test/unit:dev`):

   ```clojure
   (require '[palomar.eval.person-reconciliation-open-world :as ow])
   (ow/record-fetch! {:url "https://lobid.org/gnd/search?q=*&filter=type:DifferentiatedPerson&format=jsonl"
                      :extract :primary :dump "gnd-persons.jsonl" :idx "gnd-persons.idx"})
   ```

   Commit `fetch-log.edn`. The dump and the index are not committed (their
   SHA-256 are).

5. **Run once**, with a large heap (`-J-Xmx16g`):

   ```clojure
   (ow/run-once! "gnd-persons.idx")
   ```

   Commit `run.edn`. Report the pessimistic figures as they come.

6. **Adjudicate.** `(:to-adjudicate (palomar.eval.person-reconciliation-hard/read-edn "test/fixtures/er-gold/bnf-open-world/run.edn"))`
   lists the pairs. For each, read the mention's record (its id names it) and
   the GND record (`https://d-nb.info/gnd/<id>`), decide `:same` or
   `:different` by O5's hand rule, and write
   `{:answers {[mention-id entry-id] :same ..}}` in `adjudication.edn`. Then
   `(ow/freeze-adjudication!)`, and commit both files.

7. **The settled figures**: `(ow/settled "gnd-persons.idx")`. Report them
   here, under "Results", with the decisions, and in `model-promotion.md`'s
   table.

If the network is closed, stop after step 1: the protocol stays frozen and
unrun, and nothing else may be done in its name.

## What was done when

- 2026-12-14: the protocol, this document and the harness written; the
  harness tested on synthetic distractors (`person-reconciliation-open-world-test`);
  `freeze.edn` written. No extract fetched.

## Results

Not run.
