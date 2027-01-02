#!/usr/bin/env python3
"""What would the checker let pass? Faults that a converter can make are put, one kind at a time, in copies of the real outputs of a lot, and the checks are run on them.

  python3 -I inject.py <workdir> [--vocab DIR] [--targets dc,mods,…] [--only WORDS] [--n 8] [--seed 1] [--sample 90]

<workdir> is a converted lot; nothing is written there. Each line: how many of the altered records raise a finding that the same outputs do not raise
unaltered, and its family. "counted": a measure; "loss": no finding, but one more value counted as missing; "known": not judged, with the reason (`KNOWN`, and README.md, "What it cannot see").
Exit code 1 when a fault is UNSEEN and no reason is given."""
import os, sys; sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import argparse, copy, glob, json, random, re, tempfile
from collections import Counter, defaultdict
from lxml import etree
import accept, rdf, source, tables as T
from source import ARK, norm
M, S = "{http://www.loc.gov/mods/v3}", "{http://www.loc.gov/MARC21/slim}"
WRAP = {"dc": "collection", "mods": M + "modsCollection", "marc21": S + "collection"}

# ------------------------------------------------------------ faults of an XML output: f(record, another record) -> True when one was made
def X(r, path): return r.findall(re.sub(r"(?<![\w@'\[])([a-zA-Z]\w*)(?![\w'=\]])", lambda m: M + m.group(1), path) if str(r.tag).startswith(M) else path)
def first(r, path, ok=lambda e: True): return next((e for e in X(r, path) if ok(e)), None)
def setat(path, k, new, ok=lambda e: True):
    """Give the first such element another attribute; new: a value, None to take it away, or {old: new}."""
    def f(r, o):
        e = first(r, path, lambda e: ok(e) and (not isinstance(new, dict) or e.get(k) in new) and e.get(k) != new)
        if e is None or new is None and e.get(k) is None: return False
        v = new[e.get(k)] if isinstance(new, dict) else new
        if v is None: del e.attrib[k]
        else: e.set(k, v)
        return True
    return f
def settext(path, fn, ok=lambda e: True):
    def f(r, o):
        e = first(r, path, lambda e: e.text and ok(e) and fn(e.text) not in (None, e.text)); 
        if e is None: return False
        e.text = fn(e.text); return True
    return f
def rename(path, tag, ok=lambda e: True):
    def f(r, o):
        e = first(r, path, ok)
        if e is None: return False
        e.tag = M + tag; return True
    return f
def foreign(path, ok=lambda e: True, add=True):
    """The same element of another record: a value that is right, but of another node."""
    def f(r, o):
        here, there = first(r, path, ok), first(o, path, ok); text = lambda e: "".join(e.itertext())
        if there is None or not add and here is None or here is not None and text(here) == text(there): return False
        new = copy.deepcopy(there)
        if add: r.append(new)
        else: here.getparent().replace(here, new)
        return True
    return f
def swap(path, sub):
    """The same part of two sisters exchanged: dates, numbers, roles of two agents."""
    def f(r, o):
        es = [x for e in X(r, path) for x in [first(e, sub)] if x is not None and x.text]
        for a in es:
            for b in es:
                if a.text != b.text: a.text, b.text = b.text, a.text; return True
        return False
    return f
def reverse(path):
    """The first two such elements in the other order."""
    def f(r, o):
        es = X(r, path)
        if len(es) < 2 or "".join(es[0].itertext()) == "".join(es[1].itertext()): return False
        p = es[1].getparent(); p.remove(es[1]); es[0].addprevious(es[1]); return True
    return f
def under(path, xml):
    """A new child, true of nothing in the source."""
    def f(r, o):
        e = r if path == "." else first(r, path)
        if e is None: return False
        ns = r.tag.partition("}")[0][1:] if "}" in r.tag else ""; e.append(etree.fromstring('<x xmlns="%s" xmlns:dc="http://purl.org/dc/elements/1.1/">%s</x>' % (ns, xml) if ns else '<x xmlns:dc="http://purl.org/dc/elements/1.1/">%s</x>' % xml)[0]); return True
    return f
def F(tag, ind=None, code=None): return lambda r: [e for e in r.findall(S + "datafield") if re.fullmatch(tag, e.get("tag")) and (ind is None or re.fullmatch(ind, e.get("ind1") + e.get("ind2"))) and (code is None or any(s.get("code") == code for s in e))]
def ind(tag, n, new, was=None, code=None):
    def f(r, o):
        for e in F(tag, was, code)(r):
            if e.get("ind%d" % n) != new: e.set("ind%d" % n, new); return True
        return False
    return f
def sub(tag, code, fn, was=None):
    def f(r, o):
        for e in F(tag, was)(r):
            for s in e:
                if s.get("code") == code and s.text and fn(s.text) not in (None, s.text): s.text = fn(s.text); return True
        return False
    return f
def recode(tag, a, b, was=None):
    def f(r, o):
        for e in F(tag, was, a)(r):
            next(s for s in e if s.get("code") == a).set("code", b); return True
        return False
    return f
def retag(tag, new, inds=None, was=None, code=None):
    def f(r, o):
        for e in F(tag, was, code)(r):
            e.set("tag", new)
            if inds: e.set("ind1", inds[0]); e.set("ind2", inds[1])
            return True
        return False
    return f
def add(tag, inds, **k):
    def f(r, o):
        e = etree.SubElement(r, S + "datafield", tag=tag, ind1=inds[0], ind2=inds[1])
        for c, v in k.items(): etree.SubElement(e, S + "subfield", code=c.strip("_")).text = v
        later = next((x for x in r.findall(S + "datafield") if x is not e and x.get("tag") > tag), None)
        if later is not None: later.addprevious(e)
        return True
    return f
def another(tag, was=None):
    def f(r, o):
        es = F(tag, was)(o); mine = {"".join(x.itertext()) for x in F(tag)(r)}
        for e in es:
            if "".join(e.itertext()) not in mine:
                at = next((x for x in r.findall(S + "datafield") if x.get("tag") > e.get("tag")), None); e = copy.deepcopy(e)
                at.addprevious(e) if at is not None else r.append(e); return True
        return False
    return f
def pos(tag, i, new, ok=lambda v: True):
    """Another code at one position of 008 or of the leader."""
    def f(r, o):
        e = r.find(S + "leader") if tag == "LDR" else next((x for x in r.findall(S + "controlfield") if x.get("tag") == tag), None)
        if e is None or not ok(e.text): return False
        v = new[e.text[i:i + len(next(iter(new)))]] if isinstance(new, dict) and e.text[i:i + len(next(iter(new)))] in new else None if isinstance(new, dict) else new
        if v is None or e.text[i:i + len(v)] == v: return False
        e.text = e.text[:i] + v + e.text[i + len(v):]; return True
    return f
def swapped(tag, code):
    def f(r, o):
        es = [s for e in F(tag)(r) for s in e if s.get("code") == code]
        for a in es:
            for b in es:
                if a.text != b.text: a.text, b.text = b.text, a.text; return True
        return False
    return f
def order(tag, a, b):
    """Subfield $a and $b of one field in the other order."""
    def f(r, o):
        for e in F(tag)(r):
            x, y = (next((s for s in e if s.get("code") == c), None) for c in (a, b))
            if x is not None and y is not None: e.remove(y); x.addprevious(y); return True
        return False
    return f
year = lambda v: (lambda m: m and v[:m.start()] + str(int(m.group()) + 1) + v[m.end():])(re.search(r"1\d{3}|20\d\d", v))
DC = "{http://purl.org/dc/elements/1.1/}"
def dcmove(a, b):
    def f(r, o):
        e = r.find(DC + a)
        if e is None: return False
        e.tag = DC + b; return True
    return f
lang = lambda v: {"fre": "eng", "eng": "fre", "ger": "dut", "ita": "spa"}.get(v, "fre"); XML = "{http://www.w3.org/XML/1998/namespace}lang"
code3 = lambda e: e.get("type") == "code"; text = lambda e: e.get("type") == "text"
FAULTS = {
"dc": [
 *[("dc:%s written as dc:%s" % p, dcmove(*p)) for p in (("creator", "publisher"), ("publisher", "creator"), ("publisher", "contributor"), ("contributor", "creator"), ("subject", "type"), ("subject", "coverage"), ("type", "subject"), ("type", "format"), ("format", "description"), ("format", "type"), ("title", "description"), ("relation", "source"), ("source", "relation"), ("date", "coverage"), ("description", "subject"), ("coverage", "subject"), ("rights", "description"), ("language", "description"))],
 ("dc:title first and second in the other order", reverse(DC + "title")), ("dc:creator in the other order", reverse(DC + "creator")), ("dc:language in the other order", reverse(DC + "language")),
 ("xml:lang of a title that is not its language", lambda r, o: r.find(DC + "title").set(XML, "zu") or True), ("xml:lang of a subject that is not its language", lambda r, o: r.find(DC + "subject") is not None and (r.find(DC + "subject").set(XML, "zu") or True)),
 ("dc:identifier of another record", lambda r, o: (r.append(copy.deepcopy(next(e for e in o.findall(DC + "identifier") if "ark:" not in e.text))) or True)), ("dc:subject of another record", lambda r, o: o.find(DC + "subject") is not None and (r.append(copy.deepcopy(o.find(DC + "subject"))) or True)),
 ("dc:creator of another record", lambda r, o: o.find(DC + "creator") is not None and (r.append(copy.deepcopy(o.find(DC + "creator"))) or True)), ("dc:language that is not the source's", settext(DC + "language", lang)), ("dc:date a year later", settext(DC + "date", year)),
 ("dc:rights that the source does not state", under(".", "<dc:rights>Domaine public</dc:rights>")), ("one value written twice", lambda r, o: r.append(copy.deepcopy(r.find(DC + "title"))) or True),
 ("a raw code as a word", under(".", "<dc:type>11702</dc:type>"))],
"mods": [
 ("titleInfo alternative given as translated", setat("titleInfo", "type", {"alternative": "translated"})), ("titleInfo alternative given as uniform", setat("titleInfo", "type", {"alternative": "uniform"})), ("titleInfo alternative given as abbreviated", setat("titleInfo", "type", {"alternative": "abbreviated"})),
 ("titleInfo uniform given as alternative", setat("titleInfo", "type", {"uniform": "alternative"})), ("titleInfo translated given as alternative", setat("titleInfo", "type", {"translated": "alternative"})), ("title proper given as alternative", setat("titleInfo", "type", "alternative", lambda e: e.get("type") is None)),
 ("usage=primary on a second title", setat("titleInfo", "usage", "primary", lambda e: e.get("type") is not None)), ("otherType Former title for a variant", setat("titleInfo", "otherType", {"Variant title": "Former title"})), ("otherType Key title for a variant", setat("titleInfo", "otherType", {"Variant title": "Key title"})), ("otherType Cover title for a variant", setat("titleInfo", "otherType", {"Variant title": "Cover title"})), ("supplied=yes on a transcribed title", setat("titleInfo", "supplied", "yes", lambda e: e.get("type") is None and e.get("supplied") is None)),
 ("lang of a title that is not its language", setat("titleInfo", "lang", "zul")), ("script of a title", setat("titleInfo", "script", "Cyrl")), ("transliteration of a title", setat("titleInfo", "transliteration", "pinyin")), ("lang of a note", setat("note", "lang", "zul")), ("lang of a subject", setat("subject", "lang", "zul")), ("lang of an abstract", setat("abstract", "lang", "zul")), ("lang of a genre", setat("genre", "lang", "zul")),
 ("title of another record", foreign("titleInfo", lambda e: e.get("type") == "alternative")), ("subTitle and title exchanged", swap("titleInfo", "*")),
 ("subTitle given as partName", rename("titleInfo/subTitle", "partName")), ("partName given as subTitle", rename("titleInfo/partName", "subTitle")), ("partNumber given as partName", rename("titleInfo/partNumber", "partName")), ("title split in nonSort, not an article", lambda r, o: (lambda t: t is not None and (lambda w: len(w) > 2 and len(w[0]) > 4 and (t.addprevious(etree.Element(M + "nonSort")), setattr(t.getprevious(), "text", w[0] + " "), setattr(t, "text", " ".join(w[1:])), True)[-1])(t.text.split()))(first(r, "titleInfo/title"))),
 ("name type personal given as corporate", setat("name", "type", {"personal": "corporate"})), ("name type corporate given as personal", setat("name", "type", {"corporate": "personal"})), ("name type corporate given as conference", setat("name", "type", {"corporate": "conference"})), ("name type family given as personal", setat("name", "type", {"family": "personal"})), ("name without a type", setat("name", "type", None)),
 ("usage=primary on a secondary agent", lambda r, o: (lambda ns: len(ns) > 1 and (ns[-1].set("usage", "primary") or True))([n for n in X(r, "name") if any((t.text or "").strip() not in ("aut", "cre", "Auteur du texte") for t in X(n, "role/roleTerm"))])), ("altRepGroup without a partner", setat("name", "altRepGroup", "07")), ("dates of two agents exchanged", lambda r, o: swap("name", "namePart[@type='date']")(r, o)), ("numbers of two agents exchanged", lambda r, o: swap("name", "nameIdentifier[@type='local']")(r, o)), ("roles of two agents exchanged", swap("name", "role/roleTerm")),
 ("valueURI of a name of another record", lambda r, o: (lambda a, b: a is not None and b is not None and a.get("valueURI") != b.get("valueURI") and (a.set("valueURI", b.get("valueURI")) or True))(*(first(x, "name", lambda e: e.get("valueURI")) for x in (r, o)))), ("valueURI of a subject of another record", lambda r, o: (lambda a, b: a is not None and b is not None and a.get("valueURI") != b.get("valueURI") and (a.set("valueURI", b.get("valueURI")) or True))(*(first(x, "subject", lambda e: e.get("valueURI")) for x in (r, o)))),
 ("namePart date given as a family name", setat("name/namePart", "type", {"date": "family"})), ("namePart date given as termsOfAddress", setat("name/namePart", "type", {"date": "termsOfAddress"})), ("whole name given as family name", setat("name/namePart", "type", "family", lambda e: e.get("type") is None and "," in (e.text or ""))),
 ("nameIdentifier local given as isni", setat("name/nameIdentifier", "type", {"local": "isni"})), ("nameIdentifier isni given as viaf", setat("name/nameIdentifier", "type", "viaf", lambda e: "ISNI" in (e.text or "") or e.get("type") == "isni")),
 ("roleTerm intermarc given as marcrelator", setat("name/role/roleTerm", "authority", {"intermarc": "marcrelator"})), ("roleTerm code given as text", setat("name/role/roleTerm", "type", {"code": "text"})), ("roleTerm text given as code", setat("name/role/roleTerm", "type", {"text": "code"})), ("roleTerm of another function", settext("name/role/roleTerm", lambda v: {"aut": "ill", "trl": "aut", "edt": "trl", "ill": "pht"}.get(v))), ("roleTerm label in another sense", settext("name/role/roleTerm", lambda v: "Relieur" if len(v) > 3 else None)),
 ("roleTerm authorityURI of another list", setat("name/role/roleTerm", "authorityURI", "http://id.loc.gov/authorities/names", lambda e: e.get("type") == "code")), ("name of another record", foreign("name")),
 ("typeOfResource text given as notated music", settext("typeOfResource", lambda v: "notated music" if v == "text" else None)), ("typeOfResource still image given as moving image", settext("typeOfResource", lambda v: {"still image": "moving image", "moving image": "still image"}.get(v))), ("typeOfResource sound recording-musical given as nonmusical", settext("typeOfResource", lambda v: {"sound recording-musical": "sound recording-nonmusical", "sound recording-nonmusical": "sound recording-musical", "sound recording": "sound recording-musical"}.get(v))), ("typeOfResource collection=yes", setat("typeOfResource", "collection", "yes")), ("typeOfResource manuscript=yes on a printed book", setat("typeOfResource", "manuscript", "yes", lambda e: e.get("manuscript") is None and (e.getparent().findtext(M + "physicalDescription/" + M + "form") or "").startswith("Texte imp"))), ("typeOfResource usage=primary on the second", lambda r, o: (lambda t: len(t) > 1 and (t[1].set("usage", "primary") or True))(X(r, "typeOfResource"))),
 ("genre authority rameau given as lcsh", setat("genre", "authority", {"rameau": "lcsh", "frTAV": "lcgft"})), ("genre that the source has not", under(".", "<genre authority=\"rameau\">Romans policiers</genre>")), ("genre of another record", foreign("genre", lambda e: e.get("authority"))), ("genre type=style", setat("genre", "type", "style")), ("genre given as form", lambda r, o: (lambda g, p: g is not None and p is not None and (setattr(etree.SubElement(p, M + "form"), "text", g.text), g.getparent().remove(g), True)[-1])(first(r, "genre", lambda e: e.get("authority")), first(r, "physicalDescription"))),
 *[("originInfo eventType %s given as %s" % p, setat("originInfo", "eventType", {p[0]: p[1]}, lambda e: len(e) > 1)) for p in (("publication", "manufacture"), ("publication", "distribution"), ("publication", "production"), ("manufacture", "publication"), ("distribution", "publication"), ("production", "publication"), ("copyright", "publication"))],
 ("originInfo without eventType given as manufacture", setat("originInfo", "eventType", "manufacture", lambda e: e.get("eventType") is None and e.find(M + "publisher") is not None)), ("originInfo displayLabel untrue", setat("originInfo", "displayLabel", "Imprimé par", lambda e: e.find(M + "publisher") is not None and e.get("eventType") is None)),
 ("dateIssued given as dateCreated", rename("originInfo/dateIssued", "dateCreated")), ("dateIssued given as copyrightDate", rename("originInfo/dateIssued", "copyrightDate")), ("dateIssued given as dateCaptured", rename("originInfo/dateIssued", "dateCaptured")), ("copyrightDate given as dateIssued", rename("originInfo/copyrightDate", "dateIssued")), ("dateIssued given as dateModified", rename("originInfo/dateIssued", "dateModified")), ("dateOther distribution given as manufacture", setat("originInfo/dateOther", "type", {"distribution": "manufacture"})), ("dateOther type production given as performance", setat("originInfo/dateOther", "type", {"production": "performance"})),
 ("dateIssued point=end", setat("originInfo/dateIssued", "point", "end")), ("dateOther start and end exchanged", setat("originInfo/dateOther", "point", {"start": "end"})), ("dateIssued encoding=iso8601 of a date in words", setat("originInfo/dateIssued", "encoding", "iso8601", lambda e: not re.fullmatch(r"[\d-]+", e.text or ""))), ("dateIssued encoding=marc of a free date", setat("originInfo/dateIssued", "encoding", "marc", lambda e: not re.fullmatch(r"[\du|]{4}", e.text or ""))), ("dateIssued qualifier=approximate of a certain date", setat("originInfo/dateIssued", "qualifier", "approximate", lambda e: re.fullmatch(r"\d{4}", e.text or ""))), ("dateIssued qualifier=inferred of a transcribed date", setat("originInfo/dateIssued", "qualifier", "inferred", lambda e: re.fullmatch(r"\d{4}", e.text or ""))), ("dateIssued keyDate on a copyright date", lambda r, o: (lambda c, d: c is not None and d is not None and (c.set("keyDate", "yes") or True))(first(r, "originInfo/copyrightDate"), first(r, "originInfo/dateIssued"))), ("dateIssued calendar=Gregorian of a republican date", setat("originInfo/dateIssued", "calendar", "Hebrew")), ("dateIssued a year later", settext("originInfo/dateIssued", year)),
 ("placeTerm of another country", settext("originInfo/place/placeTerm", lambda v: {"FR": "GB", "GB": "FR", "US": "FR", "DE": "FR", "IT": "ES"}.get(v))), ("placeTerm code given as text", setat("originInfo/place/placeTerm", "type", {"code": "text"})), ("placeTerm iso3166 given as marccountry", setat("originInfo/place/placeTerm", "authority", {"iso3166": "marccountry"})), ("place supplied=yes without brackets", setat("originInfo/place", "supplied", "yes", lambda e: "[" not in "".join(e.itertext()))), ("publisher of another record", foreign("originInfo/publisher", add=False)), ("edition given as publisher", rename("originInfo/edition", "publisher")), ("frequency given as edition", rename("originInfo/frequency", "edition")), ("frequency authority=marcfrequency of words", setat("originInfo/frequency", "authority", "marcfrequency")), ("issuance serial of a monograph", lambda r, o: first(r, "originInfo/issuance") is None and first(r, "identifier[@type='isbn']") is not None and under("originInfo", "<issuance>serial</issuance>")(r, o)),
 ("languageTerm of another language", settext("language/languageTerm", lang)), ("languageTerm authority rfc3066 of a MARC code", setat("language/languageTerm", "authority", "rfc3066")), ("languageTerm code given as text", setat("language/languageTerm", "type", {"code": "text"})), ("language objectPart subtitle given as summary", setat("language", "objectPart", {"subtitle or caption": "summary"})), ("language objectPart title given as libretto", setat("language", "objectPart", {"title proper": "libretto"})), ("language of the text given as that of a part", setat("language", "objectPart", "summary", lambda e: e.get("objectPart") is None)), ("language of a part given as that of the text", setat("language", "objectPart", None, lambda e: "".join(e.itertext()) not in {"".join(x.itertext()) for x in e.getparent() if x.tag == e.tag and x.get("objectPart") is None})), ("language usage=primary on the second", lambda r, o: (lambda t: len(t) > 1 and (t[1].set("usage", "primary") or True))([e for e in X(r, "language") if e.get("objectPart") is None])), ("scriptTerm that the source does not state", under("language", "<scriptTerm type=\"code\" authority=\"iso15924\">Cyrl</scriptTerm>")),
 ("form authority=marcform of a word", setat("physicalDescription/form", "authority", "marcform")), ("form type=technique of a support", setat("physicalDescription/form", "type", "technique")), ("extent unit=pages", setat("physicalDescription/extent", "unit", "pages")), ("digitalOrigin born digital of a printed book", under("physicalDescription", "<digitalOrigin>born digital</digitalOrigin>")), ("reformattingQuality", under("physicalDescription", "<reformattingQuality>preservation</reformattingQuality>")), ("extent given as form", rename("physicalDescription/extent", "form")), ("extent of another record", foreign("physicalDescription/extent", add=False)),
 ("note statement of responsibility given as performers", setat("note", "type", {"statement of responsibility": "performers"})), ("note given as thesis", setat("note", "type", "thesis", lambda e: e.get("type") is None)), ("note given as bibliography", setat("note", "type", "bibliography", lambda e: e.get("type") is None and "ibliogr" not in (e.text or ""))), ("note trade mark given as ownership", setat("note", "type", {"trade mark": "ownership"})), ("note venue given as acquisition", setat("note", "type", {"venue": "acquisition"})), ("note given as funding", setat("note", "type", "funding", lambda e: e.get("type") is None)), ("note displayLabel untrue", setat("note", "displayLabel", "Dépouillement", lambda e: e.get("type") is None)), ("note of another record", foreign("note", lambda e: e.get("type") is None and len(e.text or "") > 30)), ("note given as abstract", rename("note", "abstract", lambda e: e.get("type") is None)), ("abstract given as note", rename("abstract", "note")), ("abstract given as tableOfContents", rename("abstract", "tableOfContents")), ("tableOfContents given as abstract", rename("tableOfContents", "abstract")), ("abstract type=review", setat("abstract", "type", "Review")), ("targetAudience authority", setat("targetAudience", "authority", "marctarget")), ("note given as targetAudience", rename("note", "targetAudience", lambda e: e.get("type") is None)),
 ("subject topic given as geographic", rename("subject/topic", "geographic")), ("subject geographic given as topic", rename("subject/geographic", "topic")), ("subject temporal given as topic", rename("subject/temporal", "topic")), ("subject topic given as temporal", rename("subject/topic", "temporal")), ("subject topic given as occupation", rename("subject/topic", "occupation")), ("subject topic given as genre", rename("subject/topic", "genre")), ("subject elements in the other order", reverse("subject/*")), ("subject authority rameau given as lcsh", setat("subject", "authority", {"rameau": "lcsh"})), ("subject authority lcsh given as rameau", setat("subject", "authority", {"lcsh": "rameau"})), ("subject usage=primary", setat("subject", "usage", "primary")), ("subject of another record", foreign("subject")), ("subject name type corporate given as personal", setat("subject/name", "type", {"corporate": "personal", "personal": "corporate"})), ("subject name given as the name of a creator", lambda r, o: (lambda n: n is not None and (r.append(copy.deepcopy(n)) or True))(first(r, "subject/name"))), ("coordinates of the other hemisphere", settext("subject/cartographics/coordinates", lambda v: v.replace("N", "S") if "N" in v else v.replace("E", "W") if "E" in v else None)), ("scale ten times larger", settext("subject/cartographics/scale", lambda v: re.sub(r"0(?=\D*$)", "", v, 1))), ("displayLabel of a subject untrue", setat("subject", "displayLabel", "Personnage représenté")),
 ("classification ddc given as lcc", setat("classification", "authority", {"ddc": "lcc", "udc": "ddc"})), ("classification edition 23 given as 21", setat("classification", "edition", {"23": "21"})), ("classification of another record", foreign("classification", lambda e: e.get("authority") == "ddc")), ("classification displayLabel untrue", setat("classification", "displayLabel", {"Cadre de classement de la Bibliographie nationale française": "Classification décimale de Dewey"})), ("classification generator", setat("classification", "generator", "automatique")),
 *[("relatedItem %s given as %s" % p, setat("relatedItem", "type", {p[0]: p[1]})) for p in (("series", "host"), ("host", "series"), ("host", "constituent"), ("constituent", "host"), ("preceding", "succeeding"), ("succeeding", "preceding"), ("original", "otherVersion"), ("otherFormat", "otherVersion"), ("otherVersion", "otherFormat"), ("series", "original"), ("otherFormat", "references"), ("otherVersion", "isReferencedBy"))],
 ("relatedItem otherType untrue", setat("relatedItem", "otherType", {"Issued with": "Supplement", "Supplement": "Issued with"})), ("relatedItem displayLabel untrue", setat("relatedItem", "displayLabel", {"Continues": "Continued by", "Continued by": "Continues"})), ("relatedItem of another record", foreign("relatedItem")), ("ISSN of the series given to the record", lambda r, o: (lambda i: i is not None and (r.append(copy.deepcopy(i)) or True))(first(r, "relatedItem/identifier"))), ("number of two series exchanged", swap("relatedItem", "titleInfo/partNumber")), ("relatedItem xlink:href elsewhere", setat("relatedItem", "{http://www.w3.org/1999/xlink}href", "http://catalogue.bnf.fr/ark:/12148/cb000000000")),
 ("identifier isbn given as ean", setat("identifier", "type", {"isbn": "ean"})), ("identifier ean given as isbn", setat("identifier", "type", "isbn", lambda e: e.get("type") == "ean" and not (e.text or "").startswith("97"))), ("identifier issn given as issn-l", setat("identifier", "type", {"issn": "issn-l"})), ("identifier isbn given as invalid", setat("identifier", "invalid", "yes", lambda e: e.get("type") == "isbn" and e.get("invalid") is None)), ("identifier invalid given as valid", setat("identifier", "invalid", None)), ("identifier issue number given as matrix number", setat("identifier", "type", {"issue number": "matrix number", "matrix number": "issue number"})), ("identifier plate given as music publisher", setat("identifier", "type", {"music plate": "music publisher"})), ("identifier displayLabel untrue", setat("identifier", "displayLabel", {"br.": "rel.", "rel.": "br."})), ("identifier without a type given as doi", setat("identifier", "type", "doi", lambda e: e.get("type") is None and "FRBNF" in (e.text or ""))), ("identifier of another record", foreign("identifier", lambda e: e.get("type") == "isbn")),
 ("location of another record", foreign("location")), ("url usage=primary display", setat("location/url", "usage", "primary display")), ("url access=preview", setat("location/url", "access", "preview")), ("url note", setat("location/url", "note", "accès réservé")), ("url dateLastAccessed", setat("location/url", "dateLastAccessed", "2001-01-01")), ("url elsewhere", settext("location/url", lambda v: v[:-2] + ("1x" if v[-2:] != "1x" else "2x"))), ("physicalLocation type=discovery", setat("location/physicalLocation", "type", "discovery")), ("physicalLocation authority", setat("location/physicalLocation", "authority", "oclcorg")), ("accessCondition given as use and reproduction", setat("accessCondition", "type", {"restriction on access": "use and reproduction"})), ("accessCondition that the source does not state", under(".", "<accessCondition type=\"use and reproduction\">Domaine public</accessCondition>")),
 ("recordIdentifier source", setat("recordInfo/recordIdentifier", "source", "DLC")), ("recordContentSource", under("recordInfo", "<recordContentSource>DLC</recordContentSource>")), ("recordCreationDate", under("recordInfo", "<recordCreationDate encoding=\"marc\">870101</recordCreationDate>")), ("languageOfCataloging", under("recordInfo", "<languageOfCataloging><languageTerm type=\"code\" authority=\"iso639-2b\">eng</languageTerm></languageOfCataloging>")), ("descriptionStandard", under("recordInfo", "<descriptionStandard>rda</descriptionStandard>")), ("recordOrigin", under("recordInfo", "<recordOrigin>Saisi à la main</recordOrigin>")), ("version that is not the schema's", setat(".", "version", "3.4")), ("ID that is not unique", lambda r, o: (r.set("ID", "x1"), X(r, "titleInfo")[0].set("ID", "x1"), True)[-1]),
 ("part detail of another number", under(".", "<part><detail type=\"volume\"><number>99</number></detail></part>")), ("first two titles in the other order", reverse("titleInfo")), ("first two names in the other order", reverse("name")), ("first two notes in the other order", reverse("note")), ("first two identifiers in the other order", reverse("identifier")), ("one value written twice", lambda r, o: r.append(copy.deepcopy(first(r, "titleInfo"))) or True), ("a raw code as a word", under(".", "<genre>11702</genre>"))],
"marc21": [
 ("245 ind1 0 with a main entry", ind("245", 1, "0", "1.")), ("245 ind1 1 without one", ind("245", 1, "1", "0.")), ("245 ind2 4, no article", ind("245", 2, "4", ".0")), ("245 $b given as $p", recode("245", "b", "p")), ("245 $p given as $n", recode("245", "p", "n")), ("245 $c given as $b", recode("245", "c", "b")), ("245 $h of another medium", sub("245", "h", lambda v: "[Enregistrement sonore]" if "sonore" not in v else "[Texte imprimé]")), ("245 $a $b in the other order", order("245", "a", "b")), ("245 $f a year", lambda r, o: F("245")(r)[0].append(etree.fromstring('<subfield xmlns="%s" code="f">1999</subfield>' % S[1:-1])) or True),
 *[("246 ind2 %s" % v, ind("246", 2, v, "..", None)) for v in "1378"], ("246 ind1 0, no added entry", ind("246", 1, "0")), ("246 ind1 2", ind("246", 1, "2")), ("246 $i untrue", sub("246", "i", lambda v: "Titre de dos :" if "dos" not in v else "Titre de couverture :")), ("246 of another record", another("246")), ("246 given as 740", retag("246", "740", "0 ")),
 ("240 ind1 0, not printed", ind("240", 1, "0")), ("240 ind2 4", ind("240", 2, "4")), ("240 given as 130", retag("240", "130", "0 ")), ("240 $l given as $k", recode("240", "l", "k")), ("240 $n given as $p", recode("240", "n", "p")), ("240 $f given as $s", recode("240", "f", "s")), ("222 given as 210", retag("222", "210", "0 ")), ("210 ind2 0, no list", ind("210", 2, "0")), ("247 ind2 1", ind("247", 2, "1")), ("243 given as 240", retag("243", "240", "10")), ("730 ind2 2, analytical", ind("730", 2, "2")), ("730 $i untrue", lambda r, o: bool(F("730")(r)) and (F("730")(r)[0].insert(0, etree.fromstring('<subfield xmlns="%s" code="i">Parodie de :</subfield>' % S[1:-1])) or True)),
 ("100 given as 700", retag("100", "700", "1 ")), ("700 given as 100", lambda r, o: not F("1..")(r) and retag("700", "100")(r, o)), ("100 ind1 0 of a surname", ind("100", 1, "0", "1.")), ("100 ind1 1 of a forename", ind("100", 1, "1", "0.")), ("100 ind1 3, a family", ind("100", 1, "3", "1.")), ("700 ind2 2, analytical", ind("700", 2, "2")), ("700 given as 710", retag("700", "710", "2 ")), ("710 given as 700", retag("710", "700", "1 ")), ("710 given as 711", retag("710", "711", "2 ")), ("110 ind1 1 of a body by its name", ind("110", 1, "1", "2.")), ("710 ind1 2 of a jurisdiction", ind("710", 1, "2", "1.")), ("700 $c given as $q", recode("700", "c", "q")), ("700 $d given as $c", recode("700", "d", "c")), ("700 $d given as $f", recode("700", "d", "f")), ("710 $b given as $c", recode("710", "b", "c")), ("700 $d of two agents exchanged", swapped("700", "d")), ("700 $0 of two agents exchanged", swapped("700", "0")), ("700 $4 of two agents exchanged", swapped("700", "4")), ("700 $e untrue", sub("700", "e", lambda v: "Relieur")), ("700 $4 another function", sub("700", "4", lambda v: "ill" if v != "ill" else "trl")), ("700 $0 of another list", sub("700", "0", lambda v: v.replace("(FrPBN)", "(DLC)") if "FrPBN" in v else None)), ("700 $1 another ISNI", sub("700", "1", lambda v: v[:-4] + "0000")), ("700 of another record", another("700")), ("700 $5 of another library", sub("700", "5", lambda v: "DLC")), ("700 $i untrue", lambda r, o: bool(F("700")(r)) and (F("700")(r)[0].insert(0, etree.fromstring('<subfield xmlns="%s" code="i">Parodie de (expression) :</subfield>' % S[1:-1])) or True)), ("700 $t a title", lambda r, o: bool(F("700")(r)) and (etree.SubElement(F("700")(r)[0], S + "subfield", code="t").__setattr__("text", "Hamlet") or True)), ("720 ind1 1, a person", ind("720", 1, "1")),
 *[("264 ind2 %s given as %s" % p, ind("264", 2, p[1], "." + p[0])) for p in (("1", "3"), ("1", "2"), ("1", "0"), ("1", "4"), ("2", "1"), ("3", "1"), ("4", "1"), ("0", "1"))], ("264 ind1 3, latest", ind("264", 1, "3", " .")), ("264 ind1 2, intervening", ind("264", 1, "2", " .")), ("260 ind1 3, latest", ind("260", 1, "3", " .")), ("260 $b given as $f", recode("260", "b", "f")), ("260 $a given as $e", recode("260", "a", "e")), ("260 $f given as $b", recode("260", "f", "b")), ("260 $c given as $g", recode("260", "c", "g")), ("260 $b of another record", lambda r, o: bool(F("26[04]", code="b")(o)) and sub("26[04]", "b", lambda v: next(s.text for s in F("26[04]", code="b")(o)[0] if s.get("code") == "b"))(r, o)),
 ("250 given as 254", retag("250", "254")), ("254 given as 250", retag("254", "250")), ("255 $a $b exchanged", recode("255", "b", "a")), ("256 given as 300", retag("256", "500")), ("300 $b given as $e", recode("300", "b", "e")), ("300 $c given as $b", recode("300", "c", "b")), ("300 $e given as $b", recode("300", "e", "b")), ("310 given as 321", retag("310", "321")), ("362 ind1 0 given as 1", ind("362", 1, "1", "0.")), ("362 ind1 1 given as 0", ind("362", 1, "0", "1.")), ("336 untrue", add("336", "  ", a="texte", b="spm", _2="rdacontent")), ("337 untrue", add("337", "  ", b="v", _2="rdamedia")), ("338 untrue", add("338", "  ", b="sd", _2="rdacarrier")), ("306 untrue", add("306", "  ", a="010000")), ("344 untrue", add("344", "  ", a="numérique", _2="rdatr")), ("347 untrue", add("347", "  ", a="fichier audio", _2="rdaft")),
 ("490 ind1 0 with an 830", ind("490", 1, "0", "1.")), ("490 ind1 1 without an 830", ind("490", 1, "1", "0.")), ("490 $v of another number", sub("490", "v", lambda v: re.sub(r"\d", lambda m: str((int(m.group()) + 1) % 10), v, 1))), ("490 $v of two series exchanged", swapped("490", "v")), ("490 $x given as $y", recode("490", "x", "y")), ("830 ind2 4", ind("830", 2, "4")), ("830 given as 800", retag("830", "800", "1 ")), ("830 of another record", another("830")),
 ("500 given as 504", retag("500", "504")), ("500 given as 520", retag("500", "520")), ("500 given as 545", retag("500", "545")), ("500 given as 530", retag("500", "530")), ("500 given as 538", retag("500", "538")), ("500 given as 546", retag("500", "546")), ("500 given as 561", retag("500", "561", "1 ")), ("500 given as 586", retag("500", "586")), ("500 given as 590", retag("500", "590")), ("500 given as 501", retag("500", "501")), ("500 given as 518", retag("500", "518")), ("500 given as 540", retag("500", "540")), ("500 of another record", another("500")), ("505 ind1 0, complete", ind("505", 1, "0")), ("505 ind1 2, partial", ind("505", 1, "2")), ("520 ind1 1, a review", ind("520", 1, "1")), ("520 ind1 3, abstract", ind("520", 1, "3")), ("520 ind1 4, content advice", ind("520", 1, "4")), ("520 $c a source that is not", lambda r, o: bool(F("520")(r)) and sub("520", "c", lambda v: "Electre, 1999")(r, o)), ("521 ind1 0, reading level", ind("521", 1, "0")), ("511 ind1 1, cast", ind("511", 1, "1")), ("502 given as 500", retag("502", "500")), ("538 given as 500", retag("538", "500")), ("506 ind1 0, no restriction", ind("506", 1, "0")), ("506 given as 540", retag("506", "540")), ("588 untrue", add("588", "0 ", a="Notice établie d'après le n° 1, 1999")),
 ("600 ind1 0 of a surname", ind("600", 1, "0", "1.")), ("600 ind1 3, a family", ind("600", 1, "3")), ("600 given as 700", retag("600", "700")), ("600 given as 650", retag("600", "650", " 7")), ("610 ind1 1 of a body by its name", ind("610", 1, "1", "2.")), ("650 given as 651", retag("650", "651", None, " 7")), ("651 given as 650", retag("651", "650")), ("650 given as 655", retag("650", "655", None, " 7")), ("655 given as 650", retag("655", "650", None, " 7")), ("650 ind2 7 given as 0", ind("650", 2, "0", ".7")), ("650 ind2 0 given as 1", ind("650", 2, "1", ".0")), ("650 ind2 0 given as 2", ind("650", 2, "2", ".0")), ("650 ind2 4 given as 0", ind("650", 2, "0", ".4")), ("650 ind1 1, primary", ind("650", 1, "1")), ("650 ind1 2, secondary", ind("650", 1, "2")), ("650 $2 ram given as lcsh", sub("650", "2", lambda v: "fast" if v != "fast" else "ram")), ("650 $x given as $z", recode("650", "x", "z")), ("650 $z given as $x", recode("650", "z", "x")), ("650 $y given as $x", recode("650", "y", "x")), ("650 $x given as $v", recode("650", "x", "v")), ("650 $x $z in the other order", order("650", "x", "z")), ("650 $0 of another record", lambda r, o: (lambda a, b: a is not None and b is not None and a.text != b.text and (setattr(a, "text", b.text) or True))(*(next((s for e in F("650", code="0")(x) for s in e if s.get("code") == "0"), None) for x in (r, o)))), ("650 of another record", another("650")), ("650 $4 relator", lambda r, o: bool(F("650")(r)) and (etree.SubElement(F("650")(r)[0], S + "subfield", code="4").__setattr__("text", "dpc") or True)),
 *[("653 ind2 %s" % v, ind("653", 2, v)) for v in "01256"], ("653 ind1 1, primary", ind("653", 1, "1")), ("630 ind2 0, LCSH", ind("630", 2, "0", ".7")), ("630 given as 730", retag("630", "730", "0 ")), ("648 of another period", add("648", " 7", a="1800-1900", _2="ram")),
 *[("%s given as %s" % p[:2], retag(p[0], p[1], p[2])) for p in (("780", "785", None), ("785", "780", None), ("773", "774", "0 "), ("774", "773", "0 "), ("775", "776", None), ("776", "775", None), ("765", "767", None), ("770", "772", None), ("772", "770", None), ("787", "775", None), ("777", "787", "1 "), ("830", "773", "1 "))], ("780 ind2 0 given as 5", ind("780", 2, "5", ".0")), ("785 ind2 0 given as 7", ind("785", 2, "7", ".0")), ("785 ind2 7 given as 0", ind("785", 2, "0", ".7")), ("773 ind1 0, display a note", ind("773", 1, "0")), ("787 $i untrue", sub("787", "i", lambda v: "Parodie de :")), ("787 ind2 8 without $i", lambda r, o: (lambda e: e is not None and (e.set("ind2", "8") or True))(next(iter(F("787", ". ")(r)), None))), ("773 $g of another number", sub("773", "g", lambda v: re.sub(r"\d", lambda m: str((int(m.group()) + 1) % 10), v, 1) if re.search(r"\d", v) else None)), ("773 $t given as $a", recode("773", "t", "a")), ("773 $w a number that is not", lambda r, o: bool(F("773")(r)) and (etree.SubElement(F("773")(r)[0], S + "subfield", code="w").__setattr__("text", "(FrPBN)99999999") or True)),
 ("020 $a given as $z", recode("020", "a", "z")), ("020 $z given as $a", recode("020", "z", "a")), ("020 $q of another binding", sub("020", "q", lambda v: "rel." if "br" in v else "br.")), ("022 $a given as $l", recode("022", "a", "l")), ("022 $a given as $y", recode("022", "a", "y")), ("022 ind1 1, local interest", ind("022", 1, "1")), ("022 $2 a centre that is not", lambda r, o: bool(F("022")(r)) and (etree.SubElement(F("022")(r)[0], S + "subfield", code="2").__setattr__("text", "1") or True)), ("024 ind1 3 given as 2, ISMN", ind("024", 1, "2", "3.")), ("024 $2 doi for an ark", sub("024", "2", lambda v: "doi" if v == "ark" else None)), ("028 ind1 0 given as 1", ind("028", 1, "1", "0.")), ("028 ind1 2 given as 3", ind("028", 1, "3", "2.")), ("028 ind2 1, note and entry", ind("028", 2, "1")), ("028 $b of another label", sub("028", "b", lambda v: "Decca" if v != "Decca" else "EMI")), ("034 ind1 3, a range", ind("034", 1, "3", "1.")), ("034 ind2 0, outer ring", ind("034", 2, "0")), ("034 $b ten times larger", sub("034", "b", lambda v: v[:-1] if v.endswith("0") else None)), ("034 $d $e exchanged", lambda r, o: (lambda e: e is not None and (lambda x, y: x.text != y.text and (x.set("code", "e"), y.set("code", "d"), True)[-1])(*(next(s for s in e if s.get("code") == c) for c in "de")))(next(iter(F("034", code="d")(r)), None))),
 ("040 $b eng", sub("040", "b", lambda v: "eng")), ("040 $a DLC", sub("040", "a", lambda v: "DLC")), ("040 $e rda", sub("040", "e", lambda v: "rda")), ("040 $e of a record that states no rule", lambda r, o: not F("040", code="e")(r) and (etree.SubElement(F("040")(r)[0], S + "subfield", code="e").__setattr__("text", "rda") or True)), ("041 ind1 1 of no translation", ind("041", 1, "1", "0.")), ("041 ind1 0 of a translation", ind("041", 1, "0", "1.")), ("041 $a another language", sub("041", "a", lang)), ("041 $h given as $k", recode("041", "h", "k")), ("041 $a given as $h", recode("041", "a", "h")), ("041 $j given as $b", recode("041", "j", "b")), ("041 $j given as $p", recode("041", "j", "p")), ("041 $g given as $f", recode("041", "g", "f")), ("041 $2 iso639-3, ind2 7", lambda r, o: bool(F("041")(r)) and (F("041")(r)[0].set("ind2", "7"), etree.SubElement(F("041")(r)[0], S + "subfield", code="2").__setattr__("text", "iso639-3"), True)[-1]), ("043 untrue", add("043", "  ", a="n-us---")), ("044 another country", sub("044", "a", lambda v: "xxk" if v != "xxk" else "fr")), ("045 untrue", add("045", "  ", a="v8v8")), ("046 untrue", add("046", "  ", a="s", c="1999")), ("048 $b given as $a", recode("048", "b", "a")), ("050 untrue", add("050", " 4", a="PQ2607")), ("080 given as 082", retag("080", "082", "04")), ("082 ind1 1, abridged", ind("082", 1, "1")), ("082 ind2 0, assigned by LC", ind("082", 2, "0")), ("082 $2 another edition", sub("082", "2", lambda v: "21" if v != "21" else "22")), ("082 of another record", another("082")),
 *[("LDR/06 %s given as %s" % p, pos("LDR", 6, {p[0]: p[1]})) for p in (("a", "t"), ("a", "c"), ("j", "i"), ("g", "k"), ("k", "r"), ("c", "d"), ("e", "f"), ("t", "a"), ("r", "k"), ("m", "a"))], *[("LDR/07 %s given as %s" % p, pos("LDR", 7, {p[0]: p[1]})) for p in (("m", "s"), ("s", "m"), ("m", "a"), ("a", "m"), ("m", "c"))], ("LDR/05 d, deleted", pos("LDR", 5, {"n": "d", "c": "d"})), ("LDR/05 p, prepublication", pos("LDR", 5, {"n": "p", "c": "p"})), ("LDR/08 a, archival", pos("LDR", 8, "a")), ("LDR/09 blank, MARC-8", pos("LDR", 9, " ")), ("LDR/17 8, prepublication", pos("LDR", 17, "8")), ("LDR/17 blank, full", pos("LDR", 17, " ")), ("LDR/18 i, ISBD", pos("LDR", 18, "i")), ("LDR/18 a, AACR2", pos("LDR", 18, "a")), ("LDR/19 a, set", pos("LDR", 19, "a")), ("LDR/20-23 not 4500", pos("LDR", 20, "0000")),
 ("008/00-05 another day of entry", pos("008", 0, "991231")), *[("008/06 %s given as %s" % p, pos("008", 6, {p[0]: p[1]})) for p in (("s", "m"), ("m", "s"), ("s", "r"), ("s", "q"), ("s", "t"), ("r", "s"), ("c", "d"), ("d", "c"), ("q", "s"), ("n", "s"), ("s", "e"))], ("008/07-10 a year later", lambda r, o: (lambda e: re.match(r"\d{4}", e.text[7:11]) and (setattr(e, "text", e.text[:7] + "%04d" % (int(e.text[7:11]) + 1) + e.text[11:]) or True) or False)(next(x for x in r.findall(S + "controlfield") if x.get("tag") == "008"))), ("008/11-14 a second date", pos("008", 11, "1999", lambda v: v[11:15].strip() in ("", "||||"))), ("008/15-17 another country", pos("008", 15, {"fr ": "xxk", "xxk": "fr ", "gw ": "au "})), ("008/35-37 another language", pos("008", 35, {"fre": "eng", "eng": "fre"})), ("008/38 o, romanized", pos("008", 38, "o")), ("008/39 blank, national agency", pos("008", 39, " ")), ("008/39 d, other", pos("008", 39, "d")),
 *[("008/%d %s (%s) of a book" % (i, v, w), pos("008", i, v, lambda t: t[i:i + 1] in "| ")) for i, v, w in ((18, "a", "illustrations"), (22, "j", "juvenile"), (23, "o", "online"), (23, "d", "large print"), (24, "b", "bibliographies"), (28, "f", "federal government"), (29, "1", "conference"), (30, "1", "festschrift"), (31, "1", "index"), (33, "1", "fiction"), (34, "a", "autobiography"))],
 ("006 untrue", lambda r, o: (next(x for x in r.findall(S + "controlfield") if x.get("tag") == "008").addprevious(etree.fromstring('<controlfield xmlns="%s" tag="006">m        c        </controlfield>' % S[1:-1])) or True)), ("007 untrue", lambda r, o: (next(x for x in r.findall(S + "controlfield") if x.get("tag") == "008").addprevious(etree.fromstring('<controlfield xmlns="%s" tag="007">sd fsngnnmmned</controlfield>' % S[1:-1])) or True)),
 ("856 $u elsewhere", sub("856", "u", lambda v: v[:-2] + ("1x" if v[-2:] != "1x" else "2x"))), ("856 ind2 0, the resource itself", ind("856", 2, "0")), ("856 ind2 1 given as 2, related", ind("856", 2, "2")), ("856 ind1 1, FTP", ind("856", 1, "1")), ("856 $3 untrue", lambda r, o: bool(F("856")(r)) and (F("856")(r)[0].insert(0, etree.fromstring('<subfield xmlns="%s" code="3">Table des matières</subfield>' % S[1:-1])) or True)), ("856 of another record", another("856")), ("880 $6 of a field that is not there", sub("880", "6", lambda v: re.sub(r"^\d{3}", "260", v))), ("880 $6 of another script", sub("880", "6", lambda v: re.sub(r"/.*", "", v) + "/(2/r")), ("880 of another record", another("880")), ("003 DLC", lambda r, o: (setattr(next(x for x in r.findall(S + "controlfield") if x.get("tag") == "003"), "text", "DLC") or True)), ("042 pcc", add("042", "  ", a="pcc")), ("035 of another record", add("035", "  ", a="(OCoLC)123456789")), ("852 untrue", add("852", "  ", a="DLC")), ("561 untrue", add("561", "1 ", a="Don de l'auteur, 1950")), ("583 untrue", add("583", "1 ", a="restauré")), ("first two 700 in the other order", lambda r, o: reverse(S + "datafield[@tag='700']")(r, o)), ("first two 500 in the other order", lambda r, o: reverse(S + "datafield[@tag='500']")(r, o)), ("first two 650 in the other order", lambda r, o: reverse(S + "datafield[@tag='650']")(r, o)), ("one field written twice", lambda r, o: (lambda e: e.addnext(copy.deepcopy(e)) or True)(next(iter(F("500")(r)), F("245")(r)[0]))), ("a raw code as a word", add("655", " 4", a="11702"))],
}

# ------------------------------------------------------------ Linked Art: f(resource, another resource) -> True
def nodes(x, k=None):
    """(key, node) of every object in the document."""
    if isinstance(x, dict):
        if k: yield k, x
        for q, v in x.items(): yield from nodes(v, q)
    elif isinstance(x, list):
        for y in x: yield from nodes(y, k)
def la(key, fn, ok=lambda e: True):
    def f(d, o):
        for k, e in nodes(d):
            if k == key and ok(e) and fn(e): return True
        return False
    return f
def put(k, new):
    def f(e):
        v = new.get(e.get(k)) if isinstance(new, dict) and not {"type", "id"} & set(new) else new
        if v is None or e.get(k) == v: return False
        e[k] = v; return True
    return f
def typed(new, code=None):
    """Another label (and AAT number) for the type of a node."""
    def f(e):
        c = (e.get("classified_as") or [None])[0]
        if c is None or c.get("_label") == new: return False
        c["_label"] = new; c["id"] = "http://vocab.getty.edu/aat/" + code if code else c["id"]; return True
    return f
is_ = lambda *ls: lambda e: any(c.get("_label") in ls for c in e.get("classified_as", []))
def given(key, k=None):
    """A node of another record, in the same place."""
    def f(d, o):
        xs = o.get(key) or []; xs = [xs] if isinstance(xs, dict) else xs; mine = json.dumps(d.get(key), ensure_ascii=False)
        x = next((x for x in xs if (x.get("content") or x.get("_label") or json.dumps(x, ensure_ascii=False)) not in mine and (k is None or k(x))), None)
        if x is None or isinstance(o.get(key), dict): return False
        d.setdefault(key, []).append(copy.deepcopy(x)); return True
    return f
def moved(a, b, to=lambda x: x, ok=lambda x: True):
    def f(d, o):
        x = next((x for x in d.get(a) or [] if isinstance(x, dict) and ok(x)), None)
        if x is None: return False
        d[a].remove(x); d.setdefault(b, []).append(to(x)); return True
    return f
ST, N_ = "referred_to_by", "identified_by"
FAULTS["linked-art"] = [
 *[("type of the resource given as " + t, lambda d, o, t=t: d["type"] != t and (d.__setitem__("type", t) or True)) for t in ("LinguisticObject", "VisualItem", "HumanMadeObject", "PropositionalObject", "DigitalObject", "Set", "Activity")],
 ("_label of another record", lambda d, o: d["_label"] != o["_label"] and (d.__setitem__("_label", o["_label"]) or True)), ("@context of another version", lambda d, o: d.__setitem__("@context", "https://linked.art/ns/v0/linked-art.json") or True), ("id of another record", lambda d, o: d.__setitem__("id", o["id"]) or True),
 ("Primary Name on a second name", lambda d, o: (lambda ns: len(ns) > 1 and (ns[1].__setitem__("classified_as", [{"id": "http://vocab.getty.edu/aat/300404670", "type": "Type", "_label": "Primary Name"}]) or True))([n for n in d[N_] if n["type"] == "Name"])), ("Primary Name label untrue: Former title", la(N_, typed("Former title", None), is_("Primary Name"))), ("name label Variant title given as Key title", la(N_, typed("Key title"), is_("Variant title"))), ("name label Key title given as Former title", la(N_, typed("Former title"), is_("Key title"))), ("name of another record", given(N_, lambda x: x["type"] == "Name")), ("name in a language that is not its own", la(N_, lambda e: e.__setitem__("language", [{"id": "http://vocab.getty.edu/aat/300388277", "type": "Language", "_label": "English"}]) or True, lambda e: e["type"] == "Name")),
 ("ISBN given as ISSN", la(N_, typed("ISSN", "300417430"), is_("ISBN"))), ("record number given as ISBN", la(N_, typed("ISBN", "300417443"), is_("System-Assigned Number"))), ("identifier of another record", given(N_, is_("ISBN"))), ("identifier label untrue: EAN given as ISMN", la(N_, typed("ISMN"), is_("EAN", "ean"))), ("identifier given as a name", la(N_, put("type", {"Identifier": "Name"}), is_("ISBN"))),
 *[("statement %s given as %s" % p[:2], la(ST, typed(p[1], p[2]), is_(p[0]))) for p in (("Publication Statement", "Production Statement", "300435436"), ("Publication Statement", "Edition Statement", "300435435"), ("Publication Statement", "Manufacture Statement", None), ("Physical Statement", "Description", "300435416"), ("Description", "Abstract", None), ("Description", "Provenance Statement", "300435438"), ("Description", "Acquisition Statement", "300435439"), ("Statement of Responsibility", "Publication Statement", None), ("Edition Statement", "Publication Statement", None), ("Provenance Statement", "Acquisition Statement", "300435439"), ("Series Statement", "Edition Statement", "300435435"), ("Copyright Statement", "Publication Statement", None), ("Language Statement", "Description", "300435416"), ("Description", "Physical Statement", "300435452"), ("Life Dates Statement", "Description", "300435416"), ("Uniform Title", "Work performed", None))],
 ("statement of another record", given(ST, is_("Description"))), ("statement in a language that is not its own", la(ST, lambda e: e.__setitem__("language", [{"id": "http://vocab.getty.edu/aat/300388277", "type": "Language", "_label": "English"}]) or True)), ("statement with an HTML format", la(ST, lambda e: e.__setitem__("format", "text/html") or True)), ("life dates of another agent", given(ST, is_("Life Dates Statement"))), ("first two statements in the other order", lambda d, o: len(d.get(ST, [])) > 1 and (d[ST].__setitem__(slice(0, 2), d[ST][1::-1]) or True)),
 ("creator in created_by of another record", lambda d, o: bool((o.get("created_by") or {}).get("carried_out_by")) and bool(d.get("created_by")) and (d["created_by"].setdefault("carried_out_by", []).append(copy.deepcopy(o["created_by"]["carried_out_by"][0])) or True)), ("contributor given as the creator", lambda d, o: (lambda c: bool(c.get("part")) and (c.setdefault("carried_out_by", []).extend(c["part"].pop(0)["carried_out_by"]) or True))(d.get("created_by") or {})), ("creator given as a contributor without a function", lambda d, o: (lambda c: bool(c.get("carried_out_by")) and (c.setdefault("part", []).append({"type": "Creation", "carried_out_by": [c["carried_out_by"].pop(0)]}) or True))(d.get("created_by") or {})), ("function of a contributor untrue", la("part", typed("Relieur"))), ("functions of two contributors exchanged", lambda d, o: (lambda ps: next(((a.__setitem__("classified_as", b["classified_as"]), b.__setitem__("classified_as", x), True)[-1] for a in ps for b in ps for x in [a.get("classified_as")] if x and b.get("classified_as") and x[0]["_label"] != b["classified_as"][0]["_label"]), False))((d.get("created_by") or {}).get("part", []))), ("created_by dated as the publication", lambda d, o: bool(d.get("created_by")) and (d["created_by"].__setitem__("timespan", {"type": "TimeSpan", "identified_by": [{"type": "Name", "content": "1999"}]}) or True)), ("created_by in the place of publication", lambda d, o: bool(d.get("created_by") and any(u.get("took_place_at") for u in d.get("used_for", []))) and (d["created_by"].__setitem__("took_place_at", copy.deepcopy(next(u for u in d["used_for"] if u.get("took_place_at"))["took_place_at"])) or True)), ("created_by technique", lambda d, o: bool(d.get("created_by")) and (d["created_by"].__setitem__("technique", [{"id": "http://vocab.getty.edu/aat/300053241", "type": "Type", "_label": "Gravure"}]) or True)),
 ("Person given as Group", la("carried_out_by", put("type", {"Person": "Group"}))), ("Group given as Person", la("carried_out_by", put("type", {"Group": "Person"}))), ("id of an agent of another record, its own name", lambda d, o: (lambda a, b: bool(a and b and a["id"] != b["id"]) and (a.__setitem__("id", b["id"]) or True))(*(next((e for k, e in nodes(x) if k == "carried_out_by" and "isni" in e.get("id", "")), None) for x in (d, o)))), ("identifier of an agent of another record", la("carried_out_by", lambda e: e.__setitem__(N_, [{"type": "Identifier", "content": "99999999"}]) or True)),
 *[("activity %s given as %s" % p[:2], la("used_for", typed(p[1], p[2]), is_(p[0]))) for p in (("Publishing", "Production", "300054713"), ("Publishing", "Distributing", "300137595"), ("Production", "Publishing", "300054686"), ("Distributing", "Publishing", "300054686"), ("Publishing", "Curating", None))], ("activity of another record", given("used_for", lambda x: x.get("timespan") or x.get("carried_out_by") or x.get(ST))), ("places of two activities exchanged", lambda d, o: (lambda us: len(us) > 1 and us[0]["took_place_at"] != us[1]["took_place_at"] and (us[0].__setitem__("took_place_at", (us[1]["took_place_at"], us[1].__setitem__("took_place_at", us[0]["took_place_at"]))[0]) or True))([u for u in d.get("used_for", []) if u.get("took_place_at") and (u.get(ST) or u.get("carried_out_by"))])), ("activity timespan a year later", la("used_for", lambda e: bool(e.get("timespan")) and (lambda n: year(n["content"]) and (n.__setitem__("content", year(n["content"])) or True))(e["timespan"][N_][0] if isinstance(e["timespan"], dict) else e["timespan"][0][N_][0]))), ("activity begin_of_the_begin untrue", la("used_for", lambda e: isinstance(e.get("timespan"), dict) and (e["timespan"].update(begin_of_the_begin="1599-01-01T00:00:00Z", end_of_the_end="1599-12-31T00:00:00Z") or True))), ("activity with a technique", la("used_for", lambda e: e.__setitem__("technique", [{"id": "http://vocab.getty.edu/aat/300053241", "type": "Type", "_label": "Gravure"}]) or True)), ("country given as the place of publication in words", la("took_place_at", put("_label", {"FR": "Paris", "GB": "London", "DE": "Berlin"}))), ("place given as another type", la("took_place_at", put("type", "Group"))), ("used_for given as produced_by", lambda d, o: bool(d.get("used_for")) and d["type"] != "HumanMadeObject" and not d.get("produced_by") and (d.__setitem__("produced_by", {"type": "Production", **{k: v for k, v in d["used_for"].pop(0).items() if k in ("timespan", "took_place_at")}}) or True)), ("produced_by given as used_for Publishing", lambda d, o: bool(d.get("produced_by")) and (d.setdefault("used_for", []).append({**d.pop("produced_by"), "type": "Activity", "classified_as": [{"id": "http://vocab.getty.edu/aat/300054686", "type": "Type", "_label": "Publishing"}]}) or True)), ("produced_by a year later", la("produced_by", lambda e: bool(e.get("timespan")) and (lambda n: year(n["content"]) and (n.__setitem__("content", year(n["content"])) or True))(e["timespan"][N_][0]))),
 ("activity of a distributor in words, as Publishing", la("used_for", typed("Publishing", "300054686"), lambda e: is_("Distributing")(e) and e.get(ST))),
 *[("about %s given as %s" % p, la("about", put("type", {p[0]: p[1]}))) for p in (("Type", "Place"), ("Type", "Person"), ("Place", "Type"), ("Person", "Group"), ("Group", "Person"), ("Person", "Type"))], ("about of another record", given("about")), ("about given as classified_as", moved("about", "classified_as", ok=lambda x: x["type"] == "Type")), ("classified_as given as about", moved("classified_as", "about")), ("about given as represents", moved("about", "represents")), ("about id of another concept, its own name", lambda d, o: bool(d.get("about") and o.get("about")) and d["about"][0]["id"] != o["about"][0]["id"] and (d["about"][0].__setitem__("id", o["about"][0]["id"]) or True)), ("classified_as of another record", given("classified_as")), ("classified_as AAT number of another term", la("classified_as", lambda e: "aat" in e["id"] and (e.__setitem__("id", "http://vocab.getty.edu/aat/300028051") or True))), ("metatype of a type untrue", la("classified_as", lambda e: bool(e.get("classified_as")) and e["classified_as"][0]["_label"] != "Brief Text" and (e.__setitem__("classified_as", [{"id": "http://vocab.getty.edu/aat/300055768", "type": "Type", "_label": "Culture"}]) or True))),
 ("language of another tongue", lambda d, o: bool(d.get("language")) and d["language"][0]["_label"] != "zul" and (d["language"][0].update(id="http://id.loc.gov/vocabulary/iso639-2/zul", _label="zul") or True)), ("language id untrue, its own label", lambda d, o: bool(d.get("language")) and (d["language"][0].update(id="http://id.loc.gov/vocabulary/iso639-2/zul") or True)),
 ("conceptually_part_of of another record", given("conceptually_part_of")), ("conceptually_part_of given as part_of", moved("conceptually_part_of", "part_of")), ("assigned_property untrue", la("attributed_by", put("assigned_property", {"about": "conceptually_part_of", "conceptually_part_of": "about"}))), ("assigned_property another relationship of the context", la("attributed_by", put("assigned_property", "current_owner"))), ("_label of an assignment untrue", la("attributed_by", put("_label", "Relieur"), lambda e: e.get("assigned") and e["assigned"][0]["type"] in ("Person", "Group"))), ("assignment of another record", given("attributed_by")),
 ("current_owner", lambda d, o: d.__setitem__("current_owner", [{"id": "urn:x:bnf", "type": "Group", "_label": "British Library"}]) or True), ("subject_to, a right that is not", lambda d, o: d.__setitem__("subject_to", [{"type": "Right", "_label": "Domaine public"}]) or True), ("member_of", lambda d, o: d.__setitem__("member_of", [{"id": "urn:x:s", "type": "Set", "_label": "Trésors"}]) or True), ("dimension untrue", lambda d, o: d.__setitem__("dimension", [{"type": "Dimension", "value": 999, "unit": {"id": "http://vocab.getty.edu/aat/300379098", "type": "MeasurementUnit", "_label": "centimeters"}}]) or True), ("made_of untrue", lambda d, o: d.__setitem__("made_of", [{"id": "http://vocab.getty.edu/aat/300011914", "type": "Material", "_label": "or"}]) or True), ("access_point elsewhere", la("access_point", lambda e: e.__setitem__("id", "https://gallica.bnf.fr/ark:/12148/xxxx") or True)), ("access_point given as digitally_available_via of the work", moved("subject_of", "digitally_shown_by")), ("equivalent of another record", lambda d, o: d.__setitem__("equivalent", [{"id": "http://catalogue.bnf.fr/ark:/12148/cb000000000", "type": d["type"]}]) or True),
 ("one value written twice", lambda d, o: d[ST].append(copy.deepcopy(d[ST][0])) or True if d.get(ST) else False), ("a raw code as a word", lambda d, o: d.setdefault("classified_as", []).append({"id": "urn:x:t", "type": "Type", "_label": "11702"}) or True)]

# ------------------------------------------------------------ RDF: f(graph, the record's node, that of another) -> (triples less, triples more) or None
C, L_ = T.CRM, T.LRM
def prop(q): return next((p for p in PROPS if p.endswith("/" + q) or p.endswith("#" + q)), (L_ if q[0] == "R" and q[:2] != "RD" else C) + q)
PROPS = set()
def lits(g, n, p): return [(n, prop(p), o) for o in g.out(n, p)]
def turned(path, p, q):
    """A link of the record by another property."""
    def f(g, m, o):
        for n in walk(g, m, path):
            for x in g.out(n, p): return [(n, prop(p), x)], [(n, prop(q), x)]
    return f
def walk(g, m, path):
    """The nodes at the end of a path from the record: "R4 <R17 P9": < for a property read backwards."""
    ns = [m]
    for step in path.split():
        back = step[0] == "<"; k = step.lstrip("<"); nx = []
        for n in ns:
            for p, xs in (g.r if back else g.o).get(n, {}).items():
                if p.split("_")[0] == k: nx += [x for x in xs if x not in nx]
        ns = nx
    return ns
def reclass(path, a, b, ns=None):
    """The class of a node, a for b (each a name of CIDOC CRM or LRMoo)."""
    iri = lambda c: "<%s%s>" % (L_ if c[0] == "F" else C, c)
    def f(g, m, o):
        for n in walk(g, m, path):
            if a in g.ty[n]: return [(n, T.RDF_TYPE, iri(a))], [(n, T.RDF_TYPE, iri(b))]
    return f
def relink(path, p, other):
    """The record's link, to the node of the same place in another record (add)."""
    def f(g, m, o):
        here = walk(g, m, path); mine = {tuple(g.names(x)) + tuple(g.ids(x)) for n in here for x in g.out(n, p)}
        for n in here[:1]:
            for x in walk(g, o, other):
                if tuple(g.names(x)) + tuple(g.ids(x)) not in mine: return [], [(n, prop(p), x)]
    return f
def reliteral(path, p, fn):
    def f(g, m, o):
        for n in walk(g, m, path):
            for x in g.out(n, p):
                v = fn(rdf.lit(x) or "")
                if v and v != rdf.lit(x): return [(n, prop(p), x)], [(n, prop(p), json.dumps(v, ensure_ascii=False))]
    return f
def newtype(path, label, code=None, ok=lambda ls: True):
    """Another type for a node: what it is said to be."""
    def f(g, m, o):
        for n in walk(g, m, path):
            ts = g.out(n, "P2_has_type"); ls = [v for t in ts for v in g.names(t)]
            if ok(ls) and label not in ls: return [(n, prop("P2_has_type"), t) for t in ts], [(n, prop("P2_has_type"), "<urn:x:t>"), *named("<urn:x:t>", "E55_Type", label, code)]
    return f
def named(n, cls, label, code=None):
    a = n[:-1] + ":a>"; b = n[:-1] + ":b>"; out = [(n, T.RDF_TYPE, "<%s%s>" % (C, cls)), (n, prop("P1_is_identified_by"), a), (a, T.RDF_TYPE, "<%sE41_Appellation>" % C), (a, prop("P190_has_symbolic_content"), json.dumps(label, ensure_ascii=False))]
    return out + ([(n, prop("P1_is_identified_by"), b), (b, T.RDF_TYPE, "<%sE42_Identifier>" % C), (b, prop("P190_has_symbolic_content"), json.dumps(code))] if code else [])
def fresh(path, p, cls, label, code=None):
    def f(g, m, o):
        for n in walk(g, m, path)[:1]: return [], [(n, prop(p), "<urn:x:n>"), *named("<urn:x:n>", cls, label, code)]
    return f
def exchange(path, p):
    """The objects of one property, exchanged between two nodes."""
    def f(g, m, o):
        ns = [(n, g.out(n, p)) for n in walk(g, m, path) if g.out(n, p)]
        for a, xs in ns:
            for b, ys in ns:
                if set(xs) != set(ys) and a < b: return [(a, prop(p), x) for x in xs] + [(b, prop(p), y) for y in ys], [(a, prop(p), y) for y in ys] + [(b, prop(p), x) for x in xs]
    return f
def tagged(path, p, tag):
    def f(g, m, o):
        for n in walk(g, m, path):
            for x in g.out(n, p): return [(n, prop(p), x)], [(n, prop(p), x + tag)]
    return f
EV, TXT = "<R24", "R4 <R17"
FAULTS["ntriples"] = [
 *[("event %s given as %s" % (a, b), lambda g, m, o, x=x, a=a, b=b, p=p, q=q: next((([(n, T.RDF_TYPE, "<%s%s>" % (L_ if a[0] == "F" else C, a)), (n, prop(p), m)], [(n, T.RDF_TYPE, "<%s%s>" % (L_ if b[0] == "F" else C, b)), (n, prop(q), m)]) for n in walk(g, m, x)), None)) for x, a, b, p, q in (("<R24", "F30_Manifestation_Creation", "F32_Item_Production_Event", "R24_created", "R27_materialized"), ("<R27", "F32_Item_Production_Event", "F30_Manifestation_Creation", "R27_materialized", "R24_created"), ("<P16", "E7_Activity", "F30_Manifestation_Creation", "P16_used_specific_object", "R24_created"), ("<R24", "F30_Manifestation_Creation", "E7_Activity", "R24_created", "P16_used_specific_object"))],
 ("distribution without its type", lambda g, m, o: next((([(n, prop("P2_has_type"), t) for t in g.out(n, "P2_has_type")], []) for n in walk(g, m, "<P16") if g.out(n, "P2_has_type")), None)), ("type of the distribution untrue: Exhibition", newtype("<P16", "Exhibition")), ("type on the publication untrue: Production", lambda g, m, o: fresh("<R24", "P2_has_type", "E55_Type", "Imprimeur")(g, m, o)),
 ("F3 given as E22", reclass("", "F3_Manifestation", "E22_Human-Made_Object")), ("F2 given as E36 as well", lambda g, m, o: next((([], [(n, T.RDF_TYPE, "<%sE36_Visual_Item>" % C)]) for n in walk(g, m, "R4")), None)), ("E21 given as E74", reclass(TXT + " P14", "E21_Person", "E74_Group")), ("E74 given as E21", reclass(TXT + " P14", "E74_Group", "E21_Person")), ("E21 given as E74, a contributor", reclass(TXT + " P9 P14", "E21_Person", "E74_Group")), ("E53 of the publication given as E74", reclass("<R24 P7", "E53_Place", "E74_Group")), ("E39 publisher given as E21", reclass("<R24 P14", "E39_Actor", "E21_Person")), ("subject E55 given as E53", reclass("R4 P129", "E55_Type", "E53_Place")), ("subject E53 given as E55", reclass("R4 P129", "E53_Place", "E55_Type")), ("subject E55 given as E21", reclass("R4 P129", "E55_Type", "E21_Person")), ("subject E4 given as E55", reclass("R4 P129 P94i P15", "E4_Period", "E55_Type")), ("subject element E55 given as E53", reclass("R4 P129 P94i P15", "E55_Type", "E53_Place")), ("E41 name given as E42", reclass("P1", "E41_Appellation", "E42_Identifier")), ("E42 given as E41", reclass("P1", "E42_Identifier", "E41_Appellation")), ("E41 given as E35", reclass("P1", "E41_Appellation", "E35_Title")),
 ("P7 given as P14", turned("<R24", "P7_took_place_at", "P14_carried_out_by")), ("P14 given as P11", turned("<R24", "P14_carried_out_by", "P11_had_participant")), ("P14 of the publication given as P7", turned("<R24", "P14_carried_out_by", "P7_took_place_at")), ("P129 given as P2", turned("R4", "P129_is_about", "P2_has_type")), ("P129 given as P67", turned("R4", "P129_is_about", "P67_refers_to")), ("P129 on F3", lambda g, m, o: next((([(x, prop("P129_is_about"), y)], [(m, prop("P129_is_about"), y)]) for x in walk(g, m, "R4") for y in g.out(x, "P129_is_about")), None)), ("P2 of F3 given as P129", turned("", "P2_has_type", "P129_is_about")), ("P3 given as P190", turned("", "P3_has_note", "P190_has_symbolic_content")), ("P72 given as P2", turned("R4", "P72_has_language", "P2_has_type")), ("R4 reversed", lambda g, m, o: next((([(m, prop("R4_embodies"), x)], [(x, prop("R4_embodies"), m)]) for x in walk(g, m, "R4")), None)), ("R17 reversed", lambda g, m, o: next((([(c, prop("R17_created"), x)], [(x, prop("R17_created"), c)]) for x in walk(g, m, "R4") for c in g.inn(x, "R17_created")), None)), ("R4 to the text of another record", lambda g, m, o: next((([(m, prop("R4_embodies"), x)], [(m, prop("R4_embodies"), y)]) for x in walk(g, m, "R4") for y in walk(g, o, "R4")), None)), ("R24 to another record", lambda g, m, o: next((([(c, prop("R24_created"), m)], [(c, prop("R24_created"), o)]) for c in walk(g, m, "<R24")), None)),
 ("author of the text given on the work", lambda g, m, o: next((([(c, prop("P14_carried_out_by"), a)], [("<urn:x:w>", T.RDF_TYPE, "<%sF1_Work>" % L_), ("<urn:x:c>", T.RDF_TYPE, "<%sF27_Work_Creation>" % L_), ("<urn:x:c>", prop("R16_created"), "<urn:x:w>"), ("<urn:x:w>", prop("R3_is_realised_in"), x), ("<urn:x:c>", prop("P14_carried_out_by"), a)]) for x in walk(g, m, "R4") for c in g.inn(x, "R17_created") for a in g.out(c, "P14_carried_out_by")), None)), ("contributor given on the event itself", lambda g, m, o: next((([(c, prop("P9_consists_of"), p)], [(c, prop("P14_carried_out_by"), a)]) for c in walk(g, m, TXT) for p in g.out(c, "P9_consists_of") for a in g.out(p, "P14_carried_out_by")), None)), ("contributor to the text given on the publication", lambda g, m, o: next((([(c, prop("P9_consists_of"), p)], [(e, prop("P9_consists_of"), p)]) for c in walk(g, m, TXT) for e in walk(g, m, "<R24") for p in g.out(c, "P9_consists_of")), None)), ("author without his own event, a contributor", lambda g, m, o: next((([(c, prop("P14_carried_out_by"), a)], [(c, prop("P9_consists_of"), "<urn:x:p>"), ("<urn:x:p>", T.RDF_TYPE, "<%sE7_Activity>" % C), ("<urn:x:p>", prop("P14_carried_out_by"), a)]) for c in walk(g, m, TXT) for a in g.out(c, "P14_carried_out_by")), None)),
 ("function of a contributor untrue, label", newtype(TXT + " P9", "Relieur")), ("function of a contributor untrue, code", newtype(TXT + " P9", "Traducteur", "0110")), ("functions of two contributors exchanged", exchange(TXT + " P9", "P2_has_type")), ("actors of two functions exchanged", exchange(TXT + " P9", "P14_carried_out_by")), ("E13 type untrue", lambda g, m, o: next((([(e, prop("P177_assigned_property_of_type"), t)], [(e, prop("P177_assigned_property_of_type"), "<urn:x:t>"), *named("<urn:x:t>", "E55_Type", "Relieur")]) for e in walk(g, m, "<P140") for t in g.out(e, "P177_assigned_property_of_type")), None)), ("E13 of another record", lambda g, m, o: next((([], [(e, prop("P140_assigned_attribute_to"), m)]) for e in walk(g, o, "<P140")), None)),
 ("author of another record", relink(TXT, "P14_carried_out_by", TXT + " P14")), ("subject of another record", relink("R4", "P129_is_about", "R4 P129")), ("note of another record", relink("", "P67i_is_referred_to_by", "P67i")), ("name of another record", relink("", "P1_is_identified_by", "P1")), ("place of another record", relink("<R24", "P7_took_place_at", "<R24 P7")), ("type of another record", relink("", "P2_has_type", "P2")), ("publisher of another record", relink("<R24", "P14_carried_out_by", "<R24 P14")), ("date of another record", relink("<R24", "P4_has_time-span", "<R24 P4")), ("language of another record", relink("R4", "P72_has_language", "R4 P72")), ("element of a subject of another record", lambda g, m, o: relink("R4 P129 P94i", "P15_was_influenced_by", "R4 P129 P94i P15")(g, m, o)),
 ("birth and death exchanged", lambda g, m, o: next((([(a, prop("P98i_was_born"), b), (a, prop("P100i_died_in"), d)], [(a, prop("P98i_was_born"), d), (a, prop("P100i_died_in"), b)]) for a in walk(g, m, TXT + " P14") for b in g.out(a, "P98i_was_born") for d in g.out(a, "P100i_died_in")), None)), ("birth a year later", reliteral(TXT + " P14 P98i P4", "P82_at_some_time_within", year)), ("life dates of another agent", lambda g, m, o: next((([(a, prop("P67i_is_referred_to_by"), x)], [(a, prop("P67i_is_referred_to_by"), y)]) for a in walk(g, m, TXT + " P14") for x in g.out(a, "P67i_is_referred_to_by") for b in walk(g, o, TXT + " P14") if b != a for y in g.out(b, "P67i_is_referred_to_by")), None)), ("number of an agent of another record", lambda g, m, o: next((([(a, prop("P1_is_identified_by"), x)], [(a, prop("P1_is_identified_by"), y)]) for a in walk(g, m, TXT + " P14") for x in g.out(a, "P1_is_identified_by") if "E42_Identifier" in g.ty[x] for b in walk(g, o, TXT + " P14") if b != a for y in g.out(b, "P1_is_identified_by") if "E42_Identifier" in g.ty[y] and len(y) == len(y)), None)), ("gender of an agent", fresh(TXT + " P14", "P2_has_type", "E55_Type", "Femme")), ("birth in a place", lambda g, m, o: next((([], [(b, prop("P7_took_place_at"), p)]) for b in walk(g, m, TXT + " P14 P98i") for p in walk(g, m, "<R24 P7")), None)),
 ("IRI of an ISNI that is not the agent's", lambda g, m, o: next((([t for t in g.t if t[0] == a or t[2] == a], [tuple("<https://isni.org/isni/0000000000000000>" if x == a else x for x in t) for t in g.t if t[0] == a or t[2] == a]) for a in walk(g, m, TXT + " P14") if "isni" in a), None)),
 *[("statement %s given as %s" % p, newtype("P67i", p[1], None, lambda ls, a=p[0]: ls[:1] == [a])) for p in (("Publication Statement", "Manufacture Statement"), ("Publication Statement", "Edition Statement"), ("Physical Statement", "Publication Statement"), ("Edition Statement", "Series Statement"), ("Series Statement", "Edition Statement"), ("Statement of Responsibility", "Provenance Statement"), ("Physical Statement", "Dépouillement"))],
 ("type of the name untrue: Former title", newtype("P1", "Former title")), ("type of the identifier untrue: ISMN", newtype("P1", "ISMN", None, lambda ls: bool(ls))), ("type of an identifier that had none: ISMN", lambda g, m, o: next((([], [(x, prop("P2_has_type"), "<urn:x:t>"), *named("<urn:x:t>", "E55_Type", "ISMN")]) for x in walk(g, m, "P1") if "E42_Identifier" in g.ty[x]), None)), ("name in a language that is not its own", lambda g, m, o: next((([], [(x, T.RDF_TYPE, "<%sE33_Linguistic_Object>" % C), (x, prop("P72_has_language"), "<http://id.loc.gov/vocabulary/iso639-2/zul>"), ("<http://id.loc.gov/vocabulary/iso639-2/zul>", T.RDF_TYPE, "<%sE56_Language>" % C)]) for x in walk(g, m, "P1")), None)),
 ("language tag on a title", tagged("P1", "P190_has_symbolic_content", "@zu")), ("language tag on a note", tagged("P67i", "P190_has_symbolic_content", "@zu")), ("language tag on a subject", tagged("R4 P129 P1", "P190_has_symbolic_content", "@zu")), ("language tag on a type's label", tagged("P2 P1", "P190_has_symbolic_content", "@zu")), ("datatype xsd:date on a date in words", lambda g, m, o: next((([(t, prop("P82_at_some_time_within"), x)], [(t, prop("P82_at_some_time_within"), x + "^^<http://www.w3.org/2001/XMLSchema#date>")]) for t in walk(g, m, "<R24 P4") for x in g.out(t, "P82_at_some_time_within")), None)), ("P82a P82b bounds untrue", lambda g, m, o: next((([], [(t, prop("P82a_begin_of_the_begin"), '"1599-01-01"'), (t, prop("P82b_end_of_the_end"), '"1599-12-31"')]) for t in walk(g, m, "<R24 P4")), None)), ("date of publication a year later", reliteral("<R24 P4", "P82_at_some_time_within", year)),
 ("list of a subject untrue: lcsh", lambda g, m, o: next((([(v, prop("P71_lists"), s)], [("<urn:x:v>", prop("P71_lists"), s), *named("<urn:x:v>", "E32_Authority_Document", "lcsh")]) for s in walk(g, m, "R4 P129") for v in g.inn(s, "P71_lists") if g.names(v) != ["lcsh"]), None)), ("number of a subject of another", lambda g, m, o: next((([(s, prop("P1_is_identified_by"), x)], [(s, prop("P1_is_identified_by"), y)]) for s in walk(g, m, "R4 P129") for x in g.out(s, "P1_is_identified_by") if "E42_Identifier" in g.ty[x] for t in walk(g, o, "R4 P129") if t != s for y in g.out(t, "P1_is_identified_by") if "E42_Identifier" in g.ty[y]), None)), ("number of a place untrue", fresh("<R24 P7", "P1_is_identified_by", "E42_Identifier", "99999999")), ("language with the label of another", fresh("R4 P72", "P1_is_identified_by", "E41_Appellation", "zoulou")), ("IRI of the language of another", lambda g, m, o: next((([(x, prop("P72_has_language"), y)], [(x, prop("P72_has_language"), "<http://id.loc.gov/vocabulary/iso639-2/zul>"), ("<http://id.loc.gov/vocabulary/iso639-2/zul>", T.RDF_TYPE, "<%sE56_Language>" % C)] + [("<http://id.loc.gov/vocabulary/iso639-2/zul>", prop("P1_is_identified_by"), z) for z in g.out(y, "P1_is_identified_by")]) for x in walk(g, m, "R4") for y in g.out(x, "P72_has_language")), None)), ("IRI of a country of another", lambda g, m, o: next((([(e, prop("P7_took_place_at"), p)], [(e, prop("P7_took_place_at"), q)]) for e in walk(g, m, "<R24") for p in g.out(e, "P7_took_place_at") if not g.names(p) for e2 in walk(g, o, "<R24") for q in g.out(e2, "P7_took_place_at") if not g.names(q) and q != p), None)),
 ("type of the content untrue", fresh("", "P2_has_type", "E55_Type", "Partition")), ("genre of the text untrue", fresh("R4", "P2_has_type", "E55_Type", "Roman policier")), ("owner P51", lambda g, m, o: ([], [(m, C + "P51_has_former_or_current_owner", "<urn:x:n>"), *named("<urn:x:n>", "E39_Actor", "British Library")])), ("right P104", lambda g, m, o: ([], [(m, C + "P104_is_subject_to", "<urn:x:n>"), *named("<urn:x:n>", "E30_Right", "Domaine public")])), ("a raw code as a word", fresh("", "P2_has_type", "E55_Type", "11702")), ("owl:sameAs another record", lambda g, m, o: ([], [(m, "http://www.w3.org/2002/07/owl#sameAs", o)])), ("rdfs:label of another record", lambda g, m, o: ([], [(m, "http://www.w3.org/2000/01/rdf-schema#label", json.dumps(g.names(o)[0], ensure_ascii=False))]) if g.names(o) else None), ("rdfs:label of an agent that is not its name", lambda g, m, o: next((([], [(a, "http://www.w3.org/2000/01/rdf-schema#label", '"Zzz, Anonyme"')]) for a in walk(g, m, TXT + " P14")), None))]

# ------------------------------------------------------------ the run
VERDICT = ("false", "breach", "read")
KNOWN = {k: why for why, ks in {
 "less precise, and true": """dc:dc:format written as dc:description|mods:abstract given as note|mods:titleInfo translated given as alternative|mods:name without a type|mods:relatedItem original given as otherVersion|marc21:502 given as 500|marc21:538 given as 500|marc21:777 given as 787
   |marc21:256 given as 300|marc21:LDR/06 m given as a|marc21:246 ind2 3|linked-art:statement Physical Statement given as Description|linked-art:creator given as a contributor without a function|linked-art:contributor given as the creator|ntriples:author without his own event, a contributor|ntriples:contributor given on the event itself|ntriples:subject E4 given as E55""",
 "order, which the format gives no meaning": """dc:dc:title first and second in the other order|dc:dc:language in the other order|mods:first two titles in the other order|mods:first two notes in the other order|mods:first two identifiers in the other order|marc21:first two 500 in the other order|marc21:first two 650 in the other order|linked-art:first two statements in the other order""",
 "an instruction for display, no statement": """marc21:028 ind2 1, note and entry|marc21:247 ind2 1|marc21:773 ind1 0, display a note|marc21:787 ind2 8 without $i|marc21:520 ind1 3, abstract""",
 "true of the BnF": "marc21:008/39 blank, national agency",
 "the source does not say which": """marc21:110 ind1 1 of a body by its name|marc21:610 ind1 1 of a body by its name|marc21:710 ind1 2 of a jurisdiction|marc21:653 ind2 0|marc21:653 ind2 5|marc21:028 ind1 2 given as 3|marc21:506 given as 540|ntriples:subject E53 given as E55|mods:copyrightDate given as dateIssued|mods:note given as bibliography|marc21:511 ind1 1, cast""",
 "a choice of model": "ntriples:author of the text given on the work"}.items() for k in (tuple(x.strip().split(":", 1)) for x in ks.split("|"))}        # (target, fault): why it is not judged, as README.md says
def key(f): return f["level"], f["family"], f["ark"], f["output"], f.get("element"), f.get("note")
class Lot:
    def __init__(self, o):
        self.o, self.dir, self.time, self.xsd = o, tempfile.mkdtemp(prefix="inject"), accept.loaded(o.workdir), accept.Run(o.vocab); self.recs, self.pages = {}, defaultdict(list)
        for src in sorted(glob.glob(os.path.join(o.workdir, "in", "*.xml"))): b = os.path.basename(src)[:-4]; self.recs.setdefault(b[:2], {}).update(source.read(src, b[:2])); self.pages[b[:2]].append(b)
    def loss(self, fmt, t):
        """The converter's loss report of each record of the lot, in one file."""
        p = os.path.join(self.dir, "%s.%s.records.jsonl" % (fmt, t))
        with open(p, "w", encoding="utf-8") as f:
            for b in self.pages[fmt]:
                q = os.path.join(self.o.workdir, "out", "%s.%s.records.jsonl" % (b, t)); f.write(open(q, encoding="utf-8").read() if os.path.exists(q) else "")
        return p.replace(".records.jsonl", ".report.json")
    def judge(self, fmt, t, recs, path):
        """-> findings, values that are missing"""
        r = accept.Run.__new__(accept.Run); r.__dict__.update(self.xsd.__dict__, loaded=self.time, find=[], miss=Counter(), docs={}, recs={}, n=Counter(), other={}, undeclared=Counter(), example={}, where={}, by_record=True, ref={})
        r.check_file(recs, fmt, t, path, self.losses); return r.find, sum(n for k, n in r.miss.items() if k[3] in ("missing", "altered", "truncated"))
    def compare(self, fmt, t, recs, before, after):
        (f0, m0), (f1, m1) = self.judge(fmt, t, recs, before), self.judge(fmt, t, recs, after); old = Counter(map(key, f0)); new = [f for f in f1 if f["level"] in VERDICT and not old[key(f)]]
        arks = {f["ark"] for f in new}; n = len(recs) if None in arks else len(arks & set(recs)); return n, Counter(f["level"] + " " + f["family"] for f in new), m1 - m0, [f for f in f1 if f["level"] not in VERDICT and not old[key(f)]]
    def xml(self, fmt, t):
        docs = [r for b in self.pages[fmt] for p in [os.path.join(self.o.workdir, "out", b + "." + t)] if os.path.exists(p) for r in etree.parse(p).getroot()]; get = lambda r: ARK.search(" ".join(r.itertext())).group(1)
        def write(rs, name):
            root = etree.Element(WRAP[t]); root.extend(rs); p = os.path.join(self.dir, name); etree.ElementTree(root).write(p, encoding="utf-8", xml_declaration=True); return p
        return docs, get, copy.deepcopy, write
    def json(self, fmt, t):
        docs = [json.loads(l) for b in self.pages[fmt] for p in [os.path.join(self.o.workdir, "out", b + "." + t)] if os.path.exists(p) for l in open(p, encoding="utf-8") if l.strip()]; get = lambda d: ARK.search(" ".join(i.get("content") or "" for i in d["identified_by"])).group(1)
        def write(ds, name):
            p = os.path.join(self.dir, name); open(p, "w", encoding="utf-8").write("".join(json.dumps(d, ensure_ascii=False) + "\n" for d in ds)); return p
        return docs, get, copy.deepcopy, write
    def faults(self, fmt, t, rnd):
        self.losses = self.loss(fmt, t)
        if t == "ntriples": yield from self.graph(fmt, t, rnd); return
        docs, get, clone, write = self.json(fmt, t) if t == "linked-art" else self.xml(fmt, t); rnd.shuffle(docs)
        for what, f in FAULTS[t]:
            if self.skip(what): continue
            was, now, self.beside = [], [], []
            for i, r in enumerate(docs):
                x = clone(r)
                if f(x, docs[i - 1]): was.append(clone(r)); now.append(x); self.beside.append(docs[i - 1])
                if len(now) == self.o.n: break
            own = set(map(get, was)); more = [clone(x) for a, x in {get(x): x for x in self.beside}.items() if a not in own] if t == "linked-art" else []; was += more; now += [clone(x) for x in more]        # two things under one identifier are seen only where both are
            recs = {a: self.recs[fmt][a] for a in map(get, was)}; yield (what, len(own)) + (self.compare(fmt, t, recs, write(was, "was"), write(now, "now")) if was else (0, {}, 0, []))
    def skip(self, what): return self.o.only and self.o.only not in what
    def graph(self, fmt, t, rnd):
        """A part of the graph: what some records drawn at random are linked to."""
        g = rdf.Graph(set().union(*(rdf.nt(os.path.join(self.o.workdir, "out", b + "." + t))[0] for b in self.pages[fmt][:2]))); ms = sorted(n for n in g.ty if "F3_Manifestation" in g.ty[n] and rdf.arks(g, n)); rnd.shuffle(ms); ms = ms[:self.o.sample]
        seen, q = set(), list(ms); PROPS.update(p for _, p, _ in g.t); objects = defaultdict(list); subjects = defaultdict(list)
        for x in g.t: subjects[x[0]].append(x); objects[x[2]].append(x)
        keep = set()
        while q:
            n = q.pop()
            if n in seen: continue
            seen.add(n); keep.update(subjects[n]); q += [o for _, _, o in subjects[n] if o[0] != '"']
            for s, p, _ in objects[n]:
                if rdf.short(p).split("_")[0] in ("R24", "R27", "P16", "P140", "R3", "R17", "R16", "P71") and not (rdf.short(p).startswith(("R3_", "P140", "P16")) and n not in ms and "F2_Expression" not in g.ty[n]): keep.add(next(x for x in objects[n] if x[0] == s and x[1] == p)); q.append(s) if not rdf.short(p).startswith("P71") else keep.update(x for y in [s] + [o for _, _, o in subjects[s] if "E41_Appellation" in g.ty.get(o, ())] for x in subjects[y] if rdf.short(x[1]) != "P71_lists")
        g = rdf.Graph(keep); own = {m: sorted(rdf.arks(g, m))[0] for m in ms if rdf.arks(g, m)}; recs = {a: self.recs[fmt][a] for a in {a for n in g.ty if "F3_Manifestation" in g.ty[n] for a in rdf.arks(g, n)}}
        def write(ts, name):
            p = os.path.join(self.dir, name); open(p, "w", encoding="utf-8").write("".join("%s <%s> %s .\n" % x for x in ts)); return p
        before = write(keep, "was"); base = self.judge(fmt, t, recs, before); old = Counter(map(key, base[0]))
        for what, f in FAULTS[t]:
            if self.skip(what): continue
            less, more, done = set(), set(), []
            for i, m in enumerate(ms):
                x = f(g, m, ms[i - 1])
                if x and not any(y in less for y in x[0]) and not any(y[0].startswith("<urn:x:") for y in more & set(x[1])): less.update(x[0]); more.update(tuple(re.sub(r"^<urn:x:", "<urn:x:%d:" % i, v) for v in y) for y in x[1]); done.append(own[m])
                if len(done) == self.o.n: break
            if not done: yield what, 0, 0, {}, 0, []; continue
            fs, miss = self.judge(fmt, t, recs, write((keep - less) | more, "now")); new = [x for x in fs if x["level"] in VERDICT and not old[key(x)]]; arks = {x["ark"] for x in new}; touched = len(arks - {None})
            yield what, len(done), min(len(done), max(touched, min(len(done), sum(x.get("count", 1) for x in new if x["ark"] is None)))), Counter(x["level"] + " " + x["family"] for x in new), miss - base[1], [x for x in fs if x["level"] not in VERDICT and not old[key(x)]]
def on_fixture(b, fmt, t):
    """The same faults in the correct output of the self-test (fixtures.py), one record at a time: (fault, seen or not, families)."""
    import fixtures, io
    text = fixtures.GOOD[fmt, t]; base = Counter(map(key, b.run(fmt, t, text).find))
    for what, f in FAULTS[t]:
        if (t, what) in KNOWN: continue
        if t == "ntriples":
            g = rdf.Graph(rdf.nt(b.file("x.nt", text))[0]); ms = sorted(n for n in g.ty if "F3_Manifestation" in g.ty[n]); PROPS.update(p for _, p, _ in g.t); out = None
            for i, m in enumerate(ms):
                x = f(g, m, ms[i - 1])
                if x: out = "".join("%s <%s> %s .\n" % y for y in (g.t - set(x[0])) | set(x[1])); break
        elif t == "linked-art":
            ds = [json.loads(l) for l in text.splitlines()]; out = next(("\n".join(json.dumps(d, ensure_ascii=False) for d in ds) for i, d in enumerate(ds) if f(d, copy.deepcopy(ds[i - 1]))), None)
        else:
            root = etree.fromstring(text.encode()); rs = list(root); out = next((etree.tostring(root, encoding="unicode") for i, r in enumerate(rs) if f(r, copy.deepcopy(rs[i - 1]))), None)
        if out is None or t != "ntriples" and norm(out) == norm(text): yield what, "no place", {}; continue
        new = [x for x in b.run(fmt, t, out).find if not base[key(x)]]; seen = [x for x in new if x["level"] in VERDICT]
        yield what, "seen" if seen else "counted" if new else "UNSEEN", sorted({x["level"] + " " + x["family"] for x in seen or new})
def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0]); ap.add_argument("workdir"); ap.add_argument("--vocab"); ap.add_argument("--targets", default="dc,mods,marc21,linked-art,ntriples"); ap.add_argument("--only"); ap.add_argument("--n", type=int, default=8); ap.add_argument("--seed", type=int, default=1); ap.add_argument("--sample", type=int, default=90)
    o = ap.parse_args(); lot = Lot(o); tally = Counter(); bad = 0
    for t in o.targets.split(","):
        for fmt in sorted(lot.recs):
            for what, n, k, fams, lost, rest in lot.faults(fmt, t, random.Random(o.seed)):
                known = KNOWN.get((t, what)); st = "no place" if not n else "seen" if k * 2 >= n else "partly" if k else "counted" if any(x["level"] == "measure" for x in rest) and not known else "known" if known else "loss" if lost > 0 else "UNSEEN"; tally[st] += 1; bad += st == "UNSEEN"
                print("%-8s %s→%-10s %-62s %d/%d %s" % (st, fmt, t, what, k, n, "; ".join("%s ×%d" % (a[:60], b) for a, b in Counter(fams).most_common(2)) or (("missing %+d " % lost if lost else "") + "; ".join(sorted({x["level"] + " " + x["family"][:50] for x in rest})[:2])) + (" " + known if known and not k else "")), flush=True)
    print("faults: " + ", ".join("%d %s" % (n, s) for s, n in tally.most_common())); sys.exit(1 if bad else 0)
if __name__ == "__main__": main()
