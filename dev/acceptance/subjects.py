"""Subject headings: whole, of their kind, in their own list of terms, with the authority number of the element it identifies."""
from collections import Counter
from source import toks
from text import judge, cover, verdict
from idents import strip_id
STD = {"marc21": "MARC 21 6XX", "mods": "MODS 3.7 subject", "dc": "DCMES 1.1 subject", "linked-art": "Linked Art 1.0 about"}
KIND = {"anyname": {"person", "family", "nametitle", "corp"}, "geo": {"geo"}, "name": {"person", "family", "nametitle"}, "corp": {"corp"}, "topic": {"topic"}, "title": {"title", "nametitle"}, "genre": {"genre"}, "time": set()}
# INTERMARC keeps the headings of each list under a tag of its own; UNIMARC names the list in $2
AFNOR, RAMEAU = "AFNOR NF Z 44-081", "rameau"
IM_LIST = {"616": AFNOR, "617": AFNOR, "619": None, "620": None, "649": None}
MARC_CODE = {"ram": RAMEAU, "cdcng": AFNOR}
SUBDIVISION = "jxyz"

def subject(rec, c, target, add, src):
    ct = toks(c.value); std = STD.get(target, "CIDOC CRM P129")
    if not ct: return
    best = heading(rec, c, ct)
    if best is None: unknown(rec, c, ct, target, add, src); return
    h, miss, used = best; tag, n, kind, vals, ids, voc = h; raw = rec.raw(n)
    if kind == "genre" and target != "dc" and c.a.get("kind") != "genre": add("read", "R form or genre heading (608) as a subject", c, raw, std)
    quals = "gocd" if rec.fmt == "im" else "cgf"
    if any(k not in quals + "0" for k, _ in miss): add("false", "A truncated: subject heading without " + "/".join("$" + k for k, _ in miss[:3]), c, raw, std, "missing: " + "; ".join(x for _, x in miss))
    kind_of(c, kind, used, target, add, raw, std); authority(rec, c, h, ct, add, raw, std); scheme(rec, c, h, add, raw, std)
def heading(rec, c, ct):
    """The source heading the claim states: (heading, subfields left out, facts used), the most complete one first."""
    best = None
    for h in rec.subj:
        tag, n, kind, vals, ids, voc = h
        used, res = cover(ct, [f for f in rec.fbyn[n] if f.role == "subject"])
        if res or not used: continue
        miss = [(k, x) for k, x in vals if x and k not in ("u", "zz") and not all(t in ct for t in toks(x))]
        rank = (len(miss), 0 if kind in KIND.get(c.a.get("kind"), ()) else 1)
        if best is None or rank < best[0]: best = (rank, h, miss, used)
    return best and best[1:]
def unknown(rec, c, ct, target, add, src):
    u, res = cover(ct, [f for f in rec.facts if f.role in ("genre", "genre_code", "form_title", "class", "class_other", "added_title", "local")])
    if not res: add("read" if target in ("dc", "linked-art") else "false", "R subject taken from another role: " + u[0].role, c, src(u)); return
    st, fs, n = judge(c.value, ("subject",), rec); verdict(st, fs, n, c, add, src, "subject")
def kind_of(c, kind, used, target, add, raw, std):
    k = c.a.get("kind")
    if not KIND.get(k) or kind in KIND[k] or kind == "free": return
    sub = {"geo": ("y", "z"), "topic": ("x",)}.get(k, ())
    if used and all(f.code in sub for f in used): return          # one subdivision stated alone, in its own kind
    add("false" if target == "marc21" and not (k == "topic" and kind == "nametitle") else "read", "R subject kind: %s given as %s" % (kind, k), c, raw, std)

def identified(rec, n):
    """[(authority number, tokens of the element it identifies)]. $3 stands before the element; it identifies that element
    with the subdivisions that follow, up to the next $3: one number
    before the whole heading is that of the whole heading (the BnF's authority file has "Paris (France) -- Palais Garnier")."""
    subs = next(s for _, _, s, m in rec.fields if m == n); out = []
    for c, v in subs:
        if c == "3": out.append((v, [], [])); continue
        if out and c not in "w0123456789": out[-1][1].append(c); out[-1][2].append(v)
    return [(i, Counter(t for v in vs for t in toks(v))) for i, _, vs in out]
def authority(rec, c, h, ct, add, raw, std):
    cid = [strip_id(i) for i in c.a.get("ids", []) if i]
    if not cid: return
    own = identified(rec, h[1]); hit = [(i, e) for i, e in own if any(strip_id(i) in x for x in cid)]
    if not hit: add("false", "E subject carries another authority's id" if own else "E subject carries an id the source does not give", c, raw, std, str(cid)); return
    rest = [(k, v) for k, v in h[3] if k in SUBDIVISION and toks(v) and not Counter(toks(v)) - Counter(ct)]     # subdivisions the claim states too
    if rest and not any(not Counter(ct) - e for _, e in hit):
        add("false", "E authority number of one element given to a compound heading", c, raw, std + "; INTERMARC/UNIMARC 6XX $3", "%s identifies %s alone" % (hit[0][0], " ".join(hit[0][1])))
def old_list(rec, n):
    """INTERMARC 619: a free index term for the UNIMARC of the record (610), yet with a list ($2) or a number of a former file ($1 frBN…)."""
    return next(t == "619" and any(c in "12" for c, _ in s) for t, _, s, m in rec.fields if m == n)
def scheme(rec, c, h, add, raw, std):
    """A term is said to come from a list of controlled terms only when the source says so, and from that list."""
    tag, n, kind, vals, ids, voc = h; said = [x for x in [c.a.get("scheme")] + (c.a.get("vocs") or []) if x]
    if kind == "genre" and c.a.get("kind") == "genre" or not said: return
    true = (IM_LIST[tag] if tag in IM_LIST else RAMEAU) if rec.fmt == "im" else voc or (RAMEAU if ids else None)
    for s in said:
        s = MARC_CODE.get(s, s)
        if old_list(rec, n): add("read", "R free index term that names a list or an old authority number, stated as controlled", c, raw, std, "stated list: %s" % s)
        elif kind == "free" or true is None: add("false", "R uncontrolled term stated as a controlled subject", c, raw, std, "stated list: %s" % s)
        elif s not in (true, "unnamed"): add("false", "R subject said to come from another list", c, raw, std, "stated: %s, source: %s" % (s, true))
