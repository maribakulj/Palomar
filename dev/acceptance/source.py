"""Read BnF MARCXChange records (INTERMARC or UNIMARC) into facts: (role, value, tag, field number, subfield)."""
import re, unicodedata
from collections import namedtuple
from lxml import etree
import tables as T
MXC = "{info:lc/xmlns/marcxchange-v2}"
Fact = namedtuple("Fact", "role value tag n code pos")
C1 = dict.fromkeys([0x88, 0x89, 0x98, 0x9c])
ARK = re.compile(r"ark:/12148/(cb[0-9b-df-hj-np-tv-z]+)")
PARSER = etree.XMLParser(resolve_entities=False, no_network=True, huge_tree=True)

def norm(s): return " ".join(unicodedata.normalize("NFC", s or "").translate(C1).split())
WORD = re.compile(r"[^\W_]+")
def toks(s): return WORD.findall(norm(s))
def fold(s):
    s = unicodedata.normalize("NFKD", norm(s)).casefold().replace("œ", "oe").replace("æ", "ae").replace("ß", "ss").replace("ø", "o").replace("đ", "d").replace("ł", "l")
    return "".join(c for c in s if c.isalnum())

class Heading:
    __slots__ = "tag n kind parts quals ids codes main dates raw".split()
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
        self.dates8 = []
        if im:
            for a, b in ((8, 12), (13, 17)):
                if c8[a:b].strip(): self.dates8.append(c8[a:b])
            add("country", c8[29:31].strip(), "008"); l = c8[31:34].strip()
            if l: add("lang", l, "008")
        else:
            raw = self.raw100
            for a, b in ((9, 13), (13, 17)):
                if re.match(r"\d", raw[a:b]): self.dates8.append(raw[a:b])
        for d in self.dates8: add("date8", d, "008" if im else "100")
        for tag, ind, subs, n in self.fields:
            if tag in agents:
                h = Heading(); h.tag, h.n, h.kind = tag, n, agents[tag]
                req, q = T.HEAD[(self.fmt, h.kind)]
                h.parts = [(c, v) for c, v in subs if c in req]; h.quals = [(c, v) for c, v in subs if c in q]
                h.dates = [v for c, v in subs if c == ("d" if im else "f") and h.kind == "p"]
                h.ids = [v for c, v in subs if c in ("3", "1", "o")]; h.codes = [v for c, v in subs if c == "4"]
                h.main = tag in T.MAIN[self.fmt]; h.raw = subs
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
                    if im and c == "z" and "+*" in v:      # coded period: +* 1945......- 1970......+:1945-1970:
                        m = re.search(r"\+:(.*?):?$", v); ys = re.findall(r"-?\d{3,4}", v.split("+:")[0])
                        lab = (m.group(1).strip(": ") if m else "")
                        lab2 = "-".join(ys)
                        for x in dict.fromkeys([lab, lab2] + ys):
                            if x: add("subject", x, tag, n, c, p)
                        vals.append((c, lab or lab2)); continue
                    add("subject", v, tag, n, c, p); vals.append((c, v))
                if vals: self.subj.append((tag, n, subj[tag], vals, [v for c, v in subs if c == "3"], next((v for c, v in subs if c == "2"), "")))
                if tag == "608": self.facts += [Fact("genre", f.value, tag, n, f.code, f.pos) for f in self.facts if f.n == n and f.role == "subject"]
                continue
            m = T.UM214.get(ind[1], T.UM["210"]) if tag == "214" and not im else roles.get(tag)
            if tag == "260" and im: m = T.IM260.get(ind[1], m)
            if m is None:
                if tag in T.LINKS[self.fmt]: m = {"0": "link_id", "3": "link_id", "x": "link_issn", "y": "link_isbn", "*": "link"}
                elif tag[0] == "3": m = {"*": "note"}
                else: m = {"*": "field_" + tag}
            for p, (c, v) in enumerate(subs):
                if c in T.SKIP[self.fmt] and c not in m: continue
                add(m.get(c, m.get("*", "note")), v, tag, n, c, p)
        self.byrole = {}
        for f in self.facts: self.byrole.setdefault(f.role, []).append(f)
        self.fbyn = {}
        for f in self.facts: self.fbyn.setdefault(f.n, []).append(f)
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
