# 0075 — A subject is a qualified indexing assertion on the floor

- Status: Accepted (partially superseded by [ADR 0230](./0230-a-subject-says-what-its-field-says.md))
- Date: 2026-12-22
- Follows: `docs/proposals/subject-indexing-model.md` (proposal of
  2026-12-20, its eight questions answered as recommended)

## Context

No subject reaches the canonical floor. MARC21, UNIMARC, INTERMARC, MODS
and Dublin Core subjects are kept as native fields: a same-format
round-trip rewrites them, every other target declares them lost. That is
the first cause of declared loss on the BnF, LoC and DNB corpora. LIDO alone
models its subjects (ADR 0052). The proposal set out the five components
of an indexing assertion (its object, vocabulary, authority id, form and
relation), three options and eight questions.

## Decision

1. **A subject is `:canon/subject`**, a documentary field qualified on its
   fragment, as an agent is (option A):
   - `:canon/subject` — the heading as one string, the subdivisions after
     its main part joined by ` -- ` (`France -- History -- 1789-1799`);
   - `:canon/subject-kind` — what the main part names: `:topic`,
     `:person`, `:family`, `:corporate`, `:meeting`, `:work`, `:place`,
     `:period`, `:event` or `:genre`;
   - `:canon/subject-relation` — `:about` (what the resource is about),
     `:form` (what it is: a genre or form), `:depicts` (what it shows,
     reserved for LIDO);
   - `:canon/subject-scheme` — the vocabulary, a code of the Library of
     Congress's *Subject Heading and Term Source Codes* (`lcsh`, `rameau`,
     `gnd`); absent when the source names none;
   - `:canon/subject-id` — the authority id the source gives, as given;
   - `:canon/subject-subdivision` — one per subdivision, a structured value
     `{:order n :kind k :text t}` (kind `:topic`, `:place`, `:period` or
     `:form`): the heading stays one string, its parts stay ordered;
   - `:canon/subject-source` — the indexing agency, when the source states
     it (MARC21 `$5`).
2. **Status.** A subject transcribed from the source is asserted; one
   Palomar would infer is proposed. Nothing is inferred today.
3. **Scope.** In the WEMI view a subject is about, or is the form of, the
   record's own Expression (ADR 0070), which is asserted: `P129_is_about`
   for `:about`, `P2_has_type` for `:form`. The Work is proposed; a subject
   is not lifted to it.
4. **Nodes.** A subject with an authority IRI is that IRI's node; without
   one it is a node local to the record, labelled with the heading (as an
   agent, ADR 0063). A shared label makes no identity (ADR 0041); grouping
   two local subjects is a reconciliation proposal, not done here.
5. **Form and genre** are subjects of relation `:form` (MARC21 655,
   UNIMARC 608, MODS `genre`), not a separate field.
6. **LIDO keeps its own model** (ADR 0052) in this first step; bringing it
   onto `:canon/subject` will be its own decision.
7. **Measure.** A target that cannot say a component (Dublin Core: the kind
   and the scheme) writes the heading in its role and declares the
   component lost; the oracle counts the heading in role.
8. **Subjects are not agents.** A person or a body named as a subject
   (MARC21 600, 610) is never an agent occurrence of the record; no
   agent reading takes a subject field.

**What each format gives.** MARC21: 600 (`:person`, `:family` when the first
indicator is 3), 610, 611, 630, 647, 648, 650, 651, 653 (`:topic`, no
scheme: an uncontrolled term), 655 (`:genre`, `:form`); the main part is
the subfields before the first `$v $x $y $z`, which are the subdivisions
(form, topic, period, place); the scheme is the second indicator (0
`lcsh`, 1 `lcshac`, 2 `mesh`, 3 `nal`, 5 `cash`, 6 `rvm`, 7 `$2`); the id is
the first `$0`. UNIMARC: 600 (`:person`), 601 (`:corporate`, `:meeting`
when the first indicator is 1), 602 (`:family`), 604 and 605 (`:work`),
606 (`:topic`), 607 (`:place`), 608 (`:genre`, `:form`), 610 (`:topic`,
uncontrolled); the subdivisions are `$j` form, `$x` topic, `$y` place, `$z`
period; the scheme is `$2`, the id `$3`. MODS: `subject` (the first child
names the kind, `topic`, `name`, `titleInfo`, `geographic`, `temporal`,
`genre`; the following children are its subdivisions), `@authority`,
`@valueURI`; `genre` is a subject of relation `:form`. Any other 6XX
(MARC21 656 to 658, 689; UNIMARC 615 to 699) stays native, declared lost
as before. INTERMARC is not read until its 6XX fields have been checked
against the BnF's INTERMARC reference: its tags do not follow UNIMARC's.

## Consequences

- A subject crosses formats: MARC21, UNIMARC, MODS in, MARC21 and MODS out
  (step 1), then Dublin Core, the RDF view and Linked Art (step 2).
- The re-import audit compares a subject with its kind as its role, and a
  scheme, an id or a subdivision with its heading, as a relator with its
  agent (ADR 0071): a kind changed or a scheme moved to another subject is
  flagged.
- No existing id changes; subject nodes are new.
- Subdivision kinds a target cannot write (DC) are declared lost with the
  kind.

## Alternatives considered

- **An attribution event per subject** (option B): faithful to the nature of
  indexing, but none of the eleven campaign sources says who indexed or
  when; the event would be empty, and Linked Art and the flat formats have
  no counterpart.
- **A native structured value per format** (option C): n × m mappings
  instead of n + m, and the re-import audit could not compare two formats.
- **The subject on the Work**: the more exact reading, but the Work is
  proposed (ADR 0070), so the published output would again hold no subject.
- **One facet per subdivision**: loses the order that makes a heading's
  meaning; the facets can be derived from the heading, not the reverse.
