"""Read BnF MARCXChange records (INTERMARC or UNIMARC) into facts: (role, value, tag, field number, subfield)."""
import re, unicodedata
from collections import namedtuple
from functools import lru_cache
from lxml import etree
import tables as T
MXC = "{info:lc/xmlns/marcxchange-v2}"
Fact = namedtuple("Fact", "role value tag n code pos")
Group = namedtuple("Group", "kind tag n names places dates")      # one publisher (distributor, printer…) with its own places and dates
C1 = dict.fromkeys([0x88, 0x89, 0x98, 0x9c])
ARK = re.compile(r"ark:/12148/(cb[0-9b-df-hj-np-tv-z]+)")
PARSER = etree.XMLParser(resolve_entities=False, no_network=True, huge_tree=True)

CACHE = lru_cache(1 << 17)       # the same few thousand values are compared with each other many times; no caller changes a list it receives
@CACHE
def norm(s): return " ".join(unicodedata.normalize("NFC", s or "").translate(C1).split())
WORD = re.compile(r"[^\W_]+")
@CACHE
def toks(s): return WORD.findall(norm(s))
@CACHE
def fold(s):
    s = unicodedata.normalize("NFKD", norm(s)).casefold().replace("œ", "oe").replace("æ", "ae").replace("ß", "ss").replace("ø", "o").replace("đ", "d").replace("ł", "l")
    return "".join(c for c in s if c.isalnum())

def compact(s): return re.sub(r"\D", "", s)      # 2025-11-11, 20251111: one date

WORDS = r"(?:prod|producteur|éd|éditeur|distrib|distributeur|distributor|distribution|distr|diffuseur|diffusion|diff)\.?(?: délégué)?"
AFTER = re.compile(r"\s*[\[(]+\s*%s(?:\s*[,.]\s*%s)*\s*[\])]+$" % (WORDS, WORDS), re.I); BEFORE = re.compile(r"^(\[?)\s*(?:\[\s*(?:distrib|distr|diff)\.?\s*\]\s*|(?:distrib|distr|diff)\. (?:by |par )?|(?:distributed|distribué|diffusé)e?s?\b[^:;]{0,30}? (?:by|par) )", re.I)
ABBREVIATED = re.compile(r"(?<=\w)\s+(?:distrib|distr)\.?$", re.I)
def marked(s):
    """The name of a publisher without the word by which the cataloguer says what it does: Telsev [distrib.], distrib. Abeille musique."""
    return BEFORE.sub(r"\1", AFTER.sub("", s)) or s
def bare(s):
    """The same, and without an abbreviated function the record gives with no bracket: Baco distrib (ISBD 4.3). There the full
    words are a name too: nothing in the record says that they are not."""
    return ABBREVIATED.sub("", marked(s)) or s

def segment(items):
    """Cut the (category, value) sequence of an imprint into its statements: Paris : A, 1960 ; London : B, 1961. A statement
    begins at a place that follows a name or a date, or at a name that follows a date. A date that closes the sequence holds
    for the statements before it that have none (Paris : A ; London : B, 1978). A date that opens it is of the statement that it opens (1750, Mümliswil)."""
    out = []
    for cat, v in items:
        cur = out[-1] if out else None
        if cur is None or (cat == "place" and (cur["date"] and (cur["place"] or cur["name"]) or (cur["place"] and cur["name"]))) or (cat == "name" and cur["date"] and cur["name"]):
            cur = {"place": [], "name": [], "date": []}; out.append(cur)
        cur[cat].append(v)
    for a, b in zip(out[-2::-1], out[:0:-1]):
        if not a["date"]: a["date"] = list(b["date"])
    return out
IMPRINT_ROLE = {p + c: (k, cat) for p, k in (("", "publication"), ("dist_", "distribution"), ("prod_", "production"), ("print_", "manufacture")) for c, cat in (("place", "place"), ("date", "date"))}
IMPRINT_ROLE.update({"publisher": ("publication", "name"), "distributor": ("distribution", "name"), "producer": ("production", "name"), "printer": ("manufacture", "name"),
                     "place_norm": ("publication", "place"), "printer_norm": ("publication", "name"), "copyright_date": ("copyright", "date")})
def imprint_groups(facts):
    seqs = {}
    for f in facts:
        if f.role in IMPRINT_ROLE: k, cat = IMPRINT_ROLE[f.role]; seqs.setdefault((k, f.tag, f.n), []).append((cat, f.value))
    return [Group(k, tag, n, g["name"], g["place"], g["date"]) for (k, tag, n), items in seqs.items() for g in segment(items)]

FAMILY = re.compile(r"(famille|maison|dynastie)( .*)?", re.I)
class Heading:
    """One heading of an agent. kind: p (person) or c (body), by its tag. family: UNIMARC 720-722; in INTERMARC the second indicator 5,
    or the qualifier $e famille, maison (Dupain-Triel, famille: 722 in the BnF's UNIMARC of the record)."""
    __slots__ = "tag n kind parts quals ids codes main dates raw family".split()
    def name(self): return " ".join(v for _, v in self.parts)
class Record:
    def __init__(self, r, fmt):
        self.fmt, self.ark = fmt, ARK.search(r.get("id") or "").group(1)
        self.leader = r.findtext(MXC + "leader") or ""
        self.cf, self.fields, self.facts, self.heads, self.subj = {}, [], [], [], []
        for c in r.iter(MXC + "controlfield"): self.cf.setdefault(c.get("tag"), c.text or "")
        self.raw100 = next((s.text or "" for d in r.iter(MXC + "datafield") if d.get("tag") == "100" for s in d if s.get("code") == "a"), "")
        for n, d in enumerate(r.iter(MXC + "datafield")):
            self.fields.append((d.get("tag"), d.get("ind1", " ") + d.get("ind2", " "), [(s.get("code"), norm(s.text)) for s in d if s.text and s.text.strip()], n))
        self.build()
    def build(self):
        im = self.fmt == "im"; roles = T.IM if im else T.UM; agents = T.IM_AGENT if im else T.UM_AGENT; subj = T.IM_SUBJ if im else T.UM_SUBJ
        add = lambda role, v, tag, n=-1, code="", pos=0: v and self.facts.append(Fact(role, v, tag, n, code, pos))
        add("recno", norm(self.cf.get("001")), "001"); add("ark", norm(self.cf.get("003")), "003"); add("ark", "ark:/12148/" + self.ark, "003")
        c8 = self.cf.get("008", "")
        self.dates8 = []; self.bc = set()        # bc: the coded years with a minus sign, before our era (INTERMARC 008/07 and 12)
        if im:
            for a, b in ((8, 12), (13, 17)):
                if c8[a:b].strip(): self.dates8.append(c8[a:b])
                if c8[a - 1:a] == "-" and c8[a:b].isdigit(): self.bc.add(c8[a:b])
            add("country", c8[29:31].strip(), "008"); l = c8[31:34].strip()
            if l: add("lang", l, "008")
        else:
            raw = self.raw100
            for a, b in ((9, 13), (13, 17)):
                if re.match(r"\d", raw[a:b]): self.dates8.append(raw[a:b])
        said = " ".join(v or "" for t, _, subs, _ in self.fields if t in ("260", "261", "210", "214") for c, v in subs if c == "d")
        if re.search(r"\bav(ant|\.)? ?J", said) and not re.search(r"\bap(r|rès)?\.? ?J", said): self.bc |= {d for d in self.dates8 if re.fullmatch(r"0\d{3}", d)}
        for d in self.dates8: add("date8", d, "008" if im else "100")
        for tag, ind, subs, n in self.fields:
            if tag in agents:
                h = Heading(); h.tag, h.n, h.kind = tag, n, agents[tag]
                req, q = T.HEAD[(self.fmt, h.kind)]
                h.parts = [(c, v) for c, v in subs if c in req]; h.quals = [(c, v) for c, v in subs if c in q]
                h.dates = [v for c, v in subs if c == ("d" if im else "f") and h.kind == "p"]
                h.ids = [v for c, v in subs if c in ("3", "1", "o")]; h.codes = [v for c, v in subs if c == "4"]
                h.main = tag in T.MAIN[self.fmt]; h.raw = subs
                h.family = ind[1] == "5" or any(c == "e" and FAMILY.fullmatch(v) for c, v in h.quals) if im else tag in T.FAMILY_TAGS
                if h.parts: self.heads.append(h)
                for p, (c, v) in enumerate(subs):
                    if c in "31o": add("agent_id", v, tag, n, c, p)
                    elif c not in T.SKIP[self.fmt]: add("agent", v, tag, n, c, p)
                    elif c == "4": add("function", v, tag, n, c, p)
                continue
            if tag in subj:
                vals = []
                for p, (c, v) in enumerate(subs):
                    if c == "3": add("subject_id", v, tag, n, c, p); continue
                    if c in T.SKIP[self.fmt] or (im and c == "u"): continue   # INTERMARC $u: sort form of $h
                    if (tag, c) == ("608", "k") and not im or (tag, c) == ("689", "c") and im:      # who reviewed it, no subdivision of the genre; the code of a publisher's classification, no term
                        add("note" if c == "k" else "code", v, tag, n, c, p); continue
                    if im and c == "z" and "+*" in v:      # coded period: +* 1945......- 1970......+:1945-1970:
                        m = re.search(r"\+:(.*?):?$", v); ys = re.findall(r"-?\d{3,4}", v.split("+:")[0])
                        lab = (m.group(1).strip(": ") if m else "")
                        lab2 = "-".join(ys)
                        for x in dict.fromkeys([lab, lab2] + ys):
                            if x: add("subject", x, tag, n, c, p)
                        vals.append((c, lab or lab2)); continue
                    add("subject", v, tag, n, c, p)
                    if (tag, c) != ("649", "z"): vals.append((c, v))        # INTERMARC 649 $z PNAV MARQUES: the index the term is for, no part of the term
                kind = T.KIND_615.get(ind[1], subj[tag]) if im and tag == "615" else subj[tag]
                if vals: self.subj.append((tag, n, kind, vals, [v for c, v in subs if c == "3"], next((v for c, v in subs if c == "2"), "")))
                if tag == "608": self.facts += [Fact("genre", f.value, tag, n, f.code, f.pos) for f in self.facts if f.n == n and f.role == "subject"]
                continue
            m = T.UM214.get(ind[1], T.UM["210"]) if tag == "214" and not im else roles.get(tag)
            if tag == "260" and im: m = T.IM260.get(ind[1], m)
            if im and tag in ("744", "745") and self.leader[22:23] != "v": m = T.IM745       # the work performed is that of a show; elsewhere it is one more uniform title (UNIMARC 500, second indicator 0)
            if m is None:
                if tag in T.LINKS[self.fmt]: m = {"0": "link_id", "3": "link_id", "x": "link_issn", "y": "link_isbn", "*": "link"}
                elif tag[0] == "3": m = {"*": "note"}
                else: m = {"*": "field_" + tag}
            for p, (c, v) in enumerate(subs):
                if im and c != "w" and T.spelled(tag, c, v) is not None:
                    for role, x in T.spelled(tag, c, v): add(role, x, tag, n, c, p)
                    if tag in ("640", "645", "833"): continue
                if c == "2" and m.get("*", m.get("a")) in ("abstract", "contents", "review") or c == "2" and tag == "833" or c == "2" and tag == "329": add("said_by", v, tag, n, c, p); continue        # 330 $2 Electre: who wrote it
                if c in T.SKIP[self.fmt] and c not in m: continue
                add("title_same" if not im and tag == "200" and c == "a" and any(k == "a" for k, _ in subs[:p]) else m.get(c, m.get("*", "unmapped")), v, tag, n, c, p)      # UNIMARC 200 $a, repeated: another title by the same author
        self.byrole = {}
        for f in self.facts: self.byrole.setdefault(f.role, []).append(f)
        self.fbyn = {}
        for f in self.facts: self.fbyn.setdefault(f.n, []).append(f)
        self.groups = imprint_groups(self.facts); self.content = {f.value for f in self.get("content")}
        self.performance = im and self.leader[22:23] == "v"      # INTERMARC record type v: a show, not a document
    def title_proper(self):
        """The title of the record: 200, 245, 243; for a serial described by its key title alone (INTERMARC 222, of which the BnF's
        UNIMARC makes a 540 or a 530 with no 200), that title."""
        return self.get("title")[:1] or [f for f in self.get("key_title", "added_title") if f.code == "a"][:1]
    def described_on(self, coded=False):
        """The dates of the performance a show's record describes: 265, or else the coded date (044 $c, $e, without its first letter).
        coded: that date too, where the record gives two (265 18950212, 044 $e d18960212, in cb39459463h)."""
        ds = [f.value for f in self.get("perf_date")]; code = [f.value.lstrip("abcdefghijklmnopqrstuvwxyz") for f in self.get("codeddate") if f.code in "ce"]
        ds = ds + code if coded else ds or code
        return {compact(d) for d in ds if compact(d)}
    def get(self, *roles): return [f for r in roles for f in self.byrole.get(r, ())]
    def raw(self, *tags):
        out = []
        for t, i, s, n in self.fields:
            if t in tags or n in tags: out.append("%s %s %s" % (t, i.replace(" ", "#"), " ".join("$%s %s" % x for x in s)))
        for t in tags:
            if t in self.cf: out.append("%s %s" % (t, self.cf[t]))
        return " ⏎ ".join(out)

def read(path, fmt):
    out = {}
    for r in etree.parse(path, PARSER).iter(MXC + "record"):
        if r.get("id") and ARK.search(r.get("id")): x = Record(r, fmt); out[x.ark] = x
    return out
