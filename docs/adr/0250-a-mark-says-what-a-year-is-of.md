# 0250 — A mark says what a year is of

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0120](./0120-a-date-is-of-the-event-its-field-states.md)

## Context

A date statement may say that its year is not the publication's: `cop. 1998`,
`DL 1998`, `impr. 1998`. The mark was looked for as a few letters near the year,
so `1976 (printemps)`, `1998 (Paris)`, `1998 [compact disc]` and `c. 1850` were
copyright dates, while `D.L. 1998` and `imp. 1888` were publication dates.

## Decision

The marks are a table (`events/date-marks`): each a whole word, symbol or
abbreviation, with its nature.

| nature | marks |
|---|---|
| copyright | `cop.` `copr.` `copyright` `©` `(c)` `c`; `℗` `(p)` `P` |
| manufacture | `impr.` `imp.` `imprimé` `impression` `achevé d'imprimer` `printed` `printing` |
| distribution | `distrib.` |
| none a target has a name for | `DL` `D.L.` `DLE` `dépôt légal` `enr.` `enregistré` `prod.` |

- A mark stands before its year, with at most a preposition, a day, a month or a
  quarter between them (`D.L. 4e trim. 1998`), or after it in brackets that hold
  nothing else.
- A single letter has no full stop: `c1998` is a copyright, `c. 1850` is about
  1850.
- A date is of its mark when every year in it has one. `1999, cop. 1998` stays
  the publication's; two marks of two natures (`DL 1998, cop. 1997`) are of no
  event the output could name.

A name is treated alike. `Hachette diffusion` is the name of a firm, kept whole,
of the function its field states. `Le Seuil, diff. Belin` names two agents in one
subfield: it is kept as it is transcribed, and no node or actor is made of it.

## Consequences

- A legal deposit or a printing is written by MODS as a `dateOther`, by Linked
  Art and RDF in the transcribed statement alone.
- A mark of a language the table does not have leaves the year a publication
  date, as its field says; the transcription still shows the mark.
