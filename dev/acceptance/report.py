"""The report: tables a librarian can read first, then every family of findings with examples, then retention."""
import json, os
from collections import Counter, defaultdict
import lost
TS = ["dc", "mods", "marc21", "ntriples", "linked-art"]
HEAD = {"dc": "Dublin Core", "mods": "MODS", "marc21": "MARC 21", "ntriples": "LRMoo RDF", "linked-art": "Linked Art"}
FMT = {"im": "INTERMARC", "um": "UNIMARC"}
TITLE = {"false": "False values: the output says what the source does not say", "breach": "Breaches of the output format", "read": "To read by a human: no verdict",
         "source": "For the cataloguers: the BnF's own records contradict themselves (no verdict on the converter)", "measure": "Measures of the graphs: no standard requires it, no verdict"}
def esc(s): return str(s).replace("|", "\\|").replace("`", "'").replace("\n", " ")

def families(run):
    fam = defaultdict(lambda: defaultdict(list))
    for x in run.find: fam[x["level"]][x["family"]].append(x)
    return {lv: sorted(f.items(), key=lambda kv: (-len({x["ark"] for x in kv[1]}), -len(kv[1]))) for lv, f in fam.items()}
def records(xs): return sorted({x["ark"] for x in xs if x["ark"]})
def summary_table(fams):
    out = ["| what is wrong | records | " + " | ".join(HEAD[t] for t in TS) + " | two records |", "|---" * (len(TS) + 3) + "|"]
    for f, xs in fams:
        by = {t: len({x["ark"] or x["note"] for x in xs if x["target"] in (t, "turtle" if t == "ntriples" else t)}) for t in TS}
        out.append("| %s | %d | %s | %s |" % (esc(f), len(records(xs)) or len(xs), " | ".join(str(by[t] or "") for t in TS), " ".join(records(xs)[:2])))
    return out + [""]
def examples(f, xs):
    by = Counter((x["from"], x["target"]) for x in xs)
    out = ["### %s" % f, "", "%d findings, %d records: %s" % (sum(x.get("count", 1) for x in xs), len(records(xs)), ", ".join("%s→%s %d" % (a, b, n) for (a, b), n in sorted(by.items()))), ""]
    for x in xs[:1] + xs[len(xs) // 2:len(xs) // 2 + 1] * (len(xs) > 2):
        out += ["- `%s` %s→%s, %s = `%s`" % (x["ark"], x["from"], x["target"], x["element"], esc(x["output"])[:200]), "  - source: `%s`" % esc(x["source"] or "—")[:400], "  - %s%s" % (x["standard"], "; " + x["note"] if x["note"] else "")]
    return out + [""]

STATES = ("kept", "elsewhere", "altered", "truncated", "as text", "missing", "record absent", "no element", "no record type")
def rows(run):
    out = {}
    for (t, fmt, name, st), n in run.miss.items(): out.setdefault((name, fmt, t), Counter())[st] += n
    return out
def cell(c, und, name_has_none):
    s = sum(c.values()); no = c["no element"] + c["no record type"]
    if not s: return "–"
    if no == s: return "no element"
    if no and name_has_none: return "no element (%d of %d said otherwise)" % (c["kept"] + c["elsewhere"], s)
    return "%d/%d (%d%%)%s" % (c["kept"] + c["elsewhere"], s - no, 100 * (c["kept"] + c["elsewhere"]) // (s - no), " **!%d**" % und if und else "")
def retention(run):
    rs = rows(run); names = list(dict.fromkeys(n for _, _, n, _ in run.miss)); out = ["## Retention", "", "Values the output states / values in the source. **!n**: n of the lost ones are not counted by the converter's own loss report. \"No element\": the target has none for it, for the reason given below the tables; some of its values are still said, as part of another one (a place that stands in a title).", ""]
    for fmt in FMT:
        out += ["### From " + FMT[fmt], "", "| element | " + " | ".join(HEAD[t] for t in TS) + " |", "|---" * (len(TS) + 1) + "|"]
        out += ["| %s | %s |" % (n, " | ".join(cell(rs.get((n, fmt, t), Counter()), run.undeclared[(t, fmt, n)], (t, n) in lost.NO_ELEMENT) for t in TS)) for n in names if any((n, fmt, t) in rs for t in TS)] + [""]
    why = defaultdict(list)
    for (t, n), r in lost.NO_ELEMENT.items(): why[(t, r)].append(n)
    out += ["Why the target has no element:", ""] + ["- %s, %s: %s" % (HEAD[t], ", ".join(ns), r) for (t, r), ns in why.items()] + ["- %s, performances: %s" % (HEAD[t], r) for t, r in lost.NO_RECORD.items()]
    return out + [""]
def below(run):
    """[(element, source format, target, kept, values)]: what is kept less than CRITERIA.md asks."""
    out = []
    for (n, fmt, t), c in rows(run).items():
        s = sum(c.values()) - c["no element"] - c["no record type"]; k = c["kept"] + c["elsewhere"]
        if t in TS and s and (t, n) not in lost.NO_ELEMENT and not lost.enough(n, k, s): out.append((n, fmt, t, k, s))
    return out
def below_table(run):
    out = ["## Elements kept less than the criteria ask", "", "| element | asked | from | " + " | ".join(HEAD[t] for t in TS) + " |", "|---" * (len(TS) + 3) + "|"]; by = {}
    for n, fmt, t, k, s in below(run): by.setdefault((n, fmt), {})[t] = "%d/%d" % (k, s)
    return out + ["| %s | %d%% | %s | %s |" % (n, 100 * lost.least(n), FMT[fmt], " | ".join(x.get(t, "") for t in TS)) for (n, fmt), x in sorted(by.items(), key=lambda i: (-lost.least(i[0][0]), i[0]))] + [""]
def example(run, k):
    """A record of an undeclared loss, where the record is known, else one that loses the element."""
    vs = run.example[k]; a = run.where.get(k) or next(iter(vs)); return a, vs[a][:80]
def undeclared_table(run):
    how = "Checked record by record: a loss is declared when the converter's report of that record names its field." if run.by_record else "Checked on totals: the converter's report of a file names no record, so a loss is taken as declared when the total of its field is large enough. lot.py asks for the report of each record."
    out = ["## Losses the converter does not declare", "", how, "", "| element | from | to | values lost and not declared | example |", "|---|---|---|---|---|"]
    for (t, fmt, n), k in sorted(run.undeclared.items(), key=lambda x: -x[1]): out.append("| %s | %s | %s | %d | %s: %s |" % (n, FMT[fmt], HEAD.get(t, t), k, *map(esc, example(run, (t, fmt, n)))))
    return out + [""]
def raw_table(run):
    """Codes of the source that an output shows as words."""
    out = ["## Raw codes shown to readers as words", "", "| from | to | a code of | times | records | example |", "|---|---|---|---|---|---|"]
    return out + ["| %s | %s | %s | %d | %d | %s: %s |" % (FMT[f], HEAD[t], k, len(xs), len({a for a, *_ in xs}), xs[0][0], esc("%s = %s" % xs[0][1:])[:120]) for (f, t, k), xs in sorted(run.raw.items(), key=lambda x: -len(x[1]))] + [""]
def other_table(run):
    """Subfields whose words stand nowhere in an output, field by field: declared or not, whatever they mean."""
    out = ["## Words of the source that stand nowhere in the output, by subfield", "", "Lost / in the source. Function codes, authority numbers, lists, copies and coded data are left out. A word that is given in another form (a date, a country) counts as lost here; the tables of retention judge by the meaning.", "",
           "| from | subfield | " + " | ".join(HEAD[t] for t in TS) + " | a record |", "|---" * (len(TS) + 3) + "|"]
    for (fmt, k), by in sorted(run.other.items(), key=lambda x: -max([v[0] for t, v in x[1].items() if t != "dc"] or [0])):
        if any(v[0] for t, v in by.items()): out.append("| %s | %s | %s | %s |" % (FMT[fmt], k, " | ".join("%d/%d" % tuple(by[t][:2]) if t in by and by[t][0] else "" for t in TS), next(v[2] for v in by.values() if v[2])))
    return out + [""]
def write(run, out, dt):
    os.makedirs(out, exist_ok=True)
    with open(os.path.join(out, "findings.jsonl"), "w", encoding="utf-8") as f:
        for x in run.find: f.write(json.dumps(x, ensure_ascii=False) + "\n")
    with open(os.path.join(out, "retention.tsv"), "w", encoding="utf-8") as f:
        f.write("\t".join(("element", "from", "target") + STATES + ("not declared",)) + "\n")
        for (n, a, t), c in sorted(rows(run).items()): f.write("\t".join(map(str, (n, a, t, *(c[s] for s in STATES), run.undeclared[(t, a, n)]))) + "\n")
    fams = families(run); L = ["# Acceptance report", "", "%.0f s. Records in: %s" % (dt, ", ".join("%s→%s %d" % (a, b, n) for (a, b, _), n in sorted(run.n.items()))), ""]
    for lv in ("false", "breach"): L += ["## " + TITLE[lv], "", "Number of records, in all and per output.", ""] + summary_table(fams.get(lv, []))
    L += undeclared_table(run) + below_table(run) + raw_table(run) + retention(run) + other_table(run)
    for lv in ("read", "source", "measure"): L += ["## " + TITLE[lv], ""] + summary_table(fams.get(lv, []))
    for lv in TITLE: L += ["## " + TITLE[lv] + ", with examples", ""] + [x for f, xs in fams.get(lv, []) for x in examples(f, xs)]
    open(os.path.join(out, "report.md"), "w", encoding="utf-8").write("\n".join(L) + "\n")
