# 0109 — A MODS name's MARC relator code is read and written

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0082](./0082-the-audit-s-blind-spots.md) (a MODS name's
  role); extends
  [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md)
  (relators on the floor)

## Context

The floor keeps the relators a MARC-family source attests for each agent
(ADR 0071): a MARC 21 `$4` or `$e`, a UNIMARC or INTERMARC `$4`, as
`:canon/relator` on the agent's fragment. MODS has the same information, a
`name/role/roleTerm` of type `code` and authority `marcrelator`. The LoC's
MODS of a MARC record writes each `$4` that way. But the MODS reader read
only the creator term (ADR 0082) and reported every other term lost. The
MODS writer wrote no relator. In 300 records of the losses measure, the
MODS target reported 107 relators lost for LoC MARC 21 and 378 for BnF
UNIMARC. Against the LoC MARC of its MODS records, the oracle counted 262
relators that the source held and Palomar did not read.

A MODS name with no creator term is an agent with no role (ADR 0082). Its
literal sits on the record, and has no fragment for a relator to qualify.

## Decision

1. A role term of type `code` and authority `marcrelator` whose text, once
   trimmed and lower-cased, is three letters is a MARC relator code. An
   id.loc.gov relator IRI is read as its code (`mods/relator-code`). It is
   no longer reported lost. A text term, or a code of another authority, is
   still reported, as ADR 0082 says.
2. The reader lays down a name that has such a code as the shape adapter
   lays down a qualified value. The record references a fragment of its
   own (`[:mods/name i]`). The fragment carries the name, under its
   predicate, and one `:mods/name-relator` per distinct code. The mapping
   lifts the name to `:canon/agent`, and its role when it has one. A new
   rule, `:map/mods-name-relator`, lifts each code to `:canon/relator` on
   that fragment. A name with no code is read as before, so its ids do not
   change.
3. The MODS writer gives each `<name>` one role term per MARC relator code
   of its agent:
   `<role><roleTerm type="code" authority="marcrelator">edt</roleTerm></role>`.
   It writes it after the creator term when there is one.
4. A relator MODS cannot place stays reported (`relator-losses`):
   - a code of another scheme (`unimarc:090`);
   - a publisher's relator, because `originInfo/publisher` has no role,
     which is `:inexpressible`.

## Consequences

- A relator round-trips through MODS. The audit reads it back as
  `[:canon/relator name code]`, as it reads a MARC 21 `$4`.
- A MODS record whose names now attest relators has an answer to "who
  is its author". When no name is a creator, the authors are the names
  whose relators say author (`agents/authors`), not every name with no
  role. So Linked Art no longer writes a performer ("prf") or an editor
  ("edt") as the creator of the text. It reports the name lost: 45 names
  in 300 LoC MODS records. That is a statement it no longer makes, not a
  value it no longer has.
- Dublin Core and Linked Art still do not write relators. Simple DC has no
  role. In Linked Art, a relator would be a role of the creation, which
  L3 covers.
