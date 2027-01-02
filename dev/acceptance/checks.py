"""The rules, one output record against its source record. Each finding says what the output states, what the source states and the
clause that decides. Families start with a letter: A value absent or altered, R value in a role that is not its own, E entity or
event, G grouping of an imprint, N note, V validity of the format, X contradiction between two publications of one record."""
import re
from collections import Counter
from source import toks, bare, compact, norm
from text import F, find, cover, judge, verdict, punct
from agents import agent, candidates, life_stated, spoken
from subjects import subject, element
from relations import related, label, own_label, said
import relations
from idents import ident, publisher_number, qualifier, component, part_number
import codes, entity, events, form, form_graph, form_marc
import tables as T

LR = "LRMoo 1.0"
STD = {"dc": "DCMES 1.1", "mods": "MODS 3.7", "marc21": "MARC 21 Bibliographic", "ntriples": LR, "turtle": LR, "linked-art": "Linked Art 1.0"}
TITLE = ("title", "title_same", "title_diff", "title_rest", "title_other", "part_no", "part_title", "volume")
ALT = ("parallel", "parallel_other", "variant", "key_title", "abbr_title", "added_title", "orig_title", "uniform", "form_title", "analytic_title")
NOTE = ("note", "file_type", "contents", "abstract", "frequency", "numbering", "edition", "illus", "dims", "accomp", "extent", "carto_math", "resp", "repro", "variant", "music_format", "incipit",
        "technique", "denomination", "weight", "die_axis", "carrier", "legend", "face", "countermark", "audience", "review", "qualif", "price", "duration", "url", "parallel", "orig_title", "pubno", "label", "analytic_title", "added_title", "title_label", "collection")
SERIES = ("series", "link", "link_issn", "link_isbn")
CREATED = ("prod_date", "capture_date")
PERM = {  # meaning of the element in the target -> roles of the source subfields that have this meaning (tables.py)
 "title": TITLE, "title_any": TITLE + ALT, "title_main": ("title", "title_rest", "title_same", "title_diff", "parallel"), "subtitle": ("title_other", "title_same", "title_diff", "parallel", "parallel_other", "title_rest"),
 "part": ("part_no", "part_title", "volume"), "title_alt": ALT + ("title", "title_other", "title_diff"), "uniform": ("uniform",),
 "publisher": ("publisher", "printer_norm"), "place": ("place", "place_norm"), "date": ("date",), "maker": ("publisher", "producer", "printer_norm"), "make_place": ("place", "prod_place", "place_norm"), "make_date": ("date", "prod_date"),
 "made_by": ("producer", "printer"), "made_place": ("prod_place", "print_place"), "made_date": ("prod_date", "print_date"),
 "printer": ("printer",), "print_place": ("print_place",), "print_date": ("print_date",), "producer": ("producer", "publisher"), "prod_place": ("prod_place",), "prod_date": ("prod_date",),
 "distributor": ("distributor", "publisher"), "dist_place": ("dist_place", "place"), "dist_date": ("dist_date", "date"), "copyright_date": ("copyright_date", "date"), "capture_date": ("capture_date",),
 "object_maker": ("publisher", "producer"), "thing_place": ("place", "prod_place", "print_place"), "thing_date": ("date", "prod_date", "print_date", "copyright_date"), "material": ("technique", "illus", "extent", "genre", "note"),
 "perf_place": ("perf_place", "theatre"), "perf_date": ("perf_date",), "creation_place": ("prod_place", "capture_place"), "creation_date": CREATED, "date_other": ("date", "print_date", "dist_date", "date_other") + CREATED,
 "lang": ("lang",), "lang_orig": ("lang_orig",), "lang_other": ("lang_other", "lang_orig"), "extent": ("extent", "illus", "dims", "accomp", "duration"), "illus": ("illus",), "dims": ("dims",), "accomp": ("accomp",),
 "note": NOTE, "abstract": ("abstract", "review"), "abstract_by": ("said_by",), "price": ("price",), "math34": ("mathcode",), "ensemble": ("ensemble",), "soloist": ("soloist",), "audience": ("audience", "note"), "contents": ("contents", "analytic_title", "note"), "series": SERIES, "edition": ("edition",), "class": ("class", "class_other"), "resp": ("resp",),
 "url": ("url", "url_id"), "frequency": ("frequency",), "numbering": ("numbering",), "carto_math": ("carto_math",), "music_format": ("music_format",), "gmd": ("gmd",), "file_type": ("file_type",), "rights": NOTE + ("copyright_date",)}
# the definition of the element in one target is wider: DCMES publisher ("making the resource available") and date ("an event in the
# lifecycle of the resource"); MODS publisher and MARC 21 260 $a$b$c name the distributor too
WIDER = {("dc", "publisher"): ("distributor", "producer"), ("dc", "date"): ("prod_date", "dist_date", "copyright_date", "print_date"), ("mods", "publisher"): ("distributor",), ("mods", "place"): ("dist_place",),
         ("marc21", "publisher"): ("distributor",), ("marc21", "place"): ("dist_place",), ("marc21", "date"): ("dist_date",), ("ntriples", "make_date"): ("copyright_date",), ("linked-art", "date"): ("copyright_date",)}
def imprint(p): return ("imprint_transcribed", "address", "date_other") + {"pub": ("place", "publisher", "date", "place_norm", "printer_norm"), "dist": ("dist_place", "distributor", "dist_date"), "prod": ("prod_place", "producer", "prod_date"), "print": ("print_place", "printer", "print_date")}[p]
STATEMENT = {"Statement of Responsibility": ("resp",), "Publication Statement": imprint("pub") + imprint("print"),      # UNIMARC 210 and ISBD area 4 hold the manufacture too
              "Distribution Statement": imprint("dist"), "Production Statement": imprint("prod"), "Manufacture Statement": imprint("print"),
             "Copyright Statement": ("copyright_date",), "Physical Statement": ("extent", "illus", "dims", "accomp", "duration"), "Edition Statement": ("edition",), "Series Statement": SERIES, "Numbering Statement": ("numbering",),
             "Language Statement": ("lang",), "Language of the Original": ("lang_orig",), "Original Language Statement": ("lang_orig",), "Series Entry": SERIES, "Trade Mark": ("label",), "Imprint Statement": tuple(r for p in ("pub", "dist", "prod", "print") for r in imprint(p)) + ("copyright_date",), "Performance Statement": ("perf_place", "theatre", "perf_date", "perf_other"), "Classification": ("class",),
             "Host Publication Statement": ("link", "link_issn", "link_isbn"), "Genre or Form Term": ("genre", "form_title", "subject"), "Index Term": ("subject",),
             "Material Specific Statement": ("carto_math", "music_format", "numbering", "file_type")}
OBJECT = {"made_by": ("publisher",), "prod_date": ("date",), "prod_place": ("place",), "made_date": ("date",), "made_place": ("place",)}       # of an object, INTERMARC 260 says where and when it was made (is_object)
def permitted(c, target, rec=None):
    p = PERM.get(c.el)
    if p and rec and c.el in OBJECT and unpublished(rec): p += OBJECT[c.el]
    if p and c.path[:4] == "243$": p = ("form_title", "uniform")        # MARC 21 243, collective uniform title: INTERMARC 140, UNIMARC 501
    if p and c.path == "F2 P1 E41": p += ("uniform",)       # LRMoo: a uniform title may name the Expression it controls
    return p and p + WIDER.get((target, c.el), ())
# MODS originInfo is about the origin of the resource: without an eventType it may say where and when a show was given
GIVEN = {"place": ("perf_place",), "date_other": ("perf_date",)}

def check(rec, doc, target):
    """Findings of one output record against its source record."""
    out = []; std = STD[target]
    cre = {tuple(sorted(toks(c.a["name"] or ""))) for c in doc.claims if c.el == "agent" and c.a.get("as_") == "creator"}
    names = [c for c in doc.claims if c.path == "dc:title"]
    for c in names: c.a["beside"] = [toks(x.value.replace("*", "")) for x in names if x is not c]
    src = lambda fs, *tags: rec.raw(*({f.n for f in fs if f.n >= 0} | {f.tag for f in fs if f.n < 0} | set(tags)))
    def add(level, fam, c, s, st=std, note=""): out.append(F(level, fam, c.path, c.value, s, st, note))
    for m in doc.valid: out.append(F("breach", "V " + m[0], "record", m[1], "", std))
    for what, v in doc.notes: out.append(F("measure", "E " + what, "record", v, "", std))
    told = {(c.value, c.a.get("lvl")) for c in doc.claims if c.el == "agent" and (c.a.get("texts") or c.a.get("fcodes"))}
    for c in doc.claims:
        if c.el == "agent": c.a["told"] = (c.value, c.a.get("lvl")) in told; c.a["also_creator"] = c.a.get("as_") != "creator" and tuple(sorted(toks(c.a["name"] or ""))) in cre
        characters(rec, c, add)
        rule = RULE.get(c.el)
        if rule: rule(rec, c, target, add, src)
        elif c.el.endswith("date") or c.el == "date_other": date(rec, c, target, add, src)
        else: text_claim(rec, c, target, add, src)
    events.events(rec, doc, target, add); record_level(rec, doc, target, add)
    if rec.performance: performance(rec, doc, target, add, src)
    shape = {"dc": form.dublin_core, "mods": form.mods, "marc21": form_marc.marc21, "linked-art": form_graph.linked_art, "ntriples": form_graph.graph}.get(target)
    if shape: shape(rec, doc, form.Say(rec, add, std)); form.order(rec, doc, target, add)
    return out
def characters(rec, c, add):
    raw = c.a.get("raw") or ""
    if re.search("[\x00-\x08\x0b\x0c\x0e-\x1f\x80-\x9f\ufffd]", raw): add("false", "A control or replacement character in a value", c, repr(raw[:80]))
    if "Ã" in c.value and not any("Ã" in f.value for f in rec.facts): add("false", "A altered: mojibake", c, "")

# ------------------------------------------------------------ coded elements
def skip(rec, c, target, add, src): pass
def date_bound(rec, c, target, add, src):
    """A bound of a span: its year, and its month and day unless they are those of the whole year, are of a date of the source."""
    y = re.search(r"-?\d{3,4}", c.value); fs = rec.get("date", "date8", "prod_date", "copyright_date", "print_date", "perf_date", "codeddate"); ys = " ".join(f.value for f in fs)
    if y and y.group(0).lstrip("-") not in ys: add("false", "A absent: date bound", c, ys); return
    day = compact(c.value)[:8]
    if len(day) == 8 and day[4:] not in ("0101", "1231") and not any(d.startswith(day[:len(d)]) for f in fs for d in [compact(f.value)] if len(d) in (6, 8)): add("false", "A absent: month and day of a date bound", c, ys)
EVENT_WORD = re.compile(r"spectacle|performance|représentation|théât|event|événement", re.I)
def genre(rec, c, target, add, src):
    if rec.performance and EVENT_WORD.search(c.value): return
    if c.value.lower() in TYPE and judge(c.value, ("genre", "form_title"), rec)[0] != "ok": kind(rec, c, target, add, src); return        # the class of the content, as a type of the thing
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
    if rec.fmt == "im" and v in "ac" and rec.cf.get("009", "")[:1] == v: add("source", "R record type of the source (009/00 a, printed text, or c, printed music) contradicts its own 051", c, "%s | %s" % (rec.cf["009"], src(rec.get("content")))); return
    if rec.fmt == "um" and rec.leader[6:7] == v: add("source", "R record type of the source leader contradicts its own 181", c, "%s | %s" % (rec.leader, src(rec.get("content")))); return
    add("false", "R record type (LDR/06) not that of the content", c, src(rec.get("content")), note="content %s calls for %s" % (sorted(rec.content), "/".join(ok)))
def ldr07(rec, c, target, add, src):
    site = rec.fmt == "im" and rec.leader[8:9] == "s" and rec.cf.get("008", "")[35:36] == "w"
    if site and c.value == "i": return
    if site and c.value == "s": add("false", "R a Web site that is updated, INTERMARC 008 w, written serial (LDR/07 s), not integrating resource (i)", c, rec.cf["008"], "MARC 21 LDR/07 i: a bibliographic resource that is added to or changed by means of updates that do not remain discrete, as updating Web sites")
    s = rec.leader[8:9] if rec.fmt == "im" else rec.leader[7:8]
    if s.strip() and s in "msca" and c.value != s and not (s == "a" and c.value == "b"): add("false", "R bibliographic level (LDR/07) not that of the record", c, "leader %r" % rec.leader)
LA_CLASS = {"txt": "LinguisticObject", "tct": "LinguisticObject", "spw": "LinguisticObject", "cri": "VisualItem", "sti": "VisualItem", "si3": "VisualItem", "tdi": "VisualItem", "cop": "DigitalObject", "mm9": "DigitalObject", "cod": "DigitalObject", "ntm": "PropositionalObject", "prm": "PropositionalObject", "snd": "PropositionalObject", "tdf": "HumanMadeObject"}
def la_type(rec, c, target, add, src):
    """A class is false when none of the record's contents is an instance of it. PropositionalObject (E89) is above them all, but for
    a thing: a coin, a costume, a game are made objects (E22)."""
    v = c.value; ct = rec.content
    if rec.performance: return          # its own rule: performance()
    thing = "tdf" in ct and any(f.value.strip("[] .").lower() == "objet" for f in rec.get("gmd"))       # a fan, a screen with its picture and its words: one object
    if not ct or v == "PropositionalObject" and ct != {"tdf"} and not thing: return
    if thing and v != "HumanMadeObject": add("false", "E class %s for a content it does not describe" % v, c, src(rec.get("content", "gmd")), "CIDOC CRM 7.1 E22, E89; Linked Art 1.0", "the source calls the whole an object"); return
    if v not in {LA_CLASS.get(x) for x in ct}: add("read" if v == "DigitalObject" else "false", "E class %s for a content it does not describe" % v, c, src(rec.get("content")), "CIDOC CRM 7.1 E33, E36, E89, E22; Linked Art 1.0", "/".join(sorted(ct)))
# MODS typeOfResource, a closed list: the contents (INTERMARC 051, UNIMARC 181) of which each term is true
TYPE = {"text": "txt tct", "cartographic": "cri crm crd", "notated music": "ntm tcm", "sound recording": "prm spw snd", "sound recording-musical": "prm", "sound recording-nonmusical": "spw snd", "still image": "sti si3 cri", "moving image": "tdi",
        "three dimensional object": "tdf", "software, multimedia": "mm9 cop cod crd"}
# for a record without 051 or 181: what its type of document says (INTERMARC 009/00, UNIMARC leader/06)
CARRIER = {"im": {"a": "txt", "t": "txt", "c": "ntm", "e": "cri", "g": "prm spw snd", "h": "tdi", "i": "sti", "o": "tdf", "s": "mm9 cop cod"}, "um": {"a": "txt", "b": "txt", "c": "ntm", "d": "ntm", "e": "cri", "f": "cri", "g": "tdi", "i": "spw snd", "j": "prm", "k": "sti", "l": "mm9 cop cod", "m": "mm9", "r": "tdf"}}
def contents(rec): return rec.content or set(CARRIER[rec.fmt].get((rec.cf.get("009", "") if rec.fmt == "im" else rec.leader[6:])[:1], "").split())
WORDS = {"txt": ("text", "imprim", "serial", "série", "print"), "ntm": ("music", "score", "partition", "text", "musique"), "cri": ("carto", "image", "map"), "prm": ("sound", "sonore"), "snd": ("sound", "sonore"), "spw": ("sound", "sonore"), "tdi": ("moving", "animée", "video", "film"), "sti": ("image", "fixe", "still"), "tdf": ("object", "objet", "artifact", "three")}
def kind(rec, c, target, add, src):
    """DCMES type, "the nature or genre of the resource": the source's own words (its material designation, its genres), or the class of its content."""
    if rec.performance and EVENT_WORD.search(c.value): return
    ct = contents(rec); words = [x for k in ct for x in WORDS.get(k, ())]; exact = TYPE.get(c.value.lower())
    if exact and ct & set(exact.split()): return
    if judge(c.value, ("gmd", "file_type", "genre", "form_title", "subject"), rec)[0] == "ok": return
    if exact or not words or not any(x in c.value.lower() for x in words): add("false" if words else "read", "R type not that of the content", c, src(rec.get("content", "gmd")))
def country(rec, c, target, add, src):
    cs = [f.value.lower() for f in rec.get("country")]; v = c.value.lower()
    if v in cs and c.el == "country" or any(codes.COUNTRY.get(x) == v for x in cs): return
    cs = [x for x in cs if x != "zz"] or cs        # zz: several countries, that 040 (102) names
    add("false" if cs and all(x in codes.COUNTRY for x in cs) else "read", "A country is not the source's", c, src(rec.get("country")), "LoC UNIMARC to MARC 21, table 1" if target == "marc21" else STD[target])
KNOWN_041 = {"im": "acefhi", "um": "abcdefghij"}        # the subfields whose meaning is known here
def language(rec, c, target, add, src):
    v = c.value.lower(); says = c.a.get("says")
    if says and v in [f.value.lower() for f in rec.get("lang", "lang_orig", "lang_other")] and v not in [f.value.lower() for f in relations.meant(rec, says)] and all(f.code in KNOWN_041[rec.fmt] for f in rec.get("lang_other")):
        add("false", "R %s, of which the source says something else" % says, c, src(rec.get("lang", "lang_orig", "lang_other")), "UNIMARC 101, INTERMARC 041; MODS language@objectPart; MARC 21 041"); return
    if v in [f.value.lower() for f in rec.get(*PERM[c.el])]:
        if len(v) == 3 and v not in codes.LANGUAGE and c.a.get("code") == "code": add("breach", "V language code that is not in the list it names", c, src(rec.get(*PERM[c.el])), "ISO 639-2/B, MARC Code List for Languages")
        return
    fs = [f for f in rec.get("lang", "lang_orig", "lang_other") if f.value.lower() == v]
    if len(v) > 3 and not fs: add("read", "A language not given as a code, not checked", c, src(rec.get("lang"))); return
    add("false", "R language in another role (%s)" % fs[0].role if fs else "A absent: language", c, src(fs or rec.get("lang")))
def date008(rec, c, target, add, src):
    """008/06-14: the years are the source's, and the code of 008/06 says what they are."""
    if before_our_era(rec, type("C", (), {"value": c.value[1:5], "path": c.path, "a": c.a}), add, src): return
    t, d1, d2 = c.value[:1], c.value[1:5], c.value[5:9]; have = known_years(rec); bad = lambda what, l="false": add(l, "R 008 " + what, c, src(rec.get("date", "prod_date", "dist_date", "date8")), "MARC 21 008/06-14")
    for d in (d1, d2):
        y = d.strip(" |")
        if y and y not in ("9999", "uuuu") and not any(all(a == b or a == "u" for a, b in zip(y, h)) for h in have): bad("date that is not the source's")
    own = rec.cf.get("008", "")[6:7] if rec.fmt == "im" else rec.raw100[8:9]        # the source's own code: INTERMARC c, m and UNIMARC g, a publication over several years
    if t in "cdu" and rec.leader[8 if rec.fmt == "im" else 7:][:1] == "m":           # c, d, u are for continuing resources; a monograph over several years is m (bd008a, precedence of codes)
        if own == (t if rec.fmt == "im" else {"c": "a", "d": "b", "u": "c"}[t]): bad("code of a serial, the source's own, in a record whose leader says monograph", "source")
        else: bad("type of date of a continuing resource (%s) for a monograph" % t, "breach")
    if t == "q" and not d2.strip(" |"): bad("code q without the latest possible date (one probable date is s)", "breach")
    if t in "qcdum" and d1.isdigit() and d2.isdigit() and d1 > d2: bad("the later year written first (code %s)" % t, "source" if re.search(d1 + ".?" + d2, rec.cf.get("008", "") + rec.raw100) else "false")
    if t == "m" and own not in ("c", "m", "g") and d2.strip(" |") in ("", d1): bad("code m (several years) for a single year")
def known_years(rec):
    out = set()
    for f in rec.get("date", "prod_date", "dist_date", "copyright_date", "print_date", "date_other", "capture_date", "date8", "numbering", "codeddate"):
        out |= {x.replace(".", "u").replace("-", "u").replace("?", "u").replace(" ", "u") if not x.isdigit() else x for x in re.findall(r"\d{4}|\d{3}[.\-? ]|\d\d[.\-? ]{2}|(?<!\d)\d\.{3}", f.value)}
        out |= {y[:-2] + e for y, e in re.findall(r"(\d{4})[-/](\d{2})(?!\d)", f.value)}
    if rec.fmt == "im": out |= set(re.findall(r"\d{4}", rec.cf.get("008", "")[8:28]))        # cq 1870 1910: the years between which it was made
    return out
def classification(rec, c, target, add, src):
    """A class number, in the scheme its own field names: INTERMARC and UNIMARC 676 Dewey, 675 UDC, 680 and 686 another one."""
    said = (c.a.get("scheme") or "").lower(); std = {"marc21": "MARC 21 080, 082, 084", "mods": "MODS 3.7 classification@authority, @edition"}.get(target, STD[target])
    st, fs, n = judge(c.value, ("class",), rec)
    if st == "role" and all(f.role == "class_other" for f in fs): add("false", "R caption or edition of a class written as its number", c, src(fs), std); return
    if st not in ("ok", "multi"): verdict(st, fs, n, c, add, src, "class"); return
    fs = [f for f in rec.get("class") if find(toks(f.value), toks(c.value)) >= 0] or fs; own = {{"676": "ddc", "675": "udc"}.get(f.tag, "other") for f in fs}
    if c.path.startswith("084") and not said: add("breach", "V 084 without $2, the scheme of the number", c, src(fs), "MARC 21 084 $2")
    if said and {"ddc": "ddc", "udc": "udc"}.get(said, "other") not in own: add("false", "R class number said to come from another scheme", c, src(fs), std, "stated: %s, source: %s" % (said, "/".join(sorted(own))))
    ed = compact(c.a.get("edition") or ""); eds = {compact(v) for _, _, s, n in rec.fields if n in {f.n for f in fs} for k, v in s if k == "v"}
    if ed and not c.path.startswith("084") and ed not in eds: add("false", "A edition of the scheme that the source does not give", c, src(fs), std, "source: %s" % sorted(eds))
def measure(rec, c, target, add, src):
    fs = rec.get("dims", "extent", "duration", "illus"); v = c.value.replace(",", ".").rstrip("0").rstrip(".") if "." in c.value else c.value
    if v not in {x.replace(",", ".") for f in fs for x in re.findall(r"\d+(?:[.,]\d+)?", f.value)}: add("false", "A absent from the source: measure", c, src(fs), "CIDOC CRM E54, P90")
def object_maker(rec, c, target, add, src):
    """Who made an object, by the production (CIDOC CRM E12) itself: a heading, or the maker that the imprint names."""
    (agent if candidates(rec, Counter(toks(c.value))) else text_claim)(rec, c, target, add, src)
def unknown(rec, c, target, add, src):
    st, fs, n = judge(c.value, tuple(rec.byrole), rec)
    if st in ("absent", "partial", "altered"): add("read", "A value in an element the checker does not know, not in the source", c, "", note=n)
    else: add("read", "R element the checker does not know", c, src(fs))

# ------------------------------------------------------------ text and dates
LABELLED = {"Collection": SERIES}        # the word "Collection" is true of every series
def no_place(v): return [t.lower() for t in toks(v)] in (["s", "l"], ["sl"])
def no_name(v): return [t.lower() for t in toks(v)] in (["s", "n"], ["sn"])
def record_level(rec, doc, target, add):
    if target == "marc21": reviews(rec, doc, add)
    """What takes two fields of the output to see."""
    if target != "marc21": return
    last_transaction(rec, doc, add); closed(rec, doc, add)
    own = {i[0] for t, i, _, _ in rec.fields if t == ("101" if rec.fmt == "um" else "041")} & set("0123")
    for t, i1, _, s in doc.fields:
        if t != "041" or i1 not in "01": continue
        orig = [v for c, v in s if c == "h"]; same = set(orig) <= {v for c, v in s if c == "a"}; c = type("C", (), {"path": "041", "value": "%s# %s" % (i1, " ".join("$%s %s" % x for x in s)), "a": {}})
        if own and (i1 == "0") != (min(own) == "0") and (rec.fmt == "um" or i1 == "0") or not own and i1 == "0" and orig and not same:
            add("false", "R 041 first indicator: whether the text is a translation is not what the source says", c, rec.raw("101" if rec.fmt == "um" else "041"), "MARC 21 041 ind1; LoC UNIMARC to MARC 21, 101")
def reviews(rec, doc, add):
    """MARC 21 520, first indicator: blank, a summary; 1, a review. INTERMARC 833 and UNIMARC 329 are what a critic says of the document."""
    for t, i1, _, s in doc.fields:
        text = norm(next((v for c, v in s if c == "a"), "")) if t == "520" else ""
        if not text: continue
        own = {f.role for f in rec.get("abstract", "review") if f.value == text}
        if own == {"review"} and i1 != "1" or own == {"abstract"} and i1 == "1": add("false", "R 520 first indicator: a %s presented as a %s" % (("critical review", "summary") if i1 != "1" else ("summary", "review")), at("520", "%s# $a %s" % (i1, text[:120])), rec.raw("833", "329"), "MARC 21 520 ind1: # Summary, 1 Review")
def at(path, value): return type("C", (), {"path": path, "value": value, "a": {}})
def last_transaction(rec, doc, add):
    """005, "date and time of latest transaction", yyyymmddhhmmss.f: the time that the converter was given for the lot (Doc.loaded). When
    that is not known: no earlier than UNIMARC 801 $c."""
    for v in doc.f005:
        std = "MARC 21 005; LoC UNIMARC to MARC 21, 005"; known = [compact(x) for t, _, s, _ in rec.fields if t == "801" and rec.fmt == "um" for k, x in s if k == "c" and len(compact(x)) == 8]
        if not re.fullmatch(r"\d{4}(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])([01]\d|2[0-3])[0-5]\d[0-5]\d\.\d", v): add("breach", "V MARC 21 005 that is no date and time yyyymmddhhmmss.f", at("005", v), "", std)
        elif doc.loaded and v[:14] != compact(doc.loaded)[:14]: add("false", "A 005 that is not the time of the transaction", at("005", v), "transaction time given to the converter: " + doc.loaded, std)
        elif not doc.loaded and known and v[:8] < min(known): add("false", "A 005 earlier than the last transaction the source states", at("005", v), rec.raw("801"), std)
def closed(rec, doc, add):
    """A title the cataloguer made, in brackets: what 245 opens it closes."""
    for t, _, _, s in doc.fields:
        v = " ".join(x for _, x in s)
        if t == "245" and v.count("[") != v.count("]") and all(f.value.count("[") == f.value.count("]") for f in rec.get(*TITLE, "resp")): add("false", "A bracket of 245 opened and not closed, or closed and not opened", at("245", v), rec.raw("243", "245", "200"), "ISBD A.3.2.6: square brackets enclose")
def text_claim(rec, c, target, add, src):
    v, el = c.value, c.el; perm = permitted(c, target, rec)
    if perm and target == "mods" and rec.performance and c.path.startswith("originInfo/"): perm += GIVEN.get(el, ())
    if perm is None: add("read", "R element the checker does not know", c, el); return
    if c.a.get("actor"):
        if no_name(v): add("false", "E 'sine nomine' made an actor", c, src(rec.get("publisher")), "ISBD: [s.n.] states that no publisher is known; CIDOC CRM E39"); return
        events.fused(rec, c, add, src)
    if el.endswith("place") and no_place(v) and c.a.get("node"): add("false", "E 'sine loco' made a place", c, src(rec.get("place")), "ISBD: [S.l.] states that no place is known; CIDOC CRM E53"); return
    if el.endswith("place") and re.search(r"\d{4}|(1\d|20)\.\.", v) and any(set(toks(v)) <= set(toks(f.value)) for f in rec.get("place", "prod_place")): add("source", "A the source has a date in its place subfield", c, src(rec.get("place", "prod_place"))); return
    if c.a.get("node") and el in ENTITY:
        why = entity.place(rec, v) if el.endswith("place") else entity.actor(v)
        if why: add("false", "E a phrase of the imprint made a place" if el.endswith("place") else "E a phrase of the imprint made an actor", c, src([f for f in rec.facts if toks(f.value) == toks(v)][:2] or judge(v, perm, rec)[1]), "CIDOC CRM E53, E39, P1 E41; Linked Art Place, Group: the name of the entity. ISBD 4, RDA 2.8: the wording belongs to the statement", why); return
        if judge(v, perm, rec)[0] in ("truncated", "absent", "role") and entity.taken_out(rec, el, v): return
    if c.a.get("stated") and el in ENTITY and judge(v, perm, rec)[0] in ("truncated", "absent", "role") and entity.taken_out(rec, el, v): return        # Linked Art gives the name as words of the activity
    if v.startswith("urn:") and el.startswith(("title", "uniform", "place", "subject")): add("false", "A internal identifier shown in place of a name or title", c, src(rec.get("title"))); return
    if re.fullmatch(r"\[no title in its source\]", v): untitled(rec, c, add, src); return
    said = re.match(r"(Collection) : (.+)", v) if el == "note" and target == "dc" else None
    if said: v, perm = said.group(2), LABELLED[said.group(1)]     # a description that names what it describes
    if el == "note" and c.a.get("display") and displayed(rec, c, target, add, src): return
    if el == "carto_math" and scaled(rec, v): return
    if c.path in PART_OF and any(f.role in ALT and f.code == PART_OF[c.path] and toks(f.value) == toks(v) for f in rec.facts): return
    st, fs, n = judge(v, perm, rec)
    if st == "ok": agreed(rec, c, fs, target, add, src)
    elif el == "note" and not said and (introduced(rec, c, add, src) or named(rec, c, target, add, src)): pass
    elif not explained(rec, c, st, fs, perm, target, add, src): verdict(st, fs, n, c, add, src, el)
def thesis(rec, v):
    """Thèse de doctorat : Médecine : Paris, 1874 ; n° 431. The number of a thesis, INTERMARC and UNIMARC 328 $u, introduced as one."""
    m = re.search(r"\bn° ?(\S+)$", v)
    return bool(m) and any(t == "328" and ("u", m.group(1)) in s and not cover(toks(v[:m.start()] + m.group(1)), rec.fbyn.get(n, ()))[1] for t, _, s, n in rec.fields)
ENTITY = {"place", "make_place", "made_place", "dist_place", "print_place", "prod_place", "thing_place", "publisher", "maker", "made_by", "object_maker", "distributor", "printer", "producer"}
PART_OF = {"246$n": "h", "246$p": "i", "titleInfo[alternative]/partNumber": "h", "titleInfo[alternative]/partName": "i"}        # the part of a variant title is in the field of that title: 750 $i New York
def scaled(rec, v):
    """1:25 000, a scale that the source codes as a number (INTERMARC 042 $b, UNIMARC 123 $b)."""
    m = re.fullmatch(r"(?:échelle )?1\s?[:/]\s?([\d\s.]+)", v, re.I)
    return bool(m) and re.sub(r"\D", "", m.group(1)) in {f.value.lstrip("0") for f in rec.get("mathcode") if f.code == "b"}
def named(rec, c, target, add, src):
    """A note that says what it gives, with words that are not those of its field: "Reproduit comme : …", "Titre développé : …"."""
    if part_number(rec, c, add, src): return True
    if thesis(rec, c.value): return True
    m = re.match(r"([^:]{2,70}?)\s*: (.+)", c.value)
    if not m: return False
    if spoken(rec, c, m.group(1), m.group(2), add, src): return True
    if said(m.group(1)) in relations.WORDS:
        c.a.update(rel=("statement", None, ""), words=[m.group(1)], vals=[m.group(2)], numbers=relations.in_words(m.group(2))); related(rec, c, target, add, src); return True
    return label(rec, c, m.group(1), m.group(2), add, src)
def displayed(rec, c, target, add, src):
    """MODS note@displayLabel: what the note is, in words beside it."""
    k = said(c.a["display"]); coded = {x.lower(): rule for x, rule in CODED_KIND.items()}
    if k in coded: coded[k](rec, c, target, add, src); return True
    if own_label(rec, c.a["display"], c.value) or label(rec, c, c.a["display"], c.value, add, src, "MODS 3.7 note@displayLabel"): return True
    add("read", "R label in words that the checker does not know", c, c.a["display"], "MODS 3.7 note@displayLabel"); return False
def holding(rec, c, target, add, src):
    """What MODS location/holdingSimple says of a copy: its words are the source's, or name one who owned, bound or gave it."""
    m = re.match(r"([^:]{2,70}?)\s*: (.+)", c.value)
    if m and spoken(rec, c, m.group(1), m.group(2), add, src): no_copy(rec, c, m.group(2), add, src, "MODS 3.7 location: the institution that holds the resource, and its copy"); return
    st, fs, n = judge(c.value, tuple(rec.byrole), rec)
    if st in ("absent", "partial", "altered"): verdict(st, fs, n, c, add, src, "what is said of a copy")
def field_label(rec, c, target, add, src):
    """MARC 21 246 $i: what the title is. By the words of the source, or by others that are true of the field."""
    of = re.sub(r"\s*:$", "", c.a["of"])
    if own_label(rec, c.value, of) or label(rec, c, c.value, of, add, src, "MARC 21 246 $i"): return
    add("read", "R label in words that the checker does not know", c, of, "MARC 21 246 $i")
def introduced(rec, c, add, src):
    """A note made of one coded field and of the word by which the BnF's own conversion introduces that field (tables.INTRO)."""
    m = re.match(r"(\w[^:]{3,30}?) : (.+)", c.value); word = m and m.group(1)
    if word and rec.fmt == "im" and word.lower() in SHOWN: return shown(rec, c, SHOWN[word.lower()], m.group(2), add)
    if rec.fmt != "im" or word not in T.INTRO.values(): return False
    whole = [(t, i, n) for t, i, _, n in rec.fields if n in rec.fbyn and not cover(toks(m.group(2)), rec.fbyn[n])[1]]
    if any(T.INTRO.get((t, i[0]), T.INTRO.get((t, None))) == word for t, i, _ in whole): return True
    if not whole: return False
    fs = rec.fbyn[whole[0][2]]
    add("false", "N a coded note introduced as one of another kind", c, src(fs), "INTERMARC %s" % whole[0][0], "the word is that of %s" % "/".join(t + (i and " ind1 " + i or "") for (t, i), w in T.INTRO.items() if w == word))
    return True
SHOWN = {"représentation": "described", "représentations": "described", "création": "first", "première": "first", "première représentation": "first", "créé": "first", "autre représentation": "other", "autres représentations": "other", "reprise": "other"}
def shown(rec, c, said, value, add):
    """A performance and the word that says which one. INTERMARC 265: the performance that the record describes; 315: the first one of the
    show (its date is never later; 044 $e codes it d when it is the one described, r when that one is a revival)."""
    own = [(f.tag, {compact(x.value) for x in rec.fbyn[f.n] if compact(x.value)}) for f in {x.n: x for x in rec.facts if x.tag in ("265", "315") and x.n in rec.fbyn}.values() if not cover(toks(value), rec.fbyn[f.n])[1]]
    told = rec.described_on(); raw = rec.raw("265", "315", "044"); std = "INTERMARC 265 (performance), 315 (first performance), 044"; only_date = len(compact(value)) >= 4 and any(d.startswith(compact(value)) for d in told) and re.fullmatch(r"[\d\s./-]+", value)
    either = rec.described_on(True); possible = any(t == "315" and d and d <= either for t, d in own)
    described = any(t == "265" for t, _ in own) or only_date or any(t == "315" and d and d <= told for t, d in own); first = any(t == "315" for t, _ in own)
    if not own and not only_date: return False
    if said == "described" and not (described or possible): add("false", "E another performance (315) given as the one described (265)", c, raw, std)
    elif said == "first" and not first: add("false", "E the performance described (265) given as the first one", c, raw, std)
    elif said == "other" and described: add("false", "E the performance described given as another one", c, raw, std)
    return True
def another_name(rec, c, fs):
    """DCMES title, "a name given to the resource": a parallel title, a title after the first in an item without a collective one, the
    title of the part, each in a dc:title of its own, when another dc:title gives the title proper."""
    first = rec.get("title")[:1]; return not first or any(find(t, toks(first[0].value.replace("*", ""))) >= 0 for t in c.a.get("beside", ()))
def untitled(rec, c, add, src):
    own = rec.get(*TITLE, *ALT)
    if own: add("false", "A the record is said to have no title, it has one", c, src(own))
def agreed(rec, c, fs, target, add, src):
    """The words are those of one source field: are they whole, in order, with their punctuation, and is the title proper there?"""
    v, el = c.value, c.el
    if c.path[:4] in ("240$", "130$", "243$"): uniform_parts(rec, c, add, src)
    if c.path[:3] in VARIANT_FIELD: variant(rec, c, fs, add, src)
    if el != "subtitle": punct(c, fs, add, src, rec.facts)
    if c.a.get("of"): own_title(rec, c, fs, add, src)
    skipped(rec, c, fs, add, src)
    if el == "url" and not ADDRESS.match(c.value): add("source", "A an address that is none: the source has a number there", c, src(fs), "MARC 21 856 $u, MODS 3.7 location/url: a URI")
    if el == "note": note(rec, c, fs, add, src)
    if el in ("title", "title_main", "title_any") and fs: supplied(rec, c, fs, target, add, src)
    if el not in ("title", "title_main") or not fs: return
    if re.search(r"(^|\s)\*\w", v) and any("*" in f.value for f in fs): add("false", relations.FILING, c, src(fs), "INTERMARC/UNIMARC (BnF): * marks where filing starts, it is not part of the title", "the BnF's own Dublin Core leaves it")
    first = [f for f in fs if f.role == "title"]
    if target == "dc" and not first and another_name(rec, c, fs): return
    if not first and rec.get("title") and not (target == "mods" and all(f.role in ("title_same", "title_diff") for f in fs)): add("false" if target in ("mods", "marc21") else "read", "R title without the title proper", c, src(fs))
    if first and len(fs) > 1 and out_of_order(rec, v, fs) and not any(toks(f.value) == toks(v) for f in rec.facts): add("read", "A title parts in another order", c, src(fs))
    if c.path == "245$a": filing(c, fs, add, src)
def supplied(rec, c, fs, target, add, src):
    """INTERMARC 243: a title the cataloguer made. MARC 21 and MODS, which describe what is transcribed, have a mark for it. The mark is
    false on a title taken from the document."""
    raw = c.a.get("raw") or ""; marked = c.a.get("supplied") == "yes" or raw.lstrip().startswith("[")
    if marked and not any(f.tag == "243" or "[" in f.value for f in fs) and not any("[" in f.value and toks(f.value) == toks(c.value) for f in rec.facts):
        add("false", "A a transcribed title marked as made by the cataloguer", c, src(fs), "ISBD A.7; MODS 3.7 titleInfo@supplied: not on the resource"); return
    if target not in ("mods", "marc21") and "[" in raw and raw.count("[") != raw.count("]") and all(f.value.count("[") == f.value.count("]") for f in fs): add("false", "A bracket of a title opened and not closed", c, src(fs), "ISBD A.3.2.6: square brackets enclose")
    if target not in ("mods", "marc21") or c.a.get("supplied") == "yes" or "[" in raw or c.el == "title_any" or not all(f.tag == "243" for f in fs): return
    add("false", "A a title made by the cataloguer given as transcribed, without brackets", c, src(fs), "ISBD A.7 and 1.1; MODS 3.7 titleInfo@supplied" if target == "mods" else "ISBD A.7 and 1.1; MARC 21 245 (LDR/18 i)", "INTERMARC 243; the BnF's UNIMARC 200 and Dublin Core bracket it")
def out_of_order(rec, v, fs):
    """Is the value something else than subfields of one field taken in their order? Two subfields may hold the same words."""
    vt = toks(v); own = [toks(f.value) for f in sorted((f for f in rec.fbyn[fs[0].n] if toks(f.value)), key=lambda f: f.pos)]; ends = {0}
    for t in own: ends |= {i + len(t) for i in ends if vt[i:i + len(t)] == t}
    return len(vt) not in ends
def own_title(rec, c, fs, add, src):
    """A subtitle belongs to the title it follows."""
    for f in [x for x in rec.facts if x.value in {f.value for f in fs} and x.n >= 0]:      # the same words may follow several titles
        t = [x for x in rec.fbyn[f.n] if x.role in ("title", "title_same", "title_diff", "parallel") and x.pos < f.pos]
        if f.role not in ("title_other", "parallel_other") or not t or find(toks(t[-1].value), toks(c.a["of"])) >= 0 or find(toks(c.a["of"]), toks(t[-1].value)) >= 0: return
    add("false", "A subtitle given to another title", c, src(fs), "MODS 3.7 titleInfo: one title with its subTitle", "it follows " + t[-1].value)
def skipped(rec, c, fs, add, src):
    """A title and a subtitle in one value: the subtitle is that of this title, not of one that the value leaves out between them: 247 $a Kleine
    Suite $e op. 13 $b Improvisation $e op. 29b, written "Kleine Suite : op. 13 : op. 29b"."""
    if len({f.n for f in fs}) != 1 : return
    own = [x for x in rec.fbyn[fs[0].n] if x.code in "abc" and x.role not in ("gmd", "resp")] if fs[0].tag in HEADS_A_TITLE[rec.fmt] else []
    if any(not out_of_order(rec, c.value, xs[:1]) and not any(x.tag in HEADS_A_TITLE[rec.fmt] for x in xs) for n, xs in rec.fbyn.items() if n >= 0 and xs): return       # a field of its own says so: 750 $a
    if c.path.endswith("subTitle"): return         # MODS says which title is his: own_title
    if own and c.path.endswith("$b"): fs = fs + ([x for x in own if x.code in "ab" and toks(x.value) == toks(c.a.get("beside") or "")] or own[:1])          # the title is beside, in $a
    for f in fs:
        if f.code != "e" or any(x.value == f.value and x.pos != f.pos for x in rec.fbyn[f.n]): continue
        t = [x for x in own if x.pos < f.pos]
        if t and not any(toks(t[-1].value) == toks(x.value) for x in fs) and find(toks(t[-1].value), toks(c.value)) < 0 and find(toks(c.value), toks(t[-1].value)) < 0: add("false", "A subtitle given to another title", c, src(fs), "ISBD 1.4: other title information follows the title it belongs to", "%s follows %s" % (f.value, t[-1].value)); return
HEADS_A_TITLE = {"im": ("245", "247"), "um": ("200", "510")}      # $a, then further titles, each with its own $e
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
    if st == "truncated" and el in NAMED and any(toks(bare(f.value)) == toks(v) for f in fs + rec.get(*NAMED)): return True       # Telsev, for Telsev [distrib.]
    if st == "multi" and el in ("note", "contents", "series", "extent", "title_alt", "title_any"): return True
    if st == "truncated" and el in ("note", "resp", "abstract", "contents"): add("false", "N note cut short", c, src(fs)); return True
    if el in ("title", "title_main") and (st in ("role", "multi") or st == "truncated" and el == "title"):
        st2, fs2, _ = judge(v, TITLE + ("parallel",), rec)
        if st2 == "ok" and target == "dc" and not any(f.role == "title" for f in fs2) and another_name(rec, c, fs2): return True
        if st2 == "ok": add("false" if target in ("mods", "marc21") else "read", "A title proper merged with " + "/".join(sorted({f.role for f in fs2} - {"title"})), c, src(fs2), "MODS titleInfo/subTitle, partNumber, partName" if target == "mods" else "MARC 21 245 $b $n $p"); return True
        st2, fs2, _ = judge(v, TITLE + ALT, rec)
        if st2 == "ok":
            skipped(rec, c, fs2, add, src)
            if target != "dc" and rec.get("title"): add("false", "R title of the record taken from its " + "/".join(sorted({f.role for f in fs2} - set(TITLE)) or ["titles"]), c, src(fs2 + rec.get("title")[:1]), "ISBD 1.1; the record has a title proper of its own")
            return True
    if c.path in ("246$n", "246$p") and st == "role" and all(f.code == {"n": "h", "p": "i"}[c.path[-1]] and f.tag not in ("143", "503") for f in fs): return True       # the part of a variant or parallel title. 503 $h is the quality of a person: Henri II, roi de France
    if c.path in ("245$p", "246$p"):          # $b is not repeatable: the subtitle of a part stands after the title of the part, in $p (MARC 21 245 $b)
        st2, fs2, _ = judge(v, ("part_title", "title_other"), rec)
        if st2 == "ok" and fs2[0].role == "part_title" and not out_of_order(rec, v, fs2) and {f.role for f in fs2} == {"part_title", "title_other"}: return True
    if c.path in ("245$b", "245$c") and st in ("role", "multi") and further_titles(rec, c): return True
    if el == "uniform" and st in ("role", "multi"):
        st2, fs2, _ = judge(v, ("uniform", "form_title", "orig_title"), rec)
        if st2 == "ok": add("read", "R uniform title taken from " + "/".join(sorted({f.role for f in fs2} - {"uniform"})), c, src(fs2)); return True
        if target in ("ntriples", "turtle", "linked-art") and all(f.role in TITLE + ALT for f in fs): add("read", "R the Work bears the title of the Manifestation", c, src(fs)); return True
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
# where MARC 21 240 and 130 put the subfields of UNIMARC 500 (LoC table, 500) and of INTERMARC 144, 145, 141 (the 500 that the BnF's UNIMARC makes of them)
PARTS = {"um": {"a": "a", "h": "n", "i": "p", "k": "f", "l": "k", "m": "l", "n": "g", "q": "s", "r": "m", "s": "n", "t": "o", "u": "r", "w": "ok"}, "im": {"a": "a", "h": "n", "i": "p", "m": "l", "d": "fg", "e": "g", "f": "fg", "q": "s", "b": "m", "k": "n", "n": "n", "p": "n", "l": "k", "j": "f"}}
def uniform_parts(rec, c, add, src):
    """Each part of a uniform title in the subfield that means it; $a holds the title alone."""
    code = c.path[-1]; where = PARTS[rec.fmt]; std = "MARC 21 240, 130, 730; LoC UNIMARC to MARC 21, field 500"
    if code == "k" and re.match(r"arr(\.|ang)", c.value, re.I): add("false", "R part of the uniform title in the subfield of another", c, src(judge(c.value, ("uniform", "form_title"), rec)[1]), std, "an arrangement is $o, arranged statement for music; $k is a form (Selections)"); return
    if code == "o" and re.match(r"arr(\.|ang)", c.value, re.I): return
    fs = [f for f in judge(c.value, ("uniform", "form_title", "orig_title"), rec)[1] if f.code in where and f.tag in ("140", "144", "145", "741", "744", "745", "500", "501")]
    good = [f for f in rec.get("uniform", "form_title") if code in where.get(f.code, "")]
    fs = [f for f in fs if code not in where[f.code] and not any(find(toks(a.value), toks(f.value)) >= 0 for a in good)]
    if fs: add("false", "R language, form or part of the uniform title written in its $a" if code == "a" else "R part of the uniform title in the subfield of another", c, src(fs), std, "; ".join("%s belongs in $%s" % (f.value, "/".join(where[f.code])) for f in fs))
# the type that MARC 21 246 gives to a variant title (second indicator), by the source field: LoC UNIMARC to MARC 21, 510-540; INTERMARC by the UNIMARC that the BnF makes of it
VARIANT_FIELD = ("246", "222", "210")
TYPE_246 = {"um": {"200": "1", "510": "1", "512": "4", "513": "5", "514": "6", "515": "7", "516": "8"}, "im": {"247": "1", ("750", "1"): "1", ("750", "4"): "4"}}
TYPE_NAME = {"0": "portion of title", "1": "parallel title", "2": "distinctive title", "4": "cover title", "5": "added title page title", "6": "caption title", "7": "running title", "8": "spine title"}
def variant(rec, c, fs, add, src):
    """A variant title is of the type that its own field says. Blank (no type) and 3 (other title) say nothing that can be false."""
    tag, i2 = c.path[:3], c.a.get("ind", "  ")[1]; same = [f for f in rec.get(*ALT, *TITLE) if toks(f.value) == toks(c.value)] + fs; std = "MARC 21 %s; LoC UNIMARC to MARC 21, 5XX" % tag
    if tag != "246":
        if not any(f.role == {"222": "key_title", "210": "abbr_title"}[tag] for f in same): add("false", "R title written in %s, whose field is another" % tag, c, src(fs), std)
        return
    if i2 not in TYPE_NAME or "a" != c.path[-1]: return
    ind = {n: i[1] for _, i, _, n in rec.fields}; types = {TYPE_246[rec.fmt].get(f.tag) or TYPE_246[rec.fmt].get((f.tag, ind.get(f.n))) for f in same}
    if i2 == "0" and any(find(toks(f.value), toks(c.value)) >= 0 for f in rec.get(*TITLE)): return
    if i2 not in types: add("false", "R variant title of a type that its field does not say", c, src(fs), std, "246 second indicator %s: %s" % (i2, TYPE_NAME[i2]))
NAMED = ("publisher", "producer", "maker", "object_maker", "distributor", "made_by", "printer")
FUNCTION_OF = {"publisher": ("3250", "3210", "3260", "3990", "3160", "3170", "3150", "650", "310", "160", "630"), "printer": ("3060", "610"), "distributor": ("3210", "3190", "310")}
FUNCTION_OF.update({"maker": FUNCTION_OF["publisher"], "object_maker": FUNCTION_OF["publisher"], "producer": FUNCTION_OF["publisher"], "made_by": FUNCTION_OF["printer"]})
def by_heading(rec, c, el):
    """The name is that of a heading: every heading of this name counts, one of them must have the function."""
    hs = [h for h in rec.heads if not Counter(toks(h.name())) - Counter(toks(c.value)) and not Counter(toks(c.value)) - Counter(toks(" ".join(x for _, x in h.parts + h.quals)))]
    return any(k in FUNCTION_OF[el] for h in hs for k in h.codes)
def stated_country(rec, c, target, add, src):
    if c.value.lower() not in [f.value.lower() for f in rec.get("country")]: verdict("absent", rec.get("country"), "", c, add, src, "country")
def stated_year(rec, c, target, add, src):
    """The coded date of the record (008, 044; 100): every year of it is the source's."""
    ys = re.findall(r"\d{4}", c.value)
    if judge(c.value, ("date8", "codeddate", "date", "prod_date", "copyright_date", "perf_date"), rec)[0] != "ok" and not (ys and set(ys) <= known_years(rec)): verdict("absent", rec.get("date8", "date"), "", c, add, src, "date")
CODED_KIND = {"Country of Publication or Production": stated_country, "Date of Publication or Production": stated_year}
ADDRESS = re.compile(r"[a-z]+:\S|www\.|ark:", re.I)
def is_object(rec):
    """One object, a medal, a coin, a costume: INTERMARC 009/00 o or p, and 051 tdf, with the picture or the words that it bears (sti, txt: a fan, a hand screen). Its 260 says who made it, where and when: it was not published (RDA 2.7; CIDOC CRM E12)."""
    return "tdf" in rec.content and rec.content <= {"tdf", "sti", "txt"} and (rec.cf.get("009", "")[:1] in ("o", "p") if rec.fmt == "im" else rec.leader[6:7] == "r")
def unpublished(rec):
    """What was made and not published (RDA 2.7; MARC 21 264 second indicator 0): a single object, or a manuscript, whose INTERMARC 260 says where and when it was written.
    INTERMARC 009/00 t, and 009/01 d of printed music and maps; UNIMARC leader/06 b, d, f."""
    k = rec.cf.get("009", "")[:2]; return is_object(rec) or (k[:1] == "t" or k in ("cd", "ed") if rec.fmt == "im" else rec.leader[6:7] in "bdf")
def statement(rec, c, target, add, src):
    """A statement of the description, transcribed: the parts of one field, in its order."""
    if re.fullmatch(r"\d{4}(-\d{4})?", c.value) and before_our_era(rec, c, add, src): return
    ks = [k for k in c.a["kinds"] if k in STATEMENT or k in CODED_KIND]
    if not ks and any(said(k) in relations.WORDS for k in c.a["kinds"]): c.a.update(rel=("statement", None, ""), words=c.a["kinds"][:1], vals=[c.value], numbers=relations.in_words(c.value)); related(rec, c, target, add, src); return
    if not ks and any(label(rec, c, k, c.value, add, src) for k in c.a["kinds"]):
        st, fs, _ = judge(c.value, ("parallel", "parallel_other"), rec)
        if st == "ok" and fs: skipped(rec, c, fs, add, src)
        return
    if not ks and set(c.a["kinds"]) & {"Number of a Part"} and part_number(rec, c, add, src): return
    if not ks and set(c.a["kinds"]) & {"Provenance Statement", "Acquisition Statement"}: provenance(rec, c, add, src); return
    if not ks: add("read", "R statement of a kind the checker does not know", c, str(c.a["kinds"])); return
    if ks[0] == "Material Specific Statement" and scaled(rec, c.value): return
    if ks[0] in CODED_KIND: CODED_KIND[ks[0]](rec, c, target, add, src); return
    st, fs, n = judge(c.value, STATEMENT[ks[0]] + (imprint("pub") if ks[0] == "Production Statement" and unpublished(rec) else ()), rec)
    if st == "ok" and ks[0] == "Publication Statement" and fs and all(f.role in imprint("print")[3:] for f in fs): verdict("role", fs, n, c, add, src, ks[0]); return
    if st == "multi" and ks[0] in ("Language Statement", "Physical Statement", "Series Statement"): return
    if st != "ok": verdict(st, fs, n, c, add, src, ks[0]); return
    if len(fs) > 1 and out_of_order(rec, c.value, fs) and not any(not out_of_order(rec, c.value, xs) for xs in rec.fbyn.values() if xs and xs[0].n >= 0): add("read", "A parts of a statement in another order", c, src(fs))
    skipped(rec, c, fs, add, src)
    if any(f.role == "imprint_transcribed" for f in fs) and not cover(toks(c.value), rec.get("place_norm", "printer_norm", "date"))[1]: return        # the normalized forms, not the transcription of the same words
    punct(c, fs, add, src, rec.facts)
def no_copy(rec, c, who, add, src, std):
    if not any(T.of_copy(rec.fmt, k) for _, h in candidates(rec, Counter(toks(who))) for k in h.codes): add("false", "R provenance stated of one who had no copy", c, src(rec.get("agent")), std)
def provenance(rec, c, add, src):
    """Who had a copy before, in words: a note of the source on its copies, or a heading and its function."""
    m = re.match(r"([^:]{2,70}?)\s*: (.+)", c.value)
    if m and spoken(rec, c, m.group(1), m.group(2), add, src):
        no_copy(rec, c, m.group(2), add, src, "AAT 300435438 provenance statement"); return
    st, fs, n = judge(c.value, ("note", "holding"), rec)
    if st != "ok": verdict(st, fs, n, c, add, src, "provenance")
def performance(rec, doc, target, add, src):
    """INTERMARC record type v, a show: an event (LRMoo F31, CIDOC CRM E7), not a publication."""
    bad = lambda what, el, std: add("false", "E a performance stated as " + what, type("C", (), {"path": el, "value": doc.ark, "a": {}}), rec.raw("265", "245"), std, "leader %r, record type v" % rec.leader)
    if doc.show: return
    if target in ("ntriples", "turtle"): bad("a publication (F3 Manifestation)", "F3", "LRMoo 1.0 F31 Performance; CIDOC CRM E7")
    elif target == "linked-art": bad("an object (%s)" % doc.node.get("type"), "type", "Linked Art 1.0 Activity; CIDOC CRM E7")
    elif target == "marc21": bad("a bibliographic item", "LDR", "MARC 21 LDR/06-07")
    elif target == "mods" and any(c.el in ("date", "publisher") for c in doc.claims): bad("a publication", "originInfo", "MODS 3.7 originInfo")

DAY = re.compile(r"\d{4}-\d\d-\d\d|\d{8}")        # a day, which a year of the source does not give
PRINTED = re.compile(r"\W*(impr(imé|ession)?|tirage)\b", re.I)       # a date of printing, by its own words, wherever it stands
def before_our_era(rec, c, add, src):
    """475 BC is coded -0475 (INTERMARC 008), -0474 in W3CDTF and ISO 8601, and code b with blank dates in MARC 21 008: 0475 alone is a year of our era. -> True when nothing is left to say"""
    if not rec.bc: return False
    ys = [(m.group(1), m.group(2)) for m in re.finditer(r"(?<!\d)(-?)(\d{4})(?!\d)", c.value)]
    if re.fullmatch(r"-\d{4}", c.value) and "%04d" % (int(c.value[1:]) + 1) in rec.bc: return True
    if ys and re.fullmatch(r"[-\d\s/|]+", c.value.lstrip("bcdmqrstu")) and (c.value[:1] not in "-" or len(c.value) > 5) and any(y in rec.bc and not (sign and m == 0) for m, (sign, y) in enumerate(ys)): add("false", "A a year before our era given as one of our era", c, rec.raw("008") + " " + src(rec.get("date", "prod_date")), "ISO 8601, W3CDTF: a minus sign; MARC 21 008/06 b, and 046"); return True
    return False
def date(rec, c, target, add, src):
    if before_our_era(rec, c, add, src): return
    v = c.value; perm = permitted(c, target, rec) or PERM["date"]; fs = rec.get(*perm)
    if target == "mods" and rec.performance and c.path.startswith("originInfo/"): perm += GIVEN.get(c.el, ())
    if "print_date" in perm and any(PRINTED.match(f.value) and (toks(f.value) == toks(v) or re.fullmatch(r"\d{4}", v) and v in f.value) for f in rec.get("date", "dist_date", "prod_date")): return
    if "perf_date" in perm and re.fullmatch(r"[\d\s./-]+", v) and len(compact(v)) in (4, 6, 8) and any(d.startswith(compact(v)) for d in rec.described_on()): return      # 1985-03-06, 19850306
    if DAY.fullmatch(v) and not any(compact(v) in compact(f.value) for f in rec.facts if f.role.endswith("date") or f.role in ("date_other", "codeddate", "numbering")): verdict("absent", fs, "", c, add, src, "date"); return
    if re.search(r"\d[?.]", v) and all(x in rec.dates8 for x in v.split("-")): return          # 18??, 19??-199?: unknown years as the coded field writes them
    st, u, n = judge(v, perm, rec); ys = re.findall(r"\d{4}", v)
    if st == "ok":
        if "?" in " ".join(f.value for f in u) and "?" not in c.value and not c.a.get("doubt"): add("false", "A date: uncertainty dropped", c, src(u), "ISBD 4.4"); return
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
    if said and not MARKED.search(v) and not c.a.get("doubt"):       # brackets alone are a matter of transcription: the year is known
        if all(UNSURE.search(x) for _, x in said): add("false", "A date: uncertainty dropped", c, src([f for f, _ in said]), "ISBD 4.4")
        elif len(ys) == 1 and all(CLOSED.search(x) for _, x in said): add("false", "A date: range reduced to one year", c, src([f for f, _ in said]), "ISBD 4.4")
    return True
MARKED = re.compile(r"[?~/]|\.\.|\d\s*-\s*\d"); OPEN_END = re.compile(r"(\d{4}\]?)\s*-\s*(\[?\d\d\.\.\]?|[.\s]*)$")
UNSURE = re.compile(r"\?|\.\.|\b(ca|circa|vers|env|avant|après|entre|ou|before|after|between)\b", re.I); CLOSED = re.compile(r"\d{4}\]?\s*-\s*\[?\d{2,4}")

def medium(rec, c, target, add, src):
    """MARC 21 048, INTERMARC 048: the same codes, but that the voices of MARC 21 have no "other" (vz): theirs is vu, unknown, or vn, unspecified. The number of parts stays."""
    v = str(c.value); own = {f.value for f in rec.get(c.el)}
    if v[:2] in ("vu", "vn") and v not in own and "vz" + v[2:] in own: c.value = c.a["raw"] = "vz" + v[2:]
    text_claim(rec, c, target, add, src)
RULE = {"ensemble": medium, "soloist": medium, "agent": agent, "id": lambda r, c, t, a, s: ident(r, c, a, s), "subject": subject, "pubno": lambda r, c, t, a, s: publisher_number(r, c, a, s), "genre": genre, "ldr06": ldr06, "ldr07": ldr07, "la_type": la_type, "type": kind, "country": country, "country21": country,
        "lang": language, "lang_orig": language, "lang_other": language, "date008": date008, "date_bound": date_bound, "unknown": unknown, "qualifier": qualifier, "component": component, "related": related, "label": field_label, "statement": statement, "class": classification, "measure": measure, "object_maker": object_maker, "subject_element": element, "life": life_stated}
RULE.update({k: RULE["id"] for k in ("isbn", "issn", "isbn_bad")})
RULE.update({k: skip for k in ("admin", "issuance", "rdacontent", "place_subject")})
RULE.update({"form": kind, "holding": holding})
