# 0210 — The authority numbers a record states decide before its names

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0060](./0060-candidate-generation-is-not-ranking.md) (a `$3`
  is no longer set aside; an identifier is more than a way to find a
  candidate), [ADR 0057](./0057-the-identity-relation-between-persons.md) (two
  more things decide a cluster), [ADR 0058](./0058-a-mention-is-one-occurrence.md)

## Context

A cataloguer who writes a `$3` has said which person the field names. ADR 0060
kept that link apart and no engine read it, so a name could outweigh it. On
2,852 BnF records, 91 % of the persons carry a `$3`; the engine linked one to a
namesake whose number the same field contradicts, put 20 mentions of two
numbers in one cluster, and left 61 links of 1,663 unmade. The historical
engine proposed every namesake.

## Decision

Four sources give each authority a number of its own: the BnF, ISNI, the GND
and LCNAF (`agent-equivalence/numbers`). A VIAF cluster is remade as its
members change and two Wikidata items may be one person: their ids find a
candidate (ADR 0060) and decide nothing. Numbers are compared within one source
only.

**What a mention states.** Its ids (INTERMARC `$1`, MARC21 `$0` and `$1`,
UNIMARC `$o`, LIDO, EAC-CPF), each in the form that names its source; and its
`$3`. A `$3` is a bare number, read only when the record says whose it is:
- INTERMARC: always the BnF's;
- UNIMARC: the BnF's when the record is the BnF's (its `001` an `FRBNF`
  number, its `003` a BnF ARK, or an `801 $b` `FR-751131015`); in any other
  record (a SUDOC PPN) it is not read;
- MARC21: a `$3` is no authority number and is never read.

**What it decides.** For a mention and an authority entry, or two mentions:
- one source gives them two different numbers: never one person. The
  candidate is rejected (`:another-authority-number`), and no cluster holds
  both (`:distinct-authority-numbers`), even through a third;
- one source gives them one number: the candidate is proposed outright
  (`:basis :stated`), found by its number whatever the lanes, whatever the
  names weigh. Any other candidate is for review at most;
- both, or one number and a kind, dates or an event that cannot agree: the
  record contradicts itself, for review (`:stated-number-contradicted`);
  several entries of one number: for review;
- otherwise the model decides, as before.

In the clusters, the mentions of one number are joined by it even when no entry
of the pool states it. The historical engine, which decides names and not
mentions, drops an entry when every mention of the name states another number.

The lanes and the matcher still see no `$3`: the numbers decide after them.

## Consequences

- On the same records: 1,663 links of 1,663, none wrong, no cluster of two
  numbers, no number in two clusters. This measures that the links are obeyed;
  it says nothing of the model, which the benchmark measures on mentions
  without them.
- A record merged into another at the BnF keeps its old number in the
  bibliographic records not yet corrected, and the pool states only the new
  one: the two numbers are read as two persons. The pool file does not say
  which numbers a record replaced. So do two ISNIs or two GND records of one
  person. It errs by not joining, never by joining.
- A stated proposal carries no `:confidence`: the model did not decide it.
