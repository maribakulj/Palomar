# 0254 — A record takes a time proportional to its length

- Status: Accepted
- Date: 2027-01-01

## Context

Linked Art took 21 seconds for a record of 300 publication fields, and a value
with a run of tens of thousands of spaces or commas took minutes. The first
looked through every claim for each object; the second is what `[\s,]+$` costs,
tried again from each character of a run that does not end the value.

## Decision

- What is looked up for each object of a record is indexed once for the record.
- The values a mapping joins within a field are grouped by field once, not looked
  for again for each field; the agents of a record are found by field.
- A pattern that strips or finds the end of a value starts only where its run
  does: `(?<![\s,])[\s,]+$`. No pattern has two parts next to each other that can
  share the same characters.
- A text longer than 200 characters is no date, and is not parsed as one.

## Consequences

- `palomar.large-record-test` bounds both.
