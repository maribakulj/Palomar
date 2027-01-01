# 0147 — A person is named by the whole heading

- Status: Accepted (reconciliation compares the whole heading too:
  [ADR 0211](./0211-reconciliation-compares-whole-headings.md))
- Date: 2026-12-30
- Amends: [ADR 0069](./0069-the-creator-is-the-actor-of-a-creation.md) (the
  entry element the audit accepted for a name)

## Context

The floor took a person's name from the entry element of its heading
alone: MARC 21 `100 $a`, INTERMARC `100 $a $m`, UNIMARC `700 $a $b`. A
heading's numeration and titles were not read. `100 $a Louis $b XIV, $c
King of France` was written `dc:creator Louis` in every target, and `700
$a John $b XXIII, $c Pope` was "John". Two people of one name and
different numeration (Jean Le Blond and his son Jean II) became one. The
audit did not see it: since ADR 0069 it accepted the entry element of a
name ("Verne" for "Verne, Jules"), and the oracle excused a value that is
a strict prefix of the institution's.

The real corpora hold such headings: in the LoC MARC 21 sample, 100 `$c`
64 times, 700 `$c` 95 times, `$b` 6 times; in the BnF INTERMARC sample,
100 `$h` 80 and `$e` 239 times; in the BnF UNIMARC sample, 700 `$d` 76
and `$c` 136 times. The final independent review (2026-12-27) found it
with a hand-made record, and it is a false output: a name that is not the
name the source gives.

## Decision

A person is named by its heading's name, numeration and titles, as the
source punctuates them:

| Source    | Subfields, in order  | Joined as                         |
|-----------|----------------------|-----------------------------------|
| MARC 21   | `$a $b $c`           | `Louis XIV, King of France`       |
| INTERMARC | `$a $m $h $e`        | `Louis XIV, roi de France`; `Le Blond, Jean II` |
| UNIMARC   | `$a $b $d $c`        | `Le Blond, Jean II`; `Sicard, Jean, compositeur` |

A mapping's `:mapping/combine` may give one separator per predicate after
the first, and a comma never opens a part in parentheses
(`Caretaker (Musician)`); a part's own spaces are trimmed. Within one
field a repeated title (`$c $c`, INTERMARC `$e $e`) is joined, in order:
`:mapping/combine-repeated` may name the predicates whose repetition
joins. A repeated name part still names no one (ADR 0080), and an
INTERMARC 100 is still read across the record, as before. A mention keeps its entry element as its name,
as a body's does (ADR 0113): reconciliation compares it, with its dates,
to an authority's. What needs the whole name reads the floor's
(`mentions/full-name`): the creation, the Linked Art actors and the
audit.

The heading's dates (MARC 21 and INTERMARC `$d`, UNIMARC `$f`) and a
MARC 21 fuller form (`$q`) are not joined into the name. Arbitration: the
plan's row asked for the dates too, but a name is what a reader compares
and reconciles; the dates stay outside it, read by the mentions for
reconciliation (`agent-dates`), and are reported lost by every export
that does not write them, as before. Joining them would make the same person two names
in two records that differ only in whether they date the heading.

MARC 21 writes the numeration in `$b` and the titles in `$c`, from the
source's own subfields (INTERMARC `$h`, UNIMARC `$d` → `$b`; INTERMARC
`$e`, UNIMARC `$c` → `$c`), when the `$a` it rebuilds begins the name the
floor holds; otherwise the whole name stays in `$a`, as before.

The audit no longer takes an entry element for a name: an agent written
as "Louis" where the source names "Louis XIV, King of France" is
unaccounted for. The oracle's excuse of a strict prefix is withdrawn in
its own row of the plan (W14).

## Consequences

Every person whose heading carries a numeration or a title is written
under a longer name than before, in every target: the campaign's figures
move, and the oracle's agreement on names is measured again. A heading a
target cannot subfield (Dublin Core, MODS `namePart`) carries the joined
name. MODS does not yet type a numeration or a title as their own
`namePart` (`termsOfAddress`): a reader gets the name whole, untyped.
