# 0247 — A title with no filing mark is filed from its first character

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0132](./0132-a-marc-21-indicator-is-never-guessed.md) (the blank count of nonfiling characters)

## Context

MARC 21 requires a digit for the count of nonfiling characters: second
indicator of 245, 240, 830 and 880, first of 630. Where a title may begin with
an article the export wrote a blank, which no value of the format.

The BnF marks where filing starts with `*`. The sample shows that the mark is
used on serials only (47 of 55). Of some 880 monographs none has it, and about
200 unmarked titles begin with an article. So the absence of the mark does not
say that the article is filed on.

## Decision

- At a mark, its position; 0 when what it skips has no letter or digit
  (`[*Neujahrsblatt`): MARC 21 does not count a sign before a word that is no
  article. Past nine, 0, declared.
- With no mark, 0: no character is disregarded, which is all the source says.
  MARC 21 gives 0 that meaning, for a title with an article too (appendix F).
- When the first word may be an article in some language, a loss names the
  title: its source does not say whether filing skips it. The count is not
  worked out from the language: the sample codes "The babysitter" French, and
  "La Nouvelle-Orléans" is a name.
- `Jean-Marie` and `Sketch-map` begin with no article: only a prefix of one to
  three letters (`al-`, `l'`) may be one.

The museum profile (LIDO) does the same. The audit checks the digit against the
source's mark.

## Consequences

- A catalogue that files by the indicator files "Le rouge et le noir" under L
  until a cataloguer corrects it. The losses list these titles.
