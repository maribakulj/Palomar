# Palomar

[![CI](https://github.com/maribakulj/palomar/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/maribakulj/palomar/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/maribakulj/palomar/branch/main/graph/badge.svg)](https://codecov.io/gh/maribakulj/palomar)
[![License](https://img.shields.io/github/license/maribakulj/palomar?color=blue)](./LICENSE)
[![Clojure](https://img.shields.io/badge/Clojure-1.12-5881D8?logo=clojure&logoColor=white)](https://clojure.org)
[![Java](https://img.shields.io/badge/Java-21%2B-007396?logo=openjdk&logoColor=white)](https://adoptium.net/)

A documentary compiler for cultural metadata.

Palomar ingests heterogeneous metadata records, normalizes them into a stable
internal representation, runs explicit validation, inference, and repair passes
over that representation, and projects the result into one or more target
formats — carrying diagnostics and provenance throughout.

The architecture is deliberately modeled on a compiler: sources are parsed into
an IR, the IR is transformed by explicit passes, and targets are emitted from
the IR. Palomar does this for metadata rather than for code.

---

## What Palomar is

- A **metadata transformation engine** with a stable, schema-independent core.
- A **declarative rule system**: validation, inference, normalization, repair,
  and projection logic are expressed as data (EDN), not as code.
- A **plugin platform**: format-specific support (importers, exporters,
  rules, mappings) is loaded as plugins; none is privileged, none lives
  in the core.
- A **diagnostic-first system**: ambiguity, contradiction, intermediate states,
  and proposed repairs are first-class citizens of the internal representation,
  not side channels.

## What Palomar is not

- A converter tied to a single standard.
- An AI-first tool. The V1 stands on its own; LLM assistance is a deliberate
  future, never the foundation.
- A storage system, a query engine, or a web application. It is a library and
  a CLI; it batches over files.

---

## Core concepts

### The internal representation

Records in Palomar are **assertion sets**, not field maps. An assertion is:

```clojure
{:subject    :record/r42
 :predicate  :canon/title
 :value      "Les Misérables"
 :provenance {:source :xml/sample.xml
              :pass   :ingest
              :rule   :dc/map-title}
 :status     :asserted}
```

`:confidence` is optional: an assertion carries one only when something
measured it (a reconciliation score, a mapping that states one).

A record wraps an identity, a source pointer, an assertion set, a diagnostic
set, and fragment pointers back into the raw source tree.

This shape is what lets Palomar natively represent:

- multiplicity (two candidate titles)
- ambiguity (a date that is either 1823 or 1832)
- contradiction (two sources disagreeing about authorship)
- proposed repairs coexisting with the original value
- full provenance for every piece of data

See [ADR 0001](./docs/adr/0001-assertion-based-ir.md) for the reasoning.

### The rule DSL

Transformation, validation, inference, normalization, and repair logic is
expressed as **EDN data**. A rule:

```clojure
{:id      :dc/title-required
 :phase   :validate
 :match   [[?r :meta/kind :book]
           (absent? ?r :canon/title)]
 :produce {:diagnostic {:severity :error
                        :code     :missing-title
                        :subject  ?r
                        :message  "Record has no title."}}}
```

Rules are data — inspectable, serializable, composable. The compiler
(`palomar.rules`) turns them into executable functions. Rules cannot call
arbitrary Clojure; they use a curated predicate stdlib.

See [ADR 0002](./docs/adr/0002-edn-as-dsl.md).

### The pipeline

A run is a sequence of phases:

```
ingest → normalize → validate → infer → repair
```

Each phase is a pure transformation `IR → IR + diagnostics`, run as a single
pass — every matching rule fires once; there is no multi-cycle iteration or
implicit fixpoint in V1. See
[ADR 0004](./docs/adr/0004-fixed-passes-over-fixpoint.md) (superseded by
[ADR 0020](./docs/adr/0020-single-pass-and-retire-project-phase.md)).
Projection to target formats is performed by exporters after the pipeline,
not as a pipeline phase.

### Vocabulary layering

The core ships only a **structural vocabulary** (`:meta/id`, `:meta/kind`,
`:meta/source`, `:meta/fragment`, `:meta/diagnostic`, `:meta/provenance`). It
knows nothing about documentary content.

A separate, optional plugin — `palomar.plugins.canonical` — provides a
**documentary vocabulary** (`:canon/title`, `:canon/uniform-title`,
`:canon/identifier`, `:canon/agent`, `:canon/date`, `:canon/relation`,
`:canon/note`, `:canon/digital-object`, `:canon/loss-marker`) that format plugins
can map toward for cross-source rules and projection. The set grows only by
justified need — `:canon/uniform-title` (the cataloguer's controlled work title)
was added for WEMI-derivation Work-key bridging.

This split keeps the core authentically agnostic while still enabling
commensurability when it is wanted. See
[ADR 0003](./docs/adr/0003-core-vs-canonical-vocabulary.md).

### Plugins

A plugin contributes some combination of:

- an **importer** (external format → canonical IR),
- an **exporter** (canonical IR → external format),
- **rule sets** (validation, normalization, projection),
- a **mapping** from its native predicates to the canonical vocabulary.

Plugins connect the outside world to the core. They never reach into the
core's internals; they interact only through the model API and the rule DSL.

### Diagnostics and repair

A validation failure is not an exception — it is a `Diagnostic` attached to
its subject, carried alongside the data through the pipeline. A diagnostic
may suggest zero or more `Repair` operations; these are produced in the
**`:repair` phase**. Repairs remain `:proposed` and are never applied
automatically in V1; the `apply-repairs` command surfaces them for human
acceptance or rejection. See
[ADR 0005](./docs/adr/0005-status-model.md) for the status model.

---

## Architecture at a glance

```
   ┌───────────────────────────────────────────────────────────────┐
   │  palomar.cli · palomar.api  —  convert · validate · audit ·   │
   │  reconcile · apply-repairs · carry-decisions · ids-map · …    │
   │  the conversion, loss report and fidelity audit assembly      │
   └────────────────────────────┬──────────────────────────────────┘
                                │
   ┌────────────────────────────▼──────────────────────────────────┐
   │                        palomar.runtime                        │
   │            pipeline · pass execution · diagnostics            │
   └────────┬───────────────────────────────────────┬──────────────┘
            │                                       │
  ┌─────────▼────────┐                     ┌────────▼─────────┐
  │  palomar.rules   │                     │  palomar.model   │
  │   DSL compiler   │                     │  IR · vocabulary │
  └─────────┬────────┘                     └────────▲─────────┘
            │                                       │
  ┌─────────▼───────────────────────────────────────┴─────────────┐
  │  palomar.plugins  —  spoke importers/exporters (MARC21 ·      │
  │  UNIMARC · INTERMARC · INTERMARC-NG · Dublin Core · MODS ·    │
  │  IIIF · EAD · EAC-CPF · LIDO · OAI-PMH) and the derived,      │
  │  typed LRMoo pivot view + its serialisers (RDF · CIDOC-CRM ·  │
  │  Linked Art · PROV-O · datasets · floor formats · MARC21)     │
  └───────────────────────────────────────────────────────────────┘
```

Rules and plugins flow **into** the runtime. Data flows **out** through the IR.
The core never knows any external schema; the rich LRMoo view is a *derived*
plugin (ADR 0013), never the core.

---

## Repository structure

```
.
├── deps.edn                 # Clojure deps and aliases
├── src/palomar/
│   ├── model.clj            # Canonical IR (assertions, entities, fragments)
│   ├── rules.clj            # Rule DSL + compiler
│   ├── runtime.clj          # Pass-pipeline execution engine
│   ├── diagnostics.clj      # Diagnostic + loss API
│   ├── ir.clj               # The EDN IR on disk: read, write, consistency check
│   ├── text.clj             # Shared normalisation for identity/clustering keys
│   ├── plugins.clj          # Plugin protocol + registry
│   ├── plugins/             # canonical · transforms · mapping · shape;
│   │                        #   spokes: marc21 · unimarc · intermarc[-ng] ·
│   │                        #   marcxml · dc · mods · iiif (+ *.export) ·
│   │                        #   ead · eac · lido · oai · gnd · authorities;
│   │                        #   lrmoo/ (pivot view · project · crm · linked-art ·
│   │                        #   export · crm-import) · intermarc/wemi
│   ├── spokes.clj           # Source-spoke registry
│   ├── convert.clj          # Conversion assembly (source → pivot → target + loss)
│   ├── validate.clj         # Validation gate
│   ├── conformance.clj      # Institutional-profile conformance (WP-6)
│   ├── curate.clj           # apply-repairs / curation engine (ADR 0005)
│   ├── reconcile.clj        # Cross-record agent reconciliation (ADR 0018)
│   ├── reconciliation.clj   # A reconciliation run: historical or probabilistic engine (ADR 0058)
│   ├── loss_report.clj      # Conversion loss report (ADR 0015)
│   ├── fidelity.clj         # Fidelity audit: every conversion checked against its output, both ways (ADR 0065)
│   ├── identity_check.clj   # Conflicting identity claims across a batch, before export
│   ├── ids.clj              # Entity ids, scheme 2, and the map from scheme 1 (ADR 0066)
│   ├── reimport.clj         # Curation decisions carried onto a re-import (ADR 0067)
│   ├── manifest.clj         # Run manifest: version, commit, libraries, vocabularies
│   ├── api.clj              # palomar.api, the stable library surface (ADR 0034)
│   └── cli.clj              # Command-line entry point (all verbs)
├── test/
│   ├── unit/palomar/        # Fast, hermetic, mirrored to src/ (+ eval/ measurements)
│   ├── property/palomar/    # Generative invariants (test.check + malli.generator)
│   ├── integration/palomar/ # Multi-layer end-to-end scenarios
│   └── junit/palomar/       # JUnit XML runner (CI)
├── docs/
│   ├── adr/                 # Architecture Decision Records (0001–0067)
│   ├── eval/                # Measured evals (WEMI derivation, BIB-R, person reconciliation, scale, …)
│   ├── guarantees.md        # What is guaranteed, each line with the test that pins it
│   ├── cleanup/             # Audit + remediation passes
│   ├── roadmap-2026-2027.md # The plan now: maturity levels, what is guaranteed, phase 3
│   └── roadmap-v1.md        # The V1 work-package roadmap (superseded as the plan)
├── build.clj                # The installable uberjar, its SHA-256 and SBOM (clojure -T:build uber)
├── .github/workflows/       # ci.yml: lint, format, test, jar on every push · release.yml: on a v* tag
├── .clj-kondo/config.edn    # Linter config
├── .cljfmt.edn              # Formatter config
├── LICENSE                  # Apache License 2.0
└── NOTICE                   # Copyright line + third-party data licences
```

---

## Current status

Sprints 0 through 6 are landed — the **substrate**: assertion IR
(`palomar.model`), rule DSL (`palomar.rules`), runtime (`palomar.runtime`),
diagnostics (`palomar.diagnostics`), the plugin layer + mapping schema + shape
adapter (`palomar.plugins.*`), fragments for qualified values (ADR 0011,
ADR 0012), and the canonical vocabulary plugin (`palomar.plugins.canonical`).

**V1 has since been redefined** (2026) around a rich, **loss-aware** pivot
grounded in **LRMoo** (the object-oriented IFLA LRM, a CIDOC-CRM extension), for
production use across the full IIIF ↔ MARC family ↔ museum range. The Sprint 0–6
substrate is preserved as-is; the redefinition is an *extension*, not a rewrite.

Against the V1 work-package plan ([`docs/roadmap-v1.md`](./docs/roadmap-v1.md),
superseded as the plan by [`docs/roadmap-2026-2027.md`](./docs/roadmap-2026-2027.md)), as of
2026-12 the engineering is largely landed, and no version is released yet:

- **WP-0…WP-5, WP-8 done** — design lock + WEMI-derivation spike, substrate
  extensions, the LRMoo pivot + derived view, WEMI derivation (cross-record Work
  clustering by id-collision, plus uniform-title bridging), the loss-aware report,
  and the full CLI (`convert · validate · report · audit · inspect · reconcile ·
  authorities index · apply-repairs · conformance · ids-map · carry-decisions ·
  formats · ir-schema`), and `palomar.api`, the stable library surface (ADR 0034).
- **WP-4 spokes** — ten importers (the MARC family + INTERMARC-NG, a demonstration, + DC/MODS/IIIF
  + EAD/EAC-CPF, the archives in RiC-O, + LIDO, museum objects in CIDOC CRM),
  plus OAI-PMH responses, reach the pivot and project to eighteen targets (RDF ·
  CIDOC-CRM · Linked Art · the floor formats · MARC21 bibliographic, archival,
  fonds, authority and object profiles · PROV-O · N-Quads/TriG datasets with
  facts, proposals, history and provenance in named graphs · the pivot itself as
  EDN, readable back with `--from edn`); four floor round-trips; Linked Art
  validated against the official draft-2020-12 schema; LIDO validated against
  its official XSD, offline. `clojure -M:run formats` lists them;
  [`docs/guarantees.md`](./docs/guarantees.md) is the current reference.
- **WP-6 conformance** — the mechanism + three profiles (Linked Art / IIIF / BnF
  INTERMARC); institutional *certification* on real samples is partnership-gated.
- **WP-7 scale** — streaming end-to-end in constant memory (a 97 MB flat MARC dump
  converts in a 256 MB heap; a 218 MB LIDO dump too, slowly:
  [`docs/eval/scale.md`](./docs/eval/scale.md)); true millions-scale is data-gated.
- **WP-9 (hardening + release)** — in progress: XML input hardened against
  entity-expansion (`billion laughs`) and XXE (DTDs refused, `palomar.xml` +
  [`SECURITY.md`](./SECURITY.md)); a machine-readable loss report
  (`report --format edn`) for audit tooling; degenerate-input handling (a wrong
  `--from` warns instead of silently producing nothing); an installable jar
  with its SHA-256 and a CycloneDX SBOM, built and run outside the checkout in
  CI (see *Installation*). Remaining: the `v1.0.0` cut. No tag is pushed yet,
  so no release is published.

WEMI-derivation fidelity is measured, not asserted — on real BnF data and an
independent third-party benchmark; see [`docs/eval/`](./docs/eval/). The honest
remaining gates are real institutional acceptance criteria and a real at-scale
corpus ([`docs/roadmap-v1.md`](./docs/roadmap-v1.md) §7).

An **interoperability audit** (2026-10-25) found conversions that were
structurally plausible but semantically wrong (a publisher keying a Work, an
edition exported as a physical object, external CRM silently downcast, losses
that were declared but not observed). Its P0/P1 items are fixed, and an
occurrence-level fidelity audit (`palomar.fidelity`) now checks every conversion
against its own output. What is guaranteed, and what is not, is listed in
[`docs/guarantees.md`](./docs/guarantees.md), each guarantee with the test that
pins it.

A **second audit** (2026-12-14, [`docs/cleanup/audit-2026-12-14.md`](./docs/cleanup/audit-2026-12-14.md))
reproduced four defects behind a green suite. Its remediation plan
([`docs/cleanup/remediation-2026-12.md`](./docs/cleanup/remediation-2026-12.md))
is done, with the full suite green (1 446 tests):

- **Fixed.** The batch export is linear (20 000 curated records: about 60 s
  before, under 10 s after). Statuses merge as a join, with `:conflicted` for
  two contrary decisions (ADR 0064). An inconsistent IR is refused on read and
  write. Streaming refuses identity claims.
- **Fidelity both ways** (ADR 0065). The audit now also catches what an
  exporter invents, moves or drops, on every target: Turtle, TriG and JSON-LD
  are read back, DC, MODS and MARC re-imported. `palomar audit` exits non-zero
  when it does.
- **Publishable output.** `--require-provenance` refuses the conversion,
  writing nothing, when a fact names no source. `--base-iri` names the minted
  nodes under the institution's own IRI. Entity ids are 128 bits, with `ids-map` to migrate from the old
  scheme (ADR 0066).
- **Curation that lasts.** `carry-decisions` re-anchors a curator's decisions
  on a re-import, and reports those it cannot (ADR 0067).
- **Scale.** One authority claimed for thousands of agents is checked in
  O(k log k) (2 000 agents: 5.6 s before, 0.18 s after).

A **third review** (2026-12-17, [`docs/cleanup/audit-2026-12-17-analysis.md`](./docs/cleanup/audit-2026-12-17-analysis.md))
asked whether the fidelity audit could be trusted, and its remediation
([`docs/cleanup/remediation-2026-12-17.md`](./docs/cleanup/remediation-2026-12-17.md))
answers by measurement on real data. A campaign over eleven open corpora (BnF,
Library of Congress, DNB, HAL, three museums, IIIF; 14 624 records, thirteen
targets each) checks every conversion with the audit, with an oracle that
reads the raw source without Palomar's code, and with mutations of honest
outputs ([`docs/eval/campaign-2026-12.md`](./docs/eval/campaign-2026-12.md)):

- **The audit sees roles** and judges the output that is published; it
  reports how much it kept and why the rest was lost, `:inexpressible` or
  `:unimplemented` (ADR 0068). Mutations caught: 58.5% before, 95.3% after.
  Records flagged: 4 878 before, nearly all the audit's own false
  positives; 132 after, listed in the report.
- **The published RDF names the author** (ADRs 0069 and 0070). A record's
  Expression is stated and its creators carry out its creation, so the
  creator is in role in the N-Triples of 98% of Library of Congress, 85% of
  BnF INTERMARC and 99% of BnF UNIMARC records, against 0% before. A
  translated text's author stays on a proposed Work (68% at the DNB), and
  the creation is written for the MARC family only (0% from Dublin Core).
- **Not addressed**: subjects (no `:canon/subject`; lost, declared, to every
  target), IIIF Presentation 2, and the audit's remaining blind spots listed
  in the campaign report.

A **fourth review** (2026-12-20, plan
[`docs/cleanup/remediation-2026-12-20.md`](./docs/cleanup/remediation-2026-12-20.md))
reproduced defects in the core and in the campaign's own instruments; each
was fixed test first, and the campaign was run again with corrected
instruments (report, section 9; aggregates and commands in
[`docs/eval/campaign-2026-12/`](./docs/eval/campaign-2026-12/README.md)):

- **Core.** Two MARC21 records with one 001 and two 003 get two ids; a
  source with no record is no longer "faithful"; an RDF literal's language
  and datatype are part of its identity; `carry-records` reports a decision
  about a record the re-import lacks; a batch digests its source once (an
  import of 2 079 MARC21 records, 19.5 s before, 1.3 s after);
  `--require-provenance` refuses an unsourced fact in the facts graph of
  N-Quads and TriG as in N-Triples, not in their proposals and history.
- **Responsibility.** The relator a MARC-family source attests is kept on
  the floor (`:canon/relator`), apart from its interpretation (ADR 0071): an
  editor or a translator in a main entry no longer creates the Work, a
  translator in a 700 creates the Expression, and the audit flags a creation
  the relators do not justify. A composer or an artist is an author; a BnF
  code Palomar does not read makes a presumed author, whose creation is
  proposed (ADR 0072). `ids-map --by-record` migrates an Expression id ADR
  0070 split.
- **Measures.** The audit judges the published output, retention counts
  import losses, the oracle aligns each record with its own output.
  Records flagged, paired: 4 878 before, 18 after; mutations caught, paired:
  58.5% before, 94.7% after.
- **To decide**: a checked table of the BnF function codes (the BnF's prints
  and scores have no published creator without it), and a canonical model of
  subjects ([`docs/proposals/subject-indexing-model.md`](./docs/proposals/subject-indexing-model.md)).

**What a V1 still waits for** is evidence, not code: the pre-registered
open-world run of person reconciliation on a large authority extract
([`docs/eval/person-reconciliation-open-world.md`](./docs/eval/person-reconciliation-open-world.md)),
an independently annotated corpus ([`docs/eval/annotation/`](./docs/eval/annotation/README.md)),
and a supervised pilot on an institution's own corpus. The maturity of each
behaviour (experimental, validated on a corpus, qualified) is in
[`docs/roadmap-2026-2027.md`](./docs/roadmap-2026-2027.md).

---

## Installation

No release is published yet: until the `v1.0.0` tag, build the jar from a
checkout (below). A release will attach `palomar-<version>-standalone.jar`,
its `.sha256` and its SBOM (`palomar-<version>.cdx.json`, CycloneDX: the
libraries the jar holds). It needs only Java 21+:

```bash
sha256sum -c palomar-<version>-standalone.jar.sha256
java -jar palomar-<version>-standalone.jar convert record.xml --from marc21 --to ntriples
```

Every verb of the CLI below runs the same way. Its output is UTF-8 whatever
the locale. A run manifest (`--manifest`) names the jar's version, commit and
libraries. To build the jar from a checkout: `clojure -T:build uber` (in a
sandbox that cannot reach Clojars: `clojure -T:build uber :aliases
'[:sandbox]'`); `dev/release/jar-smoke.sh` checks it as CI does.

## Development

### Requirements

- Java 21+
- Clojure CLI (https://clojure.org/guides/install_clojure)
- clj-kondo and cljfmt (installed via `:lint` / `:fmt` aliases)

### CLI

```bash
# Convert a source document to a target serialisation through the LRMoo pivot.
# The converted document goes to stdout; the loss report (ADR 0015) to stderr.
clojure -M:run convert path/to/record.xml --from marc21 --to linked-art

# Stream a large flat MARC dump in bounded memory, writing to a file (WP-7).
clojure -M:run convert big.xml --from marc21 --to ntriples --stream --out out.nt

# Validate against the canonical rules; exits non-zero on failure (CI gate).
clojure -M:run validate path/to/record.xml --from marc21 --policy errors-and-warnings

# Check an institutional profile (WP-6); non-zero under the acceptance threshold.
clojure -M:run conformance path/to/record.xml --from intermarc --profile intermarc

# Other verbs: report (X→Y loss only) · inspect (the parsed floor + minted entities)
#   · reconcile (agents by authority id, ADR 0018) · apply-repairs (curate :proposed)
clojure -M:run report path/to/record.xml --from marc21 --to dc

# Audit a conversion against its own output, both ways (ADR 0065): what is lost,
# moved or invented. Exit 0 when faithful, 1 when flagged, 3 when the output
# cannot be read back.
clojure -M:run audit path/to/record.xml --from marc21 --to turtle

# Publish: refuse a fact that names no source (nothing is written), and name the
# minted nodes under the institution's IRI instead of urn:palomar:.
clojure -M:run convert record.xml --from intermarc --to ntriples --require-provenance --base-iri https://data.example.org/id/

# MARC 21 for a catalogue: the time the records are loaded is their 005, which the
# national level requires and a BnF record does not state (ADR 0246).
clojure -M:run convert record.xml --from intermarc --to marc21 --transaction-time 2027-01-01T12:00:00

# Entity ids, scheme 2 (ADR 0066): map an old (scheme 1) IR's ids onto a
# re-import's, as TSV; --migrate writes the old IR on the new ids, its curation
# decisions with it.
clojure -M:run ids-map old.edn new.edn
clojure -M:run ids-map old.edn new.edn --migrate > migrated.edn
# A re-import that splits one old id into several (an Expression once shared by
# records, ADR 0071): map each record's ids, old onto new; exit 1 if an old
# record has no re-imported one.
clojure -M:run ids-map old.edn new.edn --by-record > by-record.tsv

# Carry a curator's decisions onto a re-import (ADR 0067); exit 1 if one is not applied.
clojure -M:run carry-decisions curated.edn reimported.edn > carried.edn

# Reconcile agents against an authority file or index. Every mention is decided
# on the authority numbers its record states, else on its name, dates and events
# with a Fellegi-Sunter model (ADR 0058, 0210); --engine historical matches the
# floor's names alone, as Palomar did by default before. explain says why one mention was decided so; clusters groups
# the mentions into persons. --format edn writes what palomar.api returns.
clojure -M:run reconcile records.xml --from intermarc --authorities auth.xml
clojure -M:run reconcile explain records.xml --from intermarc --authorities auth.xml --mention '[:bnf/cb123 "700" 0]'
clojure -M:run reconcile clusters records.xml --from intermarc --authorities auth.xml

# The default engine finds candidates by lanes (ADR 0060). --lanes name
# is the default. --lanes name,identifier also reads the ids a mention states
# (INTERMARC $1, MARC21 $0 and $1, UNIMARC $o, LIDO actorID, EAC-CPF entityId
# and otherRecordId) against the authorities' ids: a VIAF or Wikidata id finds
# a candidate, which the names and dates then weigh. Whatever the lanes, the BnF
# ($3), ISNI, GND and LCNAF numbers a mention states decide first (ADR 0210):
# the same number is proposed, another number never is. explain then says which lane found
# each candidate, and what the identifier lane reports.
# The historical engine reads the name lane alone.
clojure -M:run reconcile records.xml --from intermarc --authorities auth.xml --lanes name,identifier
clojure -M:run reconcile explain records.xml --from intermarc --authorities auth.xml --mention '[:bnf/cb123 "700" 0]' --lanes name,identifier

# List the supported source and target formats
clojure -M:run formats
#  from: dc eac-cpf ead edn iiif intermarc intermarc-ng lido marc21 mods oai unimarc
#  to:   crm crm-only dc edn iiif jsonld linked-art marc21 marc21-archival
#        marc21-authority marc21-fonds marc21-object mods nquads ntriples prov
#        trig turtle
```

(In a Clojars-restricted sandbox, prepend `:sandbox` — `clojure -M:sandbox:run …`.)

### Common tasks

```bash
# Run the full test suite (unit + property + integration)
clojure -M:test

# Run only one category — useful for fast iteration
clojure -M:test/unit
clojure -M:test/property
clojure -M:test/integration

# Lint
clojure -M:lint

# Format check
clojure -M:fmt

# Format fix
clojure -M:fmt/fix

# REPL with the test paths and test.check on the classpath
clojure -M:dev
```

CI runs the first three on every push and pull request.

### Restricted networks (Clojars unreachable)

Some environments — notably the Claude Code web sandbox — block Clojars but
allow Maven Central and GitHub. The `:sandbox` alias rewrites Clojars-hosted
dependencies (Malli and its transitive deps) to git coordinates so that local
testing works there. Chain it with `:test`:

```bash
clojure -M:sandbox:test
```

Normal local development and CI use the unaliased path. See
[ADR 0006](./docs/adr/0006-deps-resolution-and-sandbox.md).

### Continuous integration

Every push and pull request triggers `.github/workflows/ci.yml`:

- `clj-kondo --lint src test`
- `cljfmt check src test`
- `clojure -M:test`

Runs are parallelized across a Java matrix (Temurin 21 and 24). Concurrent
runs on the same branch (other than `main`) cancel each other to keep CI
turnaround tight. Dependabot tracks GitHub Actions versions weekly.

An **Installable jar** job builds the uberjar with its SHA-256 and SBOM, then
runs it outside the checkout on a fixture (`dev/release/jar-smoke.sh`).

After the test matrix passes, two follow-up jobs run on a single Java
slice:

- **JUnit XML** — runs `clojure -M:test/junit`, uploads
  `target/junit/junit.xml` as an artifact, and uses
  `EnricoMi/publish-unit-test-result-action` to render the per-test
  results in GitHub's check panel. The publish step uses
  `if: always()` so failing runs still surface their breakdown.
- **Coverage** — runs `cloverage`, uploads the report to Codecov via
  `codecov/codecov-action`, and also publishes it as the workflow
  artifact `coverage-report` (HTML + cobertura XML) for offline
  inspection. A per-namespace text summary is mirrored to the run
  summary. The Codecov dashboard surfaces per-PR diff coverage and the
  status check; thresholds are configured in
  [`codecov.yml`](./codecov.yml) — currently `auto` for the project
  (no regression vs the base branch, with a 1% noise floor) and 80%
  for new code added in a PR.

Local equivalents:

```bash
clojure -M:test/junit  # produces target/junit/junit.xml
clojure -M:coverage    # produces target/coverage/index.html
```

Local coverage:

Note that cloverage is hosted on Clojars, so the `:sandbox` alias does
not proxy it. Local coverage runs require Clojars access; the JUnit
runner uses only Maven Central and works under sandbox.

A separate `release.yml` workflow runs on `v*` tag pushes: it re-executes
the full CI gate, builds and smoke-tests the jar, then drafts a GitHub
Release with auto-generated notes and the jar, its checksum and SBOM
attached, which a maintainer publishes manually.

### Branch protection (manual setup)

The "tests must pass before merge" guarantee is enforced server-side, not
in YAML. After cloning the repository on GitHub, enable a branch
protection rule for `main` under **Settings → Branches → Add rule** with:

- *Require a pull request before merging* — yes
  - *Require approvals*: 1 (or more if the team grows)
  - *Dismiss stale approvals on new commits*
  - *Require review from Code Owners* (uses `.github/CODEOWNERS`)
- *Require status checks to pass before merging* — yes
  - Required checks: `Test, lint, format (Java 21)` and
    `Test, lint, format (Java 24)`
  - *Require branches to be up to date before merging*
- *Require conversation resolution before merging* — yes
- *Require linear history* — yes (rebase / squash only, no merge commits
  in `main` history)
- *Do not allow bypassing the above settings*

Force pushes and branch deletion on `main` should be disabled.

---

## Roadmap

**The plan now** is [`docs/roadmap-2026-2027.md`](./docs/roadmap-2026-2027.md):
three levels of maturity (experimental, validated on a corpus, qualified),
what is guaranteed, heuristic or experimental, and the semantic work next.

**V1 was redefined in 2026** around a rich, **loss-aware** pivot grounded in
**LRMoo** (the object-oriented IFLA LRM, a CIDOC-CRM extension), for production
use at flagship institutions. That plan lives in
[`docs/roadmap-v1.md`](./docs/roadmap-v1.md), the record of V1: dependency-ordered work packages
(WP-0…WP-9) over an honest ~18–24-month horizon. The decisions behind it are in
[`docs/wp0-decisions.md`](./docs/wp0-decisions.md); the architecture is fixed by
ADRs [0013](./docs/adr/0013-lrmoo-rich-pivot.md)–[0019](./docs/adr/0019-conversion-directionality.md).

The hub-and-spoke shape: spoke importers / exporters (MARC21 · UNIMARC ·
INTERMARC · **INTERMARC-NG** · Dublin Core · MODS · IIIF · CIDOC-CRM / Linked Art)
↔ the **assertion IR (ground truth)** ↔ a **derived, typed LRMoo view** (a plugin,
never the core). Every conversion emits a measurable loss report.

As of 2026-06 (a milestone; the current inventory is in *Current status* above
and in [`docs/guarantees.md`](./docs/guarantees.md)), **eight source spokes
reached the LRMoo pivot and projected to ten targets**: the full MARC family (MARC21 / INTERMARC / UNIMARC) plus the
INTERMARC-NG **entity-relation** spoke (graph→graph, no inference, ADR 0019; a demonstration on one synthetic document, ADR 0208) and
DC / MODS / IIIF; targets span RDF (N-Triples · Turtle · JSON-LD), CIDOC-CRM,
Linked Art (validated against the official draft-2020-12 schema) and the floor
formats. Directionality follows role — spokes are bidirectional, the hub is a
target, and CRM→LRM is a *downcast* (ADR 0019). The plan now is
[`docs/roadmap-2026-2027.md`](./docs/roadmap-2026-2027.md).

**Scope reversal.** The original plan (below) deliberately deferred IIIF,
CIDOC CRM, Linked Art, and **deduplication**. The redefinition pulls them in:
cross-record Work clustering (WEMI derivation) is core to the rich pivot, and the
museum / presentation formats are first-class spokes. The forward compatibility
the original IR reserved — the qualified-value design,
[ADR 0011](./docs/adr/0011-fragments-for-qualified-values.md) — is what makes
this an **extension, not a rewrite**: the Sprint 0–6 substrate stands.

Still out of V1 scope: LLM integration, a web UI, persistent storage, and a live
query engine.

<details>
<summary>Superseded original twelve-sprint plan</summary>

| # | Theme |
|---|---|
| 0 | Foundations |
| 1 | Canonical model (Malli schemas, EDN round-trip) |
| 2 | Rule DSL (schema, compiler, pattern matcher) |
| 3 | Runtime (rule execution, provenance merging) |
| 4 | Pass pipeline and diagnostics |
| 5 | Generic shape adapter (JSON + XML with mapping rules) |
| 6 | Canonical vocabulary plugin |
| 7 | Dublin Core plugin (XML/JSON in, JSON-LD out) |
| 8 | CSV institutional adapter + MARC-XML-lite subset |
| 9 | Repair phase and human workflow (`apply-repairs`) |
| 10 | CLI and UX |
| 11 | Hardening and performance baseline |
| 12 | Documentation and v1.0.0 release |

Sprints 0–6 landed and form the substrate; 7–12 are superseded by the
work-package plan above.
</details>

---

## Design principles

1. **Small core, clear boundaries.** The core knows structure, not content.
2. **Data over code.** Rules are EDN. Pipelines are EDN. Mappings are EDN.
3. **Explicit over implicit.** No fixpoint, no magical dispatch, no globals.
4. **Provenance is not optional.** Every assertion answers "where did you
   come from?"
5. **Diagnostics are data.** Validation failures are attached to subjects,
   not thrown as exceptions.
6. **Plugins connect, they do not replace.** The core can stand alone.
7. **No AI at the foundation.** Future assistance is a module; it never
   replaces rules or the IR.

---

## Contributing

The full contributor workflow lives in [CONTRIBUTING.md](./CONTRIBUTING.md):
branch naming, PR review checklist, ADR discipline, code-quality bar,
and the predicate-stdlib growth rule.

Suspected vulnerabilities go through [SECURITY.md](./SECURITY.md), not
public issues.

User-visible changes are tracked in [CHANGELOG.md](./CHANGELOG.md), in
the [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) format.

---

## License

Palomar is licensed under the **Apache License, Version 2.0** — see
[LICENSE](./LICENSE) for the full terms and [NOTICE](./NOTICE) for the
copyright line.

Third-party material redistributed under `test/fixtures/` keeps its own
licence; each fixture directory's `README.md` names its source and licence.
