"""Read an output document of any target into claims per record: what the document states, whatever the syntax.

Claim(el, value, path, attrs). `el` is the meaning the target gives to the value; checks.PERM says which source fields have that
meaning. An element the checker does not know is claimed as `unknown`, never skipped. Doc.events are the imprint statements: what
the document ties together as one publisher (distributor, printer…) with its places and dates, in document order where there is one.
This file reads Dublin Core and MODS; marc21.py, linkedart.py and rdf.py read the others."""
import re
from lxml import etree
from source import ARK, PARSER, norm
from relations import WORDS, said, in_words

MADE = re.compile(r"\b(supplied|constructed|devised|forgé|catalogu|factice)", re.I)      # a kind of title that says the cataloguer made it
class Claim:
    __slots__ = ("el", "value", "path", "a")
    def __init__(self, el, value, path, **a): self.el, self.value, self.path, self.a = el, value, path, a
    def __repr__(self): return "%s=%r @%s %s" % (self.el, self.value, self.path, self.a or "")
class Doc:
    """One output record: claims, its position, and its element (XML/JSON) for the message."""
    def __init__(self, ark, node=None): self.ark, self.node, self.claims, self.valid, self.notes, self.events = ark, node, [], [], [], []; self.loaded = None; self.show = False; self.graph, self.F2, self.F1 = None, [], []      # show: stated as an event
    def add(self, el, value, path, **a):
        v = norm(value)
        if v or el == "agent": self.claims.append(Claim(el, v, path, raw=value, **a))
L = lambda e: etree.QName(e).localname
def find_ark(strings):
    for s in strings:
        m = ARK.search(s or "")
        if m: return m.group(1)
def text(e): return "".join(e.itertext())
def labelled(v):
    """A value that names its relation before it, "Reproduit comme : …": (the words of the relation, the rest)."""
    m = re.match(r"([^:]{2,60}?)\s*: (.+)", norm(v)); return (m.group(1), m.group(2)) if m and said(m.group(1)) in WORDS else (None, v)

# ---------------------------------------------------------------- Dublin Core (DCMES 1.1)
DCMAP = {"title": "title", "creator": "agent", "contributor": "agent", "publisher": "publisher", "date": "date", "language": "lang", "format": "extent",
         "identifier": "id", "subject": "subject", "description": "note", "type": "type", "relation": "related", "source": "unknown", "coverage": "place_subject", "rights": "rights"}
def dc(path):
    root = etree.parse(path, PARSER).getroot(); docs = []
    recs = [e for e in root.iter() if isinstance(e.tag, str) and any(isinstance(c.tag, str) and "purl.org/dc/" in c.tag for c in e)]
    for r in recs:
        d = Doc(find_ark(c.text for c in r), r); docs.append(d)
        for c in r:
            n = L(c); el = DCMAP.get(n, "unknown")
            if el == "agent": d.add("agent", c.text, "dc:" + n, name=c.text, as_=n, codes=[], ids=[])
            elif el == "related": label, v = labelled(c.text or ""); d.add(el, c.text, "dc:" + n, rel=("dc", None, ""), words=[label], vals=[v], numbers=in_words(c.text or ""))
            else: d.add(el, c.text, "dc:" + n, qual=c.get("{http://www.w3.org/2001/XMLSchema-instance}type"))
    return docs

# ---------------------------------------------------------------- MODS 3.7
MODS = "{http://www.loc.gov/mods/v3}"
OBJECT_PART = {"accompanying material": "language of the accompanying material", "subtitle or caption": "language of the subtitles", "title proper": "language of the title proper", "summary": "language of the summary", "summary or abstract": "language of the summary", "table of contents": "language of the table of contents", "libretto": "language of the libretto"}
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
    listed = []      # a code of another list than that of the MARC relators, with the name of its list
    for r in e.iter(MODS + "roleTerm"):
        if r.get("type") == "code" and r.get("authority") != "marcrelator": listed.append(((r.get("authority") or ""), norm(r.text)))
        else: (codes if r.get("type") == "code" else texts).append(norm(r.text))
    d.add(el, " ".join(v for t, v in parts if t != "date"), p + "name", name=" ".join(v for t, v in parts if t != "date"),
          dates=[v for t, v in parts if t == "date"], codes=codes, texts=texts, listed=listed, kind=e.get("type"), ids=[norm(x.text) for x in e.findall(MODS + "nameIdentifier")],
          as_="creator" if "creator" in [t.lower() for t in texts] or "cre" in codes or e.get("usage") == "primary" else None)
def component(d, e):
    """A part of the resource, known by its number and its label: <part><text>v. 1</text></part><identifier>…"""
    numbers = e.findall(MODS + "identifier"); parts = [norm(text(x)) for x in e.findall(MODS + "part")]
    if not numbers or not parts or any(L(x) not in ("part", "identifier") for x in e): return False
    for x in numbers: d.add("component", x.text, "relatedItem[constituent]/identifier", type=x.get("type"), label=" ".join(parts))
    return True
def related_item(d, e):
    """A related resource, as one object: how it is related, and every word said of it."""
    t = e.get("type"); tongues = [x for x in e.iter(MODS + "languageTerm")]
    for x in tongues: d.add("lang_orig" if t == "original" else "lang_other", x.text, "relatedItem[%s]/language" % t, code=x.get("type"))
    vals = [norm(x.text) for x in e.iter() if isinstance(x.tag, str) and norm(x.text) and x not in tongues]
    d.add("related", " ".join(vals), "relatedItem[%s]" % t, rel=("mods", t, ""), words=[e.get("displayLabel"), e.get("otherType")], vals=vals, numbers=[(x.get("type"), norm(x.text)) for x in e.iter(MODS + "identifier")])
def mods_el(d, e, p):
    if not isinstance(e.tag, str): return
    n, t = L(e), e.get("type")
    if n == "identifier" and not p and e.get("displayLabel"): d.add("qualifier", e.get("displayLabel"), "identifier@displayLabel", of=[norm(e.text)])
    if n == "classification" and e.get("displayLabel"): d.add("label", e.get("displayLabel"), "classification@displayLabel", of=norm(e.text))
    if n == "titleInfo":
        base = {None: "title_main", "alternative": "title_alt", "translated": "title_alt", "abbreviated": "title_alt", "uniform": "uniform"}.get(t, "title_alt")
        if p: base = "series"
        if e.get("displayLabel"): d.add("label", e.get("displayLabel"), "titleInfo@displayLabel", of=" ".join(norm(c.text) for c in e))
        ns = " ".join(norm(c.text) for c in e if L(c) == "nonSort")   # nonSort + title together are the title proper
        for c in e:
            k = L(c)
            if k == "nonSort": continue
            if k == "title" and ns: d.add(base, ns + (" " if ns[-1].isalnum() or ns[-1] in ".,;:!?" else "") + norm(c.text), p + "titleInfo/nonSort+title", supplied=e.get("supplied")); continue
            own = " ".join(norm(x.text) for x in e if L(x) == "title") if k == "subTitle" and not p else None
            d.add({"subTitle": "subtitle", "partNumber": "part", "partName": "part"}.get(k, base) if base == "title_main" else base, c.text, p + "titleInfo%s/%s" % ("[%s]" % t if t else "", k), of=own, supplied=e.get("supplied"))
    elif n == "name": mods_name(d, e, p, "agent" if not p else "series_agent")
    elif n == "originInfo":
        ev = e.get("eventType"); items = []
        kind = {"production": "production", "manufacture": "manufacture", "distribution": "distribution", "publication": "publication"}.get(ev)
        pre = {None: "", "publication": "", "production": "prod_", "manufacture": "print_", "distribution": "dist_", "copyright": "", "copyright notice": ""}.get(ev, "")
        for c in e:
            k = L(c); q = p + "originInfo%s/%s" % ("[%s]" % ev if ev else "", k)
            if k == "place":
                for x in c:
                    d.add("country" if x.get("type") == "code" else pre + "place", x.text, q)
                    if x.get("type") != "code": items.append(("place", norm(x.text)))
            elif k == "publisher":
                items.append(("name", norm(c.text))); d.add({"": "publisher", "print_": "printer", "prod_": "producer", "dist_": "distributor"}[pre], c.text, q)
            elif k in ("dateIssued", "dateCreated", "copyrightDate", "dateOther", "dateCaptured", "dateValid", "dateModified"):
                kk = c.get("type") if k == "dateOther" else None
                if c.get("encoding") is None: items.append(("date", norm(c.text)))
                d.add({"dateIssued": pre + "date", "dateCreated": "prod_date", "copyrightDate": "copyright_date", "dateCaptured": "capture_date"}.get(k) or
                      {"production": "prod_date", "distribution": "dist_date", "manufacture": "print_date"}.get(kk, "date_other"), c.text, q, encoding=c.get("encoding"), doubt=c.get("qualifier"))
            else: d.add({"edition": "edition", "issuance": "issuance", "frequency": "frequency"}.get(k, "unknown"), c.text, q)
        if not p: d.events.append({"kind": kind, "strict": kind is not None, "path": "originInfo", "items": items,
                                "issued": ev in ("publication", "distribution") or bool({L(c) for c in e} & {"publisher", "dateIssued", "copyrightDate"})})
    elif n == "language":
        for x in e: d.add("lang" if e.get("objectPart") in (None, "text") else "lang_other", x.text, p + "language", part=e.get("objectPart"), says=OBJECT_PART.get(e.get("objectPart")), code=x.get("type"))
    elif n == "physicalDescription":
        for x in e: d.add({"extent": "extent", "note": "note", "form": "form", "digitalOrigin": "form", "internetMediaType": "form"}.get(L(x), "unknown"), x.text, p + "physicalDescription/" + L(x))
    elif n == "subject":
        kinds = [L(x) for x in e if isinstance(x.tag, str)]
        vals = []
        for x in e:
            k = L(x)
            if k == "cartographics":
                for y in x: d.add("carto_math", y.text, p + "subject/cartographics")
            else:
                number = [i for y in x.iter() for i in [y.get("valueURI")] if i] + [norm(y.text) for y in x.iter(MODS + "nameIdentifier")]; v = norm(" ".join(t for y in x.iter() if y.tag != MODS + "nameIdentifier" for t in [y.text or ""] if t.strip())); vals.append(v)
                if number: d.add("subject_element", v, p + "subject/" + k, ids=number)        # the number of this element, not of the heading
        if vals: d.add("subject", " ".join(vals), p + "subject/" + "+".join(kinds), vals=vals, scheme=e.get("authority"), ids=[i for i in [e.get("valueURI")] if i], kind={"name": {"personal": "name", "corporate": "corp"}.get(e.find(MODS + "name").get("type") if e.find(MODS + "name") is not None else "", "anyname"), "geographic": "geo", "topic": "topic", "temporal": "time", "genre": "genre", "titleInfo": "title", "hierarchicalGeographic": "geo"}.get(kinds[0]))
    elif n == "relatedItem":
        if t == "constituent" and not p and component(d, e): return
        if t != "series" and not p: related_item(d, e); return
        for x in e: mods_el(d, x, p + "relatedItem[%s]/" % t)
    elif n == "identifier": d.add({"isbn": "isbn", "issn": "issn", "issn-l": "issn"}.get(t, "id") if not p else "series", e.text, p + "identifier", type=t, invalid=e.get("invalid"))
    elif n == "location":
        for x in e.iter(): 
            if x is not e and x.text and x.text.strip(): d.add("url" if L(x) == "url" else "holding", x.text, p + "location/" + L(x), display=x.get("displayLabel"))
    elif n == "recordInfo":
        for x in e.iter():
            if x.text and x.text.strip(): d.add("id" if L(x) == "recordIdentifier" else "admin", x.text, p + "recordInfo/" + L(x))
    elif n in ("note", "abstract", "tableOfContents", "genre", "classification", "typeOfResource", "accessCondition", "targetAudience"):
        d.add({"note": {"statement of responsibility": "resp", "date/sequential designation": "numbering"}.get(t, "note") if not p else "series", "abstract": "abstract", "tableOfContents": "contents", "genre": "genre", "classification": "class", "typeOfResource": "type"}.get(n, "note"), e.text, p + n, type=t, display=e.get("displayLabel"), kinds=[k for k in ("Country of Publication or Production", "Date of Publication or Production") if k.lower() == (e.get("displayLabel") or "").lower()], scheme=e.get("authority") if n in ("genre", "classification") else None, edition=e.get("edition"), ids=[i for i in [e.get("valueURI")] if i])
    elif n == "part" and p: d.add("series", text(e), p + "part")
    else: d.add("unknown", text(e), p + n)
