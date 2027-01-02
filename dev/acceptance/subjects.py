"""Subject headings: whole, of their kind, in their own list of terms, with the authority number of the element it identifies."""
import re
from collections import Counter
from source import toks, fold
from text import judge, cover, verdict
from relations import label, LABELS, said
from idents import strip_id, ark_ok
STD = {"marc21": "MARC 21 6XX", "mods": "MODS 3.7 subject", "dc": "DCMES 1.1 subject", "linked-art": "Linked Art 1.0 about"}
KIND = {"anyname": {"person", "family", "nametitle", "corp"}, "geo": {"geo"}, "name": {"person", "family", "nametitle"}, "corp": {"corp"}, "topic": {"topic"}, "title": {"title", "nametitle"}, "genre": {"genre"}, "time": set()}
# INTERMARC keeps the headings of each list under a tag of its own; UNIMARC names the list in $2
AFNOR, RAMEAU = "AFNOR NF Z 44-081", "rameau"
IM_LIST = {"616": AFNOR, "617": AFNOR, "619": None, "620": None, "649": None}
MARC_CODE = {"ram": RAMEAU, "cdcng": AFNOR}
# the codes of MARC 21 6XX $2 (loc.gov/standards/sourcelist/subject.html) and the names of the same lists in the source
LIST_NAMES = {"fast": "Faceted application of subject terminology", "fmesh": "Liste systématique et liste permutée des descripteurs français MeSH", "gnd": "Gemeinsame Normdatei", "swd": "Schlagwortnormdatei", "gtt": "GOO-trefwoorden thesaurus",
              "rasuqam": "Répertoire d'autorités-sujet de l'UQAM", "sao": "Svenska ämnesord", "shbe": "Subject headings in business and economics", "bisacsh": "BISAC Subject Headings", "aat": "Art & architecture thesaurus", "frtav": "frTAV", "mesh": "Medical subject headings", "sears": "Sears list of subject headings",
              "larpcal": "Lista de assuntos referente ao programa de cadastramento automatizado de livros da USP", "idszbz": "Thesaurus IDS Nebis Zentralbibliothek Zürich", "idsbb": "Thesaurus IDS Basel Bern", "ram": RAMEAU, "cdcng": AFNOR}
NAMED_LIST = {fold(v): k for k, v in LIST_NAMES.items()}
def same_list(a, b):
    """One list under its code and under its name."""
    a, b = (NAMED_LIST.get(fold(x or ""), fold(x or "")) for x in (a, b)); return a == b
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
        miss = [(k, x) for k, x in vals if x and k not in ("u", "zz") and not (x.startswith("+*") and all(t in ct for t in toks(period(x)))) and (tag, k) != ("619", "z")       # 619 $z HA, Factums FN: the former file that the term is of; the BnF's UNIMARC puts it in brackets, as a qualifier
                and not all(t in ct for t in toks(x))]
        rank = (len(miss), toks(" ".join(period(x) for _, x in vals)) != toks(c.value), 0 if kind in KIND.get(c.a.get("kind"), ()) else 1)
        if best is None or rank < best[0]: best = (rank, h, miss, used)
    return best and best[1:]
def unknown(rec, c, ct, target, add, src):
    if target == "dc" and judge(c.value, ("class",), rec)[0] == "ok": return       # DCMES subject: "keywords, key phrases, or classification codes"
    m = re.match(r"([^:]{2,70}?)\s*: (.+)", c.value)        # the same after the name of its scheme, which must be that of the field
    if target == "dc" and m and said(m.group(1)) in LABELS and judge(m.group(2), ("class",), rec)[0] == "ok": label(rec, c, m.group(1), m.group(2), add, src, "DCMES 1.1 subject: classification codes"); return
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
    return [(i, Counter(t for _, v in vs for t in toks(v))) for i, vs in elements(rec, n)]
def elements(rec, n):
    out = []
    for c, v in next(s for _, _, s, m in rec.fields if m == n):
        if c == "3": out.append((v, []))
        elif out and c not in "w0123456789": out[-1][1].append((c, period(v)))
    return out
def period(v):
    """The words of a coded period: +* 1945......- 1970......+:1945-1970:"""
    m = re.search(r"^\+\*.*\+:(.*?):?$", v); return m.group(1).strip() if m and m.group(1).strip() else v
def element(rec, c, target, add, src):
    """One concept of a compound heading, stated beside the whole (CIDOC CRM P94, P15; Linked Art influenced_by): its name is that of an
    element of a heading, and the number with it identifies that element and no more."""
    ct = Counter(toks(c.value)); cid = {strip_id(i) for i in c.a.get("ids", []) if i}; std = STD.get(target, "CIDOC CRM P94, P15, P1") + "; INTERMARC/UNIMARC 6XX $3"
    if not ct: return           # $z --, in cb40347033g: the source's own
    if "Genre or Form Term" in c.a.get("kinds", ()) and judge(c.value, ("genre", "form_title"), rec)[0] == "ok": return      # the term of a genre (INTERMARC 641-648)
    whole = [(h[1], f) for h in rec.subj for f in rec.fbyn[h[1]] if f.role == "subject" and not Counter(toks(f.value)) - ct]
    if not whole: st, fs, n = judge(c.value, ("subject",), rec); verdict("partial" if st in ("ok", "multi") else st, fs, n, c, add, src, "subject element"); return
    if not cid: return
    valid(c, cid, add, rec.raw(*{n for n, _ in whole}), std); hit = [(n, vs) for n in dict.fromkeys(n for _, n, *_ in rec.subj) for i, vs in elements(rec, n) if any(strip_id(i) in x for x in cid)]
    raw = rec.raw(*{n for n, _ in hit or whole})
    if not hit: add("false", "E subject carries another authority's id", c, raw, std, str(sorted(cid))); return
    for n, vs in hit:
        left = [v for k, v in vs if k in SUBDIVISION and Counter(toks(v)) - ct]; own = Counter(t for _, v in vs for t in toks(v))
        if not left and not ct - own and vs and toks(vs[0][1]) and not Counter(toks(vs[0][1])) - ct: return
    add("false", "E authority number of one element given to another", c, raw, std, "it identifies " + " -- ".join(v for _, v in hit[0][1]))
def valid(c, cid, add, raw, std):
    for x in cid:
        if not ark_ok(x): add("false", "E ARK that is not valid, for a subject", c, raw, std + "; NOID check character", x)
def authority(rec, c, h, ct, add, raw, std):
    cid = [strip_id(i) for i in c.a.get("ids", []) if i]
    if not cid: return
    valid(c, cid, add, raw, std); own = identified(rec, h[1]); hit = [(i, e) for i, e in own if any(strip_id(i) in x for x in cid)]
    if not hit: add("false", "E subject carries another authority's id" if own else "E subject carries an id the source does not give", c, raw, std, str(cid)); return
    rest = [(k, v) for k, v in h[3] if k in SUBDIVISION and toks(v) and not Counter(toks(v)) - Counter(ct)]     # subdivisions the claim states too
    if rest and not any(not Counter(ct) - e for _, e in hit):
        add("false", "E authority number of one element given to a compound heading", c, raw, std + "; INTERMARC/UNIMARC 6XX $3", "%s identifies %s alone" % (hit[0][0], " ".join(hit[0][1])))
def old_list(rec, n):
    """INTERMARC 619: a free index term for the UNIMARC of the record (610), yet with a list ($2) or a number of a former file ($1 frBN…)."""
    return next(t == "619" and any(c in "12" for c, _ in s) for t, _, s, m in rec.fields if m == n)
def listed(rec, ids):
    """The lists that the record names for an authority number, in any heading: 15225445, Hydrographie, in 615 $2 BnF Cartes et plans and in 607 $2 AFNOR NF Z 44-081."""
    return {(IM_LIST.get(t, RAMEAU) if rec.fmt == "im" else v) for t, _, _, _, num, v in rec.subj if set(num) & set(ids)} - {None, ""}
def named_by(rec, v):
    """The lists in which the record finds a heading of these words: 615 $a Video games, once with $2 lcsh and once with $2 lcgft. They say nothing
    of the number of another list: RAMEAU's 11931301, Europe, is not the number of the heading Europe of FAST."""
    return {(IM_LIST.get(t, RAMEAU) if rec.fmt == "im" and t != "615" else voc) for t, _, _, vals, _, voc in rec.subj if toks(" ".join(x for _, x in vals)) == toks(v)} - {None, ""}
def scheme(rec, c, h, add, raw, std):
    """A term is said to come from a list of controlled terms only when the source says so, and from that list."""
    tag, n, kind, vals, ids, voc = h; lists = [x for x in [c.a.get("scheme")] + (c.a.get("vocs") or []) if x]
    if kind == "genre" and c.a.get("kind") == "genre" or not lists: return
    true = (voc or None if tag == "615" else IM_LIST[tag] if tag in IM_LIST else RAMEAU) if rec.fmt == "im" else voc or (RAMEAU if ids else None)
    for s in lists:
        s = MARC_CODE.get(s, s)
        if any(same_list(s, x) for x in listed(rec, ids) | (named_by(rec, c.value) if not c.a.get("ids") else set())): continue
        if old_list(rec, n): add("read", "R free index term that names a list or an old authority number, stated as controlled", c, raw, std, "stated list: %s" % s)
        elif tag == "615" and true is None and s == "unnamed": pass      # MARC 21 6XX second indicator 4: source not specified
        elif kind == "free" or true is None: add("false", "R uncontrolled term stated as a controlled subject", c, raw, std, "stated list: %s" % s)
        elif s != "unnamed" and not same_list(s, true): add("false", "R subject said to come from another list", c, raw, std, "stated: %s, source: %s" % (s, true))
