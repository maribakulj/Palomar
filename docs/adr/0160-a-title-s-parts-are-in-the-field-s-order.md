# 0160 — A title's parts are in the field's order

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0151](./0151-a-title-with-a-part-is-the-part-s-title.md)

## Context

ADR 0151 reads a title field that names a part whole, "its parts in
order". The mapping joined them in the order of its predicates: the main
title, then every number, then every name (MARC 21 `$a $n $p`, UNIMARC
and INTERMARC `$a $h $i`). A field that names its part before numbering
it was reordered: INTERMARC `245 $a Schleithal $i Les naissances $h Tome 1
$i De 1792-1820` became "Schleithal. Tome 1. Les naissances. De
1792-1820", the first volume of the whole rather than of its births;
MARC 21 `245 $a Encyclopédie. $p Supplément, $n 2` became "Encyclopédie.
2 Supplément,". The V13 control lot showed it: the BnF's Dublin Core of
the record gives "Schleithal. Les naissances. Tome 1, De 1792-1820". The
development corpora hold no such field (0 of 15 INTERMARC, 7 UNIMARC, 17
DNB and 102 LoC title fields with a part); the V13 lot holds three (1 of
20 INTERMARC, 1 of 12 UNIMARC, 1 of 8 DNB).

## Decision

A title's main title, numbers and names are joined in the field's own
order (`:mapping/combine-order :source`, as a uniform title's elements
are, ADR 0155), with the separators of ADR 0151.

## Consequences

A title whose part is named before it is numbered reads as its source
gives it in every target. A title whose subfields are in the predicates'
order is unchanged.
