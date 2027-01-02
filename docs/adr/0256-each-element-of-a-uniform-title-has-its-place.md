# 0256 — Each element of a uniform title has its place

- Status: Accepted
- Amended by: [ADR 0312](./0312-the-first-indicators-of-028-and-490.md) (a 130 where no name is the main entry)
- Date: 2027-01-01
- Amends: [ADR 0234](./0234-a-series-has-a-heading-and-a-part-a-host.md)

## Context

An INTERMARC 144 or 145 and a UNIMARC 500 give a uniform title element by
element: section, language, form, medium, key, arrangement, date. MARC 21 had the
whole in 240 `$a` (38 records).

## Decision

1. **MARC 21 writes each element in its own subfield of 240**, by the Library of
   Congress's conversion table of UNIMARC 500: `$a $n $p $k $l $f $m $o $r $s $d
   $g $h`, each after the punctuation the format prescribes. The language of a
   collective title (UNIMARC 501, INTERMARC 140, `$m`) is the `$l` of its 243.
2. **MODS writes `partNumber` and `partName`** in `titleInfo type="uniform"`; it has
   no element for the others, which stay in the title.
3. **RDF and Linked Art keep the title whole**: it is one appellation.

Dublin Core, whose `dc:title` is a name of the resource, describes it in words (ADR
0273): a uniform title names the work.

## Consequences

The audit holds each subfield against the element it was read from, so that an
element in another's place is an error.
