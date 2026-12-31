"""Read an output document of any target into claims per record: what the document states, whatever the syntax.

Claim(el, value, path, attrs). el: title, title_main, subtitle, part, title_alt, uniform, agent, publisher, place, date, printer,
print_place, print_date, lang, lang_orig, country, extent, illus, dims, accomp, id, isbn, issn, subject, genre, note, series, edition,
abstract, contents, class, url, type, resp, unknown. An element the checker does not know is claimed as `unknown`, never skipped."""
import json, re
from collections import defaultdict
from lxml import etree
from source import ARK, PARSER, norm
import tables as T

class Claim:
    __slots__ = ("el", "value", "path", "a")
    def __init__(self, el, value, path, **a): self.el, self.value, self.path, self.a = el, value, path, a
    def __repr__(self): return "%s=%r @%s %s" % (self.el, self.value, self.path, self.a or "")
class Doc:
    """One output record: claims, its position, and its element (XML/JSON) for the message."""
    def __init__(self, ark, node=None): self.ark, self.node, self.claims, self.valid = ark, node, [], []
    def add(self, el, value, path, **a):
        v = norm(value)
        if v or el == "agent": self.claims.append(Claim(el, v, path, raw=value, **a))
L = lambda e: etree.QName(e).localname
def find_ark(strings):
    for s in strings:
        m = ARK.search(s or "")
        if m: return m.group(1)
def text(e): return "".join(e.itertext())

# ---------------------------------------------------------------- Dublin Core (DCMES 1.1)
DCMAP = {"title": "title", "creator": "agent", "contributor": "agent", "publisher": "publisher", "date": "date", "language": "lang", "format": "extent",
         "identifier": "id", "subject": "subject", "description": "note", "type": "type", "relation": "series", "source": "unknown", "coverage": "place_subject", "rights": "rights"}
def dc(path):
    root = etree.parse(path, PARSER).getroot(); docs = []
    recs = [e for e in root.iter() if isinstance(e.tag, str) and any(isinstance(c.tag, str) and "purl.org/dc/" in c.tag for c in e)]
    for r in recs:
        d = Doc(find_ark(c.text for c in r), r); docs.append(d)
        for c in r:
            n = L(c); el = DCMAP.get(n, "unknown")
            if el == "agent": d.add("agent", c.text, "dc:" + n, name=c.text, as_=n, codes=[], ids=[])
            else: d.add(el, c.text, "dc:" + n, qual=c.get("{http://www.w3.org/2001/XMLSchema-instance}type"))
    return docs

# ---------------------------------------------------------------- MODS 3.7
MODS = "{http://www.loc.gov/mods/v3}"
def mods(path):
    root = etree.parse(path, PARSER).getroot()
    docs = []
    for m in ([root] if root.tag == MODS + "mods" else root.iter(MODS + "mods")):
        ids = [text(e) for e in m.findall(MODS + "identifier")] + [text(e) for e in m.iter(MODS + "recordIdentifier")]
        d = Doc(find_ark(ids), m); docs.append(d)
        for e in m: mods_el(d, e, "")
    return docs
def mods_name(d, e, p, el):
    parts = [(x.get("type") or "", norm(x.text)) for x in e.findall(MODS + "namePart")]
    codes, texts = [], []
    for r in e.iter(MODS + "roleTerm"): (codes if r.get("type") == "code" else texts).append(norm(r.text))
    d.add(el, " ".join(v for t, v in parts if t != "date"), p + "name", name=" ".join(v for t, v in parts if t != "date"),
          dates=[v for t, v in parts if t == "date"], codes=codes, texts=texts, kind=e.get("type"), ids=[norm(x.text) for x in e.findall(MODS + "nameIdentifier")],
          as_="creator" if "creator" in [t.lower() for t in texts] or "cre" in codes or e.get("usage") == "primary" else None)
def mods_el(d, e, p):
    if not isinstance(e.tag, str): return
    n, t = L(e), e.get("type")
    if n == "titleInfo":
        base = {None: "title_main", "alternative": "title_alt", "translated": "title_alt", "abbreviated": "title_alt", "uniform": "uniform"}.get(t, "title_alt")
        if p: base = "series"
        ns = " ".join(norm(c.text) for c in e if L(c) == "nonSort")   # nonSort + title together are the title proper
        for c in e:
            k = L(c)
            if k == "nonSort": continue
            if k == "title" and ns: d.add(base, ns + ("" if ns[-1] in "'’" else " ") + norm(c.text), p + "titleInfo/nonSort+title"); continue
            d.add({"subTitle": "subtitle", "partNumber": "part", "partName": "part"}.get(k, base) if base == "title_main" else base, c.text, p + "titleInfo%s/%s" % ("[%s]" % t if t else "", k))
    elif n == "name": mods_name(d, e, p, "agent" if not p else "series_agent")
    elif n == "originInfo":
        ev = e.get("eventType")
        pre = {None: "", "publication": "", "production": "prod_", "manufacture": "print_", "distribution": "dist_", "copyright": "", "copyright notice": ""}.get(ev, "")
        for c in e:
            k = L(c); q = p + "originInfo%s/%s" % ("[%s]" % ev if ev else "", k)
            if k == "place":
                for x in c: d.add("country" if x.get("type") == "code" else pre + "place", x.text, q)
            elif k == "publisher": d.add({"": "publisher", "print_": "printer", "prod_": "producer", "dist_": "distributor"}[pre], c.text, q)
            elif k in ("dateIssued", "dateCreated", "copyrightDate", "dateOther", "dateCaptured", "dateValid", "dateModified"):
                kk = c.get("type") if k == "dateOther" else None
                d.add({"dateIssued": pre + "date", "dateCreated": "prod_date", "copyrightDate": "copyright_date", "dateCaptured": "capture_date"}.get(k) or
                      {"production": "prod_date", "distribution": "dist_date", "manufacture": "print_date"}.get(kk, "date_other"), c.text, q, encoding=c.get("encoding"))
            else: d.add({"edition": "edition", "issuance": "issuance", "frequency": "frequency"}.get(k, "unknown"), c.text, q)
    elif n == "language":
        for x in e: d.add("lang" if e.get("objectPart") in (None, "text") else "lang_other", x.text, p + "language", part=e.get("objectPart"), code=x.get("type"))
    elif n == "physicalDescription":
        for x in e: d.add({"extent": "extent", "note": "note", "form": "form", "digitalOrigin": "form", "internetMediaType": "form"}.get(L(x), "unknown"), x.text, p + "physicalDescription/" + L(x))
    elif n == "subject":
        kinds = [L(x) for x in e if isinstance(x.tag, str)]
        vals = []
        for x in e:
            k = L(x)
            if k == "cartographics":
                for y in x: d.add("carto_math", y.text, p + "subject/cartographics")
            else: vals.append(norm(" ".join(t for t in x.itertext() if t.strip())))
        if vals: d.add("subject", " ".join(vals), p + "subject/" + "+".join(kinds), vals=vals, kind={"name": {"personal": "name", "corporate": "corp"}.get(e.find(MODS + "name").get("type") if e.find(MODS + "name") is not None else "", "anyname"), "geographic": "geo", "topic": "topic", "temporal": "time", "genre": "genre", "titleInfo": "title", "hierarchicalGeographic": "geo"}.get(kinds[0]))
    elif n == "relatedItem":
        for x in e: mods_el(d, x, p + "relatedItem[%s]/" % t)
    elif n == "identifier": d.add({"isbn": "isbn", "issn": "issn", "issn-l": "issn"}.get(t, "id") if not p else "series", e.text, p + "identifier", type=t, invalid=e.get("invalid"))
    elif n == "location":
        for x in e.iter(): 
            if x is not e and x.text and x.text.strip(): d.add("url" if L(x) == "url" else "holding", x.text, p + "location/" + L(x))
    elif n == "recordInfo":
        for x in e.iter():
            if x.text and x.text.strip(): d.add("id" if L(x) == "recordIdentifier" else "admin", x.text, p + "recordInfo/" + L(x))
    elif n in ("note", "abstract", "tableOfContents", "genre", "classification", "typeOfResource", "accessCondition", "targetAudience"):
        d.add({"note": "note", "abstract": "abstract", "tableOfContents": "contents", "genre": "genre", "classification": "class", "typeOfResource": "type"}.get(n, "note"), e.text, p + n, type=t)
    else: d.add("unknown", text(e), p + n)

# ---------------------------------------------------------------- MARC 21 (MARCXML)
M21 = "{http://www.loc.gov/MARC21/slim}"
F3XX = {"260": {"a": "place", "b": "publisher", "c": "date", "e": "print_place", "f": "printer", "g": "print_date"}}
M264 = {"0": ("prod_place", "producer", "prod_date"), "1": ("place", "publisher", "date"), "2": ("dist_place", "distributor", "dist_date"), "3": ("print_place", "printer", "print_date"), "4": ("place", "publisher", "copyright_date")}
def marc21(path):
    docs = []
    for r in etree.parse(path, PARSER).iter(M21 + "record"):
        cf = {c.get("tag"): c.text or "" for c in r.findall(M21 + "controlfield")}
        df = [(f.get("tag"), f.get("ind1", " "), f.get("ind2", " "), [(s.get("code"), s.text or "") for s in f]) for f in r.findall(M21 + "datafield")]
        d = Doc(find_ark([cf.get("001"), cf.get("003")] + [v for t, _, _, s in df if t in ("024", "035", "856") for _, v in s]), r); docs.append(d)
        d.add("id", cf.get("001"), "001"); ld = r.findtext(M21 + "leader") or ""
        d.add("ldr06", ld[6:7], "LDR/06"); d.add("ldr07", ld[7:8], "LDR/07")
        f8 = cf.get("008")
        if f8 is not None:
            for k, a, b in (("country", 15, 18), ("lang", 35, 38), ("date", 7, 11)):
                v = f8[a:b].strip(" |#")
                if v and v not in ("xx", "und", "uuuu"): d.add("country21" if k == "country" else k, v, "008/%d" % a)
        elif True: d.valid.append(("mandatory field absent", "008 (MARC 21: mandatory, not repeatable)"))
        if not any(t == "245" for t, *_ in df): d.valid.append(("mandatory field absent", "245"))
        cnt = defaultdict(int)
        for t, *_ in df: cnt[t] += 1
        for c in r.findall(M21 + "controlfield"): cnt[c.get("tag")] += 1
        for t in cnt:
            if t in T.NR_FIELD and cnt[t] > 1: d.valid.append(("non-repeatable field repeated", "%s ×%d" % (t, cnt[t])))
        if sum(cnt[t] for t in ("100", "110", "111", "130")) > 1: d.valid.append(("more than one 1XX", " ".join(t for t in ("100", "110", "111", "130") if cnt[t])))
        for t, i1, i2, s in df:
            marc_field(d, t, i1, i2, s)
            for c, v in s:
                if t[0] == "6" and c == "2" and " " in v: d.valid.append(("subject source that is no MARC source code", "%s $2 %s" % (t, v)))
    return docs
def marc_field(d, t, i1, i2, s):
    for c in set(c for c, _ in s):
        if c in T.NR_SUB.get(t, "") and sum(1 for x, _ in s if x == c) > 1: d.valid.append(("non-repeatable subfield repeated", "%s $%s: %s" % (t, c, " | ".join(v for x, v in s if x == c))))
    g = lambda cs: [norm(v) for c, v in s if c in cs]
    p = lambda c: "%s$%s" % (t, c)
    if t in ("100", "110", "111", "700", "710", "711", "720"):
        if g("t"): d.add("series", " ".join(g("t")), p("t"))
        nm = " ".join(g("abcqn") if t not in ("111", "711") else g("aqendc"))
        d.add("agent", nm, t, name=nm, dates=g("d") if t in ("100", "700") else [], codes=g("4"), texts=g("e" if t[1:] != "11" else "j"), ids=g("01"), kind={"0": "personal", "1": "corporate", "2": "corporate" if i1 == "2" else "personal"}[t[1]],
              as_="creator" if t[0] == "1" else None)
        for c, v in s:
            if c not in "abcqn4e01td2jui": d.add("unknown", v, p(c))
        return
    if t in ("600", "610", "611", "630", "650", "651", "653", "655", "648", "647"):
        vals = [norm(v) for c, v in s if c not in "02134"]
        kind = {"600": "name", "610": "corp", "611": "corp", "630": "title", "650": "topic", "651": "geo", "655": "genre", "648": "time"}.get(t)
        d.add("genre" if t == "655" else "subject", " ".join(vals), t, vals=vals, kind=kind, ids=g("0")); return
    MAP = {"020": {"a": "isbn", "z": "isbn_bad"}, "022": {"a": "issn", "l": "issn"}, "024": {"a": "id"}, "028": {"a": "id", "b": "label"}, "035": {"a": "id"}, "010": {"a": "id"}, "015": {"a": "id"},
           "041": {"a": "lang", "h": "lang_orig"}, "044": {"a": "country21"}, "130": {"*": "uniform"}, "240": {"*": "uniform"}, "242": {"*": "title_alt"}, "246": {"*": "title_alt"}, "222": {"*": "title_alt"}, "210": {"*": "title_alt"},
           "245": {"a": "title_main", "b": "subtitle", "c": "resp", "n": "part", "p": "part", "h": "gmd"}, "250": {"*": "edition"}, "254": {"*": "music_format"}, "255": {"*": "carto_math"},
           "260": F3XX["260"], "264": dict(zip("abc", M264.get(i2, M264["1"]))), "300": {"a": "extent", "b": "illus", "c": "dims", "e": "accomp"}, "310": {"*": "frequency"}, "362": {"*": "numbering"},
           "490": {"*": "series"}, "830": {"*": "series"}, "440": {"*": "series"}, "505": {"*": "contents"}, "520": {"*": "abstract"}, "856": {"u": "url", "*": "note"}, "082": {"*": "class"}, "084": {"*": "class"}, "080": {"*": "class"},
           "336": {"*": "rdacontent"}, "337": {"*": "rdacontent"}, "338": {"*": "rdacontent"}}
    m = MAP.get(t, {"*": "note"} if t[0] == "5" else {"*": "series"} if t[0] == "7" else {"*": "unknown"})
    for c, v in s:
        if c in "2068" and t != "490": continue
        d.add(m.get(c, m.get("*", "unknown")), v, p(c), ind=i1 + i2)

# ---------------------------------------------------------------- Linked Art (JSON-LD, one document or JSON lines)
def linked_art(path):
    s = open(path, encoding="utf-8").read(); docs = []
    try: x = json.loads(s); items = x if isinstance(x, list) else x.get("@graph") or x.get("items") or [x]
    except ValueError: items = [json.loads(l) for l in s.splitlines() if l.strip()]
    for o in items:
        ids = [i.get("content") for i in o.get("identified_by", []) if i.get("type") == "Identifier"]
        d = Doc(find_ark(ids), o); docs.append(d)
        for k, v in o.items():
            if k in ("@context", "id"): continue
            if k == "type": d.add("la_type", v, "type"); continue
            if k == "_label": d.add("title", v, "_label"); continue
            for x in v if isinstance(v, list) else [v]: la(d, k, x)
    return docs
def names(x):
    return [i.get("content") for i in x.get("identified_by", []) if i.get("type") == "Name"] or ([x["_label"]] if x.get("_label") else [])
AAT_ROLE = {"300025574": "publisher", "300054686": "publishing"}
def la(d, k, x):
    cls = [c.get("id", "").rsplit("/", 1)[-1] for c in x.get("classified_as", [])] if isinstance(x, dict) else []
    if k == "identified_by":
        if x.get("type") == "Name": d.add("title", x.get("content"), "identified_by[Name]")
        else: d.add("id", x.get("content"), "identified_by[Identifier]")
    elif k in ("created_by", "produced_by"):
        acts = [x] + x.get("part", [])
        for a in acts:
            codes = [c.get("_label", "") for c in a.get("classified_as", [])]
            for ag in a.get("carried_out_by", []):
                for n in names(ag)[:1]: d.add("agent", n, k + ".carried_out_by", name=n, codes=[], texts=codes, ids=[i.get("content") for i in ag.get("identified_by", []) if i.get("type") == "Identifier"], kind={"Person": "personal", "Group": "corporate"}.get(ag.get("type")), as_=None, lvl="expression" if k == "created_by" else "manifestation")
            for y in a.get("took_place_at", []): d.add("prod_place", (names(y) or [""])[0], k + ".took_place_at")
            la_time(d, a, k, "prod_date")
            la_rest(d, k, a, {"carried_out_by", "took_place_at", "timespan", "part", "classified_as", "type", "id", "_label"})
    elif k == "used_for":
        # aat:300054686 publishing, 300054713 producing; the element follows the activity's own type
        pub = "300054713" not in cls; E = (lambda e: e) if pub else {"publisher": "producer", "place": "prod_place", "date": "prod_date"}.get
        for ag in x.get("carried_out_by", []):
            for n in names(ag)[:1]: d.add(E("publisher"), n, "used_for[Publishing].carried_out_by", node=ag.get("id"))
        for y in x.get("took_place_at", []): d.add(E("place"), (names(y) or [""])[0], "used_for[Publishing].took_place_at", node=y.get("id"))
        for r in x.get("referred_to_by", []): d.add(E("publisher"), r.get("content"), "used_for[Publishing].referred_to_by")
        la_time(d, x, "used_for", E("date"))
        if not cls: d.valid.append(("used_for activity without a type", str(x)[:80]))
        la_rest(d, k, x, {"carried_out_by", "took_place_at", "referred_to_by", "timespan", "classified_as", "type", "id", "_label"})
    elif k == "about":
        for n in names(x)[:1]: d.add("subject", n, "about", vals=[n], kind={"Place": "geo", "Person": "name", "Group": "corp"}.get(x.get("type")), ids=[i.get("content") for i in x.get("identified_by", []) if i.get("type") == "Identifier"])
    elif k == "language": d.add("lang", (names(x) or [x.get("id", "").rsplit("/", 1)[-1]])[0], k)
    elif k == "classified_as":
        for n in names(x)[:1]: d.add("genre", n, k)
    elif k == "referred_to_by": d.add("note", x.get("content"), k, cls=cls)
    else: la_rest(d, "", {k: x}, set())
def la_time(d, a, k, el):
    t = a.get("timespan") or {}
    for t in t if isinstance(t, list) else [t]:
        for i in t.get("identified_by", []): d.add(el, i.get("content"), k + ".timespan")
        for b in ("begin_of_the_begin", "end_of_the_end", "begin_of_the_end", "end_of_the_begin"):
            if t.get(b): d.add("date_bound", t[b], k + ".timespan." + b)
def la_rest(d, k, a, known):
    for kk, v in a.items():
        if kk in known: continue
        def walk(y):
            if isinstance(y, dict):
                for q, z in y.items():
                    if q in ("content", "_label") or isinstance(z, (dict, list)): walk(z)
            elif isinstance(y, list):
                for z in y: walk(z)
            elif isinstance(y, str): d.add("unknown", y, "%s.%s" % (k, kk))
        walk(v)
READ = {"dc": dc, "mods": mods, "marc21": marc21, "linked-art": linked_art}
