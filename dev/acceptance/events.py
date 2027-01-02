"""Imprint statements: a publisher (distributor, printer…) keeps its own places and its own dates, in an event of its own kind."""
import re
import entity
from source import toks, fold, bare, marked, segment
LRM = "LRMoo 1.0 F30/F32"
STD = {"originInfo": "MODS 3.7 originInfo", "260": "MARC 21 260", "260$e": "MARC 21 260", "264": "MARC 21 264", "F30": LRM, "F32": LRM, "E7": "CIDOC CRM E7", "E12": "CIDOC CRM E12"}
KINDS = {None: {"publication", "production", "distribution", "manufacture", "copyright"}, "making": {"production", "manufacture"}, "thing": {"publication", "production", "manufacture"}, "F30": {"publication", "production", "copyright"}}
DISTRIBUTES = re.compile(r"^\[?(?:distribution|diffusion|diff\.|vertrieb:?)\s+(?!de\b|du\b|des\b|d'|et\b|artistique|audiovisuelle)(?-i:(?<=[a-z.:] ))(?=\S)|\b(?:distribu[iï]do|distribuita|distribuito|distribuição|vertrieb|auslieferung)\s+(?:por|da|dal|durch|bei)\b|\b(distrib|distr|diff)\b|\b(distributed|distribué|diffusé)e?s?\b[^:;]{0,30}? (by|par)\b|[\[(]\s*(distribution|diffusion|distributeur|diffuseur|distributor)\s*[\])]", re.I); MAKES_KNOWN = re.compile(r"\b(prod|éd|ed|éditeur|label)\b", re.I)
PAIRS = (("name", "place"), ("name", "date"), ("place", "date"))

def within(v, values, date=False, entity=False):
    """Is the value one of these? A date may be given as its year alone. Tōkyō and [Tokyo], in two fields 260, are one place, and one
    node in a graph; where the description is transcribed (MODS, MARC 21) each is the statement of its own field."""
    t = toks(v)
    if any(t in (toks(x), toks(bare(x))) or entity and not date and len(fold(v)) > 2 and fold(v) in (fold(x), fold(bare(x))) for x in values): return True
    return date and re.fullmatch(r"\d{4}", v) is not None and any(v in x for x in values)
def fields(ev):
    """The statements of an event: one, or those its document order separates."""
    if "items" not in ev: return [ev]
    return segment(ev["items"])
def misplaced(ev, groups, entity=False):
    """A pair (publisher and place…) that the event ties together though no statement of the source does."""
    at = {"name": "names", "place": "places", "date": "dates"}
    for a, b in PAIRS:
        for x in ev[a]:
            for y in ev[b]:
                gx = [g for g in groups if within(x, getattr(g, at[a]), a == "date", entity)]; gy = [g for g in groups if within(y, getattr(g, at[b]), b == "date", entity)]
                if gx and gy and not any(g is h for g in gx for h in gy): return x, y
    return None
def orphan(parts, groups):
    """In one originInfo, a publisher whose own place is left out stands beside the place of another one."""
    places = [p for x in parts for p in x["place"]]
    for n in (n for p in parts if not p["place"] for n in p["name"]):
        own = [p for g in groups if within(n, g.names) for p in g.places]
        if own and places and not any(within(p, places) for p in own): return n, own[0]
def joint(ev, groups, doc):
    """One event of several co-publishers: a set of actors and a set of places (CRM P14, P7), no pair. True to the source when they
    publish at the same date (an event has one time-span), nothing is added, and the statement is given word for word beside it."""
    if "items" in ev or len(ev["name"]) < 2: return False
    own = [g for g in groups if any(within(n, g.names) for n in ev["name"])]
    said = [c.value for c in doc.claims if c.el == "statement" and set(c.a["kinds"]) & {"Publication Statement", "Manufacture Statement"}]
    return len({tuple(g.dates) for g in own}) == 1 and all(any(within(p, g.places, False, True) for g in own) for p in ev["place"]) and any(all(bare(n) in s for n in ev["name"]) for s in said)
def events(rec, doc, target, add):
    if target in ("ntriples", "linked-art"): displaced(rec, doc, add)
    for ev in doc.events:
        groups = [g for g in rec.groups if g.kind in KINDS.get("F30" if ev["path"] == "F30" else ev["kind"], {ev["kind"]})]
        if all(x in rec.dates8 for p in fields(ev) for x in p["date"]): groups = [g for g in groups if g.kind != "copyright"]         # the coded date of publication (008), beside a date of copyright alone
        c = Stated(ev); std = STD.get(ev["path"], "Linked Art 1.0 Activity"); raw = rec.raw(*{g.n for g in rec.groups})
        parts = fields(ev); wrong = next((m for p in parts for m in [misplaced(p, groups, "items" not in ev)] if m), None)
        if wrong and joint(ev, groups, doc): pass
        elif wrong and any(DISTRIBUTES.search(p) for g in rec.groups for p in g.places): add("source", "G the source has a distributor in its place subfield", c, raw, std)
        elif wrong: add("false", "G statements of several publishers mixed in one " + c.path, c, raw, std, "%s is not the source's for %s" % wrong[::-1])
        elif "items" in ev and not ev.get("sequence") and orphan(parts, groups): add("false", "G publisher left beside the place of another", c, raw, std, "%s is of %s" % orphan(parts, groups))
        names = [n for p in parts for n in p["name"]]
        if rec.performance and ev["kind"] != "production" and ev.get("issued", True): add("false", "E a performance stated as a publication", c, rec.raw("265", "260", "044"), std, "INTERMARC record type v")
        if ev.get("named", True) and (ev["kind"] == "publication" or ev["path"] == "F30"): distributor(c, names, groups, add, raw, std, "items" not in ev)
        if ev.get("named", True) and ev["kind"] == "distribution": undistributed(rec, c, names, add, raw, std, "items" not in ev)
def displaced(rec, doc, add):
    """Publisher and distributor in one town (260 $a Paris $c Lusafrica $a Paris $c distrib. Lusafrica): in a graph the place belongs to the
    publication too, not to the distribution alone. Names that are more than a name stay in the statement, and are not asked for here."""
    issue = [e for e in doc.events if e["kind"] == "publication" or e["path"] == "F30"]; out = [p for e in doc.events if e["kind"] == "distribution" for p in e["place"]]
    for g in rec.groups:
        if g.kind != "publication" or any(DISTRIBUTES.search(n) for n in g.names): continue
        for e in issue:
            if not any(within(n, g.names, False, True) for n in e["name"]): continue
            for p in g.places:
                if entity.bare_name(rec, p, "place") and within(p, out, False, True) and not any(within(p, x["place"], False, True) for x in issue): add("false", "G place of the publisher given to the distributor alone", Stated(e), rec.raw(g.n), STD.get(e["path"], "Linked Art 1.0 Activity"), p); return
def distributor(c, names, groups, add, raw, std, entity=False):
    for n in names:
        said = [x for g in groups for x in g.names if within(n, [x], False, entity)]      # one company, two spellings of its name, one node
        if said and all(DISTRIBUTES.search(x) and not MAKES_KNOWN.search(x) for x in said): add("false", "G distributor, so called by the source, stated as publisher", c, raw, std, said[0])
def undistributed(rec, c, names, add, raw, std, entity=False):
    for n in names:         # one company may be both: every statement of its name counts
        said = [(g.kind, x) for g in rec.groups for x in g.names if within(n, [x], False, entity)]; kinds = {k for k, _ in said}
        if said and "distribution" not in kinds and not any(DISTRIBUTES.search(x) for _, x in said): add("false", "G %s given as distributor" % {"publication": "publisher"}.get(min(kinds), "printer or producer"), c, raw, std, n)
def fused(rec, c, add, src):
    """An actor named with the word that the source brackets to say what it does: 20th century-Fox [prod.]"""
    for f in rec.get("publisher", "distributor", "printer", "producer"):
        if toks(f.value) == toks(c.value) != toks(marked(f.value)): add("false", "E function word taken into the name of an actor", c, src([f]), "ISBD 4.3; CIDOC CRM E41"); return

class Stated:
    """An event, shown as a claim in the findings."""
    def __init__(self, ev):
        self.path = {"F30": "F30 Manifestation Creation", "F32": "F32 Item Production", "E7": "E7 Activity", "260": "field 260", "264": "field 264"}.get(ev["path"], ev["path"]); self.a = {}
        self.value = " | ".join("%s : %s, %s" % (" ; ".join(p["place"]), " ; ".join(p["name"]), " ; ".join(p["date"])) for p in fields(ev))
