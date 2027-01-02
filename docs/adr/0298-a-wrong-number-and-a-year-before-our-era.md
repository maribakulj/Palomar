# 0298 — A wrong number, and a year before our era, are said to be so

- Status: Accepted
- Date: 2027-01-02

## Decision

- **An ISBN whose check digit is wrong is none.** MODS says `invalid`, MARC 21 has `$z`, and Dublin
  Core and the graphs say `ISBN erroné` in a note.
- **The years of an INTERMARC 008 with a minus sign are before our era.** They were
  written as years of ours. They are not read, and the loss is declared; the date the
  record transcribes (`282 avant J.-C.`) stays.
- The full stop of `av. J.-C.` is its own, and is kept.
- A qualifier already in brackets takes no others: `(ebook)`.
- What a 711 writes in its `$n $d $c` is not declared lost, and a loss of a part names
  the subfield it was read from (`245 $j`, `260 $i`).

## Consequences

A coin of the third century before our era has no coded date in MARC 21.
