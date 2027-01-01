# 0132 — A MARC 21 indicator is never guessed

- Status: Accepted (partially superseded by [ADR 0247](./0247-a-title-with-no-filing-mark-is-filed-from-its-first-character.md))
- Date: 2026-12-26
- Amends: [ADR 0124](./0124-the-marc21-export-writes-the-indicators-a-source-states.md) (the indicators a source states), [ADR 0053](./0053-marc21-for-museum-objects.md) (the MARC 21 object profile)

## Context

The review of 2026-12-26 asked for a check of the MARC 21 indicators left
blank where MARC 21 defines no blank, and of the object profile's
defaults. It also asked to prefer a declared loss or an explicit refusal
to a false value. Three defaults of the object profile (LIDO to MARC 21)
said what the source does not state:
- Leader/06 `r`, a three-dimensional artefact, for an object no work type
  tells. On 1 000 museum-digital records, 152 had no type;
- a person's name as entered under the surname (100/700 first indicator
  1), and a group's as in direct order (110/710 first indicator 2);
- a title with no nonfiling characters (245 second indicator 0), even
  when it begins with an article ("Die Nachtwache").

The bibliographic export wrote the indicators a source states (ADR 0124),
and left the others blank, with no loss declared for them. Its 505 and 511
were written with a blank first indicator, and its 240 with two blanks.
MARC 21 defines no blank for these.

## Decision

1. **No guessed value.** An indicator the source does not state is
   written only where a rule gives it whatever the resource. Two such
   rules:
   - the 245 first indicator says whether a main entry is written;
   - a 505 first indicator 8 and a 511 first indicator 0 say "no display
     constant", and say nothing about the contents or a cast. A 240 first
     indicator 1 says "displayed".
2. **Nonfiling characters** (245 and 240 second indicator) are written
   when certain (`indicators/nonfiling`). The count is 0 when the title's
   first word is no initial article in any language, and is not elided or
   prefixed. Otherwise the count depends on the language, and nothing is
   written. A title in the Arabic or Hebrew script is never certain. A
   MARC 21 source's 240 gives its own indicators, as its 245 does.
3. **Declared.** Every indicator written with a value MARC 21 does not
   define for it (`indicators/defined`) is declared as an export loss
   (`:marc21/indicators`, `:under-specified`, `:cause :inexpressible`).
   This covers a blank name form or a blank nonfiling count. It applies
   to both exporters.
4. **Object profile.**
   - An object no work type tells is not written (`->marcxml` gives nil).
     Its refusal is declared, with each value it held, and the conversion
     counts it refused (ADR 0131).
   - The form of a creator's name, which LIDO does not state, is blank.
   - The 245 first indicator is 1 only when a main entry is written. The
     first creator may be of no stated kind, and then it is a 720.

## Consequences

Measured on the first pages of the development corpora (20 pages of each BnF corpus, 40 of the others):

| Corpus | Records | Written | 245 ind2 0 | 245 ind2 blank (declared) | Other undefined, declared |
|---|---|---|---|---|---|
| bnf-intermarc-bib | 1 000 | 1 000 | 813 | 188 | name form: 100 424, 110 183, 700 179, 600 21, 610 8, 710 1 |
| bnf-unimarc-bib | 982 | 982 | 761 | 223 | name form: 100 520, 700 351, 600 131, 110 25, 610 12; 240 ind2 27 |
| loc-marc21 | 3 968 | 3 968 | the source's | — | 110 ind1 2, blank in the source |
| dnb-marc21 | 3 000 | 3 000 | the source's | — | none |
| museum-digital-lido | 1 000 | 848 | 665 | 183 | — |
| staedel-lido | 469 | 469 | 378 | 91 | name form: 100 442, 700 41 |
| ycba-lido | 300 | 300 | 215 | 85 | name form: 100 299, 700 294, 710 17 |

- An INTERMARC name heading states no form of name the export reads. Reading
  it, and counting an article's characters by the title's language, are
  coverage improvements, left for after V1.
- A MARC 21 validator that checks indicators reports the declared blanks.
  Each one is in the loss report.
- Tests: `palomar.plugins.marc21.indicators-test`.
