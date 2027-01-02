"""What the source states and the output does not. An element is kept, elsewhere (said, under another meaning), altered, truncated or
missing. A loss is declared when the converter's own loss report counts it, or when the target has no element for it (NO_ELEMENT)."""
import re
from collections import Counter, defaultdict
from source import toks, fold, bare
from text import find
import entity
from checks import is_object, ENTITY, no_place, no_name
from subjects import identified, period, same_list, LIST_NAMES
from idents import strip_id, isbn13, NONE
import codes
import tables as T

REF = "an agent is a reference here (PersonRef, GroupRef: id, type, _label, equivalent); this belongs to the agent's own document"
DCNO = "DCMES 1.1 has no element for it"
NO_ELEMENT = {**{("dc", n): DCNO for n in ("place of publication", "country", "printer", "function of a kept agent", "authority id of a kept agent", "place, theatre, date of a performance",
                                     "statement of responsibility", "edition", "numbering of serials", "scale, projection", "authority id of a kept subject")},
              ("dc", "language of the original"): "DCMES 1.1 language is that of the resource; the original is another one", ("dc", "copy-level agent"): "DCMES 1.1 contributor contributes to the resource; an owner or a binder of one copy does not",
              **{("linked-art", n): REF for n in ("authority id of a kept agent", "authority id of a kept subject")}}
ISNI, GENRE_ID, LIST, MARK = "ISNI of a kept agent", "authority id of a kept genre or form heading", "list that a kept heading comes from", "internal mark of a kept heading, in the place of a list"
NO_ELEMENT.update({("dc", n): DCNO for n in (ISNI, GENRE_ID, LIST, MARK)}); NO_ELEMENT.update({("linked-art", n): REF for n in (ISNI, GENRE_ID, LIST, MARK)})
PLATE = "place of a print in its book or set (245 $v)"       # P. 318 a; Tome I, p. 158
PART_ID = "authority id of an element of a kept compound subject"
NO_ELEMENT.update({("dc", PART_ID): DCNO, ("linked-art", PART_ID): REF, ("marc21", PART_ID): "MARC 21 6XX $0 is the number of the heading; nothing says of which subfield it is (Appendix A)"})
NO_RECORD = {"marc21": "MARC 21 Bibliographic describes resources: no record type for a performance (INTERMARC type v)"}
# the least share of an element that a version must keep, in a target that can say it (CRITERIA.md); the elements not named here: REST
IDENTITY = ("title proper", "main author (100/110; 700/710)", "date of publication", "date (coded only: 008/100)", "language", "type of resource", "ARK", "record number", "ISBN", "ISSN", "ISMN", "EAN")
ACCESS = ("subtitle", "part number or title", "parallel title", "uniform title", "further title of the document", "statement of responsibility", "other named agent", "function of a kept agent", "authority id of a kept agent", ISNI, "publisher", "place of publication",
          "extent", "series", "edition", "notes (3XX)", "contents, tracks", "abstract", "subject heading (6XX)", "authority id of a kept subject", "form/genre heading (608)", "publisher number", PART_ID, "link to digital copy", "scale, projection", "numbering of serials", "place, theatre, date of a performance", "date of what a reproduction reproduces (008/100)", "qualifier of the name of a kept agent")
REST = 0.90
def least(name): return 1 if name in IDENTITY else 0.99 if name in ACCESS else REST
SMALL = 100
def enough(name, kept, n):
    """Is so much of an element kept? Under 100 cases a rate of 99 % would mean every one: one miss is allowed, where the element is written at all."""
    return kept >= least(name) * n or name not in IDENTITY and n < SMALL and n - kept <= 1 and kept > 0
# element -> meanings of the output that state it (Claim.el; "st:" a statement of that kind)
TT = ("title", "title_any", "title_main", "title_alt", "uniform")
PUB, PROD, DIST, MANU = "st:Publication Statement", "st:Production Statement", "st:Distribution Statement", "st:Manufacture Statement"
NAMES = ("publisher", "maker", "object_maker", "distributor", "made_by", "producer", PUB, DIST, PROD, "st:Imprint Statement")
ELEMENT = [  # (name, source roles, output meanings, only the subfields)
 ("further title of the document", ("title_same", "title_diff"), TT + ("subtitle", "resp"), ""), ("end of the title (245 $r, 243 $c)", ("title_rest",), TT + ("subtitle",), ""),
 ("subtitle", ("title_other",), TT + ("subtitle",), ""), ("part number or title", ("part_no", "part_title"), TT + ("subtitle", "part"), ""), ("parallel title", ("parallel",), TT + ("subtitle",), ""),
 ("variant title", ("variant",), TT + ("subtitle", "note"), ""), ("label of a variant title", ("title_label",), ("label", "note"), ""), ("uniform title", ("uniform",), TT, "a"), ("form title (143/503)", ("form_title",), TT + ("genre",), "a"),
 ("statement of responsibility", ("resp",), ("resp", "title", "title_any", "note", "st:Statement of Responsibility"), "")]
ELEMENT2 = [
 ("publisher", ("publisher",), NAMES, ""), ("place of publication", ("place",), ("place", "make_place", "dist_place", "thing_place", PUB, DIST, "st:Imprint Statement"), ""), ("printer", ("printer",), ("printer", "made_by", MANU), ""),
 ("distributor", ("distributor",), ("distributor", "publisher", "maker", DIST), ""), ("place, printer or wording of an old imprint (260 $e $f $g $h $r)", ("place_norm", "printer_norm", "imprint_transcribed"), ("place", "make_place", "printer", "made_by", "note", "agent", *NAMES, MANU), ""), ("place, theatre, date of a performance", ("perf_place", "theatre", "perf_date"), ("perf_place", "perf_date", "place", "make_place", "creation_place", "date", "make_date", "creation_date", "note", "st:Performance Statement"), ""),
 ("extent", ("extent",), ("extent", "st:Physical Statement"), ""), ("dimensions", ("dims",), ("extent", "dims", "measure", "st:Physical Statement"), ""), ("illustration, accompanying material", ("illus", "accomp"), ("extent", "illus", "accomp", "dims", "st:Physical Statement"), "")]
ELEMENT3 = [
 ("series", ("series",), ("series", "related", "st:Series Statement"), "a"), ("edition", ("edition",), ("edition", "st:Edition Statement"), "a"), ("notes (3XX)", ("note",), ("note", "contents", "abstract"), ""), ("contents, tracks", ("contents",), ("contents", "note"), "at"),
 ("abstract", ("abstract",), ("abstract", "note"), ""), ("label, trade mark", ("label",), ("label", "agent", "pubno", "publisher", "maker", "note", "st:Trade Mark"), ""), ("scale, projection", ("carto_math",), ("carto_math", "note", "st:Material Specific Statement"), ""), ("numbering of serials", ("numbering",), ("numbering", "note", "st:Numbering Statement", "st:Material Specific Statement"), ""),
 ("classification", ("class",), ("class", "st:Classification"), ""), ("host or related record", ("link",), ("series", "related"), "t"), ("link to digital copy", ("url",), ("url", "id"), "")]

class Said:
    """What one output record states, by meaning."""
    def __init__(self, doc, rec=None):
        self.source = [f.value for f in rec.facts] if rec else []
        self.claims = doc.claims if doc else []; self.by = defaultdict(list); self.all = []; self._fold = None
        for c in self.claims:
            t = toks(c.value); self.all.append(t); self.by[c.el].append(t)
            for k in c.a.get("kinds", ()): self.by["st:" + k].append(t)
    def state(self, v, els):
        t = toks(v)
        if not t: return None
        if any(find(x, t) >= 0 for e in els for x in self.by[e]): return "kept"
        if any(find(x, t) >= 0 for x in self.all): return "elsewhere"
        if self._fold is None: self._fold = [fold(c.value) for c in self.claims]
        fv = fold(v)
        if len(fv) < 4 or not any(fv in x for x in self._fold): return "missing"
        twin = [toks(o) for o in self.source if fv in fold(o) and find(toks(o), t) < 0]        # the same words, as another field of the source writes them: Warp records, Warp Records
        return "elsewhere" if any(find(x, o) >= 0 for o in twin for x in self.all) else "altered"
ADDRESS = re.compile(r"[a-z]+://|www\.|ark:", re.I)        # 856 $u also holds internal numbers (204105) and a postal or an electronic mail address
SUPPLIED = "mark of a title made by the cataloguer"; BRACKETED = ("mods", "marc21")       # there, a false value: checks.supplied
def key(f): return "f%s_%s" % (f.tag, f.code) if f.code else "f" + f.tag
UNKNOWN = {"referenceeditoriale", "sn", "sl", "sd", "slsn", "slnd", "slsnsd", "sansnom", "sansmarque", "marqueindeterminee", "marquenonidentifiee"}        # sine nomine, sine loco, sans date, no trade mark; 028 $e référence éditoriale: a number of the publisher, under no trade mark
def unknown(v): return fold(v) in UNKNOWN

def missing(rec, doc, target=None):
    """[(element, value, native field of the loss report, state)]"""
    said = Said(doc, rec); out = []
    t = rec.title_proper()
    for f in t[:1]: out.append(("title proper", f.value, key(f), said.state(f.value, TT[:3] if f.role == "title" else TT) or "kept"))
    if doc and t and t[0].tag == "243" and target not in BRACKETED:
        out.append((SUPPLIED, t[0].value, "f243", "kept" if any("[" in (c.a.get("raw") or "") or c.a.get("supplied") == "yes" for e in TT for c in said.claims if c.el == e) else "missing"))
    values(rec, said, ELEMENT, out); agents(rec, said, out); values(rec, said, ELEMENT2, out); dates(rec, said, out); making(rec, doc, out, target); imprint(rec, doc, out, target); coded(rec, said, out); numbers(rec, said, out); subjects(rec, said, out, target); values(rec, said, ELEMENT3, out); return out
def values(rec, said, elements, out, but=()):
    for name, roles, els, only in elements:
        for v, f in {f.value: f for f in reversed(rec.get(*roles)) if (not only or f.code in only) and f.tag not in but and not unknown(f.value) and (name != "link to digital copy" or ADDRESS.match(f.value))}.items():
            s = said.state(v, els) if name not in ("publisher", "distributor") else said.state(bare(v), els)
            if s: out.append((name, v, key(f), s))
def agents(rec, said, out):
    ags = [(c, Counter(toks(c.value))) for c in said.claims if c.el in ("agent", "publisher", "maker", "distributor", "made_by", "printer")]; seen = set()
    for h in rec.heads:
        k = (h.name(), tuple(h.codes)); req = Counter(toks(h.name()))
        if k in seen or not req: continue
        seen.add(k); hit = [c for c, n in ags if not req - n]; lv = {T.level(rec.fmt, x) for x in h.codes}
        nm = "copy-level agent" if lv == {"item"} else "main author (100/110; 700/710)" if h.tag in (("100", "110") if rec.fmt == "im" else ("700", "710")) else "publisher/printer heading" if lv == {"manifestation"} else "other named agent"
        out.append((nm, h.name(), "f%s_%s" % (h.tag, h.parts[0][0]), "kept" if hit else said.state(h.name(), ()) or "missing"))
        if hit: facets(rec, h, hit, out, said)
def facets(rec, h, hit, out, said):
    add = lambda n, v, code, ok: out.append((n, v, "f%s_%s" % (h.tag, code), "kept" if ok else "missing"))
    for x in dict.fromkeys(h.codes):       # each of his functions; "fonction indéterminée" says nothing
        if x in ("9990", "570"): continue
        ok = any(x in c.a.get("fcodes", []) + [k for _, k in c.a.get("listed", [])] + c.a.get("texts", []) or any(r in (T.rel_ok(rec.fmt, x) or ()) for r in c.a.get("codes", [])) or any(x in m and len(m) < len(T.COPY_CODES[rec.fmt]) for t in c.a.get("texts", []) for m in [T.LABEL[rec.fmt].get(T.label_key(t), ())]) for c in hit if c.el == "agent")
        if not ok and T.of_copy(rec.fmt, x): ok = any(c.el in ("note", "holding", "statement") and m and x in T.LABEL[rec.fmt].get(T.label_key(m.group(1)), ()) and not Counter(toks(h.name())) - Counter(toks(m.group(2))) for c in said.claims for m in [re.match(r"([^:]{2,70}?)\s*: (.+)", str(c.value))])       # Ancien possesseur : Chauvet, Jules-Adolphe, who is also named for what he drew
        add("function of a kept agent", h.name() + " " + x, "4", ok)
    for c, v in h.quals:       # Musée de l'Éphèbe (Agde, Hérault): what tells this agent from another of the same name
        if c in QUALIFIER[rec.fmt] and toks(v) and not (c == "f" and h.kind == "p"): add(QUALIFIED, h.name() + " (" + v + ")", c, any(find(toks(" ".join([x.value] + [str(y) for k, y in x.a.items() if k not in ("raw", "ids")])), toks(v)) >= 0 for x in hit))
    if h.dates: add("life dates of a kept agent", h.dates[0], "d" if rec.fmt == "im" else "f", any(find(toks(c.value + " " + " ".join(c.a.get("dates", []))), toks(h.dates[0])) >= 0 for c in hit) or any(c.el == "life" and find(toks(c.value), toks(h.dates[0])) >= 0 and not Counter(toks(h.name())) - Counter(toks(c.value)) for c in said.claims))
    given = [strip_id(i) for c in hit for i in c.a.get("ids", []) + [c.a.get("node") or ""]]; isni = [(c, v) for c, v in h.raw if c == ("1" if rec.fmt == "im" else "o")]; own = [x for x in h.ids if x not in [v for _, v in isni]]
    if own: add("authority id of a kept agent", own[0], "3", any(strip_id(x) in i for x in own for i in given))
    for c, v in isni[:1]: add(ISNI, v, c, any(strip_id(v)[-16:] in i for i in given))
QUALIFIED = "qualifier of the name of a kept agent"; QUALIFIER = {"im": "ceghqu", "um": "cdef"}
ORIGINAL = "date of what a reproduction reproduces (008/100)"
def original(rec):
    """INTERMARC 008 s 1913     fs 1835: a facsimile of 1913, of what is dated 1835; UNIMARC 100/08 e, and the second date; MARC 21 008/06 r."""
    m = re.match(r".{17}[fr]..(\d{4})", rec.cf.get("008", "")) if rec.fmt == "im" else re.match(r".{8}e.{4}(\d{4})", rec.raw100); return m and m.group(1)
def dates(rec, said, out):
    at = [c for c in said.claims if c.el in ("date", "make_date", "made_date", "date_other", "prod_date", "dist_date", "copyright_date", "date008", "thing_date", *(("perf_date",) if rec.performance else ())) or "Date of Publication or Production" in c.a.get("kinds", ())]; ds = rec.get("date")
    for f in ds[:1]:
        ys = re.findall(r"\d{4}", f.value); ok = any(find(toks(c.value), toks(f.value)) >= 0 or ys and ys[0] in c.value for c in at)
        if toks(f.value) and not unknown(f.value): out.append(("date of publication", f.value, key(f), "kept" if ok else said.state(f.value, (PUB,))))
    first = original(rec)
    if first and first not in rec.dates8[:1]: out.append((ORIGINAL, first, "f008" if rec.fmt == "im" else "f100_a", "kept" if any(first in str(c.value) for c in said.claims) else "missing"))
    if not ds and rec.dates8 and re.search(r"\d", rec.dates8[0]) and not rec.get("prod_date", "perf_date", "copyright_date", "dist_date", "print_date", "capture_date"): out.append(("date (coded only: 008/100)", rec.dates8[0], "f008" if rec.fmt == "im" else "f100_a", "kept" if any(rec.dates8[0] in c.value or c.el == "date008" and re.sub(r"[?.]", "u", rec.dates8[0]) in c.value for c in at) else "missing"))
MAKING = "date of the making of an object, as an event (E12)"
def making(rec, doc, out, target):
    """A coin dated 1554-1580: in RDF and Linked Art its making is an event (CIDOC CRM E12 with P4; Linked Art produced_by, timespan), and the words of a
    statement are not a date that one can search."""
    d = [f for f in rec.get("date", "prod_date") if re.search(r"\d{3}", f.value)]
    if target in ("ntriples", "linked-art") and is_object(rec) and d: out.append((MAKING, d[0].value, key(d[0]), "kept" if doc and any(e["kind"] == "thing" and e.get("date") for e in doc.events) else "as text"))
NAMED_PLACE, NAMED_ACTOR = "plain place name of an imprint, as an entity", "plain name of a publisher, printer or distributor, as an entity"
def imprint(rec, doc, out, target):
    """RDF and Linked Art: a name that is nothing but a name (entity.bare_name) can be a Place or an actor, which a program searches and links;
    in the words of a statement alone it cannot. Linked Art gives a PropositionalObject no activity (used_for): there the statement is all."""
    if target not in ("ntriples", "linked-art") or rec.performance or not doc or any(c.el == "la_type" and c.value == "PropositionalObject" for c in doc.claims): return
    low = lambda v: tuple(x.lower() for x in toks(v)); named = {low(c.value) for c in doc.claims if c.el in ENTITY and (c.a.get("node") or c.a.get("stated"))}
    for name, kind, roles in ((NAMED_PLACE, "place", ("place", "print_place", "dist_place", "prod_place")), (NAMED_ACTOR, "actor", ("publisher", "printer", "distributor", "producer"))):
        for v, f in {f.value: f for f in reversed(rec.get(*roles)) if low(f.value) and not no_place(f.value) and not no_name(f.value) and not unknown(f.value) and entity.bare_name(rec, f.value, kind)}.items():
            out.append((name, v, key(f), "kept" if low(v) in named else "as text"))
def coded(rec, said, out):
    for r, nm, els in (("lang", "language", ("lang",)), ("lang_orig", "language of the original", ("lang_orig", "lang_other")), ("country", "country", ("country", "country21"))):
        told = {f.value.lower() for f in rec.get(r) if f.tag == "041" and f.code == "a"} if r == "lang" else set()         # 041 $a says another language than 008: two sources, and the field decides
        for v, f in {f.value.lower(): f for f in rec.get(r) if not (told and f.tag == "008" and f.value.lower() not in told) and (r == "country" or f.value.lower() in codes.LANGUAGE) and f.value.lower() not in ("und", "zxx", "xx", "mul", "oo", "zz", "|||", "eu", "aa", "yy", "mmm", "ooo", "ii") and f.value.isalpha()}.items():
            ok = any(c.value.lower() in (v, codes.COUNTRY.get(v) if r == "country" else v) for c in said.claims if c.el in els) or said.state(v, {"lang": ("st:Language Statement",), "lang_orig": ("st:Language of the Original", "st:Original Language Statement"), "country": ("st:Country of Publication or Production",)}.get(r, ())) == "kept" or r == "country" and said.state(v.upper(), ("st:Country of Publication or Production",)) == "kept"
            out.append((nm, v, key(f), "kept" if ok else "missing"))
    if rec.content: out.append(("type of resource", sorted(rec.content)[0], "f051_a" if rec.fmt == "im" else "f181_c", "kept" if any(c.el in ("type", "ldr06", "la_type", "form") for c in said.claims) else "missing"))
def numbers(rec, said, out):
    ids = [strip_id(c.value) for c in said.claims if c.el in ("id", "isbn", "issn", "pubno", "isbn_bad")]; every = [strip_id(c.value) for c in said.claims]
    for r, nm in (("ark", "ARK"), ("recno", "record number"), ("isbn", "ISBN"), ("issn", "ISSN"), ("ismn", "ISMN"), ("ean", "EAN"), ("pubno", "publisher number")):
        for v, f in {strip_id(f.value): f for f in (rec.get(r)[:1] if r == "ark" else rec.get(r)) if not NONE.fullmatch(f.value)}.items():
            out.append((PLATE if (rec.fmt, f.tag, f.code) == ("im", "245", "v") else nm, f.value, key(f), "kept" if any(v in i or isbn13(v) in i for i in ids) else "elsewhere" if any(v in i for i in every) else "missing"))
def subjects(rec, said, out, target=None):
    subs = [Counter(toks(c.value)) for c in said.claims if c.el in ("subject", "genre", "type") or c.el == "statement" and set(c.a["kinds"]) & {"Genre or Form Term", "Index Term", "Subject Heading"}]
    for tag, n, kind, vals, ids, voc in rec.subj:
        vals = [(c, v) for c, v in vals if (tag, c) != ("619", "z")] or vals         # a mark of the former file, seen by silent()
        need = Counter(t for v in dict.fromkeys(v for _, v in vals) for t in toks(v)); lead = Counter(toks(vals[0][1]))
        s = "kept" if any(not need - x for x in subs) else "truncated" if any(not lead - x for x in subs) else said.state(vals[0][1], ()) or "missing"
        name = "form/genre heading (608)" if kind == "genre" else "uncontrolled index term" if kind == "free" else "subject heading (6XX)"
        cut = next((c for c, v in vals if s == "truncated" and not any(not Counter(toks(v)) - x for x in subs if not lead - x)), vals[0][0])       # the subfield that is left out
        out.append((name, " -- ".join(v for _, v in vals), "f%s_%s" % (tag, cut), s))
        whole = any(not need - e for _, e in identified(rec, n)) if ids else False        # or does each number identify one element of the heading?
        if s == "kept": listed(rec, said, tag, n, kind, vals, ids, voc, out, target)
        if kind not in ("genre", "free") and ids and s == "kept": out.append(("authority id of a kept subject" if whole else PART_ID, ids[0], "f%s_3" % tag, "kept" if any(strip_id(i) in strip_id(x) for i in ids for c in said.claims if c.el in ("subject", "subject_element") for x in c.a.get("ids", [])) else "missing"))
    values(rec, said, [("genre (640s)", ("genre",), ("genre", "subject", "type", "st:Genre or Form Term"), "")] if rec.fmt == "im" else [], out, ("608",))

# the lists that have a code for MARC 21 6XX $2: loc.gov/standards/sourcelist subject.html, and classification.html, whose codes serve for subjects too (frtav)
# 655 $2 has a list of its own, Genre/Form Code and Term Source Codes: frTAV, a classification scheme there, has no code in it, and the indicator 4 is right
MARC_GENRE = {"lcgft", "rvmgf", "aat", "fast", "facetedapplicationofsubjectterminology", "artarchitecturethesaurus"}
MARC_LIST = {"rameau", "ram", "frtav", "lcsh", "cdcng", "afnornfz44081", "bnfram", "fast", "facetedapplicationofsubjectterminology", "mesh", "sears", "searslistofsubjectheadings", "gnd", "gemeinsamenormdatei", "swd", "schlagwortnormdatei", "idsbb", "thesaurusidsbaselbern", "lcgft"} | {fold(x) for k, v in LIST_NAMES.items() for x in (k, v)}      # lcgft: genre-form.html
MARKS = {fold(x) for x in ("frTCP", "frTICO", "source non spécifiée", "Electre", "éditeur", "GMB_BNU", "SGE_OM", "Springer", "CNLJ", "ALS", "BnF Cartes et plans")}        # the department, the supplier or the publisher that gave the word: no list that anyone can open and search
def listed(rec, said, tag, n, kind, vals, ids, voc, out, target):
    """The number of a genre heading, and the list ($2) that a heading comes from: UNIMARC 608 $2 frTAV; INTERMARC names a list in 615 and 619 alone."""
    need = Counter(t for c, v in vals for t in toks(v)); own = [c for c in said.claims if c.el in ("subject", "subject_element", "genre", "type", "statement") and not need - Counter(toks(c.value))]
    if kind == "genre" and ids and any(not need - e for _, e in identified(rec, n)): out.append((GENRE_ID, ids[0], "f%s_3" % tag, "kept" if any(strip_id(i) in strip_id(x) for i in ids for c in own for x in c.a.get("ids", [])) else "missing"))
    if voc and (target != "marc21" or fold(voc) in (MARC_GENRE if kind == "genre" else MARC_LIST)): out.append((MARK if fold(voc) in MARKS else LIST, voc, "f%s_2" % tag, "kept" if any(same_list(x, voc) for c in own for x in [c.a.get("scheme") or ""] + (c.a.get("vocs") or [])) else "missing"))
MEASURED = {"im": "1234wu", "um": "234567o"}        # function, numbers and lists have elements of their own, above; $w, $5, $6, $7 control the field
NOTHING = re.compile(r"\W*(und|zxx|mul|xxx?|s\.? ?[nl]\.?|sans marque|marque (indéterminée|non identifiée))\W*", re.I)
ADMIN = re.compile(r"9..|80.|0[01][1-9]|05[0-9]|[17]..0|1[0-8].u|69.")        # of the copy, of the record, coded data of UNIMARC: what a loss there means is not that of a description
def silent(rec, doc, fields, target, tally=None):
    """{(other value, native field): number} of the subfields whose words stand nowhere in the output and whose field the converter's loss report
    of this record does not name. It knows nothing of the meaning of a field, so it sees what no element above names. tally(field, lost): every
    such subfield, declared or not."""
    pre = {"im": "intermarc/f", "um": "unimarc/f"}[rec.fmt]; out = Counter(); every = None
    for tag, _, subs, n in rec.fields:
        for c, v in subs:
            if c in MEASURED[rec.fmt] or len(fold(v)) < 3 or NOTHING.fullmatch(v) or NONE.fullmatch(v) or c == "u" and not ADDRESS.match(v): continue
            term = T.spelled(tag, c, v) if rec.fmt == "im" else None
            if term and tag not in ("285", "286"): continue        # a code: its term is counted with the genres and the notes
            named = pre + tag + "_" + c in fields or pre + tag in fields
            if named and tally is None: continue
            if every is None: every = fold(" ".join([c.value for c in doc.claims] + [str(x) for c in doc.claims for x in c.a.values()]))
            gone = not any(fold(x) in every for x in {v, period(v), re.sub(r"^ISBN", "", v)} | {x for _, x in term or ()}) and not any(len(p) and all(fold(y) in every for y in p) for p in [re.findall(r"\w{3,}", period(v))] if "+*" in v)
            if tally and not ADMIN.match(tag + ("u" if rec.fmt == "um" else "")): tally("%s $%s" % (tag, c), gone)
            if gone and not named and tag[0] != "9": out[("other value: %s $%s" % (tag, c), "f%s_%s" % (tag, c))] += 1
    return out

# the loss report names a field natively, or by its own canonical name
DESCRIPTION = ("publisher", "place of publication", "printer", "distributor", "country", "statement of responsibility", "edition", "scale, projection", "numbering of serials")
CANON = {"title": ("title proper", "subtitle", "further title of the document", "end of the title (245 $r, 243 $c)", "uniform title", "variant title", "label of a variant title", "part number or title", "parallel title"), "uniform-title": ("uniform title",), "agent": ("main author (100/110; 700/710)", "other named agent", "publisher/printer heading", "copy-level agent"),
         "relator": ("function of a kept agent",), "role": ("function of a kept agent",), "agent-id": ("authority id of a kept agent", ISNI), "agent-authority": ("authority id of a kept agent", ISNI), "statement-part": DESCRIPTION,
         "date": ("date of publication", "life dates of a kept agent", "date (coded only: 008/100)"), "subject": ("subject heading (6XX)", "form/genre heading (608)", "genre (640s)", "uncontrolled index term"), "subject-id": ("authority id of a kept subject", PART_ID, GENRE_ID), "subject-element-id": ("authority id of a kept subject", PART_ID), "note": ("notes (3XX)", "contents, tracks", "abstract"),
         "identifier": ("ISBN", "ISSN", "ISMN", "EAN", "publisher number", "record number"), "digital-object": ("link to digital copy",)}
def undeclared(lost, declared, fmt):
    """lost: {(element, native field): how many values are lost}, in one record or in one file; declared: {field: number} of the loss
    report of the same. A total of a file is enough, whatever the record: that favours the converter. -> {element: values not declared}"""
    out = Counter(); pre = {"im": "intermarc/", "um": "unimarc/"}[fmt]
    for (name, k), n in lost.items(): out[name] += max(0, n - declared.get(pre + k, 0))
    for c, names in CANON.items():
        left = declared.get("canon/" + c, 0)
        for n in names: d = min(left, out[n]); out[n] -= d; left -= d
    return +out
def unsaid(lost, declared, fmt):
    """The same in one record. Its report counts a field once, however many of its values are lost: a loss is declared when its field is
    named, and how many of five authors are lost cannot be verified. -> {element: values lost of a field that is not named}"""
    pre = {"im": "intermarc/", "um": "unimarc/"}[fmt]; said = {n for c, names in CANON.items() if declared.get("canon/" + c) for n in names}
    return +sum((Counter({name: n}) for (name, k), n in lost.items() if name not in said and not declared.get(pre + k)), Counter())
