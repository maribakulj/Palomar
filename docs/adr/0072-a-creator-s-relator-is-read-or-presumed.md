# 0072 — A creator's relator is read, or the creation is presumed

- Status: Accepted
- Date: 2026-12-20
- Partially superseded by: [ADR 0180](./0180-a-function-palomar-cannot-read-presumes-no-author.md) (decision 2, the presumption of a code Palomar does not read)
- Amends: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md)
  (decision 2, who is an author)
- Follows: the E1 campaign of the review of 2026-12-20

## Context

ADR 0071 read an author from the relator its occurrence attests: `aut` or
`cre`, or no relator on a creator's field. Any other relator carried out no
creation. The rule was written against three records (an editor and a
translator in a main entry, a translator in an added entry); the campaign
ran it on 14 000 and found it too narrow in two ways.

- **A creator relator other than `aut`.** A composer (`cmp`), an artist
  (`art`), a cartographer (`ctg`), a photographer (`pht`) in a MARC21 main
  entry is the creator of the Work, as RDA says. ADR 0071 made them create
  nothing.
- **A code Palomar does not read.** ADR 0071 keeps a UNIMARC or INTERMARC
  code in its own scheme (`unimarc:350`, `intermarc:0220`) unless Palomar
  states its MARC21 equivalent, which it does for the author and the
  translator alone. Such a code is not "another relator": it is one whose
  meaning Palomar does not know. Reading it as "not an author" was a
  guess, the guess ADR 0071 meant to avoid. The campaign's UNIMARC corpus
  is mostly prints and scores (leader type `k` 1 980 records, `c` and `d`
  532): the main entry of 1 323 of the 1 327 records whose creator the
  oracle aligns attests such a code, and so does that of 543 of 1 152
  INTERMARC ones. Their creator went from the published RDF: 98.7 % of
  UNIMARC creators in role on 2026-12-17, 0.3 % after ADR 0071.

## Decision

1. **The creator relators are RDA's.** An author is an occurrence attesting
   a MARC21 relator of a creator of the Work: the author and the creator,
   and the other creators RDA names that have a MARC21 code (architect,
   artist, screenwriter, choreographer, composer, compiler, cartographer,
   designer, filmmaker, interviewee and interviewer, librettist, lyricist,
   photographer, painter, programmer, printmaker, sculptor;
   `agents/author-relators`). A contributor to an Expression (an editor,
   an illustrator, a translator, an engraver) is not one. A creator's
   occurrence attesting no relator is an author, as before.
2. **A code Palomar does not read makes a presumed author.** A creator's
   occurrence (a main entry) whose relators are all codes of another
   scheme is a presumed author (`agents/presumed-author?`). It carries out
   the authors' creation, with its part proposed: the P14 and the name it
   writes, and the event's link when no stated author shares the event.
   The published RDF (facts only) holds no presumed creation; the
   proposals do. Linked Art, which has no status, does not write it and
   declares the agent lost as a presumed author.
3. **The audit admits a presumed author** as the actor of the authors'
   creation (`fidelity/misattributed`). It reads an agent the floor does
   not hold (an INTERMARC added entry, which its mapping does not lift)
   from the source's occurrence, as the creation does.

## Consequences

- A score's composer and a map's cartographer create the Work again, in
  every MARC21 corpus; an illustrator or an engraver does not.
- The BnF's prints and scores have no stated creator in the published RDF:
  their creation is a proposal until Palomar reads the BnF function codes.
  The relator is kept on the floor and written back by UNIMARC and
  INTERMARC round-trips; MARC21 declares it lost.
- **Left to a decision:** a UNIMARC and INTERMARC function-code table,
  taken from the BnF's published list and checked code by code, would turn
  most presumed authors into authors or contributors. ADR 0071 rejected a
  crosswalk Palomar has not checked; this one would be checked against the
  source that defines the codes.

## Alternatives considered

- **Keep `aut` and `cre` alone.** Simple, and wrong for every non-textual
  creator.
- **Read an unread code on a main entry as an author, stated.** The
  2026-12-17 reading: it states, as a fact, an interpretation of a code
  Palomar does not know, and publishes an illustrator in a UNIMARC 700 as
  the creator of the Work.
- **Read an unread code as no creator.** ADR 0071's reading: it drops the
  creator of most BnF prints and scores from every output, the proposals
  included, on a guess.
