"""Linked Art (JSON-LD, one document or JSON lines): read each resource into claims."""
import json, re
from source import ARK, norm
from outputs import Doc, MADE, find_ark
# Getty AAT terms the Linked Art model and its vocabularies use (labels checked in the Getty's `cromulent` package)
AAT = {"300404670": "Primary Name", "300435704": "System-Assigned Number", "300417443": "ISBN", "300417430": "ISSN", "300054686": "Publishing", "300054713": "Production", "300137595": "Distributing",
       "300435452": "Physical Statement", "300435433": "Language Statement", "300435435": "Edition Statement", "300435436": "Production Statement", "300435438": "Provenance Statement", "300435439": "Acquisition Statement", "300418049": "Brief Text", "300435443": "Genre", "300435416": "Description"}
ACTIVITY = {"Publishing": ("publication", "", "publisher"), "Production": ("making", "made_", "made_by"), "Distributing": ("distribution", "dist_", "distributor")}
# the relationships of the published schemas (la/*.json) and of the JSON-LD context that an AttributeAssignment may name
RELATIONSHIPS = set("""identified_by classified_as referred_to_by equivalent representation member_of subject_of dimension subject_to format language about created_by used_for
part_of conceptually_part_of made_of current_owner current_custodian current_permanent_custodian current_location current_permanent_location held_or_supported_by shows carries
produced_by destroyed_by removed_by encountered_by modified_by changed_ownership_through represents represents_instance_of_type digitally_carries digitally_shows digitally_carried_by
digitally_shown_by digitally_available_via access_point conforms_to took_place_at timespan during after before caused_by carried_out_by participant used_specific_object
influenced_by technique carried_out participated_in contact_point residence born died formed_by dissolved_by broader motivated_by""".split())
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
    if x.get("type") == "Name": d.add("title" if "Primary Name" in ls else "title_any", x.get("content"), "identified_by[Name]", supplied=MADE.search(" ".join(ls)) and "yes")
    else: d.add({"ISBN": "isbn", "ISSN": "issn"}.get((ls or [""])[0], "id"), x.get("content"), "identified_by[Identifier]")
def agent(d, a, path, lvl, direct, texts):
    n = name(a); i = a.get("id", "")
    d.add("agent", n, path, name=n, codes=[], texts=texts, fcodes=[], ids=[y.get("content") for y in a.get("identified_by", []) if y.get("type") == "Identifier"], kind={"Person": "personal", "Group": "group"}.get(a.get("type")), as_=None, lvl=lvl, direct=direct, node=i)
def lives(d, x, k):
    """The life dates of an actor, in words, beside his reference, which has no place for them: Equicola, Mario (1470?-1525?)."""
    rs = x.get("referred_to_by", []); own = [r for r in rs if "Life Dates Statement" in labels(r)]
    for r in own: aat(d, r); d.add("life", r.get("content"), k + ".referred_to_by")
    for r in rs:
        if r in own: continue
        if k == "produced_by": aat(d, r); d.add("made_by", r.get("content"), k + ".referred_to_by", stated=True)
        else: rest(d, k, {"referred_to_by": [r]}, set())
def creation(d, x, k="created_by", what="creation"):
    lives(d, x, k)
    lvl = "expression" if what == "creation" else None
    for a in x.get("carried_out_by", []) + x.get("participant", []):
        if what == "thing" and not labels(x): d.add("object_maker", name(a), k, name=name(a), codes=[], texts=[], node=a.get("id"), stated=True, actor=True)
        else: agent(d, a, k + ".carried_out_by", lvl, not labels(x), labels(x) if lvl else [])
    for p in x.get("part", []):
        for a in p.get("carried_out_by", []): agent(d, a, k + ".part", lvl, not labels(p), labels(p))
        lives(d, p, k + ".part"); rest(d, k + ".part", p, {"referred_to_by", "carried_out_by", "classified_as", "type", "id", "_label"})
    for y in x.get("took_place_at", []): d.add(what + "_place", name(y), k, stated=True)
    for v, _ in span(d, x): d.add(what + "_date", v, k)
    if k == "produced_by": d.events.append({"kind": "thing", "strict": True, "path": "produced_by", "named": False, "name": [name(a) for a in x.get("carried_out_by", [])], "place": [name(y) for y in x.get("took_place_at", [])], "date": [v for v, _ in span_names(x)]})
    rest(d, k, x, {"referred_to_by", "carried_out_by", "participant", "took_place_at", "timespan", "part", "classified_as", "type", "id", "_label"})
def span_names(x): t = x.get("timespan") or []; return [(i.get("content"), "name") for t in (t if isinstance(t, list) else [t]) for i in t.get("identified_by", [])]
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
    kind, pre, who = ACTIVITY[act]; ev = {"kind": kind, "strict": True, "path": "used_for[%s]" % act, "named": bool(x.get("carried_out_by") or x.get("referred_to_by")), "name": [], "place": [], "date": []}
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
RELATION = {"conceptually_part_of": lambda d, a: part_of(d, a, "attributed_by[conceptually_part_of]"), "about": lambda d, a: about(d, a, "attributed_by[about]"), "part_of": lambda d, a: part_of(d, a, "attributed_by[part_of]")}
ACTORS = ("Person", "Group")
def assignment(d, x):
    """AttributeAssignment (CIDOC CRM E13): `assigned` may be any entity; `assigned_property` says what it is to the resource, "given as a
    string which resolves to a relationship in the context definition" (Linked Art core.json). Without one, an actor is one who had a
    part in the resource, in the function that the label names."""
    p = x.get("assigned_property")
    if p and ":" not in p and p not in RELATIONSHIPS: d.valid.append(("assigned_property that is no relationship of the Linked Art context", p))
    for a in x.get("assigned", []):
        if p in RELATION: RELATION[p](d, a)
        elif a.get("type") in ACTORS:
            agent(d, a, "attributed_by", None, False, list(dict.fromkeys(labels(x) or ([x["_label"]] if x.get("_label") else []))))
            if p and ":" in p: d.notes.append(("assigned_property names a term of the converter, not a relationship of the Linked Art context", p))
        else: rest(d, "attributed_by", {"assigned": a}, set())
    lives(d, x, "attributed_by"); rest(d, "attributed_by", x, {"referred_to_by", "assigned", "assigned_property", "classified_as", "type", "id", "_label"})
def statement(d, x):
    aat(d, x); ls = labels(x)
    if "Life Dates Statement" in ls: d.add("life", x.get("content"), "referred_to_by")
    elif ls and ls[0] in NOTE: d.add(NOTE[ls[0]], x.get("content"), "referred_to_by")
    else: d.add("statement", x.get("content"), "referred_to_by", kinds=ls)
def about(d, x, path="about"):
    if "created_by" in x:       # a compound heading, made of the concepts it joins: Type created_by Creation influenced_by …
        for e in x["created_by"].get("influenced_by", []): d.add("subject_element", name(e), path + ".created_by.influenced_by", ids=[i.get("content") for i in e.get("identified_by", []) if i.get("type") == "Identifier"])
    d.add("subject", name(x), path, vals=[name(x)], kind={"Place": "geo", "Person": "name", "Group": "corp"}.get(x.get("type")), ids=[i.get("content") for i in x.get("identified_by", []) if i.get("type") == "Identifier"], node=x.get("id"))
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
def part_of(d, x, path="part_of"): d.add("uniform", name(x), path, ids=[x.get("id")])      # the work it belongs to or realises
def material(d, x): d.add("material", name(x), "made_of")
def dimension(d, x):
    """A measure: its number is one the source gives in its physical description."""
    d.add("measure", str(x.get("value", "")), "dimension")
    for i in x.get("identified_by", []): d.add("extent", i.get("content"), "dimension.identified_by")
PART = {"identified_by": identified, "referred_to_by": statement, "created_by": creation, "produced_by": lambda d, x: creation(d, x, "produced_by", "thing"), "made_of": material, "dimension": dimension, "used_for": activity, "attributed_by": assignment, "about": about,
        "language": lambda d, x: d.add("lang", name(x) or x.get("id", "").rsplit("/", 1)[-1], "language", node=x.get("id")),
        "classified_as": lambda d, x: d.add("genre", name(x), "classified_as"), "part_of": part_of, "conceptually_part_of": lambda d, x: part_of(d, x, "conceptually_part_of")}
