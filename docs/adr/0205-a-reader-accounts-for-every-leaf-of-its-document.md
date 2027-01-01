# 0205 — A reader accounts for every leaf of its document

- Status: Accepted
- Date: 2027-01-01
- Extends: [ADR 0015](./0015-loss-model.md), [ADR 0102](./0102-an-iiif-loss-names-what-it-loses.md)

## Context

A reader reported what it does not read from a list: EAD and EAC-CPF the
names of the elements it knew not to read, IIIF the keys it knew. What its
author did not foresee was lost in silence: 27 normalized dates of one EAD
finding aid, the image services of every IIIF manifest, every attribute of a
LIDO record. INTERMARC-NG reported nothing.

## Decision

One step, `palomar.plugins.unread`, for the readers of a tree that is not
MARC (LIDO, EAD, EAC-CPF, IIIF, INTERMARC-NG). A document is its leaves:
each element with text of its own and each attribute, or each scalar of a
JSON value. A reader gives the paths it read, which are the evidence of its
natives; every other leaf is a `:dropped` import loss naming its field and
its value, once per record with its number.

What is deliberately not reported is in the reader's `ignored` table, each
name with its reason: what carries nothing of the description (a schema
location), or what decided how another value was read (an actor's type).

## Consequences

An attribute is a loss of aspect `:qualifier`, its field `element.attribute`.
In EAD and EAC-CPF a value is named by the part of the unit it is in
(`controlaccess`), and is on the unit it describes.

Reports are longer: a LIDO record of the test corpora has 45 to 235 import
losses, most of them languages and sources of terms. The retention, which
counts the import losses, is lower for the same output: it was overstated.
