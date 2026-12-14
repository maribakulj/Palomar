# Disagreement guide

For annotators and the adjudicator of the independently annotated corpus
([`README.md`](./README.md)). An annotator uses it to decide; the adjudicator
uses it to settle what two annotators decided differently. Each rule has an
id; a row's `rule` column names the one its decision rests on.

## The principles

- **What the record says, not what is likely.** Decide from the record
  (its fields, its title, its dates, its notes) and the authority file.
  Knowledge from elsewhere (a biography, a museum's website) may point to a
  record, but the evidence written down must be checkable by the next
  person.
- **A record is not a person** (ADR 0059). An authority record describes an
  identity. Two records may describe one person; one record never
  describes two.
- **Unsure is an answer.** A mention the record does not decide is
  `unsure`, with its candidates. A wrong `link` costs more than an honest
  `unsure`: a link is what an export may write as `owl:sameAs`.

## The rules

**R1 — Identified by the record.** The record gives enough to pick one
authority record: a dated heading that matches, a title the authority
record lists, an identifier the field carries (`$3`, `$0`, an ISNI). Decide
`link`, `certain`.

**R2 — Two authority records of one identity.** The authority file holds
two records for the same identity (a duplicate, or a national file and an
international one). Link the record of the corpus's authority file named
in the protocol. If both are in it, link the one the record's own identifier
names, else the one whose heading the record uses, and name the other in
`evidence`. Two annotators who linked the two records **agree** on the
identity: the adjudicator keeps the rule's choice and counts the case as
`id-differs` resolved by R2.

**R3 — Pseudonym and real identity.** The catalogue keeps a pseudonym and
the person behind it as two identities, linked (the BnF's 331, the GND's
`pseudonym`; ADR 0063 §6). Link the identity **the mention uses**: "Vercors"
is the record of Vercors, not of Jean Bruller, even on a book whose title
page names both. A mention that gives both names is two mentions if the
record gives two fields, else the identity of the heading.

**R4 — A name alone.** A surname, an initial and a surname, or a common
name with no date, no title and no role that narrows it: `unsure`, the
candidates named, unless the authority file holds one candidate only and
the record's period and subject fit it (`link`, `probable`).

**R5 — Homonyms.** Several authority records share the name. Decide by the
dates (a life must contain the record's activity: an illustrator of an 1890
edition was alive and working in 1890, give or take a posthumous reissue),
then by the field of activity, then by the title. Father and son, or two
namesakes of one family ("père", "fils", "the younger"), are two identities
when the authority file has two records; the record's qualifier decides,
and without one the mention is `unsure`.

**R6 — A role that is no creation.** A former owner, a dedicatee, a
publisher, a sitter, a donor is an agent all the same. Annotate it as any
mention. A mention that names a place, a firm's address or a work is
`not-an-agent`.

**R7 — Groups and persons.** A firm, a workshop, a family, a corporate body
is linked to the group's record, never to a member's. "Atelier de
Rubens" names the workshop; with no record for it, `none`. A member named
for the group, or the group for a member, is a wrong link.

**R8 — Spelling, script and transliteration.** A name transcribed in
another spelling, another script or another transliteration than the
heading ("Tolstoï", "Tolstoy", "Толстой") is the same identity when the
other evidence agrees. The spelling alone neither links nor separates.

**R9 — Attributions.** A museum record that attributes a work ("attributed
to", "circle of", "after", "formerly attributed to"): the mention is the
agent **as the record names it**. "Attributed to Rembrandt" is linked to
Rembrandt with `confidence: probable` and the qualifier in `evidence`;
"circle of Rembrandt" and "after Rembrandt" are not Rembrandt: `none`
unless the authority file has a record for that circle or that copyist.

## Kinds of disagreement, and how they are settled

`palomar.eval.annotation/agreement` names each disagreement by its kind.

| kind | what | how the adjudicator settles it |
|---|---|---|
| `id-differs` | both linked, to two records | R2 when the two records are one identity (agree; keep R2's choice); else R5 (homonyms) by the dates and the title; if still not decided, `unsure` |
| `link-vs-none` | one linked, the other found no record | search again with the linked IRI: if the record is the right one by R1 or R5, `link`; if it is a namesake, `none` |
| `link-vs-unsure` | one linked, the other was unsure | the link stands only if its evidence meets R1, or R4's one-candidate case; else `unsure` |
| `none-vs-unsure` | one found none, the other saw candidates | `unsure` if a candidate fits by R5; else `none` |
| `agent-vs-not` | one saw an agent, the other did not | R6 and R7: a place, an address or a work is `not-an-agent`; a firm or a family is an agent |

The adjudicator writes one row per disputed mention (annotator `ADJ`), the
`rule` the settling rule, the `evidence` citing both annotators' rows. A
dispute the guide does not settle is `unsure`, and is reported: if several
look alike, the guide gains a rule, dated, and the earlier decisions are not
revisited silently.

## What is reported

Before adjudication, from the two annotators' files alone: the mentions
both annotated, the agreements, the disagreements by kind, Cohen's kappa on
the decision, and the share of mentions both linked whose authority agrees.
After it: the gold, its counts by decision and corpus, and the disputes
the guide settled by each rule.
