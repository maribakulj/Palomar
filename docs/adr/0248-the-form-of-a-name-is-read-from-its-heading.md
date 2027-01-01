# 0248 — The form of a name is read from its heading

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0159](./0159-a-name-s-form-is-written-only-where-it-is-established.md) (a person of no established form is a 720)
- Amends: [ADR 0124](./0124-the-marc21-export-writes-the-indicators-a-source-states.md)

## Context

A heading of the BnF's authority file was written in 720, the field of
uncontrolled names, when neither a numeration nor forenames told its form: 194
records. And the BnF's UNIMARC 71X indicators were read as the form of the
name: `710 1# The Beatles` said a jurisdiction.

## Decision

**A person.** Forenames apart from the entry element (INTERMARC `$m`, UNIMARC
`$b`): a surname, 1. Else 0. MARC 21 says so (X00, first indicator): "If there
is uncertainty that a name without forename(s) is a surname, the first
indicator position contains value 0". A UNIMARC form that is coded is used (the
BnF writes a fill). A family is 3: UNIMARC 72X, INTERMARC second indicator 5, or
`$e` `famille` or `maison`, which the BnF's UNIMARC writes as 722.

**A body.** The BnF's UNIMARC codes `11` for The Beatles, `02` for France.
Dépôt de la guerre: these follow what the body did in the resource, in every
record of the sample, and are not read. The heading tells, in both formats:

| the heading | first indicator | examples |
|---|---|---|
| `$a` is the name of a country | 1 | France. Dépôt de la guerre; Hongrie |
| no unit (`$b`) | 2 | The Beatles; Bibliothèque municipale |
| a unit, and a qualifier or a word for a body in `$a` | 2 | Société de géographie. Bibliothèque |
| no unit, and a qualifier that says what body it is (`atelier`) | 2 | Chambéry (France ; atelier monétaire) |
| a comma in `$a` | not told: may be inverted | Lanoux, Claude |
| one word, qualified by a country; or a country and a qualifier that is no date | not told: may be a town | Turin (Italie) |
| any other with a unit | not told: may be a jurisdiction | Paris. Direction du logement |

Another library's UNIMARC keeps its own indicator. The names of countries and
the words for a body are data (`resources/palomar/vocab/iso/name-forms.edn`).

A body whose form is not told stays a 720 of its kind, declared (ADR 0159). The
same rule gives the first indicator of 600, 610 and 611.

## Consequences

- On the sample, no person is a 720. The bodies that still are stand in 13
  records, where 194 had a 720 (a town's office, a mint, an inverted name, a
  band).
- The same record gives the same indicators in both formats.
- The creator of a work known by one name is now the main entry (100).
- An INTERMARC family is a family (`palomar.mentions`) in every output.
