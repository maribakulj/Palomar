"""The reference records: the raw record, and the facts a person reading it expects of a conversion. Nothing here reads Palomar.

A facts file (facts/<ark>.txt) is written for a cataloguer. Its head has `notice`, `intitulé`, `famille` (why the record was chosen) and,
where a target has no record of the kind, `cibles: sauf <target>`. Then one fact a line, in columns separated by " | ":

    kind | aspect | value | INTERMARC field | UNIMARC field | targets | why

kind: dit, jamais, doute, signale (see README.md), or `question | …`, which is for the cataloguer and is not checked.
A field is a tag and a subfield ("260 $a"), with its code for a function ("700 $4 0070"). "-" means that this version of the record
does not say it, and is then not judged. targets: empty for all, or some of TARGETS; "graphe" is N-Triples and Linked Art."""
import hashlib, os, re, sys
from collections import namedtuple
import xml.etree.ElementTree as ET
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "acceptance"))      # the readers of outputs, which share no code with Palomar
TARGETS = ("dc", "mods", "marc21", "ntriples", "linked-art")
KINDS = ("dit", "jamais", "doute", "signale")
Fact = namedtuple("Fact", "ark kind aspect value zones targets why line")
Record = namedtuple("Record", "ark title family targets facts questions formats digest")
NS = "{info:lc/xmlns/marcxchange-v2}"

def targets(words):
    out = []
    for w in words.split(): out += ["ntriples", "linked-art"] if w == "graphe" else [w]
    bad = [w for w in out if w not in TARGETS]
    if bad: raise ValueError("unknown target %s" % bad)
    return tuple(out)
def raw_path(ark, fmt): return os.path.join(HERE, "raw", "%s.%s.xml" % (ark, fmt))
def digest(ark, text):
    """What a validation is given to: the facts and the raw records, to the letter. Any change afterwards makes the record a proposal again."""
    h = hashlib.sha256(text.encode("utf-8"))
    for fmt in ("im", "um"):
        if os.path.exists(raw_path(ark, fmt)): h.update(open(raw_path(ark, fmt), "rb").read())
    return h.hexdigest()[:16]
def read(path):
    text = open(path, encoding="utf-8").read(); head, facts, questions = {}, [], []
    for n, l in enumerate(text.splitlines(), 1):
        if not l.strip(): continue
        cells = [c.strip() for c in l.split("|")]
        if cells[0] == "question": questions.append(cells[1])
        elif cells[0] in KINDS:
            cells += [""] * (7 - len(cells))
            if len(cells) > 7: raise ValueError("%s:%d: more than seven columns" % (path, n))
            facts.append((cells[0], cells[1], cells[2], {"im": cells[3], "um": cells[4]}, targets(cells[5]), cells[6], n))
        else:
            k, sep, v = l.partition(": ")
            if not sep: raise ValueError("%s:%d: neither a fact nor a head line: %s" % (path, n, l))
            head[k] = v.strip()
    ark = head["notice"]; no = targets(head.get("cibles", "").replace("sauf", "")); every = tuple(t for t in TARGETS if t not in no)
    fs = [Fact(ark, k, a, v, z, tuple(t for t in (ts or every) if t in every), why, n) for k, a, v, z, ts, why, n in facts]
    return Record(ark, head["intitulé"], head["famille"], every, fs, questions, [f for f in ("im", "um") if os.path.exists(raw_path(ark, f))], digest(ark, text))
def records():
    d = os.path.join(HERE, "facts")
    return [read(os.path.join(d, f)) for f in sorted(os.listdir(d)) if f.endswith(".txt")]

# ---------------------------------------------------------------- is a fact really in the raw record?
def fields(ark, fmt):
    """[(tag, indicators, [(code, value)])] of the raw record, a control field having one value without a code."""
    out = []
    for e in ET.parse(raw_path(ark, fmt)).getroot():
        t = e.tag.replace(NS, "")
        if t == "controlfield": out.append((e.get("tag"), "", [("", e.text or "")]))
        elif t == "datafield": out.append((e.get("tag"), e.get("ind1", " ") + e.get("ind2", " "), [(s.get("code"), " ".join((s.text or "").split())) for s in e]))
    return out
def letters(s): return re.sub(r"[\W_]+", "", s.replace("*", "")).casefold()
def unsupported(rec):
    """The facts whose value is not in the field that they cite: a slip of the pen, or an invention."""
    from tables import LABEL, label_key
    out = []
    for f in rec.facts:
        if f.value == "*" or f.aspect == "type": continue
        for fmt in rec.formats:
            m = re.match(r"(\w{3})(?: \$(\w{1,2}))?(?: (\w+))?$", f.zones[fmt])
            if f.zones[fmt] == "-": continue
            if not m or not f.zones[fmt]: out.append((f, fmt, "no field cited")); continue
            tag, code, fn = m.groups(); hit = [x for x in fields(rec.ark, fmt) if x[0] == tag]
            said = letters(" ".join(v for _, _, s in hit for c, v in s if code in (None, "4", c) or tag[0] in "67"))
            value, _, role = f.value.partition(" : ") if f.aspect == "intervenant" else (f.value, "", "")
            value = value.split(" @ ")[0]
            found = all(letters(w) in said for w in re.split(r"[,.\s]+", value))
            if not found and not (f.kind == "jamais" and f.why): out.append((f, fmt, "not in %s" % f.zones[fmt]))      # a value that only a faulty conversion would make up is explained
            if fn and not any(("4", fn) in s and all(letters(w) in letters("".join(v for _, v in s)) for w in value.split()) for _, _, s in hit): out.append((f, fmt, "no function %s for this name" % fn))
    return out
