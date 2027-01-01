# 0070 — The Expression a record carries is its own, and stated

- Status: Accepted
- Partially superseded by: [ADR 0221](./0221-the-author-of-a-work-is-not-the-maker-of-its-translation.md) (the author of a translation whose translator is not coded)
- Date: 2026-12-19
- Amends: [ADR 0069](./0069-the-creator-is-the-actor-of-a-creation.md)
  (which event the creator carries out, and how sure it is),
  [ADR 0013](./0013-lrmoo-rich-pivot.md) and
  [ADR 0016](./0016-wemi-derivation.md) (the floor's Expression, the
  INTERMARC record without a Work link)
- Follows: [ADR 0041](./0041-resemblance-identity-shared-node.md)
  (resemblance is not identity)

## Context

ADR 0069 made a record's creators the actors of the creation of its Work,
as sure as the links from the Manifestation to that Work. The scale
campaign of 2026-12 measured what that gave the published graph (facts
only, the export's default):

- of 200 BnF INTERMARC records, 90 name their author (a 100 with its
  authority link `$3`) and none received a Work or an Expression: the
  enriched derivation needs the 145 `$3` Work link, and without it minted
  the Manifestation alone, with no fallback;
- the floor projection (MARC21, UNIMARC) mints a Work and an Expression,
  both keyed by the creator's name and the title, every link proposed, so
  the creation was proposed too: the author of 0.0% of Library of Congress
  records was in role in the published N-Triples.

Two claims were mixed in "proposed". That this Manifestation embodies *an*
Expression is no guess: LRMoo has every Manifestation embody one, and the
record says who made the content it carries. That this Expression is *the
same* as another record's, because the creator's name and the title agree,
is a guess, and ADR 0041 already says resemblance is no identity. The floor
keyed its Expression by that resemblance.

## Decision

1. **The Expression a Manifestation embodies is the record's own.** The
   floor projection keys it by the record and its title (and its one stated
   language), as it already did for a record with no creator, and states R4.
   An INTERMARC record without a 145 `$3` link gets the same Expression,
   keyed the same way, R4 stated. A 145 `$3` link still names a shared
   Expression, stated (ADR 0016).
2. **The Work stays the guess.** Keyed by creator and title, it clusters
   editions; its R3 to each record's Expression is proposed, as before. An
   INTERMARC record without a Work link gets one keyed by its author (the
   100 `$3`, else its name) and its transcribed title, proposed.
3. **The creators carry out the creation of the record's Expression** (an
   F28 Expression Creation, R17), as sure as R4: stated. Where the source
   states the Work too (R3 asserted), the creation is the Work's (F27, R16),
   as ADR 0069 has it.
4. **A translator stated changes the Expression's maker.** When an
   occurrence of the record carries the translator's relator (`trl` in
   MARC21, `0680` in INTERMARC, `730` in UNIMARC), the Expression is the
   translator's, not the author's: the author's creation is the Work's, as
   sure as R4 and R3 (proposed on the floor), and none is written without a
   Work.

## Consequences

- The published graph names the author of a record whose Work it cannot
  identify, through the record's own Expression.
- Two editions of one text no longer share an Expression on the floor;
  they share a proposed Work. Clustering is measured on Works
  (`docs/eval/bibr-work-clustering.md`), which keep their keys.
- An INTERMARC record without a Work link now has a proposed Work, so its
  ISNI-identified Person (ADR 0046) is minted for it too.
- The author of a translation whose translator is not coded stays the
  Expression's maker in the graph: the record does not say otherwise.

## Alternatives considered

- **Publish proposals by default.** It would publish every guessed Work and
  every guessed identity with the author, and undo the status policy the
  export enforces.
- **Fall back to the floor projection alone.** The author would reach the
  graph only with proposals, as in MARC21.
- **Keep the shared Expression and state its R4.** That would state, as a
  fact, that two records carry the same Expression because names and
  titles agree: the resemblance ADR 0041 refuses as identity.
