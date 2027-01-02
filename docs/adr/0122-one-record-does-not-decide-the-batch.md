# 0122 — One record does not decide the fate of the batch

- Status: Accepted
- Date: 2026-12-25
- Amended by: [ADR 0182](./0182-a-marcxchange-record-is-identified-by-its-ark-or-its-001.md) (a MARCXChange record with no ARK)
- Amends: [ADR 0090](./0090-a-guarded-conversion.md) (what a guarded
  conversion writes)

## Context

The independent review (I5, I6, M6) found three ways in which one record,
or none, decided a whole conversion wrongly.

1. **A record with no identifier.** A MARC21 file whose first record has
   no 001 failed whole (exit 2, nothing written), even under `--guard`.
   ADR 0090 promises that a guarded conversion names each withheld record
   with its reasons and writes the rest. Other readers behaved in other
   ways:
   - a MODS record with no `recordIdentifier` or `identifier` failed
     the file the same way;
   - a MARCXChange record with no `id` attribute (the ARK) was not
     read as a record at all, and was dropped without a word.
2. **Two records with one identifier.** Two MARC21 records with 001 "42"
   and no 003 merged into one manifestation, with two titles, with no
   warning. The audit judged the output faithful: it checks each record's
   output against that record, and each output held its record. Only LIDO
   flagged a duplicate, and only as a warning.
3. **An empty conversion.** Run with `--from mods` on a MARC21 file, the
   conversion read no record, wrote nothing and exited 0. The MARC
   readers refuse a document that is not theirs; the MODS reader did not.

## Decision

1. **A record with no identifier is not converted; the others are.**
   - Which readers: MARC21 (no 001), INTERMARC and UNIMARC (a
     MARCXChange record with no ARK, recognised by its leader or its
     fields), and MODS (no `recordIdentifier` or `identifier`, and no
     `:record-id` given).
   - Each of these readers gives such a record a place-holder id that is
     valid only inside this conversion, and an `:error` diagnostic,
     `:record/no-id`.
   - The conversion writes no record that carries it, in batch, in stream
     and under the guard alike. Its id names nothing outside the run, and
     an IRI minted from it would.
   - The result's `:unidentified` lists each such record by its 1-based
     place in the document (`:at`). The CLI report names each one.
2. **A second record with one identifier is not valid.**
   - Each record after the first whose id is already used in the
     conversion carries an `:error` diagnostic, `:record/duplicate-id`.
     This holds in batch and in stream, where the ids seen are kept as
     64-bit digests (`digest-set`), for every format.
   - So the conversion's `:invalid` counts and names it, a guarded
     conversion withholds it (`:invalid`), and `--fail-on-invalid` refuses
     the conversion.
   - Two records with one 001 and two 003s keep two ids (a control number
     is qualified by its organisation, `palomar.plugins.marc21`), so
     they are not duplicates.
   - The LIDO reader's own warning (`:lido/duplicate-id`) stays. It says
     why the two ids coincide.
3. **A conversion that writes no record fails.**
   - `convert` then exits 3 and publishes nothing, with its report on
     stderr. This holds whether no record was read, every record was
     unidentified, or the guard withheld every record.
   - An OAI-PMH response whose records are all deleted at the source is
     not empty: it exits 0, and its report lists the deletions.
4. **The MODS reader refuses a document that is not MODS.** A document
   whose root is neither `mods` nor `modsCollection`, and which holds no
   `mods` element, is refused (exit 2), as the MARC readers refuse one.

## Consequences

- A catalogue export with one bad record converts everything else, and
  says which record it left out.
- Concatenated exports with no 003 no longer merge distinct records
  silently.
- A chain that runs `convert` sees a non-zero exit when nothing was
  converted. Exit 3 tells this case apart from an error (exit 2).
- Behaviour changes for an empty but well-formed collection, which used
  to exit 0 with a warning.
- The audit still judges each record against its own output, and so
  still finds each of two records with one id faithful. A duplicate is
  reported through the conversion's validity, which the guard reads.
- **Not done here.** The Dublin Core reader reads a single record from
  any XML root, because Dublin Core comes in many wrappers (`oai_dc:dc`,
  `rdf:RDF`, SRU records). It does not refuse a foreign document. A
  foreign document read as Dublin Core gives a record with no title, and
  every element of it is reported as unread.
