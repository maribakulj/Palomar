# A second reading of the reference records, 2027-01-02

**This is not a validation by a person.** The reader was Claude Opus, as was the author of the first facts. Two readings by the same model agree
more often than two people would, and may be wrong together. `reread.tsv` records it apart from `validated.tsv`.

## How

1. The reader was given the 39 raw records and the names of the aspects, and told not to open the repository, the proposed facts or any output of Palomar.
   It wrote 1,147 facts and 41 questions. Nothing but that instruction kept it from the rest of the disk; it reports that it kept to it.
2. It was then given the 561 proposed facts, and judged each against the record, its own reading and published documentation.
3. It read again every line that was changed or added.

It reached the BnF's INTERMARC field sheets, function and language lists and UNIMARC format, and the Library of Congress's tables. The BnF's
were read as extracts, not whole pages. It did not reach the IFLA manual or the INTERMARC 041 sheet.

## What it found

| | facts |
|---|---:|
| agreed | 548 |
| refused, and corrected | 12 |
| not settled by the record or the documentation | 1 |
| missing, and added | 44 of 45 |

The refused facts:

- cb32178648v: a date that held the pages and the format; cb343488561: 1968-1996, where three witnesses say 1986; cb48695100z: a copyright date (260 $i) taken for the date of publication.
- cb36818346v (two) and cb44194489q: a function that the UNIMARC gives less exactly than the INTERMARC (160 is a bookseller only, 070 an author only).
- cb411789688: a number that the UNIMARC does call a sound recording's: that version is no longer judged.
- cb39496240d (two): the graph may state the first performance as another event.
- cb38416709v, cb44194489q: the wrong field cited for the type. cb44216210w: a plus sign is no doubt.

Besides, that nobody is the main author of three films and a map is no longer held against the graph, which may name who created them.

The one missing fact that was not added: "yAude, France" in cb48695100z. The published UNIMARC says it; a conversion that repeats it is faithful.

## What it changed in the measure

On main 024f7c8, 608 facts give 5,352 judgements: 5,317 respected, 35 failures. Before, 561 facts gave 26. The added facts found two more kinds of fault:

- the filler `xxx`, which is no language code, is published as a language in Dublin Core, the graph and Linked Art (cb35331611r);
- an imprint wholly supplied by the cataloguer (INTERMARC 260, first indicator 2) loses that mark in MODS and MARC 21 (cb38416709v, cb38564274n).

`aspects.py` was changed with the outputs at hand: in MARC 21 a date that the source codes may be said in 008, in the graph by its statement "Date of Publication or
Production"; a transcribed imprint does not break a `jamais` on a date of publication, as it did not for a place or a publisher.

## What is left for a cataloguer

27 questions, in the facts files and first on the sheet that `review.py` writes. Many ask whether the record itself should be corrected.
