# 0313 — An element is written once

- Status: Accepted
- Date: 2027-01-02

## Context

Two fields of a record may say the same: a variant title in two subfields, a date
in two publications, a designation of the medium in two titles. 638 records of 8,000 had a
Dublin Core element twice in the same words, and 326 a MODS element.

## Decision

An element of a Dublin Core or a MODS record, a field of a MARC 21 one, and a
statement or an event of a document of Linked Art is written once. Two elements of
one text and other attributes are two, and so are two creators of one name that Linked Art
states by name only (ADR 0118): they may be two persons. Inside a field (`264 $a Paris : $b A $a Paris : $b B`)
the order means something, and nothing is removed. Nor is a 048, whose repetition
is the number of instruments.

## Consequences

No text is lost, so no loss is declared. The audit takes an element for each field of
its words, and refuses an element said twice.
