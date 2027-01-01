# 0226 — One record in the BnF's two formats has one Expression, and one Work

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0070](./0070-the-record-s-own-expression-is-stated.md) (the key of a UNIMARC Expression), [ADR 0171](./0171-a-145-link-names-the-work.md)

## Context

A record served in INTERMARC and in UNIMARC has one ARK, and one F3. The F3
embodied two F2: INTERMARC keyed the Expression by the record and its
transcribed title, UNIMARC by the record and its uniform title when it has one.
And the Work an INTERMARC 145 `$3` names was stated from INTERMARC only, though
the UNIMARC 500 `$3` is the same number.

## Decision

1. A UNIMARC Expression is keyed by the record and its **transcribed** title,
   like the INTERMARC one. MARC 21, whose records are not served in two formats,
   keeps its key and its ids.
2. The `$3` of a UNIMARC 500 in a BnF record names the Work, stated, with the
   key of ADR 0171.
3. An INTERMARC 144 `$3` (conventional title of music) does too: the BnF
   converts both 144 and 145 to 500, and both link the authority record of the
   title.
4. A link whose field says that the resource holds only a selection or an
   excerpt (144 `$l`, 500 `$w`: *Choix*, *Extraits*) names a work of which the
   resource realises a part. It states no Work.

## Consequences

Ids that change: the F2 (and the F28, keyed by the Manifestation, does not) of
the 19 UNIMARC records of the corpus with a uniform title unlike the transcribed
one; the F1 of the records of point 2, proposed before and stated now under
another id. New: 28 stated Works from a 144.

Of 1 182 shared records, 1 149 had one F2 id, and 1 168 have. The 14 others
transcribe two different titles: the UNIMARC one holds the durations of a
recording, or words the INTERMARC puts in another subfield. Keying the
Expression by the record alone would close them, and would change the id of
every Expression Palomar has published; it is not done.

Each format now states the Work of the same 57 records, 55 Works, by the same
ids.
