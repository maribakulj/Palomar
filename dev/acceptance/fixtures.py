"""Invented records and their correct outputs, written by hand from the standards: what selftest.py breaks one error at a time.

INTERMARC: BOOK (author, translator, illustrator, former owner, printer, compound subject, free term, series), CORP (corporate
author), FILM (director, composer, a distributor beside the publisher), SHOW (a performance), TWO (two publishers, a trade mark).
UNIMARC: COPY (two publishers, a copy note, a free term, a film title). The graph outputs, RDF and Linked Art, are both written from
one description of what they must say (GRAPH_IM, GRAPH_UM)."""
import json
import tables as T
BOOK, CORP, FILM, SHOW, TWO, COPY = ("cb99000001b", "cb99000002c", "cb99000003d", "cb99000004f", "cb99000005g", "cb99000006h")
NO = lambda ark: "FRBNF9900000%s0000001" % ark[9]
ISNI, ISNI2 = "0000000121467564", "0000000080687439"

# ------------------------------------------------------------ the source
def rec(ark, c8, fields, fmt="INTERMARC", leader="00000n6 m 22000271  45a "):
    fs = "".join('<mxc:datafield tag="%s" ind1="%s" ind2="%s">%s</mxc:datafield>' % (t, i[0], i[1], "".join('<mxc:subfield code="%s">%s</mxc:subfield>' % x for x in s)) for t, i, s in fields)
    return '<mxc:record id="ark:/12148/%s" format="%s" type="Bibliographic"><mxc:leader>%s</mxc:leader><mxc:controlfield tag="001">%s</mxc:controlfield><mxc:controlfield tag="003">http://catalogue.bnf.fr/ark:/12148/%s</mxc:controlfield>%s%s</mxc:record>' % (ark, fmt, leader, NO(ark), ark, c8 and '<mxc:controlfield tag="008">%s</mxc:controlfield>' % c8, fs)
wrap = lambda rs: '<mxc:collection xmlns:mxc="info:lc/xmlns/marcxchange-v2">%s</mxc:collection>' % "".join(rs)
def f(tag, ind="  ", **k): return (tag, ind, [(c.strip("_"), v) for c, v in k.items()])
def p(tag, no, a, m, code, d=None, isni=None, ind="  "): return (tag, ind, [x for x in (("3", no), ("1", isni and "ISNI" + isni), ("a", a), ("m", m), ("d", d), ("4", code)) if x[1]])
IM = wrap([
  rec(BOOK, "010101s 1987                 frfre     b  001 ", [
    f("020", a="2-07-037924-8"), f("041", a="fre", c="eng"), f("051", a="txt", b="n"), p("100", "11111111", "Drêve", "Élodie", "0070", "1901-1977", ISNI),
    ("145", " 3", [("3", "22222222"), ("a", "The salt harbour"), ("m", "français")]),
    f("245", "1 ", a="Le *port de sel", d="Texte imprimé", e="récit d'une traversée", h="2", i="L'hiver", f="Élodie Drêve", g="trad. par Paul Quenneville"),
    f("260", a="Lyon", c="Éditions du Môle", d="1987"), f("270", a="Dijon", c="Impr. Vauquelin", d="1988"), f("280", a="212 p.", c="ill.", d="21 cm"), f("295", "1 ", a="Rives", v="12"),
    f("300", a="Bibliogr. p. 209. Index des lieux"), ("606", "  ", [("3", "33333333"), ("a", "Marais salants"), ("3", "33333334"), ("y", "Bretagne"), ("3", "33333335"), ("z", "+* 1800......- 1899......+:19e siècle:")]),
    ("600", "  ", [("3", "44444444"), ("a", "Kerbrat"), ("m", "Yann"), ("d", "1820-1890")]), f("619", a="Paludiers"),
    p("700", "55555555", "Quenneville", "Paul", "0680", "1930-2001"), p("700", "66666666", "Ostrowski", "Hanna", "0440", isni=ISNI2), p("700", "88888888", "Bellegarde", "Luc", "4010")]),
  rec(CORP, "010101s 1992                 frfre     b  001 ", [
    f("051", a="txt", b="n"), ("110", "  ", [("3", "99999999"), ("a", "Société des hydrographes"), ("b", "Section de Nantes"), ("4", "0070")]), ("606", "  ", [("3", "33333336"), ("a", "Océanographie")]),
    f("245", "1 ", a="Annuaire des marées", d="Texte imprimé"), f("260", a="Nantes", c="Presses de l'estuaire", d="1992"), f("280", a="96 p.", d="30 cm")]),
  rec(FILM, "010101s 1994                 frfre     b  001 ", [
    f("051", a="tdi", b="v"), f("245", "1 ", a="Les digues", d="Images animées", f="Jean Vernet, réal."), ("260", "  ", [("a", "Marseille"), ("c", "Films du Cap [prod.]"), ("c", "Studio Nord [distrib.]"), ("d", "1994")]),
    f("280", a="1 cass. vidéo (52 min)"), p("700", "12121212", "Vernet", "Jean", "0610"), p("700", "13131313", "Astruc", "Solange", "0220", "19..-....")]),
  rec(SHOW, "010101s 1985                 frfre     b  001 ", [
    f("245", "1 ", a="Volte-face", d="Spectacle"), f("265", a="Paris", c="Petit-Théâtre", d="19850306"), f("300", a="Texte en vers"), p("700", "14141414", "Volat", "Gérard", "1010")], leader="00381c66v 22000271h 45v "),
  rec(TWO, "010101m 1961 1962            frfre     b  001 ", [
    f("051", a="txt", b="n"), p("100", "15151515", "Lormel", "Anne", "0070", "1856-19.."), f("245", "1 ", a="Carnets de route", d="Texte imprimé", f="Anne Lormel"),
    ("260", "  ", [("a", "Metz"), ("c", "Alpha"), ("d", "1961"), ("a", "Nancy"), ("c", "Beta"), ("d", "1962")]), f("280", a="2 vol."), f("723", "  ", a="Carthame")])])
UM = wrap([rec(COPY, "", [
    f("010", z="2-07-037924-7"), ("100", "  ", [("a", "20010101m19611962    m  y0frey50      ba")]), f("101", "1 ", a="fre", c="eng"), f("102", a="FR"), f("181", "  ", c="txt", _2="rdacontent"),
    f("200", "1 ", a="Les sables", e="roman", f="Marc Oriel"), ("210", "  ", [("a", "Metz"), ("c", "Alpha"), ("d", "1961"), ("a", "Nancy"), ("c", "Beta"), ("d", "1962")]), f("215", a="310 p."),
    f("300", a="Texte abrégé"), f("316", _5="FR-751131010:1", a="Exemplaire annoté par l'auteur"), ("606", "  ", [("3", "33333337"), ("a", "Dunes"), ("2", "rameau")]), f("610", "0 ", a="Oyats"),
    ("700", " |", [("3", "16161616"), ("o", "ISNI" + ISNI), ("a", "Oriel"), ("b", "Marc"), ("f", "1920-1999"), ("4", "070")]), ("702", " |", [("3", "17171717"), ("a", "Tessier"), ("b", "Anne"), ("4", "730")])], "UNIMARC", "00000cam  22002771  450 ")])

# ------------------------------------------------------------ Dublin Core
def dc(**k): return "<metadata>" + "".join("<dc:%s>%s</dc:%s>\n" % (e, v, e) for e, vs in k.items() for v in ([vs] if isinstance(vs, str) else vs)) + "</metadata>"
def dc_doc(*rs): return '<collection xmlns:dc="http://purl.org/dc/elements/1.1/">%s</collection>' % "".join(rs)
ids = lambda a, *more: ["ark:/12148/" + a, NO(a), *more]
DC_IM = dc_doc(
  dc(title="Le port de sel : récit d'une traversée. 2, L'hiver", creator="Drêve, Élodie (1901-1977)", contributor=["Quenneville, Paul", "Ostrowski, Hanna"], publisher="Éditions du Môle", date=["1987", "1988"], language="fre",
     format="212 p. : ill. ; 21 cm", subject=["Marais salants -- Bretagne -- 19e siècle", "Kerbrat, Yann (1820-1890)", "Paludiers"], description=["Bibliogr. p. 209. Index des lieux", "Collection : Rives ; 12"], identifier=ids(BOOK, "ISBN 2-07-037924-8"), type=["text", "Texte imprimé"]),
  dc(title="Annuaire des marées", creator="Société des hydrographes. Section de Nantes", publisher="Presses de l'estuaire", date="1992", language="fre", format="96 p. ; 30 cm", subject="Océanographie", identifier=ids(CORP), type="text"),
  dc(title="Les digues", contributor=["Vernet, Jean", "Astruc, Solange"], publisher=["Films du Cap", "Studio Nord"], date="1994", language="fre", format="1 cass. vidéo (52 min)", identifier=ids(FILM), type="Images animées"),
  dc(title="Volte-face", contributor="Volat, Gérard", language="fre", description="Texte en vers", identifier=ids(SHOW), type="Spectacle"),
  dc(title="Carnets de route", creator="Lormel, Anne (1856-19..)", publisher=["Alpha", "Beta"], date=["1961", "1962"], language="fre", format="2 vol.", identifier=ids(TWO), type="text"))
DC_UM = dc_doc(dc(title="Les sables : roman", creator="Oriel, Marc (1920-1999)", contributor="Tessier, Anne", publisher=["Alpha", "Beta"], date=["1961", "1962"], language="fre", format="310 p.", subject=["Dunes", "Oyats"], description="Texte abrégé", identifier=ids(COPY), type="text"))

# ------------------------------------------------------------ MODS 3.7
def name(kind, n, role, date="", usage=""): return '<name type="%s"%s><namePart>%s</namePart>%s<role><roleTerm type="code" authority="marcrelator">%s</roleTerm></role></name>' % (kind, usage and ' usage="primary"', n, date and '<namePart type="date">%s</namePart>' % date, role)
def origin(place, pub, date, ev=""): return "<originInfo%s>%s<publisher>%s</publisher><dateIssued>%s</dateIssued></originInfo>" % (ev and ' eventType="%s"' % ev, place and '<place><placeTerm type="text">%s</placeTerm></place>' % place, pub, date)
def mods(ark, *xs): return '<mods version="3.7">%s<language><languageTerm type="code" authority="iso639-2b">fre</languageTerm></language><identifier type="ark">ark:/12148/%s</identifier></mods>\n' % ("".join(xs), ark)
def mods_doc(*rs): return '<modsCollection xmlns="http://www.loc.gov/mods/v3">%s</modsCollection>' % "".join(rs)
TI = lambda t, more="": "<titleInfo><title>%s</title>%s</titleInfo>" % (t, more)
MODS_IM = mods_doc(
  mods(BOOK, "<titleInfo><nonSort>Le</nonSort><title>port de sel</title><subTitle>récit d'une traversée</subTitle><partNumber>2</partNumber><partName>L'hiver</partName></titleInfo>", '<titleInfo type="uniform"><title>The salt harbour</title></titleInfo>',
    name("personal", "Drêve, Élodie", "aut", "1901-1977", 1), name("personal", "Quenneville, Paul", "trl"), name("personal", "Ostrowski, Hanna", "ill"), "<typeOfResource>text</typeOfResource>", origin("Lyon", "Éditions du Môle", "1987"),
    "<physicalDescription><extent>212 p. : ill. ; 21 cm</extent></physicalDescription><note>Bibliogr. p. 209. Index des lieux</note>", '<subject authority="rameau"><topic>Marais salants</topic><geographic>Bretagne</geographic><temporal>19e siècle</temporal></subject><subject><topic>Paludiers</topic></subject>',
    '<relatedItem type="series"><titleInfo><title>Rives</title><partNumber>12</partNumber></titleInfo></relatedItem><identifier type="isbn">2070379248</identifier>'),
  mods(CORP, TI("Annuaire des marées"), name("corporate", "Société des hydrographes. Section de Nantes", "aut"), origin("Nantes", "Presses de l'estuaire", "1992")),
  mods(FILM, TI("Les digues"), name("personal", "Vernet, Jean", "fmd"), name("personal", "Astruc, Solange", "cmp"), origin("Marseille", "Films du Cap", "1994", "publication"), "<originInfo eventType=\"distribution\"><publisher>Studio Nord</publisher></originInfo>"),
  mods(SHOW, TI("Volte-face"), name("personal", "Volat, Gérard", "act"), "<note>Texte en vers</note>"),
  mods(TWO, TI("Carnets de route"), name("personal", "Lormel, Anne", "aut", "1856-19..", 1), origin("Metz", "Alpha", "1961"), origin("Nancy", "Beta", "1962")))
MODS_UM = mods_doc(mods(COPY, TI("Les sables", "<subTitle>roman</subTitle>"), name("personal", "Oriel, Marc", "aut", "1920-1999", 1), name("personal", "Tessier, Anne", "trl"), origin("Metz", "Alpha", "1961"), origin("Nancy", "Beta", "1962"), "<note>Texte abrégé</note>", '<subject authority="rameau"><topic>Dunes</topic></subject><subject><topic>Oyats</topic></subject>'))

# ------------------------------------------------------------ MARC 21
def c008(t, d1, d2="    ", country="fr "): return ("010101" + t + d1 + d2 + country).ljust(35).ljust(35, " ") + "fre c"
def m21(ark, kind, c8, *df):
    fs = [f("040", a="FrPBN", b="fre", c="FrPBN"), ("035", "  ", [("a", "(FrPBN)" + NO(ark))]), ("024", "7 ", [("a", "ark:/12148/" + ark), ("2", "ark")]), *df]
    return '<record><leader>00000%s a2200000uu 4500</leader>%s%s</record>\n' % (kind, "".join('<controlfield tag="%s">%s</controlfield>' % x for x in (("001", NO(ark)), ("003", "FrPBN"), ("005", "20010101000000.0"), ("008", c8))),
      "".join('<datafield tag="%s" ind1="%s" ind2="%s">%s</datafield>\n' % (t, i[0], i[1], "".join('<subfield code="%s">%s</subfield>' % x for x in s)) for t, i, s in fs))
def m21_doc(*rs): return '<collection xmlns="http://www.loc.gov/MARC21/slim">%s</collection>' % "".join(rs)
def nm(tag, a, rel, no=None, d=None, ind="1 "): return (tag, ind, [x for x in (("a", a), ("d", d), ("4", rel), ("0", no and "(FrPBN)" + no)) if x[1]])
MARC_IM = m21_doc(
  m21(BOOK, "nam", c008("s", "1987"), f("020", a="2070379248"), f("041", "1 ", a="fre", h="eng"), nm("100", "Drêve, Élodie", "aut", "11111111", "1901-1977"), f("240", "10", a="The salt harbour"),
    f("245", "13", a="Le port de sel", b="récit d'une traversée", n="2", p="L'hiver", c="Élodie Drêve ; trad. par Paul Quenneville"), f("260", a="Lyon", b="Éditions du Môle", c="1987", e="Dijon", f="Impr. Vauquelin", g="1988"), f("300", a="212 p.", b="ill.", c="21 cm"),
    f("490", "0 ", a="Rives", v="12"), f("500", a="Bibliogr. p. 209. Index des lieux"), ("600", "17", [("a", "Kerbrat, Yann"), ("d", "1820-1890"), ("2", "ram"), ("0", "(FrPBN)44444444")]),
    f("650", " 7", a="Marais salants", z="Bretagne", y="19e siècle", _2="ram"), f("653", a="Paludiers"), nm("700", "Quenneville, Paul", "trl", "55555555"), nm("700", "Ostrowski, Hanna", "ill"), nm("700", "Bellegarde, Luc", "fmo")),
  m21(CORP, "nam", c008("s", "1992"), ("110", "2 ", [("a", "Société des hydrographes"), ("b", "Section de Nantes"), ("4", "aut")]), f("245", "10", a="Annuaire des marées"), f("260", a="Nantes", b="Presses de l'estuaire", c="1992"), ("650", " 7", [("a", "Océanographie"), ("2", "ram"), ("0", "(FrPBN)33333336")])),
  m21(FILM, "ngm", c008("s", "1994"), f("245", "00", a="Les digues"), f("264", " 1", a="Marseille", b="Films du Cap", c="1994"), f("264", " 2", b="Studio Nord"), nm("700", "Vernet, Jean", "fmd", "12121212"), nm("700", "Astruc, Solange", "cmp", "13131313")),
  m21(TWO, "nam", c008("m", "1961", "1962"), nm("100", "Lormel, Anne", "aut", "15151515", "1856-19.."), f("245", "10", a="Carnets de route", c="Anne Lormel"), ("260", "  ", [("a", "Metz"), ("b", "Alpha"), ("c", "1961"), ("a", "Nancy"), ("b", "Beta"), ("c", "1962")]), f("300", a="2 vol.")))
MARC_UM = m21_doc(m21(COPY, "nam", c008("m", "1961", "1962"), f("020", z="2-07-037924-7"), f("041", "1 ", a="fre", h="eng"), nm("100", "Oriel, Marc", "aut", "16161616", "1920-1999"), f("245", "10", a="Les sables", b="roman", c="Marc Oriel"),
    ("260", "  ", [("a", "Metz"), ("b", "Alpha"), ("c", "1961"), ("a", "Nancy"), ("b", "Beta"), ("c", "1962")]), f("300", a="310 p."), f("500", a="Texte abrégé"), ("650", " 7", [("a", "Dunes"), ("2", "ram"), ("0", "(FrPBN)33333337")]), f("653", a="Oyats"), nm("700", "Tessier, Anne", "trl", "17171717")))

# ------------------------------------------------------------ what the graph outputs say, once for RDF and Linked Art
def person(n, no, life=None, birth=None, death=None, isni=None, cls="E21_Person"): return {"name": n, "no": no, "life": life, "birth": birth, "death": death, "isni": isni, "cls": cls}
def say(title, **k): return {"title": title, "class": "LinguisticObject", "titles": [], "statements": [], "notes": [], "uniform": None, "about": [], "lang": "fre", "work": [], "text": [], "parts": [], "events": [], "assigned": [], "show": None, "isbn": None, **k}
def graph_im(): return {
  "agents": {"dreve": person("Drêve, Élodie", "11111111", "1901-1977", "1901", "1977", ISNI), "quen": person("Quenneville, Paul", "55555555", "1930-2001", "1930", "2001"), "ostr": person("Ostrowski, Hanna", "66666666", isni=ISNI2), "bell": person("Bellegarde, Luc", "88888888"),
             "soc": person("Société des hydrographes. Section de Nantes", "99999999", cls="E74_Group"), "vern": person("Vernet, Jean", "12121212"), "astr": person("Astruc, Solange", "13131313", "19..-...."), "volat": person("Volat, Gérard", "14141414"), "lorm": person("Lormel, Anne", "15151515", "1856-19..", "1856")},
  BOOK: say("Le port de sel", titles=["Le port de sel : récit d'une traversée. 2, L'hiver"], uniform="The salt harbour", isbn="2070379248", work=["dreve"], text=["dreve"], parts=[("quen", "Traducteur", "0680"), ("ostr", "Illustrateur", "0440")], assigned=[("bell", "Ancien possesseur", "4010")],
    about=[("E55_Type", "Marais salants -- Bretagne -- 19e siècle", None, "rameau"), ("E21_Person", "Kerbrat, Yann (1820-1890)", "44444444", "rameau"), ("E55_Type", "Paludiers", None, None)], notes=["Bibliogr. p. 209. Index des lieux"],
    statements=[("Statement of Responsibility", "Élodie Drêve ; trad. par Paul Quenneville"), ("Physical Statement", "212 p. : ill. ; 21 cm"), ("Publication Statement", "Lyon : Éditions du Môle, 1987"), ("Series Statement", "Rives ; 12")],
    events=[("F30", "Éditions du Môle", "Lyon", "1987"), ("F32", "Impr. Vauquelin", "Dijon", "1988")]),
  CORP: say("Annuaire des marées", work=["soc"], text=["soc"], events=[("F30", "Presses de l'estuaire", "Nantes", "1992")], about=[("E55_Type", "Océanographie", "33333336", "rameau")], statements=[("Physical Statement", "96 p. ; 30 cm")]),
  FILM: say("Les digues", **{"class": "VisualItem"}, text=["vern"], parts=[("astr", "Compositeur", "0220")], events=[("F30", "Films du Cap", "Marseille", "1994"), ("E7", "Studio Nord", None, None)], statements=[("Statement of Responsibility", "Jean Vernet, réal.")]),
  SHOW: say("Volte-face", show=("Paris", "19850306", [("volat", "Acteur", "1010")]), notes=["Texte en vers"]),
  TWO: say("Carnets de route", work=["lorm"], text=["lorm"], events=[("F30", "Alpha", "Metz", "1961"), ("F30", "Beta", "Nancy", "1962")], statements=[("Physical Statement", "2 vol.")])}
def graph_um(): return {
  "agents": {"oriel": person("Oriel, Marc", "16161616", "1920-1999", "1920", "1999", ISNI), "tess": person("Tessier, Anne", "17171717")},
  COPY: say("Les sables", titles=["Les sables : roman"], work=["oriel"], text=["oriel"], parts=[("tess", "Traducteur", "730")], about=[("E55_Type", "Dunes", "33333337", "rameau"), ("E55_Type", "Oyats", None, None)], notes=["Texte abrégé"],
    events=[("F30", "Alpha", "Metz", "1961"), ("F30", "Beta", "Nancy", "1962")], statements=[("Publication Statement", "Metz : Alpha, 1961")])}

class Triples:
    """LRMoo 1.0 and CIDOC CRM 7.1 in N-Triples. Node names are readable: <urn:x:BOOK.F30.0>."""
    TERM = {k.split("_")[0]: T.LRM + k for k in T.LRM_PROP}
    TERM.update({k.split("_")[0]: T.CRM + k for k in "P1_is_identified_by P2_has_type P3_has_note P190_has_symbolic_content P14_carried_out_by P7_took_place_at P4_has_time-span P82_at_some_time_within P129_is_about P9_consists_of P67i_is_referred_to_by P98i_was_born P100i_died_in P140_assigned_attribute_to P141_assigned P177_assigned_property_of_type P16_used_specific_object P71_lists P72_has_language P94i_was_created_by P15_was_influenced_by P67_refers_to P108i_was_produced_by P45_consists_of".split()})
    def __init__(self, g):
        self.t, self.k, self.who, self.vocs = [], 0, {}, {}
        for k, a in g["agents"].items(): self.agent(k, a)
        for ark, r in g.items():
            if ark != "agents": self.show(ark, r) if r["show"] else self.record(ark, r)
    def text(self): return "\n".join(self.t) + "\n"
    def node(self, name, cls): iri = name if name.startswith("http") else "urn:x:" + name; self.t.append("<%s> <%s> <%s%s> ." % (iri, T.RDF_TYPE, T.LRM if cls[0] == "F" else T.CRM, cls)); return iri
    def link(self, s, p, o): self.t.append("<%s> <%s> <%s> ." % (s, self.TERM[p], o))
    def lit(self, s, p, v): self.t.append('<%s> <%s> %s .' % (s, self.TERM[p], json.dumps(v, ensure_ascii=False)))
    def name(self, s, v, cls="E41_Appellation"): self.k += 1; a = self.node("a%d" % self.k, cls); self.link(s, "P1", a); self.lit(a, "P190", v)
    def made(self, s, p, name, cls): n = self.node(name, cls); self.link(s, p, n); return n
    def typed(self, s, p, label, code=None): t = self.made(s, p, "type." + label.replace(" ", "_"), "E55_Type"); self.name(t, label); code and self.name(t, code, "E42_Identifier")
    def years(self, s, name, v): t = self.made(s, "P4", name, "E52_Time-Span"); self.lit(t, "P82", v)
    def agent(self, k, a):
        n = self.who[k] = self.node("https://isni.org/isni/" + a["isni"] if a["isni"] else "agent." + k, a["cls"]); self.name(n, a["name"]); self.name(n, a["no"], "E42_Identifier")
        if a["life"]: s = self.made(n, "P67i", "life." + k, "E33_Linguistic_Object"); self.lit(s, "P190", a["life"]); self.typed(s, "P2", "Life dates")
        for y, p, c in ((a["birth"], "P98i", "E67_Birth"), (a["death"], "P100i", "E69_Death")):
            if y: e = self.made(n, p, c + "." + k, c); self.years(e, c + ".ts." + k, y)
    def described(self, m, ark, r):
        for x in [r["title"]] + r["titles"]: self.name(m, x)
        for x in ("ark:/12148/" + ark, NO(ark), r["isbn"]): x and self.name(m, x, "E42_Identifier")
        for x in r["notes"]: self.lit(m, "P3", x)
        for i, (k, v) in enumerate(r["statements"]): s = self.made(m, "P67i", "%s.st%d" % (ark, i), "E33_Linguistic_Object"); self.lit(s, "P190", v); self.typed(s, "P2", k)
    def record(self, ark, r):
        m, x, w = self.node(ark + ".F3", "F3_Manifestation"), self.node(ark + ".F2", "F2_Expression"), self.node(ark + ".F1", "F1_Work"); self.described(m, ark, r)
        self.link(m, "R4", x); self.link(w, "R3", x); r["uniform"] and self.name(w, r["uniform"])
        self.node(ark + ".F2", "E33_Linguistic_Object"); l = self.made(x, "P72", "http://id.loc.gov/vocabulary/iso639-2/" + r["lang"], "E56_Language"); self.name(l, r["lang"], "E42_Identifier")
        wc, xc = self.node(ark + ".F27", "F27_Work_Creation"), self.node(ark + ".F28", "F28_Expression_Creation"); self.link(wc, "R16", w); self.link(xc, "R17", x); self.link(xc, "R19", w)
        for a in r["work"]: self.link(wc, "P14", self.who[a])
        for a in r["text"]: self.link(xc, "P14", self.who[a])
        self.parts(xc, ark, r["parts"]); self.subjects(x, ark, r["about"])
        for i, (a, fn, code) in enumerate(r["assigned"]): e = self.node("%s.E13.%d" % (ark, i), "E13_Attribute_Assignment"); self.link(e, "P140", m); self.link(e, "P141", self.who[a]); self.typed(e, "P177", fn, code)
        for i, (c, who, place, year) in enumerate(r["events"]):
            n = "%s.%s.%d" % (ark, c, i); e = self.node(n, {"F30": "F30_Manifestation_Creation", "F32": "F32_Item_Production_Event", "E7": "E7_Activity"}[c]); self.link(e, {"F30": "R24", "F32": "R27", "E7": "P16"}[c], m)
            if c == "E7": self.typed(e, "P2", "Distribution")
            if who: self.name(self.made(e, "P14", n + ".who", "E39_Actor"), who)
            if place: self.name(self.made(e, "P7", "place." + place, "E53_Place"), place)
            if year: self.years(e, n + ".ts", year)
    def parts(self, e, ark, ps):
        for i, (a, fn, code) in enumerate(ps): q = self.made(e, "P9", "%s.part%d" % (ark, i), "E7_Activity"); self.link(q, "P14", self.who[a]); self.typed(q, "P2", fn, code)
    def subjects(self, x, ark, about):
        for i, (c, v, no, voc) in enumerate(about):
            s = self.made(x, "P129", "%s.about%d" % (ark, i), c); self.name(s, v); no and self.name(s, no, "E42_Identifier")
            if voc:
                if voc not in self.vocs: self.vocs[voc] = self.node("list." + voc, "E32_Authority_Document"); self.name(self.vocs[voc], voc)
                self.link(self.vocs[voc], "P71", s)
    def show(self, ark, r):
        place, date, who = r["show"]; e = self.node(ark + ".F31", "F31_Performance"); self.described(e, ark, r); self.parts(e, ark, who)
        self.name(self.made(e, "P7", "place." + place, "E53_Place"), place); self.years(e, ark + ".ts", date)
def nt(g): return Triples(g).text()

AAT = lambda no, label: {"id": "http://vocab.getty.edu/aat/" + no, "type": "Type", "_label": label}
ACT = {"F30": ("300054686", "Publishing"), "F32": ("300054713", "Production"), "E7": ("300137595", "Distributing")}
ST = {"Physical Statement": "300435452"}
def linked_art(g):
    """Linked Art 1.0, one document on each line."""
    return "\n".join(json.dumps(la(ark, r, g["agents"]), ensure_ascii=False) for ark, r in g.items() if ark != "agents") + "\n"
def la(ark, r, agents):
    n = lambda s: "urn:x:%s.%s" % (ark, s)
    ref = lambda k: {"id": "https://isni.org/isni/" + agents[k]["isni"] if agents[k]["isni"] else "urn:x:agent." + k, "type": "Person" if agents[k]["cls"] == "E21_Person" else "Group", "_label": agents[k]["name"]}
    typ = lambda l: {"id": "urn:x:type." + l.replace(" ", "_"), "type": "Type", "_label": l}
    place = lambda v: [{"id": "urn:x:place." + v, "type": "Place", "_label": v}]; span = lambda v: {"type": "TimeSpan", "identified_by": [{"type": "Name", "content": v}]}
    o = {"@context": "https://linked.art/ns/v1/linked-art.json", "id": n("F3"), "type": "Activity" if r["show"] else r["class"], "_label": r["title"],
         "identified_by": [{"type": "Name", "content": r["title"], "classified_as": [AAT("300404670", "Primary Name")]}] + [{"type": "Name", "content": x} for x in r["titles"]] + [{"type": "Identifier", "content": x, "classified_as": [AAT("300435704", "System-Assigned Number")]} for x in ("ark:/12148/" + ark, NO(ark))]
           + [{"type": "Identifier", "content": x, "classified_as": [AAT("300417443", "ISBN")]} for x in [r["isbn"]] if x],
         "referred_to_by": [{"type": "LinguisticObject", "content": v, "classified_as": [AAT("300435416", "Description")]} for v in r["notes"]] + [{"type": "LinguisticObject", "content": v, "classified_as": [AAT(ST[k], k) if k in ST else typ(k)]} for k, v in r["statements"]],
         "attributed_by": [{"type": "AttributeAssignment", "_label": fn, "assigned": [ref(a)]} for a, fn, _ in r["assigned"] + (r["show"][2] if r["show"] else [])],
         "about": [{"id": n("about%d" % i), "type": {"E21_Person": "Person", "E74_Group": "Group"}.get(c, "Type"), "_label": v} for i, (c, v, _, _) in enumerate(r["about"])]}
    if r["show"]: o.update({"took_place_at": place(r["show"][0]), "timespan": span(r["show"][1])}); return {k: v for k, v in o.items() if v}
    made = {"carried_out_by": [ref(a) for a in dict.fromkeys(r["work"] + r["text"])], "part": [{"type": "Creation", "classified_as": [typ(fn)], "carried_out_by": [ref(a)]} for a, fn, _ in r["parts"]]}
    o["created_by"] = {"type": "Creation", **{k: v for k, v in made.items() if v}}
    o["used_for"] = [{k: v for k, v in {"type": "Activity", "classified_as": [AAT(*ACT[c])], "carried_out_by": who and [{"id": n("%s.%d" % (c, i)), "type": "Group", "_label": who}], "took_place_at": pl and place(pl), "timespan": y and span(y)}.items() if v} for i, (c, who, pl, y) in enumerate(r["events"])]
    if r["class"] == "LinguisticObject": o["language"] = [{"id": "http://id.loc.gov/vocabulary/iso639-2/" + r["lang"], "type": "Language", "_label": r["lang"]}]
    return {k: v for k, v in o.items() if v}
GOOD = {("im", "dc"): DC_IM, ("im", "mods"): MODS_IM, ("im", "marc21"): MARC_IM, ("im", "ntriples"): nt(graph_im()), ("im", "linked-art"): linked_art(graph_im()),
        ("um", "dc"): DC_UM, ("um", "mods"): MODS_UM, ("um", "marc21"): MARC_UM, ("um", "ntriples"): nt(graph_um()), ("um", "linked-art"): linked_art(graph_um())}
