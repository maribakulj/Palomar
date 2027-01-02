"""What an output says otherwise than by the text of its elements: an attribute, an indicator, a code at a fixed position, the class of a node, a link, the
language tag of a literal. Each has its rule here or is read elsewhere; what has none is left to read ("the checker does not know"), never passed over.
inject.py puts a fault in each of them."""
import re, unicodedata
from source import toks, fold, norm, compact
from outputs import MODS as M
from relations import WORDS
from idents import isbn_ok, ean_ok
import codes as C
LT = type("C", (), {})
def claim(path, value): c = LT(); c.path, c.value, c.a = path, value, {}; return c
class Say:
    def __init__(self, rec, add, std): self.rec, self.add, self.std = rec, add, std
    def false(self, fam, path, value, fs=(), note=""): self.add("false", fam, claim(path, value), self.rec.raw(*{f.n for f in fs if f.n >= 0} | {f.tag for f in fs if f.n < 0}), self.std, note)
    def breach(self, fam, path, value, note=""): self.add("breach", fam, claim(path, value), "", self.std, note)
    def read(self, path, value, note=""): self.add("read", "V something the output says that the checker has no rule for", claim(path, value), "", self.std, note)
def of(rec, v, *roles):
    """The source subfields that hold this value."""
    t = toks(v); return [f for f in (rec.get(*roles) if roles else rec.facts) if toks(f.value) == t] if t else []
def near(rec, v, *roles):
    """Those, or else the ones whose words are in the value, for a value made of several."""
    return of(rec, v, *roles) or [f for f in (rec.get(*roles) if roles else rec.facts) if f.n >= 0 and toks(f.value) and " ".join(toks(f.value)) in " ".join(toks(v))]
TONGUE = {"fr": "fre", "fra": "fre", "en": "eng", "de": "ger", "deu": "ger", "es": "spa", "it": "ita", "la": "lat", "nl": "dut", "nld": "dut", "ru": "rus", "pt": "por", "ar": "ara", "el": "gre", "zh": "chi", "zho": "chi", "ja": "jpn", "he": "heb", "pl": "pol"}
def spoken(rec): return {f.value for f in rec.get("lang", "lang_orig", "lang_other")}
def tongue(rec, say, path, lang, value, cataloguer=False):
    """The language said of one text: one of those of the record (its text, its title, its original), or French, in which the BnF describes."""
    k = TONGUE.get(lang.lower().split("-")[0], lang.lower().split("-")[0])
    if k != "fre" and (cataloguer or k not in spoken(rec)): say.false("E a language given to a text that the source does not give it", path + "@lang", lang, rec.get("lang"), value[:60])
SCRIPT = {"Cyrl": "CYRILLIC", "Grek": "GREEK", "Arab": "ARABIC", "Hebr": "HEBREW", "Latn": "LATIN", "Hani": "CJK", "Hans": "CJK", "Hant": "CJK", "Jpan": "HIRAGANA|KATAKANA|CJK", "Kore": "HANGUL|CJK", "Armn": "ARMENIAN", "Geor": "GEORGIAN", "Deva": "DEVANAGARI", "Thai": "THAI"}
def written(text, script): return any(re.match(SCRIPT.get(script, "$"), unicodedata.name(ch, "")) for ch in text if ch.isalpha())
ARTICLE = re.compile(r"""(?:(?:the|a|an|le|la|les|un|une|des|der|die|das|den|dem|des|ein|eine|einer|eines|el|los|las|lo|unos|unas|il|i|gli|uno|una|o|os|as|um|uma|de|het|een|en|ett|et|al|el|ha|he|hoi|to|ta|ho|hē|az|egy|l|d|n|t|s|h)(?:\s|['’‘ʾ-]\s?)|[\["«“‘'(¿¡<\s]+)+""", re.I)
def skipped(rec, say, path, n, title):
    """Characters that filing passes over: an article, with its space and the signs before it (MARC 21, nonfiling characters)."""
    if n and not ARTICLE.fullmatch(title[:n]): say.false("R characters passed over in filing that are no article", path, "%d: %s" % (n, title[:n]), (), title[:60])

TERMS = {"text", "still image", "moving image", "notated music", "cartographic", "sound recording", "sound recording-musical", "sound recording-nonmusical", "software, multimedia", "three dimensional object"}
def as_genre(rec, say, path, v):
    """What the thing is about, said of what it is."""
    fs = near(rec, v, "subject")
    if fs and v.lower() not in TERMS and not near(rec, v, "genre", "form_title", "gmd", "content", "technique", "genre_code", "carrier", "file_type", "audience", "note") and not any(f.tag == "608" for f in fs): say.false("E a subject given as a genre", path, v, fs[:2])

# ------------------------------------------------------------ Dublin Core
def dublin_core(rec, doc, say):
    for e in doc.node:
        v = e.text or ""
        if e.tag.endswith("}coverage") and not any(f.role == "subject" for f in of(rec, v)) and not near(rec, v, "capture_place", "perf_place", "subject"): say.false("R an element of another kind given as what the resource covers", "dc:coverage", v, of(rec, v)[:2])
        elif e.tag.endswith("}coverage") and not {"geo", "time", "free", None} & set(kinds(rec, v)) and not any(x[2] in ("geo", "time") for x in rec.subj if any(toks(w) and " ".join(toks(w)) in " ".join(toks(v)) for _, w in x[3])): say.false("R an element of another kind given as what the resource covers", "dc:coverage", v, of(rec, v)[:2])
        if e.tag.endswith("}type"): as_genre(rec, say, "dc:type", v)
        for k, v in e.attrib.items():
            k = k.split("}")[-1]
            if k == "lang": tongue(rec, say, "dc:" + e.tag.split("}")[-1], v, e.text or "", e.tag.endswith(("subject", "type", "description")))
            elif k != "type": say.read("dc:%s@%s" % (e.tag.split("}")[-1], k), v)
    double(say, [("dc:" + e.tag.split("}")[-1], (norm(e.text),)) for e in doc.node if norm(e.text)])

# ------------------------------------------------------------ MODS
L = lambda e: e.tag.split("}")[-1]
words = lambda e: norm(" ".join(x for x in e.itertext() if x.strip()))
here = lambda e: L(e) if L(e.getparent()) in ("mods", "relatedItem") else L(e.getparent()) + "/" + L(e)
# what the kind of a variant title says: otherType -> fields (with the indicators that say it; None: any)
KIND = {"im": {"former title": {"753"}, "key title": {"222"}, "abbreviated key title": {"210"}, "cover title": {("750", " 4"), ("751", " 4")}, "expanded title": {("750", ".0"), ("751", ".0")}, "heading of a cartographic series": {"217"}, "form title": {"140", "143", "743"}, "collective uniform title": {"140"}, "modernized title": {"750", "751"}, "title added by the cataloguer": {"750", "751", "243"}, "variant title": {"750", "751", "752", "754", "748", "749", "248", "247", "217", "245", "244", "743"}},
        "um": {"former title": {"520"}, "key title": {"530"}, "abbreviated key title": {"531"}, "cover title": {"512"}, "expanded title": {"532"}, "heading of a cartographic series": {"540"}, "form title": {"501", "503"}, "collective uniform title": {"501"}, "modernized title": {"518"}, "title added by the cataloguer": {"540", "541"}, "variant title": {"517", "512", "513", "514", "515", "516", "510", "540", "200", "423"}}}
ALT = {"parallel", "parallel_other", "variant", "key_title", "abbr_title", "added_title", "orig_title", "form_title", "analytic_title", "title", "title_same", "title_diff", "title_other"}
TYPE = {"abbreviated": {"abbr_title"}, "translated": {"parallel", "parallel_other", "variant", "orig_title", "title_diff"}, "uniform": {"uniform", "form_title", "orig_title"}}
NOTE_ROLE = {"statement of responsibility": ("resp", "series"), "date/sequential designation": ("numbering", "date"), "trade mark": ("label",), "version identification": ("edition",), "bibliography": (), "thesis": (), "performers": (), "venue": (), "acquisition": (), "ownership": (), "system details": ()}
NOTE_TAG = {"thesis": {"328", "029"}, "performers": {"313", "323"}, "venue": {"265", "315", "316", "440", "443", "448", "321", "311", "620"}, "system details": {"337"}, "bibliography": {"320", "300"}}
DATE_OF = {"dateCaptured": ("capture_date",), "copyrightDate": ("copyright_date",), "dateCreated": ("prod_date",)}
SURE = re.compile(r"\[|\?|\b(ca|circa|vers|env|avant|après|entre|ou)\b|\.\.|-$", re.I)
NUMBER = {"im": {"matrix number": {"027"}, "music plate": {"2"}, "music publisher": {"1", "3", "028"}, "issue number": {"028"}, "videorecording identifier": {"028"}},
          "um": {"issue number": {"0"}, "matrix number": {"1"}, "music plate": {"2"}, "music publisher": {"3"}, "videorecording identifier": {"4"}}}
SHAPE = {"doi": r"10\.\d+/", "hdl": r"\d+(\.\d+)*/", "uri": r"[a-z]+:", "ean": r"[\d -]{8,18}$", "isbn": r"[\dXx -]{9,18}$", "issn": r"\d{4}-?\d{3}[\dXx]$", "issn-l": r"\d{4}-?\d{3}[\dXx]$", "ismn": r"(M|979)", "isrc": r"[A-Z]{2}", "ark": r"(https?://\S+/)?ark:", "lccn": r"\D{0,3}\d+$", "oclc": r"\d+$", "local": r"", "urn": "urn:"}
def mods(rec, doc, say):
    m = doc.node; ns = list(m.iter("{*}*")); seen = {}
    if m.get("version") not in (None, "3.7"): say.breach("V MODS version that is not that of the document", "mods@version", m.get("version"), "the schema at hand is 3.7")
    for e in ns:
        for k, v in e.attrib.items():
            k = k.split("}")[-1]; rule = ATTR.get((L(e), k)) or ATTR.get((None, k)); path = here(e) + "@" + k if e is not m else "mods@" + k
            if k in ("ID", "version", "schemaLocation"): continue
            if rule is None: say.read(path, v, words(e)[:80]); continue
            r = rule(rec, e, v, m)
            if r: say.false(r[0], path, v, r[1], r[2] if len(r) > 2 else words(e)[:80])
        if L(e) == "titleInfo" and e.getparent() is m: titled(rec, e, say, m)
        if L(e) == "titleInfo": parted(rec, e, say)
        if L(e) in DATE_OF or L(e) == "dateModified": dated(rec, e, say)
        if L(e) in HEAD_KIND and L(e.getparent()) == "subject": k = heading_kind(rec, e.getparent(), e, HEAD_KIND[L(e)]); k and say.false("E an element of a heading given as another kind", "subject/" + L(e), words(e), k[0], "the source: " + k[1])
        if L(e.getparent()) == "recordInfo" and e.getparent().getparent() is m: admin(rec, e, say)
        if L(e) == "targetAudience" and not near(rec, words(e), "audience") and not any(f.tag in ("333", "369") for f in near(rec, words(e), "note")): say.false("R an audience that the source does not state as one", "targetAudience", words(e), of(rec, words(e)))
        if L(e) == "form" and e.getparent().getparent() is m and of(rec, words(e), "genre") and not of(rec, words(e), "gmd", "technique", "carrier", "content", "media"): say.false("R a genre given as the form of the carrier", "physicalDescription/form", words(e), of(rec, words(e), "genre"))
        if L(e) == "languageTerm" and L(e.getparent()) == "language" and e.getparent().getparent() is m and e.getparent().get("objectPart") is None and not of(rec, words(e), "lang") and of(rec, words(e), "lang_other", "lang_orig"): say.false("R the language of a part given as that of the text", "language", words(e), of(rec, words(e)))
        if L(e) == "genre" and e.getparent() is m: as_genre(rec, say, "genre", words(e))
        if L(e) == "issuance": issued(rec, e, say)
        if L(e) == "identifier" and e.getparent() is m and e.get("type") is None and re.match(r"10\.\d{4,}/", words(e)): say.false("V identifier without its type", "identifier", words(e))
    series(rec, [("relatedItem[series]", [words(x) for t in e.findall(M + "titleInfo") for x in t if L(x) in ("title", "partNumber")] + [words(x) for x in e.findall(M + "identifier")]) for e in m.findall(M + "relatedItem") if e.get("type") == "series"], say)
    for e in m.findall(M + "relatedItem"):
        if e.get("type") == "series" and hosted(rec, [words(x) for t in e.findall(M + "titleInfo") for x in t if L(x) == "title"]): say.false("R the whole that a part belongs to, stated as its series", "relatedItem[series]", words(e), near(rec, words(e), "link"))
    for g in {e.get("altRepGroup") for e in ns} - {None}:
        if sum(e.get("altRepGroup") == g for e in ns) < 2: say.false("V a group of alternative forms with one member", "@altRepGroup", g)
    double(say, [(here(e), (e.get("type"), e.get("eventType"), words(e))) for e in m if words(e)])
def hosted(rec, titles):
    """A title that stands only in the field of a host item (UNIMARC 461, 463; INTERMARC 460, 455, 470), never in one of a series."""
    hs = [f for v in titles for f in of(rec, v)]; tags = {f.tag for f in hs}
    return bool(tags & {"um": {"461", "463"}, "im": {"460", "470"}}[rec.fmt]) and not tags & {"225", "410", "290", "295", "297", "490", "411"}
def titled(rec, e, say, m):
    """The type of a title, and the words that say which (otherType), are those of a field that has this title."""
    t, o = e.get("type"), e.get("otherType"); v = norm(e.findtext(M + "title") or ""); v = norm((e.findtext(M + "nonSort") or "") + " " + v); fs = near(rec, v); own = of(rec, v) or fs
    if t in TYPE and own and not {f.role for f in own} & TYPE[t]: say.false("R title of a type that its field does not say", "titleInfo@type", t, own[:2], v[:80])
    if t == "alternative" and own and not o and any(f.role == "uniform" for f in own) and not any(f.role in ALT for f in own): say.false("R title of a type that its field does not say", "titleInfo@type", t, own[:2], v[:80])
    if t and own and all(f.tag in ("200", "245") and f.role == "title" and f in rec.title_proper() for f in own) and not any(x.get("type") is None for x in m.findall(M + "titleInfo")): say.false("R the title proper given as another title", "titleInfo@type", t, own[:2], v[:80])
    if o:
        ks = KIND[rec.fmt].get(o.lower())
        if ks is None: say.read("titleInfo@otherType", o, v[:80])
        elif own and not any(f.tag in ks or any(isinstance(k, tuple) and k[0] == f.tag and re.fullmatch(k[1], ind(rec, f.n)) for k in ks) for f in own): say.false("R title of a type that its field does not say", "titleInfo@otherType", o, own[:2], v[:80])
    n = e.findtext(M + "nonSort")
    if n: skipped(rec, say, "titleInfo/nonSort", len(n.rstrip()) + (1 if n.rstrip()[-1:].isalnum() else 0), n.rstrip() + " ")
def ind(rec, n): return next((i for _, i, _, k in rec.fields if k == n), "  ")
PART = {"partNumber": "part_no", "partName": "part_title"}
def parted(rec, e, say):
    for x in e:
        if L(x) in PART:
            fs = of(rec, words(x), "part_no", "part_title")
            if fs and not any(f.role == PART[L(x)] for f in fs): say.false("R number and name of a part exchanged", "titleInfo/" + L(x), words(x), fs)
def dated(rec, e, say):
    k, v = L(e), words(e)
    if e.getparent().getparent() is None or L(e.getparent().getparent()) != "mods": return
    fs = of(rec, v, "date", "date8", "prod_date", "dist_date", "print_date", "copyright_date", "capture_date", "perf_date", "date_other")
    if k == "dateModified" or k == "dateCaptured" and not of(rec, v, "capture_date"): say.false("R date of a kind that the source does not state", "originInfo/" + k, v, fs)
    elif k == "copyrightDate" and fs and not any(f.role == "copyright_date" for f in fs) and not re.search(r"©|\bcop|\bc\b|\bC\b|℗|\bp\b|\bP\b|\bDL\b|dépôt", v, re.I): say.false("R date of a kind that the source does not state", "originInfo/" + k, v, fs)
    elif k == "dateCreated" and fs and not any(f.role == "prod_date" for f in fs) and not made(rec): say.false("R date of a kind that the source does not state", "originInfo/" + k, v, fs)
def made(rec):
    from checks import unpublished
    return unpublished(rec)
# the kind of an element of a heading: its subfield, or for $a the kind of the field
HEAD_KIND = {"topic": "topic", "geographic": "geo", "temporal": "time", "occupation": "occupation", "genre": "genre", "hierarchicalGeographic": "geo", "geographicCode": "geo"}
SUB_KIND = {"x": "topic", "y": "geo", "z": "time"}; UNKNOWN_KIND = {"free", "nametitle", None}
def kinds(rec, v):
    """{kind: source subfields} for one element of the headings."""
    out = {}
    for f in of(rec, v, "subject"):
        k = SUB_KIND.get(f.code) if f.tag != "649" else "topic"
        if k is None: k = next((s[2] for s in rec.subj if s[1] == f.n), None) if f.code == "a" else "geo" if f.code == "g" else None
        out.setdefault(k, []).append(f)
    return out
def heading_kind(rec, subject, e, k):
    ks = kinds(rec, words(e))
    if not ks or k in ks or set(ks) & UNKNOWN_KIND or k == "topic" and set(ks) & {"title", "genre", "person", "corp", "family"} or k == "genre" and "topic" in ks and False: return None
    return [f for fs in ks.values() for f in fs][:2], "/".join(sorted(map(str, ks)))
def admin(rec, e, say):
    """What the record says of itself."""
    k, v = L(e), words(e); own = " ".join(f.value for f in rec.get("admin")); d = rec.raw100[:8] if rec.fmt == "um" else rec.cf.get("008", "")[:6]
    if k == "recordContentSource" and v not in own and not re.search(r"FrPBN|751131015|BnF|Bibliothèque nationale de France", v): say.false("E said of the record itself, and not true", "recordInfo/" + k, v)
    elif k in ("recordCreationDate", "recordChangeDate") and re.sub(r"\D", "", v)[-6:] not in (d[-6:],) and re.sub(r"\D", "", v)[-6:] not in own: say.false("E said of the record itself, and not true", "recordInfo/" + k, v, (), d)
    elif k == "languageOfCataloging" and v not in ("fre", "français", "French"): say.false("E said of the record itself, and not true", "recordInfo/" + k, v)
    elif k == "descriptionStandard" and v.lower() not in " ".join(x.lower() for t, _, s, _ in rec.fields if t in ("801", "018", "019", "016") for c, x in s): say.false("E said of the record itself, and not true", "recordInfo/" + k, v)
    elif k in ("recordOrigin", "recordInfoNote", "recordIdentifier") and not (k == "recordIdentifier"): say.read("recordInfo/" + k, v)
def continuing(rec): return rec.leader[7:8] in ("s", "i") if rec.fmt == "um" else rec.leader[8:9] == "s" or rec.cf.get("008", "")[6:7] in "cdu" and bool(rec.get("issn", "numbering", "frequency"))
def issued(rec, e, say):
    v = words(e).lower()
    if (v in ("serial", "continuing", "integrating resource")) != bool(continuing(rec)) and v not in ("integrating resource", "multipart monograph"): say.false("R issuance that is not that of the source", "originInfo/issuance", v, (), rec.leader)
ok = lambda *vs: lambda rec, e, v, m: None if v in vs else ("V a value of an attribute that its list does not have", ())
def first(rec, e, v, m): return None if next(x for x in m if x.tag == e.tag) is e or L(e) == "name" else ("R said to be the principal one, and not the first of the source", ())
def main_agent(rec, e, v, m):
    n = {t for x in e.findall(M + "namePart") for t in toks(x.text)}
    return None if any(h.main and set(toks(h.parts[0][1])) <= n for h in rec.heads) else ("R said to be the principal one, and not the first of the source", ())
def label(rec, e, v, m): return None
def no_text(rec, e, v, m): return None
def own_language(rec, e, v, m):
    k = TONGUE.get(v.lower().split("-")[0], v.lower().split("-")[0]); cat = L(e) in ("note", "subject", "genre", "abstract", "form", "classification", "topic")
    return None if k == "fre" or not cat and k in spoken(rec) else ("E a language given to a text that the source does not give it", rec.get("lang"))
def encoded(rec, e, v, m):
    shape = {"w3cdtf": r"-?\d{4}(-\d\d(-\d\d(T.*)?)?)?", "iso8601": r"-?\d{4}(-?\d\d(-?\d\d(T.*)?)?)?", "marc": r"[\du|]{4}|\d{6}", "edtf": r"[\dYXT?~%./:-]+", "temper": r"\S+"}.get(v)
    return None if shape and re.fullmatch(shape, words(e)) else ("V a date that is not in the form that its encoding states", ())
def qualified(rec, e, v, m):
    x = words(e); fs = of(rec, x, "date", "date8", "prod_date", "copyright_date", "print_date", "dist_date"); said = " ".join(f.value for f in rec.get("date", "prod_date", "print_date", "dist_date") if any(t in f.value for t in toks(x)))
    need = {"approximate": r"\b(ca|circa|vers|env|avant|après|entre)\b|\?|\.\.", "inferred": r"\[", "questionable": r"\?"}.get(v)
    return None if need and re.search(need, said, re.I) else ("R a doubt about a date that the source does not state", fs)
def bound(rec, e, v, m):
    """The first and the last year of a span: the other one beside it, in their order."""
    sis = [x for x in e.getparent() if x.tag == e.tag and x.get("encoding") == e.get("encoding")]; a, b = ([words(x) for x in sis if x.get("point") == k] for k in ("start", "end")); y = lambda s: re.search(r"\d{3,4}", s)
    if v == "end" and not a and not re.match(r"\W*-", " ".join(f.value for f in rec.get("date", "date8"))) and len(rec.dates8) < 2: return "R a date given as the end of a span that the source does not state", rec.get("date", "date8")
    if len(a) > 1 or len(b) > 1: return "R the bounds of a span that are not in their order", rec.get("date", "date8")
    if v == "start" and not b or v == "end" and not a or rec.bc: return None
    if len(a) != 1 or len(b) != 1 or y(a[0]) and y(b[0]) and int(y(a[0]).group()) > int(y(b[0]).group()) and [y(a[0]).group(), y(b[0]).group()] != rec.dates8[:2]: return "R the bounds of a span that are not in their order", rec.get("date", "date8")
def key(rec, e, v, m):
    ks = [x for x in m.iter() if x.get("keyDate")]; return ("R the key date is not the date of publication", ()) if len(ks) > 1 or L(e) in ("copyrightDate", "dateOther", "dateCaptured") and m.find(M + "originInfo/" + M + "dateIssued") is not None else None
def place_list(rec, e, v, m):
    x = words(e); good = {"iso3166": re.fullmatch(r"[A-Z]{2}", x), "marccountry": x in C.MARC_COUNTRY, "marcgac": re.fullmatch(r"[a-z]-", x[:2])}.get(v, None); return None if good else ("V a code that is not in the list that is named for it", ())
def tongue_list(rec, e, v, m): return None if {"iso639-2b": words(e) in C.LANGUAGE, "iso639-3": re.fullmatch("[a-z]{3}", words(e)), "rfc3066": re.fullmatch("[a-z]{2}(-.*)?", words(e)), "rfc5646": re.fullmatch("[a-z]{2}(-.*)?", words(e))}.get(v) else ("V a code that is not in the list that is named for it", ())
def code_or_text(rec, e, v, m):
    x = words(e); code = re.fullmatch(r"[a-z]{3}|[A-Z]{2}|\d{3,4}", x) is not None and (x in C.LANGUAGE if L(e) == "languageTerm" else len(x) == 2 if L(e) == "placeTerm" else True)
    return None if v not in ("code", "text") or (v == "code") == code or v == "text" and of(rec, x, "place", "print_place", "dist_place", "prod_place") else ("V a code given as words, or words as a code", ())
def marcform(rec, e, v, m): return None if v in ("gmd", "rdamedia", "rdacarrier", "rdacontent") or v == "marcform" and words(e) in ("print", "electronic", "microfilm", "microfiche", "microopaque", "large print", "braille") or v == "marccategory" and words(e) in ("text", "sound recording", "videorecording", "map", "electronic resource", "microform", "nonprojected graphic", "notated music", "globe", "kit", "motion picture") else ("V a code that is not in the list that is named for it", ())
def technique(rec, e, v, m): return None if {"technique": of(rec, words(e), "technique"), "material": of(rec, words(e), "technique"), "carrier": of(rec, words(e), "carrier", "gmd"), "media": of(rec, words(e), "media", "gmd"), "content": of(rec, words(e), "content", "gmd")}.get(v) else ("R a word of the description said to be of another kind", of(rec, words(e)))
def noted(rec, e, v, m):
    x = words(e)
    if v not in NOTE_ROLE: return "R note of a kind that the source does not state", near(rec, x)[:2]
    fs = near(rec, x) or [f for f in rec.facts if f.n >= 0 and len(set(toks(f.value)) & set(toks(x))) >= 2]
    if v == "bibliography" and re.search(r"ibliogr|filmogr|discogr|référenc", x, re.I): return None
    if v in ("acquisition", "ownership"): return None if any(w.strip().lower() in COPY_WORDS for w in x.partition(" :")[0].split(",")) and ("acqui" in v) == bool(re.search(r"don|vend|acqu|prove", x.partition(" :")[0], re.I)) or any(f.tag in ("316", "317", "318", "345", "940", "941") for f in fs) else ("R note of a kind that the source does not state", fs[:2])
    if NOTE_ROLE[v]: return None if any(f.role in NOTE_ROLE[v] for f in fs) or not toks(x) and any(norm(f.value) == x for f in rec.get(*NOTE_ROLE[v])) else ("R note of a kind that the source does not state", fs[:2])
    return None if any(f.tag in NOTE_TAG[v] for f in fs) else ("R note of a kind that the source does not state", fs[:2])
COPY_WORDS = {"ancien possesseur", "ancien détenteur", "donateur", "vendeur", "relieur", "dédicataire", "dédicateur", "annotateur", "commanditaire de la reliure", "ancien propriétaire", "provenance", "auteur de l'envoi", "destinataire de l'envoi", "signataire", "commissaire-priseur", "destinataire de lettres", "expéditeur de lettres", "auteur de l'ex-dono", "enlumineur", "marbreur", "doreur", "personne honorée", "organisateur de vente"}
def collection(rec, e, v, m): return None if (rec.leader[7:8] == "c" if rec.fmt == "um" else rec.leader[8:9] == "c") else ("R said to be a collection, and the source is no collection", ())
def manuscript(rec, e, v, m): return None if made(rec) else ("R said to be a manuscript, and the source is none", ())
def numbered(rec, e, v, m):
    x = words(e)
    if v in NUMBER[rec.fmt]:
        fs = of(rec, x, "pubno", "extid"); ok = NUMBER[rec.fmt][v]; return None if not fs or any((f.tag if rec.fmt == "im" and f.tag != "023" else ind(rec, f.n)[0]) in ok for f in fs) else ("R number of a kind that its field does not say", fs)
    if v == "issn-l" and not of(rec, x, "issnl"): return "R number of a kind that its field does not say", of(rec, x)
    return None if v not in SHAPE or e.get("invalid") or re.match(SHAPE[v], x) else ("V an identifier that has not the form of its type", ())
def invalid(rec, e, v, m): return None if v != "yes" or not good_number(words(e)) or of(rec, words(e), "badid") or not any(compact(f.value) == compact(words(e)) for f in rec.get("isbn", "issn", "ismn", "ean")) or L(e.getparent()) == "relatedItem" else ("R a good number called invalid", of(rec, words(e)))
def name_id(rec, e, v, m): x = words(e); return None if {"isni": re.search(r"ISNI|isni\.org", x) or re.fullmatch(r"(\d{4} ?){3}\d{3}[\dX]", x), "local": re.match(r"\(FrPBN\)|FRBNF|\d{8}$", x), "viaf": re.search("viaf", x), "orcid": re.search(r"\d{4}-\d{4}-\d{4}", x) }.get(v) else ("V an identifier that has not the form of its type", ())
def good_number(x):
    n = re.sub(r"[\s-]", "", x); return isbn_ok(n) or ean_ok(n) or re.fullmatch(r"\d{7}[\dXx]", n) is not None
NOID = "0123456789bcdfghjkmnpqrstvwxz"
def ark_ok(x):
    """The last letter of an ARK of the BnF is computed from the rest of its name (NOID); so read off the 3 366 ARKs of a lot, which all obey it."""
    b = x.rpartition("/")[2]; return b[-1:] == NOID[sum(i * max(NOID.find(ch), 0) for i, ch in enumerate(b[:-1], 1)) % 29]
def authority(rec, e, v, m):
    """The address of an authority record of the BnF holds the number of one of the headings that have this name."""
    i = re.search(r"ark:/12148/cb(\d{8})\w$", v)
    if not i: return None if "bnf.fr" not in v else ("E address of an authority that is not that of the heading", ())
    if not ark_ok(v): return "E address of an authority whose check character is wrong", ()
    n = i.group(1); t = set(toks(words(e)))
    if L(e) == "name":
        hs = [h for h in rec.heads if set(toks(h.parts[0][1])) <= t]; return None if any(n in x for h in hs for x in h.ids) or any(n in f.value for f in rec.get("subject_id")) and L(e.getparent()) == "subject" else ("E address of an authority that is not that of the heading", [])
    return None if any(n in f.value for f in rec.get("subject_id", "link_id", "agent_id")) or any(n in x for _, _, s, _ in rec.fields for c, x in s if c in "30o") else ("E address of an authority that is not that of the heading", [])
def part_type(rec, e, v, m):
    x = words(e)
    if v == "date": return None if re.search(r"\d|\.\.", x) else ("R a part of a name given as another", ())
    hs = [h for h in rec.heads if any(toks(x) == toks(p) for _, p in h.parts + h.quals) or any(toks(x) == toks(d) for d in h.dates)]
    code = {"family": ("a",), "given": ("m", "b"), "termsOfAddress": ("c", "d", "e", "h", "r", "n")}.get(v, ()); return None if any(c in code and toks(x) == toks(p) for h in hs for c, p in h.parts + h.quals) and not any(toks(x) == toks(d) for h in hs for d in h.dates) else ("R a part of a name given as another", ())
def supplied(rec, e, v, m): return None if L(e) != "place" or "[" in words(e) or any("[" in f.value for f in near(rec, words(e), "place", "print_place", "dist_place", "prod_place")) else ("R said to be supplied, and the source has no bracket", near(rec, words(e)))
def edition_list(rec, e, v, m): return None
def level(rec, e, v, m):
    f = [i for t, i, s, n in rec.fields if rec.fmt == "um" and t[:2] in ("60", "61") for x in [1] if i[0] == "1" and any(toks(w) and set(toks(w)) <= set(toks(words(e))) for c, w in s if c == "a")]; return None if f else ("R said to be the principal one, and not the first of the source", ())
def reviewed(rec, e, v, m):
    """The label of an abstract: a review is what a critic says (INTERMARC 833, UNIMARC 329), and 330 is not one."""
    crit = bool(near(rec, words(e), "review")); says = bool(re.search("review|critique", v, re.I)); return None if says == crit or re.match("summary|abstract|résumé", v, re.I) and not crit else ("R a summary called a review" if says else "R a review called a summary", near(rec, words(e)))
def cite(rec, e, v, m): return ("R something said of a digital copy that the source does not state", ())
def genre_list(rec, e, v, m):
    """The list of a genre, as the source names it ($2)."""
    fs = [f for f in of(rec, words(e), "genre", "subject")]; own = {fold(x) for f in fs for _, _, s, n in rec.fields if n == f.n for c, x in s if c == "2"}; t608 = any(f.tag in ("606", "600", "607") for f in fs)
    near_ = {"rameau": {"rameau", "ram"}, "lcsh": {"lcsh", "libraryofcongresssubjectheadings"}}.get(fold(v), {fold(v)})
    return None if not fs or near_ & own or not own and fold(v) not in ("lcsh", "lcgft", "mesh", "gnd", "fast", "aat") or any(near_ & {o[:len(x)] for x in near_} for o in own) or fold(v) not in ("lcsh", "lcgft", "mesh", "gnd", "fast", "swd", "aat", "rvm") else ("R genre said to come from another list", fs)
ATTR = {("titleInfo", "type"): label, ("titleInfo", "otherType"): label, ("titleInfo", "displayLabel"): label, ("titleInfo", "supplied"): supplied, ("titleInfo", "usage"): lambda r, e, v, m: ("R said to be the principal one, and not the first of the source", ()) if e.get("type") else None, ("titleInfo", "valueURI"): authority, (None, "altRepGroup"): label,
 (None, "lang"): own_language, (None, "script"): lambda r, e, v, m: None if written(words(e), v) else ("V a script that the text is not written in", ()), (None, "authorityURI"): lambda r, e, v, m: None if re.search({"marcrelator": "relators", "iso639-2b": "iso639-2", "intermarc": "bnf.fr", "unimarc": "bnf.fr|iflastandards"}.get(e.get("authority"), ""), v) else ("V the address of another list than the one that is named", ()),
 ("name", "type"): label, ("name", "usage"): main_agent, ("name", "valueURI"): authority, ("subject", "valueURI"): authority, ("topic", "valueURI"): authority, ("geographic", "valueURI"): authority, ("temporal", "valueURI"): authority, ("genre", "valueURI"): authority, ("title", "valueURI"): authority, ("namePart", "type"): part_type, ("nameIdentifier", "type"): name_id,
 ("roleTerm", "type"): code_or_text, ("roleTerm", "authority"): label, ("typeOfResource", "collection"): collection, ("typeOfResource", "manuscript"): manuscript, ("typeOfResource", "usage"): first, ("genre", "authority"): genre_list, ("originInfo", "eventType"): label, ("place", "supplied"): supplied, ("placeTerm", "type"): code_or_text, ("placeTerm", "authority"): place_list,
 ("language", "objectPart"): label, ("language", "usage"): first, ("languageTerm", "type"): code_or_text, ("languageTerm", "authority"): tongue_list, ("form", "authority"): marcform, ("form", "type"): technique, ("note", "type"): noted, ("note", "displayLabel"): label, ("subject", "authority"): label, ("name", "authority"): label, ("topic", "authority"): label, ("geographic", "authority"): label, ("subject", "usage"): level,
 ("classification", "authority"): label, ("classification", "edition"): label, ("classification", "displayLabel"): label, ("relatedItem", "type"): label, ("relatedItem", "otherType"): label, ("relatedItem", "displayLabel"): label, ("identifier", "type"): numbered, ("identifier", "displayLabel"): label, ("identifier", "invalid"): invalid, ("accessCondition", "type"): lambda r, e, v, m: None if v == "restriction on access" else ("R a condition of another kind than that of the source", near(r, words(e))),
 ("abstract", "displayLabel"): reviewed, ("abstract", "type"): lambda r, e, v, m: None if not re.search("review|critique", v, re.I) or near(r, words(e), "review") else ("R a summary called a review", near(r, words(e))), ("recordIdentifier", "source"): lambda r, e, v, m: None if v in ("FrPBN", "FR-751131015", "BnF", "ark") else ("E said of the record itself, and not true", ()), ("url", "displayLabel"): label,
 **{(None, k): (lambda r, e, v, m: None) for k in ("space", "authority_")}, **{(d, k): f for d in ("dateIssued", "dateCreated", "copyrightDate", "dateOther", "dateCaptured", "dateValid", "dateModified") for k, f in (("encoding", encoded), ("qualifier", qualified), ("point", bound), ("keyDate", key), ("type", label))}, ("dateOther", "type"): lambda r, e, v, m: other_date(r, e, v)}
OTHER = {"distribution": ("dist_date",), "manufacture": ("print_date",), "production": ("prod_date",), "performance": ("perf_date", "codeddate", "date8")}
def other_date(rec, e, v):
    fs = of(rec, words(e)); ev = e.getparent().get("eventType")
    if v not in OTHER: return "R date of a kind that the source does not state", fs
    return ("R date of a kind that the source does not state", fs) if (ev and ev != v) or v == "performance" and not rec.performance and not any(f.role in OTHER[v] for f in fs) else None

def series(rec, groups, say):
    """Title, number and ISSN stated as one series are those of one field of the source."""
    own = {}
    for f in rec.facts: own.setdefault(f.n, []).append(f)
    text = {n: " ".join(toks(" ".join(f.value for f in fs))) for n, fs in own.items()}
    for path, vs in groups:
        vs = [v for v in vs if toks(v)]
        if len(vs) < 2: continue
        holds = [{n for n, t in text.items() if " %s " % " ".join(toks(v)) in " %s " % t} for v in vs]
        both = {t for t in rec.facts if t.role in ("link_issn", "issn")}
        if all(holds) and not set.intersection(*holds) and not any(re.fullmatch(r"\d{4}-\d{3}[\dXx]", v) for v in vs): say.false("G the number of one series given to another", path, " ; ".join(vs), [f for n in holds[-1] | holds[0] for f in own[n][:1]][:3])
def double(say, xs):
    """The same element with the same value, twice: no false value, and noise. Counted."""
    seen = set()
    for p, v in xs:
        if (p, v) in seen: say.add("measure", "E one value written twice in an element", claim(p, str(v[-1])[:80]), "", say.std)
        seen.add((p, v))
def order(rec, doc, target, add):
    """The order of the names in the source (who comes first) is a fact of the description that no format defines: counted, not judged."""
    if target not in ("dc", "mods", "marc21"): return
    at = []
    for c in doc.claims:
        if c.el != "agent": continue
        n = next((h.n for h in rec.heads if toks(h.parts[0][1]) and " ".join(toks(h.name())) in " ".join(toks(c.value))), None)
        if n is not None and n not in at: at.append(n)
    main = {h.n for h in rec.heads if h.main}; rest = [n for n in at if n not in main]
    if rest != sorted(rest) or at and main & set(at) and at[0] not in main: add("measure", "E names in another order than that of the source", claim("names", " ".join(map(str, at))), "", target)
