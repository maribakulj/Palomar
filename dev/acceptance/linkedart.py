"""Linked Art (JSON-LD, one document or JSON lines): read each resource into claims."""
import json
from source import ARK, norm
from outputs import Doc, find_ark
# Getty AAT terms the Linked Art model and its vocabularies use (labels checked in the Getty's `cromulent` package)
AAT = {"300404670": "Primary Name", "300435704": "System-Assigned Number", "300417443": "ISBN", "300417430": "ISSN", "300054686": "Publishing", "300054713": "Production", "300137595": "Distributing",
       "300435452": "Physical Statement", "300435433": "Language Statement", "300435435": "Edition Statement", "300435436": "Production Statement", "300418049": "Brief Text", "300435443": "Genre", "300435416": "Description"}
ACTIVITY = {"Publishing": ("publication", "", "publisher"), "Production": ("making", "made_", "made_by"), "Distributing": ("distribution", "dist_", "distributor")}
NOTE = {"Description": "note", "Abstract": "abstract"}
KNOWN_TOP = {"@context", "id", "type", "_label"}
ACTING = ("carried_out_by", "participant", "part", "took_place_at", "timespan")       # of a resource that is itself an activity: a performance

def read(path):
    s = open(path, encoding="utf-8").read()
    try: x = json.loads(s); items = x if isinstance(x, list) else x.get("@graph") or x.get("items") or [x]
    except ValueError: items = [json.loads(l) for l in s.splitlines() if l.strip()]
    return [resource(o) for o in items]
def resource(o):
    d = Doc(find_ark([i.get("content") for i in o.get("identified_by", []) if i.get("type") == "Identifier"]), o)
    d.add("la_type", o.get("type"), "type"); d.add("title", o.get("_label"), "_label")
    d.show = o.get("type") in ("Activity", "Event")
    if d.show: creation(d, {k: o[k] for k in ACTING if k in o}, "performance", "perf")
    for k, v in o.items():
        if k in KNOWN_TOP or d.show and k in ACTING: continue
        for x in v if isinstance(v, list) else [v]: PART.get(k, rest_of(k))(d, x)
    return d
def rest_of(k): return lambda d, x: rest(d, "", {k: x}, set())
def labels(x):
    """Labels of an entity's types; an AAT identifier must carry the label of that AAT term."""
    return [c.get("_label", "") for c in x.get("classified_as", [])]
def name(x): return ([i.get("content") for i in x.get("identified_by", []) if i.get("type") == "Name"] or [x.get("_label") or ""])[0]
def aat(d, x):
    for c in x.get("classified_as", []):
        k = c.get("id", "").rsplit("/", 1)[-1]
        if "vocab.getty.edu" in c.get("id", "") and k in AAT and AAT[k] != c.get("_label"): d.valid.append(("AAT term %s is %s" % (k, AAT[k]), c.get("_label")))
        elif "vocab.getty.edu" in c.get("id", "") and k not in AAT: d.add("unknown", c.get("_label"), "AAT term " + k)
def identified(d, x):
    aat(d, x); ls = labels(x)
    if x.get("type") == "Name": d.add("title" if "Primary Name" in ls else "title_any", x.get("content"), "identified_by[Name]")
    else: d.add({"ISBN": "isbn", "ISSN": "issn"}.get((ls or [""])[0], "id"), x.get("content"), "identified_by[Identifier]")
def agent(d, a, path, lvl, direct, texts):
    n = name(a); i = a.get("id", "")
    d.add("agent", n, path, name=n, codes=[], texts=texts, fcodes=[], ids=[y.get("content") for y in a.get("identified_by", []) if y.get("type") == "Identifier"], kind={"Person": "personal", "Group": "corporate"}.get(a.get("type")), as_=None, lvl=lvl, direct=direct, node=i)
def creation(d, x, k="created_by", what="creation"):
    lvl = "expression" if what == "creation" else None
    for a in x.get("carried_out_by", []) + x.get("participant", []): agent(d, a, k + ".carried_out_by", lvl, not labels(x), labels(x) if lvl else [])
    for p in x.get("part", []):
        for a in p.get("carried_out_by", []): agent(d, a, k + ".part", lvl, not labels(p), labels(p))
        rest(d, k + ".part", p, {"carried_out_by", "classified_as", "type", "id", "_label"})
    for y in x.get("took_place_at", []): d.add(what + "_place", name(y), k)
    for v, _ in span(d, x): d.add(what + "_date", v, k)
    rest(d, k, x, {"carried_out_by", "participant", "took_place_at", "timespan", "part", "classified_as", "type", "id", "_label"})
def span(d, x):
    t = x.get("timespan") or []; out = []
    for t in t if isinstance(t, list) else [t]:
        out += [(i.get("content"), "name") for i in t.get("identified_by", [])]
        for b in ("begin_of_the_begin", "end_of_the_end", "begin_of_the_end", "end_of_the_begin"):
            if t.get(b): d.add("date_bound", t[b], "timespan." + b)
    return out
def activity(d, x):
    """used_for: the publishing, making or distributing of the resource: one publisher, its places, its dates."""
    aat(d, x); ls = labels(x); act = next((l for l in ls if l in ACTIVITY), None); fn = [l for l in ls if l not in ACTIVITY]; path = "used_for[%s]" % "|".join(ls)
    if not act: d.valid.append(("used_for: an activity of no known type", str(x)[:80])); act = "Publishing"
    kind, pre, who = ACTIVITY[act]; ev = {"kind": kind, "strict": True, "path": "used_for[%s]" % act, "named": bool(x.get("carried_out_by")), "name": [], "place": [], "date": []}
    for a in x.get("carried_out_by", []):
        if fn: agent(d, a, path, "manifestation", False, fn)
        else: ev["name"].append(name(a)); d.add(who, name(a), path, node=a.get("id"), stated=True, actor=True)
    for r in x.get("referred_to_by", []): aat(d, r); ev["name"].append(r.get("content")); d.add(who, r.get("content"), path + ".referred_to_by", stated=True)
    for y in x.get("took_place_at", []):
        n = name(y)
        if len(n) == 2 and n.isupper(): d.add("country", n, path, node=y.get("id"))
        else: ev["place"].append(n); d.add(pre + "place", n, path, node=y.get("id"), stated=True)
    for v, _ in span(d, x): ev["date"].append(v); d.add(pre + "date", v, path + ".timespan")
    d.events.append(ev); rest(d, "used_for", x, {"carried_out_by", "took_place_at", "referred_to_by", "timespan", "classified_as", "type", "id", "_label"})
def assignment(d, x):
    for a in x.get("assigned", []): agent(d, a, "attributed_by", None, False, [x["_label"]] if x.get("_label") else [])
    rest(d, "attributed_by", x, {"assigned", "assigned_property", "type", "id", "_label"})
def statement(d, x):
    aat(d, x); ls = labels(x)
    if ls and ls[0] in NOTE: d.add(NOTE[ls[0]], x.get("content"), "referred_to_by")
    else: d.add("statement", x.get("content"), "referred_to_by", kinds=ls)
def about(d, x): d.add("subject", name(x), "about", vals=[name(x)], kind={"Place": "geo", "Person": "name", "Group": "corp"}.get(x.get("type")), ids=[i.get("content") for i in x.get("identified_by", []) if i.get("type") == "Identifier"], node=x.get("id"))
def rest(d, k, a, known):
    """Whatever this reader does not expect is claimed as unknown."""
    def walk(y, p):
        if isinstance(y, dict):
            for q, z in y.items():
                if q in ("content", "_label") or isinstance(z, (dict, list)): walk(z, p)
        elif isinstance(y, list):
            for z in y: walk(z, p)
        elif isinstance(y, str): d.add("unknown", y, p)
    for kk, v in a.items():
        if kk not in known: walk(v, "%s.%s" % (k, kk))
PART = {"identified_by": identified, "referred_to_by": statement, "created_by": creation, "used_for": activity, "attributed_by": assignment, "about": about,
        "language": lambda d, x: d.add("lang", name(x) or x.get("id", "").rsplit("/", 1)[-1], "language", node=x.get("id")),
        "classified_as": lambda d, x: d.add("genre", name(x), "classified_as"), "part_of": lambda d, x: d.add("uniform", name(x), "part_of")}
