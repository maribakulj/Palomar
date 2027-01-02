# 0310 — A code is never shown as a word

- Status: Accepted
- Date: 2027-01-02

## Context

A Dublin Core said `Langue de l'original : heb`, a graph gave `IT` as the text of a
country, and a form `payur` was the name of a genre. A reader is shown a code he cannot
read, and a program is told that a code is a name.

## Decision

`palomar.plugins.code-names` names a language or a country in the language of the
catalogue: French for a record of the BnF, English for one of MARC 21. Its lists are the
ISO 639-2 names of the registration authority (the first of several), the ISO 3166
countries, and the country codes of the Library of Congress for MARC 21.

- A text says the name. An element or an identifier made for a code keeps the code:
  `dc:language`, `languageTerm type="code"`, 041, the IRI of a Language.
- The label of a Language or of a country in the graph and in Linked Art is its name.
- A code of no known name is left out of a text, and declared lost. So is the
  language (`xxx`) in Linked Art, where a reference to one has a label and no place for a code.
- A function of no known name classifies its agent in Linked Art by the MARC relator
  that says the same, with its address and its term, when the BnF's own records put that
  function in words before the agent's name: 2080 (`costumes`) is `cst`, 2090 (`décors`) and 2280
  (`scénographie`) are `std`, 2140 and 2145 (`lumières`) are `lgd`. Any other (`3200`) is a Type that
  has the code as an Identifier and no label, as the graph has it: a concept that
  classifies may be identified. 3200 is no producer: in the records it is the head of the
  theatre a performance was given in.
- Fourteen more functions of INTERMARC have a name: the BnF's own in its Dublin Core of the same
  record, or that of the UNIMARC code to which it converts them (`3150`, Producteur).
- A form or a genre that is a code of frTICO (five lower-case letters, `payur`) has no
  published list to name it here: it is left out, and declared lost.

## Consequences

The audit refuses a code where a name belongs. `dc:language` is unchanged. A record
of a local code (`qaa`) declares a loss more.
