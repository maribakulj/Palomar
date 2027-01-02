"""Relations and labels: what an output says that a resource, or a value, is. A related resource is one object (MODS relatedItem, MARC 21
760-787, a labelled statement, dc:relation): all its words are those of one linking field of the source, and the relation it states is
the one of that field. A label ("Titre développé", "Trade Mark") is true only of the fields that mean it.

The relation of each source field: UNIMARC 4XX by the format (IFLA), as the BnF uses it (461 and 463 name the host of the record, 462 and
464 its parts); INTERMARC by the UNIMARC that the BnF makes of the same record."""
import re
from source import Fact, toks, norm
from text import cover, judge, verdict
from idents import labelled, part_number
import tables as T

STD = {"mods": "MODS 3.7 relatedItem@type, @otherType, @displayLabel", "marc21": "MARC 21 760-787; LoC UNIMARC to MARC 21, 4XX", "dc": "DCMES 1.1 relation: a related resource"}
# relation of the other resource to the one described: source tag, with its indicators where they decide (# is a blank)
_IM = """series 290 295 410 411 : host 290/1. 450 455/1. 460 461 470 490 : part 455/.2 455/2. 749 331 327 : supplement 421 766 768 : parent 422 761 763 772 : medium 430 451 770 775 : format 432 452 776
 : about 440 : performance 443 448 : work 744 745 : with 423 748 : reproduction 376 : continues 780/.0 : supersedes 780/.2 : merger 784 785/.8 785/.7 : continued 785/.0 : superseded 785/.2 : translated 142 765 : other 787 790 480"""
_UM = """series 225 410 411 : host 461 463 481 482 : part 462 464 327 : supplement 421 : parent 422 : with 423 : continues 430 431 : supersedes 432 433 : absorbs 434 435 : formed 436 : separated 437 : continued 440 441 : superseded 442 443
 : absorbed 444 445 : split 446 : merger 447 : changed 448 : medium 451 : format 452 : translation 453 : translated 454 : original 455 : reproduction 325 456 : other 470 488"""
def _tags(t):
    out = {}
    for name, *tags in (x.split() for x in t.split(" : ")):
        for g in tags: tag, _, ind = g.partition("/"); out.setdefault(tag, []).append((re.compile(ind or ".."), name))
    return out
TAGS = {"im": _tags(" ".join(_IM.split())), "um": _tags(" ".join(_UM.split()))}
BEFORE = {"continues", "supersedes", "absorbs", "formed", "separated"}; AFTER = {"continued", "superseded", "absorbed", "split", "merger", "changed"}
MODS = {"host": {"host"}, "series": {"series"}, "constituent": {"part", "with"}, "preceding": BEFORE, "succeeding": AFTER, "otherVersion": {"medium", "translation", "translated"}, "otherFormat": {"format", "reproduction", "original"}, "original": {"translated", "original"}}
# LoC UNIMARC to MARC 21, 4XX. The table sends 461 to 774; the BnF's 461 is the host of the record, which is MARC 21 773
MARC = {"760": {"series"}, "762": {"series"}, "765": {"translated"}, "767": {"translation"}, "770": {"supplement"}, "772": {"parent"}, "773": {"host"}, "774": {"part", "with"}, "775": {"medium"}, "776": {"format", "reproduction", "original"}, "777": {"with"}}
TURN = {"780": {"0": "continues", "1": "continues", "2": "supersedes", "3": "supersedes", "4": "formed", "5": "absorbs", "6": "absorbs", "7": "separated"}, "785": {"0": "continued", "1": "continued", "2": "superseded", "3": "superseded", "4": "absorbed", "5": "absorbed", "6": "split", "7": "merger", "8": "changed"}}
ANY = None
# the words for a relation: MODS otherType and displayLabel, MARC 21 $i, the kind of a statement, the first words of a description
WORDS = {k: set(v.split()) for v, ks in {
 "supplement": "supplement|has supplement|supplément|a pour supplément", "parent": "parent of the supplement|supplement to|supplément de|parent", "medium": "other edition in the same medium|other edition|autre édition|autre édition sur le même support",
 "format": "other edition in another medium|available in another form|additional physical form|autre édition sur un autre support", "about": "show the document is about|document about the show|document relatif au spectacle", "performance": "other performance of the same show|autre représentation du même spectacle",
 "work": "work performed|œuvre représentée|oeuvre représentée", "with": "issued with|publié avec", "part": "part|contained title|contains|constituent|contient|partie", "host": "host|in|part of|host publication statement|dans|fait partie de", "reproduction": "reproduced as|reproduit comme|reproduit par",
 "original": "reproduction of|reproduction de", "continues": "continues|continues in part|continue|suite de", "formed": "formed by the merger of|formed by the union of", "continued": "continued by|continued in part by|devient|suivi de", "supersedes": "supersedes|remplace", "superseded": "superseded by|remplacé par", "merger": "merged with or to form|merged with|merged with … to form|fusionné avec", "absorbs": "absorbed|absorbe",
 "absorbed": "absorbed by|absorbé par", "split": "split into|scindé en", "translated": "translation of|traduction de", "translation": "translated as|traduit sous le titre", "series": "series entry|series statement|collection"}.items() for k, v in [(w, v) for w in ks.split("|")]}
WORDS.update({w: ANY for w in ("related resource", "related item", "other relation", "ressource liée", "ressource en relation", "autre relation")})
def said(label): return norm(label or "").strip(" :").lower()

def relation(fmt, tag, ind):
    """The relations that a field states, of the resource it names to the one described."""
    return {name for rx, name in TAGS[fmt].get(tag, ()) if rx.fullmatch(ind)}
def linked(rec):
    """[(tag, field number, relation names, facts)]: each resource that the source relates to this one. The titles after the first, in an
    item without a collective title, are those of what was issued with it (UNIMARC 423; INTERMARC 748)."""
    out = []
    for tag, ind, subs, n in rec.fields:
        if rec.fmt == "im" and tag in ("744", "745") and not rec.performance and not (tag == "744" and rec.content & {"prm", "snd", "spw"}): names = {"titled"}        # a uniform title; on a disc, 744 is a work that is performed there
        else: names = relation(rec.fmt, tag, ind)
        fs = [Fact("link", v, tag, n, c, p) for p, (c, v) in enumerate(subs)]
        if names: out.append((tag, n, names, fs))
        elif any(f.role in ("title_same", "title_diff") for f in rec.fbyn.get(n, ())): out.append((tag, n, {"with", "part"}, fs))
        elif tag in T.LINKS[rec.fmt]: out.append((tag, n, {"unknown"}, fs))
    return out
NUMBER_WORD = {"ISSN", "ISBN"}
def words(c): return [t for v in c.a["vals"] for t in toks(v) if t not in NUMBER_WORD]
def related(rec, c, target, add, src):
    """One related resource: its words are those of one field, its relation is the one of that field."""
    std = STD.get(target, "UNIMARC 4XX, INTERMARC 4XX, 7XX: the relation of the resource"); ct = words(c); links = linked(rec)
    if not ct: return
    whole = [t for v in c.a["vals"] for t in toks(v)]; fit = [(tag, n, names) for tag, n, names, fs in links if not cover(ct, fs)[1] or not cover(whole, fs)[1]]      # a title may hold the word ISSN itself
    if not fit: unlinked(rec, c, ct, links, add, src, std); return
    own = set().union(*(names for _, _, names in fit)); raw = rec.raw(*{n for _, n, _ in fit})
    for what, ok in stated(c):
        if ok == "?": add("read", "R relation in words that the checker does not know", c, raw, std, what)
        elif ok is not ANY and not own & ok and "unknown" not in own: add("false", "R relation that is not the source's: %s given as %s" % ("/".join(sorted(own)), what), c, raw, std)
        elif ok is not ANY and not own & ok: add("read", "R relation of a linking field that the checker does not know", c, raw, std, what)
    numbers(c, add, raw, std)
    if re.search(r"(^|\s)\*\w", c.value) and any("*" in f.value for _, n, _, fs in links for f in fs if n in {x for _, x, _ in fit}): add("false", FILING, c, raw, "INTERMARC/UNIMARC (BnF): * marks where filing starts, it is not part of the title")
FILING = "A filing mark * left in a title"
def stated(c):
    """[(how the output says it, relations that it may mean)]: by the type of the element, and by its words."""
    syntax, kind, ind = c.a["rel"]; out = []
    if syntax == "mods" and kind: out.append((kind, MODS.get(kind, "?")))
    if syntax == "marc": out.append((kind + (" ind2 " + ind if kind in TURN else ""), {TURN[kind].get(ind, "none")} if kind in TURN else MARC.get(kind, ANY)))
    return out + [(w, WORDS.get(w, "?")) for w in dict.fromkeys(said(x) for x in c.a["words"] if x)]
def unlinked(rec, c, ct, links, add, src, std):
    if c.a["rel"][0] == "dc" and of_part(rec, c, ct, add, src): return
    used, left = cover(ct, [f for _, _, _, fs in links for f in fs])
    if not left: add("false", "G two related resources mixed in one", c, rec.raw(*{f.n for f in used}), std); return
    st, fs, n = judge(" ".join(c.a["vals"]), ("series", "link", "link_issn", "link_isbn") + (("url", "url_id") if c.a["rel"][0] == "dc" else ()), rec)
    if st == "ok" and all(f.role in ("url", "url_id") for f in fs): return        # dc:relation, the address of a copy
    verdict("absent" if st == "ok" else st, fs, n, c, add, src, "related resource")
def of_part(rec, c, ct, add, src):
    """dc:relation to a part that only its number names: "v. 1 : ISBN 8431305614"."""
    for f in rec.get("isbn", "pubno"):
        used, label = cover(ct, [f])
        if used and label: labelled(rec, c, [f.value], " ".join(label), add, src); return True
    return False
def numbers(c, add, raw, std):
    for kind, v in c.a.get("numbers", ()):
        v = re.sub(r"[\s-]", "", v); ok = {"issn": r"\d{7}[\dXx]", "isbn": r"(97[89])?\d{9}[\dXx]"}.get(kind)
        if ok and not re.fullmatch(ok, v) and re.fullmatch(r"[\dXx]{8,13}", v): add("false", "R number of a related resource typed %s, which is none" % kind, c, raw, std)
def in_words(v): return [(k.lower(), n) for k, n in re.findall(r"\b(ISSN|ISBN) ([\dXx-]{8,17})", v)]

# ------------------------------------------------------------ labels of other values
# label -> (INTERMARC fields, UNIMARC fields), each a pattern of tag + indicators, and the subfields after "$"; "=role" for a meaning of tables.py
_LABELS = {
 "marque|trade mark|label": ("=label", "=label"), "titre de forme|form title": ("14[03]..|743..|503..", "50[13].."),
 # what the BnF's UNIMARC of the same records says in words (307, 315, 305, 329, 304), and its codes of an object: INTERMARC 545, first the obverse, second the reverse, as their own words say
 "poids|weight": ("=weight", "none"), "dénomination|denomination": ("=denomination", "none"), "axe des coins|die axis": ("=die_axis", "none"), "légende du droit": ("545.1$a", "none"), "légende du revers": ("545.2$a", "none"), "droit": ("545.1$l", "none"), "revers": ("545.2$l", "none"), "contremarque": ("545..$c", "none"),
 "technique et support": ("285..", "none"), "matière et technique": ("286..", "none"), "fichiers": ("257..|=file_type", "230.."), "autre titre et mention de responsabilité": ("24[578]..", "200..|304..|51[0-9].."), "mention parallèle de titre ou de responsabilité": ("247..", "200..|510.."), "biographie": ("890..", "none"), "dernier numéro reçu au titre du dépôt légal": ("341..", "306.."), "filigranes|filigrane": ("308..", "307.."), "provenance": ("317..$d", "none"), "extrait de": ("385..", "none"), "numéro ou place dans l'ensemble": ("245..$v", "200..$v"), "durées": ("245..", "none"),
 "adresse transcrite|mention transcrite": ("260..$r", "21[04]..$rs"), "mention d'impression transcrite": ("270..$r", "21[04]..$rs"), "incipit": ("520..|52[24]..$t", "036..$tq"), "incipit musical": ("52[24]..", "036.."), "avis critique": ("=review", "329..$c"), "isbn erroné|canceled or invalid number": ("020..$z|=badid", "010..$z|=badid"), "issn erroné": ("022..$z", "011..$yz"), "mise à jour du titre": ("248..", "520..|304.."), "titre de regroupement|collective uniform title": ("140..", "501.."),
 "vedette de série|heading of a cartographic series": ("217..", "540.."), "titre ajouté par le catalogueur|title added by the cataloguer": ("751.[13]|75013", "540.."), "titre développé|expanded title": ("750.0", "532.."),
 "titre en forme moderne|modernized title": ("750.2", "518.."), "former title|ancien titre|titre antérieur": ("753..", "520.."), "cover title|titre de couverture": ("750.4", "512.."), "key title|titre clé": ("222..", "530.."), "abbreviated key title|titre clé abrégé": ("210..", "531.."),
 "parallel title|titre parallèle": ("247..|750.1", "510..|=parallel"), "variant title|variante du titre|autre forme de titre|titre alternatif|autre titre": ("75[0-4]..|24[78]..", "51[0-9]..|5[234].."), "electronic location|accès en ligne": ("=url|=url_id", "=url|=url_id"),
 "version statement": ("=edition", "=edition"), "dewey decimal classification": ("676..", "676.."), "universal decimal classification": ("675..", "675.."), "cadre de classement de la bibliographie nationale française": ("680..", "686.."),
 "subject heading": ("=subject", "=subject"), "uniform title|titre uniforme": ("14[145]..|741..", "500.."), "original title|titre original": ("142..|=orig_title", "454..|=orig_title"), "publisher number|issue number|numéro d'éditeur": ("=pubno", "=pubno"), "duration statement|durée": ("=duration", "=duration"), "collection": ("=series", "=series"),
 # 041 and 101, subfield by subfield: INTERMARC $c, $e, $f, $h, $i by the UNIMARC that the BnF makes of them ($c, $j, and $i for the three others); what its $b, $d, $g say is not known here
 "langue de l'original|language of the original|original language statement": ("041..$c", "101..$c"), "langue intermédiaire|langue de la traduction intermédiaire|language of the intermediate translation|language of the intermediate text": ("041..$bdg", "101..$b"), "langue du résumé|language of the summary": ("041..$bdg", "101..$d"),
 "langue des sous-titres|language of the subtitles": ("041..$e", "101..$j"), "langue du matériel d'accompagnement|language of the accompanying material": ("041..$fhi", "101..$i"), "langue du titre propre|language of the title proper": ("none", "101..$g"),
 "langue du livret|language of the libretto": ("041..$bdg", "101..$h"), "langue de la table des matières|language of the table of contents": ("041..$bdg", "101..$e"), "langue de la page de titre|language of the title page": ("none", "101..$f")}
LABELS = {k: v for ks, v in _LABELS.items() for k in ks.split("|")}
def meant(rec, label):
    """The facts of which a label is true."""
    return [f for p in LABELS[label][rec.fmt == "um"].split("|") for p, _, only in [p.partition("$")] for f in (rec.get(p[1:]) if p[0] == "=" else [Fact("labelled", x, t, n, c, k) for t, i, s, n in rec.fields if re.fullmatch(p, t + i) for k, (c, v) in enumerate(s) for x in dict.fromkeys([v] + [w for _, w in rec.fmt == "im" and T.spelled(t, c, v) or ()]) if c not in T.SKIP[rec.fmt] and (not only or c in only)])]
def label(rec, c, name, value, add, src, std=""):
    """A value and the label that the output gives to it. -> False when the label is not known here. The words must be those of one field."""
    k = said(name)
    if k not in LABELS: return False
    if k.startswith("canceled") and part_number(rec, c, add, src): return True
    right = [x for x in rec.fbyn if not cover(toks(value), [f for f in meant(rec, k) if f.n == x])[1]]
    if k.startswith(("vedette de s", "heading of a c")) and not norm(value).lower().startswith("série cart"): right = []
    if right: return True
    roles = tuple(rec.byrole); st, fs, n = judge(value, roles, rec)
    if st == "ok" and fs: add("false", "R label that is not true of the field: " + k, c, src(fs), std or "the meaning of the source field", "the field is " + "/".join(sorted({f.tag for f in fs})))
    else: verdict("partial" if st == "multi" else st, fs, n, c, add, src, "labelled value")
    return True
def own_label(rec, name, value):
    """The source's own words for it, in the field of the value (INTERMARC 750 $i, 751 $i)."""
    return any(toks(name) and not cover(toks(value), fs)[1] and any(toks(v) == toks(name) for v in [v for _, _, s, n in rec.fields if n == fs[0].n for _, v in s]) for fs in rec.fbyn.values())
