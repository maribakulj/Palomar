# Promoting an engine or a model to a default

What a reconciliation engine, a model or a model setting must show before it
becomes a default of Palomar, and where each candidate stands. Written for
the remediation of 2026-12 (item D4). On 2027-01-01 the engine default was
changed by the demotion rule (section 7): the historical engine fails the
safety criterion of O5.

A default is what a user gets without asking: the engine of `reconcile`
(`--engine`), the model of `--engine probabilistic` (`--model`), the
thresholds, gap and rules that model's file states, and the candidate lanes
(`--lanes`). `reconcile` reports its proposals and writes none of them into a
record (ADR 0209), but a user acts on what it reports.
So a default is chosen on evidence about the errors it makes in data it was
not built on, not on its development figures.

## The defaults today

| setting | default | other choices shipped | evidence |
|---|---|---|---|
| engine | `:probabilistic` (Fellegi-Sunter), since 2027-01-01 | `:historical` (token-set similarity ≥ 0.5, the distinct names of the canonical floor) | O5 external test: 0 false merges in 566 mentions; the Jaccard links more (recall 0.840 against 0.669) but makes 63 |
| model of `:probabilistic` | M2 (`resources/palomar/models/agent-match.edn`), 0.95 / 0.5, no gap | N3 (`agent-match-n3.edn`, 0.5 / 0.5, gap 12 bits, O4 rules) | O5 rule 3: N3 better than M2 on transcribed mentions, robustly; O5 rule 2: a gap of 6 bits changes nothing for M2 |
| lanes | the name lane | `:identifier` | none external: the lanes were measured on the development benchmarks only |

The O5 figures are in [`person-reconciliation-external.md`](./person-reconciliation-external.md).
O5 itself decided to change nothing ("No change in this lot") and left the
promotion to a review. This document is that review's rule.

## The criteria

A candidate (an engine, a model file, or a setting of one) replaces the
incumbent default only when **every** criterion below holds, each shown by
the evidence named.

### 1. A pre-registered external test

- The protocol is committed (its commit hash quoted) **before** the test
  data is fetched or labelled: corpora, construction, strata, engines,
  metrics and decision rules. Nothing in it changes after the fetch; what is
  added after the run is labelled as such (O5's "After the run").
- The engines are frozen by the SHA-256 of their model files and the
  fingerprint of their weights. The run refuses to start if one differs.
- The test data is external: corpora the candidate was not developed,
  fitted or tuned on. Each model goes through `refuse-in-sample!` with the
  pool and the mentions' keys.
- One run (`run-once!`, which refuses to run twice). The figures are
  reported as they come, including those against the candidate.
- The labels are made without the engines' output in view. When the
  independently annotated corpus exists (item E3: two annotators, an
  agreement measure, a disagreement guide), a promotion is decided on it.

### 2. Enough evidence

At least **100 linked mentions** and **20 persons** in the test, and at
least **20 no-match mentions** (mentions whose person has no entry in the
pool). Below these, every rule reads "inconclusive" and nothing is
promoted. A stratum with fewer than 20 mentions is reported, not decided on.

### 3. Intervals by person, not by mention

Mentions of one person are not independent, and a test is dominated by a
few persons (in O5, four persons hold 62 % of the linked mentions). Every
interval a decision reads is a **person-cluster bootstrap**: resample the
persons and the no-match names, 2 000 replicates, a seed fixed in the
protocol, 95 % percentile. Wilson intervals are reported, not decided on.

On those intervals:

- **Safety.** The candidate makes no more false merges than the incumbent,
  overall and in every decided stratum. The lower bound of its precision is
  at least **0.95**.
- **Gain.** The lower bound of the recall difference, candidate minus
  incumbent, is above **0.02**. A point estimate above 0.02 is not enough.
  A candidate that gains nothing in recall but makes fewer false merges can
  be promoted on safety alone if its recall difference interval lies above
  **−0.02**.
- **Robustness.** Leaving out any one person, then any one corpus, does not
  reverse the decision (O5's rule-3 analysis). A decision that rests on one
  person is not taken.

### 4. An open world

The pool holds distractors the test corpus did not choose: an extract of a
national authority file large enough that the true authority is not
guaranteed to be in it, and namesakes the corpus never mentions. A
closed-world result, where the right authority is always in the pool (O5:
generation recall 1.000 for every Fellegi-Sunter engine), is necessary but
not sufficient. The criteria of section 3 must hold on the open-world run
(item E1's protocol and harness), with the generation recall reported.

### 5. The cost of curation

The candidate's reviews per mention, and the share of reviews whose truth
is among the candidates, are reported next to the incumbent's. A candidate
that more than doubles the reviews per mention is promoted only if the
review says why the curators can absorb it.

### 6. A review, recorded

- An ADR proposes the change. It quotes the protocol's commit, the run's
  record (`run.edn` and its SHA-256), the figures of sections 2 to 5, and
  what the candidate gets wrong that the incumbent gets right.
- A person other than the candidate's author reviews it. At least one
  reviewer knows the catalogues (a cataloguer or curator), and checks by
  hand a random sample of 50 links the candidate makes and the incumbent
  does not, and 50 the incumbent makes and the candidate does not.
- The decision, either way, is recorded in the ADR.

### 7. The change itself

- The commit that promotes changes the default and nothing else, with its
  tests, the ADR index and a `CHANGELOG.md` entry under **Changed** that
  says the default changed and how to keep the former one.
- The former default stays selectable by its flag for at least one release.
- The run manifest already names the engine and the model's SHA-256: an IR
  made before and after the change says which produced it.

A default is **demoted** the same way: a pre-registered test whose safety
criterion fails for it (section 3) is enough to propose the change back.
This is what changed the engine: 63 false merges, no open-world run needed to
fail a safety criterion, and no claim that the new default gains recall.

## Where the candidates stand

| candidate | 1 pre-registered | 2 power | 3 intervals | 4 open world | 5 cost | 6 review | promotable |
|---|---|---|---|---|---|---|---|
| N3 model in place of M2, for `--engine probabilistic` | yes (O5) | yes: 519 linked, 106 persons, 47 no-match | yes: false merges 0 and 0; precision cluster bound 1; recall difference cluster interval [0.036, 0.359]; robust to one person or corpus left out | **no**: O5 is a closed world | yes: no reviews against 0.025 per mention | **no** | **no** |
| `:probabilistic` with N3 in place of `:historical` (the engine changed since, with M2: see section 7) | yes (O5) | yes | safety yes (0 false merges against 63); gain **no**: recall 0.830 against 0.840, difference interval [−0.271, 0.245], and the decision flips without one person | **no** | yes | **no** | **no** |
| M2 with a gap of 6 bits | yes (O5) | yes | no difference: same figures as M2 | **no** | same | — | no (nothing to gain) |
| the `:identifier` lane | **no** | — | — | — | — | — | no |

So the next steps toward any promotion are the open-world run (item E1), the
independently annotated corpus (item E3), and a review under section 6. The
N3 model is the nearest candidate.
