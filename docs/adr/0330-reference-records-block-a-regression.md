# 0330 — Reference records, whose facts are not read off Palomar, block a regression

- Status: Accepted
- Date: 2027-01-02

## Context

Palomar's tests mostly say what its author expected of the code. The fidelity audit compares an output with the facts that Palomar itself
read, so a field read wrong is written wrong, and passes. `dev/acceptance` is independent, but it measures large lots by rules; it does not
run in CI. `test/fixtures/record-gold` is independent and runs, but holds the graph and Linked Art only, in a form that a cataloguer cannot check.
The two audits of 2026-12 and 2027-01 both ask for records checked by hand that block a merge before any new field or format.

## Decision

1. `dev/reference` holds a small, frozen set of real BnF records, each in the INTERMARC and, where the BnF gives it, the UNIMARC that it publishes.
2. The facts expected of a conversion are written from the raw record and the published documentation of the formats, never from an output.
   A fact is stated (`dit`), never stated (`jamais`), stated with its doubt (`doute`), or stated somewhere or declared lost (`signale`).
3. A record is *proposed* until a named person accepts each of its facts. The validation bears the digest of the facts and of the raw record:
   a change to either makes it a proposal again, and the check fails until that is settled. No program may write a validation of its own:
   a second reading by a model is recorded apart (`reread.tsv`), and counts as none.
4. The facts that Palomar does not respect today are listed in `known-failures.tsv`. CI fails on a failure that is not listed, and on a listed
   one that is mended, so that the list only shrinks while the facts stay the same. An expectation is not changed to let a change pass: a wrong one is corrected for a reason found
   in the record or in a standard, which the commit gives.
5. The outputs are read by the readers of `dev/acceptance`, which share no code with Palomar.

## Consequences

A change that loses or distorts one of these facts is seen on its pull request. A proposed record blocks as a validated one does, but it proves less:
its author may have misread the format, and the same kind of program wrote Palomar.

The set says nothing of how often Palomar errs. Most of its records were chosen for faults already found, and a few dozen records bound no rate.
A fault of the readers in `dev/acceptance` is shared. A declared loss is matched by the name of its field, not by its value.
