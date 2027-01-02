"""What each aspect of a fact means in each target: the elements where it may be said, and how its value is compared.

The elements are those that dev/acceptance reads off an output (`Claim.el`), named by the definition that the target's standard gives
them. "st:" is a statement of that kind (CIDOC CRM E33 with its type, Linked Art referred_to_by)."""
import re
from collections import Counter
import marc21, outputs, linkedart, rdf
import tables as T
from source import norm, toks, compact
from text import find

TITLES = ("title", "title_any", "title_main"); NOTES = ("note", "contents", "abstract", "numbering", "frequency", "audience", "statement", "holding", "physical", "edition", "file_type", "music_format", "technique", "material")
IMPRINT = ("st:Publication Statement", "st:Imprint Statement", "st:Production Statement", "st:Distribution Statement", "st:Manufacture Statement", "st:Copyright Statement", "st:Performance Statement")
DATES = ("date", "make_date", "made_date", "date_other", "prod_date", "dist_date", "copyright_date", "thing_date", "creation_date", "print_date", "perf_date")
NAMED = tuple("st:%s title" % k for k in ("Parallel", "Variant", "Expanded", "Key", "Abbreviated key")) + ("st:Uniform Title",)
RELATED = tuple("st:" + k for k in ("Continues", "Continued by", "Other edition in another medium", "Other edition in the same medium", "Host Publication Statement", "Series Entry", "Work performed"))
PUBLISHED = ("publisher", "maker"); PLACES = ("place", "make_place")
# aspect: (elements, comparison). starts: the value opens the claim; has: it stands in it, word for word; is: it is the whole of it.
ASPECTS = {
 "titre": (TITLES, "starts"), "complément du titre": (TITLES + ("subtitle", "title_alt", "uniform"), "has"), "partie": (TITLES + ("subtitle", "part", "title_alt"), "has"),
 "autre titre": (TITLES + ("subtitle", "title_alt", "uniform", "note", "related", "contents") + NAMED, "has"), "titre uniforme": (TITLES + ("title_alt", "uniform", "st:Uniform Title"), "has"), "titre original": (TITLES + ("title_alt", "uniform", "related", "note", "st:Translation of"), "has"),
 "responsabilité": (TITLES + ("resp", "note", "st:Statement of Responsibility"), "has"), "texte affiché": (None, "strict"),
 "auteur principal": (("agent",), "main"), "intervenant": (("agent",), "function"), "ancien possesseur": (("agent",), "owner"), "personne": (("agent",), "person"),
 "éditeur": (PUBLISHED + ("st:Publication Statement",), "is"), "lieu d'édition": (PLACES + ("st:Publication Statement",), "is"), "date d'édition": (DATES + IMPRINT, "has"), "date": (DATES + IMPRINT + TITLES + ("numbering",), "has"), "date de fabrication": (DATES + IMPRINT, "has"), "année de notre ère": (DATES + ("date008", "date_bound"), "year"),
 "adresse transcrite": (PUBLISHED + PLACES + ("producer", "object_maker", "made_by") + IMPRINT, "has"), "publié par": (None, "publication"), "distribué par": (None, "distribution"),
 "distributeur": (("distributor", "st:Distribution Statement", "st:Publication Statement"), "is"), "imprimeur": (("printer", "made_by", "st:Manufacture Statement", "st:Publication Statement"), "is"), "lieu d'impression": (("print_place", "made_place"), "is"),
 "représentation": (("perf_place", "perf_date", "given"), "has"), "langue": (("lang", "st:Language Statement"), "language"), "langue originale": (("lang_orig", "st:Language of the Original"), "language"), "type": (None, "type"),
 "ISBN": (("isbn",), "number"), "ISBN valide": (("isbn",), "valid"), "ISSN": (("issn",), "number"), "ISMN": (("id", "pubno", "ismn"), "number"), "EAN": (("id", "pubno", "ean"), "number"), "identifiant": (None, "has"), "référence commerciale": (("pubno", "id", "component"), "has"), "numéro de disque": (("pubno",), "sound"),
 "étendue": (("extent", "file_type", "st:Physical Statement", "st:Material Specific Statement"), "has"), "dimensions": (("extent", "dims", "st:Physical Statement"), "has"), "note": (None, "has"), "résumé": (("abstract",), "summary"),
 "collection": (("series", "related", "st:Series Statement", "st:Series Entry"), "has"), "sujet": (("subject", "subject_element", "place_subject", "index", "st:Index Term"), "words"), "genre": (("genre", "subject", "subject_element", "type", "st:Genre or Form Term"), "has"),
 "notice liée": (("related", "series") + RELATED, "has"), "adresse web": (("url", "st:Electronic Location"), "has"), "classement": (("class", "subject", "st:Classification", "st:Dewey Decimal Classification"), "has"), "mention d'édition": (("edition", "st:Edition Statement"), "has"),
 "numérotation": (("numbering", "st:Numbering Statement", "st:Material Specific Statement"), "has"), "échelle": (("carto_math", "st:Material Specific Statement"), "has")}
# What a target has no element for, by its standard: there the fact must be said in some other words, or declared lost. Dublin Core: DCMES 1.1.
NO_ELEMENT = {"dc": {"lieu d'édition", "adresse transcrite", "publié par", "distribué par", "imprimeur", "lieu d'impression", "responsabilité", "mention d'édition", "numérotation", "échelle", "langue originale", "ancien possesseur", "classement"}}
# Where one target says the same thing by a wider element. DCMES: publisher is "an entity responsible for making the resource available", description "may include an
# abstract, a table of contents", relation names any related resource, and an identifier has no type. MODS publisher and MARC 21 260 $b name distributors too; MARC 21 gives a date that the source codes in 008/07-14, which makes up for no date of the imprint. MODS form
# and MARC 21 256 hold the kind of an electronic file. CIDOC CRM P3 and the Getty's Description are notes of any kind. CIDOC CRM E42 and Linked Art Identifier may have no type.
UNTYPED = {(t, a): ("id",) for t in ("dc", "ntriples", "linked-art") for a in ("ISBN", "ISSN")}
WIDER = {**UNTYPED, **{(t, "résumé"): ("note",) for t in ("dc", "ntriples", "linked-art")}, **{(t, "distributeur"): ("publisher",) for t in ("dc", "mods", "marc21")}, ("dc", "étendue"): ("note",), ("dc", "référence commerciale"): ("note",),
         ("dc", "collection"): ("note",), ("dc", "adresse web"): ("id", "related"), ("dc", "titre uniforme"): ("note",), ("mods", "étendue"): ("form",),
         **{("marc21", a): ("date008",) for a in ("date d'édition", "date")}, **{(t, "date d'édition"): ("st:Date of Publication or Production",) for t in ("ntriples", "linked-art")}}
GRAPH = ("ntriples", "linked-art")

# ---------------------------------------------------------------- the type of the resource, in the terms of each target
WORD = {"texte": r"text", "manuscrit": r"text|manuscri", "musique notée": r"music|musique|partition|notated", "carte": r"carto|map\b|carte", "image fixe": r"image|still|photo|dessin|estampe", "image animée": r"moving|anim|video|vidéo|film", "son parlé": r"sound|sonore|spoken|parole",
        "ressource électronique": r"électronique|software|interactive|computer|multim|dataset|programme", "objet": r"objet|object|physical|artefact|monnaie|medal|coin|tridimension", "spectacle": r"spectacle|event|performance|représentation"}
MODS_TYPE = {"texte": {"text"}, "manuscrit": {"text"}, "musique notée": {"notated music"}, "carte": {"cartographic"}, "image fixe": {"still image"}, "image animée": {"moving image"}, "son parlé": {"sound recording-nonmusical", "sound recording"}, "ressource électronique": {"software, multimedia"}, "objet": {"three dimensional object"}}
LEADER6 = {"texte": "a", "manuscrit": "t", "musique notée": "cd", "carte": "ef", "image fixe": "k", "image animée": "g", "son parlé": "i", "ressource électronique": "m", "objet": "r"}
LA_TYPE = {"texte": {"LinguisticObject"}, "manuscrit": {"LinguisticObject", "HumanMadeObject"}, "carte": {"VisualItem"}, "image fixe": {"VisualItem", "HumanMadeObject"}, "image animée": {"VisualItem"}, "objet": {"HumanMadeObject"}, "spectacle": {"Activity", "Event"}}
def typed(doc, kind, target):
    have = [c for c in doc.claims if c.el in ("type", "genre", "gmd", "form", "statement", "rdacontent", "physical", "file_type", "note")]
    if target == "mods" and kind in MODS_TYPE: return any(c.el == "type" and c.value.lower() in MODS_TYPE[kind] for c in doc.claims)
    if target == "marc21": return any(c.el == "ldr06" and c.value in LEADER6[kind] for c in doc.claims)
    if target == "linked-art" and kind in LA_TYPE: return any(c.el == "la_type" and c.value in LA_TYPE[kind] for c in doc.claims)
    if target == "ntriples" and kind == "spectacle": return doc.show
    return any(re.search(WORD[kind], c.value, re.I) for c in have)

# ---------------------------------------------------------------- languages: the code, or a name of it
TONGUE = {"fre": "fra fre français french", "eng": "eng anglais english", "ger": "deu ger allemand german", "ara": "ara arabe arabic", "jpn": "jpn japonais japanese", "ita": "ita italien italian", "pol": "pol polonais polish", "lat": "lat latin", "mul": "mul multilingue multiple languages plusieurs langues"}
def language(value, want):
    v = value.lower().rsplit("/", 1)[-1]
    known = TONGUE.get(want, want).split(); return v in known or toks(v) and set(toks(v)) <= set(known)

# ---------------------------------------------------------------- agents
def named(c, name):
    """Is this claim that name? Every word of it, whatever the order; a claim may add what tells him from another (a date, a title)."""
    return not Counter(x.lower() for x in toks(name)) - Counter(x.lower() for x in toks(c.a.get("name") or c.value))
def has_function(c, fmt, codes):
    a = c.a; said = set(a.get("fcodes", [])) | {k for _, k in a.get("listed", [])} | set(a.get("texts", []))
    return any(k in said or set(a.get("codes", [])) & (T.rel_ok(fmt, k) or set()) or any(k in T.LABEL[fmt].get(T.label_key(t), ()) for t in a.get("texts", [])) for k in codes)
def is_main(c): return c.a.get("as_") == "creator" or c.a.get("lvl") in ("work", "expression") and c.a.get("direct")
def owner(c, fmt): return has_function(c, fmt, T.COPY_CODES[fmt])

def readings(path, target, ark):
    """The one record of an output file, as the claims it makes; None when it is not there."""
    if target == "ntriples":
        g, bad = rdf.nt(path); docs = rdf.docs(rdf.Graph(g))
        if bad: raise ValueError("%s: %s" % (path, bad[0]))
    else: docs = {"dc": outputs.dc, "mods": outputs.mods, "marc21": marc21.marc21, "linked-art": linkedart.read}[target](path)
    docs = [d for d in docs if d.ark == ark]
    return docs[0] if docs else None
def pool(doc, f, target):
    els = ASPECTS[f.aspect][0]
    if els is None: return list(doc.claims)
    els += WIDER.get((target, f.aspect), ()) if f.kind != "jamais" or (target, f.aspect) in UNTYPED else ()
    kinds = [e[3:] for e in els if e.startswith("st:")]
    if f.kind == "jamais" and f.aspect in ("éditeur", "date d'édition", "lieu d'édition", "imprimeur", "lieu d'impression", "distributeur"): kinds = []      # a statement transcribes the words of the document, whatever they are: it names nobody
    return [c for c in doc.claims if c.el in els and not (c.el == "date008" and f.kind == "dit" and "008" not in f.zones["im"]) or kinds and set(c.a.get("kinds") or ()) & set(kinds)]
def given(doc):
    """What is said of the performance that the record describes: a place or a date of it, or words opened by "Représentation"."""
    return [c for c in doc.claims if c.el in ("perf_place", "perf_date", "place", "date_other") or c.el in ("note", "statement", "date") and (re.match(r"représentations?\b", c.value, re.I) or "Performance Statement" in (c.a.get("kinds") or ()) or c.el == "date")]
def codes_of(f, fmt): return f.zones[fmt].split()[2:] if len(f.zones[fmt].split()) > 2 else []
def issued(doc, kind, value):
    """One act of publishing, or of distributing, that joins this name and this place."""
    name, place = value.split(" @ "); ok = {"publication": ("publication", None), "distribution": ("distribution", None)}[kind]
    def words(e, k): return [v for c, v in e["items"] if c == k] if "items" in e else e.get(k, [])
    return any(e["kind"] in ok and any(find(toks(v), toks(name)) >= 0 for v in words(e, "name")) and any(toks(v) == toks(place) for v in words(e, "place")) for e in doc.events)
def hits(f, fmt, target, doc):
    """The claims that state the value of a fact with the meaning of its aspect."""
    how = ASPECTS[f.aspect][1]; v, t = f.value, toks(f.value); every = v == "*"; cs = given(doc) if f.aspect == "représentation" else pool(doc, f, target)
    if how == "type": return [v] if (any(c.el == "type" and norm(v) == c.value for c in doc.claims) if f.kind == "jamais" else typed(doc, v, target)) else []
    if how in ("publication", "distribution"): return [v] if issued(doc, how, v) else []
    if how == "main": return [c for c in cs if c.el == "agent" and (is_main(c) if f.kind == "jamais" or target not in GRAPH else True) and (every or named(c, v))]
    if how == "owner": return [c for c in doc.claims if c.el == "agent" and named(c, v) and owner(c, fmt) or c.el in ("note", "statement", "holding") and re.match(r"(ancien )?possesseur", c.value, re.I) and named(c, v)]
    if how == "person": return [c for c in cs if named(c, v) and c.a.get("kind") == "personal"]
    if how == "function":
        name = v.split(" : ")[0]; k = codes_of(f, fmt); like = doc.claims if target in GRAPH else cs
        return [c for c in like if c.el == "agent" and named(c, name) and (target == "dc" or has_function(c, fmt, k)) or c.el in (PUBLISHED if T.level(fmt, k[0]) == "manifestation" and k[0] not in ("3060", "610") else ("printer", "made_by") if k[0] in ("3060", "610") else ()) and named(c, name)]
    if how == "strict": return [c for c in cs if norm(v) in norm(c.a.get("raw") or c.value)]
    if every: return cs
    if how == "language": return [c for c in cs if language(c.value, v)]
    if how in ("number", "valid"): return [c for c in cs if compact(c.value) == compact(v) and not (how == "valid" and c.a.get("invalid"))]
    if how == "sound": return [c for c in cs if find(toks(c.value), t) >= 0 and (c.a.get("ind") or "")[:1] in ("0", "1")]
    if how == "summary": return [c for c in cs if find(toks(c.value), t) >= 0 and not (f.kind == "jamais" and (c.a.get("ind") or "")[:1] == "1")]
    if how == "year": return [c for c in cs if bare_year(c.value, v, c.el)]
    if how == "starts": return [c for c in cs if find(toks(c.value), t) == 0]
    if how == "is":      # a name is the whole of an entity; a transcription, and a statement, hold it among other words
        whole = lambda c: f.kind == "jamais" or target in GRAPH and c.el != "statement"
        return [c for c in cs if (toks(c.value) == t if whole(c) else find(toks(c.value), t) >= 0)]
    if how == "words": return [c for c in cs if not Counter(t) - Counter(toks(c.value))]
    if re.fullmatch(r"\d{4}-?\d\d-?\d\d", v): return [c for c in cs if v.replace("-", "") in re.sub(r"(?<=\d)-(?=\d\d)", "", str(c.value))]      # a full date, with its hyphens or without
    return [c for c in cs if (v in (c.value[1:5], c.value[5:9]) if c.el == "date008" else find(toks(c.value), t) >= 0)]
def bare_year(s, year, el):
    """This year, with nothing that says it is before our era."""
    if re.search(r"av\.|a\. ?J|B\.?C|avant", s, re.I): return False
    if el == "date008": return year in (s[1:5], s[5:9]) and s[:1] != "b"
    return any(m.group(1) != "-" and m.group(2).lstrip("0") == year.lstrip("0") for m in re.finditer(r"(^|[^\d])(\d{3,4})(?!\d)", s))

def mark_kept(f, target, c):
    """Does this claim keep what makes the value doubtful: its brackets, its dots, "ca", "cop."? MODS may say it by an attribute."""
    raw = norm(c.a.get("raw") or c.value)
    return norm(f.value) in raw or f.value[:1] == "[" and (raw[:1] == "[" or c.a.get("supplied") == "yes" or c.a.get("doubt") in ("inferred", "questionable", "approximate")) or f.value.startswith("cop.") and c.el == "copyright_date"
def declared(f, fmt, lost):
    """The loss report of the record names the field of the fact."""
    tag, *rest = f.zones[fmt].split(); base = {"im": "intermarc", "um": "unimarc"}[fmt] + "/f" + tag; code = rest[0][1:] if rest else ""
    return (base + "_" + code if code else base) in lost or base in lost
def somewhere(f, doc):
    """Said at all, in whatever element."""
    v = f.value.split(" : ")[0].split(" @ ")[0]
    return any(not Counter(toks(v)) - Counter(toks(" ".join([str(c.value), str(c.a.get("name") or "")]))) for c in doc.claims)
def judge(f, fmt, target, doc, lost, proper=""):
    """None when the output respects the fact; else what is wrong, in a few words."""
    found = hits(f, fmt, target, doc)
    if f.kind == "jamais":
        if f.aspect == "complément du titre": found = [c for c in found if c.el == "subtitle" and toks(c.a.get("of") or "") == toks(proper)]      # MODS: subTitle completes the title of its own titleInfo
        return "says it: %s" % "; ".join(sorted({(c if isinstance(c, str) else "%s = %s" % (c.path, str(c.value)[:80])) for c in found})[:3]) if found else None
    if f.kind == "dit" and found: return None
    here, told = somewhere(f, doc), declared(f, fmt, lost)
    if f.kind == "signale" or f.aspect in NO_ELEMENT.get(target, ()): return None if here or told else "lost, and not declared"
    if f.kind == "doute":
        if not found: return "not said, loss declared" if told else "not said, and not declared lost"
        return None if any(mark_kept(f, target, c) for c in found) else "the mark of doubt is gone: %s" % "; ".join(sorted({str(c.value)[:60] for c in found})[:2])
    return "said, but with another meaning" + ("" if told else ", and not declared lost") if here else "not said, loss declared" if told else "not said, and not declared lost"
