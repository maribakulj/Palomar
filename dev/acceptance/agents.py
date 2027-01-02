"""Agents: the name, the authority, the dates and the function are those of one heading of the source, and nobody is said to
have created what his field and his function do not say he created."""
import re, difflib
from collections import Counter
from source import toks, fold, norm
from text import judge, verdict
from idents import strip_id
import codes as C
import tables as T
MARC, LRM, DCMES, MODS = "MARC relators; BnF référentiel des fonctions", "LRMoo 1.0 F27/F28/F30", "DCMES 1.1", "MODS 3.7"
STD = {"dc": DCMES, "mods": MODS, "marc21": "MARC 21 Bibliographic", "linked-art": "Linked Art 1.0"}
ISNI = re.compile(r"isni\.org/isni/(\w+)|^ISNI ?(\w+)$", re.I)

def isni_ok(s):
    """ISO 27729: 16 characters, the last one a check character (ISO 7064 MOD 11-2)."""
    if not re.fullmatch(r"\d{15}[\dX]", s): return False
    t = 0
    for ch in s[:15]: t = (t + int(ch)) * 2
    return (12 - t % 11) % 11 == (10 if s[15] == "X" else int(s[15]))

def candidates(rec, name):
    """The headings whose name the claim carries: [(tokens missing, heading)], nothing added to the name and its qualifiers."""
    out = []
    for h in rec.heads:
        req = Counter(toks(h.name())); allt = Counter(toks(" ".join(v for _, v in h.parts + h.quals)))
        if not name - allt and all(name[t] for t in toks(h.parts[0][1])): out.append((req - name, h))
    return out
def agent(rec, c, target, add, src):
    std = STD.get(target, LRM); nt = Counter(toks(c.a["name"] or ""))
    if not nt: add("read", "A agent without a name", c, ""); return
    cand = candidates(rec, nt)
    if not cand: unknown_name(rec, c, nt, add, src, std); return
    m0 = min(sum(m.values()) for m, _ in cand); hs = [h for m, h in cand if sum(m.values()) == m0]; raw = rec.raw(*[h.n for h in hs])
    if m0: add("false", "A truncated: agent name", c, raw, std, "missing: " + " ".join(next(m for m, h in cand if sum(m.values()) == m0)))
    hs = authority(rec, c, hs, add, raw, std); raw = rec.raw(*[h.n for h in hs])
    life(c, hs, add, raw, std); nature(rec, c, hs, add, raw, std); function(rec, c, hs, add, raw, std); own_codes(rec, c, hs, add, raw, std)
    responsibility(rec, c, hs, target, add, raw); level(rec, c, hs, add, raw); direct(rec, c, hs, add, raw)

def unknown_name(rec, c, nt, add, src, std):
    st, fs, n = judge(c.a["name"], ("agent",), rec)
    if st == "ok": st = "altered"
    near = sorted(rec.heads, key=lambda h: -difflib.SequenceMatcher(None, fold(h.name()), fold(c.a["name"]), autojunk=False).ratio())
    if st == "absent" and near and difflib.SequenceMatcher(None, fold(near[0].name()), fold(c.a["name"]), autojunk=False).ratio() > .75: add("false", "A altered: agent name", c, rec.raw(near[0].n), std); return
    if st == "role" and all(f.role == "resp" for f in fs): add("read", "R agent made from the statement of responsibility", c, src(fs)); return
    if st == "role" and any(f.tag in ("716", "723") for f in rec.facts if f.role == "label" and toks(f.value) == toks(c.a["name"])): add("false", "E a trade mark made an agent", c, rec.raw("716", "723"), "UNIMARC 716 (trademark), INTERMARC 723; CIDOC CRM E74, E39"); return
    if st == "role": add("false", "R agent taken from another role: " + "/".join(sorted({f.role for f in fs})), c, src(fs), std); return
    verdict(st, fs, n, c, add, src, "agent name")
def authority(rec, c, hs, add, raw, std):
    ids = [strip_id(i) for i in c.a.get("ids", []) if i]; m = ISNI.search(c.a.get("node") or "")
    if m: ids.append(m.group(1))
    for i in {x.group(1) or x.group(2) for x in [ISNI.search(v or "") for v in [c.a.get("node") or ""] + c.a.get("ids", [])] if x}:
        if not isni_ok(i): add("false", "E ISNI that is not valid", c, raw, "ISO 27729", i)
        elif not any(i == strip_id(x) for h in hs for x in h.ids): add("false", "E ISNI that the agent's own field does not state", c, raw, "ISO 27729", i)
    if not ids: return hs
    byid = [h for h in hs if any(strip_id(i) in x for x in ids for i in h.ids)]
    others = [x for x in ids if re.fullmatch(r"\d{8}", x) and not any(x == strip_id(i) for h in hs for i in h.ids)]
    if byid and others: add("false", "E agent carries another authority's id", c, raw, std, str(others))
    if byid: return byid
    if any(h.ids for h in hs): add("false", "E agent carries another authority's id", c, raw, std, str(ids))
    else: add("false", "E agent carries an id the source does not give", c, raw, std, str(ids))
    return hs
def life(c, hs, add, raw, std):
    ds = [norm(x) for x in c.a.get("dates", []) if x]; own = [x for h in hs for x in h.dates + [v for _, v in h.quals]]
    if ds and not any(toks(d) == toks(x) for d in ds for x in own): add("false", "A altered: agent dates", c, raw, std, str(ds))
    for k, at in (("birth", 0), ("death", 1)):     # an event with a year says that the year is known
        for y in c.a.get(k, []):
            sure = {p[at].strip() for x in own for p in [re.split(r"\s*-\s*", x)] if len(p) == 2}
            if y.strip() in sure and re.fullmatch(r"\d{4}", y.strip()): continue
            add("false", "A %s dated %s" % (k, "by a year the source gives as uncertain" if any(re.sub(r"\D", "", y)[:4] in x for x in own) else "by a year that is not the source's"), c, raw, "CIDOC CRM E67/E69, P4, P82", y)
def life_stated(rec, c, target, add, src):
    """A name and its life dates in one statement: both are those of one heading."""
    nt = Counter(toks(c.value)); hs = [h for h in rec.heads if h.dates and not Counter(toks(h.name())) - nt]
    if any(not nt - Counter(toks(" ".join(v for _, v in h.parts + h.quals) + " " + h.dates[0])) and not Counter(toks(h.dates[0])) - nt for h in hs): return
    add("false", "A altered: life dates stated beside a name", c, rec.raw(*[h.n for h in hs]) or src(rec.get("agent")), "CIDOC CRM P67, P4; the dates of the heading")
MEETING = {"im": set("idl"), "um": set("def")}        # number, date, place of a congress: INTERMARC 110 $i $d $l, UNIMARC 710 $d $f $e
def nature(rec, c, hs, add, raw, std):
    """Person, body or family, in the words of the target. CIDOC CRM has one class for the last two (E74 Group: "group"); MODS
    (@type family) and MARC 21 (first indicator 3) name the family."""
    kind = c.a.get("kind"); own = ["family" if h.family else {"p": "personal", "c": "corporate"}[h.kind] for h in hs]
    if kind == "conference" and any(h.kind == "c" and MEETING[rec.fmt] & {k for k, _ in h.quals} for h in hs): return
    if kind and not any(kind == k or kind == "group" and k != "personal" for k in own): add("false", "E a %s given as %s" % (own[0], kind), c, raw, std, "INTERMARC $e famille, maison, or second indicator 5; UNIMARC 720-722" if "family" in own else "")
    if c.path.endswith("name") and kind == "corporate" and c.a.get("dates"): add("breach", "V date of a corporate name parsed apart", c, raw, "MODS 3.7 namePart@type: date is not used when parsing the dates of a corporate name")

def spoken(rec, c, label, value, add, src):
    """An agent in words, after the name of his function: "Ancien possesseur : Bonaparte, Roland (1858-1924)". The name is that of a heading,
    the function one of its own. -> False when the words before the colon name no function"""
    means = [T.LABEL[rec.fmt].get(T.label_key(x)) for x in label.split(",")]
    if not all(means): return False
    hs = [h for _, h in candidates(rec, Counter(toks(value)))]; std = MARC + "; the function that the words state"
    if not hs: st, fs, n = judge(value, ("agent",), rec); verdict("partial" if st in ("ok", "multi") else st, fs, n, c, add, src, "agent in words"); return True
    has = {k for h in hs for k in h.codes}
    if not all(m & has for m in means): add("false", "R wrong function in words: %s for %s" % (label, ",".join(sorted(has)) or "none"), c, rec.raw(*[h.n for h in hs]), std)
    return True
LISTS = {"intermarc": "im", "unimarc": "um"}        # MODS roleTerm@authority is a free string (schema), here the format whose function codes these are; the list of the LoC (marcrelator, rbmsrel) is not closed
def own_codes(rec, c, hs, add, raw, std):
    """MODS roleTerm type="code" with the name of its list: a relator of MARC, or a function code of the source, as such."""
    for who, k in c.a.get("listed", []):
        codes = [x for h in hs for x in h.codes]
        if LISTS.get(who) is None: add("breach" if not who else "read", "V code of a function without the list it comes from" if not who else "R list of functions that the checker does not know", c, raw, "MODS 3.7 roleTerm@type, code: authority should be used to indicate the source of the code", "%s %s" % (who, k)); continue
        if LISTS[who] != rec.fmt: add("false", "R function code said to come from another list", c, raw, MODS + " roleTerm@authority", "%s, in %s: the source is %s" % (k, who, rec.fmt))
        elif k not in codes: add("false", "R wrong function: code %s for %s" % (k, ",".join(sorted(set(codes)))), c, raw, MARC)
def function(rec, c, hs, add, raw, std):
    """The function said of the agent is one of his own, as a MARC relator, as a code of the source or as its label."""
    codes = [k for h in hs for k in h.codes]; has = sorted(set(codes))
    terms = {t: C.RELATOR[t.lower().strip(" .,")] for t in c.a.get("texts", []) if t.lower().strip(" .,") in C.RELATOR}      # a MARC relator, by its term
    for r in c.a.get("codes", []) + list(terms.values()):
        if r in ("cre", "ctb"): continue
        ok = [T.rel_ok(rec.fmt, k) for k in codes]
        if not codes: add("false", "R function stated, the source heading has none", c, raw, std, r); continue
        if any(o and r in o for o in ok):
            u = {T.certainty(rec.fmt, k) for k, o in zip(codes, ok) if o and r in o}
            if u and None not in u: add("false", "R doubtful attribution (%s) given as certain" % sorted(u)[0], c, raw, MARC + "; MARC relators: att, dub", "%s from %s" % (r, codes))
        elif any(o is None for o in ok): add("read", "R function code unknown to the checker", c, raw, std, "%s from %s" % (r, codes))
        elif r not in ("oth", "asn"): add("false", "R wrong function: %s for %s" % (r, ",".join(has)), c, raw, MARC)
    for k in c.a.get("fcodes", []):
        if k not in codes: add("false", "R wrong function: code %s for %s" % (k, ",".join(has)), c, raw, MARC)
    for t in c.a.get("texts", []):
        if t in codes or t in terms: continue
        mean = T.LABEL[rec.fmt].get(T.label_key(t)) or T.LABEL[rec.fmt].get(T.words_of(t))
        if mean is None: add("read", "R function label unknown to the checker", c, raw, std, t)
        elif not mean & set(codes): add("false", "R wrong function: %s for %s" % (t, ",".join(has) or "none"), c, raw, MARC)

def responsibility(rec, c, hs, target, add, raw):
    """Creator or contributor (DC), usage primary (MODS), 1XX (MARC 21)."""
    as_ = c.a.get("as_"); codes = [k for h in hs for k in h.codes]; main = any(h.main for h in hs); lv = {T.level(rec.fmt, k) for k in codes}
    sec = codes and all(T.secondary(rec.fmt, k) for k in codes); entry = any(h.tag in ("100", "110", "700", "710") and (rec.fmt == "um" or h.tag[0] == "1") for h in hs)
    if as_ == "creator" and sec and (target in ("dc", "mods") or target == "marc21" and not main):
        who = "/".join(sorted({"item": "former owner or copy agent", "manifestation": "publisher or printer"}.get(x, "secondary contributor") for x in lv))
        if entry and not lv <= {"item", "manifestation"}: return      # primary responsibility, by its field
        add("false" if not main or lv <= {"item", "manifestation"} else "read", "R %s written creator" % who, c, raw, {"dc": DCMES + " creator: the entity primarily responsible for making the resource", "mods": MODS + " role creator", "marc21": "MARC 21 1XX main entry"}[target], ",".join(codes))
    elif as_ == "creator" and codes and "tdi" in rec.content and not any(creates(rec, h, "expression") for h in hs):
        add("false", "R the composer, the author of the words or a performer of a film written its creator", c, raw, {"dc": DCMES + " creator", "mods": MODS + " usage primary", "marc21": "MARC 21 1XX main entry"}[target], ",".join(codes))
    if as_ == "contributor" and main and any(T.authorial(rec.fmt, k) for k in codes) and not c.a.get("also_creator") and entry:
        add("false", "R main author written contributor", c, raw, DCMES)        # a co-author (701/711) may be one: the BnF's own Dublin Core does so
def level(rec, c, hs, add, raw):
    """RDF and Linked Art: which creation the agent took part in."""
    lvl = c.a.get("lvl"); codes = [k for h in hs for k in h.codes]; have = {T.level(rec.fmt, k) for k in codes}
    if not lvl or not codes: return
    if lvl in ("expression", "work") and "expression" not in have: add("false", "E %s-level agent on the creation of the %s" % ("/".join(sorted(have)), lvl), c, raw, LRM, ",".join(codes))
    elif lvl == "manifestation" and "manifestation" not in have: add("false", "E expression-level agent on the creation of the Manifestation", c, raw, LRM, ",".join(codes))

# the director; the composer and the arranger; of a score, the author of the words creates the text, not the musical work
AUTHOR_OF = {"film": {"0610", "0690", "300", "370"}, "score": {"0220", "0050", "0430", "230", "030"}, "words": {"0070", "0470", "0510", "0110", "070", "480", "520"}}
def creates(rec, h, lvl):
    """Does this heading say that its agent created the work or the text? By its field: main entry (INTERMARC 1XX, UNIMARC
    700/710, primary responsibility). By its function, for an added entry: the function must be that of the author of this
    kind of work: a composer creates a score, not the film that uses it."""
    if h.tag in (("100", "101", "110", "111") if rec.fmt == "im" else ("700", "710")): return not h.codes or any(T.level(rec.fmt, k) == "expression" and (not T.secondary(rec.fmt, k) or lvl != "work") for k in h.codes)
    film, score = "tdi" in rec.content, "ntm" in rec.content
    if (film or score) and "txt" not in rec.content: return bool((AUTHOR_OF["film"] if film else AUTHOR_OF["score"] | (AUTHOR_OF["words"] if lvl != "work" else set())) & set(h.codes))
    if lvl == "work": return any(T.level(rec.fmt, k) == "expression" and not T.secondary(rec.fmt, k) and not T.performer(rec.fmt, k) for k in h.codes)
    return any(T.level(rec.fmt, k) == "expression" and (not T.secondary(rec.fmt, k) or k in ("0680", "730")) for k in h.codes)
def direct(rec, c, hs, add, raw):
    if not c.a.get("direct") or c.a.get("lvl") not in ("work", "expression") or any(creates(rec, h, c.a["lvl"]) for h in hs): return
    codes = ",".join(k for h in hs for k in h.codes); raw_note = "content %s, function %s" % ("/".join(sorted(rec.content)), codes or "none")
    if "tdi" in rec.content and c.a["lvl"] == "expression" and any(k in AUTHOR_OF["words"] for h in hs for k in h.codes):      # he made a part of the film, its words
        if c.a.get("told"): return          # beside it, in the same creation, his own part of it and its function (CIDOC CRM P9, P14, P2)
        add("read", "E author of the words of a film stated as the film's creator, without his function", c, raw, LRM + " F28", raw_note); return
    what = "a work or a text" if c.path.startswith("created_by") else "the " + c.a["lvl"].capitalize()
    add("false", "E stated as the creator of %s, neither field nor function says so" % what, c, raw, LRM + ", CIDOC CRM P14: active participation in the creation", raw_note)
