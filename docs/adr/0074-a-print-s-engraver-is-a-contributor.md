# 0074 — A print's engraver is a contributor

- Status: Accepted
- Date: 2026-12-22
- Settles: [ADR 0073](./0073-bnf-function-codes-are-read-through-the-published-lists.md)
  (the first point left to a decision)

## Context

ADR 0073 reads UNIMARC 350 and INTERMARC 0410 (*Graveur*) as `egr`. RDA
does not name the engraver a creator of the Work, so a print whose main
entry is an engraver has no creation: 1 005 UNIMARC and 1 007 INTERMARC
records of the campaign. INTERMARC's 100 is the *vedette principale
auteur*: the BnF's structure says author, its code says engraver.

## Decision

The code decides, as for any other relator (ADR 0071): an engraver in a
main entry is a contributor and carries out no creation, stated or
proposed. Its relator stays on the floor and is written wherever a target
writes relators (MARC21 `$4 egr`).

## Consequences

- The BnF's prints have no creator in the RDF, Linked Art or the
  proposals; the engraver is kept as the source attests it.
- One rule holds for every main entry: the tag gives the responsibility,
  the code what the agent did. An editor or an engraver in a 100 creates
  nothing.
- A print whose engraver is also its designer is not told apart: the BnF's
  code does not say so (0412 *Graveur du modèle* names another work).

## Alternatives considered

- **The tag over the code for prints.** An engraver in a main entry would
  create the print. Rejected: it reads the tag over the code for one
  relator and not for the editor, and RDA counts the engraver as no
  creator of the Work.
- **A presumed creation, as under ADR 0072.** Rejected: the code is read;
  a presumption is for a code Palomar cannot read.
