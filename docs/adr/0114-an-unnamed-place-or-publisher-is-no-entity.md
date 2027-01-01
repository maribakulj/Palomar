# 0114 — An unnamed place or publisher is no entity

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0036](./0036-publication-events.md) (the events' places and actors)

## Context

A cataloguer who finds no place or publisher on the resource writes a
formula that says so: `[S.l.]`, `(S. l. n. d.)`, `s.n.`, `o. O.`,
`[Place of publication not identified]`, `[éditeur non identifié]`. The
events rule (`palomar.plugins.events`) took these for names. Every graph
target then had an `E53_Place` called "(S. l. n. d.)" and an `E39_Actor`
called "s. n.", and Linked Art had a Place and a publishing Group. The
independent review of 24 December counted records with such a Place:
477 in the BnF INTERMARC sample, 240 in UNIMARC, 136 at the DNB and 61 at
the Library of Congress. The audit could not see the problem, because the
floor held the same string.

The events rule's `clean` also left a parenthesis that wraps the whole
value, which is how the BnF writes the formula: "(S. l. n. d.)".

## Decision

1. `events/unnamed?` recognises these formulas. A value matches when its
   letters, lower-cased and unaccented, are one of the ISBD, RDA, AACR2
   and RAK forms in the corpora's languages (`unnamed-forms`). An
   abbreviation counts only when written with its full stops: `S.l.`
   matches, a place called `Sl` does not.
2. The events rule makes no Place and no Actor of such a value. Linked
   Art makes no publishing Group of it. It reports the publisher as an
   `:inexpressible` loss: there is no entity to write.
3. The text targets (MARC, MODS, DC) transcribe the formula as the source
   does, since a transcription is what they write.
4. `clean` removes a parenthesis that wraps the whole value, or that
   opens or closes it unmatched. A parenthesis inside a name stays:
   `Washington (D.C.)`.

A name field (a 700 of `s.n.`) is read the same way: the formula is no agent, and
each target declares it lost (`:named`, a transform of every mapping of a name).

## Consequences

A record with no named place or publisher has a publication event with
only its date. The list of forms is closed. A formula it does not hold
still makes an entity, and the mutation and oracle checks (lot V9, R1)
are what can find one.
