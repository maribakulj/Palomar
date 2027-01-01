# ADR 0213 — A document that is not what it is said to be is refused

- Status: Accepted
- Date: 2027-01-01

## Context

The fidelity audit compares an output with what Palomar read. When it read the
wrong thing, the audit agrees with it. The audit of 2027-01-01 found four ways
to a conversion that says "faithful", exit 0, of a document it did not
understand: an HTML error page, or a wrapper of several descriptions, read as
one empty Dublin Core record; UNIMARC read as INTERMARC (the language as the
author); the first of two concatenated XML documents read and the second
ignored; a IIIF Collection read as a Manifest (ADR 0206).

## Decision

What a document says of itself is checked before it is read:

- an XML input is read to its end and must be one well-formed document
  (`palomar.xml/parse-str`), a JSON input one value (`palomar.input/json-value`);
- a Dublin Core document has Dublin Core elements under its root, or is an
  empty `oai_dc:dc`; one that holds several descriptions is refused, and its
  children that are no Dublin Core are reported as losses;
- a record whose `format` attribute names another MARC family is refused, in
  batch and in stream, naming the `--from` to use;
- a stream decides what a record is from the same elements as a batch: a
  MARCXChange record with no `id` was dropped by `--stream`, and by it alone.

## Consequences

These inputs were converted, and now exit 2. A record that declares no family
is read as asked: LoC MARC 21 read with `--from unimarc` is still not
detected, since many UNIMARC files use the MARC 21 slim namespace.
