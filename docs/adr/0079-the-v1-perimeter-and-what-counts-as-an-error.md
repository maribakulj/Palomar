# 0079 — The V1 perimeter, and what counts as an error

- Status: Accepted
- Date: 2026-12-22

## Context

The V1 must write no false value and, second, lose as little as it can.
No test proves that no record a converter has not seen will be converted
wrongly, so a promise of "no error" has to say what it rests on, and
where it holds.

The instruments measured so far say what they can see. The fidelity audit
compares an output with Palomar's own reading of the source: a misreading
at import passes it (a 619 `$z` "Antiquité" read as a term's source, ADR
0078), and so does a value the source itself carries badly and Palomar
copies (7 to 9 BnF UNIMARC records out of 2 000 write the non-sorting
mark U+0088 at the head of their title). Mutation testing finds that the
audit flags 95.3 % of the errors injected into honest outputs
(`docs/eval/campaign-2026-12.md`, §9). The campaign reads eleven corpora
in seven source formats and writes thirteen targets; Palomar reads five
more source formats and writes five more targets that no corpus measures.

## Decision

1. **The perimeter.** The V1 guarantees a conversion when its source and
   its target are both measured by the campaign on real corpora:
   - sources: MARC21, UNIMARC, INTERMARC (bibliographic and authority
     records), MODS, Dublin Core, LIDO, IIIF Presentation, and an OAI-PMH
     response whose metadata format is one of these;
   - targets: MARC21, MODS, Dublin Core, IIIF, N-Triples, Turtle, JSON-LD,
     N-Quads, TriG, PROV-O, CIDOC CRM (with and without the LRMoo view),
     Linked Art.

   EAD, EAC-CPF, INTERMARC-NG, the EDN pivot read back, and the targets
   EDN, MARC21 archival, fonds, authority and object are experimental: they
   run, are tested on fixtures, and carry no guarantee beyond the tests.
   `palomar.perimeter` holds the lists. `formats` prints them; a conversion
   outside them prints a warning; the run manifest records `:perimeter`
   (`:guaranteed` or `:experimental`). A mode that refuses such a
   conversion comes with the quarantine of flagged records.

2. **What an error is.** A conversion errs when its output states:
   - **E1** an altered value: a stray character, a truncation, a value in a
     form its source does not give;
   - **E2** a misread value: the right text, but from the wrong field, or of
     the wrong kind;
   - **E3** a misattributed value: the right value on the wrong entity or in
     the wrong role;
   - **E4** an invented value: one no source field carries;
   - **E5** a silent loss: a source value neither written nor reported;
   - **E6** an invalid output: one its target's schema or syntax rejects.

   A value reported lost is not an error: it is a loss, and the V1 counts
   it as such.

3. **Safety before loss.** When reading more would risk one of E1 to E4,
   Palomar does not state the value as a fact: it reports it lost, or
   states it as a proposal, absent from a published output by default. A
   word that a table lacks is reported, never guessed.

4. **What the V1 guarantee rests on.** Three things, published with the
   release:
   - invariants pinned by tests on any input: no silent loss within the
     perimeter (E5), no control character and a schema-valid output (E1 in
     part, E6);
   - a measured bound: a reference corpus of records drawn at random, 300
     per guaranteed source format, checked field by field by a person who
     catalogues; no error of E1 to E4 found among *n* records bounds the
     error rate at 3/*n* at 95 % confidence (under 1 % for 300). Until such
     a check is done for a format, the release says that its bound is not
     measured;
   - the campaign: every record of the eleven corpora faithful, every
     applicable mutation flagged, every disagreement with a second reading
     (the same BnF record in INTERMARC and UNIMARC, the LoC stylesheets)
     explained.

## Consequences

The V1 promises less than "no error ever", and can show each part of what
it promises. A conversion outside the perimeter still runs, with a warning
in its report and its manifest. Widening the perimeter takes a corpus, a
campaign and a reference check, not a new mapping alone. Each reading
added to cut losses must keep the invariants, the campaign and the
reference check at zero error, so some values stay reported lost in the V1
that a less careful converter would write.

## Alternatives

- *Guarantee every format Palomar reads and writes.* Rejected: five sources
  and five targets have no corpus; a guarantee there would rest on fixtures
  only.
- *Refuse conversions outside the perimeter by default.* Rejected for now:
  it would break uses that the tests cover and the users rely on; the
  warning and the manifest say the status, and the strict mode refuses.
- *Count agreement with another converter as correctness.* Rejected: two
  mappings can agree on the same mistake; only a checked reference corpus
  measures correctness.
