"""The cataloguer's sheet: every fact in plain French beside the raw record, to be answered yes or no, without reading code.

    python3 -I dev/reference/review.py <page.html>           writes the sheet, one page that opens in any browser
    python3 -I dev/reference/review.py --import <answers>    reads the answers that a person copied from it: the records that they accept whole are
                                                             written to validated.tsv, the objections are printed, to be settled in facts/

The sheet does not show what Palomar writes: an answer must come from the record, not from agreement with an output."""
import json, os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import facts as F
import check
NAME = {"dc": "Dublin Core", "mods": "MODS", "marc21": "MARC 21", "ntriples": "le graphe LRMoo", "linked-art": "Linked Art"}
SAYS = {"dit": "La conversion doit le dire", "jamais": "La conversion ne doit jamais le dire", "doute": "La conversion doit le dire avec sa marque de doute", "signale": "La conversion doit le dire quelque part, ou déclarer qu'elle le perd"}

def phrase(f):
    """(what is stated, its value) in words that a cataloguer uses."""
    v = f.value
    if v == "*": return f.aspect, "aucun, quel qu'il soit" if f.kind == "jamais" else "un au moins"
    if f.aspect in ("publié par", "distribué par"): return f.aspect, " à ".join(v.split(" @ "))
    if f.aspect == "intervenant": name, _, role = v.partition(" : "); return role.lower() or f.aspect, name
    if f.aspect == "personne": return "nom de personne (individu)", v
    return f.aspect, v
def row(r, f):
    what, value = phrase(f); only = [NAME[t] for t in f.targets] if len(f.targets) < len(r.targets) else []
    return {"k": f.kind, "a": what, "v": value, "im": f.zones["im"], "um": f.zones["um"] if "um" in r.formats else "", "t": ", ".join(only), "w": f.why}
def raw(ark, fmt): return [[t, i, [list(s) for s in subs]] for t, i, subs in F.fields(ark, fmt)]
def data(valid, reread):
    return [{"ark": r.ark, "title": r.title, "family": r.family, "digest": r.digest, "by": " le ".join(valid[r.ark]) if r.ark in valid else "", "re": " le ".join(reread[r.ark]) if r.ark in reread else "", "no": ", ".join(NAME[t] for t in F.TARGETS if t not in r.targets),
             "facts": [row(r, f) for f in r.facts], "questions": r.questions, "raw": {f: raw(r.ark, f) for f in r.formats}} for r in F.records()]
def write(path):
    page = open(os.path.join(F.HERE, "review.html"), encoding="utf-8").read(); d = {"says": SAYS, "records": data(check.validations(F.records())[0], check.validations(F.records(), check.REREAD)[0])}
    open(path, "w", encoding="utf-8").write(page.replace("/*DATA*/null", json.dumps(d, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c")))
    print("%s: %d records, %d facts" % (path, len(d["records"]), sum(len(r["facts"]) for r in d["records"])))

def take(answers, records):
    """(the rows for validated.tsv, what a person must settle). A record is accepted when its every fact is, by someone who says who they are."""
    who = " ".join(str(answers.get("name", "")).split()); day = str(answers.get("date", "")); by = {r.ark: r for r in records}; rows, talk = [], []
    if not who or not re.fullmatch(r"\d{4}-\d\d-\d\d", day): return [], ["The answers bear no name or no date: nobody has validated anything."]
    for ark, a in sorted(answers["records"].items()):
        r = by.get(ark)
        if not r: talk.append("%s: no such record" % ark); continue
        if a["digest"] != r.digest: talk.append("%s: the facts have changed since this sheet was made; to be answered anew" % ark); continue
        v = a["verdicts"]; open_ = [(n, c) for n, c in enumerate(v) if c != "o"]
        if len(v) != len(r.facts): talk.append("%s: %d answers for %d facts" % (ark, len(v), len(r.facts))); continue
        for n, c in open_:
            f = r.facts[n]
            if c != "-" or str(n) in a.get("comments", {}): talk.append("%s line %d, %s: %s %s %s. %s" % (ark, f.line, {"n": "NO", "?": "does not know", "-": "no answer"}[c], f.kind, f.aspect, f.value, a.get("comments", {}).get(str(n), "")))
        talk += ["%s line %d, accepted with a remark: %s" % (ark, r.facts[int(n)].line, c) for n, c in a.get("comments", {}).items() if v[int(n)] == "o"]
        talk += ["%s, question: %s\n    answer: %s" % (ark, r.questions[int(n)], x) for n, x in a.get("questions", {}).items() if x.strip()]
        if a.get("missing", "").strip(): talk.append("%s, missing: %s" % (ark, a["missing"].strip()))
        if not open_ and not a.get("missing", "").strip(): rows.append((ark, who, day, r.digest))
        elif open_: talk.append("%s: not validated, %d of %d facts accepted" % (ark, len(v) - len(open_), len(v)))
    return rows, talk
def main(args):
    if args[0] != "--import": write(args[0]); return 0
    rows, talk = take(json.load(open(args[1], encoding="utf-8")), F.records()); new = {r[0] for r in rows}
    old = open(check.VALIDATED, encoding="utf-8").read().splitlines()
    with open(check.VALIDATED, "w", encoding="utf-8") as h: h.write("\n".join([l for l in old if l.split("\t")[0] not in new] + ["\t".join(r) for r in rows]) + "\n")
    print("%d records validated.\n" % len(rows) + "\n".join(talk)); return 0
if __name__ == "__main__": sys.exit(main(sys.argv[1:]))
