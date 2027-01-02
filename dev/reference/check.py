"""Holds Palomar's outputs against the facts of the reference records.

    python3 -I dev/reference/check.py <outdir>            the verdict; exit 1 on a regression, or on a list of known failures that is out of date
    python3 -I dev/reference/check.py <outdir> --update   rewrites known-failures.tsv (read the difference before you commit it)
    python3 -I dev/reference/check.py                     the records alone: every fact stands in the field it cites

<outdir> is written by convert.clj. The outputs are read by dev/acceptance, which shares no code with Palomar."""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import facts as F
from aspects import ASPECTS, NO_ELEMENT, judge, readings
KNOWN = os.path.join(F.HERE, "known-failures.tsv"); VALIDATED = os.path.join(F.HERE, "validated.tsv"); REREAD = os.path.join(F.HERE, "reread.tsv")

def key(f, fmt, target): return (f.ark, fmt, target, f.kind, f.aspect, f.value)
def check(out, records):
    """{key: what is wrong} for every fact that an output does not respect, and the number of judgements."""
    wrong, n = {}, 0
    for r in records:
        for fmt in r.formats:
            for t in r.targets:
                path = os.path.join(out, "%s.%s.%s" % (r.ark, fmt, t)); doc = readings(path, t, r.ark) if os.path.exists(path) else None; proper = next(f.value for f in r.facts if f.aspect == "titre")
                lost = set(open(path + ".lost", encoding="utf-8").read().split()) if os.path.exists(path + ".lost") else set()
                for f in r.facts:
                    if t not in f.targets or f.zones[fmt] == "-" and not f.zones == {"im": "-", "um": "-"}: continue
                    n += 1; fault = judge(f, fmt, t, doc, lost, proper) if doc else "no output for this record"
                    if fault: wrong[key(f, fmt, t)] = fault
    return wrong, n
def table(path):
    """The rows of a file of tab-separated values, without its comments."""
    if not os.path.exists(path): return []
    return [l.rstrip("\n").split("\t") for l in open(path, encoding="utf-8") if l.strip() and not l.startswith("#")]
def validations(records, path=None):
    """{ark: who and when} for the records whose validation still holds: the facts have not changed since. And what is wrong in the file.
    validated.tsv is for persons, reread.tsv for models: a second reading by a model is no validation."""
    path = path or VALIDATED; file = os.path.basename(path); by = {r.ark: r for r in records}; good, bad = {}, []
    for row in table(path):
        if len(row) != 4 or not all(x.strip() for x in row): bad.append(file + ": four columns are needed (notice, name, date, digest): %s" % row); continue
        ark, who, when, dig = row
        if ark not in by: bad.append("%s: no record %s" % (file, ark))
        elif by[ark].digest != dig: bad.append("%s was changed after %s read it on %s. Have it read anew (digest %s), or remove its line from %s." % (ark, who, when, by[ark].digest, file))
        else: good[ark] = (who, when)
    return good, bad
def show(k, why): return "  %s %s→%s  %s, %s: %s\n      %s" % (*k, why)

HEAD = """# Facts of the reference records that Palomar does not respect yet. This list may only shrink: a failure that is not here is a
# regression (unless the fact itself is new), and a line whose fact is now respected must be removed (check.py --update does it). Never add a line to let a change pass.
# notice, source, target, kind, aspect, value, what is wrong
"""
def main(args):
    update = "--update" in args; args = [a for a in args if a != "--update"]; rs = F.records(); faults = []
    for r in rs: faults += ["%s line %d (%s): %s: %s" % (r.ark, f.line, fmt, f.value, why) for f, fmt, why in F.unsupported(r)]
    faults += ["%s line %d: no aspect called %r" % (f.ark, f.line, f.aspect) for r in rs for f in r.facts if f.aspect not in ASPECTS]
    valid, bad = validations(rs); reread, bad2 = validations(rs, REREAD); faults += bad + bad2
    print("%d records, %d facts. Validated by a person: %d. Proposed by a program, validated by nobody: %d, of which a model has read %d a second time." % (len(rs), sum(len(r.facts) for r in rs), len(valid), len(rs) - len(valid), len(set(reread) - set(valid))))
    if faults: print("\nThe reference itself is at fault:\n  " + "\n  ".join(faults)); return 2
    if not args: return 0
    wrong, n = check(args[0], rs)
    if update:
        with open(KNOWN, "w", encoding="utf-8") as h: h.write(HEAD + "".join("\t".join((*k, wrong[k])) + "\n" for k in sorted(wrong)))
    known = {tuple(row[:6]) for row in table(KNOWN)}; new = sorted(set(wrong) - known); mended = sorted(known - set(wrong))
    print("%d judgements: %d respected, %d failures, of which %d known." % (n, n - len(wrong), len(wrong), len(set(wrong) & known)))
    if new: print("\nREGRESSION: %d facts are no longer respected.\n" % len(new) + "\n".join(show(k, wrong[k]) for k in new))
    if mended: print("\n%d known failures are mended. Run check.py --update and commit known-failures.tsv, so that they cannot come back unseen:\n" % len(mended) + "\n".join("  " + " ".join(k) for k in mended))
    return 1 if new or mended else 0
if __name__ == "__main__": sys.exit(main(sys.argv[1:]))
