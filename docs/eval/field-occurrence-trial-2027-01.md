# Would keeping each field whole have prevented the faults? (2027-01-02)

The question of the trial behind [ADR 0320](../adr/0320-a-rule-reads-a-field-as-it-stands.md).
**Answer: not those of the MODS that the rule engine writes.** The fields were already
whole. For the other readers the trial shows nothing, and one fault of theirs is of this kind.

**Corrected after an independent counter-check** (PR 182,
`docs/eval/field-occurrence-counter-check-2027-01.md` on its branch). It finds the same
counts, and two errors of this report:

- It generalised. The engine feeds about a quarter of the MODS values, and no place,
  publisher, date or title. The *before* version wrote no `<publisher>` and no `<placeTerm>`
  at all (checked here: 0 and 0), so 302 = 302 says nothing of their faults.
- It laid the fault of `cb38564274n` to equal claims merged on the floor. The cause is
  `events/own-parts`, which compares subfields by their text. By their rank, the
  counter-check counts 24 false values for 74 in N-Triples and 27 for 58 in Linked Art.

## Method

- Records: 5 292 INTERMARC records of the BnF, distinct by ARK (the development corpus,
  lot A and the broad lot of 2027-01). They were used for development: this measures a
  difference between two versions, and no quality on unseen records.
- Target: MODS. Judge: `dev/acceptance`, which shares no code with Palomar, as it is
  at `4108e58`, without the MARC 21 and Linked Art schemas.
- *Before*: `20c9024`, main before the V1 corrections. *Today*: `4108e58`.
- In each, the same tree with and without the reading of ADR 0320. In *before*, the
  engine is put in first without the new reading (3 documents change), so that only the
  reading differs. Its rule for the 100, which joined across the record, is given its field.

## Result

| | false values | MODS documents changed by the reading |
|---|---|---|
| before | 302 | |
| before, fields read whole | 302 | 3, by order alone |
| today | 131 | |
| today, fields read whole | 131 | 11, by order alone |

The counts are the checker's. Those of today were not each read: some may be codes the
checker has no term for (`Technique et support`, 87 of the 131).
Two records of today named agents in another order than their source, and no longer do.

The first version of the trial did harm: it repeated a technique coded for several pieces
(`aquarelle, gouache, aquarelle, gouache`, 2 records). Corrected, and tested.

**Measured again on main at `024f7c8`** (PR 178, the MODS ledger of ADR 0300), fields read
whole or not: 131 false values and 131, 11 documents in another order; of the 5 292
records, none differs in the losses its export declares, nor in
what the ledger's audit says of it (5 291 faithful, 1 flagged, the same one). The limits
ADR 0300 states are therefore as they were: of two equal native values the ledger cannot
say which is lost, and a value two fields give is tied to them by its evidence. Both
follow from a fact being `[subject predicate value]`, which this trial does not change.

Other measures: no N-Triples line changes in 1 275 records. With MARC 21 and UNIMARC
read the same way, 12 MODS documents of 9 096 change (Library of Congress, DNB, BnF).

### The 302

| family | values | what was missing |
|---|---|---|
| title joined with the number or the name of its part | 246 | the floor had one string for the parts; ADR 0190 and 0192 gave it the parts |
| filing mark `*` left in the title | 46 | the meaning of a sign |
| a subject without its `$yy` | 6 | a subfield not read |
| a family given as a person | 4 | the meaning of `$e famille` |

## The families of the lots

Read from the contexts of ADR 0080 to 0155 and 0220 to 0298, by one reader. An ADR may
hold several families; it is placed by its main one.

| kind | ADRs | would the trial have prevented it? |
|---|---|---|
| Values of several fields mixed or dropped by the mapping | 0080 (part), 0083, 0097, 0099, 0101, 0155; the 100 of 0253 | **Yes.** All corrected already, most before the V1 lots |
| The order within one field not used: which publisher at which place, which `$3` for which word, which qualifier for which number, which subtitle for which title | 0225, 0230, 0231, 0244, 0275, 0287 (part) | **No.** The order was in the locator. A rule of reading was missing, and each field has its own |
| One value in two fields, one claim | the barcode of PR 178; 0284 (part) | **No.** It would take a claim for each occurrence |
| Two subfields of one text in one field taken for one another, by a reader that compares texts | the publisher's place given to the distributor alone in the graph and Linked Art (`cb38564274n` and others) | **Not by the trial**, which leaves that reader as it was. **Yes by its principle**: the place in the field, in `events` (PR 182) |
| The meaning of a field, an indicator, a code or a phrase | 0220 to 0224, 0240 to 0242, 0247, 0248, 0250, 0255, 0257, 0259, 0271 to 0274, 0276 to 0278, 0280, 0281, 0285, 0286, 0290, 0291, 0295 to 0298 | **No** |
| A field not read, or a loss not declared | 0233, 0234, 0253, 0258, 0270, 0279, 0288 | **No** |
| The form a target asks for | 0243, 0245, 0246, 0249, 0256, 0282, 0283, 0289, 0292, 0293 | **No** |

## What would prevent more

An interpretation, not an observation: most families are of meaning. Against those, the
means at hand are records read by hand, with their expected facts, held against every
change (audit 6, F5), and one table of what each field means, where title, agent and
number fields are today read by several (the mapping, `statements`, `mentions`,
`identifiers`). The second is a hypothesis: no count here supports it.
