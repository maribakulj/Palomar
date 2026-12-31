# 0170 — A document is read in the encoding it states

- Status: Accepted
- Date: 2026-12-31

## Context

Every input was read as UTF-8, whatever it said. An ISO-8859-1 MARCXML that
declares its encoding lost each accented letter to U+FFFD; the conversion
exited 0 and the guard found it faithful, since the audit compares the output
with the record as read. A document with a byte-order mark was refused as
malformed XML. The loss happens before the IR, where no loss, audit or
oracle that starts from the record can see it.

## Decision

`palomar.input` is the one way a file or a byte stream becomes text. The
encoding is the byte-order mark's; else UTF-16 when the first characters are
`<?` in it; else the XML declaration's; else UTF-8. The mark is no part of
the text.

Decoding is strict. Bytes that are no character of the encoding, and an
encoding Java does not know (MARC-8), are errors, exit 2, from every command;
nothing is written.

Text given as a string (the API) is already decoded and is not looked at.

## Consequences

A document digest stays the SHA-256 of the text in UTF-8 (batch and stream
agree); it does not change for a UTF-8 document with no mark. A file that is
not in the encoding it states, read until now with U+FFFD, is now refused:
its owner must correct the declaration. ISO 2709 is not read, so MARC-8 is
met only in a mislabelled XML.
