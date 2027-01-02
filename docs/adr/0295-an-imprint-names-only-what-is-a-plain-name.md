# 0295 — An imprint names only what is a plain name

- Status: Accepted
- Date: 2027-01-02
- Amends: the rules that read the phrases of an imprint

## Context

The place and the publisher of an imprint are transcribed, and the graph and Linked Art
also state them as a Place and as an actor. Phrases became names: `impr. en Espagne`,
`puis Chicago`, `Paris, Masson`, `Published by D. Hale.`, `Lyon chez Brunet`. Each review
found others, as the rule was a list of phrases to refuse, and such a list has no end.

## Decision

- **A text is a Place or an actor only when it is a plain name**
  (`palomar.plugins.imprint-names`). ISBD gives each its own subfield, so what stands there
  is a name unless something says that it is not: a word that says what was done, for whom
  or where, in any language met (`act`, `vocab/iso/imprint-words.edn`, and
  `unlettered-phrase` for the scripts with no capitals); a street, a year, a sign that sets
  a part apart; somebody who is not named. A comma is of a name only before the country
  or the state of a town, between partners, before a part of a body, or before a
  forename (`:forenames`).
- **An unknown word in lower case, or a script with no capitals, is no such evidence**:
  `Iwanami shoten`, `Droit de cité`, `Đà nẵng`, `双葉社`, `서울` are names. A preposition is
  of a name before a common word (`le Clou dans le fer`) or in the name of a body
  (`Centre for Policy Studies`), and of a phrase before another name (`Gedruckt in Leipzig`).
- **Anything else is transcribed only**, and the loss on its own subfield says that it
  identifies nobody, or no place. That is not false, and it is not silent.
- **A field's indicator wins over words.** `Distributed Art Publishers` in a 214 `#0`, and a
  sole `Diff. CDE`, are of the publication, with its date. A further agent beside a
  publisher whose words say that it distributes is the distributor, in any of the
  languages met.
- **The audit has its own reading** of a phrase (`fidelity/reading.clj`), with other words.

## Consequences

Some true names are transcribed only: two towns in one subfield, a firm of two names
(`Longmans, Green`), a name that has the words of a phrase (`Theiss in Herder`, `au
Ménestrel`), an abbreviated printing house in lower case (`impr. Lahure`). A phrase of a language not met
yet, with none of the words listed and no sign, would be taken for a name.
