"""The records the oracle checked, counted once per institution's record.

    python3 -I dev/oracle/aggregate.py <battery-out-dir>

One record of an institution is compared several times: the DNB's in
MODS, RDF and Dublin Core, the LoC's in MODS and MARC, each as Palomar
reads it and as Palomar writes it. Those comparisons are not independent
observations of Palomar's error rate. Here a record counts once: it is in
error if any comparison of it finds an error. The bound (the exact
one-sided 95 % bound of 0 in n, 1 - 0.05^(1/n)) is given for an institution only when no record is in error and at
least MIN_SHARED records were compared. Reading and output are counted
apart, then together. Prints a table and writes <dir>/aggregate.json.
"""
import json
import os
import sys

MIN_SHARED = 100

# institution -> {level -> [comparison names]}
GROUPS = {
    "DNB": {"reading": ["dnb-mods", "dnb-rdf", "dnb-dc"], "output": ["dnb-mods-out", "dnb-dc-out"]},
    # the DNB's MODS and Dublin Core records read as Palomar's source, each
    # against the DNB's MARC of the same record
    "DNB MODS": {"reading": ["dnb-marc-of-mods"], "output": ["dnb-marc-of-mods-out"]},
    "DNB DC": {"reading": ["dnb-marc-of-dc"], "output": []},
    "LoC": {"reading": ["loc-mods-of-marc", "loc-marc-of-mods"], "output": ["loc-mods-of-marc-out"]},
    "BnF INTERMARC": {"reading": ["bnf-dc-intermarc"], "output": ["bnf-dc-intermarc-out"]},
    "BnF UNIMARC": {"reading": ["bnf-dc-unimarc"], "output": ["bnf-dc-unimarc-out"]},
    "HAL": {"reading": ["hal"], "output": []},
    "museum-digital": {"reading": ["md"], "output": []},
    "Städel": {"reading": ["staedel-dc"], "output": []},
    "YCBA": {"reading": ["ycba-dc"], "output": []},
    "IIIF": {"reading": ["iiif"], "output": []},
}

# the LoC MARC and MODS comparisons key the same record by one control
# number; the others key it as their oracle does
def key(name, k):
    return k.lstrip("0") if name.startswith("loc-") else k


def tally(d, names):
    shared, wrong, error, seen = set(), set(), set(), []
    for n in names:
        p = os.path.join(d, n + ".json")
        if not os.path.exists(p):
            continue
        r = json.load(open(p, encoding="utf-8"))
        seen.append(n)
        shared |= {key(n, k) for k in r.get("shared-keys", [])}
        wrong |= {key(n, k) for k in r.get("wrong-keys", [])}
        error |= {key(n, k) for k in r.get("error-keys", [])}
    bound = 1 - 0.05 ** (1.0 / len(shared)) if len(shared) >= MIN_SHARED and not wrong else None
    # in error: a value to explain or to examine; with an error: one the
    # oracle contradicts (`compare.DISAGREEMENTS`), not only one to examine
    return {"comparisons": seen, "records": len(shared), "in-error": len(wrong),
            "with-error": len(error), "bound-95": bound}


def main():
    d = sys.argv[1]
    out = {}
    for inst, levels in GROUPS.items():
        row = {lvl: tally(d, names) for lvl, names in levels.items()}
        row["all"] = tally(d, levels["reading"] + levels["output"])
        out[inst] = row
    fmt = lambda t: "%5d rec. %3d in error (%3d with an error), bound %s" % (
        t["records"], t["in-error"], t["with-error"], "%.3f %%" % (100 * t["bound-95"]) if t["bound-95"] is not None else "none")
    for inst, row in out.items():
        print("%-15s reading: %s | output: %s | all: %s" % (inst, fmt(row["reading"]), fmt(row["output"]), fmt(row["all"])))
    with open(os.path.join(d, "aggregate.json"), "w", encoding="utf-8") as w:
        json.dump(out, w, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main()
