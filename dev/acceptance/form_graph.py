"""Linked Art and RDF: the class of a node, the kind of a link, the language and the type of a literal, the label beside an identifier. A link between two kinds
of nodes that no rule reads is left to read (SHAPES, KEYS), never passed over. See form.py."""
import re
import isonames
from collections import defaultdict
from source import toks, norm, fold, ARK
from form import as_genre, of, near, spoken, tongue, kinds, double, UNKNOWN_KIND, TONGUE
import tables as T

# ------------------------------------------------------------ the class of the thing that a heading names
CLASS = {"Person": {"person"}, "Group": {"corp", "family"}, "Place": {"geo"}, "PropositionalObject": {"title", "nametitle"}, "Type": {"topic", "genre", "time", "free"}, "Period": {"time", "topic"},
         "E21": {"person"}, "E74": {"corp", "family"}, "F11": {"corp"}, "F39": {"family"}, "E53": {"geo"}, "E55": {"topic", "genre", "time", "free"}, "E4": {"time"}}
def simple(rec, v):
    """{kind} of the headings that are this term alone, without a subdivision."""
    t = toks(v) if " -- " not in v else []; return {s[2] for s in rec.subj if s[3] and not any(c in "xyz" for c, _ in s[3]) and [x for _, y in s[3] for x in toks(y)] == t and len(s[3]) == (1 if s[2] not in ("person", "corp", "family", "title", "nametitle") else len(s[3]))}
def subject_class(rec, say, path, v, cls):
    ks = simple(rec, v)
    if ks and cls in CLASS and not ks & CLASS[cls] and not ks & (UNKNOWN_KIND - {"free"}) and ks != {"free"} and not (cls in ("Type", "E55") and ks <= {"title", "nametitle"}): say.false("E a subject given as another kind of thing", path, "%s: %s" % (cls, v), [f for f in rec.get("subject") if toks(v)[:len(toks(f.value))] == toks(f.value)][:1], "the source: " + "/".join(sorted(map(str, ks))))
NAME_TYPE = {"im": {"Former title": {"753"}, "Key title": {"222"}, "Variant title": {"750", "751", "752", "754", "247"}, "Cover title": {"750", "751"}}, "um": {"Former title": {"520"}, "Key title": {"530"}, "Variant title": {"517", "512", "513", "514", "515", "516", "510"}, "Cover title": {"512"}}}
NUMBER_TYPE = {"ISBN": ("isbn", "badid", "link_isbn"), "ISSN": ("issn", "issnl", "badid", "link_issn"), "ISMN": ("ismn",), "EAN": ("ean",), "ean": ("ean",), "System-Assigned Number": ("recno", "ark", "extid", "ean", "ismn", "pubno", "natbib", "isbn", "issn")}
def name_type(rec, say, path, v, labels, title):
    for l in labels:
        if title:
            if l in NAME_TYPE[rec.fmt]:
                fs = of(rec, v) or near(rec, v)
                if fs and not any(f.tag in NAME_TYPE[rec.fmt][l] for f in fs): say.false("R title of a type that its field does not say", path, "%s: %s" % (l, v), fs[:2])
            elif l != "Primary Name" and not re.search("supplied|constructed|devised|forgé|catalogu|factice", l, re.I): say.read(path, l, v[:80])
        elif l in NUMBER_TYPE:
            if of(rec, v) and not of(rec, v, *NUMBER_TYPE[l]): say.false("R number of a kind that its field does not say", path, "%s: %s" % (l, v), of(rec, v)[:2])
        elif toks(l) and not any(toks(l) == toks(f.value) for f in rec.facts): say.read(path, l, v[:80])

# ------------------------------------------------------------ Linked Art
KEYS = {"TOP": "@context _label about attributed_by carried_out_by classified_as conceptually_part_of created_by dimension id identified_by language made_of part participant part_of produced_by referred_to_by subject_of took_place_at timespan type used_for", "access_point": "id type",
        "about": "_label id type classified_as created_by identified_by", "created_by": "carried_out_by part referred_to_by type classified_as timespan took_place_at influenced_by", "part": "carried_out_by classified_as referred_to_by type _label", "used_for": "carried_out_by classified_as referred_to_by timespan took_place_at type _label", "produced_by": "carried_out_by part classified_as referred_to_by timespan took_place_at type",
        "attributed_by": "_label assigned assigned_property referred_to_by type classified_as", "timespan": "identified_by type begin_of_the_begin end_of_the_end begin_of_the_end end_of_the_begin", "subject_of": "digitally_carried_by type", "digitally_carried_by": "access_point type", "dimension": "value unit type identified_by classified_as"}
ENTITY = "_label id type classified_as content identified_by"
META = {"Brief Text", "Genre", "Form", "Work Type", "Type of Work"}
URN = "urn:x:"
def linked_art(rec, doc, say):
    o = doc.node; names = [x for x in o.get("identified_by", []) if x.get("type") == "Name"]; lab = lambda x: [c.get("_label", "") for c in x.get("classified_as", [])]
    def walk(k, x):
        if isinstance(x, list):
            for y in x: walk(k, y)
        elif isinstance(x, dict):
            for q, v in x.items():
                if q not in KEYS.get(k, ENTITY).split(): say.read("%s.%s" % (k, q), str(v)[:120])
                elif q not in ("content",): walk(q, v)
            if k != "TOP" and k != "classified_as":
                for c in x.get("classified_as", []):
                    for m in c.get("classified_as", []): m.get("_label") in META or say.read("classified_as.classified_as", m.get("_label"), c.get("_label"))
            elif k == "TOP":
                for c in x.get("classified_as", []):
                    for m in c.get("classified_as", []): m.get("_label") in META or say.read("classified_as.classified_as", m.get("_label"), c.get("_label"))
    walk("TOP", o)
    first = [x for x in names if "Primary Name" in lab(x)]; proper = rec.title_proper()
    if len(first) > 1: say.false("R a second title given as the primary one", "identified_by[Name]", first[1].get("content"))
    for x in o.get("identified_by", []): name_type(rec, say, "identified_by", x.get("content") or "", lab(x), x.get("type") == "Name")
    for x in o.get("about", []):
        if x.get("type"): subject_class(rec, say, "about", x.get("_label") or "", x["type"])
    for x in o.get("classified_as", []):
        as_genre(rec, say, "classified_as", x.get("_label") or "")
    for u in o.get("used_for", []):
        for a in u.get("carried_out_by", []):
            v = a.get("_label") or ""
            if a.get("type") == "Person" and not any(set(toks(h.parts[0][1])) <= set(toks(v)) and h.kind == "p" for h in rec.heads): say.false("E a publisher given as a person, which the source does not say", "used_for.carried_out_by", v, near(rec, v, "publisher", "printer")[:1])
    for x in o.get("language", []):
        i = x.get("id", "").rsplit("/", 1)[-1]
        if re.fullmatch(r"[a-z]{3}", i) and isonames.LANGUAGE.get(fold(x.get("_label") or ""), x.get("_label")) != i: say.false("E the identifier is that of another language than the label", "language", "%s: %s" % (i, x.get("_label")), rec.get("lang"))
    for x in o.get("subject_of", []):
        for y in x.get("digitally_carried_by", []):
            for z in y.get("access_point", []):
                u = z.get("id") or ""; key = re.sub(r"^https?://", "", u)
                if u and not re.match(r"[A-Za-z][A-Za-z0-9+.-]*:", u): say.breach("F an identifier of a thing that is no URI", "subject_of…access_point", u, "JSON-LD 1.1 and Linked Art 1.0: id is an IRI; a bare number is read as an address relative to the document")
                if not any(key and (key in f.value or f.role == "url_id" and f.value in key or f.role in ("url", "repro", "note") and key.startswith(re.sub(r"^https?://", "", f.value).rstrip("/")) and len(f.value) > 20) for f in rec.get("url", "url_id", "repro", "note") if f.value): say.false("A absent from the source: address", "subject_of…access_point", u, rec.get("url")[:2])
    p = o.get("assigned_property")
    for x in o.get("attributed_by", []):
        p = x.get("assigned_property")
        if p and ":" not in p and p not in ("about", "conceptually_part_of", "part_of", "carried_out_by", "participant", "created_by", "referred_to_by", "influenced_by", "subject_of"): say.read("attributed_by.assigned_property", p, x.get("_label"))
    for x in o.get("referred_to_by", []):
        for l in lab(x)[:1]:
            if l == "Acquisition Statement" and not near(rec, x.get("content") or "", "admin") and not re.match(r"(Donateur|Vendeur|Provenance|Mode d'acquisition|Acquis)", x.get("content") or ""): say.false("R a statement of a kind that the source does not say", "referred_to_by", l + ": " + (x.get("content") or ""), near(rec, x.get("content") or "")[:2])
    double(say, [(k, (x.get("content") or "", *sorted(map(str, lab(x))), str(x.get("type")), str(x.get("id")))) for k in ("identified_by", "referred_to_by", "about", "classified_as") for x in o.get(k, []) if x.get("content") or x.get("id")])
def identities(docs, put):
    """One identifier, one thing: over all documents, the same id is of one class and has one label; the id of a resource is its own."""
    top, seen = {}, {}
    def walk(x, a):
        if isinstance(x, list):
            for y in x: walk(y, a)
        elif isinstance(x, dict):
            i = x.get("id")
            if i and x.get("type") and x.get("_label") and "vocab.getty" not in i:
                v = (x["type"], x["_label"]); was = seen.setdefault(i, (v, a))
                if was[0][0] != v[0] and {was[0][0], v[0]} != {"Group", "Person"} or toks(was[0][1])[:1] != toks(v[1])[:1] and not set(toks(was[0][1])) & set(toks(v[1])): put("E one identifier for two things", i, "%s %s (%s) and %s %s" % (*was[0], was[1], *v), a)
            for y in x.values():
                if isinstance(y, (dict, list)): walk(y, a)
    for d in docs:
        o = d.node
        if not isinstance(o, dict): continue
        i = o.get("id")
        if i:
            if top.setdefault(i, d.ark) != d.ark: put("E one identifier for two things", i, "%s and %s" % (top[i], d.ark), d.ark)
        for k, x in o.items():
            if isinstance(x, (dict, list)): walk(x, d.ark)

# ------------------------------------------------------------ RDF: every link of the graph, by the classes of its two ends
SHAPES = {tuple(x.split()) for x in """
E1 P1 E41|E1 P1 E42|E12 P14 E39|E12 P4 E52|E12 P7 E53|E13 P140 E22|E13 P140 E7|E13 P140 F3|E13 P140 F5|E13 P140 F31|E13 P141 E21|E13 P141 E74|E13 P141 E39|E13 P177 E55|E21 P1 E41|E21 P1 E42|E21 P100i E69|E21 P67i E33|E21 P98i E67|E22 P1 E41|E22 P1 E42|E22 P108i E12|E22 P2 E55|E22 P3 LIT|E22 P67i E33
E22 P129 E55|E22 P129 E53|E22 P129 E1|E22 P129 E21|E22 P129 E74|E22 P45 E57|E22 P43 E54|E22 P128 F2|E22 P128 E33|E54 P90 LIT|E54 P91 E58|E57 P1 E41|E32 P1 E41|E32 P1 E42|E32 P71 E1|E32 P71 E4|E32 P71 E53|E32 P71 E55|E32 P71 E21|E32 P71 E74|E33 P190 LIT|E33 P2 E55|E33 P67 E1|E33 P67 E53|E33 P67 E55|E33 P67 E21|E33 P67 E74
F2 P129 E1|F2 P129 E53|F2 P129 E55|F2 P129 E21|F2 P129 E74|F2 P72 E56|F2 P2 E55|F2 P1 E41|F2 P3 LIT|F2 R76 F2|E33 P72 E56|E39 P1 E41|E39 P1 E42|E4 P1 E41|E4 P1 E42|E41 P190 LIT|E42 P190 LIT|E41 P2 E55|E42 P2 E55|E52 P82 LIT|E52 P82a LIT|E52 P82b LIT|E53 P1 E41|E53 P1 E42|E55 P1 E41|E55 P1 E42|E55 P94i E65|E1 P94i E65|E56 P1 E42|E56 P1 E41
E65 P15 E1|E65 P15 E4|E65 P15 E53|E65 P15 E55|E65 P15 E21|E65 P15 E74|E67 P4 E52|E69 P4 E52|E7 P1 E41|E7 P1 E42|E7 P14 E21|E7 P14 E39|E7 P14 E74|E7 P16 F3|E7 P2 E55|E7 P3 LIT|E7 P4 E52|E7 P67i E33|E7 P7 E53|E7 P9 E7|E74 P1 E41|E74 P1 E42|E74 P67i E33|F1 P1 E41|F1 P1 E42|F1 P2 E55|F1 R3 F2|F1 P129 E55|F1 P129 E53|F1 P129 E1
F27 P14 E21|F27 P14 E74|F27 P9 E7|F27 R16 F1|F28 P14 E21|F28 P14 E74|F28 P9 E7|F28 R17 F2|F28 R19 F1|F28 P4 E52|F28 P7 E53|F3 P1 E41|F3 P1 E42|F3 P2 E55|F3 P3 LIT|F3 P67i E33|F3 R4 F2|F3 R71 F3|F30 P14 E39|F30 P14 E21|F30 P14 E74|F30 P4 E52|F30 P7 E53|F30 P9 E7|F30 P2 E55|F30 R24 F3|F32 P14 E21|F32 P14 E39|F32 P14 E74|F32 P2 E55|F32 P4 E52|F32 P7 E53|F32 R27 F3
F31 P1 E41|F31 P1 E42|F31 P7 E53|F31 P4 E52|F31 P9 E7|F31 P2 E55|F31 P3 LIT|F31 P67i E33|F31 P14 E21|F31 P14 E74|F5 P1 E41|F5 P1 E42|F5 P2 E55|F5 P3 LIT|F5 P67i E33|F5 P108i E12|F5 P128 F2|F5 R7 F3""".replace("\n", "|").split("|") if x.strip()}
def short(u): return re.split("[/#]", u.strip("<>"))[-1]
def links(g):
    """(family, detail, node, how many) for the links that the checker has no rule for, and the literals that say a language or a type."""
    cls = {n: {c.split("_")[0] for c in ty} for n, ty in g.ty.items()}; odd = defaultdict(list)
    for s, p, o in g.t:
        q = short(p)
        if q == "type" or q == "label": continue
        k = q.split("_")[0]; b = {"LIT"} if o[:1] == '"' else cls.get(o, {"?"})
        if not any((x, k, y) in SHAPES for x in cls.get(s, {"?"}) for y in b): odd["/".join(sorted(cls.get(s, {"?"}))), k, "/".join(sorted(b))].append((s, o))
    for (a, k, b), xs in sorted(odd.items()): yield "read", "a link that the checker has no rule for", "%s %s %s" % (a, k, b), xs[0][0], len(xs), xs
    vis = [n for n, c in cls.items() if "F2" in c and "E36" in c and "E33" in c]
    if vis: yield "false", "a text that is an image too", "F2, E33 and E36", vis[0], len(vis), [(n, n) for n in vis]
DATE = {"date": r'"-?\d{4}-\d\d-\d\d(Z|[+-]\d\d:\d\d)?"', "gYear": r'"-?\d{4}"', "gYearMonth": r'"-?\d{4}-\d\d"', "dateTime": r'"-?\d{4}-\d\d-\d\dT.*"', "integer": r'"-?\d+"', "decimal": r'"-?\d+(\.\d+)?"', "string": r'".*"', "anyURI": r'".*"'}
def graph(rec, doc, say):
    g = doc.graph
    if g is None: return
    import rdf; seen = set()
    def visit(n, depth):
        if n in seen or depth > 7: return
        seen.add(n)
        for p, vs in (g.o[n] if n in g.o else {}).items():
            for v in vs:
                if v[:1] == '"':
                    m = re.match(r'("(?:[^"\\]|\\.)*")(?:@([\w-]+)|\^\^<([^>]*)>)?$', v, re.S)
                    if m and m.group(2): tongue(rec, say, short(p), m.group(2), rdf.lit(v), not ({"F3_Manifestation", "F2_Expression", "F1_Work", "E41_Appellation"} & g.ty[n]) or depth > 2)
                    if m and m.group(3) and short(m.group(3)) in DATE and not re.fullmatch(DATE[short(m.group(3))], m.group(1), re.S): say.breach("V a literal that is not of the type it states", short(p), v)
                else: visit(v, depth + 1)
    roots = [doc.node] + [c for q in ("R24_created", "R27_materialized", "P16_used_specific_object", "P140_assigned_attribute_to") for c in g.inn(doc.node, q)] + [c for e in doc.F2 for c in g.inn(e, "R17_created")]
    for r in roots: visit(r, 0)
    for n in sorted(x for x in seen if "E41_Appellation" in g.ty[x]):
        for t in g.out(n, "P72_has_language"): tongue(rec, say, "E41 P72", short(t), " ".join(x for x in [rdf.lit(v) for v in g.out(n, "P190_has_symbolic_content")] if x))
    for n in sorted(x for x in seen if g.ty[x] & {"E21_Person", "E74_Group"}):
        ns = [x for x in g.names(n) if x]; labels = [rdf.lit(v) for v in g.out(n, "label")]
        for l in labels:
            if l and not any(set(toks(l)) & set(toks(x)) for x in ns if x != l): say.false("E a label that is not the name of its entity", "rdfs:label", l, (), " / ".join(ns)[:80])
    for c in g.inn(doc.node, "P16_used_specific_object"):
        ls = [v for t in g.out(c, "P2_has_type") for v in g.names(t)]
        if not g.out(c, "P2_has_type"): say.false("E an activity that used the publication, and does not say what it is", "E7 P16", " ; ".join(v for a in g.out(c, "P14_carried_out_by") for v in g.names(a)[:1]))
        elif not any(re.search("distribut|diffus", l, re.I) for l in ls) and not any(T.LABEL[rec.fmt].get(T.label_key(l)) for l in ls): say.false("E an activity of another kind than that of the source", "E7 P2", " ; ".join(ls))
    for q, lab in (("R24_created", "F30"), ("R27_materialized", "F32")):
        for c in g.inn(doc.node, q):
            for a in g.out(c, "P14_carried_out_by"):
                v = (g.names(a) or [""])[0]
                if "E21_Person" in g.ty[a] and not any(set(toks(h.parts[0][1])) <= set(toks(v)) and h.kind == "p" for h in rec.heads): say.false("E a publisher given as a person, which the source does not say", lab + " P14", v, near(rec, v, "publisher", "printer")[:1])
            for t in g.out(c, "P2_has_type"):
                if not any(re.fullmatch(r"\d{3,4}", i or "") for i in g.ids(t)): say.read(lab + " P2", " ".join(g.names(t)))
            for p in g.out(c, "P7_took_place_at"):
                ids = [i for i in g.ids(p) if re.fullmatch(r"\d{8}", i or "")]
                if ids and not any(i in f.value for i in ids for f in rec.facts): say.false("E a place with a number that the source does not give it", lab + " P7", "%s: %s" % (" ".join(g.names(p)[:1]), ids[0]))
    for a in g.out(doc.node, "P1_is_identified_by"):
        ls = [v for t in g.out(a, "P2_has_type") for v in g.names(t)]
        if ls: name_type(rec, say, "F3 P1", " ".join(x for x in [rdf.lit(v) for v in g.out(a, "P190_has_symbolic_content")[:1]] if x), ls, "E42_Identifier" not in g.ty[a])
    for e in doc.F2 + doc.F1:
        for x in g.out(e, "P2_has_type"):
            for v in g.names(x)[:1]: as_genre(rec, say, "F2 P2", v)
    for e in doc.F2:
        for x in g.out(e, "P129_is_about"):
            k = sorted({c.split("_")[0] for c in g.ty[x]} & set(CLASS)); [subject_class(rec, say, "F2 P129", v, k[0]) for v in g.names(x)[:1] if k]
            for c in g.out(x, "P94i_was_created_by"):
                for y in g.out(c, "P15_was_influenced_by"):
                    k = sorted({c.split("_")[0] for c in g.ty[y]} & {"E53", "E55", "E4"}); v = (g.names(y) or [""])[0]; ks = kinds(rec, v)
                    if k and ks and not set(ks) & UNKNOWN_KIND and not set(ks) & CLASS[k[0]] and not (k[0] == "E55" and set(ks) <= {"title"}): say.false("E an element of a heading given as another kind", "P94i P15", "%s: %s" % (k[0], v), [f for fs in ks.values() for f in fs][:2], "the source: " + "/".join(sorted(map(str, ks))))
        for x in g.out(e, "P72_has_language"):
            i = short(x)
            if re.fullmatch(r"[a-z]{3}", i) and g.ids(x) and i not in g.ids(x): say.false("E the identifier is that of another language than the label", "P72", "%s: %s" % (i, g.ids(x)))
            for v in g.names(x): v in g.ids(x) or say.read("F2 P72 E41", v, "the name of the language %s" % i)
