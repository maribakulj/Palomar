# 0104 — An INTERMARC record's agents are its 1XX and 7XX headings

- Status: Accepted (partially superseded by [ADR 0242](./0242-the-key-title-and-the-publisher-s-headings-of-intermarc.md)
  and, for the 703 and 713 of a participant, by [ADR 0270](./0270-an-agent-has-its-dates-its-function-and-its-number.md))
- Date: 2026-12-24
- Amends: [ADR 0007](./0007-plugins-as-data.md) (the INTERMARC plugin's
  mapping, which carried the 100 alone),
  [ADR 0101](./0101-a-corporate-name-is-read-with-its-subordinate-units.md)
  (a repeated subfield within one field) and
  [ADR 0036](./0036-publication-events.md) (`:mapping/where`, read on a
  locator a format may add its own key to)

## Context

The INTERMARC mapping put a single agent on the canonical floor: the 100
main entry. A co-author (700), a performer (701), a collaborator (702), a
corporate author (110, 710) or a translator never reached DC, MODS or
MARC21. The audit admitted the omission, because the 700 stayed native.
The BnF's own Dublin Core of the same records names these agents. On
6,015 records it gave 2,980 authors and 1,065 contributors that Palomar
did not write (V5, `docs/eval/v5-oracle-2026-12.md`).

`palomar.mentions` already reads these fields as the BnF's INTERMARC (B)
sheets define them. 70X is a person and 71X a group. X00 is an author,
X01 a performer, X02 a technical or artistic collaborator. 703 is a
provenance. 72X and 73X are the publishers, distributors and producers.
A heading whose function code is a copy's (4010–4990: former owner,
binder, donor) names someone who did something to one copy. It does not
name an agent of the resource. The BnF's DC leaves out 415 of the 419
such 700s in that corpus and all 32 such 710s. The 100 rule did not
check the function either, and one 100 in the corpus is a former owner.
Palomar wrote that owner as the creator.

## Decision

1. **The headings are agents.**
   - 100/101 and 110/111 are creators (`:canon/role :creator`).
   - 700–702 and 710–712 are contributors.
   - A person's name is `$a, $m`. A group's name is `$a` with its `$b`
     units joined by ". " (ADR 0101). Each name is read within its own
     field.
   - The role comes from the field, as for MARC21 (1XX creator, 7XX
     contributor). What the agent did stays its relator (ADR 0071), and
     the creation step reads it.
2. **A copy's function names no agent.** An INTERMARC datafield whose
   first `$4` is a copy's function code has `:copy "copy"` on its locator.
   Every agent rule, the 100's included, leaves it out
   (`:mapping/where`). The first code decides, as it does for the
   mention. A heading whose first code is a copy's and whose second is
   not (one in the corpus) stays native and is reported where it is not
   written. `intermarc/copy-function?` is the one definition;
   `palomar.mentions` uses it to type such a heading as a provenance.
3. **703 and 72X/73X stay native.**
   - 703 is a provenance.
   - The 72X/73X publisher headings are controlled forms of the publisher
     that the 260 `$c` transcribes. Writing both would name one publisher
     twice. They are the publication lot's question (L4), and until then
     they are reported where they are not written.

4. **A person's repeated name part says nothing.** Under ADR 0101, a field
   read on its own joined every value of a repeated subfield. That is right
   for a body's `$b` units. It is wrong for a person: in a 700 with two
   `$m`, it is not said which forename is the person's. A combine within
   one field now treats a repeated predicate as ambiguous, as ADR 0080 does
   across a record: no name is read, and each value is reported lost. The
   exception is a rule that states `:mapping/combine-repeated :join`, as
   the corporate-name rules of MARC21, UNIMARC and INTERMARC do. The BnF
   corpus has no such person field (0 of 5,478 INTERMARC 100/101/700/701
   and 0 of 5,739 UNIMARC 700–702). The INTERMARC 100 keeps its rule
   across the record: an authority record with three 100s (ADR 0080) still
   states no name.

## Consequences

- On the BnF corpus (6,015 records), the BnF's DC confirms 3,785 agents
  instead of 2,754, and no Palomar agent goes unexplained (*palomar-only*
  0).
- 1,402 agents differ by role: a co-author "Auteur du texte" in a 700 is
  a contributor in Palomar's DC and a creator in the BnF's. MARC21 and the
  LoC stylesheet do the same with a 700. The creation step makes the
  co-author an author of the Work by the relator.
- The INTERMARC agents the floor still does not hold are the publishers
  (260 `$c`, L4).
