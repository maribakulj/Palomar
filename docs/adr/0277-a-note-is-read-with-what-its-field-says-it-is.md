# 0277 — A note is read with what its field says it is

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0233](./0233-a-note-is-read-by-what-its-field-is-for.md)

## Context

The BnF has notes in fields that were declared lost or not read: theses (328), the
original of a reproduction (324), the provenance of a copy (317), the last number received by
legal deposit (341), filming (315), the words of an old imprint (260 and 270 `$r`).

## Decision

1. A thesis note is a kind of note: MARC 21 502, MODS `note type="thesis"`, a note
   in the other targets. The parts of the field are joined with ISBD's marks.
2. A field whose meaning the format defines and no standard field holds is a note that
   begins with what it is (`Provenance : `, `Poids : `, `Matière et technique : `).
   The words are the format's own.
3. The transcribed words of an old imprint are a note. The place, publisher and date beside
   them (`$e $f $d`) are its publication statement. When `$d` holds the place and `$e` the
   date, neither is read, and both are declared.
4. A place of filming is read only in a record of moving images.
5. A code with no published meaning is declared, and no meaning is guessed.
6. Who wrote an abstract (`éditeur`, `Electre`) is the assigning source of a MARC 21
   520, `$c`. The number the BnF gives the image of a cover (UNIMARC 856 `$u 309500`) is
   no URI: it is declared, and is the `$u` of no 856.
7. The form titles of INTERMARC 743 and the parallel series titles of 292 and 297 are read as
   those of 143 and 295, as the BnF converts them.

## Consequences

MARC 21 has 500s where it has narrower fields (340, 518) that would need the
source's text to be cut in parts it does not mark.
