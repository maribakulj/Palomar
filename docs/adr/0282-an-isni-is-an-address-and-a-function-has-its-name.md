# 0282 — An ISNI is an address, and a function has its name

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0110](./0110-an-agent-s-authority-and-id.md), [ADR 0270](./0270-an-agent-has-its-dates-its-function-and-its-number.md)

## Context

MARC 21 `$1` holds a URI. An INTERMARC `$1` or a UNIMARC `$o` holds
`ISNI0000000109102431`, which is none, and every ISNI was declared lost. Of the
functions, those no MARC relator says are written by the name their list gives
them, and 48 had none in Palomar's table though the BnF's Dublin Core, or its
conversion of the same records between its two formats, attests it.

## Decision

- A valid ISNI (fifteen digits and their check character) is written in the `$1` of
  its agent as its address, `https://isni.org/isni/0000000109102431`. A number
  whose check character is wrong, an `IdKantar` or an `IdMusicbrainz` is none, and
  is declared. `$0` is not used: it would take a code of source for a value that has
  an address.
- The audit computes the address of each ISNI again, and accepts it beside the agent
  of its own field only.
- The names of 25 INTERMARC and 23 UNIMARC functions are added to
  `vocab/functions.edn`. A function of which no record nor list attests the name
  (INTERMARC 0632, 0633, 2080, 2090, 3300, 3310; UNIMARC 570, 753 …) stays its code
  in MODS, and is declared elsewhere.

## Consequences

- An ISNI leaves the loss report of MARC 21 but when it is invalid.
