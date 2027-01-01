# 0212 — A mark that carries the word is kept

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0016](./0016-wemi-derivation.md) (the text of a Work key)

## Context

`text/norm` gives names and titles the one form they are compared in, and
makes the key of a Work from its title. It dropped every combining mark. In
Latin, Greek or Cyrillic script a mark qualifies a letter, and leaving it out
is what makes "Dvorak" find "Dvořák". In other scripts a mark is a letter of
the word: the vowel signs of the Indic scripts, of Thai and Khmer, the
Japanese voicing marks. Dropping them made one of two words: किरण and करुण,
ハハ (mother) and パパ (papa), かとう and がとう. Two Works of one author with
two such titles had one id.

## Decision

`norm` drops a mark of the Latin, Greek or Cyrillic script, the marks Unicode
gives to no one script, and the vowel points of Arabic, Hebrew and Syriac,
which ordinary writing leaves out: as before. Every other mark is kept, and
so are the two Japanese voicing marks, which Unicode gives to no one script.
Half-width, full-width and decomposed forms still have one form.

An authority index built before is refused (`blocking-scheme` 3): build it
again.

## Consequences

A Work or an Expression whose title holds such a mark has a new id. On the
15 000 records of the seven test corpora (BnF, Library of Congress, DNB), 8 of
1.19 million texts change form, and 3 records change ids, all DNB records of
Japanese titles. No id changes for a title in Latin, Greek, Cyrillic, Arabic or
Hebrew script.
