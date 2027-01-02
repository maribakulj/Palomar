# Reference records

39 real records of the BnF, and for each the facts that a right conversion states, never states, keeps in doubt, or declares lost.
CI converts them to Dublin Core, MODS, MARC 21, the LRMoo graph and Linked Art, and fails when a fact that was respected no longer is (ADR 0330).

**These facts were proposed by a program. No person has validated any of them yet.** `validated.tsv` names those that someone has; `check.py` prints the count.

A model has read them a second time, blind, then corrected them (`reread.tsv`, `docs/eval/reference-second-reading-2027-01.md`). It is the same model as their author: this is no validation.

`sheets.clj` is another, older tool (see `docs/eval/v5-protocole-reference.md`): it lists what Palomar says, for a person to judge.

## Run it

```bash
clojure -M dev/reference/convert.clj target/reference        # about half a minute
python3 -I dev/reference/check.py target/reference           # needs lxml
python3 -I dev/reference/selftest.py target/reference        # breaks every fact in turn: each must be found
```

`check.py` exits 1 on a regression, or when a known failure is mended: run it again with `--update` and commit `known-failures.tsv`, **which may
only get shorter** unless facts are added. It exits 2 when the reference itself is at fault: a fact that is not in the field it cites, or a validation of facts that have changed since.

## Have it validated

```bash
python3 -I dev/reference/review.py target/review.html                   # one page, to open in a browser or send
python3 -I dev/reference/review.py --import answers.json                # what the person copied from it
```

The page is in French. It opens on the questions that nothing published settles, then shows each fact beside the raw record and asks for agreement; it does not show what Palomar writes. A record is validated when a
person who gives a name or a function accepts each of its facts and misses none. Objections are printed, and settled in `facts/`.

## The records

- 25 were chosen for a family of faults already found in Palomar: the head of each file says which.
- 14 are ordinary. They were drawn at random (Python's `random.Random(20270102)`) from a lot of 1,554 records drawn from the catalogue and already judged:
  four printed texts and one of each other type of record.

No record comes from a lot kept to measure Palomar on what it has never seen. `raw/` is what the BnF's SRU service gave, to the letter
(`.im.xml` INTERMARC, `.um.xml` UNIMARC; five records have no UNIMARC). Source: Bibliothèque nationale de France, Licence Ouverte / Etalab 2.0.

## The facts

`facts/<ark>.txt` has one fact a line: `kind | aspect | value | INTERMARC field | UNIMARC field | targets | why`.

| kind | the conversion |
|---|---|
| `dit` | states it, with that meaning |
| `jamais` | never states it with that meaning (`*`: states none) |
| `doute` | states it and keeps the mark of doubt: brackets, dots, "ca", "cop." |
| `signale` | states it somewhere, or declares the field lost |

`-` means that this version of the record does not say it: it is then not judged. No target listed means all. `graphe` is the LRMoo graph and Linked Art.
`question | …` is asked of the cataloguer and is not checked. What an aspect means in each target is in `aspects.py`, by the definitions of that target's standard.

## What was changed after an output was read

The facts were committed before any output was read (c842c59). Five were then changed by their author, and others by the second reading, each for a reason in the record or a standard:

- cb36818346v: `mul`, several languages, is no language; a graph may leave it out if it says so.
- cb46770320d: "1 ressource électronique" (257) may be said in any element, or declared lost.
- cb366042431: whether a reading committee's class is a genre became a question; the BnF's own UNIMARC makes it a 608.
- cb40969623r: that a translator is no main author is not held against the graph, where the translator does create the French text (LRMoo F28).
- cb400275913: the number of the second work is held apart from the title of the first in MODS only, where a subtitle belongs to one title.

The table of `aspects.py` was widened in the same way, where a standard lets a target say a thing by a wider element; its comments give the definitions.

## What it does not show

- Nothing of how often Palomar errs: the records are few, and most were chosen from those already used to correct it. It guards what works.
- The readers are those of `dev/acceptance`: a fault of theirs is a fault here.
- A loss is declared when the report names the field, whatever part of it was lost.
