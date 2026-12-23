# 0082 — The audit's blind spots

- Status: Accepted
- Date: 2026-12-23
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (E1, E3, E5)

## Context

The mutation campaigns (`dev/campaign/mutate.clj`) wrap each target's
exporter with an operator that makes its output wrong in a known way, on
real records, and count how many the fidelity audit flags. On 19 December,
over the eleven corpora, nineteen operator-corpus pairs fell short of 100 %.
Read one by one, they were of three kinds.

**The tool's own misses.** An operator that changes the text but not what
it says is no mutation. Two N-Triples operators swapped the first two
`P14_carried_out_by` or `P1_is_identified_by` objects they met, often of one
subject: the same graph, written in another order (all 17 misses on the LoC
MARC 21 corpus, all 61 on YCBA). A Linked Art operator dropped the first of
two identical types. Another moved the production's actors to its
influences but left them on its parts, which still say who carried it out.

**Real blind spots of the audit.**

- A Linked Art time-span's two ends were compared by year: swapping the
  first and last day of a year, which makes a span end before it begins,
  went unseen (YCBA: 117 of 150 missed).
- A loss that left the value written (a title's language with no AAT term,
  `:aspect :qualifier`) excused the name missing, or written as a statement
  (YCBA: 150 of 150 missed). `reported?` already made that distinction;
  the Linked Art audit's `label-reported?` did not.
- A label written in a role the record never gives it was excused by any
  loss naming that label (an actor also listed as a participant, whose loss
  says the participant is not written, then written as what the object is
  about), and a missing maker by the loss of his other occurrence.
- A name whose role the source does not state was written to Dublin Core as
  `dc:creator`, reported as a guess, and the re-import audit read "a role the
  source never stated may be written as any": a creator rewritten as a
  contributor, or the reverse, could not be seen (LoC MODS: 0 of 137).

**A silent loss.** The MODS importer did not read `name/role/roleTerm`, and
said so only in its namespace doc: 855 of the 2 762 LoC MODS names state a
role term, 770 a `usage`.

## Decision

1. **An operator applies only when it changes what the output says**: for
   N-Triples the same graph, for Linked Art and IIIF the same JSON documents,
   is no change (`equivalent?`). The two N-Triples swaps exchange the objects
   of two triples of two distinct subjects; `maker-to-influence` moves the
   actors of the production's parts too; `drop-one-type` drops every
   occurrence of the first type.

2. **A Linked Art time-span that begins after it ends is an altered value**,
   unless the record states it so (museum-digital writes a year before the
   common era as `-0560-12-31` to `-0560-01-01`: written as the source says
   it, compared date by date on each span).

3. **A loss that leaves the value written accounts for no label**, missing
   or in another role (`written-aspects`: qualifier, granularity,
   provenance).

4. **A loss says a value is not written, never that it is written
   elsewhere.** A label in a role the record does not give it is invented,
   whatever loss names it. Measured on the 900 LIDO records of the three
   corpora, no honest output needed that exemption. For the maker's role, a
   loss about an actor who did not carry the production out accounts for no
   maker missing.

5. **A role the source does not state is no role.** Dublin Core writes such
   a name as `dc:contributor`, as the Library of Congress MODS → DC
   stylesheet (MODS3-7_DC_XSLT1-0.xsl) does: `dc:creator` only for a role
   term creator. The re-import audit reads a role-less agent back only as
   the target writes no role (`unstated-role`: `:contributor` for DC, none
   elsewhere), never under a guessed one. A role DC has no element for is
   a `dc:contributor`, reported.

6. **A MODS name's role is read, or reported.** A `roleTerm` creator (text
   `creator`, or the MARC relator code `cre`) is read as the creator, and
   the MODS export writes it back; every other role term, and `usage`, is an
   import loss naming the name and what was not read. Reading the others is
   loss work (V7), not safety.

## Consequences

- A DC output from a source that states no role (LoC MODS: two names in
  three) now says `dc:contributor` where it said `dc:creator`. That is less
  than it said, and no longer more than the source does.
- The mutation score now counts mutations, not rewrites, and the blind spots
  it found are tests (`palomar.audit-blind-spots-test`,
  `palomar.plugins.mods.name-role-test`).
- What stays out of reach of the audit is listed with its reason in the V3
  row of the V1 plan, after the campaign that measures this decision.
