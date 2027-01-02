# 0287 — Who made the words of a score did not make the work

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0220](./0220-the-main-author-made-the-whole-an-added-entry-a-part.md), [ADR 0275](./0275-the-order-of-a-field-says-what-goes-with-what.md)

## Context

Three readings went past the field. The author of the words of a song, and of its words
in another language, was a creator of the Work, because the main entry, the composer, has the
function of an author too. A binding said after a wrong ISBN was the wrong ISBN's. A
transcribed title was in brackets, in RDF and Linked Art, when a title made by the cataloguer
(243) stood beside it.

## Decision

- When what is described is a score, with no text content of its own, an added entry whose functions are only
  those of the words (author, lyricist, librettist) is an agent of the expression with that
  function, never a maker of the Work.
- A binding (`br.`, `rel.`, `cart.`) is that of the one book: after a wrong number that follows
  a right one with no binding, it is the right one's. Any other word said after a number
  (`cartes LABO 2`) stays with that number.
- A title is in brackets when no field gives one the resource bears.
- A part of a field is compared without the space at its end: one that ends with a space is
  no second value (337 `lecteur de cédérom `).
- The audit reads each from the source: the functions of who a work is stated to be by, the
  place of a binding, the brackets of a title, and what one value says more often than its note.

## Consequences

The songs of a singer have their composer as maker. Who wrote their words is found by the
activity of the expression.
