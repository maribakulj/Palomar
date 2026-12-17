# Scale & performance budget (WP-7 / DoD #6)

What `palomar.convert/convert-stream` does, measured, and where the remaining bound
is — stated, not hidden. Tests: `palomar.convert-stream-test`.

## Why streaming is sound here (not the roadmap's "hard" clustering)

WP-7 flagged "cross-record Work clustering at scale, inherently global/stateful and
in tension with streaming" as the hard part. It is **not** hard in Palomar's design,
because clustering is **id-collision**, not a pairwise join: a Work's id is a pure
content hash of `agent + uniform/transcribed title` (ADR 0008). Two records of the
same Work mint the *same* id **without being compared** — convergence is a property
of the ids, realised when the emitted triples are aggregated by a downstream store
(roadmap §10, "converter → store"). So the **Work** convergence needs no
cross-record state, and the converter can stream its triples in constant memory;
the store (or any `sort -u`) deduplicates by id.

**What streaming does not do (corrected 2026-12, remediation A4/A5).** Two
checks *are* cross-record and run in batch only:

- the **identity check** an RDF or Linked Art export runs over the records it
  writes (`identity-check`, ADR 0061: two agents of one authority whose lives
  cannot be one, one agent with two authorities). A stream sees one record at a
  time and could not find such a conflict, so `convert-stream` **refuses** a
  record that carries an in-force identity claim (none of the streamable sources,
  MARC and LIDO, does: identity claims come from `reconcile`, over the IR, which
  converts in batch);
- the **duplicate `lidoRecID`** check, which a LIDO stream does keep, as a set of
  digests (below).

The streamed output and loss report equal the batch ones for the streamable
sources under that condition (`streamed-conversion-equals-batch`), minus the one
genuinely O(N) figure, `:distinct-losses`.

## The mechanism

`convert-stream` `reduce`s a reducible/lazy record stream — one record at a time —
rendering each to the target and **folding** a loss accumulator (`loss-report/
accumulate`) whose footprint is bounded by the distinct fields/categories/edges, never
by the record count. Batch `convert`, by contrast, `mapv`s the whole corpus into a
vector and collects every loss diagnostic (O(N)). For the streamable sources the
streamed output and loss report are **identical** to batch
(`streamed-conversion-equals-batch`), minus the one genuinely O(N) figure,
`:distinct-losses` (the cross-corpus `[subject field]` dedup), which stays
batch-only; a record carrying an identity claim is refused (above).

## Measured budget

MARC21 → N-Triples, the 560-record BIB-R corpus cycled to scale, on the dev container,
**`-Xmx512m`**:

| corpus | wall | throughput | working set | loss `source-fields` |
|-------:|-----:|-----------:|------------:|---------------------:|
| 10 000 | 2.6 s | ~3 900 rec/s | ~33 MB | 25 |
| 100 000 | 23 s | ~4 300 rec/s | ~70 MB | 25 |

The two rows are the budget evidence: **throughput is flat** (per-record work is
constant) and the **working set does not grow with N** — 100 000 records ran in a
512 MB heap using ~70 MB, and the loss accumulator's distinct-field footprint stayed
**25 regardless of N** while the loss *total* scaled linearly (the
`the-loss-accumulator-is-bounded-in-the-corpus-size` test pins exact 5× scaling at no
footprint growth). Reproduce:

```
clojure -J-Xmx512m -M:sandbox:test/unit -n palomar.convert-stream-test
```

(Numbers are machine-relative; the committed tests assert the *properties* —
streamed == batch, bounded footprint, large-corpus completion — not wall-clock.)

## Lazy input parse — the one-giant-file story (now closed for the MARC family)

The input parse is no longer eager for the MARC family. `marcxml/stream-records`
pull-parses a `Reader` (`data.xml/parse`) and yields the root collection's records as
a **lazy** seq — each record realised, built and released as it is consumed — so a
single large *flat* MARCXML dump streams in bounded memory. It is wired as a plugin
`:stream-importer` on MARC21 / INTERMARC / UNIMARC (`convert/streamable?`,
`convert/stream-source`) and surfaced as the CLI verb:

```
palomar convert <big.xml> --from marc21 --to ntriples --stream --out <file>
```

**End-to-end CLI measurement** (the 56 000-record / 97 MB flat dump → N-Triples,
**`-Xmx256m`**):

| path | result |
|------|--------|
| batch (`parse-str`, eager) | **OOM** at 256 MB |
| `convert --stream` (lazy) | 56 000 records → 64 MB output, **~33 MB used**, ~21 s |

The eager path cannot load the file in 256 MB; the streaming path converts it using
~33 MB. That is the one-giant-file story, closed for the format family where it
matters (the BnF's MARC dumps).

The committed tests assert the *properties* (lazy seq, streamed records == the eager
importer's records, the streamable set is the MARC family); the 97 MB measurement is
reproducible with the snippet above on a generated dump.

## Honest scope — what is still bounded

- **SRU pages stream too (2026-10-25, audit S30).** `stream-records` used to read
  only the root's *direct* children, so an SRU page (records nested under
  `srw:records/srw:record/srw:recordData`) streamed **zero** records. It now reads
  the StAX **event** stream and builds a tree for one record at a time: in a
  data.xml tree an element's next sibling is only reachable once its whole content
  is parsed, so any tree descent buffers the container (measured: a 100 MB,
  20 000-record SRU page ran out of a 128 MB heap). With events, the same page
  streams in **14 MB** peak heap after GC under `-Xmx128m`, exactly like the flat
  dump of the same 20 000 records (14 MB), and each streamed record equals the
  batch-parsed one (`convert-stream-test`).
- **LIDO streams too (2026-10-29, post-audit 5, G7).** A museum's LIDO export
  is a `lidoWrap` of many `lido:lido`: `lido/stream` reads its events and builds,
  imports and validates one record at a time, with the batch importer's XPaths;
  its import-edge losses travel on the records, so the streamed report equals the
  batch one (`convert-stream-test/a-lido-dump-streams-as-it-converts`). Measured on
  a generated `lidoWrap` of 6 000 Städel records (218 MB), under `-Xmx256m`, to
  N-Triples:

  | path                         | result                                   |
  |------------------------------|------------------------------------------|
  | batch `convert`              | `OutOfMemoryError` after 0.6 s           |
  | `--stream`, no validation    | 6 000 records, 155 s (39/s), ≤ 17 MB heap after GC |
  | `--stream`, XSD validation   | 6 000 records, 179 s (33/s), ≤ 20 MB heap after GC |

  Memory is bounded; throughput is not good: 25 to 30 ms a record (without and
  with validation), where a MARC record takes well under one. Importing a record
  takes about 6 ms (8 with the XSD); the rest goes to the projection and the
  export, which are not yet profiled.
  The one state that grows with the dump is the set of ids seen, to report a
  duplicate `lidoRecID` (post-audit 6, H1): memory is O(distinct ids), not
  O(1). Since post-audit 7, I3, each id is kept as a 64-bit digest
  (`palomar.digest-set`). Measured on a million distinct ids like
  museum-digital's (`http://ld.zdb-services.de/…/lido/<n>`), heap after GC:
  16 MB, where a set of the ids themselves takes 163 MB. The table holds at
  most 2²¹ slots for a million (`digest-set-test`), 8 MB more for a moment
  while it doubles. Two ids share a digest with a
  probability of about 3·10⁻⁸ at that size, and a duplicate is then reported
  that is none. A dump of a million records is not measured end to end: at
  33 to 39 records a second it would take seven to eight hours.
  An OAI-PMH response of LIDO records does not stream: a harvest's
  pages are small, and are read one by one (`oai/harvest`).
- **Other non-MARC spokes don't stream.** Dublin Core / MODS / IIIF are single- or
  few-record formats (no flat-collection dump shape); `--stream` rejects them with the
  streamable set, rather than pretend.
- **Distinct-loss dedup is batch-only** — by design, the one O(N) metric.

## The export's identity check over a batch (remediation 2026-12, A1)

A batch conversion to an identity profile (every RDF target and Linked Art)
checks the in-force identity claims of the records it writes against each other
(`identity-check/with-conflicts`, ADR 0061). That check, and the clustering input
it reads (`agent-cluster/clustering-input`), looked each record up by a scan of
the batch and each agent's dates up by a scan of the alignments: quadratic in the
batch, even with nothing to find. Both are now indexed once. Measured on curated
batches, one accepted claim per record and no conflict, `-Xmx3g`:

| records | before | after |
|--------:|-------:|------:|
| 2 000 | 0.45 s | 0.17 s |
| 8 000 | 10.1 s | 0.68 s |
| 20 000 | 97 s | 1.4 s |
| 40 000 | (≈ 6.5 min, extrapolated) | 3.1 s |

`palomar.identity-check-scale-test` pins it: 20 000 records under 15 s, and four
times the records under eight times the time. What remains quadratic is a single
authority with many agents (every pair is compared): see the next section.

## One authority claimed for many agents (remediation 2026-12, D2)

The same check compared every two claims to one authority IRI (dates, then
events) and every two of their agents against the clustering's cannot-links:
k² pairs for k agents on one authority. A national library's catalogue can link
thousands of local agents to one authority record (Victor Hugo, Anonymous).

Every way two lives fail `agent-dates/compatibility` is one year above another
plus the tolerance (a birth's start above the other's birth end, death end or
activity end; a death's start above the other's death end; an activity's start
above the other's death end), and their events fail when a birth starts after
the other's `agent-events/birth-bound` (the earliest end of a checked creation,
plus the margin). So the first claim in a group in conflict with a given claim
is found by searching the group's minima and maxima of those years (a sparse
table, O(log k) a search) instead of comparing it with every other:
O(k log k) per group. The cannot-links are indexed by agent. The output is the
same claims, reasons and `:with` as comparing every pair:
`palomar.identity-check-group-test` checks it against the pairwise reference on
400 generated groups (dates, events, open ends, shared agents and ids).

Measured: k agents accepted for one ISNI, one in a hundred with dates no other
can share (so every claim is in conflict), JIT warmed:

| agents on one authority | before (pairwise) | after (bounds) |
|------------------------:|------------------:|---------------:|
| 250 | 0.13 s | 0.05 s |
| 1 000 | 1.2 s | 0.11 s |
| 2 000 | 5.6 s | 0.18 s |
| 8 000 | (≈ 90 s, extrapolated) | 0.71 s |
| 20 000 | (≈ 9 min, extrapolated) | 1.7 s |

The test pins the scaling: 8 000 agents in under eight times the time of
2 000 (pairs would take sixteen times as long), and 8 000 under a 30 s cap
that leaves room for an instrumented coverage run (8 s there). What it does not bound: several claims
of one local agent to one authority (the same agent through two target
entities with one IRI) are skipped one by one when searching for another
agent's; a record names an agent once, so this stays a handful. The authority's
own dates (`:with` the IRI) and the agent with two authorities were already
linear.

## Where a LIDO record's time goes (remediation 2026-12, D1)

A streamed LIDO record took 25 to 30 ms, a MARC record well under one, and the
projection and the export were not profiled (above). Profiled on a generated
`lidoWrap` of the Städel fixture's two records repeated 200 times (400
records, each about 36 KB of LIDO), `convert-stream` to N-Triples, schema
validation on, after warm-up. Two instruments: a sampler of the converting
thread's stack every 2 ms (time by Palomar function, inclusive and
innermost), and a timer wrapped around the steps below.

| step | ms a record | share |
|---|---:|---:|
| the rule phases (`runtime/run-phase`: the mappings to the floor, the CIDOC CRM projection, the subject and actor rules) | 7.8 | 36 % |
| building the record from its XML (`lido/import-node`, the tree realised lazily inside) | 4.4 | 20 % |
| the export (`convert/export-records`) | 4.2 | 19 % |
| printing the record back to XML to validate it (`data.xml/emit-str`) | 2.7 | 12 % |
| the schema validation itself (`lido-schema/errors`) | 1.3 | 6 % |
| reading the events and cutting the record out | ≈ 2 | ≈ 9 % |

The first item is the rule engine, and it has no single hot spot: the
sampler spreads it over rule matching (`match-rows`, `match-clauses`), the
`:construct` productions (`run-construct`, `mint-id`) and the merge of
productions, each a few per cent. It is the cost of a LIDO record's size:
hundreds of assertions, each rule joined against them. It is not local, and
it is left as it is: a faster rule engine is a project of its own, not a fix.

Two items were local:

- **The IRI check of every triple written** (`ntriples/iri-problem`) took
  1.6 ms a record: 37 % of the export. It ran a regular expression and
  walked each IRI as a sequence of boxed characters against a set. It is now
  one pass over the string's characters. A test checks it against the former
  definition on 7 000 generated strings
  (`ntriples-test/iri-problem-agrees-with-its-definition`). Measured: 0.3 ms.
- **The mapping rules** each indexed all the record's attestations, even the
  rules that match nothing on it; the index is now built on the first
  match. The gain is small (7.9 → 7.8 ms for the rule phases).

End to end, the minimum of five runs, without instruments:

| target | before | after |
|---|---:|---:|
| N-Triples | 19.8 ms a record | 16.5 ms a record |
| Linked Art | 19.1 ms a record | 17.8 ms a record |

(This machine runs the stream faster than the one of the 25 to 30 ms above;
the ratio is what carries over.)

Not done, and the next step if a LIDO stream must go faster: validation
prints each record back to XML (2.7 ms) to hand it to the schema validator.
Validating the record's own bytes, cut out of the document as it streams,
would save that printing; it needs the reader to keep the record's text, which
the event reader does not.

## Bilan

- **Done.** Per-record conversion of the streamable sources (no identity claim) is
  stateless and streams in constant working set
  (100 000 records folded in a 512 MB heap), and the **input** now streams too for the
  MARC family: a 97 MB flat dump converts in ~33 MB via the CLI where the eager path
  OOMs. The id-collision design is what makes the whole pipeline stream — the converter
  emits, a store deduplicates by id.
- **Bounded only where it should be.** What remains eager (non-MARC single-record
  formats) is small by construction; the scale path — large MARC dumps and SRU
  pages — is streamed end to end.
