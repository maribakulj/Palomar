"""Across records and outputs: entities several records share, two outputs of one record, and the Dublin Core the BnF publishes."""
import re
from collections import Counter, defaultdict
from source import toks, fold
from text import F, judge
from checks import TITLE, ALT, by_heading
import tables as T
LR, CR = "LRMoo 1.0", "CIDOC CRM 7.1"

# ------------------------------------------------------------ entities shared by several records
def shared(g, docs, recs):
    out = []; M = defaultdict(list); W = defaultdict(list); A = defaultdict(list); P = defaultdict(list)
    for d in docs:
        if d.ark not in recs: continue
        for e in d.F2: M[e].append(d)
        for w in set(d.F1): W[w].append(d)
        for c in d.claims:
            if c.a.get("node") and c.el in ("place", "make_place", "print_place", "dist_place"): P[c.a["node"]].append((d, c))
            elif c.a.get("node") and c.el in ("agent", "maker"): A[c.a["node"]].append((d, c))
    def key(r):
        u = r.get("uniform"); t = [f for f in (u or r.get("title")) if f.code == "a"]; no = sorted(v for tg, _, s, _ in r.fields if tg in ("141", "144", "145", "500") for c, v in s if c == "3")
        return fold(t[0].value) if t else "", {i for h in r.heads if h.main for i in h.ids}, no
    for lab, X in (("Expression", M), ("Work", W)):
        for n, ds in X.items():
            if len(ds) < 2: continue
            ks = [key(recs[d.ark]) for d in ds]; r0 = ds[0]
            if lab == "Work" and ks[0][2] and all(k[2] == ks[0][2] for k in ks): continue      # one authority record of the uniform title: one Work
            diff = len({k[0] for k in ks}) > 1; au = [k[1] for k in ks if k[1]]; dis = any(not (a & b) for a in au for b in au)
            ev = " ⏎ ".join("%s: %s" % (d.ark, recs[d.ark].raw("145", "144", "500", "245", "200", "100", "700")) for d in ds[:3])
            out.append((r0.ark, F("false" if dis or (diff and not au) else "read", "E records sharing one %s%s" % (lab, " with other titles or authors" if diff or dis else ""), n, " / ".join(d.ark for d in ds[:6]), ev, LR + " F1/F2", "%d records" % len(ds))))
    for n, xs in A.items():
        if len({d.ark for d, _ in xs}) < 2: continue
        idsets = []
        for d, c in xs:
            r = recs[d.ark]; nt = Counter(toks(c.value))
            for h in r.heads:
                if Counter(toks(h.name())) == nt and h.ids and h.tag: idsets.append((h.ids[0], d.ark))
        if len({i for i, _ in idsets}) > 1 and not g.ids(n):
            out.append((xs[0][0].ark, F("false", "E two authorities merged in one actor by name", n, xs[0][1].value, str(idsets[:4]), CR + " E39", "")))
    for n, xs in P.items():
        cs = {f.value.lower() for d, c in xs for f in recs[d.ark].get("country")[:1] if f.value.lower() not in ("xx", "oo", "zz", "xb", "xc", "xd")}
        if len(cs) > 1 and toks(xs[0][1].value): out.append((xs[0][0].ark, F("read", "E one place node for records of several countries", n, xs[0][1].value, "countries: %s; %s" % (sorted(cs), " ".join(sorted({d.ark for d, _ in xs})[:6])), CR + " E53", "")))
    return out


# ------------------------------------------------------------ two outputs of one record
def summary(doc):
    s = defaultdict(set)
    for c in doc.claims:
        if c.el in ("title", "title_main") and not c.value.startswith("urn:"): s["title"].add(fold(c.value))
        elif c.el == "agent": s["agent"].add(frozenset(fold(x) for x in toks(c.a["name"] or "") if x)); 
        elif c.el in ("date", "make_date"): s["year"] |= set(re.findall(r"\d{4}", c.value))
        elif c.el in ("maker", "make_place"): s[{"maker": "publisher"}.get(c.el, "place")].add(fold(c.value))
        elif c.el in ("lang", "isbn", "publisher", "place", "ldr06", "ldr07", "la_type"): s[c.el].add(fold(c.value))
        if c.el == "agent":
            k = frozenset(fold(x) for x in toks(c.a["name"] or ""))
            if c.a.get("as_"): s["as:" + str(sorted(k))].add(c.a["as_"])
            for r in c.a.get("codes", []): s["rel:" + str(sorted(k))].add(r)        # MARC relators alone: a code of the source (c.a["listed"]) is not the same in the two formats
    return s
def relators(rec, name):
    """MARC relators of every function the record gives to this name."""
    return {r for h in rec.heads if str(sorted(frozenset(fold(x) for x in toks(h.name())))) == name for k in h.codes for r in T.rel_ok(rec.fmt, k) or ()}
CODED = {"lang": ("lang",), "ldr06": ("content",), "la_type": ("content",)}
def differ(a, b, roles): return {f.value.lower() for f in a.get(*roles)} != {f.value.lower() for f in b.get(*roles)}
def ranked(rec, name, main):
    """Is this agent, in every heading of his, of primary responsibility (main), or of none? INTERMARC 710 may be the 710 of UNIMARC, which means another thing."""
    hs = [h for h in rec.heads if str(sorted(frozenset(fold(x) for x in toks(h.name())))) == name]; return bool(hs) and (any(h.main for h in hs) if main else not any(h.main for h in hs))
def own(doc, rec):
    """Each title is, word for word, one its own source gives."""
    return all(judge(t, TITLE + ALT, rec)[0] in ("ok", "multi") for t in a_title(doc))
def contradictions(a, b, recA, recB, target):
    """Same record, two source formats."""
    A, B, out = summary(a), summary(b), []
    def bad(level, what, x, y, *tags): out.append(F(level, "X INTERMARC and UNIMARC outputs differ: " + what, what, "from INTERMARC: %s | from UNIMARC: %s" % (x, y), "IM %s | UM %s" % (recA.raw(*tags[0]), recB.raw(*tags[1])), "same record, two BnF publications"))
    bag = lambda d: [Counter(fold(x) for x in toks(t)) for t in a_title(d) if not t.startswith("urn:")]
    one = {fold(t).replace("|", "") for t in A["title"]} & {fold(t).replace("|", "") for t in B["title"]}
    if A["title"] and B["title"] and not one and not any(not x - y or not y - x for x in bag(a) for y in bag(b)): bad("false", "title", A["title"], B["title"], ("245", "243"), ("200",))
    elif A["title"] and B["title"] and not A["title"] & B["title"] and not (own(a, recA) and own(b, recB)): bad("read", "title (one longer)", a_title(a), a_title(b), ("245", "243"), ("200",))
    if A["year"] and B["year"] and not A["year"] & B["year"]: bad("false", "date", A["year"], B["year"], ("260", "261", "008"), ("210", "214", "100"))
    for k in ("lang", "isbn", "ldr06", "ldr07", "la_type"):     # a code may differ because the two sources do
        if A[k] and B[k] and not A[k] & B[k]: bad("source" if k in CODED and (differ(recA, recB, CODED[k]) or k == "ldr06" and B[k] == {recB.leader[6:7]} or k == "la_type" and not (recA.content and recB.content)) else "read" if k in ("ldr06", "la_type") else "false", k, A[k], B[k], ("020", "041", "008", "051"), ("010", "101", "181"))
    for k in ("publisher", "place"):
        if A[k] and B[k] and not any(x in y or y in x for x in A[k] for y in B[k]): bad("false", k, A[k], B[k], ("260", "261", "270"), ("210", "214"))
    for k in set(A) & set(B):
        if k.startswith("as:") and not A[k] & B[k]: bad("source" if A[k] == {"contributor"} and ranked(recA, k[3:], False) and ranked(recB, k[3:], True) else "false", "creator/contributor", "%s %s" % (k[3:], A[k]), B[k], tuple(h.n for h in recA.heads), tuple(h.n for h in recB.heads))
        if k.startswith("rel:") and not A[k] & B[k] and not any(x & A[k] and x & B[k] for x in T.UM_REL.values()) and not B[k] <= relators(recA, k[4:]): bad("read", "function", "%s %s" % (k[4:], A[k]), B[k], tuple(h.n for h in recA.heads), tuple(h.n for h in recB.heads))
    return out
def a_title(d): return [c.value for c in d.claims if c.el in ("title", "title_main")]
def bnf_dc(doc, ref, target, rec):
    """Contradictions with the Dublin Core the BnF publishes for the record (omissions are not reported)."""
    out = []; A = summary(doc); R = defaultdict(list)
    for c in ref.claims: R[c.path[3:]].append(c.value)
    def bad(level, what, x, y): out.append(F(level, "X contradicts the BnF's Dublin Core: " + what, what, str(x), str(y), "catalogue.bnf.fr SRU, recordSchema=dublincore"))
    rt = [Counter(fold(x) for x in toks(t)) for t in R["title"]]; mine = [Counter(fold(x) for x in toks(t)) for t in a_title(doc) if "urn:" not in t]
    if mine and rt and not any(not x - y or not y - x for x in mine for y in rt) and not own(doc, rec): bad("false", "title", a_title(doc), R["title"])
    ry = set(re.findall(r"\d{4}", " ".join(R["date"]))) 
    rr = [re.findall(r"\d{4}", x) for x in R["date"]]
    if A["year"] and ry and not A["year"] & ry and not any(len(x) == 2 and all(x[0] <= y <= x[1] for y in A["year"]) for x in rr): bad("source" if A["year"] <= set(re.findall(r"\d{4}", " ".join(f.value for f in rec.get("date", "prod_date", "copyright_date")))) else "read", "date", A["year"], R["date"])
    if A["lang"] and R["language"] and not A["lang"] & {"zxx" if fold(x) == "sanscontenulinguistique" else fold(x) for x in R["language"]}: bad("source" if A["lang"] <= {fold(f.value) for f in rec.get("lang")} else "false", "language", A["lang"], R["language"])
    # an agent the BnF leaves out of its Dublin Core is an omission of that export: not reported
    cre = [Counter(fold(t) for t in toks(x)) for x in R["creator"]]; con = [Counter(fold(t) for t in toks(x)) for x in R["contributor"]]
    names_ = {tuple(sorted(fold(t) for t in toks(c.a["name"] or ""))) for c in doc.claims if c.el == "agent" and c.a.get("as_") == "creator"}
    for c in doc.claims:
        if c.el != "agent" or target != "dc" or not c.a["name"]: continue
        n = Counter(fold(t) for t in toks(c.a["name"])); inc, ino = any(not n - x for x in cre), any(not n - x for x in con)
        if c.a["as_"] == "contributor" and inc and not ino and tuple(sorted(n.elements())) not in names_:
            main = any(h.tag in (("100", "101", "110", "111") if rec.fmt == "im" else ("700", "710")) and Counter(fold(t) for t in toks(h.name())) == n for h in rec.heads)
            if main: bad("false", "its creator, the main entry of the record, is written contributor", c.a["name"], R["creator"])
        if c.a["as_"] == "creator" and ino and not inc and not any(h.main and not Counter(fold(t) for t in toks(h.name())) - n for h in rec.heads): bad("read", "its contributor is written creator", c.a["name"], R["contributor"])
    if A["publisher"] and R["publisher"] and not any(p in fold(x) or fold(x) in p for p in A["publisher"] for x in R["publisher"]) and not all(judge(c.value, ("publisher", "distributor", "producer", "printer_norm"), rec)[0] in ("ok", "truncated") or by_heading(rec, c, "publisher") for c in doc.claims if c.el == "publisher"): bad("false", "publisher", A["publisher"], R["publisher"])
    return out
