# 0296 — A code says what its list says, for its own subfield

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0279](./0279-what-is-measured-of-a-coin-a-track-or-a-map.md), [ADR 0281](./0281-a-concept-is-its-list-and-its-number.md), [ADR 0286](./0286-a-code-is-its-term.md)

## Decision

- **INTERMARC 044.** A letter has the meaning of its subfield: `$a a1978` is a topographic
  survey, `$b a1978` is a *Minute*, as the BnF's UNIMARC of the same records says. Two
  years in one subfield (`a1958 ; d1959`) are both read.
- **833 and 329.** The review of a book is a MARC 21 520 of first indicator 1, and a MODS abstract
  labelled `Review`; it was a summary.
- **Cartographic content (181 `crd`) with a blank type** is type `e`, and never `m`.
- **MARC 21 008/06.** `n` says that no year is known. Beside a known year it is `u` for a
  resource that goes on, `s` for another.
- **655 `$2`.** `frtav` is in the Library of Congress's list of classification sources, and not
  in that of genre terms. A 655 has a second indicator 4, and the list is declared lost. A 650 keeps it.
- **INTERMARC 606 `$2`** in the field says the list of the heading, and wins over the one its tag implies.
- **285 and 286.** A code (`pap`) is written as its term (`papier`) when the transcription of the BnF's
  records shows it, and is left out and declared if not.
- **Functions.** 24 INTERMARC and 13 UNIMARC functions have the names that the BnF's own Dublin
  Core of the same records gives them (`1470` *Trompette*, `btr`, `wcl`): MARC 21 has them in
  `$e`. 330 is `Auteur présumé ou prétendu`, as the BnF converts both to it.

## Consequences

A code with no known meaning is never written as if it were a word.
