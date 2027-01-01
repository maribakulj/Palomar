# 0190 — The floor carries the areas of the description

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0003](./0003-core-vs-canonical-vocabulary.md), [ADR 0167](./0167-a-statement-s-agent-and-date-are-of-the-event-it-states.md)

## Context

An independent check on 1 375 BnF INTERMARC and 1 182 UNIMARC records
(`dev/acceptance`) found that language, extent, subtitle and series reached
no target, and publisher and place reached neither Dublin Core, MODS nor
MARC 21. Each loss was declared. A record without them is still of no use to
a catalogue, and each exporter that needed one went back to the source's
fields on its own.

## Decision

The floor gains one documentary predicate, `:canon/statement`: one area of
the description (ISBD's areas, and the coded language, country and dates),
its parts in the source's order, on a fragment
(`palomar.plugins.statements`). One table says what each field of each MARC
family means; exporters read the floor, not the fields. The parts are not
joined: a target composes its own string or writes each in its element.
Order and repetition are kept, since they say which publisher is at which
place.

What the INTERMARC fields mean is read from the BnF's own conversion of the
same records to UNIMARC (`docs/eval/intermarc-unimarc-2026-12.md`):

- a record of no 245 is titled by its 243;
- a 260 of second indicator 4 is a distribution, as 2 is. ADR 0167 read it as
  a production; that part is superseded;
- 261 is a production, 263 a further address, 270 a manufacture;
- 020, 022, 028 and 038 are an ISBN, an ISSN, a publisher's number and an EAN;
- general notes and the URL are read.

The BnF's `*`, where a title starts filing, is a sorting instruction: it is
no text of the title, as U+0098 and U+009C are not (ADR 0079), and its place
is kept on the field's locator (`:filing`).
The `$t` of a link (UNIMARC 4XX; INTERMARC 4XX, 76X to 79X) is the title of the linked
record and has the mark too: it is read the same way.

`:canon/title`, `:canon/date` and the publisher among the agents are
unchanged, and so are the ids made from them, except where a title held a
filing mark or a record had none.

## Consequences

MODS, Dublin Core and the other sources make no statement yet: their exports
read the older predicates. A subfield the table does not name is still
declared lost (INTERMARC 331, the pieces of a recording, among them).
