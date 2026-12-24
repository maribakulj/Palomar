# 0106 — A MARC21 uncontrolled name is a contributor

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0007](./0007-plugins-as-data.md) (the MARC21 plugin's
  mapping)

## Context

MARC21 720 is an added entry for a name that is not controlled by an
authority file: "Johannes Steck, Erzähler", "Rollinson, T. H., Composer".
The MARC21 mapping did not read it. The LoC's MODS writes it as a `name`,
and the DNB's RDF writes it as an agent. Palomar wrote it nowhere. The
field occurs 24 times in the 3,957 LoC records and 4 times in the 2,944
DNB records.

Its first indicator says whether the name is a person's (1) or not
specified (blank, or 2, "other"). Palomar's agent mentions type each name
as a person, a family or a group. An "other" name could be any of them,
and the default type of a mention without a kind is a Person, which a
group is not.

## Decision

1. The `$a` of a 720 is a `:canon/agent` with the role `:contributor`, as
   a 700's is. A 720 that names a work (`$t`) is left out, as a 700's
   related work is (ADR 0086).
2. A 720 makes no mention. The floor holds its name. The RDF view, which
   types each agent, does not write it and reports it lost. Its `$e` and
   `$4` stay native and are reported where they are not written.

## Consequences

- DC, MODS and MARC21 write the uncontrolled names of the LoC and DNB
  records.
- A 720 reaches neither the RDF view nor the reconciliation of agents.
  Typing an "other" name would be a guess.
