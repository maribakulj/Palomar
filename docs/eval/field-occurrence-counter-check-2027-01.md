# Counter-check of the field-occurrence trial (2027-01-02)

An independent check of the trial of PR 179 (ADR 0320, its branch:
`docs/eval/field-occurrence-trial-2027-01.md`), which found 302 false values before and
after, 131 and 131 on main, and concluded that keeping each field whole prevents none.

**Its numbers are right. Its general conclusion is not supported, and is false for the graph
and Linked Art.** Its recommendation, no new model, still stands, for a reason measured here.

## Method

The same 5 292 INTERMARC records, converted again from `20c9024` and `024f7c8`, each with
and without the reading of ADR 0320 (the tree "before, fields read whole" was not
published, and is rebuilt here). Judged by `dev/acceptance` as of `024f7c8`, and again as of
`7fa2787` (PR 180), which has more rules. The official schemas were not used. These records served
development: this compares versions, and measures no quality on unseen records.

## 1. The reading was active, and the two lists are the same

- A built record (700 Hay, Avraham; Cohen, Ruth; Hay, Daniel) comes out in two orders,
  with and without the reading, on both versions.
- On main, the 131 findings are the same one by one. Before the corrections, 300 of 302 are,
  and two differ by what the newer engine writes.
- 11 MODS documents change on main, by order alone, as reported.

## 2. Why the numbers could not move

- **The code under trial feeds a quarter of the MODS.** Marking every value it reads marks
  10 358 of 45 368 values (1 700 records): notes, identifiers, names. No place, publisher,
  date, title proper, subject or extent passes through it. Those are read from the whole field
  already (`statements`), or by readers of their own (`events`, for the graph).
- **The version "before" could not show the faults.** Its MODS holds no place and no
  publisher at all (today 8 491 and 4 196), and 51 225 values against 139 800. Most families corrected since
  are of elements it did not write.

## 3. What the 131 are

Read against the raw records, by pattern:

| values | what | judgement |
|---|---|---|
| 87 | `Technique et support : papier` from 285 `$g pap`, and the like | right: the checker has no term for the code |
| 22 | the numbering `[...]` of 255 `$r` | right |
| 11 | the audience of 369 | right |
| 4 | a key title of 222, a list `ALS`, a former owner, a number that is no ISBN | right |
| 5 | `ISBN2708004735` as the number, as in 020 `$a` | a fault of form, of the source too |
| 2 | 292, a series in another language, given as a series | open |

None is of grouping. The 131 is mostly noise, and cannot measure a gain.
The checker of PR 180 has dropped most of them: it finds 31.

## 4. What the counter sees

Faults planted in the MODS of main:

| fault | records | counted as false |
|---|---|---|
| places of two publishers exchanged between two `originInfo` | 570 | 553 |
| their dates exchanged | 32 | 29 |
| places exchanged within one `originInfo` | 2 | 0 |
| the place of one publisher left out | 668 | 0, a loss |
| one of two equal elements left out | 379 | 0 |
| two names in another order | 848 | 0; 760 as a measure |

It sees a wrong pair. It does not count order, nor two equal values made one. **In the graph, the checker used by the
trial had no rule for a publisher's place given to the distributor alone**: it counts 0 where that of PR 180
counts 50 records in N-Triples and 31 in Linked Art.

## 5. The fault the trial looked for, in the code it did not change

`cb38564274n` is not one record. 50 of the 5 292 are flagged, and 56 are wrong.
The trial explains it by equal claims merged on the floor. The cause is elsewhere:
`events/own-parts` takes out of the publication what is the distributor's **by its text**.
Two places of one text both go.

Known by its place in the field instead, in that one function:

| false values, checker of PR 180 | main | ADR 0320 | place in the field, in `events` |
|---|---|---|---|
| N-Triples | 74 | 74 | **24** |
| Linked Art | 58 | 58 | **27** |

Nothing is taken away from the graph, and 56 triples are added, each read against its 260: all true. MODS is unchanged.
So the principle of ADR 0320 does prevent false values, where a reader still compares texts.

## 6. Would a claim for each occurrence give more?

A matched test. In the 290 records where a descriptive text is said twice, the repeated texts are replaced: by one
other text in one copy, by a different text for each occurrence in the other.
What differs between the two outputs is what is lost because two values are equal.

- MODS: 235 the same; 48 write one of two equal notes; 7 write one `originInfo` for
  two publishers of one town, on purpose, in order.
- Linked Art, with the correction above: 224 the same, 66 write a repeated note, title or activity once.
  Without it, 101: the 35 more are this fault.

**No value is tied to the wrong one because of the merge.** What a claim for each occurrence would add, in these
outputs, is repeats.

Not covered: codes, subjects, headings of one authority number, other source formats, decisions of a
curator on one of two equal values, and the limits ADR 0300 states.

## Conclusion

| statement | |
|---|---|
| the trial was run properly, and its counts are right | supported |
| keeping the field whole removes no false value | true of the rule engine and MODS; **false in general** |
| a new model is not needed for the faults known today | supported, by 5 and 6 and not by 302 = 302 |
| a new model would never be useful | not shown: see "not covered" |

Next: look for the other readers that tell two subfields apart by their text, and turn the matched test
of section 6 into a check of every source format.
