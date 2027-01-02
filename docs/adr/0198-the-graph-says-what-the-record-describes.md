# 0198 — The graph says what the record describes

- Status: Accepted (partially superseded by [ADR 0244](./0244-a-creation-is-dated-and-placed-by-what-the-record-codes.md))
- Date: 2026-12-31
- Amends: [ADR 0003](./0003-core-vs-canonical-vocabulary.md)

## Context

The floor carries the areas of the description as statements (ADR 0190). The
RDF view and Linked Art wrote none of them: no language, edition, extent,
subtitle, series or responsibility of any record.

## Decision

One table, `palomar.plugins.lrmoo.description/places`, says for each part of
each area where it is written in the RDF view and in Linked Art, or why it is
not. The rule that writes, the losses of both exports and the fidelity audit
read it; there is no other list.

- **The language of the text** is the Expression's: `F2 —P72_has_language→
  E56_Language`. The domain of P72 is E33 Linguistic Object, and LRMoo's F2 is
  one when it includes spoken or written text: an Expression given a language
  is typed E33 as well. The E56 is identified by its ISO 639-2 code. Its IRI is
  the one of the Library of Congress, the registration authority of ISO 639-2,
  for a code of the vendored list; another code (a withdrawn one, a local one)
  is Palomar's own node. `zxx`, `mul`, `und` and `mis` name no language and
  make none.
- **The language of the original**, of an intermediate translation, of a
  summary or a table of contents is that of another text. The view states no
  Expression but the record's own, so each is a text about the resource, typed
  by whose language it is: `"eng"`, "Language of the Original".
- **A statement** (responsibility, edition, material, numbering, publication,
  physical, series) is a text that refers to the Manifestation:
  `F3 —P67i_is_referred_to_by→ E33 —P190→ "2e édition"`, `E33 —P2→ E55`. P67
  claims no more than that the text refers to the thing, and it is how Linked
  Art documents statements about a resource. That the Manifestation
  incorporates the text (P165) would hold only for what is transcribed from the
  resource, and a cataloguer's "200 p." is not.
- **The title with its complement and its part** is one more appellation of the
  Manifestation (`P1 → E41 —P190→`), as its title is (ADR 0022).
- **The designation of the medium** ("Image fixe") is a type of the
  Manifestation (P2).
- **A distribution** is an `E7_Activity` of type distributing that used the
  Manifestation (P16); **a production or manufacture** is an `F32 Item
  Production Event` that materialized it (R27). Neither is an F30: that
  would say the distributor or the printer published it.
- **The country** is the place of the record's one publication or production,
  an `E53_Place` its ISO 3166-1 or MARC code identifies, and only for a code
  that names a country. Where the view states none, or several, it is a text
  about the resource, "Country of Publication or Production".
- **The coded period** dates the one publication or production when no field
  gives it a date. Otherwise it is a text about the resource, "Date of Publication or
  Production", unless a date transcribed holds its years. A type of date that dates no
  publication is declared.

An Expression is minted for a record with no title too; the Manifestation
embodied none before.

## Consequences

The IIIF export writes no `metadata` pair, so it writes no statement, and
declares it.

Ids of existing nodes are unchanged. New nodes: the E33, E56, E55, E7, F32,
E53 above, and the Expression of a record with no title.
