# 0288 — What the other subfields say

- Status: Accepted
- Date: 2027-01-02

## Context

About ninety subfields of the BnF's records were declared under a field that was otherwise
converted, or not read at all. Each was taken by its frequency. It is carried when its meaning
is given by the BnF's documentation or its own UNIMARC of the same records, and the target
can say it truly.

## Decision

- **Links.** INTERMARC 761 (a parent), 768 (a supplement), 775 (another edition), 480, and the
  `$f $y $1` of a 432 and `$h` of a 142; UNIMARC 325 (a reproduction, its ISSN, holder and
  address), 452 `$b $p`, 454 `$h`, 488 `$b`. A link says what the other resource is, and its
  number by its kind.
- **Titles.** 248 and 753 `$d`, other titles of a serial and their dates. 245 `$v`, the place of
  a print in its book, is a note, not a part of its title.
- **Languages.** 041 `$d $e $h $i`: of the summary, of the subtitles, of what goes with it.
- **Numbering, edition, class.** 255 `$e`, 250 `$s` (the state of a print), 675 (UDC).
- **Notes, with the label the BnF's UNIMARC has.** 308 and its place (`Filigranes`), 520 and 524
  (`Incipit`, `Incipit musical`; UNIMARC 036), 545 `$c` (`Contremarque`), 286 `$h`; 317 `$p` (a prize, a
  UNIMARC 334); UNIMARC 329 `$c` and `$k` (the opinion, and who gives it), 334, 464 with several titles, and the transcribed imprint and mention of an old book
  (214 `$s $r`).
- **A year coded in part** (`16..`) is said as it is coded, and is no W3CDTF date.
- **Declared, each under its own subfield.** What is a code whose term no record shows
  (072, 093, 630, 689 `$c`, 128 `$a`), a management field (015, 017, 044, 9XX), a value another
  field has in full (042, in the 034; 620, in the 260), and what is not known to be what it looks
  like (369 `$d $f`, 410 and 450 `$d`, 432 `$k`, 461 `$y`, 282 `$a $n $i $m`, 280 `$f`, 243 `$p`,
  545 `$b $d $f $g`, 260 `$e` with no address, 022 `$c`).

## Consequences

An institution that needs a declared subfield finds it in the loss report by its name.
