# 0090 — Iconographic vocabularies as concept schemes

- Status: Accepted
- Date: 2026-12-22
- Extends: [ADR 0056](./0056-who-did-what-and-what-it-shows-are-rules.md)
  (which IRIs name an Iconclass concept)

## Context

A subject carries an IRI and a label ([ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)).
Palomar knows nothing else of the vocabulary the IRI belongs to. To say a
subject in another vocabulary, two more things are needed: whether two IRIs
name one concept, and what is broader than a concept.

The vocabularies differ in kind (`docs/iconography/revue-scientifique.md`).
Most are published as SKOS. Iconclass is a grammar: a base, names, a key.
Its published data (commit 0595358b0e6e) lists 40 716 base notations; with
their keys, 1 346 423. Its editors advise against enumerating the keyed ones
in SKOS, and a cataloguer may write a name the schedules do not hold.

## Decision

1. **A concept is named by a canonical IRI.** A data file
   (`resources/palomar/vocab/iconography/schemes.edn`) gives, for twelve
   vocabularies, the IRI Palomar writes and the other forms met. An IRI of no
   known vocabulary is itself.
2. **One interface, two readers.** A scheme answers `concept`, `broader`,
   `ancestors`, `by-label`. It is read from SKOS (RDF/XML or N-Triples), or
   from Iconclass's own files.
3. **An Iconclass notation is looked up, not enumerated.** The base notations
   and the key sets are held; a notation is parsed, then is `:listed`,
   `:keyed` (a base with a key it takes) or `:named` (a name of the
   cataloguer's own); else it is unknown.
4. **What is broader is read off the syntax**, then held to the nearest
   notation the schedules list.
5. **A doubled letter is not under its single one.** The files list `25FF`
   (fabulous animals) under `25F` (animals), but doubling means a woman, a
   fabulous thing, a variant or an opposite by division. `counterpart` names
   the single letter's notation; `broader` does not give it.
6. **Vocabularies are files the caller gives.** The engine opens no
   connection. The repository holds one extract, Iconclass's (CC0), for the
   tests.

## Alternatives considered

- **Every keyed notation as a SKOS concept.** Thirty times the size, and still
  without the names a cataloguer adds.
- **The files' own lists of children.** They agree with the syntax except on
  the doubled letter, where they would make goddesses a kind of god.
- **iconclass.org's service.** A run would depend on it, and on its version.

## Consequences

- All 40 716 base notations are read and written back unchanged. Of the
  1 346 423 published, 39 800 are found listed, 1 306 531 keyed, 40 named and
  52 unknown.
- Reading Iconclass takes a few seconds, once a run.
- A vocabulary with ids of its own form needs a line of data; one that is
  neither SKOS nor Iconclass needs a reader.
- An ARK or a Q-number says nothing by its form alone, so a word in a table is
  an id only when the scheme holds it (ADR 0092, decision 7).
