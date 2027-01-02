# 0275 — The order of a field says what goes with what

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0190](./0190-the-floor-carries-the-areas-of-the-description.md)

## Context

A field gives several titles, numbers or publishers one after the other, and a
qualifier, a subtitle or an address goes with the one it stands by: `$a Kleine
Suite $e op. 13 $b Improvisation $e op. 29b`, `$a X $b rectifié $z Y $b br.`. A
transcribed phrase (`distribué en France par Mindscape France`) was the name of
an actor. The audit compared an output with the statement that Palomar had
itself read, so that a field misread was written as it was read.

## Decision

1. A field of several titles is one statement per title, each with its subtitle
   and its parts. A field of two numberings is two statements.
2. A qualifier is of the number before it. A number its source says is wrong, and a
   13-digit number that begins neither with 978 nor with 979, is no ISBN: MARC 21
   `020 $z`, MODS `invalid="yes"`, and in words elsewhere.
3. An actor is stated only with a name. The function set before or after it is taken
   off; a phrase, or a statement of two names, is transcribed and names nobody. A
   distributor is in a 264 of its own. An address opens the group of the publisher after it.
4. A closing sign that is no mark of ISBD (`Dokeo +`) belongs to its title.
5. A second title field that repeats the title proper adds no 246.
6. The audit reads the source fields again, in their order, with tables of its own
   (`palomar.fidelity.reading`): a subtitle, a qualifier, an actor or a sign that
   the field does not give so is an error.

## Consequences

An output may have more title fields than before, and fewer actors. A publisher
named only in a phrase is found in the publication statement.
