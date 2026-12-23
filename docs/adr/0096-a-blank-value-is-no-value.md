# 0096 — A value of white space only is no value

- Status: Accepted
- Date: 2026-12-23
- Amends: [ADR 0009](./0009-mapping-schema.md) (the `:trim` transform)

## Context

The institutional oracle (plan V5) compared HAL's oai_dc, as Palomar reads
it, with HAL's own structured record of the same 3,000 deposits. Four
values were Palomar's alone and in no field of HAL's record: four
`dc:subject` whose text is one no-break space (U+00A0). Palomar read each as
a subject heading, wrote it to every target, and the audit called the
result faithful.

The cause is general. The shape adapter keeps an element's text verbatim
(ADR 0004), and the mapping's `:trim` transform normalises it. `:trim` was
`clojure.string/trim`, which strips what Java calls white space: the ASCII
kinds and most Unicode space separators, but not the no-break spaces
(U+00A0, U+2007, U+202F), the zero-width space (U+200B) or the byte-order
mark. A value of those alone survived the trim as a value. A value of the
other kinds alone was trimmed to the empty string, and the empty string
was placed: a `<dc:creator>` of spaces or of one em space became a
canonical agent `""`, a `<dc:description>` of spaces a note `""`. The MODS
audit flagged the second case; the RDF and Linked Art audits did not.

On the corpora: the four HAL subjects are the only values made of white
space alone; 155 values carry a no-break or zero-width space at an edge
(107 Städel LIDO, 33 HAL, 7 DNB, 4 museum-digital, 3 BnF UNIMARC, 1 BnF
INTERMARC authority).

## Decision

A value of white space only is no value.

- `:trim` strips white space of every kind at both edges: `\s`, the Unicode
  space separators (`\p{Z}`), U+200B and U+FEFF; it returns nil when
  nothing is left (`transforms/strip-space`). Per ADR 0009, a transform's
  nil places no canonical value and leaves an info `:transform-failed`
  diagnostic.
- The Dublin Core spoke's subject and element readings use the same
  function, so a blank `dc:subject` makes no subject fragment.
- The audit does not check a native value of white space only: there is
  nothing for a target to write or to report. It compares values trimmed of
  white space of every kind, as `:trim` does: a native `obesity` followed
  by a no-break space is present when its canonical twin `obesity` is
  written. Without this, the trim alone flagged six pages of the corpora
  (HAL to MODS and DC, DNB to DC) that were faithful.

Ingest stays verbatim: the native value is kept as the source wrote it.

## Consequences

The four HAL subjects and every blank DC element no longer reach the
canonical floor or any target; the 155 values with a no-break or
zero-width space at an edge lose it in their canonical form, and keep it
natively. On the 23 corpus pages that hold such values, the audit's
verdicts to MODS, DC, N-Triples and Linked Art are the same as before. A mapping whose `:trim` met a value of white space only
now yields no value where it yielded `""`.
