# 0124 — The MARC21 export writes the indicators a source states

- Status: Accepted
- Date: 2026-12-25

## Context

The MARC21 export wrote most indicators blank (review I1). Measured on
the 2 000 LoC outputs:
- 245 was `[  ]` every time;
- 600 was `[ 0]` and 610 was `[ 0]`.

MARC 21 defines the first indicator of each of these fields:
- 245: whether the title is an added entry, 0 or 1;
- 600: the form of the name, 0, 1 or 3;
- 610: the type of the corporate name, 0, 1 or 2.

A blank there says nothing that the field defines. The XSD does not
check indicators, so no invariant caught this. Since R2, a MARC21
source's own first indicator was already copied for a name heading
(100/110/111, 700/710/711). Indicators of other fields, and of other
sources, were not.

The values are known on the native field fragments: the reader keeps
each field's `:ind1` and `:ind2` on its locator. A UNIMARC name's form
of name indicator is its second:
- 700–702 and 600: 0 for a name entered under the forename or in
  direct order, 1 under the surname;
- 710–712 and 601: 0 inverted, 1 under the place or jurisdiction, 2 in
  direct order.

These are the codes of the MARC21 first indicator of 100/700 and of
110/710 (and 600, 610).

## Decision

1. **245.**
   - When the title was read from a MARC21 245, that field's two
     indicators are written.
   - Otherwise, the first indicator says whether the export writes a
     main entry (100/110/111): 1 if it does, 0 if not. This follows the
     field's definition and LC practice. The second, the count of
     nonfiling characters, stays blank: no other source states it, and
     a 0 would claim that a title such as "Le titre" files under its
     article.
2. **Name headings.** A UNIMARC name heading's form of name indicator
   is written as the MARC21 first indicator when it holds one of the
   codes above. Any other value is written blank. This includes the
   fill character `|`, which says that the indicator was not coded.
3. **Subject fields.**
   - The first indicator of a MARC21 subject field is copied when the
     export writes that same field.
   - A UNIMARC 600's form indicator is written as a 600's first
     indicator, and a 601's as a 610's or 611's.
   - A family stays 3, as before.

## Consequences

First indicators that the export now writes, out of those it wrote
blank:

| corpus | 245 | 600 | 610 | 611 | 710 |
|---|---|---|---|---|---|
| LoC MARC21 (4 000 records) | 4 000 of 4 000 | 205 of 205 | 137 of 137 | 5 of 5 | — |
| BnF UNIMARC (2 598 titles) | 2 598 of 2 598 | 0 of 612 | 0 of 74 | — | 35 of 35 |

- **BnF UNIMARC.** The BnF writes the fill character `|` in its 600,
  601, 700–702 and 710 form indicators. Those stay blank: the source
  does not code them. Its 712s are coded (`0 2`), and are the 35 710s
  above.
- **Not done here.**
  - An INTERMARC source does not reach the MARC21 export.
  - Indicators that no source states, such as 245's second outside
    MARC21, stay blank.
