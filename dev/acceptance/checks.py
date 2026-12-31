"""The rules. Each finding says: level ("confirmed": false by the cited standard; "read": a human must decide), family,
what the output says, what the source says. Families start with a letter: A absent/altered value, R role, E entity, V validity,
M missing, X contradiction between two publications of one record."""
import re, difflib
from collections import Counter, defaultdict
from source import toks, fold, norm, ARK
import tables as T

class Finding(dict): pass
def F(level, family, d, el, out, src, std, note=""):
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
def judge(value, permitted, rec, tag=None):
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
    best = None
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
        u, res = cover(ct, fs)
        if not res: return "role", [f for f in u if f.role not in permitted], ""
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

DC, MO, MA, LR, CR = "DCMES 1.1", "MODS 3.7", "MARC 21 Bibliographic", "LRMoo 1.0", "CIDOC CRM 7.1"
STD = {"dc": DC, "mods": MO, "marc21": MA, "ntriples": LR, "turtle": LR, "linked-art": "Linked Art 1.0"}
TITLE = ("title", "title_same", "title_diff", "title_rest", "title_other", "part_no", "part_title", "volume")
ALT = ("parallel", "parallel_other", "variant", "key_title", "abbr_title", "carto_title", "orig_title", "uniform", "form_title", "analytic_title")
NOTE = ("note", "contents", "abstract", "frequency", "numbering", "edition", "illus", "dims", "accomp", "extent", "carto_math", "resp", "repro", "variant", "music_format", "incipit",
        "technique", "qualif", "price", "duration", "url", "parallel", "orig_title", "pubno", "label", "analytic_title", "carto_title")
EXTRA = {"F2 P1 E41": ("uniform",), "F30 P7": ("prod_place",), "F30 P14": ("producer",)}   # LRMoo: a uniform title may name the Expression it controls
PERM = {  # element -> permitted roles, by the definition of the element in the target
 "title": TITLE, "title_main": ("title", "title_rest", "title_same", "parallel"), "subtitle": ("title_other", "title_same", "title_diff", "parallel", "parallel_other", "title_rest"),
 "part": ("part_no", "part_title", "volume"), "title_alt": ALT + ("title", "title_other", "title_diff"), "uniform": ("uniform",), "publisher": ("publisher",), "place": ("place",), "country": ("country",),
 "date": ("date",), "printer": ("printer",), "print_place": ("print_place",), "print_date": ("print_date",), "producer": ("producer", "publisher"), "prod_place": ("prod_place",),
 "distributor": ("distributor", "publisher"), "dist_place": ("dist_place", "place"), "dist_date": ("dist_date", "date"), "prod_date": ("prod_date",), "copyright_date": ("copyright_date", "date"), "capture_date": ("capture_date",), "date_other": ("date", "prod_date", "print_date", "date_other", "capture_date"),
 "lang": ("lang",), "lang_orig": ("lang_orig",), "lang_other": ("lang_other", "lang_orig"), "extent": ("extent", "illus", "dims", "accomp", "duration"), "illus": ("illus",), "dims": ("dims",), "accomp": ("accomp",),
 "note": NOTE, "abstract": ("abstract",), "contents": ("contents", "analytic_title", "note"), "series": ("series", "link", "link_issn", "link_isbn"), "edition": ("edition",), "class": ("class", "class_other"), "resp": ("resp",),
 "url": ("url", "url_id"), "frequency": ("frequency",), "numbering": ("numbering",), "carto_math": ("carto_math",), "music_format": ("music_format",), "gmd": ("gmd",), "label": ("label",)}
ROLE_WORD = {"printer": "printer", "printer_norm": "printer", "print_place": "place of printing", "print_date": "date of printing", "publisher": "publisher", "place": "place", "date": "date"}
ISO2MARC = dict(p.split(":") for p in "fr:fr de:gw it:it es:sp be:be ch:sz jp:ja ru:ru at:au pt:po nl:ne dk:dk se:sw no:no pl:pl ro:rm hu:hu gr:gr cn:cc br:bl ar:ag mx:mx in:ii il:is tr:tu eg:ua ma:mr dz:ae tn:ti lu:lu mc:mc fi:fi ie:ie za:sa cz:xr sk:xo bg:bu".split())
ISO2MARC_SET = {"us": "u", "gb": "k", "ca": "c", "au": "a"}

def strip_id(s):
    s = norm(s); s = re.sub(r"^(https?://(catalogue|data)\.bnf\.fr/)", "", s); s = re.sub(r"^(urn:)?(isbn|issn|ean|isni|ismn)[ :]*", "", s, flags=re.I); s = re.sub(r"^\((frpbn|uri|isni)\)", "", s, flags=re.I)
    return re.sub(r"[\s\-‐]", "", s).upper()
def isbn13(s):
    if re.fullmatch(r"\d{9}[\dX]", s):
        b = "978" + s[:9]; return b + str(-sum(int(c) * (3 if i % 2 else 1) for i, c in enumerate(b)) % 10)
    return s

def check(rec, doc, target):
    """Findings of one output record against its source record."""
    out = []; std = STD[target]
    cre = {tuple(sorted(toks(c.a["name"] or ""))) for c in doc.claims if c.el == "agent" and c.a.get("as_") == "creator"}
    for c in doc.claims:
        if c.el == "agent": c.a["also_creator"] = c.a.get("as_") != "creator" and tuple(sorted(toks(c.a["name"] or ""))) in cre
    src = lambda fs, *tags: rec.raw(*({f.n for f in fs if f.n >= 0} | {f.tag for f in fs if f.n < 0} | set(tags)))
    def add(level, fam, c, s, st=std, note=""): out.append(F(level, fam, doc, c.path, c.value, s, st, note))
    for m in doc.valid: out.append(F("confirmed", "V " + m[0], doc, "record", m[1], "", std))
    for c in doc.claims:
        el, v = c.el, c.value
        if re.search("[\x00-\x08\x0b\x0c\x0e-\x1f\x80-\x9f\ufffd]", c.a.get("raw") or ""): add("confirmed", "A control or replacement character in a value", c, repr(c.a["raw"][:80]))
        if "Ã" in v and not any("Ã" in f.value for f in rec.facts): add("confirmed", "A altered: mojibake", c, "")
        if el == "agent": agent(rec, c, target, add, src); continue
        if el in ("admin", "rights", "issuance", "form", "date_bound", "rdacontent"): 
            if el == "date_bound":
                y = re.search(r"-?\d{3,4}", v); ys = " ".join([f.value for f in rec.get("date", "date8", "prod_date", "copyright_date")])
                if y and y.group(0).lstrip("-") not in ys: add("confirmed", "A absent: date bound", c, ys)
            continue
        if el in ("id", "isbn", "issn", "isbn_bad"): ident(rec, c, add, src); continue
        if el == "subject": subject(rec, c, target, add, src); continue
        if el == "genre":
            st, fs, n = judge(v, ("genre", "form_title"), rec)
            if st == "ok" or st == "multi": continue
            if st == "role" and all(f.role in ("subject", "content", "gmd", "genre_code", "technique") for f in fs): add("read", "R genre taken from " + fs[0].role, c, src(fs)); continue
            verdict(st, fs, n, c, add, src, "genre"); continue
        if el == "ldr06":
            ct = [f.value for f in rec.get("content")]; ok = "".join(T.LDR06.get(x, "") for x in ct)
            if ok and (rec.leader[6:7] in "lm" if rec.fmt == "um" else rec.cf.get("009", " ")[:1] == "r"): ok += "mop"   # electronic or multimedia: MARC 21 m, o, p
            if ok and v == "r" and rec.fmt == "im" and rec.cf.get("009", " ")[:1] in ("o", "p"): continue   # INTERMARC 009/0 o: object, p: mixed archive
            if ok and v not in ok and rec.fmt == "um" and rec.leader[6:7] == v: add("read", "R record type copied from a source leader that contradicts its own 181", c, "%s | %s" % (rec.leader, src(rec.get("content")))); continue
            if ok and v not in ok: add("confirmed", "R record type (LDR/06) not that of the content", c, src(rec.get("content")), note="content %s calls for %s" % (ct, "/".join(ok)))
            continue
        if el == "ldr07":
            s = rec.leader[8:9] if rec.fmt == "im" else rec.leader[7:8]
            if s in "msca" and s.strip() and v != s and not (s == "a" and v == "b"): add("confirmed", "R bibliographic level (LDR/07) not that of the record", c, "leader %r" % rec.leader)
            continue
        if el == "la_type":
            ct = [f.value for f in rec.get("content")]
            if v == "LinguisticObject" and ct and "txt" not in ct: add("confirmed" if set(ct) <= {"sti", "tdf", "prm", "snd"} else "read", "R typed LinguisticObject, content is not text", c, src(rec.get("content")), "CIDOC CRM E33 / Linked Art", str(ct))
            continue
        if el == "type":
            w = {"txt": ("text", "imprim", "serial", "série", "print"), "ntm": ("music", "score", "partition", "text"), "cri": ("carto", "image", "map"), "prm": ("sound", "sonore"), "snd": ("sound", "sonore"), "spw": ("sound", "sonore"), "tdi": ("moving", "animée", "video", "film"), "sti": ("image", "fixe", "still"), "tdf": ("object", "objet", "artifact", "three")}
            ct = [f.value for f in rec.get("content")]; words = [x for k in ct for x in w.get(k, ())]
            if judge(v, ("genre", "form_title", "subject"), rec)[0] == "ok": continue   # DCMES type: "the nature or genre of the resource"
            if words and not any(x in v.lower() for x in words): add("confirmed", "R type not that of the content", c, src(rec.get("content")))
            continue
        if el == "country21" or el == "country":
            cs = [f.value.lower() for f in rec.get("country")]
            ok = any(v.lower() == x or ISO2MARC.get(x) == v or (x in ISO2MARC_SET and v.endswith(ISO2MARC_SET[x])) for x in cs)
            if not ok: add("confirmed" if cs and all(x in ISO2MARC or x in ISO2MARC_SET for x in cs) else "read", "A country is not the source's", c, src(rec.get("country"))) 
            continue
        if el in ("lang", "lang_orig", "lang_other"):
            if v.lower() in [f.value.lower() for f in rec.get(*PERM[el])]: continue
            fs = [f for f in rec.get("lang", "lang_orig", "lang_other") if f.value.lower() == v.lower()]
            if len(v) > 3 and not fs: add("read", "A language not given as a code, not checked", c, src(rec.get("lang"))); continue
            add("confirmed", "R language in another role (%s)" % fs[0].role if fs else "A absent: language", c, src(fs or rec.get("lang"))); continue
        if el in ("place_subject", "holding"): continue
        if el == "unknown":
            st, fs, n = judge(v, tuple(rec.byrole), rec)
            if st in ("absent", "partial", "altered"): add("read", "A value in an element the checker does not know, not in the source", c, "", note=n)
            else: add("read", "R element the checker does not know", c, src(fs))
            continue
        if el.endswith("date") or el == "date_other": date(rec, c, add, src); continue
        text_claim(rec, c, el, target, add, src)
    return out

LEVEL = {"absent": "confirmed", "altered": "confirmed", "truncated": "confirmed", "partial": "confirmed", "role": "confirmed", "multi": "read"}
def verdict(st, fs, n, c, add, src, what):
    if st == "role" and all(f.role in ("distributor", "dist_place", "dist_date") for f in fs): add("read", "R distribution statement given as " + what, c, src(fs)); return
    fam = {"absent": "A absent from the source: ", "altered": "A altered: ", "truncated": "A truncated: ", "partial": "A partly absent from the source: ", "multi": "A several source fields in one value: "}.get(st)
    if st == "role": fam = "R %s taken from another role: " % what; what = "/".join(sorted({f.role for f in fs}))
    add(LEVEL[st], fam + what, c, src(fs), note=n)

def text_claim(rec, c, el, target, add, src):
    v = c.value; perm = PERM.get(el)
    if perm and c.path in EXTRA: perm += EXTRA[c.path]
    if el == "place" and re.search(r"\d{4}|(1\d|20)\.\.", v) and any(f.value and set(toks(v)) <= set(toks(f.value)) for f in rec.get("place", "prod_place")): add("read", "A the source has a date in its place subfield, copied as a place", c, src(rec.get("place", "prod_place"))); return
    if perm is None: add("read", "R element the checker does not know", c, el); return
    if el == "publisher":
        if [t.lower() for t in toks(v)] in (["s", "n"], ["sn"]) and c.a.get("node"): add("confirmed", "E 'sine nomine' made an actor", c, src(rec.get("publisher")), "ISBD: [s.n.] states that no publisher is known; CIDOC CRM E39"); return
    if el == "place":
        if [t.lower() for t in toks(v)] in (["s", "l"], ["sl"]) and c.a.get("node"): add("confirmed", "E 'sine loco' made a place", c, src(rec.get("place")), "ISBD: [S.l.] states that no place is known; CIDOC CRM E53"); return
    st, fs, n = judge(v, perm, rec)
    if el in ("title", "title_main", "uniform", "publisher", "place", "note", "resp", "series", "edition", "extent") and st == "ok": punct(rec, c, fs, add, src)
    if v.startswith("urn:") and el in ("title", "agent", "place", "subject"): add("confirmed", "A internal identifier shown in place of a name or title", c, src(rec.get("title"))); return
    if st == "ok":
        if el in ("title", "title_main") and fs:
            if "*" in v: add("read", "A filing mark * left in the title", c, src(fs), "INTERMARC/UNIMARC (BnF): * marks where filing starts, it is not part of the title", "the BnF's own Dublin Core leaves it too")
            if not any(f.role == "title" for f in fs) and rec.get("title"): add("confirmed" if target in ("mods", "marc21") else "read", "R title without the title proper", c, src(fs))
            first = [f for f in fs if f.role == "title"]
            if first and len(fs) > 1 and find(toks(v), toks(first[0].value)) > 0: add("read", "A title parts in another order", c, src(fs))
            ts = [f for f in fs if f.code == "a"] 
            if target == "marc21" and ts and c.path == "245$a":
                p = ts[0].value.find("*"); i2 = c.a.get("ind", "  ")[1]
                if p > 0 and v[p:p + 1] == "*" and i2 != str(p) or p > 0 and i2 == "0": add("confirmed", "A 245 second indicator says no nonfiling characters, the source marks some", c, src(ts), "MARC 21 245 ind2", "ind2=%s, expected %d" % (i2, p))
        return
    if st == "multi" and el in ("note", "contents", "series", "extent", "title_alt"): return
    if el in ("title", "title_main") and st in ("role", "multi") or el == "title" and st == "truncated":
        st2, fs2, _ = judge(v, TITLE + ("parallel",), rec)
        if st2 == "ok":
            add("confirmed" if target in ("mods", "marc21") else "read", "A title proper merged with " + "/".join(sorted({f.role for f in fs2} - {"title"})), c, src(fs2), "MODS titleInfo/subTitle, partNumber, partName" if target == "mods" else "MARC 21 245 $b $n $p"); return
        st2, fs2, _ = judge(v, TITLE + ALT, rec)
        if st2 == "ok":
            if target != "dc": add("read", "R title taken from " + "/".join(sorted({f.role for f in fs2})), c, src(fs2))
            return
    if el == "uniform" and st == "role":
        if all(f.role in ("form_title", "orig_title") for f in fs): add("read", "R uniform title taken from " + fs[0].role, c, src(fs)); return
        st2, fs2, _ = judge(v, ("uniform", "form_title", "orig_title"), rec)
        if st2 == "ok": add("read", "R uniform title taken from " + "/".join(sorted({f.role for f in fs2} - {"uniform"})), c, src(fs2)); return
        if target in ("ntriples", "turtle"): add("read", "R the Work bears the title of the Manifestation", c, src(fs)); return
    if st == "role" and all(f.role in ("distributor", "dist_place") for f in fs): verdict(st, fs, n, c, add, src, el); return
    if el in ("publisher", "producer"):
        ct = Counter(toks(v))
        hs = [h for h in rec.heads if toks(h.name()) and not Counter(toks(h.name())) - ct]
        for h in hs:
            if not ct - Counter(toks(" ".join(x for _, x in h.parts + h.quals))):
                lv = {T.level(rec.fmt, k) for k in h.codes}
                pub = lambda k: k in (("3250", "3210", "3190", "3260", "3990", "3160", "3170", "3150") if rec.fmt == "im" else ("650", "310", "160", "630"))
                if any(pub(k) for k in h.codes): return
                if "manifestation" in lv and c.path.startswith("F30"): add("read", "R manifestation-level agent on F30", c, rec.raw(h.n), note=str(h.codes)); return
                add("confirmed", "R publisher taken from another role: agent " + ",".join(h.codes), c, rec.raw(h.n)); return
    if el == "place" and st == "role" and all(f.role == "address" for f in fs): add("read", "R place carries the address", c, src(fs)); return
    if el == "note" and st == "role" and all(f.role in ("holding", "local", "oldid") for f in fs): add("read", "R copy-level data as a bibliographic note", c, src(fs)); return
    verdict(st, fs, n, c, add, src, el)

BR = set("[]()<>")
def punct(rec, c, fs, add, src):
    """Same words: are the characters between them the source's?"""
    raw = norm(c.a.get("raw"))
    for f in fs:
        if f.value in raw or f.value.replace("*", "") in raw or f.value.strip(" .,;:/") in raw: continue
        lost = Counter(ch for ch in f.value if not ch.isalnum() and ch != " ") - Counter(ch for ch in raw if not ch.isalnum() and ch != " ")
        fam = "A supplied-data brackets dropped" if lost and set(lost) <= BR else "A query mark (uncertainty) dropped" if "?" in lost else "A punctuation changed"
        add("read", fam, c, src([f]), "ISBD 0.7/A.7: square brackets mark data not taken from the source" if set(lost) <= BR else ""); return

def date(rec, c, add, src):
    v, el = c.value, c.el; perm = PERM.get(el, ("date",))
    if c.path[:3] == "F30": perm += ("prod_date",)   # LRMoo F30 covers the making of an unpublished manifestation too
    fs = rec.get(*perm)
    st, u, n = judge(v, perm, rec); ys = re.findall(r"\d{4}", v)
    if st == "ok":
        s = " ".join(f.value for f in u)
        if "?" in s and "?" not in norm(c.a.get("raw")): add("confirmed", "A date: uncertainty dropped", c, src(u), "ISBD 4.4"); return
        punct(rec, c, u, add, src); return
    allv = " ".join(f.value for f in fs); y8 = [f.value for f in rec.get("date8")]
    if ys and re.fullmatch(r"[\d\s\-/?~\[\].]+", v):
        have = set(re.findall(r"\d{4}", allv)) | set(y8)
        have |= {y[:-2] + e for y, e in re.findall(r"(\d{4})[-/](\d{2})(?!\d)", allv)}
        if all(y in have for y in ys):
            if any(u in allv for u in "?[") and not any(u in v for u in "?~["): add("read", "A date: supplied or uncertain date given as a plain year", c, src(fs))
            elif not all(y in allv for y in ys) : pass
            if re.search(r"\d{4}\s*-", allv) and len(ys) == 1 and "-" not in v and "/" not in v: add("read", "A date: range reduced to one year", c, src(fs))
            return
    if st == "role" or (ys and not st == "altered"):
        rs = [f for f in rec.facts if f.role in ("print_date", "prod_date", "capture_date", "dist_date", "copyright_date", "date_other", "date") and f.role not in perm and (toks(f.value) == toks(v) or (ys and all(y in f.value for y in ys)))]
        if rs and rs[0].role == "dist_date": add("read", "R distribution statement given as date", c, src(rs)); return
        if rs: add("confirmed", "R date taken from another role: " + rs[0].role, c, src(rs), note="expected roles: " + ", ".join(perm)); return
    verdict(st, u, n, c, add, src, el if el != "date" else "date")

def ident(rec, c, add, src):
    s = strip_id(c.value); el, ty = c.el, (c.a.get("type") or "").lower()
    eq = lambda f: strip_id(f.value) == s or isbn13(strip_id(f.value)) == s or (len(s) > 6 and strip_id(f.value) == s)
    if c.a.get("qual") and "isbn" in str(c.a["qual"]).lower(): el = "isbn"
    roles = {"isbn": ("isbn",), "issn": ("issn", "issnl"), "isbn_bad": ("badid",)}.get(el) or {"ismn": ("ismn",), "ean": ("ean",)}.get(ty)
    fs = [f for f in rec.facts if f.role in ("recno", "ark", "isbn", "issn", "issnl", "ismn", "ean", "pubno", "natbib", "extid", "oldid", "badid", "link_issn", "link_isbn", "link_id", "url", "url_id", "repro") and eq(f)]
    if not fs:
        near = [f for f in rec.facts if f.role in ("recno", "ark", "isbn", "issn", "ismn", "ean", "pubno", "natbib", "extid") and difflib.SequenceMatcher(None, strip_id(f.value), s, autojunk=False).ratio() > .8]
        cov = judge(c.value, ("pubno", "label", "extid", "natbib", "qualif"), rec)
        if cov[0] == "ok": return
        add("confirmed", "A altered: identifier" if near else "A absent from the source: identifier", c, src(near)); return
    if c.path == "024$a" and all(f.role in ("isbn", "issn", "issnl") for f in fs): add("confirmed", "R ISBN or ISSN written in 024, not in 020 / 022", c, src(fs), "MARC 21 024: a number that cannot be accommodated in another field (020, 022)"); return
    if c.path == "identifier" and not ty and any(f.role in ("isbn", "issn", "issnl", "ismn", "ean") for f in fs): add("read", "R standard number without its type", c, src(fs), "MODS identifier@type")
    if roles and not any(f.role in roles or (el == "isbn" and f.role == "ean" and s[:3] in ("978", "979")) for f in fs):
        add("confirmed", "R identifier typed %s is a %s" % (el if el != "id" else ty, fs[0].role), c, src(fs)); return
    if not roles and all(f.role in ("link_issn", "link_isbn", "link_id") for f in fs): add("confirmed", "R identifier of another resource given to this one", c, src(fs)); return
    if all(f.role == "badid" for f in fs) and not c.a.get("invalid") and el != "isbn_bad": add("confirmed", "R cancelled or erroneous identifier given as valid", c, src(fs)); return
    if el == "id" and all(f.role == "oldid" for f in fs): add("read", "R internal number of an older catalogue as identifier", c, src(fs))

SKIND = {"anyname": {"person", "family", "nametitle", "corp"}, "geo": {"geo"}, "name": {"person", "family", "nametitle"}, "corp": {"corp"}, "topic": {"topic"}, "title": {"title", "nametitle"}, "genre": {"genre"}, "time": set()}
def subject(rec, c, target, add, src):
    ct = toks(c.value); best = None; std = {"marc21": "MARC 21 6XX", "mods": "MODS subject"}.get(target, "")
    if not ct: return
    for tag, n, kind, vals, ids, voc in rec.subj:
        fs = [f for f in rec.fbyn[n] if f.role == "subject"]
        u, res = cover(ct, fs)
        if not res and u:
            miss = [(k, x) for k, x in vals if x and k not in ("u", "zz") and not all(t in ct for t in toks(x))]
            sc = (len(miss), 0 if c.a.get("kind") and kind in SKIND.get(c.a["kind"], ()) else 1)
            if best is None or sc < best[0]: best = (sc, tag, n, kind, miss, ids, u)
    if best is None:
        fs = [f for f in rec.facts if f.role in ("genre", "genre_code", "form_title", "class", "class_other", "carto_title", "local")]
        u, res = cover(ct, fs)
        if not res: add("read" if target in ("dc", "linked-art") else "confirmed", "R subject taken from another role: " + u[0].role, c, src(u)); return
        st, fs, n = judge(c.value, ("subject",), rec); verdict(st, fs, n, c, add, src, "subject"); return
    (_, tag, n, kind, miss, ids, u) = best; raw = rec.raw(n)
    if kind == "genre" and target != "dc" and c.a.get("kind") not in ("genre",): add("read", "R form or genre heading (608) as a subject", c, raw, std)
    q = "gocd" if rec.fmt == "im" else "cgf"
    if miss: add("read" if all(k in q + "0" for k, _ in miss) else "confirmed", "A truncated: subject heading without " + "/".join("$" + k for k, _ in miss[:3]), c, raw, std, "missing: " + "; ".join(x for _, x in miss))
    k = c.a.get("kind")
    if k in SKIND and SKIND[k] and kind not in SKIND[k] and kind != "free":
        lead = [f for f in u if f.pos <= 1 or f.code == "a"]
        other = {"geo": ("y",), "topic": ("x",)}.get(k, ())
        if not (c.a.get("vals") and u and all(f.code in other for f in u)): add("confirmed" if target == "marc21" and not (k == "topic" and kind == "nametitle") else "read", "R subject kind: %s given as %s" % (kind, k), c, raw, std)
    cid = [strip_id(i) for i in c.a.get("ids", []) if i]
    if cid and ids and not any(strip_id(i) in x for x in cid for i in ids): add("confirmed", "E subject carries another authority's id", c, raw, std, str(cid))

def agent(rec, c, target, add, src):
    name = c.a["name"] or ""; nt = Counter(toks(name)); std = STD[target]
    if not nt: add("read", "A agent without a name", c, ""); return
    cand = []
    for h in rec.heads:
        req = Counter(toks(h.name())); allt = Counter(toks(" ".join(v for _, v in h.parts + h.quals)))
        extra, miss = nt - allt, req - nt
        first = toks(h.parts[0][1])
        if not extra and all(nt[t] for t in first): cand.append((sum(miss.values()), h, miss))
    if not cand:
        st, fs, n = judge(name, ("agent",), rec)
        if st == "ok": st, fs = "altered", [f for f in fs]
        if st == "absent":
            full = [h for h in rec.heads if len(Counter(toks(h.name())) & nt) >= max(1, sum(Counter(toks(h.name())).values()) - 1)]
            near = sorted(rec.heads, key=lambda h: -difflib.SequenceMatcher(None, fold(h.name()), fold(name), autojunk=False).ratio())
            if near and difflib.SequenceMatcher(None, fold(near[0].name()), fold(name), autojunk=False).ratio() > .75: add("confirmed", "A altered: agent name", c, rec.raw(near[0].n), std); return
        if st == "role" and all(f.role in ("resp",) for f in fs): add("read", "R agent made from the statement of responsibility", c, src(fs)); return
        if st == "role": add("confirmed", "R agent taken from another role: " + "/".join(sorted({f.role for f in fs})), c, src(fs), std); return
        verdict(st, fs, n, c, add, src, "agent name"); return
    m0 = min(m for m, _, _ in cand); hs = [h for m, h, _ in cand if m == m0]; raw = rec.raw(*[h.n for h in hs])
    ids = [strip_id(i) for i in c.a.get("ids", []) if i]
    if ids:
        byid = [h for h in hs if any(strip_id(i) in x for x in ids for i in h.ids)]
        if byid: hs = byid; raw = rec.raw(*[h.n for h in hs])
        elif any(h.ids for h in hs): add("confirmed", "E agent carries another authority's id", c, raw, std, str(ids)); 
    if m0:
        ms = next(x for m, h, x in cand if m == m0)
        add("confirmed", "A truncated: agent name", c, raw, std, "missing: " + " ".join(ms))
    ds = [norm(x) for x in c.a.get("dates", []) if x]
    if ds and not any(toks(d) == toks(x) for d in ds for h in hs for x in h.dates + [v for _, v in h.quals]): add("confirmed", "A altered: agent dates", c, raw, std, str(ds))
    kind = c.a.get("kind"); hk = {"p": "personal", "c": "corporate"}
    if kind in ("personal", "corporate") and all(hk[h.kind] != kind for h in hs) and not any(h.tag in T.FAMILY_TAGS and rec.fmt == "um" for h in hs): add("confirmed", "E a %s given as %s" % (hk[hs[0].kind], kind), c, raw, std)
    codes = [k for h in hs for k in h.codes]; main = any(h.main for h in hs)
    # relator codes
    for r in c.a.get("codes", []):
        if r in ("cre", "ctb"): continue
        ok = [T.rel_ok(rec.fmt, k) for k in codes]
        if not codes: add("read", "R function stated, the source heading has none", c, raw, std, r); continue
        if any(o and r in o for o in ok):
            u = {T.certainty(rec.fmt, k) for k, o in zip(codes, ok) if o and r in o}
            if u and None not in u: add("confirmed" if "prétendu" in u else "read", "R doubtful attribution (%s) given as certain" % sorted(u)[0], c, raw, "BnF référentiel des fonctions; MARC relators dub/att", "%s from %s" % (r, codes))
        elif any(o is None for o in ok): add("read", "R function code unknown to the checker", c, raw, std, "%s from %s" % (r, codes))
        elif r in ("oth", "asn"): continue
        else: add("confirmed", "R wrong function: %s for %s" % (r, ",".join(sorted(set(codes)))), c, raw, "MARC relators; BnF référentiel des fonctions")
    # creator / contributor
    as_ = c.a.get("as_"); sec = codes and all(T.secondary(rec.fmt, k) for k in codes)
    if as_ == "creator" and sec and target in ("dc", "mods") or (as_ == "creator" and target == "marc21" and sec and not main):
        lv = {T.level(rec.fmt, k) for k in codes}
        add("confirmed" if not main or lv <= {"item", "manifestation"} else "read", "R %s written creator" % ("/".join(sorted({"item": "former owner or copy agent", "manifestation": "publisher or printer"}.get(x, "secondary contributor") for x in lv))), c, raw, {"dc": DC + ": creator is the entity primarily responsible for making the resource", "mods": MO + " role creator", "marc21": "MARC 21 1XX main entry"}[target], ",".join(codes))
    if as_ == "contributor" and target == "dc" and codes and {T.level(rec.fmt, k) for k in codes} <= {"manifestation"}: add("read", "R publisher or printer heading written contributor", c, raw, DC + ": publisher is its own element", ",".join(codes))
    if as_ == "contributor" and main and any(T.authorial(rec.fmt, k) for k in codes) and not c.a.get("also_creator"): 
        add("confirmed" if any(h.tag in ("100", "110", "700", "710") for h in hs) else "read", "R main author written contributor" if any(h.tag in ("100", "110", "700", "710") for h in hs) else "R co-author (UNIMARC 701/711, equal responsibility) written contributor", c, raw, DC, "the BnF's own Dublin Core does so too")
    # the level of the event in RDF / Linked Art
    lvl = c.a.get("lvl")
    if lvl and codes:
        have = {T.level(rec.fmt, k) for k in codes}
        if lvl in ("expression", "work") and "expression" not in have: add("confirmed", "E %s-level agent on the creation of the %s" % ("/".join(sorted(have)), lvl), c, raw, LR + " F27/F28/F30", ",".join(codes))
        elif lvl == "work" and not any(T.authorial(rec.fmt, k) or not T.secondary(rec.fmt, k) for k in codes): add("confirmed", "E contributor to the expression on the creation of the Work", c, raw, LR + " F27", ",".join(codes))
        elif lvl == "manifestation" and "manifestation" not in have: add("confirmed", "E expression-level agent on the creation of the Manifestation", c, raw, LR + " F30", ",".join(codes))

# ------------------------------------------------------------ entities shared by several records
def shared(g, docs, recs):
    out = []; M = defaultdict(list); W = defaultdict(list); A = defaultdict(list); P = defaultdict(list)
    for d in docs:
        if d.ark not in recs: continue
        for e in d.F2: M[e].append(d)
        for w in set(d.F1): W[w].append(d)
        for c in d.claims:
            if c.a.get("node") and c.el == "place": P[c.a["node"]].append((d, c))
            elif c.a.get("node") and c.el in ("agent", "publisher"): A[c.a["node"]].append((d, c))
    def key(r):
        u = r.get("uniform"); t = [f for f in (u or r.get("title")) if f.code == "a"]
        return fold(t[0].value) if t else "", {i for h in r.heads if h.main for i in h.ids}
    for lab, X in (("Expression", M), ("Work", W)):
        for n, ds in X.items():
            if len(ds) < 2: continue
            ks = [key(recs[d.ark]) for d in ds]; r0 = ds[0]
            diff = len({k[0] for k in ks}) > 1; au = [k[1] for k in ks if k[1]]; dis = any(not (a & b) for a in au for b in au)
            ev = " ⏎ ".join("%s: %s" % (d.ark, recs[d.ark].raw("145", "144", "500", "245", "200", "100", "700")) for d in ds[:3])
            out.append((r0.ark, F("confirmed" if dis or (diff and not au) else "read", "E records sharing one %s%s" % (lab, " with other titles or authors" if diff or dis else ""), None, n, " / ".join(d.ark for d in ds[:6]), ev, LR + " F1/F2", "%d records" % len(ds))))
    for n, xs in A.items():
        if len({d.ark for d, _ in xs}) < 2: continue
        idsets = []
        for d, c in xs:
            r = recs[d.ark]; nt = Counter(toks(c.value))
            for h in r.heads:
                if Counter(toks(h.name())) == nt and h.ids and h.tag: idsets.append((h.ids[0], d.ark))
        if len({i for i, _ in idsets}) > 1 and not g.ids(n):
            out.append((xs[0][0].ark, F("confirmed", "E two authorities merged in one actor by name", None, n, xs[0][1].value, str(idsets[:4]), CR + " E39", "")))
    for n, xs in P.items():
        cs = {f.value.lower() for d, c in xs for f in recs[d.ark].get("country")[:1] if f.value.lower() not in ("xx", "oo", "zz", "xb", "xc", "xd")}
        if len(cs) > 1 and toks(xs[0][1].value): out.append((xs[0][0].ark, F("read", "E one place node for records of several countries", None, n, xs[0][1].value, "countries: %s; %s" % (sorted(cs), " ".join(sorted({d.ark for d, _ in xs})[:6])), CR + " E53", "")))
    return out

# ------------------------------------------------------------ what is lost
def missing(rec, doc, target):
    """[(element, value, source keys, state)] state: kept, elsewhere, altered, missing"""
    cl = doc.claims if doc else []; idx = defaultdict(list)
    for c in cl: idx[c.el].append(toks(c.value))
    alltok = [toks(c.value) for c in cl]; allfold = None
    def state(v, els):
        t = toks(v)
        if not t: return None
        for e in els:
            if any(find(x, t) >= 0 for x in idx[e]): return "kept"
        if any(find(x, t) >= 0 for x in alltok): return "elsewhere"
        nonlocal allfold
        if allfold is None: allfold = [fold(c.value) for c in cl]
        fv = fold(v)
        return "altered" if len(fv) > 3 and any(fv in x for x in allfold) else "missing"
    out = []; k = lambda f: "f%s_%s" % (f.tag, f.code) if f.code else "f" + f.tag
    def items(name, roles, els, flt=lambda f: True, first=False):
        seen = set()
        for f in rec.get(*roles):
            if not flt(f) or f.value in seen: continue
            seen.add(f.value); s = state(f.value, els)
            if s: out.append((name, f.value, (k(f),), s))
            if first and s: break
    TT = ("title", "title_main", "title_alt", "uniform")
    items("title proper", ("title",), TT[:3], first=True)
    items("subtitle", ("title_other",), TT + ("subtitle",)); items("part number or title", ("part_no", "part_title"), TT + ("subtitle", "part"))
    items("parallel title", ("parallel",), TT + ("subtitle",)); items("variant title", ("variant",), TT + ("subtitle", "note"))
    items("uniform title", ("uniform",), TT, lambda f: f.code == "a"); items("form title (143/503)", ("form_title",), TT + ("genre",), lambda f: f.code == "a")
    items("statement of responsibility", ("resp",), ("resp", "title", "note"))
    ags = [(c, Counter(toks(c.a["name"] or ""))) for c in cl if c.el == "agent"] + [(c, Counter(toks(c.value))) for c in cl if c.el == "publisher"]
    seen = set()
    for i, h in enumerate(rec.heads):
        key = (h.name(), tuple(h.codes))
        if key in seen: continue
        seen.add(key); req = Counter(toks(h.name()))
        if not req: continue
        hit = [c for c, n in ags if not req - n]
        nm = "main author (100/110; 700/710)" if h.tag in (("100", "110") if rec.fmt == "im" else ("700", "710")) else "publisher/printer heading" if h.codes and all(T.level(rec.fmt, x) == "manifestation" for x in h.codes) else "copy-level agent" if h.codes and all(T.level(rec.fmt, x) == "item" for x in h.codes) else "other named agent"
        keys = tuple("f%s_%s" % (h.tag, c) for c, _ in h.parts[:1])
        s = "kept" if hit else state(h.name(), ()) or "missing"
        out.append((nm, h.name(), keys, s))
        if hit:
            okc = any(any(r in (T.rel_ok(rec.fmt, x) or ()) for x in h.codes for r in c.a.get("codes", [])) for c in hit) or any(fold(t) for c in hit for t in c.a.get("texts", []) if t.lower() not in ("creator", "contributor"))
            if h.codes: out.append(("function of a kept agent", h.name() + " " + ",".join(h.codes), ("f%s_4" % h.tag,), "kept" if okc else "missing"))
            if h.dates: out.append(("life dates of a kept agent", h.dates[0], ("f%s_%s" % (h.tag, "d" if rec.fmt == "im" else "f"),), "kept" if any(find(toks(c.value + " " + " ".join(c.a.get("dates", []))), toks(h.dates[0])) >= 0 for c in hit) else "missing"))
            if h.ids: out.append(("authority id of a kept agent", h.ids[0], ("f%s_3" % h.tag,), "kept" if any(strip_id(x) in strip_id(i) for x in h.ids for c in hit for i in c.a.get("ids", [])) else "missing"))
    nosn = lambda f: [t.lower() for t in toks(f.value)] not in (["s", "n"], ["s", "l"])
    items("publisher", ("publisher",), ("publisher",), nosn); items("place of publication", ("place",), ("place", "country"), nosn)
    ds = rec.get("date")
    for f in ds[:1] if ds else []:
        ys = re.findall(r"\d{4}", f.value); s = state(f.value, ("date", "date_other", "prod_date", "dist_date"))
        if s and s != "kept" and ys and any(ys[0] in c.value for c in cl if c.el in ("date", "date_other", "prod_date", "dist_date")): s = "kept"
        if s: out.append(("date of publication", f.value, (k(f),), s))
    if not ds and rec.dates8: out.append(("date (coded only: 008/100)", rec.dates8[0], ("f008" if rec.fmt == "im" else "f100_a",), "kept" if any(rec.dates8[0] in c.value for c in cl if "date" in c.el) else "missing"))
    items("printer", ("printer",), ("printer",), nosn)
    for r, nm, els in (("lang", "language", ("lang",)), ("lang_orig", "language of the original", ("lang_orig", "lang_other")), ("country", "country", ("country", "country21"))):
        vs = {f.value: k(f) for f in rec.get(r) if f.value.lower() not in ("und", "zxx", "xx", "mul", "oo", "|||", "ooo")}
        for v, kk in vs.items(): out.append((nm, v, (kk,), "kept" if any(c.value.lower().startswith(v.lower()) or (r == "country" and ISO2MARC.get(v) == c.value) for c in cl if c.el in els) else "missing"))
    items("extent", ("extent",), ("extent",)); items("dimensions", ("dims",), ("extent", "dims")); items("illustration, accompanying material", ("illus", "accomp"), ("extent", "illus", "accomp", "dims"))
    ids = [strip_id(c.value) for c in cl if c.el in ("id", "isbn", "issn")]; idall = [strip_id(c.value) for c in cl]
    for r, nm in (("ark", "ARK"), ("recno", "record number"), ("isbn", "ISBN"), ("issn", "ISSN"), ("ismn", "ISMN"), ("ean", "EAN"), ("pubno", "publisher number")):
        fs = rec.get(r)[:1] if r == "ark" else rec.get(r)
        for v, f in {strip_id(f.value): f for f in fs}.items():
            out.append((nm, f.value, (k(f),), "kept" if any(v in i or isbn13(v) in i for i in ids) else "elsewhere" if any(v in i for i in idall) else "missing"))
    subs = [(Counter(toks(c.value))) for c in cl if c.el in ("subject", "genre", "type")]
    for tag, n, kind, vals, sid, voc in rec.subj:
        q = "gocd" if rec.fmt == "im" else ""
        need = Counter(t for c, v in vals for t in toks(v)); lead = Counter(toks(vals[0][1]))
        s = "kept" if any(not need - x for x in subs) else "truncated" if any(not lead - x for x in subs) else state(vals[0][1], ()) or "missing"
        out.append(("form/genre heading (608)" if kind == "genre" else "subject heading (6XX)", " -- ".join(v for _, v in vals), ("f%s_a" % tag,), s))
    items("genre (640s)", ("genre",), ("genre", "subject", "type"), lambda f: f.tag != "608")
    items("series", ("series",), ("series",), lambda f: f.code == "a"); items("edition", ("edition",), ("edition",), lambda f: f.code == "a")
    items("notes (3XX)", ("note",), ("note", "contents", "abstract")); items("contents, tracks", ("contents",), ("contents", "note"), lambda f: f.code in "at"); items("abstract", ("abstract",), ("abstract", "note"))
    items("scale, projection", ("carto_math",), ("carto_math", "note")); items("numbering of serials", ("numbering",), ("numbering", "note")); items("classification", ("class",), ("class",))
    items("host or related record", ("link",), ("series",), lambda f: f.code == "t"); items("link to digital copy", ("url",), ("url", "id"))
    ct = [f.value for f in rec.get("content")]
    if ct: out.append(("type of resource", ct[0], ("f051_a" if rec.fmt == "im" else "f181_c",), "kept" if any(c.el in ("type", "ldr06") for c in cl) else "missing"))
    return out

# ------------------------------------------------------------ two outputs of one record
def summary(doc):
    s = defaultdict(set)
    for c in doc.claims:
        if c.el in ("title", "title_main") and not c.value.startswith("urn:"): s["title"].add(fold(c.value))
        elif c.el == "agent": s["agent"].add(frozenset(fold(x) for x in toks(c.a["name"] or "") if x)); 
        elif c.el == "date": s["year"] |= set(re.findall(r"\d{4}", c.value))
        elif c.el in ("lang", "isbn", "publisher", "place", "ldr06", "ldr07", "la_type"): s[c.el].add(fold(c.value))
        if c.el == "agent":
            k = frozenset(fold(x) for x in toks(c.a["name"] or ""))
            if c.a.get("as_"): s["as:" + str(sorted(k))].add(c.a["as_"])
            for r in c.a.get("codes", []): s["rel:" + str(sorted(k))].add(r)
    return s
def contradictions(a, b, recA, recB, target):
    """Same record, two source formats."""
    A, B, out = summary(a), summary(b), []
    def bad(level, what, x, y, *tags): out.append(F(level, "X INTERMARC and UNIMARC outputs differ: " + what, a, what, "from INTERMARC: %s | from UNIMARC: %s" % (x, y), "IM %s | UM %s" % (recA.raw(*tags[0]), recB.raw(*tags[1])), "same record, two BnF publications"))
    bag = lambda d: [Counter(fold(x) for x in toks(t)) for t in a_title(d) if not t.startswith("urn:")]
    if A["title"] and B["title"] and not any(not x - y or not y - x for x in bag(a) for y in bag(b)): bad("confirmed", "title", A["title"], B["title"], ("245", "243"), ("200",))
    elif A["title"] and B["title"] and not A["title"] & B["title"]: bad("read", "title (one longer)", a_title(a), a_title(b), ("245", "243"), ("200",))
    if A["year"] and B["year"] and not A["year"] & B["year"]: bad("confirmed", "date", A["year"], B["year"], ("260", "261", "008"), ("210", "214", "100"))
    for k in ("lang", "isbn", "ldr06", "ldr07", "la_type"):
        if A[k] and B[k] and not A[k] & B[k]: bad("confirmed", k, A[k], B[k], ("020", "041", "008", "051"), ("010", "101", "181"))
    for k in ("publisher", "place"):
        if A[k] and B[k] and not any(x in y or y in x for x in A[k] for y in B[k]): bad("confirmed", k, A[k], B[k], ("260", "261", "270"), ("210", "214"))
    for k in set(A) & set(B):
        if k.startswith("as:") and not A[k] & B[k]: bad("confirmed", "creator/contributor", "%s %s" % (k[3:], A[k]), B[k], tuple(h.n for h in recA.heads), tuple(h.n for h in recB.heads))
        if k.startswith("rel:") and not A[k] & B[k] and not any(x & A[k] and x & B[k] for x in T.UM_REL.values()): bad("read", "function", "%s %s" % (k[4:], A[k]), B[k], tuple(h.n for h in recA.heads), tuple(h.n for h in recB.heads))
    if bool(A["agent"]) != bool(B["agent"]) or (A["agent"] and A["agent"] ^ B["agent"]):
        ha = {frozenset(fold(x) for x in toks(h.name())) for h in recA.heads}; hb = {frozenset(fold(x) for x in toks(h.name())) for h in recB.heads}
        d = [x for x in A["agent"] ^ B["agent"] if any(x >= h for h in ha) and any(x >= h for h in hb)]
        if d: bad("read", "agent present from one format only", sorted(map(sorted, A["agent"] - B["agent"])), sorted(map(sorted, B["agent"] - A["agent"])), tuple(h.n for h in recA.heads), tuple(h.n for h in recB.heads))
    return out
def a_title(d): return [c.value for c in d.claims if c.el in ("title", "title_main")]
def bnf_dc(doc, ref, target, rec):
    """Contradictions with the Dublin Core the BnF publishes for the record (omissions are not reported)."""
    out = []; A = summary(doc); R = defaultdict(list)
    for c in ref.claims: R[c.path[3:]].append(c.value)
    def bad(level, what, x, y): out.append(F(level, "X contradicts the BnF's Dublin Core: " + what, doc, what, str(x), str(y), "catalogue.bnf.fr SRU, recordSchema=dublincore"))
    rt = [Counter(fold(x) for x in toks(t)) for t in R["title"]]; mine = [Counter(fold(x) for x in toks(t)) for t in a_title(doc) if "urn:" not in t]
    if mine and rt and not any(not x - y or not y - x for x in mine for y in rt): bad("read" if any(judge(t, TITLE + ALT, rec)[0] == "ok" for t in a_title(doc)) else "confirmed", "title", a_title(doc), R["title"])
    ry = set(re.findall(r"\d{4}", " ".join(R["date"]))) 
    rr = [re.findall(r"\d{4}", x) for x in R["date"]]
    if A["year"] and ry and not A["year"] & ry and not any(len(x) == 2 and all(x[0] <= y <= x[1] for y in A["year"]) for x in rr): bad("read", "date", A["year"], R["date"])
    if A["lang"] and R["language"] and not A["lang"] & {fold(x) for x in R["language"]}: bad("confirmed", "language", A["lang"], R["language"])
    # an agent the BnF leaves out of its Dublin Core is an omission of that export: not reported
    cre = [Counter(fold(t) for t in toks(x)) for x in R["creator"]]; con = [Counter(fold(t) for t in toks(x)) for x in R["contributor"]]
    names_ = {tuple(sorted(fold(t) for t in toks(c.a["name"] or ""))) for c in doc.claims if c.el == "agent" and c.a.get("as_") == "creator"}
    for c in doc.claims:
        if c.el != "agent" or target != "dc" or not c.a["name"]: continue
        n = Counter(fold(t) for t in toks(c.a["name"])); inc, ino = any(not n - x for x in cre), any(not n - x for x in con)
        if c.a["as_"] == "contributor" and inc and not ino and tuple(sorted(n.elements())) not in names_:
            main = any(h.tag in (("100", "101", "110", "111") if rec.fmt == "im" else ("700", "710")) and Counter(fold(t) for t in toks(h.name())) == n for h in rec.heads)
            if main: bad("confirmed", "its creator, the main entry of the record, is written contributor", c.a["name"], R["creator"])
        if c.a["as_"] == "creator" and ino and not inc: bad("read", "its contributor is written creator", c.a["name"], R["contributor"])
    if A["publisher"] and R["publisher"] and not any(p in fold(x) or fold(x) in p for p in A["publisher"] for x in R["publisher"]): bad("read", "publisher", A["publisher"], R["publisher"])
    return out
