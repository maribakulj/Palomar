# 0286 — A code is its term, and a heading is whole

- Status: Accepted
- Date: 2027-01-02

## Context

The BnF's audiovisual catalogue says the genre of a document by codes (640, 645), and a
review of a book for children its genre, its readers and its opinion (833). They were
declared lost, or the code was written. A heading of an older catalogue of recorded sound
(649 `Danses $b Orchestre`) lost its second part, and a bookseller's class (689) had no
target.

## Decision

- A code is written as the term the BnF gives it in the UNIMARC of the same records, where
  one code has always the same term (`resources/palomar/vocab/bnf/coded-terms.edn`, `coded-terms/term`): 640 and 645 are
  genres of the list `frTAV`, 833 `$l` a genre of the CNLJ, `$m` a note of audience, `$n` the
  opinion, in words. A code with no term there (640 `11702`, which the BnF writes with none) is declared under its own
  subfield, and no target has the bare code. A code said twice is one term.
- A 649 is an index term with its `$b`. A 689 `$a` or `$q` is an index term of the source its
  `$2` names; its `$c`, a code of that source's own, is declared.
- UNIMARC 608 `$k` says who gave the genre: it is no part of it, and is declared.
- Where two fields begin alike (`Jazz`, `jazz, blues et gospel`), the audit judges a heading
  by the one it has most of. It refuses a heading without a part its field gives.

## Consequences

- A record of an audiovisual document has its genre in every target.
- A code those records do not show stays declared until its term is known.
