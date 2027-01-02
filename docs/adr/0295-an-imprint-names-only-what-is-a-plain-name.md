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

- **The rule is inverted.** A text is a Place or an actor only when it is certainly a
  plain name (`palomar.plugins.imprint-names`): words with a capital, or words known to join two
  others in a name, or to be of the name of a body (`vocab/iso/imprint-words.edn`); no
  figure, no street, no sign that sets a part apart, no word that says what was done,
  for whom or where; no comma but before the country or the state of a town.
- **Anything else is transcribed only**, and the loss on its own subfield says that it
  identifies nobody, or no place. That is not false, and it is not silent.
- **A field's indicator wins over words.** `Distributed Art Publishers` in a 214 `#0`, and a
  sole `Diff. CDE`, are of the publication, with its date. A further agent beside a
  publisher whose words say that it distributes is the distributor, in any of the
  languages met.
- **The audit has its own reading** of a phrase (`fidelity/reading.clj`), with other words.

## Consequences

Some true names are transcribed only: those with an unknown word in lower case, in a script
with no capitals, two towns in one subfield, an inverted name, `Books on Demand`. The
names of the graph's places and actors are fewer.
