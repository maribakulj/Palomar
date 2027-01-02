"""Read an RDF output (N-Triples, or Turtle through rdflib) into claims per record, and check its structure."""
import re
from collections import defaultdict
from source import norm, ARK, fold
from outputs import Doc, MADE
import tables as T
TR = re.compile(r'^(<[^>]*>|_:\S+)\s+<([^>]*)>\s+(<[^>]*>|_:\S+|"(?:[^"\\]|\\.)*"(?:\^\^<[^>]*>|@[\w-]+)?)\s*\.\s*$')
ESC = re.compile(r'\\(u[0-9A-Fa-f]{4}|U[0-9A-Fa-f]{8}|.)')
def unesc(s): return ESC.sub(lambda m: chr(int(m.group(1)[1:], 16)) if m.group(1)[0] in "uU" and len(m.group(1)) > 1 else {"n": "\n", "t": "\t", "r": "\r", "b": "\b", "f": "\f"}.get(m.group(1), m.group(1)), s)
def lit(o):
    m = re.match(r'"((?:[^"\\]|\\.)*)"', o, re.S); return unesc(m.group(1)) if m else None
def nt(path):
    out, bad = set(), []
    for n, l in enumerate(open(path, encoding="utf-8")):
        if not l.strip() or l.startswith("#"): continue
        m = TR.match(l)
        if m: out.add((m.group(1), m.group(2), m.group(3)))
        else: bad.append("line %d: %s" % (n + 1, l.strip()[:160]))
    return out, bad
def turtle(path):
    import logging; logging.disable(logging.CRITICAL)
    import rdflib
    g = rdflib.Graph(); g.parse(path, format="turtle")
    return {(s.n3(), str(p), o.n3() if not isinstance(o, rdflib.Literal) else '"%s"' % str(o).replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + (("^^<%s>" % o.datatype) if o.datatype else "") + (("@" + o.language) if o.language else "")) for s, p, o in g}
def short(u): return re.sub(r"[<>]", "", u).split("/")[-1].split("#")[-1]

class Graph:
    def __init__(self, triples):
        self.t = triples; self.o = defaultdict(lambda: defaultdict(list)); self.r = defaultdict(lambda: defaultdict(list)); self.ty = defaultdict(set)
        for s, p, o in sorted(triples):
            q = short(p); self.o[s][q].append(o); self.r[o][q].append(s)
            if p == T.RDF_TYPE: self.ty[s].add(short(o))
    def out(self, s, p): return self.o[s][p] if s in self.o and p in self.o[s] else []
    def inn(self, o, p): return self.r[o][p] if o in self.r and p in self.r[o] else []
    def names(self, n): return [lit(v) for a in self.out(n, "P1_is_identified_by") if "E42_Identifier" not in self.ty[a] for v in self.out(a, "P190_has_symbolic_content") + self.out(a, "R33_has_string")] + [lit(v) for v in self.out(n, "label") if lit(v) is not None]
    def ids(self, n): return [lit(v) for a in self.out(n, "P1_is_identified_by") if "E42_Identifier" in self.ty[a] for v in self.out(a, "P190_has_symbolic_content")]

HANDLED = {"type", "label", "P1_is_identified_by", "R4_embodies", "P3_has_note", "R3_is_realised_in", "R17_created", "R16_created", "R24_created", "R27_materialized", "R19_created_a_realisation_of",
           "P14_carried_out_by", "P9_consists_of", "P7_took_place_at", "P4_has_time-span", "P129_is_about", "P2_has_type", "P72_has_language", "P102_has_title", "P67i_is_referred_to_by", "P16_used_specific_object",
           "P140_assigned_attribute_to", "P141_assigned", "P177_assigned_property_of_type", "P108i_was_produced_by", "P45_consists_of", "P43_has_dimension", "P128_carries", "R71_has_part", "R76_is_derivative_of"}
EVENT = {"F30": None, "F32": "manufacture", "E7": "distribution", "E12": "thing"}     # F30 makes a manifestation known, published or not: its kind is read off its parts
SPAN = ("P82_at_some_time_within", "P82a_begin_of_the_begin", "P82b_end_of_the_end", "P81_ongoing_throughout")
def docs(g):
    shows = sorted(s for s in g.ty if g.ty[s] & {"F31_Performance", "E7_Activity"} and any(ARK.search(i or "") for i in g.ids(s)))
    made = {a for m in g.ty if "F3_Manifestation" in g.ty[m] for a in arks(g, m)}
    things = sorted(s for s in g.ty if g.ty[s] & THINGS and arks(g, s) - made)
    return [manifestation(g, m) for m in sorted(s for s in g.ty if "F3_Manifestation" in g.ty[s] and not is_part(g, s))] + [show(g, s) for s in shows] + [thing(g, s) for s in things]
THINGS = {"E22_Human-Made_Object", "E24_Physical_Human-Made_Thing", "F5_Item"}
def is_part(g, n): return bool(g.inn(n, "R71_has_part")) and not arks(g, n)        # a volume of the publication, which has no record of its own
def arks(g, n): return {x.group(1) for i in g.ids(n) for x in [ARK.search(i or "")] if x}
def titles(g, d, n, el, path):
    """The names of a node; `supplied` when the name has a type that says the cataloguer made it."""
    for a in g.out(n, "P1_is_identified_by"):
        if "E42_Identifier" in g.ty[a]: continue
        made = MADE.search(" ".join(v for t in g.out(a, "P2_has_type") for v in g.names(t))) and "yes"
        for v in g.out(a, "P190_has_symbolic_content") + g.out(a, "R33_has_string"): d.add(el, lit(v), path, supplied=made)
    for v in g.out(n, "label"):
        if lit(v) is not None: d.add(el, lit(v), path)
def thing(g, s):
    """An object in three dimensions, which has the ARK of its record: E22, or the one F5 of a manifestation."""
    d = Doc(sorted(arks(g, s))[0], s); d.F2, d.F1 = [], []; lab = short(sorted(g.ty[s] & THINGS)[0]).split("_")[0]
    for i in g.ids(s): d.add("id", i, lab + " P1 E42")
    titles(g, d, s, "title_any", lab + " P1 E41"); types(g, d, s, lab, "type")
    for x in g.out(s, "P3_has_note"): d.add("note", lit(x), lab + " P3")
    for x in g.out(s, "P67i_is_referred_to_by"): statement(g, d, x)
    for x in g.out(s, "P129_is_about"): subj(g, d, x, lab + " P129")
    for x in g.out(s, "P45_consists_of"):
        for v in g.names(x)[:1]: d.add("material", v, lab + " P45", node=x)
    for t in g.out(s, "P128_carries"):       # the text on the object, in its language
        for x in g.out(t, "P72_has_language"): d.add("lang", tongue(g, x), lab + " P128 P72", node=x)
        extra(g, d, t, lab + " P128")
    for x in g.out(s, "P43_has_dimension"):
        for v in g.out(x, "P90_has_value"): d.add("measure", lit(v), lab + " P43 P90")
    for c in g.out(s, "P108i_was_produced_by") + g.inn(s, "P108_has_produced"): event(g, d, c, "E12")
    assigned(g, d, s); extra(g, d, s, lab); return d
def assigned(g, d, n):
    """E13 Attribute Assignment: someone who had a part in the thing described, in the function that the type of the property names."""
    for c in g.inn(n, "P140_assigned_attribute_to"):
        for a in g.out(c, "P141_assigned"): agent(g, d, a, "E13 P141", None, False, [t for t in g.out(c, "P177_assigned_property_of_type")])
        extra(g, d, c, "E13")
def show(g, s):
    """A performance: an event that has the ARK of its record."""
    d = Doc(next(x.group(1) for i in g.ids(s) for x in [ARK.search(i or "")] if x), s); d.show = True; d.F2, d.F1 = [], []
    for i in g.ids(s): d.add("id", i, "F31 P1 E42")
    titles(g, d, s, "title_any", "F31 P1 E41")
    for x in g.out(s, "P3_has_note"): d.add("note", lit(x), "F31 P3")
    for x in g.out(s, "P67i_is_referred_to_by"): statement(g, d, x)
    for x in g.out(s, "P129_is_about"): subj(g, d, x, "F31 P129")
    types(g, d, s, "F31", "type"); creation(g, d, s, "F31", None, "perf"); assigned(g, d, s); extra(g, d, s, "F31"); return d
def manifestation(g, m):
    ids = g.ids(m); own = arks(g, m); d = Doc(sorted(own)[0] if own else None, m); d.arks = own
    for i in ids: d.add("id", i, "F3 P1 E42")
    titles(g, d, m, "title_any", "F3 P1 E41")
    for x in g.out(m, "P3_has_note"): d.add("note", lit(x), "F3 P3")
    types(g, d, m, "F3", "type")
    for s in g.out(m, "P67i_is_referred_to_by"): statement(g, d, s)
    for c in g.inn(m, "R24_created"): event(g, d, c, "F30")
    for c in g.inn(m, "R27_materialized"): event(g, d, c, "F32")
    for c in g.inn(m, "P16_used_specific_object"): event(g, d, c, "E7")
    for x in g.out(m, "R71_has_part"): part(g, d, x)
    assigned(g, d, m); d.F2, d.F1 = g.out(m, "R4_embodies"), []
    for e in d.F2: expression(g, d, e)
    extra(g, d, m, "F3"); return d
def tongue(g, x): return ([i for i in g.ids(x)] or g.names(x) or [short(x)])[0]
def part(g, d, x):
    """A part of the publication (R71): its own number, and the words that say which part it is; or its title."""
    label = " ".join(g.names(x)); numbers = g.ids(x)
    for i in numbers: d.add("component", i, "F3 R71 P1 E42", type=None, label=label)
    if label and not numbers: d.add("related", label, "F3 R71", rel=("mods", "constituent", ""), words=[], vals=[label])
def expression(g, d, e):
    titles(g, d, e, "title_any", "F2 P1 E41")
    for x in g.out(e, "P3_has_note"): d.add("note", lit(x), "F2 P3")
    for x in g.out(e, "P72_has_language"): d.add("lang", tongue(g, x), "F2 P72", node=x)
    for o in g.out(e, "R76_is_derivative_of"):       # the text it translates
        for x in g.out(o, "P72_has_language"): d.add("lang_orig", tongue(g, x), "F2 R76 P72", node=x)
    types(g, d, e, "F2", "genre")
    for x in g.out(e, "P129_is_about"): subj(g, d, x, "F2 P129")
    f28 = g.inn(e, "R17_created")
    for c in f28: creation(g, d, c, "F28", "expression")
    ws = sorted(set(g.inn(e, "R3_is_realised_in")) | {w for c in f28 for w in g.out(c, "R19_created_a_realisation_of")}); d.F1 += ws
    for w in ws:
        for x in g.names(w): d.add("uniform", x, "F1 P1 E41")
        for x in g.out(w, "P129_is_about"): subj(g, d, x, "F1 P129")
        types(g, d, w, "F1", "genre")
        for c in g.inn(w, "R16_created"): creation(g, d, c, "F27", "work")
        extra(g, d, w, "F1")
    extra(g, d, e, "F2")
def types(g, d, n, lab, el):
    for x in g.out(n, "P2_has_type"):
        for v in g.names(x) or [short(x)]: d.add(el, v, lab + " P2", node=x, vocs=vocs(g, x), ids=g.ids(x))
def vocs(g, x): return [v for s in g.inn(x, "P71_lists") for v in g.names(s)]
def statement(g, d, s):
    """E33 with a type: a statement of the description, word for word."""
    ks = [v for t in g.out(s, "P2_has_type") for v in g.names(t)]
    for v in g.out(s, "P190_has_symbolic_content"): d.add("statement", lit(v), "F3 P67i E33", kinds=ks)
    for x in g.out(s, "P67_refers_to"):
        if any(IMMATERIAL.match(t) for t in g.ty[x]): element(g, d, x, "E33 P67", ks); concepts(g, d, x, "E33 P67")
IMMATERIAL = re.compile("E1_|E55_|E53_|E21_|E74_|F39_|F11_|E4_|E52_")
def element(g, d, x, path, kinds=()):
    """A concept that a heading is made of, with the number that identifies it."""
    for n in g.names(x)[:1]: d.add("subject_element", n, path, ids=g.ids(x), node=x, kinds=kinds, vocs=vocs(g, x))
def concepts(g, d, x, p):
    for c in g.out(x, "P94i_was_created_by") + g.inn(x, "P94_has_created"):       # a compound heading, created of the concepts it joins (P15)
        for e in g.out(c, "P15_was_influenced_by"): element(g, d, e, p + " P94i P15")
def extra(g, d, n, lab):
    for p, vs in g.o[n].items():
        if p not in HANDLED:
            for v in vs: d.add("unknown", lit(v) if lit(v) is not None else " ".join(g.names(v)), "%s %s" % (lab, p))
def subj(g, d, x, p):
    ns = g.names(x); k = next(iter(sorted(g.ty[x])), None)
    concepts(g, d, x, p)
    for n in ns: d.add("subject", n, p, vals=[n], kind={"E53_Place": "geo", "E21_Person": "name", "E74_Group": "corp", "F39_Family": "name", "F11_Corporate_Body": "corp"}.get(k), ids=g.ids(x), node=x, vocs=vocs(g, x))
def years(g, a, life, ev): return [lit(v) for b in g.out(a, life) for t in g.out(b, "P4_has_time-span") for p in SPAN for v in g.out(t, p)]
KIND = {"E21_Person": "personal", "E74_Group": "group", "F39_Family": "family", "F11_Corporate_Body": "corporate"}
def agent(g, d, a, path, lvl, direct, typ):
    """typ: the E55 nodes that give the function: their code (E42) and their label (E41)."""
    life = [lit(v) for s in g.out(a, "P67i_is_referred_to_by") if any("Life" in n for t in g.out(s, "P2_has_type") for n in g.names(t)) for v in g.out(s, "P190_has_symbolic_content")]
    n = (g.names(a) or [""])[0]
    d.add("agent", n, path, name=n, codes=[], texts=[v for t in typ for v in g.names(t)], fcodes=[i for t in typ for i in g.ids(t)], ids=g.ids(a), dates=life, birth=years(g, a, "P98i_was_born", "E67"), death=years(g, a, "P100i_died_in", "E69"),
          as_=None, lvl=lvl, direct=direct, node=a, kind=next((KIND[t] for t in sorted(g.ty[a], reverse=True) if t in KIND), None))
def creation(g, d, c, lab, lvl, what="creation"):
    for a in g.out(c, "P14_carried_out_by"): agent(g, d, a, lab + " P14", lvl, True, [])
    for p in g.out(c, "P9_consists_of"):
        for a in g.out(p, "P14_carried_out_by"): agent(g, d, a, lab + " P9 P14", lvl, False, g.out(p, "P2_has_type"))
        extra(g, d, p, lab + " P9")
    for a in g.out(c, "P7_took_place_at"):
        for n in g.names(a)[:1]: d.add(what + "_place", n, lab + " P7", node=a)
    for t in g.out(c, "P4_has_time-span"):
        for p in SPAN:
            for v in g.out(t, p): d.add(what + "_date", lit(v), lab + " P4")
    extra(g, d, c, lab)
def event(g, d, c, lab):
    """A creation (F30) or production (F32) of the manifestation, or its distribution (E7): one publisher, its places, its dates."""
    d.events.append(imprint(g, d, c, lab)); extra(g, d, c, lab)
    for p in g.out(c, "P9_consists_of"):
        if lab == "F30" and not g.out(p, "P2_has_type"):        # one of several co-publishers: an activity of its own, with its places; the date is that of the whole
            ev = imprint(g, d, p, "F30"); ev["date"] = ev["date"] or d.events[-1]["date"]; d.events.append(ev)
        else:
            for a in g.out(p, "P14_carried_out_by"): agent(g, d, a, lab + " P9 P14", "manifestation", False, g.out(p, "P2_has_type"))
            for a in g.out(p, "P7_took_place_at"):
                for n in g.names(a)[:1]: d.add("unknown", n, lab + " P9 P7")
        extra(g, d, p, lab + " P9")
def imprint(g, d, c, lab):
    typ = g.out(c, "P2_has_type"); fn = [t for t in typ if any(re.fullmatch(r"\d{3,4}", i or "") for i in g.ids(t))]
    kind = EVENT[lab]; ev = {"kind": kind, "strict": kind is not None, "path": lab, "name": [], "place": [], "date": []}
    pre = {"manufacture": "print_", "distribution": "dist_"}.get(kind, "make_"); actor = {"print_": "printer", "dist_": "distributor"}.get(pre, "object_maker" if kind == "thing" else "maker")
    for a in g.out(c, "P14_carried_out_by"):
        if fn: agent(g, d, a, lab + " P14", "manifestation", False, fn); continue
        for n in g.names(a)[:1]: ev["name"].append(n); d.add(actor, n, lab + " P14", node=a, stated=True, actor=True, ids=g.ids(a), name=n, codes=[], texts=[])
    for a in g.out(c, "P7_took_place_at"):
        for n in g.names(a)[:1]: ev["place"].append(n); d.add(pre + "place", n, lab + " P7", node=a, stated=True)
        if not g.names(a):
            for i in g.ids(a): d.add("country", i, lab + " P7", node=a)
    for t in g.out(c, "P4_has_time-span"):
        for p in SPAN:
            for v in g.out(t, p):
                if p.startswith("P82_"): ev["date"].append(lit(v)); d.add(pre + "date", lit(v), lab + " P4 P82")
                else: d.add("date_bound", lit(v), lab + " P4 " + p[:4])
    return ev

class Vocab:
    """CIDOC CRM classes and properties with their domain and range, from a term table (see README)."""
    def __init__(self, tsv):
        self.sup, self.prop = {}, {}
        if tsv:
            for l in open(tsv, encoding="utf-8").read().splitlines()[1:]:
                c = l.split("\t")
                if c[1] == "class": self.sup[c[0]] = [x for x in c[5].split("|") if x]
                elif c[1] == "property": self.prop[c[0]] = (c[6], c[7])
            for a, b in (("E22_Man-Made_Object", "E22_Human-Made_Object"), ("E24_Physical_Man-Made_Thing", "E24_Physical_Human-Made_Thing"), ("E71_Man-Made_Thing", "E71_Human-Made_Thing")):
                if a in self.sup and b not in self.sup: self.sup[b] = self.sup[a]
        self.ok = bool(self.sup); 
        for c, s in T.LRM_CLASS.items(): self.sup[c] = [s]
        self.lrm = T.LRM_PROP
    def isa(self, c, d):
        seen, q = set(), [c]
        while q:
            x = q.pop()
            if x == d: return True
            if x not in seen: seen.add(x); q += self.sup.get(x, [])
        return False
def structure(g, v):
    """(level, family, detail, node) for what is wrong in the graph itself."""
    f = []
    seen = defaultdict(lambda: [0, None])
    def bad(fam, k, node):
        x = seen[(fam, k)]; x[0] += 1; x[1] = x[1] or node
    for s, p, o in g.t:
        q = short(p)
        if p == T.RDF_TYPE:
            ns, c = o.strip("<>").rsplit("/", 1)[0] + "/", short(o)
            if ns == T.LRM and c not in T.LRM_CLASS: bad("RDF term does not exist", "LRMoo 1.0 has no class " + c, s)
            elif ns == T.CRM and v.ok and c not in v.sup: bad("RDF term does not exist", "CIDOC CRM has no class " + c, s)
            elif ns == T.CRM and c.split("_")[0] in T.CRM_GONE: bad("RDF term does not exist", "CIDOC CRM 7.1 no longer has " + c, s)
            continue
        inv = re.match(r"([RP]\d+)i_", q)
        if p.startswith(T.LRM):
            if q not in v.lrm and not (inv and any(k.startswith(inv.group(1) + "_") for k in v.lrm)): bad("RDF term does not exist", "LRMoo 1.0 has no property " + q, s); continue
            dr = v.lrm.get(q)
        elif p.startswith(T.CRM):
            if v.ok and q not in v.prop and not re.match(r"P8[12][ab]_", q) and not re.match(r"P(19\d|177)", q): bad("RDF term does not exist", "CIDOC CRM has no property " + q, s); continue
            dr = v.prop.get(q)
        else: continue
        if dr and v.ok:
            d, r = dr
            if d and not any(v.isa(c, d) for c in g.ty.get(s, [])): bad("RDF domain violated", "%s expects %s, subject is %s" % (q, d, "/".join(sorted(g.ty.get(s, ["untyped"])))), s)
            if r and r[0] in "EF" and not any(v.isa(c, r) for c in g.ty.get(o, [])): bad("RDF range violated", "%s expects %s, object is %s" % (q, r, "/".join(sorted(g.ty.get(o, []))) or "untyped/literal"), s)
    nowork = []
    for (fam, k), (n, node) in seen.items(): f.append(("false", fam, "%s (×%d)" % (k, n), node, n))
    for n, ty in list(g.ty.items()):
        if "F3_Manifestation" in ty and not is_part(g, n):
            own = arks(g, n)
            if len(own) > 1: f.append(("false", "two records merged in one Manifestation", " ".join(sorted(own)), n, 1))
            if not own: f.append(("false", "Manifestation without its ARK", n, n, 1))
            if not g.out(n, "R4_embodies"): f.append(("false", "Manifestation that embodies no Expression", " ".join("ark:/12148/" + a for a in sorted(own)), n, 1))
        if ty & {"E21_Person", "E74_Group", "E39_Actor"}:
            num = {i for i in g.ids(n) if re.fullmatch(r"\d{8}", i or "")}
            if len(num) > 1: f.append(("false", "one actor carries two authority records", "%s: %s %s" % (n, g.names(n), sorted(num)), n, 1))
        for ev, pr, tgt in (("F27_Work_Creation", "R16_created", "F1_Work"), ("F28_Expression_Creation", "R17_created", "F2_Expression"), ("F30_Manifestation_Creation", "R24_created", "F3_Manifestation")):
            if ev in ty and len(g.out(n, pr)) != 1: f.append(("false", "creation event with %s %s" % ("no" if not g.out(n, pr) else "several", tgt), n, n, 1))
        if "F2_Expression" in ty and not g.inn(n, "R3_is_realised_in") and not any(g.out(c, "R19_created_a_realisation_of") for c in g.inn(n, "R17_created")): nowork.append(n)
    if nowork: f.append(("measure", "Expression that realises no Work (LRMoo: every F2 realises an F1)", "%d Expressions of %d" % (len(nowork), sum("F2_Expression" in t for t in g.ty.values())), nowork[0], len(nowork)))
    ids = defaultdict(set)
    for n, ty in g.ty.items():
        if ty & {"E21_Person", "E74_Group"}:
            for i in g.ids(n):
                if re.fullmatch(r"\d{8}", i or ""): ids[i].add(n)
    for i, ns in ids.items():
        if len(ns) > 1: f.append(("measure", "one authority record, several actor nodes", "%s: %s" % (i, " / ".join(str(g.names(x)) for x in sorted(ns))), sorted(ns)[0], 1))
    return f
