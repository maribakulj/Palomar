"""Does a value of the output come from the source, and from which field? Token comparison, and the findings that follow from it."""
import re, difflib
from collections import Counter, defaultdict
from source import toks, fold, norm

class Finding(dict): pass
def F(level, family, el, out, src, std, note=""):
    """level: "false" (the output says what the source does not), "breach" (the output breaks the rules of its own format),
    "read" (a human must decide), "source" (the BnF's own records contradict themselves: for the cataloguers, no verdict on the converter),
    "measure" (a quality of the graph that no standard requires, counted). A loss is never a finding here: see lost.py."""
    return Finding(level=level, family=family, element=el, output=out, source=src, standard=std, note=note)

# ------------------------------------------------------------ token cover
def find(hay, nee, start=0):
    n = len(nee)
    for i in range(start, len(hay) - n + 1):
        if hay[i:i + n] == nee: return i
    return -1
def cover(ct, facts):
    """Cover the claim's tokens with whole source values, longest first. -> (facts used, uncovered tokens)"""
    free = list(ct); used = []
    for tk, f in sorted(((toks(f.value), f) for f in facts), key=lambda x: -len(x[0])):
        if not tk: continue
        i = find(free, tk)
        if i >= 0: free[i:i + len(tk)] = [None] * len(tk); used.append(f)
    return used, [t for t in free if t is not None]

IMPRINT = {"publisher", "place", "date", "distributor", "dist_place", "dist_date", "printer", "print_place", "print_date", "producer", "prod_place", "prod_date"}
ANY_NOT = {"agent_id", "function", "link_id", "subject_id", "code", "mathcode", "codeddate", "genre_code"}
def judge(value, permitted, rec):
    """-> (status, facts, note). status: ok, multi, role, truncated, altered, partial, absent"""
    ct = toks(value)
    perm = [f for r in permitted for f in rec.byrole.get(r, ())]
    if not ct:
        return ("ok", [f for f in perm if norm(f.value) == value][:1] or perm[:1], "") if perm else ("absent", [], "")
    byn = defaultdict(list)
    for f in perm: byn[(f.n, f.tag)].append(f)
    for fs in byn.values():
        u, res = cover(ct, fs)
        if not res: return "ok", u, ""
    for fs in byn.values():        # S[aint]-P[eters]b[ourg]: brackets inside a word
        u, res = cover(ct, [f._replace(value=re.sub(r"[\[\]()]", "", f.value)) for f in fs if re.search(r"\w[\[(]|[\])]\w", f.value)])
        if u and not res: return "ok", [f for f in fs if f.pos in {x.pos for x in u}], ""
    u, res = cover(ct, perm)
    if not res: return "multi", u, ""
    for f in perm:
        if find(toks(f.value), ct) >= 0: return "truncated", [f], ""
    allf = sorted((f for f in rec.facts if f.role not in ANY_NOT), key=lambda f: f.role not in IMPRINT)   # name the nearest role first
    byn = defaultdict(list)
    for f in allf: byn[(f.n, f.tag)].append(f)
    for f in allf:
        if f.role not in permitted and toks(f.value) == ct: return "role", [f], ""
    fv = fold(value)
    cand = sorted(perm, key=lambda f: -difflib.SequenceMatcher(None, fold(f.value)[:200], fv[:200], autojunk=False).quick_ratio())[:6]
    for f in cand:
        if fold(f.value) == fv: return "altered", [f], "same letters, other case, accents or spacing"
    for fs in byn.values():
        u2, res2 = cover(ct, fs)
        if not res2: return "role", [f for f in u2 if f.role not in permitted], ""
    for f in allf:
        if f.role not in permitted and len(ct) > 1 and find(toks(f.value), ct) >= 0: return "role", [f], "part of the field"
    for f in cand:
        if len(fv) > 3 and difflib.SequenceMatcher(None, fold(f.value), fv, autojunk=False).ratio() > 0.75: return "altered", [f], "near the source value, not equal"
    fct = [fold(t) for t in ct]      # the same words but for case or accents, over several subfields
    for fs in byn.values():
        x = [f for f in fs if f.role in permitted]; y = cover(fct, [f._replace(value=" ".join(fold(t) for t in toks(f.value))) for f in x])
        if y[0] and not y[1]: return "altered", [f for f in x if f.pos in {z.pos for z in y[0]}], "same letters, other case or accents"
    if u: return "partial", u, "not in the source: " + " ".join(res)
    return "absent", [], ""

FAMILY = {"absent": "A absent from the source: ", "altered": "A altered: ", "truncated": "A truncated: ", "partial": "A partly absent from the source: ", "multi": "A several source fields in one value: "}
def verdict(st, fs, n, c, add, src, what):
    """The finding for a status of judge() that is not "ok"."""
    if st == "role": add("false", "R %s taken from another role: %s" % (what, "/".join(sorted({f.role for f in fs}))), c, src(fs), note=n)
    else: add("read" if st == "multi" else "false", FAMILY[st] + what, c, src(fs), note=n)

BR = set("[]()<>"); SIGNS = set("+#@%$€£=")
INVISIBLE = re.compile("[\u200b-\u200f\u2060\ufeff\u00ad]")
def punct(c, fs, add, src, others=()):
    """Same words: are the characters between them the source's?"""
    raw = norm(INVISIBLE.sub("", c.a.get("raw") or ""))
    if any(len(toks(o.value)) > 1 and o.value in raw and all(not Counter(toks(f.value)) - Counter(toks(o.value)) for f in fs if toks(f.value) and not f.value in raw) for o in others): return     # the same title as its linking field writes it: 295 $h I. Abteilung, 410 $t … I Abteilung
    node = c.a.get("stated")      # the name of a node; the document gives the statement word for word
    if node and not any("?" in f.value for f in fs): return
    for f in fs:
        f = f._replace(value=INVISIBLE.sub("", f.value))
        if any(toks(o.value) == toks(f.value) and o.value in raw for o in others): continue     # another field says it so
        if f.value in raw or f.value.replace("*", "") in raw or f.value.strip(" .,;:/") in raw: continue
        lost = Counter(ch for ch in f.value if not ch.isalnum() and ch != " ") - Counter(ch for ch in raw if not ch.isalnum() and ch != " ")
        if set(lost) & SIGNS: add("false", "A sign of the value dropped: " + "".join(sorted(set(lost) & SIGNS)), c, src([f]), "ISBD A.3.2.9: signs of the source are transcribed"); return
        if any(o.n == x.n and o.code == "a" and x.code == "b" and toks(o.value + " " + x.value) == toks(raw) and "%s (%s)" % (o.value, x.value) in raw for o in others for x in others if o.n == x.n): return      # a key title, $a and its qualifier $b
        brackets = bool(lost) and set(lost) <= BR
        if node and brackets: continue
        fam = "A supplied-data brackets dropped" if brackets else "A query mark (uncertainty) dropped" if "?" in lost else "A punctuation changed"
        add("read", fam, c, src([f]), "ISBD A.7: square brackets mark data not taken from the source" if brackets else ""); return
