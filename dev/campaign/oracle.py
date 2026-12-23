"""Independent oracle for the scale campaign: does a conversion keep the core
of each record, in its role? Reads the raw source pages and Palomar's
published outputs (run.clj with DUMP=1) without any Palomar code.

Core elements read from the source (decision 1 of the plan): the title proper,
the main creator, the date of publication or production, the subjects.
For each element and each target, two questions:

- found:   the value (normalised) is written somewhere in the record's output;
- in role: it is written where the target says that element (a creator as
           dc:creator, MARC 100/110/111, a MODS name, a Linked Art or CRM
           production/creation actor; a title as dc:title, 245, titleInfo
           without type, an appellation of a WEMI entity; a date on a
           time-span; …).

Checked record by record: each source record is aligned with the output of
the record Palomar read from it by a key the oracle reads in the raw source
itself (the OAI header identifier, else the MARC 001, else the LIDO record
id; run.clj writes the key it kept beside each output). A value of one
record written for another record is not found, and a source record with no
output of its key is counted `unaligned` (neither found nor in role).

Where a target has no role for an element, the element is not scored in
role. A subject is in role where the target says a subject: a 6XX `$a`, a
MODS subject part or top-level genre, the heading of a node the RDF view says its Expression is
about or has as its type (P129, P2), a Linked Art `about` reference or genre
classification; its source value (the field's first `$a`) is in role when a
heading there is it or begins with it (`Hugo, Victor` in `Hugo, Victor,
1802-1885 -- Correspondence`). The RDF view's dates are in role only on a
time-span.

    python3 -I dev/campaign/oracle.py <corpus-dir> [<campaign-out-dir>]
"""
import json
import os
import re
import sys
import unicodedata

from lxml import etree

try:
    import rdflib
except ImportError:
    rdflib = None


def norm(s):
    s = unicodedata.normalize("NFC", s or "")
    s = re.sub(r"[\u0098\u009c]", "", s)          # MARC non-sorting marks
    s = re.sub(r"\s+", " ", s).strip()
    s = re.sub(r"[\s/:;,.=\[\]]+$", "", s)          # ISBD trailing punctuation
    s = re.sub(r"^[\[\s]+", "", s)
    return s.lower()


def year(s):
    m = re.search(r"(1[0-9]{3}|20[0-9]{2})", s or "")
    return m.group(1) if m else None


def local(tag):
    return tag.split("}")[-1] if isinstance(tag, str) else ""


def elements(node, name):
    return [e for e in node.iter() if local(e.tag) == name]


def text(e):
    return "".join(e.itertext())


# --- sources: record -> {"title": [...], "creator": [...], "date": [...], "subject": [...]} ---------

def marc_like(rec, title_tag, title_code, creator_tags, date_specs, subject_tags, join_m=False):
    out = {"title": [], "creator": [], "date": [], "subject": []}
    for df in elements(rec, "datafield"):
        tag = df.get("tag")
        subs = [(sf.get("code"), text(sf)) for sf in elements(df, "subfield")]
        get = lambda c: [v for k, v in subs if k == c]
        if tag == title_tag and get(title_code):
            out["title"].append(get(title_code)[0])
        if tag in creator_tags and get("a"):
            a = get("a")[0]
            if join_m and (get("m") or get("b")):
                a = "%s, %s" % (a, (get("m") or get("b"))[0])
            out["creator"].append(a)
        for t, c in date_specs:
            if tag == t:
                out["date"] += [y for y in map(year, get(c)) if y]
        if tag in subject_tags and get("a"):
            out["subject"].append(get("a")[0])
    return out


# the subject fields ADR 0075 reads (MARC21 and UNIMARC) and ADR 0078
# (INTERMARC, as the BnF documents its 6XX)
MARC21_SUBJECTS = {"600", "610", "611", "630", "647", "648", "650", "651", "653", "655"}
UNIMARC_SUBJECTS = {"600", "601", "602", "604", "605", "606", "607", "608", "610"}
INTERMARC_SUBJECTS = {"600", "601", "602", "603", "604", "605", "606", "607", "608", "610",
                      "616", "617", "619", "641", "646", "647"}


def control(rec, tag="001"):
    for c in rec:
        if local(c.tag) == "controlfield" and c.get("tag") == tag:
            return text(c).strip()
    return None


def recs_marc21(root):
    for r in elements(root, "record"):
        if any(local(c.tag) == "leader" for c in r):
            yield control(r), marc_like(r, "245", "a", {"100", "110", "111"}, [("260", "c"), ("264", "c")],
                                        MARC21_SUBJECTS)


def recs_intermarc(root):
    for r in elements(root, "record"):
        if any(local(c.tag) == "leader" for c in r):
            yield control(r), marc_like(r, "245", "a", {"100", "110"}, [("260", "d"), ("264", "d")],
                                        INTERMARC_SUBJECTS, join_m=True)


def recs_unimarc(root):
    for r in elements(root, "record"):
        if any(local(c.tag) == "leader" for c in r):
            yield control(r), marc_like(r, "200", "a", {"700", "710"}, [("210", "d"), ("214", "d")],
                                        UNIMARC_SUBJECTS, join_m=True)


def oai_records(root):
    """(header identifier, metadata element) of each live OAI-PMH record."""
    for r in elements(root, "record"):
        hs = [h for h in r if local(h.tag) == "header"]
        if not hs or hs[0].get("status") == "deleted":
            continue
        ident = [text(i).strip() for i in hs[0] if local(i.tag) == "identifier"]
        mds = [m for m in r if local(m.tag) == "metadata"]
        if ident and mds:
            yield ident[0], mds[0]


def dc_values(md):
    g = lambda n: [text(e) for e in md.iter() if local(e.tag) == n]
    return {"title": g("title")[:1], "creator": g("creator")[:1],
            "date": [y for y in map(year, g("date")) if y][:1], "subject": g("subject")}


def recs_dc(root):
    for key, md in oai_records(root):
        yield key, dc_values(md)


def lido_values(l):
    titles = [text(a) for ts in elements(l, "titleSet") for a in elements(ts, "appellationValue")][:1]
    creators, dates = [], []
    for ev in elements(l, "event"):
        types = " ".join(text(t) for et in elements(ev, "eventType") for t in elements(et, "term")).lower()
        if any(k in types for k in ("production", "herstellung", "hergestellt", "creation", "creat")):
            for ea in elements(ev, "eventActor"):
                for nas in elements(ea, "nameActorSet"):
                    av = elements(nas, "appellationValue")
                    if av:
                        creators.append(text(av[0]))
            # the event's own date, not an actor's life dates (vitalDatesActor)
            for ed in (d for edt in elements(ev, "eventDate") for d in elements(edt, "earliestDate")):
                if year(text(ed)):
                    dates.append(year(text(ed)))
    return {"title": titles, "creator": creators[:1], "date": dates[:1], "subject": []}


def recs_oai_lido(root):
    for key, md in oai_records(root):
        for l in elements(md, "lido"):
            yield key, lido_values(l)


def recs_lido(root):
    for l in elements(root, "lido"):
        ids = [text(e).strip() for e in elements(l, "lidoRecID")]
        yield (ids[0] if ids else None), lido_values(l)


READERS = {"marc21": recs_marc21, "intermarc": recs_intermarc, "unimarc": recs_unimarc,
           "oai": recs_dc, "oai-lido": recs_oai_lido, "lido": recs_lido}


# --- outputs: (all strings, {element: set of strings written in that role}) ---------------------

def xml_out(doc, roles):
    root = etree.fromstring(doc.encode("utf-8"), etree.XMLParser(recover=True, huge_tree=True))
    allv = {norm(text(e)) for e in root.iter() if isinstance(e.tag, str)}
    got = {k: set() for k in roles}
    for k, f in roles.items():
        got[k] |= {norm(v) for v in f(root)}
    return allv, got


def dc_roles():
    g = lambda n: (lambda r: [text(e) for e in elements(r, n)])
    return {"title": g("title"), "creator": g("creator"), "date": lambda r: [y for y in map(year, [text(e) for e in elements(r, "date")]) if y],
            "subject": g("subject")}


def marc_out_roles():
    def sf(r, tags, code):
        return [text(s) for df in elements(r, "datafield") if df.get("tag") in tags
                for s in elements(df, "subfield") if s.get("code") == code]
    return {"title": lambda r: sf(r, {"245"}, "a"),
            "creator": lambda r: sf(r, {"100", "110", "111"}, "a"),
            "date": lambda r: [y for y in map(year, sf(r, {"260", "264"}, "c")) if y],
            "subject": lambda r: sf(r, MARC21_SUBJECTS, "a")}


def mods_roles():
    def titles(r):
        return [text(t) for ti in elements(r, "titleInfo") if ti.get("type") is None for t in elements(ti, "title")]

    def names(r):
        return [text(p) for n in elements(r, "name") if local(n.getparent().tag) != "subject" for p in elements(n, "namePart")]

    def subjects(r):
        # a subject's parts, and a top-level genre: where MODS says a form
        top = [text(g) for g in elements(r, "genre") if local(g.getparent().tag) == "mods"]
        return top + [text(e) for s in elements(r, "subject") for e in s.iter() if isinstance(e.tag, str) and len(e) == 0]
    return {"title": titles, "creator": names,
            "date": lambda r: [y for y in map(year, [text(e) for e in elements(r, "dateIssued")]) if y],
            "subject": subjects}


CRM = "http://www.cidoc-crm.org/cidoc-crm/"


def rdf_out(doc):
    g = rdflib.Graph()
    g.parse(data=doc, format="nt")
    allv = {norm(str(o)) for o in g.objects() if isinstance(o, rdflib.Literal)}
    P1, P190, P14 = rdflib.URIRef(CRM + "P1_is_identified_by"), rdflib.URIRef(CRM + "P190_has_symbolic_content"), rdflib.URIRef(CRM + "P14_carried_out_by")
    names = lambda n: {norm(str(c)) for a in g.objects(n, P1) for c in g.objects(a, P190)}
    creators = set()
    for ev, _, actor in g.triples((None, P14, None)):
        types = {str(t) for t in g.objects(ev, rdflib.RDF.type)}
        if any(t.endswith(("F27_Work_Creation", "F28_Expression_Creation", "E12_Production", "E65_Creation")) for t in types):
            creators |= names(actor)
    # a subject is the heading of a node an Expression is about or has as
    # its type
    subjects = set()
    for p in ("P129_is_about", "P2_has_type"):
        for s, _, o in g.triples((None, rdflib.URIRef(CRM + p), None)):
            if any(str(t).endswith("F2_Expression") for t in g.objects(s, rdflib.RDF.type)):
                subjects |= names(o)
    titles, dates = set(), set()
    for s, _, t in g.triples((None, rdflib.RDF.type, None)):
        if str(t).endswith(("F1_Work", "F2_Expression", "F3_Manifestation", "E22_Human-Made_Object")):
            titles |= names(s)
        # a date is in role on a time-span: its own literals, its appellations
        if str(t).endswith("E52_Time-Span"):
            lits = [str(o) for o in g.objects(s) if isinstance(o, rdflib.Literal)] + list(names(s))
            dates |= {year(v) for v in lits if year(v)}
    return allv, {"title": titles, "creator": creators, "date": dates, "subject": subjects}


def la_out(doc):
    allv, roles = set(), {"title": set(), "creator": set(), "date": set(), "subject": set()}

    def walk(x):
        if isinstance(x, dict):
            for v in x.values():
                walk(v)
        elif isinstance(x, list):
            for v in x:
                walk(v)
        elif isinstance(x, str):
            allv.add(norm(x))
    for line in doc.splitlines():
        line = line.strip()
        if not line:
            continue
        d = json.loads(line)
        walk(d)
        for n in d.get("identified_by", []):
            if n.get("type") == "Name":
                roles["title"].add(norm(n.get("content", "")))
        for key in ("produced_by", "created_by"):
            ev = d.get(key) or {}
            for part in [ev] + ev.get("part", []):
                for a in part.get("carried_out_by", []):
                    roles["creator"].add(norm(a.get("_label", "")))
                    for n in a.get("identified_by", []):
                        roles["creator"].add(norm(n.get("content", "")))
                ts = part.get("timespan") or {}
                for k in ("begin_of_the_begin", "end_of_the_end"):
                    if year(ts.get(k)):
                        roles["date"].add(year(ts.get(k)))
                for n in ts.get("identified_by", []):
                    if year(n.get("content")):
                        roles["date"].add(year(n.get("content")))
        # a text's publication is an activity it is used for, classified as
        # publishing (Linked Art's bibliographic model), not its creation
        for act in d.get("used_for", []):
            if any(c.get("id") == "http://vocab.getty.edu/aat/300054686" for c in act.get("classified_as", [])):
                ts = act.get("timespan") or {}
                for k in ("begin_of_the_begin", "end_of_the_end"):
                    if year(ts.get(k)):
                        roles["date"].add(year(ts.get(k)))
                for n in ts.get("identified_by", []):
                    if year(n.get("content")):
                        roles["date"].add(year(n.get("content")))
        for a in d.get("about", []) + d.get("represents", []):
            roles["subject"].add(norm(a.get("_label", "")))
        # a form is a classification of the text as a genre (aat:300435443)
        for c in d.get("classified_as", []):
            if any(x.get("id") == "http://vocab.getty.edu/aat/300435443" for x in c.get("classified_as", [])):
                roles["subject"].add(norm(c.get("_label", "")))
    return allv, roles


OUTS = {"dc": lambda p: xml_out(p, dc_roles()), "marc21": lambda p: xml_out(p, marc_out_roles()),
        "mods": lambda p: xml_out(p, mods_roles()), "ntriples": rdf_out, "linked-art": la_out}


NO_ROLE = set()


def in_role(el, nv, got):
    """A subject's source value is in role when a heading written in that
    role is it or begins with it, then a space, a comma or a period."""
    if nv in got:
        return True
    return el == "subject" and any(r.startswith(nv) and r[len(nv):len(nv) + 1] in (" ", ",", ".") for r in got)


def outputs(path):
    """key -> [output, ...] of a page's dump, in record order."""
    by = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.strip():
                d = json.loads(line)
                by.setdefault(d.get("key"), []).append(d["output"])
    return by


def score(recs, by, read, to, tally, page=None, rows=None):
    """Tally each source record's core values against its own output; with
    `rows`, append one row per value checked (for a paired comparison)."""
    seen = {}
    for key, r in recs:
        i = seen.get(key, 0)
        seen[key] = i + 1
        outs = by.get(key, []) if key is not None else []
        out = outs[i] if i < len(outs) else None
        try:
            allv, roles = read(out) if out is not None else (None, None)
        except Exception:
            allv, roles = None, None
        for el, vals in r.items():
            for v in vals[:3]:
                nv = year(v) if el == "date" else norm(v)
                if not nv:
                    continue
                t = tally.setdefault((to, el), [0, 0, 0, 0])
                t[0] += 1
                row = {"page": page, "key": key, "occurrence": i, "to": to, "element": el, "value": nv}
                if allv is None:
                    t[3] += 1
                    if rows is not None:
                        rows.append(dict(row, unaligned=True))
                    continue
                found = nv in allv or (el == "date" and any(nv in x for x in allv))
                inrole = (to, el) not in NO_ROLE and in_role(el, nv, roles.get(el, ()))
                t[1] += found
                t[2] += inrole
                if rows is not None:
                    rows.append(dict(row, found=found, in_role=inrole))


def main(corpus, camp="target/campaign"):
    man = json.load(open(os.path.join(corpus, "manifest.json")))
    reader = READERS.get(man["format"])
    if reader is None:
        print("%s: no oracle reader for %s; nothing measured" % (man["source"], man["format"]))
        return
    outdir = os.path.join(camp, "out", man["source"])
    tally, rows = {}, []
    for p in man["pages"]:
        base = re.sub(r"\.[a-z]+$", "", p["file"])
        src = etree.parse(os.path.join(corpus, p["file"]), etree.XMLParser(recover=True, huge_tree=True)).getroot()
        recs = list(reader(src))
        for to, read in OUTS.items():
            f = os.path.join(outdir, "%s.%s.jsonl" % (base, to))
            if os.path.exists(f):
                score(recs, outputs(f), read, to, tally, p["file"], rows)
    res = {"source": man["source"], "rows": []}
    print("%s" % man["source"])
    print("  %-11s %-8s %7s %7s %7s %9s" % ("target", "element", "source", "found", "in role", "unaligned"))
    for (to, el), (n, found, inrole, unaligned) in sorted(tally.items()):
        row = {"to": to, "element": el, "n": n, "found": found, "unaligned": unaligned}
        if (to, el) not in NO_ROLE:
            row["in_role"] = inrole
        res["rows"].append(row)
        print("  %-11s %-8s %7d %6.1f%% %7s %9d" % (to, el, n, 100.0 * found / max(n, 1),
                                                   "—" if (to, el) in NO_ROLE else "%6.1f%%" % (100.0 * inrole / max(n, 1)),
                                                   unaligned))
    with open(os.path.join(camp, "%s.oracle.json" % man["source"]), "w") as f:
        json.dump(res, f, indent=1)
    with open(os.path.join(camp, "%s.oracle-rows.jsonl" % man["source"]), "w") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main(*sys.argv[1:])
