# 0270 — An agent has its dates, its function and its number in every document format

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0224](./0224-dublin-core-names-who-the-bnf-s-names.md),
  [ADR 0104](./0104-an-intermarc-record-s-agents-are-its-headings.md) (point 3: a 703 is a provenance)

## Context

The dates of a life were lost in Dublin Core and MODS, the authority number in
MODS, and a function with no MARC relator in MODS and MARC 21 (40 % of the
functions of INTERMARC).

## Decision

1. **Dates.** MODS has `namePart type="date"`. Dublin Core writes them after
   the name, as the BnF's does: `Boll, André (1896-1983)`.
2. **Functions.** One that a MARC relator says is written as that relator. Any
   other is written by the name the BnF's own list gives it
   (`vocab/functions.edn`): MODS `roleTerm type="text"`, MARC 21 `$e`. A code of
   no named function is declared.
3. **Numbers.** MODS has `nameIdentifier type="local"` with the organization's code in
   front, `(FrPBN)12345678`, as MARC 21 `$0`.
4. **Participants.** An INTERMARC 703 or 713 of the function `0920`,
   *Participant*, is a contributor. The BnF converts each of the 12 of the
   acceptance records to a UNIMARC 702 or 712 `460`, and Dublin Core has them as
   `Participant`; they speak in the recording described. A 703 or 713 of any
   other function, or of none, stays a copy's. UNIMARC's 703 and 713
   (`320`, `390`) are always that.
5. **The audit** (`fidelity.wording`) holds each of them against the field of the
   agent of that name.

## Consequences

Two agents of one name and different dates are told apart in Dublin Core. A
subject's number still has no place in MODS: 3.7 has `nameIdentifier` only in a
name, and `valueURI` is for a URI; a topic has neither.
