# 0071 — The responsibility a source attests is kept apart from its interpretation

- Status: Accepted
- Partially superseded by: [ADR 0220](./0220-the-main-author-made-the-whole-an-added-entry-a-part.md) (decision 2, for the MARC family)
- Date: 2026-12-20
- Amends: [ADR 0069](./0069-the-creator-is-the-actor-of-a-creation.md)
  (who carries out the creation),
  [ADR 0070](./0070-the-record-s-own-expression-is-stated.md) (decision 4,
  the translator; the migration of the ids it changed)
- Follows: the independent review of 2026-12-20 (items R12–R14, R1)

## Context

ADR 0069 and 0070 made a record's creators the actors of the creation of
its Work or of its Expression. Who was a creator was read from the field
alone: a MARC21 100, a UNIMARC 700, an INTERMARC 100. The relator the
source attests (`$4`, a MARC21 `$e` term) was read only to tell two
occurrences of a name apart, and the floor did not keep it. The review of
2026-12-20 ran three records and found each published as faithful:

- a 100 `$4 trl` was proposed as the creator of the Work;
- a 100 `$4 edt` carried out the creation of the Expression, as an author
  does;
- a 100 with no relator and a 700 `$4 trl`: the author was proposed as
  the Work's creator, but the translator, named, created nothing.

Two statements were fused. What the source says the agent did (an editor,
a translator) is a fact of the record. That this responsibility makes the
agent the creator of an LRMoo Work or Expression is Palomar's reading of
it, which may be uncertain or wrong. Fusing them lost the first whenever
the second did not fit, and gave the second a certainty it does not have.

The review also asked what becomes of the ids ADR 0070 and the 003 change
(review item R1) altered: an old shared Expression is several new ones, and
`ids-map`, which pairs one id with one, cannot say so.

## Decision

1. **The attested responsibility is kept on the floor.** Each relator an
   agent occurrence of a MARC-family record attests is asserted on the
   agent's canonical fragment as `:canon/relator`, evidenced by its field
   (`palomar.plugins.relators`), whatever the creation makes of it. The code
   is MARC21's (`aut`, `trl`, `edt`; a `$e` term through the Library of
   Congress relator terms). A UNIMARC or INTERMARC code is MARC21's where
   Palomar states the equivalence (the author, `070`/`0070` → `aut`; the
   translator, `730`/`0680` → `trl`), else it stays in its own scheme
   (`unimarc:340`, `intermarc:0440`): no crosswalk is guessed. `:canon/role`
   keeps saying where the record puts the agent (a 100 is `:creator`).
2. **The creation is interpreted from the relator.** An author is an
   occurrence attesting an author relator (`aut`, `cre`), in whichever
   field, or a creator's occurrence attesting none. A translator is one
   attesting `trl`. An author creates the Work or the Expression as ADR
   0069/0070 say; a translator creates the record's own Expression (an F28,
   as sure as R4: stated), and the text's authors then create the Work (as
   sure as R4 and R3), as ADR 0070 decision 4 had it; an occurrence
   attesting any other relator carries out no creation. Linked Art's
   `created_by` on the text reads the same: the translators of a
   translation, else the authors.
3. **What a target cannot write of the relator is declared.** MARC21 writes
   a MARC21 code as the agent's `$4` and declares any other lost; DC, MODS
   and the RDF targets declare the relator lost (an RDF graph has room for
   it, in a role on the activity; Palomar does not write it yet).
4. **The audit checks the interpretation.** The fidelity audit flags a
   creation an RDF or Linked Art output states whose actor the record's
   relators do not make its creator (`:misattributed`): a Work's by a
   non-author, an Expression's by an agent that is neither an author nor,
   in a translation, a translator. The re-import audit compares relators
   agent by agent: a relator written on another agent is flagged.
5. **A split identity is migrated by record.** `palomar ids-map <old>
   <new> --by-record` (`ids/record-map`) aligns each old record with its
   re-import (by id, else by its MARC21 001 and 003) and pairs, within
   each, the record id, its Manifestation, the Expression it embodies and
   the Work that realises it: one line per old id and record, so that an
   old Expression shared by several records (before ADR 0070) maps onto
   each record's own, and an old MARC21 record id read from the 001 alone
   onto its id with the 003. `ids-map` stays the tool of a change of id
   scheme (ADR 0066), one id for one.

## Migration

- **Expressions (ADR 0070).** An Expression keyed by creator and title
  was shared by every record of that author and title; it is now one per
  record, keyed by the record. A consumer holding the old IRI follows it,
  record by record, with `ids-map --by-record`; no `owl:sameAs` is written
  for it, since the old node is not the same as any one new node.
- **MARC21 record ids (review item R1).** A record with a 003 is now
  `:marc/o<003>-<001>-h<digest>`; one without keeps `:marc/r<001>`. Its
  Manifestation, keyed by the record, changes with it. Two old records that
  shared an id (same 001, two 003) were one record's worth of ids: the table
  maps that id onto both.
- **Curation decisions.** A decision on a claim about a moved entity is
  carried with `carry-decisions` (ADR 0067), which finds each claim by its
  fingerprint in the re-import, not by its id.

## Consequences

- An editor, an illustrator or a translator named in a main entry is no
  longer published as an author; an added entry the source calls an author
  is a co-author; a translator named in a 700 creates the Expression.
- The relator survives every interpretation: an uncertain one is not
  written, and the relator stays on the floor and in MARC21.
- The Work key (ADR 0016) still reads the first creator by field: an
  editor in a 100 keys the guessed Work. The Work is a proposal; changing
  its key would move every Work id, and is left to a decision of its own.
- A pure-CRM output writes an F28 and an F30 alike as E12 Productions:
  the audit checks its Work creations (E65 alone) only.
- MODS `roleTerm` is not read, so MODS cannot carry the relator back: it
  declares it lost rather than write what it cannot check.

## Alternatives considered

- **A full UNIMARC and INTERMARC relator crosswalk.** It would write
  MARC21 codes for every BnF relator, on equivalences Palomar has not
  checked; keeping the code in its scheme loses nothing.
- **Interpret every 1XX as the creator, and flag the relator.** That keeps
  the fused reading and only reports it.
- **Write the relator only in the creation.** An uncertain interpretation
  would then drop the attested responsibility with it, which is the defect.
