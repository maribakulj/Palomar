# 0159 — A name's form is written only where it is established

- Status: Accepted (partially superseded by [ADR 0248](./0248-the-form-of-a-name-is-read-from-its-heading.md))
- Date: 2026-12-30
- Amends: [ADR 0124](./0124-the-marc21-export-writes-the-indicators-a-source-states.md), [ADR 0132](./0132-a-marc-21-indicator-is-never-guessed.md), [ADR 0106](./0106-a-marc21-uncontrolled-name-is-a-contributor.md)

## Context

The first indicator of a MARC 21 100, 700, 600 (and 110, 710, 610) says the
form of the name. For a person, 0 means it is entered under a forename,
1 under a surname, and 3 means a family name. MARC 21 defines no blank
there. The final independent review (B5) found that the MARC 21 export
wrote every person from UNIMARC or INTERMARC with a blank first indicator.
That is invalid MARC 21, even though it was declared.

- The BnF's UNIMARC codes the form in the second indicator with the fill
  character `|`: of the 3 193 UNIMARC 700, 701 and 702 of the BnF
  corpus (`target/corpora/bnf-unimarc-bib`), none states a form.
- INTERMARC's indicators state none either.
- The LIDO object profile and the EAD archival profile wrote a 100
  or a 110 whose indicator was blank in LIDO and guessed in EAD (1 for
  every `persname`, 2 for every `corpname`).

## Decision

1. **What the structure establishes.** A person's form is read from the
   definitions of the source's subfields:
   - a numeration (UNIMARC `$d`, INTERMARC `$h`) gives 0, since MARC 21
     writes a numeration, `$b`, "only in a forename heading";
   - forenames given apart from the entry element (UNIMARC `$b`, "the
     remainder of the name, used when the entry element is a surname";
     INTERMARC `$m`, the forename) give 1. A numeration after a surname
     and its forenames is then an addition, `$c`.

   A UNIMARC form indicator that is coded is still taken first (ADR 0124),
   and a MARC 21 source keeps its own.
2. **Otherwise, a 720.** A name whose form no source states, nor its
   structure establishes, is written as a 720, an uncontrolled name, of its
   kind: first indicator 1 for a person, 2 for a name other than personal.
   It keeps its relators (`$e`, `$4`) and its authority (`$0`, defined in
   720 since 2023). It is never the main entry. The export declares it: a
   720 is read back as a contributor, and says no form. This covers
   persons and bodies from UNIMARC, INTERMARC, MODS and Dublin Core, LIDO
   actors (whose life dates are not written: a 720 has no `$d`), and EAD
   creators. A family's name keeps its 100 or 700 of first indicator 3.
3. **A 720 states its kind.** A MARC 21 720 of first indicator 1 or 2 is
   an occurrence of a person or of a group, and its `$0` and `$4` are read.
   A blank one states none and makes no mention, as before (ADR 0106). A
   MARC 21 source's 720 stays a 720.
4. **An authority record** has no uncontrolled name: its heading is a
   1XX. EAC-CPF does not state the form of a person's or a body's name, so
   its first indicator is written blank, and declared.
5. **Subjects.** A 600 has its form by the same structure. A 600 or 610
   whose form nothing establishes keeps a blank first indicator, declared
   (ADR 0132): a 653 of its kind would lose its scheme and identifier, and
   the subjects' read-back does not model it.

## Consequences

Measured on the first 300 records of the BnF UNIMARC and INTERMARC corpora
(`target/corpora`), before the change and after it:

| Fields written | UNIMARC before | UNIMARC after | INTERMARC before | INTERMARC after |
|---|---|---|---|---|
| 100 or 700 of a blank first indicator | 290 | 0 | 183 | 0 |
| 100 or 700 of first indicator 1 | — | 275 | — | 169 |
| 720 of a person | — | 70 | — | 14 |
| 720 of a non-personal name | — | 2 | — | 11 |

One name in two roles, neither of a stated form (a UNIMARC 700 and 702 of
"Bonnart"), is two 720s, which the MARC 21 reading merges into one
occurrence carrying both relators. The export declares one loss of role per
occurrence written as a 720 (ADR 0089), and the audit takes an occurrence
as written when the relators it alone attests among that name's
occurrences are read back on that name; a test drops the creator's 720 and
the audit still flags it.

The persons in a 720 are names that nothing settles: "Molière",
"Martial", "Boèce", "Bocquet", "P. G.". The blank 600 and 610 that remain
are 9 and 1 (UNIMARC), and 4 and 1 (INTERMARC). The blank authority
heading is a limit stated in the release note.
