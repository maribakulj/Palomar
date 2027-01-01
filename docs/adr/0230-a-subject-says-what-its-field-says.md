# 0230 — A subject says what its field says: which element a number identifies, and what a term is to the resource

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0078](./0078-intermarc-subjects-as-the-bnf-documents-them.md)
  (the id of a heading is the field's first `$3`),
  [ADR 0107](./0107-a-subject-s-scheme-in-the-rdf-view.md) (every heading is
  listed by its scheme), [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md),
  [ADR 0084](./0084-an-index-term-of-no-stated-type.md) and
  [ADR 0165](./0165-each-uncontrolled-term-is-a-subject.md) (an index term is
  what the resource is about; a form is always the type of the text)
- Extends: [ADR 0108](./0108-a-subject-s-id-in-the-rdf-view.md)

## Context

Three things were said of a subject that its field does not say.

- A BnF 6XX may have several `$3`. The first was taken for the heading's, so
  that "Fouilles archéologiques -- Manching" had the number of "Fouilles
  archéologiques", and RAMEAU was said to list a heading it does not list.
- A 653, a 610 or a 619 was written in RDF as what the Expression is about
  (P129), "(Produktform)MP3" and "(BISAC Subject Heading)FIC027000" included.
- Every form was the type of the Expression, a carrier ("CD-ROM") included.

A coded period (`+* 1601......- 1700......+:XVIIe siècle:`) was read by its
label, and its bounds were neither written nor declared.

## Decision

**A `$3` governs the subfields after it, up to the next `$3`.** In the 1375
INTERMARC and 1182 UNIMARC records measured, none of the 493 and 459 numbers
stands before two different runs. The BnF's authority file agrees: 11977690,
alone before `$a Adolescents $x Psychothérapie`, is the authority of that
whole heading. So one number at the head or at the end of a field is the
heading's (`:canon/subject-id`). Of several, one that governs exactly one
element is that element's (`:canon/subject-element-id`, `{:order :id}`). Any
other is attached to nothing and declared lost.

| target | the number of an element |
|---|---|
| RDF | an identifier (P1, E42) of the element's own node; the heading is a concept made from them, `node —P94i→ E65 —P15→ element`, the pattern Linked Art has for a compound concept |
| MODS | `@valueURI` of the element, when it is a URI; a BnF number is none, and is declared |
| MARC 21 | declared: a `$0` is the authority number of the field's heading |
| Linked Art | declared: a reference has an id, a type and a label |

A scheme lists (P71) a heading of one element, a heading that has a number as
a whole, and the elements that have one; not the compound.

**An index term is a term applied to the resource, and no more.** Its relation
is `:index-term`. CIDOC CRM's P129 says that a thing is the subject of the
text, which an uncontrolled term does not claim. What the record attests is
that the term was applied: `F3 —P67i_is_referred_to_by→ E33 (P190 the term,
P2 "Index Term")`. Linked Art says the same in `referred_to_by`. Where the
target's own definition takes index terms, they stay:

- Dublin Core's `subject` is "the topic of the resource", and its comment
  says it is "typically represented using keywords, key phrases or
  classification codes": a 653 is a `dc:subject`;
- MODS's `subject` holds "a term or phrase representing the primary topic(s)
  on which a work is focused", and the Library of Congress maps a 653 to it.
  The loss of the relation is declared;
- MARC 21 has 653 for them, and every one is written there.

A term that opens with the name of a list in parentheses, glued to a code or
a label, is a trade code: an audience, a product form, a price group. It is no
topic by either definition. It is a `dc:description` and a MODS `<note
type="index term">`, and both are declared under-specified.

**A form is of the level its vocabulary's definition states** (`form-levels`):
`gnd-carrier`, `rdacarrier` and `rdamedia` the Manifestation; `gnd-content`,
`rdacontent`, LCGFT, its French version and the lists of genres of fiction the
Expression. Any other, and the BnF's own lists, which mix "chanson", "édition
phonographique" and "Atlas relié", state no level. Their terms are written as
index terms are, with the type "Genre or Form Term", and the text refers (P67)
to the concept: true of the resource whichever level the form describes.

**A coded value is read by its label, and its code is declared lost**, the
bounds of a period and a number in digits alike, by an import loss that names
them.

## Consequences

- The RDF rule that reads these links is declared with the rules that infer,
  and the one that types a text a term of an index is its own
  (`:rule.subjects/term`).
- The audit checks an element's number on its element's node, refuses one
  written as the heading's, and checks that a statement of type "Index Term"
  or "Genre or Form Term" is a term the record gives in that relation.
- A reader of the graph that looked for 653 terms under P129 finds them under
  P67i.
