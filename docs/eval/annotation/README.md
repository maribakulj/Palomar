# An independently annotated corpus — protocol and template

Every gold set Palomar has been measured on so far was labelled by the
person who built the engines, by a rule written for the purpose (N3's
labelling rule, O5's hand rule). The labels are careful, but they are not
independent of the engines' author, and they come from one kind of
institution, a national library. This directory gives what a corpus
labelled by **other people**, across **libraries, museums and archives**,
needs before anyone starts: the template each annotator fills, and the guide
that settles their disagreements ([`disagreement-guide.md`](./disagreement-guide.md)).

The annotation itself is human work. Nothing here is annotated yet.

## Who annotates

- **Two annotators per mention**, working apart. Neither has built,
  tuned or evaluated a Palomar engine, and neither sees any engine's output,
  score or candidate list while annotating.
- **An adjudicator**, a third person, settles each disagreement after both
  files are complete, by the guide. The adjudicator may have built the
  engines; the agreement figures are computed before adjudication.
- Each annotator signs their file with an id (`annotator`: `A1`, `A2`, …);
  the mapping from ids to persons is kept outside the repository.

## What is annotated

- **Corpora**, chosen and written down before any engine is run on them,
  at least one from each kind of institution:
  - a library: catalogue records (INTERMARC, MARC21, UNIMARC), their 1XX and
    7XX fields and the names their statements of responsibility give;
  - a museum: LIDO records, the actors of their events;
  - archives: EAD finding aids and their EAC-CPF agents, the names their
    control access and their biographical notes give.
- **Mentions**: every agent occurrence Palomar reads (`palomar.mentions`),
  one row each, its `mention_id` the occurrence id. The sample is drawn by a
  seeded rule (for example, the first `n` records of each corpus by the
  SHA-256 of a salt and the record id), never by looking at the names.
- **The authority file** each corpus is annotated against is named per
  corpus (the BnF for a French library, the GND, ULAN or a museum's own
  agents file for a museum, the archive's EAC-CPF and national authorities
  for archives). An annotator may search it freely, by any means.

## The template

`template.tsv`: tab-separated, UTF-8, the header first, one row per mention
and annotator. Its two rows are examples (their ids say so); delete them.

| column | what |
|---|---|
| `mention_id` | the occurrence id, as given to the annotator |
| `record_id` | the record the mention is in |
| `corpus` | the corpus's short name (`library-bnf`, `museum-…`, `archives-…`) |
| `format` | the source format (`intermarc`, `marc21`, `lido`, `ead`, `eac-cpf`, …) |
| `field` | where the mention is: the tag, the LIDO event and role, the EAD element |
| `text` | the name as the record gives it, transcribed exactly |
| `context` | what the annotator was shown: title, date, the event, the unit |
| `annotator` | the annotator's id |
| `decision` | `link`, `none`, `unsure` or `not-an-agent` (below) |
| `authority_id` | the authority record's IRI, for a `link` only |
| `confidence` | `certain`, `probable` or `uncertain` |
| `rule` | the rule of the guide the decision rests on (`R1`…`R9`) |
| `evidence` | in a few words, what decided: the title, the dates, the role, a note |

The decisions:

- **`link`**: the mention names the person, family or group the authority
  record describes. Give that record's IRI.
- **`none`**: the authority file has no record for whom the mention names,
  after a search.
- **`unsure`**: there is a record that may be the one, or several, and what
  the record says does not decide. Name the candidates in `evidence`.
- **`not-an-agent`**: the occurrence names no agent (a place, a work, a
  publisher's address read as a name, a subject that is a concept).

`palomar.eval.annotation` reads a file (`read-annotations`, which refuses
another header), checks each row (`problems`: a link with no authority, an
authority with no link, an unknown decision or confidence) and compares two
annotators (`agreement`).

## The order of work, each step committed

1. The corpora, the sampling rule, the authority files and the annotators'
   ids are written in a protocol file and committed before any mention is
   drawn.
2. The mentions are drawn and given to each annotator as a template with
   the first seven columns filled.
3. Each annotator fills their file alone. Both files are committed, with
   their SHA-256, before either is read by the other or by the adjudicator.
4. `agreement` is computed and reported: mentions both annotated,
   agreements, disagreements by kind, Cohen's kappa on the decision, and the
   share of mentions both linked whose authority agrees.
5. The adjudicator settles every disagreement by the guide, in a third
   file of the same template (annotator `ADJ`), each row's `rule` naming the
   guide's rule and its `evidence` citing both annotators. The two original
   files are never edited.
6. The adjudicated file is the gold. A test then pins its counts and
   SHA-256, as the eval benchmarks do.

## What it is for

The promotion policy ([`../model-promotion.md`](../model-promotion.md),
section 1) decides on this corpus once it exists. Its agreement figures are
also the ceiling no engine can be said to pass: where two careful people
disagree on a kind of mention, an engine's error there is not clearly an
error.
