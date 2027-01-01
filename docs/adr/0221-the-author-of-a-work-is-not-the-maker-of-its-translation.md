# 0221 — The author of a work is not the maker of its translation, nor of its recording

- Status: Accepted
- Date: 2027-01-01
- Supersedes: [ADR 0070](./0070-the-record-s-own-expression-is-stated.md), its consequence that the author of a translation whose translator is not coded stays the creator of the Expression
- Amends: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md), [ADR 0199](./0199-every-named-agent-is-stated-in-its-function.md)

## Context

A translation was one when a translator was named. A record that codes the
translation and names no translator stated that the author of the original
created the translated text.

## Decision

1. **A translation is what the record codes as one**, or whose translator it
   names: first indicator 1 of MARC 21 041, 1 or 2 of INTERMARC 041 and UNIMARC
   101 (*is, or contains, a translation*); an original language (`$h`, `$c`) that
   is none of the text's, unless the indicator says 0; a MARC 21 130 or 240
   `$l`, unless it does. The language of a BnF uniform title (145 `$m`, 500
   `$m`) is not evidence: the BnF gives it to originals ("Fables. français").
2. **A recording and a film are not made by the author of what they carry.**
   LRMoo's examples of F28 give the creation of a recorded performance to its
   performer. The same rule holds as for a translation.
3. The author of such a resource carries out neither its F28 nor a part of it.
   When the record links the authority of the work, the author is the actor of
   its F27, stated. Otherwise the author is **related to the resource** in the
   function the record codes (E13, P177 *Auteur du texte*, *Compositeur*), as in
   ADR 0199. The F27 of the Work of the author and the title stays a proposal.
4. Translators are the makers of the whole of a text only; of a film or a
   recording, theirs is a part.

## Why not a Work of the record's own

The alternative is to state, for each record, a Work of its own, realised by
its Expression, whose F27 the author carries out; the cluster by creator and
title would stay a proposal. Read against LRMoo 1.0:

- R3 is *(1,n:1,1)*: an Expression realises exactly one Work. The Work would
  then have to be *that* Work, and F27's actor the creator of all of it. What
  the codes say is "is or contains a translation". For a selection
  (cb37471848x, stories taken from *Erections, ejaculations…*), a collection
  with several authors, or a volume of two translated texts, the Work the
  Expression realises is the aggregator's; the author named did not conceive it.
  The record does not say which of these it is.
- For a serial, LRMoo gives the Work to the F18 pattern and says that no single
  Expression represents it unless it has ended; its main entry, when it has one,
  is an issuing body.
- A map, or a collection without a collective author, has no creator to give; an
  anonymous work neither. Such a Work would be an F1 with an id and a title,
  which adds no fact.
- A record that links the authority of its title already realises a stated
  Work. R3 admits no second one, so the record's own would have to be withheld
  exactly where the source knows the work, or published as the same Work
  under another id.

It is therefore not true of every record it would be applied to, and the E13
states all that the record says. It is not adopted. No published id changes.

## Consequences

E13 now carries authors whom an F28 carried. No id changes.
