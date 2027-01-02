"""Would a fault be seen? Every respected fact is broken in a copy of the output, and the check must then refuse it.

    python3 -I dev/reference/selftest.py <outdir>

- dit, doute: the words of the value are replaced in the file itself, in every place where they stand.
- jamais: the false statement is added to what the output says.
- signale: the words are taken away, and the loss report no longer names the field.
- The list of known failures and the validations are tried too: a new failure, a mended one, a changed record."""
import os, re, sys, tempfile
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check, facts as F
from aspects import ASPECTS, PUBLISHED, PLACES, judge, language, readings
FALSE = {"auteur principal": dict(el="agent", as_="creator", lvl="work", direct=True), "ancien possesseur": dict(el="agent", codes=["fmo"]), "personne": dict(el="agent", kind="personal"), "numéro de disque": dict(el="pubno", ind="00"), "représentation": dict(el="perf_place"),
         "texte affiché": dict(el="title"), "année de notre ère": dict(el="date"), "complément du titre": dict(el="subtitle")}
def add_false(doc, f, proper):
    a = dict(FALSE.get(f.aspect) or {"el": ASPECTS[f.aspect][0][0]}); el = a.pop("el"); v = "Quelque chose" if f.value == "*" else f.value
    if el == "agent": a.update(name=v, **({} if "codes" in a else {"codes": []}), texts=[], ids=[])
    if f.aspect == "complément du titre": a["of"] = proper
    doc.add(el, v, "added by the self-test", **a)
def pieces(f):
    """The strings to take out of the file: a name may be cut into its parts there, and a quotation mark be escaped."""
    v = f.value.split(" : ")[0].split(" @ ")[0] if f.aspect in ("intervenant", "publié par", "distribué par") else f.value
    return sorted({w for w in re.split(r'[\s,.()\[\]"\'&«»:;/=+-]+', v) if w}, key=len, reverse=True)
def broken(path, f):
    s = re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m.group(1), 16)), open(path, encoding="utf-8").read()); ps = pieces(f)
    if ASPECTS[f.aspect][1] in ("number", "valid"): return re.sub(r"[-\s]?".join(re.sub(r"[^0-9X]", "", f.value)), "0", s)      # with its hyphens or without
    for w in ps: s = re.sub(r"(?<![^\W_])%s(?![^\W_])" % re.escape(w), lambda m: "9" * len(w) if w.isdigit() else "Qzx", s)
    if f.zones["im"] == "008": s = re.sub(r'(?<=tag="008">)[^<]*', lambda m: m.group(0).replace(f.value, "9999"), s)      # its dates stand side by side
    return s
def spared(f, t):
    """Where taking the words away proves nothing: the value is a code, or a type said by the kind of the element."""
    return f.aspect in ("type", "langue", "langue originale") or len(pieces(f)) == 0
def main(out):
    missed, tried, known = [], 0, {tuple(r[:6]) for r in check.table(check.KNOWN)}
    with tempfile.TemporaryDirectory() as tmp:
        for r in F.records():
            proper = next(f.value for f in r.facts if f.aspect == "titre")
            for fmt in r.formats:
                for t in r.targets:
                    path = os.path.join(out, "%s.%s.%s" % (r.ark, fmt, t)); lost = set(open(path + ".lost", encoding="utf-8").read().split())
                    for f in r.facts:
                        if t not in f.targets or f.zones[fmt] == "-" or check.key(f, fmt, t) in known or spared(f, t) and f.kind != "jamais": continue
                        tried += 1
                        if f.kind == "jamais":
                            doc = readings(path, t, r.ark); add_false(doc, f, proper); seen = judge(f, fmt, t, doc, lost, proper)
                        else:
                            copy = os.path.join(tmp, "x." + t); open(copy, "w", encoding="utf-8").write(broken(path, f)); doc = readings(copy, t, r.ark)
                            seen = not doc or judge(f, fmt, t, doc, set(), proper)
                        if not seen: missed.append("%s %s→%s %s %s: %s" % (r.ark, fmt, t, f.kind, f.aspect, f.value))
                    for f in r.facts:       # a language is a code: another one is written in its place, or added
                        if f.aspect.startswith("langue") and f.kind != "jamais" and t in f.targets and f.zones[fmt] != "-":
                            doc = readings(path, t, r.ark); tried += 1
                            doc.claims = [c for c in doc.claims if not language(c.value, f.value) and not language(c.value.split(" ")[-1], f.value)]
                            if not judge(f, fmt, t, doc, set(), proper): missed.append("%s %s→%s %s" % (r.ark, fmt, t, f.aspect))
    print("%d faults tried, %d not seen." % (tried, len(missed))); print("\n".join("  " + m for m in missed[:60]))
    return missed or bookkeeping(out)
def bookkeeping(out):
    """A new failure and a mended one both stop the check; a record that changes after its validation is a proposal again."""
    import contextlib, io
    def run(): 
        b = io.StringIO()
        with contextlib.redirect_stdout(b): code = check.main([out])
        return code, b.getvalue()
    bad = []; known, validated = check.KNOWN, check.VALIDATED; rows = check.table(known); r = F.records()[0]
    with tempfile.TemporaryDirectory() as tmp:
        def put(name, rs): p = os.path.join(tmp, name); open(p, "w", encoding="utf-8").write("".join("\t".join(x) + "\n" for x in rs)); return p
        if rows:
            check.KNOWN = put("k", rows[1:]); code, said = run()
            if code != 1 or "REGRESSION" not in said: bad.append("a failure that is not in the list passes")
        check.KNOWN = put("k", rows + [[r.ark, "im", "dc", "dit", "titre", "x", "x"]]); code, said = run()
        if code != 1 or "mended" not in said: bad.append("a line of the list that is no longer true passes")
        check.KNOWN = known; check.VALIDATED = put("v", [[r.ark, "X", "2027-01-01", r.digest]])
        if "Validated by a person: 1." not in run()[1]: bad.append("a validation is not counted")
        check.VALIDATED = put("v", [[r.ark, "X", "2027-01-01", "0" * 16]])
        if run()[0] != 2: bad.append("a validation of other facts than these passes")
    import review
    yes = {"name": "X", "date": "2027-01-01", "records": {r.ark: {"digest": r.digest, "verdicts": "o" * len(r.facts)}}}; one = yes["records"][r.ark]
    if len(review.take(yes, [r])[0]) != 1: bad.append("a record accepted whole is not validated")
    for what, a in (("without a name", {**yes, "name": " "}), ("with one fact refused", {**yes, "records": {r.ark: {**one, "verdicts": "n" + one["verdicts"][1:]}}}), ("with one fact unanswered", {**yes, "records": {r.ark: {**one, "verdicts": "-" + one["verdicts"][1:]}}}),
                    ("with a fact missing", {**yes, "records": {r.ark: {**one, "missing": "x"}}}), ("for other facts", {**yes, "records": {r.ark: {**one, "digest": "0" * 16}}})):
        if review.take(a, [r])[0]: bad.append("an answer %s validates the record" % what)
    check.KNOWN, check.VALIDATED = known, validated; print("\n".join(bad) or "The list of known failures and the validations are held to."); return bad
if __name__ == "__main__": sys.exit(1 if main(sys.argv[1]) else 0)
