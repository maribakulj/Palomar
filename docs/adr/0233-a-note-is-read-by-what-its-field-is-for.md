# 0233 — A note is read by what its field is for, and one on a copy is declared

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0009](./0009-mapping-schema.md) (what a combining rule may say)
- Extends: [ADR 0095](./0095-notes-in-the-rdf-view.md)

## Context

Of the BnF's note fields, 300 and a few more were read, all as general notes.
The tracks of a recording (INTERMARC 331, UNIMARC 464), its performers, its
place of recording and the references to it were declared lost.

## Decision

**A field is read when its meaning is established**: by the UNIMARC manual and
the Library of Congress's conversion tables, and for INTERMARC by the BnF's own
UNIMARC of the same record, field by field (`docs/eval/intermarc-unimarc-2026-12.md`).

**Kinds.** `:canon/note-kind` gains `:bibliography` (UNIMARC 320, MARC 21
504), `:production-credits` (322, 508), `:frequency` (326, 310), `:audience`
(333, 521) and `:system-requirements` (337, 538); `:credits` is also UNIMARC
323 and INTERMARC 313. MARC 21 writes and reads each in its field, MODS in its
element or `note/@type`. A general note stays one, by the same tables.

**A piece of the resource is a note of contents**: INTERMARC 331, `$a : $e
($l) / $j`, and UNIMARC 464. One note per piece: joined, they would not come
apart again. The BnF's UNIMARC drops the performers of `$j`; they are written.

**A field whose tag says more than its subfields keeps what it says.** The
date `19920214` of a 316 is a first broadcast. The note opens with the words
the BnF's own conversion writes: "Enregistrement : ", "Représentation : ",
"Première diffusion : ", "Source : ". Country codes and dates stay as coded.

| not read, declared by tag | why |
|---|---|
| UNIMARC 316, 317, 318; INTERMARC 393 | about a copy, or what the BnF holds |
| INTERMARC 314 of first indicator 3 | the BnF writes "Tournage", of 38 still images, a print of 1714 among them, and one film |
| INTERMARC 314 of blank indicator | its event is not told |
| INTERMARC 317 `$d`, 833, 880 | meaning not established |
| UNIMARC 325; INTERMARC 376 | another resource, the reproduction, described in full |
| UNIMARC 371; INTERMARC 385 | terms of access; a link |

**The mapping language** says it with data: a separator may close after its
part, a predicate may have its own separator between two of its values,
`:mapping/combine-anchor :any` reads a field that lacks the first subfield,
and `:mapping/label` opens the value. A subfield the source repeats with one
value is joined at each of its places.

## Consequences

- On the acceptance records (1375 INTERMARC, 1182 UNIMARC), 1909 of the 1968
  INTERMARC 3XX fields are read, where 987 were, and every UNIMARC one but the
  263 fields 316, the 6 of 325 and the 6 of 371; and the 657 fields 464.
- Dublin Core, RDF and Linked Art write a note without its kind, and declare
  it, as before.
