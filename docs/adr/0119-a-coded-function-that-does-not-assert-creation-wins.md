# 0119 — A coded function that does not assert creation wins over the field

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md) (what Dublin Core and MODS write), [ADR 0109](./0109-a-mods-name-s-marc-relator-code.md) (the MODS creator role term)
- Applies: [ADR 0086](./0086-a-marc21-value-of-another-resource.md) (an analytical 711)

## Context

ADR 0071 gives an agent the role of its field: a 1XX main entry is a
creator, a 7XX added entry a contributor. Its coded functions (`$4`, `$e`)
are kept apart. Dublin Core and MODS wrote that role as it was:
- the 100 of BnF 41037928 codes Bertrand de Bacilly an editor (INTERMARC
  `$4 0360`). Dublin Core wrote him `dc:creator`;
- the MODS export wrote a fixed `creator` role term beside his `edt`
  code.

A function that says the agent made none of the content contradicts
"creator". The BnF's own Dublin Core of the same record writes a
`dc:contributor`. The independent review (I4) also found that roles had
never been measured.

What the institutions do, measured on the V8 corpora:
- **BnF Dublin Core** writes a name by the function it codes, not by its
  field. Examples:
  - an engraver's 7XX is a creator 2 015 times out of 2 039;
  - a librettist is a contributor 218 times out of 218;
  - a presumed author of the text (`Auteur présumé du texte`), even as a
    100, is a contributor in all 12 cases. Its INTERMARC code is 0071;
    its UNIMARC code is 330.
- **LoC Dublin Core** (3 957 records) writes every 1XX and 7XX name
  `dc:creator`, whatever its function.
- **LoC MODS** marks the main entry `usage="primary"`, but only a
  personal one: none of the 1 531 corporate and 33 conference names of
  the LoC MODS corpus has the mark.
- **Relator vocabulary:** every LoC relator is an `rdfs:subPropertyOf`
  `dc:contributor`, `aut` included.

## Decision

1. **The role written.** A creator by its field is written a contributor
   by Dublin Core and MODS (`agents/written-role`) when every function the
   record codes for it does not assert that it made the content
   (`agents/creation-unasserted?`). Two kinds of function qualify:
   - a MARC21 function of no part in the content: `edt`, `trl`, `pbd`,
     `pbl`, `prt`, `dst`, `bsl`, `own`, `fmo`, `dnr`
     (`non-creation-relators`). An illustrator, an engraver, a performer
     or an arranger makes some of the content and does not qualify;
   - a BnF function that says the agent's part is presumed or alleged
     (`uncertain-creation-codes`). The codes are INTERMARC 0051, 0071,
     0073, 0151, 0221, 0223, 0271, 0311, 0411, 0471 and 0BE1, and UNIMARC
     330, each kept in its scheme (ADR 0072). Their labels come from the
     BnF's own Dublin Core of the same records. A code not listed is not
     read as uncertain.

   A main entry with no coded function, or with one function that
   asserts creation (`aut`, `egr`, `cmp`), stays a creator.
2. **The rest is unchanged.** The floor keeps the field's role (ADR
   0071). MARC21 keeps the 100. Linked Art is unchanged: its Creation
   already names only an author or a presumed one (ADR 0072).
3. **The change is reported.** Each name written in another role than its
   field's is an `:under-specified` export loss on `:canon/agent`, aspect
   `:qualifier`, cause `:inexpressible` (`export-coverage/role-losses`).
   The re-import audit counts the role difference as that loss.
4. **No creator term beside a contrary code.** MODS writes no `creator`
   role term for such a name; its code role terms stay (ADR 0109).
5. **A contributor is not promoted.** A 7XX stays a contributor, whatever
   its function:
   - a contributor is no false statement about a co-author;
   - promotion would make some names false creators: the BnF writes
     every librettist, and many UNIMARC 702 authors, as contributors.
6. **An analytical 711** (second indicator 2, with a `$t`) is read as a
   contributor, as ADR 0086 reads a 710 (`:map/marc21-analytic-711`).
   The LoC's MODS writes it as the name of a constituent `relatedItem`.
7. **The oracle measures roles** (`dev/oracle/compare.py`).
   - **What is compared:** the roles of a value in a field, as sets. A
     name can be both a creator and a publisher.
   - **Outcomes:**
     - `role`: Palomar states a role the institution does not. It is a
       disagreement.
     - `role-weaker`: Palomar writes a contributor where the institution
       writes a creator or a publisher. It says less and nothing
       contrary, and is not a disagreement.
     - `role-missed`: the institution states a role Palomar does not,
       such as a BnF publisher, which Palomar keeps native. It is a
       loss.
   - **Unstated roles:** a LoC MODS name without `usage` states no role
     (`UNSTATED`).
   - **What the LoC MODS reader now reads:**
     - `originInfo/agent`, the MODS 3.8 publisher;
     - the names of a constituent `relatedItem`, as contributors.

   `dev/oracle/facts.clj` dumps the role Dublin Core and MODS write.

## Consequences

Measured on the oracle corpora: 6 013 BnF INTERMARC, 6 013 BnF UNIMARC
and 4 000 LoC MARC21 records.

| Corpus | Records with a `role` disagreement, V8 code | After this decision | `role-weaker` | `role-missed` |
|---|---|---|---|---|
| LoC MARC21 vs LoC MODS | 0 | 0 | 5 | 0 |
| BnF INTERMARC vs BnF Dublin Core | 14 | 1 | 1 431 | 3 |
| BnF UNIMARC vs BnF Dublin Core | 17 | 4 | 1 396 | 3 |

The V8 count is the V8 facts under the comparison of decision 7. Before
that decision, the comparison counted 1 140 INTERMARC and 807 UNIMARC
records as role disagreements. Nearly all were BnF 7XX entries that
Palomar writes as contributors and the BnF writes as creators: now
`role-weaker`.

The 5 remaining records are explained:
- **BnF 44439843.** A 100 coded engraver (0410). Palomar writes a
  creator; the BnF's Dublin Core writes this one a contributor, but
  writes an engraver a creator 2 015 times out of 2 039.
- **Four UNIMARC records** (39579481, 44927611, 44927710 and the same
  44439843). The BnF's UNIMARC puts the names in a 701, an alternative
  primary responsibility, that is a creator. Its Dublin Core, made from
  the INTERMARC 700, writes them contributors. Palomar follows the record
  it reads.

The LoC's 5 `role-weaker` names are 100 editors and translators that
Palomar now writes contributors and the LoC's MODS marks primary.

Not done here:
- the function of a 264 event (production, distribution, manufacture),
  review I2;
- an 856 of second indicator 1 that names a part (`$3`), review I3.

Both are left for their own decisions.
