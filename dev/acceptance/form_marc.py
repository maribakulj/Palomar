"""MARC 21: each indicator, each coded position of the leader and of 008, and each special field says something. It is true of the source, or said nowhere
(blank, fill character), or has no rule and is left to read. See form.py."""
import re
from collections import Counter
from source import toks, norm
from form import claim, of, near, skipped, tongue, heading_kind, SUB_KIND, UNKNOWN_KIND, kinds, made, series, double, ind as source_ind, written, continuing
import codes as C

def marc21(rec, doc, say):
    say.fields = doc.fields; main = [t for t, *_ in doc.fields if t in ("100", "110", "111", "130")]
    for t, i1, i2, s in doc.fields:
        t0, s0 = t, s
        if t == "880" and s and s[0][0] == "6": script(s, say); t, s = s[0][1][:3], s[1:]
        g = lambda c: next((norm(v) for k, v in s if k == c), ""); show = " ".join("$%s %s" % x for x in s)[:120]
        rule = FIELDS.get(t) or FIELDS.get(t[:1] + "XX" if t[:1] in "5" else t)
        if rule is None: say.read(t, show); continue
        for r in rule if isinstance(rule, tuple) else (rule,): r(rec, say, t, i1, i2, s, g, show, main, t0)
    leader(rec, doc, say); f008(rec, doc, say)
    c = [x.text or "" for x in doc.node.iter("{*}controlfield") if x.get("tag") == "003"]
    for v in c:
        if v not in ("FrPBN", "FR-751131015"): say.false("E said of the record itself, and not true", "003", v, (), "the number of 001 is the BnF's")
    for x in doc.node.iter("{*}controlfield"):
        if x.get("tag") in ("006", "007"): say.read(x.get("tag"), x.text or "")
    traced(doc, say)
    series(rec, [(t, [v for c, v in s if c in "avx"]) for t, _, _, s in doc.fields if t in ("490", "830")], say)
    double(say, [(t, " ".join(c + v for c, v in s)) for t, _, _, s in doc.fields])
none = lambda *a: None
# ------------------------------------------------------------ rules of fields: f(record, say, tag, ind1, ind2, subfields, first of a code, shown, main entries, tag as written)
def title(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 == "0" and main and t0 == "245": say.false("V 245 first indicator 0 beside a main entry", "245", show, (), "MARC 21 245: 1, added entry, when there is a 1XX")
    if t == "245" and i2.isdigit(): skipped(rec, say, t + " second indicator", int(i2), g("a"))
    if s and t0 == "245" and [c for c, _ in s if c in "abc"] != sorted(c for c, _ in s if c in "abc"): say.false("V subfields in an order that changes what they say", t, show)
    for c, v in s:
        if c in "np":
            fs = of(rec, v, "part_no", "part_title"); want = {"n": "part_no", "p": "part_title"}[c]
            if fs and not any(f.role == want for f in fs) and not (c == "p" and re.search(r"\d", v)): say.false("R number and name of a part exchanged", t + "$" + c, v, fs)
def filed(rec, say, t, i1, i2, s, g, show, main, t0):
    n = i1 if t in ("130", "730") else i2
    if n.isdigit(): skipped(rec, say, t + " filing indicator", int(n), g("a"))
    if t0 == "240" and not set(main) - {"130"}: say.breach("F a uniform title that qualifies no main entry: 240 without 100, 110 or 111", t, show, "MARC 21 240: when the description is entered under 100, 110 or 111; the uniform title that is the main entry is 130")
    if t == "240" and i1 == "0" : say.false("R a uniform title said not to be shown", t, show)
def second_kind(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 in "02": say.false("R a title said to make no access point", t + " first indicator", i1 + " " + show)
def abbreviated(rec, say, t, i1, i2, s, g, show, main, t0):
    if i2 == "0" and not g("2"): say.false("R an abbreviated key title said to be another abbreviation", t, show, rec.get("abbr_title"))
def sequence(rec, say, t, i1, i2, s, g, show, main, t0):
    """First, intervening, latest publisher: as the field of the source says (UNIMARC 210, 214 first indicator 0, 1; INTERMARC 260 2, 3)."""
    if i1 in "23":
        fs = [f for c, v in s for f in near(rec, v, "place", "publisher", "date", "dist_place", "distributor", "dist_date", "print_place", "printer", "prod_place", "producer")]; own = {source_ind(rec, f.n)[0] for f in fs}
        if not own & ({"2": {"0"}, "3": {"1"}}[i1] if rec.fmt == "um" else {"2": {"2", "1"}, "3": {"3", "2"}}[i1]): say.false("R a publisher said to be %s, and the source does not" % {"2": "an intervening one", "3": "the latest one"}[i1], t + " first indicator", show, fs[:2])
ROLE_264 = {"1": {"place", "publisher", "date", "imprint_transcribed", "address", "place_norm", "printer_norm", "date8"}, "2": {"dist_place", "distributor", "dist_date"}, "3": {"print_place", "printer", "print_date"}, "0": {"prod_place", "producer", "prod_date"}, "4": {"copyright_date"}}
def function264(rec, say, t, i1, i2, s, g, show, main, t0):
    from events import DISTRIBUTES, MAKES_KNOWN
    for c, v in s:
        if c not in "abc": continue
        fs = of(rec, v, *set().union(*ROLE_264.values())); own = {f.role for f in fs}
        if i2 == "4" and fs and "copyright_date" not in own and not re.search(r"©|\bcop|\b[cCpP]\b|℗|\bDL\b|dépôt", v): say.false("R a date of another kind called that of copyright", "264 _4$" + c, v, fs)
        elif i2 == "1" and fs and own <= ROLE_264["2"]: say.false("R what distributes called what publishes", "264 _1$" + c, v, fs)
        elif i2 == "1" and fs and own <= {"copyright_date"}: say.false("R a date of copyright called that of publication", "264 _1$" + c, v, fs)
def wrong_standard(rec, say, t, i1, i2, s, g, show, main, t0):
    pass
def rda(rec, say, t, i1, i2, s, g, show, main, t0):
    """336, 337, 338: content, media and carrier, as the source codes them (INTERMARC 051, UNIMARC 181, 182)."""
    own = {"336": {f.value for f in rec.get("content")}, "337": {f.value for f in rec.get("media")}}.get(t)
    if own and g("b"):
        if g("b") not in own: say.false("R content or medium that is not that of the source", t, show, rec.get("content", "media"))
    else: say.read(t, show)
def designation(rec, say, t, i1, i2, s, g, show, main, t0):
    """362: 0, a numbering in its form; 1, a note. UNIMARC 207 second indicator, INTERMARC 255 first (9: in words)."""
    own = {source_ind(rec, f.n) for c, v in s for f in near(rec, v, "numbering") if f.tag in ("207", "255")}
    if own and not any((i[1] == "1" if rec.fmt == "um" else i[0] == "9") == (i1 == "1") for i in own): say.false("R numbering of another form than that of the source", "362 first indicator", i1 + " " + show, rec.get("numbering")[:1])
def traced(doc, say):
    """490 first indicator 1: the series is also in an 8XX; 0: it is not."""
    key = lambda s: [x.lower() for c, v in s if c == "a" for x in toks(v)]; eight = [" ".join(key(s)) for t, _, _, s in doc.fields if t in ("800", "810", "811", "830")]; fours = [(i1, s) for t, i1, _, s in doc.fields if t == "490"]
    ones = sum(i == "1" for i, _ in fours)
    for i1, s in fours:
        if i1 == "1" and len(eight) < ones: say.breach("V 490 first indicator 1 and no 8XX that traces it", "490", " ".join(v for _, v in s)); break
        if i1 == "0" and key(s) and " ".join(key(s)) in eight and not any(i == "1" and key(x) == key(s) for i, x in fours): say.breach("V 490 first indicator 0 and an 8XX that traces it", "490", " ".join(v for _, v in s))
def issn(rec, say, t, i1, i2, s, g, show, main, t0):
    for c, v in s:
        if c in "yz" and not of(rec, v, "badid") and of(rec, v, "issn", "issnl", "link_issn"): say.false("R a good number called invalid", t + "$" + c, v, of(rec, v))
        if c == "2": say.read("022$2", v, "the ISSN centre")
        if c == "l" and not of(rec, v, "issnl"): say.false("R number of a kind that its field does not say", "022$l", v, of(rec, v))
    if t == "022" and i1.strip(): say.false("R the interest of a serial, which the source does not state", "022 first indicator", i1)
def system_number(rec, say, t, i1, i2, s, g, show, main, t0):
    for c, v in s:
        n = re.sub(r"^\(\S+?\)", "", v)
        if c == "a" and not of(rec, n, "recno", "ark", "extid", "oldid") and not any(toks(n) and toks(n) == toks(x) for _, _, ss, _ in rec.fields for _, x in ss): say.false("A absent from the source: number of another system", "035$a", v)
def other_number(rec, say, t, i1, i2, s, g, show, main, t0):
    form = {"ark": r"(https?://\S+/)?ark:", "doi": r"10\.\d+/", "uri": r"[a-z]+:", "hdl": r"\d+[\d.]*/", "urn": "urn:"}
    if i1 == "7" and (g("2") not in form or not re.match(form[g("2")], g("a"))): say.false("V an identifier that has not the form of its type", "024$2", "%s: %s" % (g("2"), g("a")))
NUMBER_028 = {"um": {"0": "0", "1": "1", "2": "2", "3": "3", "4": "4", "5": "5", "6": "5"}}
def publisher_number(rec, say, t, i1, i2, s, g, show, main, t0):
    """The kind of a publisher's number: UNIMARC 071 first indicator; INTERMARC 027 (matrix), 023 (plate), and the content for 028."""
    fs = [f for f in of(rec, g("a"), "pubno") if f.tag in ("071", "028", "027", "023")]
    own = {NUMBER_028["um"].get(source_ind(rec, f.n)[0]) for f in fs} if rec.fmt == "um" else {{"027": "1", "023": "2"}.get(f.tag, None if "tdi" in rec.content and rec.content & {"prm", "spw", "snd"} else "4" if "tdi" in rec.content else "0" if rec.content & {"prm", "spw", "snd"} else "5" if f.tag == "028" and not "ntm" in rec.content else None) for f in fs}
    if rec.fmt == "im" and "txt" in rec.content and rec.content & {"tdi", "prm", "spw", "snd"}: own |= {"5"}        # a book with a cassette or a disc: 028 does not say of which of them its number is (NMPP, Marabout), and the number is then that of the one who distributes the whole
    book = rec.fmt == "im" and re.match(r"(livre|livret|brochure|partition|cahier)\b", g("q"), re.I)
    if i1 == "0" and book: say.false("R number of a kind that its field does not say", "028 first indicator", i1 + " " + show, fs, "the number is that of the book, not of the recording")
    elif own and None not in own and not (book and i1 in "235") and i1 not in own and not (i1 == "3" and "2" in own): say.false("R number of a kind that its field does not say", "028 first indicator", i1 + " " + show, fs)
def coded_map(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 == "3" and len([1 for c, _ in s if c in "bc"]) < 2: say.false("V a range of scales with one scale", "034 first indicator", show)
    if i2.strip() and not g("s") and not g("t"): say.false("R the ring of a celestial chart that is none", "034 second indicator", show)
    for c, v in s:
        if c in "defg" and v[:1].upper() in "NSEW" and v[:1].upper() not in {"d": "EW", "e": "EW", "f": "NS", "g": "NS"}[c]: say.false("R a coordinate of the other axis", "034$" + c, v)
        elif c in "defg":
            own = {f.code for f in of(rec, v, "mathcode")}
            if own and c not in own: say.false("R a bound of the map given as another", "034$" + c, v, of(rec, v, "mathcode"))
def source_of_record(rec, say, t, i1, i2, s, g, show, main, t0):
    own = {norm(v) for tag, _, ss, _ in rec.fields if tag in ("801", "802", "016", "017", "018", "019", "011", "009") for _, v in ss}; held = " ".join(own) + " ".join(rec.cf.values()) + rec.raw100
    for c, v in s:
        if c == "b" and v != "fre" and v not in held: say.false("E said of the record itself, and not true", "040$b", v)
        if c in "acd" and v not in held and v not in ("FR-751131015", "FrPBN"): say.false("E said of the record itself, and not true", "040$" + c, v)
        if c == "e" and not re.search(r"afnor|onix|pn|rakwb", v) and v.lower().split(" ")[0] not in held.lower(): say.false("E said of the record itself, and not true", "040$e", v)
def languages(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 == "1" and not rec.get("lang_orig") and not any(c in "hk" for c, _ in s) and not any(i[0] in "12" for tt, i, _, _ in rec.fields if tt in ("101", "041")): say.false("R said to be a translation, and the source is none", "041 first indicator", show, rec.get("lang"))
    if i2 == "7" and g("2") not in ("rfc3066", "rfc5646", "iso639-3") or i2 == "7" and g("2").startswith("rfc") and len(g("a")) > 2: say.false("V a code that is not in the list that is named for it", "041$2", show)
    elif i2 == "7": say.read("041$2", show)
    for c, v in s:
        if c not in "abdefghijkmnt268": say.read("041$" + c, v)
def dewey(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 == "1": say.false("R said to be of the abridged edition, which the source does not state", "082 first indicator", show, rec.get("class"))
    if i2 == "0": say.false("E said to be assigned by the Library of Congress", "082 second indicator", show, rec.get("class"))
FORENAME = {"im": "m", "um": "b"}
def form_of_name(rec, say, t, i1, i2, s, g, show, main, t0):
    """First indicator of a name: forename (0), surname (1), family (3); inverted (0), jurisdiction (1), direct order (2)."""
    subject = t[0] == "6"; name = g("a"); pool = [(h.tag, [(c, v) for c, v in h.raw]) for h in rec.heads] if not subject else [(tt, ss) for tt, _, ss, _ in rec.fields if tt in ("600", "601", "602", "610", "615", "619", "620", "616")]
    hs = [(tt, ss) for tt, ss in pool if any(toks(v) and toks(v) == toks(name)[:len(toks(v))] for c, v in ss if c == "a")]
    if t[1:] == "00" and hs:
        split = any(any(c == FORENAME[rec.fmt] for c, _ in ss) for _, ss in hs) or "," in name
        if i1 == "0" and split and all(any(c == FORENAME[rec.fmt] for c, _ in ss) for _, ss in hs): say.false("R a surname said to be a forename", t + " first indicator", show)
        if i1 == "1" and not split: say.false("R a forename said to be a surname", t + " first indicator", show)
        if i1 == "3" and not any(h.family for h in rec.heads if toks(h.parts[0][1]) == toks(name)[:len(toks(h.parts[0][1]))]) and not any(tt == "602" for tt, _ in hs): say.false("R a person said to be a family", t + " first indicator", show)
    for c, v in s:
        v = norm(v)
        if c == "q" and t[1:] == "00": own = any(tt in ("700", "701", "702", "600", "100") and any(k in "gr" and toks(x) == toks(v) for k, x in ss) for tt, ss in hs); own or say.false("R a part of a name given as another", t + "$q", v)
        if c == "c" and t[1:] == "00" and any(toks(v) == toks(d) for h in rec.heads for d in h.dates): say.false("R a part of a name given as another", t + "$c", v)
        if c == "c" and t[1:] == "10" and any(k == "b" and toks(x) == toks(v) for h in rec.heads for k, x in h.parts) and not any(toks(x) == toks(v) for h in rec.heads for _, x in h.quals): say.false("R a part of a name given as another", t + "$c", v)
        if c == "0" and re.search(r"\d{8}", v) and not re.match(r"\(FrPBN\)|\(isni\)|https?://", v, re.I): say.false("E a number said to be of another agency", t + "$0", v)
        if c == "5" and not re.search("FrPBN|751131015|BnF", v): say.false("E a copy said to be of another library", t + "$5", v)
        if c == "i": say.read(t + "$i", v)
        if c == "t" and not near(rec, v, "link", "uniform", "subject", "analytic_title", "orig_title"): say.false("A absent from the source: title beside a name", t + "$t", v)
    if t[1:] in ("10", "11") and t[0] != "6" and i1 in "12" or t == "610":
        juris = jurisdiction(rec, hs, name)
        if juris is not None and t[1:] == "10" and i1 in "12" and (i1 == "1") != juris: say.false("R a body said to be a jurisdiction" if i1 == "1" else "R a jurisdiction said to be another body", t + " first indicator", show)
    if t in ("700", "710", "711", "730") and i2 == "2" and not g("t") and t != "730": say.false("R said to be a part of the resource, which the source does not state", t + " second indicator", show)
def jurisdiction(rec, hs, name):
    """Is the body a place with its government? Only where its own number says that, or the heading 607 of the same record; else not known."""
    return None
def analytical(rec, say, t, i1, i2, s, g, show, main, t0):
    if i2 == "2" and not of(rec, g("a"), "analytic_title", "title_same", "title_diff", "link"): say.false("R said to be a part of the resource, which the source does not state", t + " second indicator", show)
    if g("i"): say.read(t + "$i", g("i"))
MARC_KIND = {"x": "topic", "z": "geo", "y": "time"}
def heading(rec, say, t, i1, i2, s, g, show, main, t0):
    for c, v in s:
        if c in MARC_KIND and toks(v):
            ks = kinds(rec, v)
            if ks and MARC_KIND[c] not in ks and not set(ks) & UNKNOWN_KIND and not (c == "x" and set(ks) & {"genre", "title"}): say.false("E an element of a heading given as another kind", "%s$%s" % (t, c), v, [f for fs in ks.values() for f in fs][:2], "the source: " + "/".join(sorted(map(str, ks))))
        if c == "v" and not any(f.tag == "608" for f in of(rec, v)): say.read(t + "$v", v, "a form subdivision, of which the source says topic")
        if c in "4e": say.false("R a relation to a subject that the source does not state", "%s$%s" % (t, c), v)
    subs = [norm(v) for c, v in s if c in "axyzbv"]
    if len(subs) > 2:
        own = [[toks(v) for _, v in vals] for _, _, _, vals, _, _ in rec.subj]; me = [toks(v) for v in subs]
        if any(sorted(o) == sorted(me) for o in own) and not any(o == me for o in own): say.false("E the elements of a heading in another order", t, show)
    if t in ("650", "653") and i1.strip() and i1 != "0" and not any(i[0] == i1 for tt, i, ss, _ in rec.fields if rec.fmt == "um" and tt in ("606", "610", "607") and ss and toks(ss[-1][1]) and any(toks(v) == toks(g("a")) for _, v in ss)): say.false("R the rank of a subject, which the source does not state", t + " first indicator", show)
    if t != "653" and i2 in "1356":
        own = {x[5] for x in rec.subj}; need = {"6": r"rvm|laval|répertoire de vedettes", "5": r"csh|canadian", "3": r"nal", "1": r"lcshac|lcac|children"}[i2]
        if not any(re.search(need, o, re.I) for o in own): say.false("R subject said to come from another list", t + " second indicator", show)
    if t == "655" and not near(rec, " ".join(subs), "genre", "form_title", "gmd", "technique", "content", "genre_code") and near(rec, " ".join(subs), "subject"): say.false("E a subject given as a genre", t, show, near(rec, " ".join(subs), "subject")[:2])
KIND_653 = {"0": {"topic"}, "1": {"person"}, "2": {"corp"}, "3": {"corp"}, "4": {"time"}, "5": {"geo"}, "6": {"genre"}}
def free_term(rec, say, t, i1, i2, s, g, show, main, t0):
    if i2 == " ": return
    for c, v in s:
        if c != "a": continue
        ks = {SUB_KIND.get(f.code) or next((x[2] for x in rec.subj if x[1] == f.n), None) for f in of(rec, v, "subject")} - {None}
        if i2 == "1" and ks and ks <= {"free"} and re.search(r"\b\d{3,4}\??\s?-\s?(\d{3,4}|\.|\))", v): continue        # free, and a person by what it says: Henri IV (roi de France ; 1553-1610)
        if ks and not ks & (KIND_653[i2]): say.false("E a term given as another kind", "653 second indicator", "%s %s" % (i2, v), of(rec, v, "subject")[:2], "the source: " + "/".join(sorted(ks))) if not ks <= {"free", "nametitle", "title"} or i2 in "1236" else None
# a special note: what the source must say, by its field or its words
NOTE = {"501": ({"423", "481", "482", "311", "421", "422"}, r"reli[ée] (avec|à la suite)|à la suite|avec :"), "502": ({"328", "029"}, r"thèse"), "504": ({"320", "300"}, r"ibliogr|filmogr|discogr|référenc|index|webogr"), "508": ({"322", "314", "245", "200", "313"}, r""), "515": ({"207", "255", "315", "311"}, r""), "516": ({"336", "230", "257"}, r""), "518": ({"314", "316", "315", "265", "323", "321", "620", "324", "440", "443", "448"}, r"enregistr|tourn|capt|représent"), "530": ({"325", "376", "452"}, r"reprod|microf|numér|autre support"), "533": ({"325", "324", "376"}, r"reprod|fac"), "534": ({"324", "454", "325"}, r"reprod|original|fac"), "538": ({"337", "336"}, r"config|système"), "540": ({"371", "310"}, r"droit|licen|utilis|reproduction"), "545": ({"314", "890", "340", "545"}, r"biogr|né |née "), "546": ({"302", "101", "041", "333", "310"}, r"langue|texte en|en (français|anglais|latin)|sous-titr|alphabet|trad"), "555": ({"320"}, r"index|tables"), "561": ({"316", "317", "318", "345", "700", "702", "703", "710", "712"}, r"prove|possess|don "), "562": ({"316"}, r"exempl"), "563": ({"316", "307", "280"}, r"reli"), "586": (set(), r"\bprix\b|palme|oscar|césar|récompens|nommé"), "588": (set(), r"notice (établie|réd)|d'après"), "590": (set(), r""), "583": ({"318"}, r"restaur|conserv"), "580": ({"481", "482", "488", "790", "790"}, r""), "550": ({"712", "710"}, r""), "585": ({"305", "316"}, r"expos")}
def special_note(rec, say, t, i1, i2, s, g, show, main, t0):
    v = g("a")
    if t in ("500", "505", "520", "521", "506", "511"): return
    if t not in NOTE: say.read(t, show); return
    tags, said = NOTE[t]; fs = near(rec, v) or [f for f in rec.facts if f.n >= 0 and len(set(toks(f.value)) & set(toks(v))) > 2]
    if not any(f.tag in tags for f in fs) and not (said and re.search(said, v, re.I)): say.false("R note of a kind that the source does not state", t, show, fs[:2])
def contents_note(rec, say, t, i1, i2, s, g, show, main, t0):
    """505 first indicator: 0 complete, 1 incomplete, 2 partial; UNIMARC 327 first indicator 1 complete, 0 incomplete."""
    own = {source_ind(rec, f.n)[0] for f in near(rec, g("a")) if f.tag == "327"} if rec.fmt == "um" else set()
    if i1 in "012" and not {"0": "1", "1": "0", "2": "2"}[i1] in own: say.false("R contents said to be %s, which the source does not state" % {"0": "complete", "1": "incomplete", "2": "partial"}[i1], "505 first indicator", show, near(rec, g("a"))[:1])
def condition(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 == "0": say.false("R said to be free of any restriction, and the note states one", "506 first indicator", show, near(rec, g("a"))[:1])
def abstract(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 in "024": say.false("R a summary said to be of another kind", "520 first indicator", i1 + " " + show, near(rec, g("a"))[:1])
def audience(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 in "0123 4" and i1 != " ": say.false("R the kind of an audience, which the source does not state", "521 first indicator", i1 + " " + show, near(rec, g("a"))[:1])
def cast(rec, say, t, i1, i2, s, g, show, main, t0):
    if i1 == "1" and not any(f.tag in ("323", "313") and re.search(r"act|interpr|avec|distribution", f.value, re.I) for f in near(rec, g("a"))): say.false("R performers said to be a cast, which the source does not state", "511 first indicator", show, near(rec, g("a"))[:1])
def link(rec, say, t, i1, i2, s, g, show, main, t0):
    for c, v in s:
        if c == "w" and not any(re.sub(r"\D", "", v) and re.sub(r"\D", "", v) in re.sub(r"\D", "", x) for _, _, ss, _ in rec.fields for k, x in ss if k in "03"): say.false("E number of a record that the linking field does not give", t + "$w", v)
        if c == "a" and not near(rec, v, "agent") and not any(toks(v) and " ".join(toks(v)) in " ".join(toks(x)) for tt, _, ss, _ in rec.fields if tt[0] == "4" or tt[0] == "7" for k, x in ss if k in "fbm"): say.false("R a title given as the main entry of a related resource", t + "$a", v, near(rec, v)[:1])
def address(rec, say, t, i1, i2, s, g, show, main, t0):
    u = g("u").lower()
    if i1 in "0123" and not u.startswith({"0": "mailto", "1": "ftp", "2": "telnet", "3": "tel"}[i1]) or i1 == "4" and ":" in u and not u.startswith("http"): say.false("V the access method is not that of the address", "856 first indicator", i1 + " " + show)
    own = {source_ind(rec, f.n)[1] for f in of(rec, g("u"), "url") if f.tag == "856"}; way = {source_ind(rec, f.n)[0] for f in of(rec, g("u"), "url") if f.tag == "856"} - {" ", "#", "|"}
    if i1 in " #" and way: say.add("measure", "R access method that the source states, left out", claim("856 first indicator", show), "856 first indicator " + "/".join(sorted(way)), say.std)
    printed = (rec.cf.get("009", "")[:1] != "s" if rec.fmt == "im" else rec.leader[6:7] != "l")
    if i2 == "2" and "2" not in own or i2 == "0" and "0" not in own and printed: say.false("R the relation of an address to the resource, which the source does not state", "856 second indicator", i2 + " " + show, of(rec, g("u"), "url"))
def script(s, say):
    m = re.match(r"\d{3}-\d\d(?:/([^/]+))?", s[0][1]); code = m and m.group(1); text = " ".join(v for _, v in s[1:])
    have = {"(3": "Arab", "(B": "Latn", "$1": "Hani", "(N": "Cyrl", "(S": "Grek", "(2": "Hebr"}.get(code, code)
    if have and not (written(text, have) or have == "Hani" and (written(text, "Jpan") or written(text, "Kore"))): say.false("V a script that the text is not written in", "880$6", s[0][1] + " " + text[:60])
ONLY = {"020": none, "022": issn, "024": other_number, "028": publisher_number, "034": coded_map, "035": system_number, "040": source_of_record, "041": languages, "044": none, "048": none, "080": none, "082": dewey, "084": none, "010": none, "015": none,
 "210": abbreviated, "130": filed, "222": filed, "240": filed, "243": filed, "245": title, "246": (second_kind, title), "247": none, "250": none, "254": none, "255": none, "256": none, "260": sequence, "264": (sequence, function264), "300": none, "310": none, "336": rda, "337": rda, "338": rda, "362": designation, "490": issn, "830": (filed, issn), "880": none,
 "505": contents_note, "506": condition, "511": cast, "520": abstract, "521": audience, "5XX": special_note, "720": none, "730": (filed, analytical), "653": (heading, free_term), "856": address}
FIELDS = {**ONLY, **{t: form_of_name for t in ("100", "110", "111", "700", "710", "711")}, **{t: (form_of_name, heading) for t in ("600", "610", "611")}, **{t: heading for t in ("630", "648", "650", "651", "655")}, **{t: link for t in "760 762 765 767 770 772 773 774 775 776 777 780 785 786 787".split()}}

# ------------------------------------------------------------ the coded positions
MANUSCRIPT = {"t": "a", "d": "c", "f": "e"}
def leader(rec, doc, say):
    l = doc.leader
    if len(l) < 24: return
    src = rec.leader[5:6]
    if l[5] in "dp" and l[5] != src: say.false("E the status of the record is not that of the source", "LDR/05", l[5], (), "the source: " + src)
    if l[6] in MANUSCRIPT and not made(rec): say.false("R said to be a manuscript, and the source is none", "LDR/06", l[6], (), rec.leader)
    elif l[6] in MANUSCRIPT.values() and manuscript(rec): say.false("R a manuscript said to be printed", "LDR/06", l[6], (), rec.leader)
    elif l[6] == "a" and (rec.cf.get("009", "")[:1] == "s" and rec.cf.get("009", "")[1:2] in "bd" if rec.fmt == "im" else False): say.false("R record type (LDR/06) not that of the content", "LDR/06", l[6], (), rec.cf.get("009", ""))
    if l[8] == "a" and rec.leader[8:9] != "a": say.false("E said to be under archival control", "LDR/08", l[8])
    if l[9] == " ": say.breach("V LDR/09 says MARC-8, and the document is Unicode", "LDR/09", l)
    full = rec.leader[17:18]
    if l[17] in "12345678" and l[17] != full or l[17] == " " and full.strip(): say.false("E a level of encoding that is not that of the source", "LDR/17", l[17], (), "the source: %r" % full)
    if l[18] == "a": say.false("E rules of description that the source does not name", "LDR/18", "a (AACR 2)")
    marks = [v for t, _, _, s in doc.fields if t == "245" for (a, v), (b, w) in zip(s, s[1:]) if b in "bc" and a in "abnph" and w[:1].isalnum()]
    if marks and l[18] in "ic" and (l[18] == "i") != any(re.search(r"[:/=;,.]\s*$", v) for v in marks): say.false("E the punctuation is not as the leader says", "LDR/18", l[18], (), " | ".join(marks)[:80])
    if l[19].strip() and not rec.get("link"): say.false("E a multipart level that the source does not state", "LDR/19", l[19])
def manuscript(rec): k = rec.cf.get("009", "")[:2]; return k[:1] == "t" or k in ("cd", "ed") if rec.fmt == "im" else rec.leader[6:7] in "bdf"
def f008(rec, doc, say):
    f = doc.f008
    if len(f) != 40: return
    day = (rec.raw100[2:8] if rec.fmt == "um" else rec.cf.get("008", "")[:6])
    if f[:6] != day and day.strip(): say.false("E the day when the record was made is not that of the source", "008/00-05", f[:6], (), day)
    if f[6] in "e" and not any(re.fullmatch(r"\d{6,8}|\d{4}-\d\d(-\d\d)?", x.value) for x in rec.get("date", "date8", "prod_date")) and not f[11:15].strip(" |").isdigit(): say.false("R a detailed date that the source does not give", "008/06", f[6:15])
    if f[6] in "cdu" and not continuing(rec): pass
    elif f[6] in "cd": end = [d for d in rec.dates8[1:2] if d.isdigit() and d != "9999"]; (f[6] == "c" and end and f[11:15] != "9999" or f[6] == "d" and f[11:15] == "9999") and say.false("R a serial said to be current or ended, against the source", "008/06", f[6:15], rec.get("date8"))
    for i in range(18, 35):
        if f[i] not in "| " : say.read("008/%d" % i, f[i], f[18:35])
    if f[38] not in " |": say.false("E said of the record itself, and not true", "008/38", f[38])
    if f[39] not in " |": say.false("E said of the record itself, and not true", "008/39", f[39], (), "the BnF is a national bibliographic agency")
