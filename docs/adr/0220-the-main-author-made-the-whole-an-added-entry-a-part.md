# 0220 — The main author made the whole, an added entry a part

- Status: Accepted
- Date: 2027-01-01
- Supersedes: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md), decision 2, for the MARC family ("in whichever field")
- Amends: [ADR 0073](./0073-bnf-function-codes-are-read-through-the-published-lists.md) (INTERMARC 0590), [ADR 0199](./0199-every-named-agent-is-stated-in-its-function.md)

## Context

An agent with an author's relator, in whichever field, carried out the
creation of the whole. So the composer of a film was the creator of the film,
the author of the words that of a printed song, and the author named in a 700 of
a map that of the map. A UNIMARC 702 author was the creator as much as the 700.

The formats say more than the relator does. UNIMARC 700, 710 and 720 hold the
*primary* responsibility, 701, 711 and 721 the *alternative* one (who shares it
equally), 702, 712 and 722 the *secondary* one. A MARC 21 7XX is an added
entry, with nothing that tells a co-author from another author. INTERMARC has
one added entry, 700 or 710.

The BnF converts INTERMARC to UNIMARC, and 1 182 records of the corpus are
served in both. A 700 or 710 of an author's function becomes a 701 or 711 when
the main entry codes that function too (0070 beside 0070, and so 0310, 0312,
0530, 0590), and a 702 or 712 otherwise, with one exception in the corpus.

## Decision

1. The creator of a stated Work (F27), and of an Expression as a whole (F28),
   is a **main author**: the main entry, when it codes an author's function or
   none; a UNIMARC 701, 711 or 721 of an author's function; an INTERMARC 700 or
   710 whose author's function the main entry codes too, which is the BnF's rule.
2. Any other added entry of an author's function is a **part** of the creation,
   in its function, where the content is of a kind that function makes
   (`vocab/functions.edn`); else it is related to the resource (E13). It is
   never the creator of the whole, alone or with others. A MARC 21 co-author
   in a 700 is so stated: less than the truth perhaps, and not a falsehood.
3. INTERMARC 0590 (Développeur) is read as `prg`, as UNIMARC 635 is: the BnF
   converts it so in the 37 entries of the corpus that have it. Without it, one
   video game had two authors in UNIMARC and none in INTERMARC.
4. Linked Art's `created_by` reads the same rule (`authorship/resource-makers`),
   and the audit refuses any other actor.

MODS, Dublin Core, LIDO and the archival formats, which have no such fields,
keep ADR 0071's rule.

## Consequences

On the 1 182 shared records, the creators of the whole differed between the two
formats in 39, and differ in 6, where the two records themselves do (a code or
a field present in one only). No id changes: the F27 and F28 are keyed by the
Manifestation. An F28 that had no other actor is replaced by the same F28 with
a part, or by an E13.

## Alternatives considered

- **Call every author named in a 700 a co-author.** True of most texts, false of
  a film's composer and of a song's words; nothing in a 700 tells which.
- **Decide by the content alone.** A text's two authors would be told from a
  film's composer, and the secondary author of a UNIMARC 702, whom the
  cataloguer placed there on purpose, would be promoted.
