"""MARC 21 (MARCXML): read a record into claims, and check it against the format alone. The checks that need the source record
(indicator of 245, function codes, kind of date) are in checks.py and events.py."""
import re
from collections import Counter
from lxml import etree
from source import ARK, PARSER, norm
from outputs import Doc, find_ark
from marcformat import FIELD
from idents import isbn_ok
import codes
NS = "{http://www.loc.gov/MARC21/slim}"
B264 = {"0": ("production", "prod_place", "producer", "prod_date"), "1": ("publication", "place", "publisher", "date"), "2": ("distribution", "dist_place", "distributor", "dist_date"),
        "3": ("manufacture", "print_place", "printer", "print_date"), "4": ("copyright", "place", "publisher", "copyright_date")}
B260 = {"a": "place", "b": "publisher", "c": "date", "e": "print_place", "f": "printer", "g": "print_date"}
MEANING = {  # tag -> {subfield: meaning}; '*' for the other subfields
 "020": {"a": "isbn", "c": "price", "z": "isbn_bad", "q": "qualifier"}, "022": {"a": "issn", "l": "issn", "*": "isbn_bad"}, "024": {"a": "id", "z": "isbn_bad", "q": "qualifier"}, "028": {"a": "pubno", "b": "pubno", "q": "qualifier"}, "035": {"a": "id"}, "040": {"*": "admin"}, "010": {"a": "id"}, "015": {"a": "id"},
 "041": {"a": "lang", "h": "lang_orig", "*": "lang_other"}, "044": {"a": "country21"}, "130": {"*": "uniform"}, "730": {"*": "uniform"}, "240": {"*": "uniform"}, "242": {"*": "title_alt"}, "243": {"*": "uniform"}, "246": {"*": "title_alt", "i": "label", "h": "gmd", "n": "part", "p": "part"}, "247": {"*": "title_alt"}, "222": {"*": "title_alt"}, "210": {"*": "title_alt"}, "740": {"*": "title_alt"},
 "245": {"a": "title_main", "b": "subtitle", "c": "resp", "n": "part", "p": "part", "h": "gmd"}, "250": {"*": "edition"}, "254": {"*": "music_format"}, "255": {"*": "carto_math"}, "256": {"*": "file_type"}, "260": B260,
 "300": {"a": "extent", "b": "illus", "c": "dims", "e": "accomp"}, "310": {"*": "frequency"}, "336": {"*": "rdacontent"}, "337": {"*": "rdacontent"}, "338": {"*": "rdacontent"}, "362": {"*": "numbering"},
 "490": {"*": "series"}, "830": {"*": "series"}, "440": {"*": "series"}, "505": {"*": "contents"}, "520": {"*": "abstract", "c": "abstract_by"}, "034": {"*": "math34"}, "048": {"a": "ensemble", "b": "soloist"}, "856": {"u": "url", "*": "note"}, "080": {"*": "class"}, "082": {"*": "class"}, "084": {"*": "class"}}
PART_041 = {"041$b": "language of the summary", "041$e": "language of the libretto", "041$f": "language of the table of contents", "041$g": "language of the accompanying material", "041$j": "language of the subtitles", "041$k": "language of the intermediate text"}
NAMES = ("100", "110", "111", "700", "710", "711", "720")
RELATED = ("760", "762", "765", "767", "770", "772", "773", "774", "775", "776", "777", "780", "785", "786", "787")
SUBJECTS = {"600": "name", "610": "corp", "611": "corp", "630": "title", "647": None, "648": "time", "650": "topic", "651": "geo", "653": None, "655": "genre"}

def marc21(path):
    return [record(r) for r in etree.parse(path, PARSER).iter(NS + "record")]
def record(r):
    cf = [(c.get("tag"), c.text or "") for c in r.findall(NS + "controlfield")]; c = dict(cf); ld = r.findtext(NS + "leader") or ""
    df = [(f.get("tag"), f.get("ind1", " "), f.get("ind2", " "), [(s.get("code"), s.text or "") for s in f]) for f in r.findall(NS + "datafield")]
    d = Doc(find_ark([c.get("001"), c.get("003")] + [v for t, _, _, s in df if t in ("024", "035", "856") for _, v in s]), r)
    d.leader, d.f008, d.fields, d.f005 = ld, c.get("008", ""), df, [v for t, v in cf if t == "005"]
    d.add("id", c.get("001"), "001"); d.add("ldr06", ld[6:7], "LDR/06"); d.add("ldr07", ld[7:8], "LDR/07"); coded(d)
    for t, i1, i2, s in df: field(d, t, i1, i2, s)
    for c in d.claims:
        if c.path in PART_041: c.a["says"] = PART_041[c.path]
    d.valid += format_faults(ld, cf, df); return d
def coded(d):
    f = d.f008
    for k, a, b in (("country21", 15, 18), ("lang", 35, 38)):
        v = f[a:b].strip(" |#")
        if v and v not in ("xx", "und", "vp"): d.add(k, v, "008/%d" % a)
    if f[6:15].strip(" |"): d.add("date008", f[6:15], "008/06")
def field(d, t, i1, i2, s):
    if t == "880" and s and s[0][0] == "6":      # the field it repeats in another script
        k = len(d.claims); field(d, s[0][1][:3], i1, i2, s[1:])
        for c in d.claims[k:]: c.path = "880/" + c.path
        return
    g = lambda cs: [norm(v) for c, v in s if c in cs]
    p = lambda c: "%s$%s" % (t, c)
    if t in NAMES: name(d, t, i1, s, g, p); return
    if t in SUBJECTS:
        vals = [norm(v) for c, v in s if c not in "0123456780"]
        src = {"0": "lcsh", "2": "mesh", "4": "unnamed", "7": (g("2") or [""])[0]}.get(i2) if t != "653" else None
        d.add("genre" if t == "655" else "subject", " ".join(vals), t, vals=vals, kind=SUBJECTS[t], ids=g("0"), scheme=src); return
    if t in RELATED:
        vals = [norm(v) for c, v in s if c not in "0123456789iw" and norm(v)]
        d.add("related", " ".join(vals), t, rel=("marc", t, i2), words=g("i"), vals=vals, numbers=[({"x": "issn", "z": "isbn"}[c], norm(v)) for c, v in s if c in "xz"]); return
    m = MEANING.get(t, {"*": "note"} if t[0] == "5" else {"*": "series"} if t[0] == "7" else {"*": "unknown"}); kind = None; items = []
    if t == "264": kind, *el = B264.get(i2, B264["1"]); m = dict(zip("abc", el))
    for c, v in s:
        if c in "20568" and t != "490": continue
        d.add(m.get(c, m.get("*", "unknown")), v, p(c), ind=i1 + i2, **({"scheme": {"080": "udc", "082": "ddc"}.get(t, (g("2") or [None])[0]), "edition": (g("2") or [None])[0] if t != "084" else None} if t in ("080", "082", "084") else {}), **({"of": " ".join(norm(v) for k, v in s if k not in "i568")} if m.get(c) == "label" else {}), **({"beside": " ".join(g("a"))} if c == "b" and t == "246" else {}), **({"of": g("az")} if c == "q" and t in ("020", "024", "028") else {}))
        if t in ("260", "264") and c in "abc": items.append(({"a": "place", "b": "name", "c": "date"}[c], norm(v)))
    if items: d.events.append({"kind": kind, "strict": kind is not None, "path": t, "items": items, "sequence": t == "260"})
    made = [({"e": "place", "f": "name", "g": "date"}[c], norm(v)) for c, v in s if t == "260" and c in "efg"]
    if made: d.events.append({"kind": "manufacture", "strict": True, "path": "260$e", "items": made, "sequence": True})
def name(d, t, i1, s, g, p):
    if g("t"): d.add("series", " ".join(g("t")), p("t"))
    nm = " ".join(g("abcqn") if t not in ("111", "711") else g("aqendc"))
    d.add("agent", nm, t, name=nm, dates=g("d") if t in ("100", "700", "110", "710") else [], codes=g("4"), texts=g("e" if t[1:] != "11" else "j"), ids=g("01"),
          kind={"0": "family" if i1 == "3" else "personal", "1": "corporate", "2": {"1": "personal", "2": "group"}.get(i1)}[t[1]], as_="creator" if t[0] == "1" else None)
    for c, v in s:
        if c not in "abcqn4e015td2jui": d.add("unknown", v, p(c))

# MARC 21 048, the two letters of a code: brass, choruses, electronic, keyboard, larger ensembles, percussion, strings, voices, woodwinds, unspecified
MEDIUM = {a + b for a, bs in {"b": "abcdefnuyz", "c": "abcdefnuy", "e": "abcdnuyz", "k": "abcdefnuyz", "o": "abcdefnuyz", "p": "abcdnuyz", "s": "abcdefgnuyz", "t": "abcdefnuyz", "v": "abcdefghijnuy", "w": "abcdefghinuyz", "z": "nu"}.items() for b in bs}
# ------------------------------------------------------------ the format alone
DATE_TYPE = set("bceikmnpqrstud|")
def format_faults(ld, cf, df):
    return leader_faults(ld) + [x for t, v in cf if t == "008" for x in f008_faults(v)] + structure_faults(cf, df) + [x for f in df for x in field_faults(*f)]
def leader_faults(ld):
    ok = len(ld) == 24 and ld[5] in "acdnp" and ld[6] in "acdefgijkmoprt" and ld[7] in "abcdims" and ld[9] in " a" and ld[10:12] == "22" and ld[17] in " 12345678uz" and ld[18] in " acinu" and ld[20:] == "4500"
    return [] if ok else [("MARC 21 leader", "%r" % ld)]
def f008_faults(f):
    out = []; d1, d2 = f[7:11], f[11:15]; bad = lambda what: out.append(("MARC 21 008: " + what, f))
    if len(f) != 40: bad("not 40 characters"); return out
    if not f[:6].isdigit(): bad("date entered on file is not yymmdd")
    if f[6] not in DATE_TYPE: bad("type of date %r is not a code" % f[6])
    for d in (d1, d2):
        if not re.fullmatch(r"[\du]{4}| {4}|\|{4}", d): bad("date of four characters mixing digits with blanks or fill")
    if f[6] in "cdikmqrtpu" and not d2.strip(): bad("type of date %s with a blank Date 2" % f[6])       # fill (not coded) is allowed
    if f[6] == "s" and d2.strip(" |"): bad("type of date s (single) with a Date 2")
    c, l = f[15:18].strip(), f[35:38]
    if c not in codes.MARC_COUNTRY and c not in ("|||", ""): bad("country %r is not a code" % c)
    if l not in codes.LANGUAGE and l not in ("|||", "   ") and not ("qaa" <= l <= "qtz"): bad("language %r is not a code" % l)
    return out
def structure_faults(cf, df):
    out = []; n = Counter(t for t, _ in cf) + Counter(t for t, *_ in df)
    absent = [t for t in ("001", "008", "245") if not n[t]]
    if absent: out.append(("mandatory field absent", " ".join(absent)))
    absent = [t for t in ("003", "005", "040") if not n[t]]
    if absent: out.append(("field mandatory at national level, full and minimal, absent: " + " ".join(absent), "loc.gov/marc/bibliographic/nlr"))
    for t, k in n.items():
        if k > 1 and (t[:2] == "00" and t not in ("006", "007") or t in FIELD and not FIELD[t]["repeatable"]): out.append(("non-repeatable field repeated", "%s ×%d" % (t, k)))
    main = [t for t in ("100", "110", "111", "130") if n[t]]
    if sum(n[t] for t in main) > 1: out.append(("more than one 1XX", " ".join(main)))
    for t, i1, _, s in df:
        if t == "245" and i1 == "1" and not main: out.append(("245 first indicator 1, no 1XX in the record (MARC: value 0 is then always used)", show(t, s)))
    return out
def show(t, s): return t + " " + " ".join("$%s %s" % x for x in s)
def field_faults(t, i1, i2, s):
    linked = s[0][1][:3] if t == "880" and s and s[0][0] == "6" else None      # 880: the indicators and subfields of the field it repeats in another script
    f = FIELD.get(linked or t); out = []; bad = lambda what: out.append((what, show(t, s)))
    if t == "880" and linked is None: bad("880 without $6, the field it is linked to"); return out
    if f is None: bad("field %s is not in MARC 21" % t); return out
    for k, i in enumerate((i1, i2)):
        if i not in f["ind"][k]: bad("%s: indicator %d is %r" % (t, k + 1, i))
    n = Counter(c for c, _ in s)
    for c in n:
        if c not in f["codes"] and not (linked and c == "6"): bad("%s has no subfield $%s" % (t, c))
        elif n[c] > 1 and c in f["once"]: bad("non-repeatable subfield repeated: %s $%s" % (t, c))
    for c, v in s:
        if c == "0" and not re.match(r"\(\S+\)|https?://", v): bad("$0 without its source in parentheses (Appendix A)")
        if c == "2" and " " in v and t[0] == "6": bad("subject source that is no MARC source code")
        if c == "2" and t == "084" and v not in codes.CLASS_SCHEME: bad("084 $2 that is not in the list of classification scheme source codes")
        if c == "a": out += number_faults(t, i1, v, show(t, s))
        if t == "041" and c not in "2678" and i2 == " " and v not in codes.LANGUAGE: bad("041: %r is not a MARC language code" % v)
    if t == "048":
        for c, v in s:
            if c in "ab" and not (v[:2] in MEDIUM and re.fullmatch(r"(\d\d)?", v[2:])): bad("048: %r is not a code of musical instruments and voices" % v)
    return out
def number_faults(t, i1, v, sh):
    x = re.sub(r"[\s-]", "", v)
    if t == "020" and "-" in v: return [("ISBN with its hyphens (MARC 21 020: not carried)", sh)]
    if t == "020" and not isbn_ok(x): return [("ISBN that is not valid in 020 $a, not $z", sh)]
    if t == "035" and not re.match(r"\(\S+\)", v): return [("035 $a without the organization code in parentheses", sh)]
    if t == "022" and not re.fullmatch(r"\d{4}-\d{3}[\dX]", v): return [("ISSN not written nnnn-nnnn", sh)]
    return []
