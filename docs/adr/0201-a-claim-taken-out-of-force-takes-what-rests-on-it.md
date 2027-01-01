# 0201 — A claim taken out of force takes what rests on it

- Status: Accepted
- Date: 2027-01-01
- Extends: [ADR 0005](./0005-status-model.md), [ADR 0023](./0023-justifications-and-status-at-export.md),
  [ADR 0028](./0028-curation-decisions-as-annotations.md)

## Context

One thing read in a source stands on the record several times: the native
value, the canonical claim, and what a projection copied from it (the
Manifestation's title). A decision changed one of them. A superseded title
was corrected in Dublin Core and MODS, and still stated, as a fact, in
RDF and Linked Art, in seven source formats.

## Decision

A derived claim is no more in force than what it was derived from.

1. **What rests on a claim** is found from what the IR holds: a claim of a
   later stage (`model/stage`: native, floor, projection) that cites the same
   place in the source or the claim's fragment; that states its text, or part
   of it, from a place around or inside it (a subfield and its field); or that
   states its text and cites nothing. One whose text another claim of the
   floor in force still states does not rest on it alone, nor does a link to a
   node whose fragment holds a replacement for the withdrawn value.
2. **`supersede`** does the correction whole: a derived claim that states the
   very text of the old one is superseded by the same claim of the new text,
   at the status it had. Any other that rests on it (a date's bounds, an
   actor's link) goes to `:needs-review`. Each is a transition and an
   annotation. In-force claims that still state the old text (the native
   value, another field) are returned as `:still-stated`. Superseding a
   native value corrects its readings and their copies.
   A part of a statement and a subdivision of a subject are readings of the
   native value of their subfield, and so is a text that joins it to others of its
   field (`Hugo, Victor`): each is the same claim with the new text in its place.
3. **A rejection** sends what rests on the claim to review, likewise named.
4. **An export** applies the same rule to any record, whoever set its
   statuses: what rests on an out-of-force claim is withheld, each with a
   loss. So is, for a target of facts, a native value whose reading was
   withdrawn, alone or as a field of a structured one (LIDO's actor, event):
   the object exporters state them. The EDN pivot is written as
   it is. What a curator accepted afterwards stands. A target of facts also reads
   the fields of the source, for a subfield beside a claim: as the decisions leave
   them (`curate/as-decided`), which the record itself does not change. The audit
   holds the output against the record so decided, and asks a loss that names each
   claim withheld.

`supersede` keeps the provenance its caller gives, names its step as `:rule`
and, where none is given, `:repair` as the `:pass`: a correction passes
`:require-provenance?`.

## Alternatives considered

- *Recording the premises of each derived claim* (`:derivation`): exact, and
  the better end state. Every projection would have to write them, and a
  document already written has none. The rule above needs no new field; were
  premises recorded, only the definition in `curate/dependants` changes.
- *Projecting again after a decision*: the projections are not pure functions
  of the floor in force (they read natives, and statuses each its own way),
  and would undo decisions taken on their output.
- *Refusing to supersede a claim something rests on*: every title is one.

## Consequences

- The rule errs towards review: two facts read in one place (a date and a
  place of one coded field) are both held when one is withdrawn, unless a
  floor claim in force states the second in its own words; a corrected date
  keeps its text and loses its bounds until they are reviewed.
- LIDO's Linked Art and the object target read native values. After a
  correction of a floor claim they write neither the old value nor the new:
  the native value is the one to correct.
- It misses a derived claim that cites no place, or only one around the
  claim's, and rewrites the text. Superseding every floor text of thirteen
  records of seven formats left no such claim in N-Triples.
- An entity's id still hashes the text it was minted from: it is opaque, and
  does not change with a correction.
