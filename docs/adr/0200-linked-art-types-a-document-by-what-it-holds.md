# 0200 — Linked Art types a document by what it holds

- Status: Accepted (partially superseded by [ADR 0243](./0243-every-linked-art-document-validates.md))
- Date: 2026-12-31

## Context

Linked Art called every record of a library format a `LinguisticObject`, the
images, recordings and games too, and labelled a record with no title by its
internal URN.

## Decision

The class of the document is read from the record's content type, and from the
leader's type of record when it codes none:

- text: `LinguisticObject`;
- a still image, a map, a moving image: `VisualItem`;
- a program or data: `DigitalObject`;
- music, a score, a recording, a performance, an object, a mixture, or a
  record that says nothing: `PropositionalObject`. Linked Art documents no
  narrower class for a published recording or score, and this one says of it
  only what is true.

The record describes a publication, an F3, which is conceptual. `HumanMadeObject`
is the class of one physical thing (E22, disjoint from E28): it stays that
of an Item or a museum object. `Set` is for members gathered by somebody, which
a published series of prints is not said to be.

Statements are `referred_to_by`, classified by the AAT term where there is
one. The language is `language` for a text, which alone has the property, and
a Language Statement otherwise. A document with no title is labelled
"[no title in its source]", and has no name.

An identifier's type is that of its kind (`palomar.plugins.identifiers`) when
the AAT term is known: ISBN, ISSN and record number. The others have none.

## Consequences

The official JSON schema is stricter than the model in places this uses
(`created_by.part`, `part_of` and `used_for` of a `PropositionalObject`,
`about` and `subject_to` of a `DigitalObject`): these documents do not
validate strictly against it.
