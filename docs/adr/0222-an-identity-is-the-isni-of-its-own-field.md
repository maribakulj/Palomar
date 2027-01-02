# 0222 — An identity is a valid ISNI, and of the agent of its own field

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0016](./0016-wemi-derivation.md), [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md) (the key of the proposed Work)

## Context

The IRI of an INTERMARC main entry was `https://isni.org/isni/` and the digits
of its `$1`, whatever they were: `IdKantar 506205` named the identity 506205,
and a placeholder of zeros named one person for all. The identified person was
then found again by name, so that an added entry of the same name took the main
entry's ISNI: Dumas the son was Dumas the father. The Work proposed for an
author and a title was keyed by the name alone.

## Decision

1. `palomar.isni/iri` alone makes an identity IRI. It reads an ISNI by
   `agent-equivalence/identifier-key`: fifteen digits and the check character
   they give (ISO 7064 MOD 11-2), not all zeros. Anything else identifies
   nobody. The value is reported (`:identity/no-isni`) and remains one of the
   agent's identifiers, as written.
2. An ISNI is the identity of the agent of the field that states it
   (`authorship/source-nodes`). Another field's agent of the same name is
   another node; an added entry that gives the same ISNI is the same person.
3. The key of the proposed Work holds, with the creator's name, the authority
   numbers and identifiers the record gives it (`agents/work-key`).
4. The audit compares each identity IRI with the `$1` or `$o` of the agent's own
   field, and recomputes the check character by itself (`:identity`).

## Consequences

Ids that change: the E21 of a main entry whose `$1` is no ISNI, and that of an
added entry that took the main entry's by name, which are now local agents; and
the **proposed** F1 and F27 of a record whose creator has an authority number.
Proposals are not in the published graph. An ISNI that only a UNIMARC `$o`
gives is still an identifier, not the IRI of the person.
