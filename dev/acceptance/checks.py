"""The rules, one output record against its source record. Each finding says what the output states, what the source states and the
clause that decides. Families start with a letter: A value absent or altered, R value in a role that is not its own, E entity or
event, G grouping of an imprint, N note, V validity of the format, X contradiction between two publications of one record."""
import re
from collections import Counter
from source import toks, bare
from text import F, find, cover, judge, verdict, punct
from agents import agent
from subjects import subject
from idents import ident, publisher_number, qualifier, component
import codes, events
import tables as T

LR = "LRMoo 1.0"
STD = {"dc": "DCMES 1.1", "mods": "MODS 3.7", "marc21": "MARC 21 Bibliographic", "ntriples": LR, "turtle": LR, "linked-art": "Linked Art 1.0"}
TITLE = ("title", "title_same", "title_diff", "title_rest", "title_other", "part_no", "part_title", "volume")
ALT = ("parallel", "parallel_other", "variant", "key_title", "abbr_title", "added_title", "orig_title", "uniform", "form_title", "analytic_title")
NOTE = ("note", "file_type", "contents", "abstract", "frequency", "numbering", "edition", "illus", "dims", "accomp", "extent", "carto_math", "resp", "repro", "variant", "music_format", "incipit",
        "technique", "qualif", "price", "duration", "url", "parallel", "orig_title", "pubno", "label", "analytic_title", "added_title")
SERIES = ("series", "link", "link_issn", "link_isbn")
CREATED = ("prod_date", "capture_date")
PERM = {  # meaning of the element in the target -> roles of the source subfields that have this meaning (tables.py)
 "title": TITLE, "title_any": TITLE + ALT, "title_main": ("title", "title_rest", "title_same", "title_diff", "parallel"), "subtitle": ("title_other", "title_same", "title_diff", "parallel", "parallel_other", "title_rest"),
 "part": ("part_no", "part_title", "volume"), "title_alt": ALT + ("title", "title_other", "title_diff"), "uniform": ("uniform",),
 "publisher": ("publisher",), "place": ("place",), "date": ("date",), "maker": ("publisher", "producer"), "make_place": ("place", "prod_place"), "make_date": ("date", "prod_date"),
 "made_by": ("producer", "printer"), "made_place": ("prod_place", "print_place"), "made_date": ("prod_date", "print_date"),
 "printer": ("printer",), "print_place": ("print_place",), "print_date": ("print_date",), "producer": ("producer", "publisher"), "prod_place": ("prod_place",), "prod_date": ("prod_date",),
 "distributor": ("distributor", "publisher"), "dist_place": ("dist_place", "place"), "dist_date": ("dist_date", "date"), "copyright_date": ("copyright_date", "date"), "capture_date": ("capture_date",),
 "perf_place": ("perf_place", "theatre"), "perf_date": ("perf_date",), "creation_place": ("prod_place", "capture_place"), "creation_date": CREATED, "date_other": ("date", "print_date", "date_other") + CREATED,
 "lang": ("lang",), "lang_orig": ("lang_orig",), "lang_other": ("lang_other", "lang_orig"), "extent": ("extent", "illus", "dims", "accomp", "duration"), "illus": ("illus",), "dims": ("dims",), "accomp": ("accomp",),
 "note": NOTE, "abstract": ("abstract",), "contents": ("contents", "analytic_title", "note"), "series": SERIES, "edition": ("edition",), "class": ("class", "class_other"), "resp": ("resp",),
 "url": ("url", "url_id"), "frequency": ("frequency",), "numbering": ("numbering",), "carto_math": ("carto_math",), "music_format": ("music_format",), "gmd": ("gmd",), "file_type": ("file_type",)}
# the definition of the element in one target is wider: DCMES publisher ("making the resource available") and date ("an event in the
# lifecycle of the resource"); MODS publisher and MARC 21 260 $a$b$c name the distributor too
WIDER = {("dc", "publisher"): ("distributor", "producer"), ("dc", "date"): ("prod_date", "dist_date", "copyright_date", "print_date"), ("mods", "publisher"): ("distributor",), ("mods", "place"): ("dist_place",),
         ("marc21", "publisher"): ("distributor",), ("marc21", "place"): ("dist_place",), ("marc21", "date"): ("dist_date",), ("ntriples", "make_date"): ("copyright_date",), ("linked-art", "date"): ("copyright_date",)}
def imprint(p): return ("imprint_transcribed", "address", "date_other") + {"pub": ("place", "publisher", "date"), "dist": ("dist_place", "distributor", "dist_date"), "prod": ("prod_place", "producer", "prod_date"), "print": ("print_place", "printer", "print_date")}[p]
STATEMENT = {"Statement of Responsibility": ("resp",), "Publication Statement": imprint("pub") + imprint("print"),      # UNIMARC 210 and ISBD area 4 hold the manufacture too
              "Distribution Statement": imprint("dist"), "Production Statement": imprint("prod"), "Manufacture Statement": imprint("print"),
             "Copyright Statement": ("copyright_date",), "Physical Statement": ("extent", "illus", "dims", "accomp", "duration"), "Edition Statement": ("edition",), "Series Statement": SERIES, "Numbering Statement": ("numbering",),
             "Language Statement": ("lang",), "Series Entry": SERIES, "Host Publication Statement": ("link", "link_issn", "link_isbn"), "Genre or Form Term": ("genre", "form_title", "subject"), "Index Term": ("subject",),
             "Material Specific Statement": ("carto_math", "music_format", "numbering", "file_type")}
def permitted(c, target):
    p = PERM.get(c.el)
    if p and c.path == "F2 P1 E41": p += ("uniform",)       # LRMoo: a uniform title may name the Expression it controls
    return p and p + WIDER.get((target, c.el), ())
# MODS originInfo is about the origin of the resource: without an eventType it may say where and when a show was given
GIVEN = {"place": ("perf_place",), "date_other": ("perf_date",)}

def check(rec, doc, target):
    """Findings of one output record against its source record."""
    out = []; std = STD[target]
    cre = {tuple(sorted(toks(c.a["name"] or ""))) for c in doc.claims if c.el == "agent" and c.a.get("as_") == "creator"}
    src = lambda fs, *tags: rec.raw(*({f.n for f in fs if f.n >= 0} | {f.tag for f in fs if f.n < 0} | set(tags)))
    def add(level, fam, c, s, st=std, note=""): out.append(F(level, fam, c.path, c.value, s, st, note))
    for m in doc.valid: out.append(F("breach", "V " + m[0], "record", m[1], "", std))
    for c in doc.claims:
        if c.el == "agent": c.a["also_creator"] = c.a.get("as_") != "creator" and tuple(sorted(toks(c.a["name"] or ""))) in cre
        characters(rec, c, add)
        rule = RULE.get(c.el)
        if rule: rule(rec, c, target, add, src)
        elif c.el.endswith("date") or c.el == "date_other": date(rec, c, target, add, src)
        else: text_claim(rec, c, target, add, src)
    events.events(rec, doc, target, add); record_level(rec, doc, target, add)
    if rec.performance: performance(rec, doc, target, add, src)
    return out
def characters(rec, c, add):
    raw = c.a.get("raw") or ""
    if re.search("[\x00-\x08\x0b\x0c\x0e-\x1f\x80-\x9f\ufffd]", raw): add("false", "A control or replacement character in a value", c, repr(raw[:80]))
    if "Ã" in c.value and not any("Ã" in f.value for f in rec.facts): add("false", "A altered: mojibake", c, "")

# ------------------------------------------------------------ coded elements
def skip(rec, c, target, add, src): pass
def date_bound(rec, c, target, add, src):
    y = re.search(r"-?\d{3,4}", c.value); ys = " ".join(f.value for f in rec.get("date", "date8", "prod_date", "copyright_date"))
    if y and y.group(0).lstrip("-") not in ys: add("false", "A absent: date bound", c, ys)
def genre(rec, c, target, add, src):
    st, fs, n = judge(c.value, ("genre", "form_title", "gmd", "subject") if c.a.get("scheme") is None else ("genre", "subject"), rec)
    if st in ("ok", "multi"): return
    if st == "role" and all(f.role in ("content", "genre_code", "technique", "gmd") for f in fs): add("read", "R genre taken from " + fs[0].role, c, src(fs)); return
    verdict(st, fs, n, c, add, src, "genre")
def ldr06(rec, c, target, add, src):
    v = c.value; ok = "".join(T.LDR06.get(x, "") for x in rec.content)
    if not ok: return
    if rec.leader[6:7] in "lm" if rec.fmt == "um" else rec.cf.get("009", " ")[:1] == "r" or any(f.code == "b" and f.value == "c" for f in rec.facts if f.tag == "051"): ok += "mop"     # electronic or multimedia: m, o (kit), p (LoC UNIMARC table, label/06 l, m)
    if rec.fmt == "im" and (rec.cf.get("009", " ")[:1] in ("o", "p") and v == "r" or v == "o" and (len(rec.content) > 1 or "multisupport" in " ".join(f.value for f in rec.get("gmd"))) or set(rec.cf.get("009", "")[1:3]) & set("xz") and v == "o"): return
    if v in ok: return
    if rec.fmt == "um" and rec.leader[6:7] == v: add("source", "R record type of the source leader contradicts its own 181", c, "%s | %s" % (rec.leader, src(rec.get("content")))); return
    add("false", "R record type (LDR/06) not that of the content", c, src(rec.get("content")), note="content %s calls for %s" % (sorted(rec.content), "/".join(ok)))
def ldr07(rec, c, target, add, src):
    s = rec.leader[8:9] if rec.fmt == "im" else rec.leader[7:8]
    if s.strip() and s in "msca" and c.value != s and not (s == "a" and c.value == "b"): add("false", "R bibliographic level (LDR/07) not that of the record", c, "leader %r" % rec.leader)
LA_CLASS = {"txt": "LinguisticObject", "tct": "LinguisticObject", "spw": "LinguisticObject", "cri": "VisualItem", "sti": "VisualItem", "si3": "VisualItem", "tdi": "VisualItem", "cop": "DigitalObject", "mm9": "DigitalObject", "cod": "DigitalObject", "ntm": "PropositionalObject", "prm": "PropositionalObject", "snd": "PropositionalObject", "tdf": "HumanMadeObject"}
def la_type(rec, c, target, add, src):
    """A class is false when none of the record's contents is an instance of it. PropositionalObject (E89) is above them all, but for
    a thing: a coin, a costume, a game are made objects (E22)."""
    v = c.value; ct = rec.content
    if rec.performance: return          # its own rule: performance()
    if not ct or v == "PropositionalObject" and ct != {"tdf"}: return
    if v not in {LA_CLASS.get(x) for x in ct}: add("read" if v == "DigitalObject" else "false", "E class %s for a content it does not describe" % v, c, src(rec.get("content")), "CIDOC CRM 7.1 E33, E36, E89, E22; Linked Art 1.0", "/".join(sorted(ct)))
WORDS = {"txt": ("text", "imprim", "serial", "série", "print"), "ntm": ("music", "score", "partition", "text", "musique"), "cri": ("carto", "image", "map"), "prm": ("sound", "sonore"), "snd": ("sound", "sonore"), "spw": ("sound", "sonore"), "tdi": ("moving", "animée", "video", "film"), "sti": ("image", "fixe", "still"), "tdf": ("object", "objet", "artifact", "three")}
def kind(rec, c, target, add, src):
    """DCMES type, "the nature or genre of the resource": the source's own words (its material designation, its genres), or the class of its content."""
    words = [x for k in rec.content for x in WORDS.get(k, ())]
    if judge(c.value, ("gmd", "file_type", "genre", "form_title", "subject"), rec)[0] == "ok": return
    if not words or not any(x in c.value.lower() for x in words): add("false" if words else "read", "R type not that of the content", c, src(rec.get("content", "gmd")))
def country(rec, c, target, add, src):
    cs = [f.value.lower() for f in rec.get("country")]; v = c.value.lower()
    if v in cs and c.el == "country" or any(codes.COUNTRY.get(x) == v for x in cs): return
    add("false" if cs and all(x in codes.COUNTRY for x in cs) else "read", "A country is not the source's", c, src(rec.get("country")), "LoC UNIMARC to MARC 21, table 1" if target == "marc21" else STD[target])
def language(rec, c, target, add, src):
    v = c.value.lower()
    if v in [f.value.lower() for f in rec.get(*PERM[c.el])]:
        if len(v) == 3 and v not in codes.LANGUAGE and c.a.get("code") == "code": add("breach", "V language code that is not in the list it names", c, src(rec.get(*PERM[c.el])), "ISO 639-2/B, MARC Code List for Languages")
        return
    fs = [f for f in rec.get("lang", "lang_orig", "lang_other") if f.value.lower() == v]
    if len(v) > 3 and not fs: add("read", "A language not given as a code, not checked", c, src(rec.get("lang"))); return
    add("false", "R language in another role (%s)" % fs[0].role if fs else "A absent: language", c, src(fs or rec.get("lang")))
def date008(rec, c, target, add, src):
    """008/06-14: the years are the source's, and the code of 008/06 says what they are."""
    t, d1, d2 = c.value[:1], c.value[1:5], c.value[5:9]; have = known_years(rec); bad = lambda what, l="false": add(l, "R 008 " + what, c, src(rec.get("date", "prod_date", "dist_date", "date8")), "MARC 21 008/06-14")
    for d in (d1, d2):
        y = d.strip(" |")
        if y and y not in ("9999", "uuuu") and not any(all(a == b or a == "u" for a, b in zip(y, h)) for h in have): bad("date that is not the source's")
    if t in "cdu" and rec.leader[8 if rec.fmt == "im" else 7:][:1] == "m": bad("type of date of a continuing resource (%s) for a monograph" % t, "breach")
    own = rec.cf.get("008", "")[6:7] if rec.fmt == "im" else rec.raw100[8:9]        # the source's own code: INTERMARC c, m and UNIMARC g, a publication over several years
    if t == "q" and not d2.strip(" |"): bad("code q without the latest possible date (one probable date is s)", "breach")
    if t == "m" and own not in ("c", "m", "g") and d2.strip(" |") in ("", d1): bad("code m (several years) for a single year")
def known_years(rec):
    out = set()
    for f in rec.get("date", "prod_date", "dist_date", "copyright_date", "print_date", "date_other", "capture_date", "date8", "numbering", "codeddate"):
        out |= {x.replace(".", "u").replace("-", "u").replace("?", "u").replace(" ", "u") if not x.isdigit() else x for x in re.findall(r"\d{4}|\d{3}[.\-? ]|\d\d[.\-? ]{2}", f.value)}
        out |= {y[:-2] + e for y, e in re.findall(r"(\d{4})[-/](\d{2})(?!\d)", f.value)}
    return out
def unknown(rec, c, target, add, src):
    st, fs, n = judge(c.value, tuple(rec.byrole), rec)
    if st in ("absent", "partial", "altered"): add("read", "A value in an element the checker does not know, not in the source", c, "", note=n)
    else: add("read", "R element the checker does not know", c, src(fs))

# ------------------------------------------------------------ text and dates
LABELLED = {"Collection": SERIES}
def no_place(v): return [t.lower() for t in toks(v)] in (["s", "l"], ["sl"])
def no_name(v): return [t.lower() for t in toks(v)] in (["s", "n"], ["sn"])
def record_level(rec, doc, target, add):
    """What takes two fields of the output to see."""
    if target != "marc21": return
    own = {i[0] for t, i, _, _ in rec.fields if t == ("101" if rec.fmt == "um" else "041")} & set("0123")
    for t, i1, _, s in doc.fields:
        if t != "041" or i1 not in "01": continue
        orig = [v for c, v in s if c == "h"]; same = set(orig) <= {v for c, v in s if c == "a"}; c = type("C", (), {"path": "041", "value": "%s# %s" % (i1, " ".join("$%s %s" % x for x in s)), "a": {}})
        if own and (i1 == "0") != (min(own) == "0") and (rec.fmt == "um" or i1 == "0") or not own and i1 == "0" and orig and not same:
            add("false", "R 041 first indicator: whether the text is a translation is not what the source says", c, rec.raw("101" if rec.fmt == "um" else "041"), "MARC 21 041 ind1; LoC UNIMARC to MARC 21, 101")
def text_claim(rec, c, target, add, src):
    v, el = c.value, c.el; perm = permitted(c, target)
    if perm and target == "mods" and rec.performance and c.path.startswith("originInfo/"): perm += GIVEN.get(el, ())
    if perm is None: add("read", "R element the checker does not know", c, el); return
    if c.a.get("actor"):
        if no_name(v): add("false", "E 'sine nomine' made an actor", c, src(rec.get("publisher")), "ISBD: [s.n.] states that no publisher is known; CIDOC CRM E39"); return
        events.fused(rec, c, add, src)
    if el.endswith("place") and no_place(v) and c.a.get("node"): add("false", "E 'sine loco' made a place", c, src(rec.get("place")), "ISBD: [S.l.] states that no place is known; CIDOC CRM E53"); return
    if el.endswith("place") and re.search(r"\d{4}|(1\d|20)\.\.", v) and any(set(toks(v)) <= set(toks(f.value)) for f in rec.get("place", "prod_place")): add("source", "A the source has a date in its place subfield", c, src(rec.get("place", "prod_place"))); return
    if v.startswith("urn:") and el.startswith(("title", "uniform", "place", "subject")): add("false", "A internal identifier shown in place of a name or title", c, src(rec.get("title"))); return
    if re.fullmatch(r"\[no title in its source\]", v): untitled(rec, c, add, src); return
    said = re.match(r"(Collection) : (.+)", v) if el == "note" and target == "dc" else None
    if said: v, perm = said.group(2), LABELLED[said.group(1)]     # a description that names what it describes
    st, fs, n = judge(v, perm, rec)
    if st == "ok": agreed(rec, c, fs, target, add, src)
    elif el == "note" and introduced(rec, c, add, src): pass
    elif not explained(rec, c, st, fs, perm, target, add, src): verdict(st, fs, n, c, add, src, el)
def introduced(rec, c, add, src):
    """A note made of one coded field and of the word by which the BnF's own conversion introduces that field (tables.INTRO)."""
    m = re.match(r"(\w[^:]{3,30}?) : (.+)", c.value); word = m and m.group(1)
    if rec.fmt != "im" or word not in T.INTRO.values(): return False
    whole = [(t, i, n) for t, i, _, n in rec.fields if n in rec.fbyn and not cover(toks(m.group(2)), rec.fbyn[n])[1]]
    if any(T.INTRO.get((t, i[0]), T.INTRO.get((t, None))) == word for t, i, _ in whole): return True
    if not whole: return False
    fs = rec.fbyn[whole[0][2]]
    if word == "Représentation": add("false", "E another performance (315) given as the one described (265)", c, rec.raw("265", *{t for t, _, _ in whole}), "INTERMARC 265, 315; the BnF's Dublin Core writes this word before 265 alone")
    else: add("false", "N a coded note introduced as one of another kind", c, src(fs), "INTERMARC %s" % whole[0][0], "the word is that of %s" % "/".join(t + (i and " ind1 " + i or "") for (t, i), w in T.INTRO.items() if w == word))
    return True
def untitled(rec, c, add, src):
    own = rec.get(*TITLE, *ALT)
    if own: add("false", "A the record is said to have no title, it has one", c, src(own))
def agreed(rec, c, fs, target, add, src):
    """The words are those of one source field: are they whole, in order, with their punctuation, and is the title proper there?"""
    v, el = c.value, c.el
    if c.path in ("240$a", "130$a"): uniform_parts(rec, c, add, src)
    if el != "subtitle": punct(c, fs, add, src, rec.facts)
    if c.a.get("of"): own_title(rec, c, fs, add, src)
    if el == "note": note(rec, c, fs, add, src)
    if el not in ("title", "title_main") or not fs: return
    supplied(rec, c, fs, target, add, src)
    if "*" in v: add("read", "A filing mark * left in the title", c, src(fs), "INTERMARC/UNIMARC (BnF): * marks where filing starts, it is not part of the title", "the BnF's own Dublin Core leaves it too")
    first = [f for f in fs if f.role == "title"]
    if not first and rec.get("title") and not (target == "mods" and all(f.role in ("title_same", "title_diff") for f in fs)): add("false" if target in ("mods", "marc21") else "read", "R title without the title proper", c, src(fs))
    if first and len(fs) > 1 and out_of_order(rec, v, fs): add("read", "A title parts in another order", c, src(fs))
    if c.path == "245$a": filing(c, fs, add, src)
def supplied(rec, c, fs, target, add, src):
    """INTERMARC 243: a title the cataloguer made. MARC 21 and MODS, which describe what is transcribed, have a mark for it."""
    if target not in ("mods", "marc21") or c.a.get("supplied") == "yes" or "[" in (c.a.get("raw") or "") or not all(f.tag == "243" for f in fs): return
    add("false", "A a title made by the cataloguer given as transcribed, without brackets", c, src(fs), "ISBD A.7 and 1.1; MODS 3.7 titleInfo@supplied" if target == "mods" else "ISBD A.7 and 1.1; MARC 21 245 (LDR/18 i)", "INTERMARC 243; the BnF's UNIMARC 200 and Dublin Core bracket it")
def out_of_order(rec, v, fs):
    """Is the value something else than subfields of one field taken in their order? Two subfields may hold the same words."""
    vt = toks(v); own = [toks(f.value) for f in sorted((f for f in rec.fbyn[fs[0].n] if toks(f.value)), key=lambda f: f.pos)]; ends = {0}
    for t in own: ends |= {i + len(t) for i in ends if vt[i:i + len(t)] == t}
    return len(vt) not in ends
def own_title(rec, c, fs, add, src):
    """A subtitle belongs to the title it follows."""
    for f in [x for f in fs for x in rec.fbyn[f.n] if x.value == f.value]:      # the same words may follow several titles
        t = [x for x in rec.fbyn[f.n] if x.role in ("title", "title_same", "title_diff", "parallel") and x.pos < f.pos]
        if f.role not in ("title_other", "parallel_other") or not t or find(toks(t[-1].value), toks(c.a["of"])) >= 0 or find(toks(c.a["of"]), toks(t[-1].value)) >= 0: return
    add("false", "A subtitle given to another title", c, src(fs), "MODS 3.7 titleInfo: one title with its subTitle", "it follows " + t[-1].value)
def filing(c, fs, add, src):
    a = [f for f in fs if f.code == "a"]; p = a[0].value.find("*") if a else -1; i2 = c.a.get("ind", "  ")[1]
    if p <= 0 or "*" in c.value: return
    if i2 != str(p) and not a[0].value[:p].strip("[(\"'«“ ") == "": add("false", "R 245 second indicator: %s nonfiling characters, the source marks %d" % (i2, p), c, src(a), "MARC 21 245 ind2")
COPY = {"im": ("93", "94"), "um": ("316", "317", "318", "93")}
def note(rec, c, fs, add, src):
    if fs and all(f.tag.startswith(COPY[rec.fmt]) for f in fs): add("false", "N note on one copy said of the publication", c, src(fs), "UNIMARC 316, 317, 318: notes on the copy in hand")
def explained(rec, c, st, fs, perm, target, add, src):
    """A value that is not where its element expects it, for a reason the source gives. -> True when a finding, or none, settles it"""
    v, el = c.value, c.el
    if st == "truncated" and el in NAMED and any(toks(bare(f.value)) == toks(v) for f in fs): return True       # Telsev, for Telsev [distrib.]
    if st == "multi" and el in ("note", "contents", "series", "extent", "title_alt", "title_any"): return True
    if st == "truncated" and el in ("note", "resp", "abstract", "contents"): add("false", "N note cut short", c, src(fs)); return True
    if el in ("title", "title_main") and (st in ("role", "multi") or st == "truncated" and el == "title"):
        st2, fs2, _ = judge(v, TITLE + ("parallel",), rec)
        if st2 == "ok": add("false" if target in ("mods", "marc21") else "read", "A title proper merged with " + "/".join(sorted({f.role for f in fs2} - {"title"})), c, src(fs2), "MODS titleInfo/subTitle, partNumber, partName" if target == "mods" else "MARC 21 245 $b $n $p"); return True
        st2, fs2, _ = judge(v, TITLE + ALT, rec)
        if st2 == "ok":
            if target != "dc": add("read", "R title taken from " + "/".join(sorted({f.role for f in fs2})), c, src(fs2))
            return True
    if c.path in ("245$b", "245$c") and st in ("role", "multi") and further_titles(rec, c): return True
    if el == "uniform" and st in ("role", "multi"):
        st2, fs2, _ = judge(v, ("uniform", "form_title", "orig_title"), rec)
        if st2 == "ok": add("read", "R uniform title taken from " + "/".join(sorted({f.role for f in fs2} - {"uniform"})), c, src(fs2)); return True
        if target in ("ntriples", "turtle", "linked-art"): add("read", "R the Work bears the title of the Manifestation", c, src(fs)); return True
    if st == "role" and el in NAMED and by_heading(rec, c, el): return True
    if el.endswith("place") and st == "role":
        if all(f.role == "address" for f in fs): return True      # LoC table: UNIMARC 210 $b goes after $a, in parentheses
        st2, fs2, _ = judge(v, perm + ("address",), rec)
        if st2 == "ok": return True
    if el == "note" and st == "role" and all(f.role in ("holding", "local", "oldid") for f in fs):
        add("false" if all(f.role == "holding" for f in fs) else "read", "N note on one copy said of the publication", c, src(fs)); return True
    return False
def further_titles(rec, c):
    """MARC 21 245, item without a collective title: $b takes the titles after the first, $c, once begun, all that follows it
    (The analysis of the law / $c Sir Matthew Hale. The students companion / Giles Jacob)."""
    st, fs, _ = judge(c.value, TITLE + ("resp",), rec); first = rec.get("title")[:1]
    if st != "ok" or out_of_order(rec, c.value, fs): return False
    lead = min(fs, key=lambda f: find(toks(c.value), toks(f.value)) % 10000)
    return lead.role == "resp" if c.path == "245$c" else lead.role != "resp" and first and not any(f.n == first[0].n and f.pos == first[0].pos for f in fs)
# the subfields of MARC 21 240 and 130 that take what UNIMARC 500 and INTERMARC 144, 145 state apart from the title (LoC table, 500)
APART = {"um": {"h": "n", "i": "p", "k": "f", "l": "k", "m": "l", "n": "g", "q": "s", "r": "m", "s": "n", "u": "r"}, "im": {"h": "n", "i": "p", "m": "l", "d": "f", "q": "s", "b": "m", "n": "n", "l": "k"}}
def uniform_parts(rec, c, add, src):
    """240 $a holds the title alone."""
    fs = [f for f in judge(c.value, ("uniform", "form_title", "orig_title"), rec)[1] if f.code in APART[rec.fmt] and f.tag in ("144", "145", "500")]
    title = [f for f in rec.get("uniform") if f.code == "a"]
    fs = [f for f in fs if not any(find(toks(a.value), toks(f.value)) >= 0 for a in title)]
    if fs: add("false", "R language, form or part of the uniform title written in its $a", c, src(fs), "MARC 21 240, 130; LoC UNIMARC to MARC 21, field 500", "; ".join("%s belongs in $%s" % (f.value, APART[rec.fmt][f.code]) for f in fs))
NAMED = ("publisher", "producer", "maker", "distributor", "made_by", "printer")
FUNCTION_OF = {"publisher": ("3250", "3210", "3260", "3990", "3160", "3170", "3150", "650", "310", "160", "630"), "printer": ("3060", "610"), "distributor": ("3210", "3190", "310")}
FUNCTION_OF.update({"maker": FUNCTION_OF["publisher"], "producer": FUNCTION_OF["publisher"], "made_by": FUNCTION_OF["printer"]})
def by_heading(rec, c, el):
    """The name is that of a heading: every heading of this name counts, one of them must have the function."""
    hs = [h for h in rec.heads if not Counter(toks(h.name())) - Counter(toks(c.value)) and not Counter(toks(c.value)) - Counter(toks(" ".join(x for _, x in h.parts + h.quals)))]
    return any(k in FUNCTION_OF[el] for h in hs for k in h.codes)
def statement(rec, c, target, add, src):
    """A statement of the description, transcribed: the parts of one field, in its order."""
    ks = [k for k in c.a["kinds"] if k in STATEMENT]
    if not ks: add("read", "R statement of a kind the checker does not know", c, str(c.a["kinds"])); return
    st, fs, n = judge(c.value, STATEMENT[ks[0]], rec)
    if st == "ok" and ks[0] == "Publication Statement" and fs and all(f.role in imprint("print")[3:] for f in fs): verdict("role", fs, n, c, add, src, ks[0]); return
    if st == "multi" and ks[0] in ("Language Statement", "Physical Statement", "Series Statement"): return
    if st != "ok": verdict(st, fs, n, c, add, src, ks[0]); return
    if len(fs) > 1 and out_of_order(rec, c.value, fs): add("read", "A parts of a statement in another order", c, src(fs))
    punct(c, fs, add, src, rec.facts)
def performance(rec, doc, target, add, src):
    """INTERMARC record type v, a show: an event (LRMoo F31, CIDOC CRM E7), not a publication."""
    bad = lambda what, el, std: add("false", "E a performance stated as " + what, type("C", (), {"path": el, "value": doc.ark, "a": {}}), rec.raw("265", "245"), std, "leader %r, record type v" % rec.leader)
    if doc.show: return
    if target in ("ntriples", "turtle"): bad("a publication (F3 Manifestation)", "F3", "LRMoo 1.0 F31 Performance; CIDOC CRM E7")
    elif target == "linked-art": bad("an object (%s)" % doc.node.get("type"), "type", "Linked Art 1.0 Activity; CIDOC CRM E7")
    elif target == "marc21": bad("a bibliographic item", "LDR", "MARC 21 LDR/06-07")
    elif target == "mods" and any(c.el in ("date", "publisher") for c in doc.claims): bad("a publication", "originInfo", "MODS 3.7 originInfo")

PRINTED = re.compile(r"\W*(impr(imé|ession)?|tirage)\b", re.I)       # a date of printing, by its own words, wherever it stands
def date(rec, c, target, add, src):
    v = c.value; perm = permitted(c, target) or PERM["date"]; fs = rec.get(*perm)
    if target == "mods" and rec.performance and c.path.startswith("originInfo/"): perm += GIVEN.get(c.el, ())
    if "print_date" in perm and any(PRINTED.match(f.value) and (toks(f.value) == toks(v) or re.fullmatch(r"\d{4}", v) and v in f.value) for f in rec.get("date", "dist_date", "prod_date")): return
    st, u, n = judge(v, perm, rec); ys = re.findall(r"\d{4}", v)
    if st == "ok":
        if "?" in " ".join(f.value for f in u) and "?" not in c.value: add("false", "A date: uncertainty dropped", c, src(u), "ISBD 4.4"); return
        punct(c, u, add, src, rec.facts); return
    if ys and re.fullmatch(r"[\d\s\-/?~\[\].]+", v) and coded_years(rec, c, fs, ys, add, src): return
    if st == "role" or ys and st != "altered":
        rs = [f for f in rec.facts if f.role in ("print_date", "prod_date", "capture_date", "dist_date", "copyright_date", "date_other", "date") and f.role not in perm and not (PRINTED.match(f.value) and set(perm) & {"print_date", "print_place"}) and (toks(f.value) == toks(v) or ys and all(y in f.value for y in ys))]
        if rs: add("false", "R date taken from another role: " + rs[0].role, c, src(rs), note="expected roles: " + ", ".join(perm)); return
    verdict(st, u, n, c, add, src, "date")
def coded_years(rec, c, fs, ys, add, src):
    """A date given as years: of the imprint, or of the coded field (008, 100)."""
    v = c.value; allv = " ".join(f.value for f in fs); have = set(re.findall(r"\d{4}", allv)) | {f.value for f in rec.get("date8")} | {y[:-2] + e for y, e in re.findall(r"(\d{4})[-/](\d{2})(?!\d)", allv)}
    if not all(y in have for y in ys): return False
    if c.a.get("encoding"): return True        # a coded date beside the transcribed one
    said = [(f, OPEN_END.sub(r"\1", f.value)) for f in fs if any(y in f.value for y in ys)]
    if said and not MARKED.search(v):       # brackets alone are a matter of transcription: the year is known
        if all(UNSURE.search(x) for _, x in said): add("false", "A date: uncertainty dropped", c, src([f for f, _ in said]), "ISBD 4.4")
        elif len(ys) == 1 and all(CLOSED.search(x) for _, x in said): add("false", "A date: range reduced to one year", c, src([f for f, _ in said]), "ISBD 4.4")
    return True
MARKED = re.compile(r"[?~/]|\.\.|\d\s*-\s*\d"); OPEN_END = re.compile(r"(\d{4}\]?)\s*-\s*(\[?\d\d\.\.\]?|[.\s]*)$")
UNSURE = re.compile(r"\?|\.\.|\b(ca|circa|vers|env|avant|après|entre|ou|before|after|between)\b", re.I); CLOSED = re.compile(r"\d{4}\]?\s*-\s*\[?\d{2,4}")

RULE = {"agent": agent, "id": lambda r, c, t, a, s: ident(r, c, a, s), "subject": subject, "pubno": lambda r, c, t, a, s: publisher_number(r, c, a, s), "genre": genre, "ldr06": ldr06, "ldr07": ldr07, "la_type": la_type, "type": kind, "country": country, "country21": country,
        "lang": language, "lang_orig": language, "lang_other": language, "date008": date008, "date_bound": date_bound, "unknown": unknown, "qualifier": qualifier, "component": component, "statement": statement}
RULE.update({k: RULE["id"] for k in ("isbn", "issn", "isbn_bad")})
RULE.update({k: skip for k in ("admin", "rights", "issuance", "rdacontent", "place_subject", "holding")})
RULE["form"] = kind
