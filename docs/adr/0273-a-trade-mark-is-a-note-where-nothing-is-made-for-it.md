# 0273 — A trade mark is a note where a format has nothing for it

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0241](./0241-a-trade-mark-is-no-agent.md)

## Context

ADR 0241 made a trade mark (INTERMARC 723, UNIMARC 716) a text about the resource:
a typed note in MODS, a typed text in RDF and Linked Art. Dublin Core and MARC 21 lost it,
unless it was also the label of a publisher's number. Neither has an element for a mark.

## Decision

1. Dublin Core writes a `dc:description` and MARC 21 a 500, both in words: `Marque :
   Thomson TO7 (1982-1984)`. A mark is still no agent, no publisher and no subject.
2. The label a publisher's number is of (INTERMARC 028 `$e`, UNIMARC 071 `$b`) is a
   mark too when no field names it as one. MARC 21 has it in 028 `$b`, and no 500. A
   formula (`Sans marque`, `Marque indéterminée`, `référence éditoriale`) names none and
   is declared. Under the first indicators 2 and 3, a UNIMARC 071 gives the publisher of
   printed music: that is no label.
3. What else a target can only repeat in words is said by the same table
   (`palomar.plugins.asides`), a text that says itself what it is: the agents of one
   copy (ADR 0270), the numbers of a part (`ISBN 8431305614 (v. 1)`, in Dublin Core,
   RDF and Linked Art; MODS and MARC 21 have a place for them, ADR 0231), and a uniform title in
   Dublin Core (`Titre uniforme : Concertos. Violon`) or, in RDF and Linked Art, when
   the graph states no work or text that has it (one only proposed is not in the view).
   Dublin Core also describes a variant title that its field says what it is (`Titre
   selon Bartsch : …`), beside its `dc:title`. The words are in French for a
   record of a BnF format, as in the BnF's own Dublin Core, and in English otherwise.

## Consequences

The BnF's own Dublin Core does not have it. The authority number of the mark is
declared lost in both.
