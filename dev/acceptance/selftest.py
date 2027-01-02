#!/usr/bin/env python3
"""Does the checker see errors, and only errors? The correct outputs of fixtures.py must raise nothing; then one error is injected
at a time, and each must raise a finding of the expected family that the correct output does not raise. Losses, which are never
findings, are tested on the count of what is missing.      python3 -I selftest.py [--vocab DIR]"""
import os, sys; sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import re, tempfile
import accept, cases, cases_broad, cases_codes, cases_entity, cases_form, cases_links, cases_lots, cases_model, cases_notes, cases_words, lot, outputs, fixtures as X, inject, lost, rawcodes, reading, source, tables as T
from fixtures import BOOK, CORP, FILM, SHOW, TWO, COPY

def sub(a, b, n=1):
    def f(s):
        if a not in s: raise AssertionError("the injection does not apply: " + a)
        return s.replace(a, b) if n == 0 else s.replace(a, b, n)
    return f
def rx(a, b):
    def f(s):
        o, n = re.subn(a, b, s, count=1, flags=re.S); assert n, "the injection does not apply: " + a; return o
    return f
def seq(*fs):
    def f(s):
        for x in fs: s = x(s)
        return s
    return f
def swap(a, b): return seq(sub(a, "\0", 0), sub(b, a, 0), sub("\0", b, 0))
def without(pattern):
    def f(s):
        o = [l for l in s.split("\n") if not re.search(pattern, l)]; assert len(o) < len(s.split("\n")), pattern; return "\n".join(o)
    return f
sf = lambda c, v: '<subfield code="%s">%s</subfield>' % (c, v)
df = lambda t, i, *s: '<datafield tag="%s" ind1="%s" ind2="%s">%s</datafield>\n' % (t, i[0], i[1], "".join(sf(*x) for x in s))
F, B = "false", "breach"

# ------------------------------------------------------------ (source, what is broken, target, mutation, family expected, level)
TEXT = [
 ("im", "translator written creator", "dc", sub("<dc:contributor>Quenneville, Paul</dc:contributor>", "<dc:creator>Quenneville, Paul</dc:creator>"), "written creator", F),
 ("im", "main author written contributor", "dc", sub("<dc:creator>Drêve, Élodie (1901-1977)</dc:creator>", "<dc:contributor>Drêve, Élodie (1901-1977)</dc:contributor>"), "written contributor", F),
 ("im", "former owner written creator", "dc", sub("<dc:contributor>Quenneville, Paul</dc:contributor>", "<dc:creator>Bellegarde, Luc</dc:creator>"), "former owner", F),
 ("im", "printer written publisher", "dc", sub("Éditions du Môle", "Impr. Vauquelin"), "publisher taken from another role", F),
 ("im", "place written date", "dc", sub("<dc:date>1987<", "<dc:date>Lyon<"), "taken from another role", F),
 ("im", "wrong date (digits swapped)", "dc", sub("<dc:date>1987<", "<dc:date>1978<"), "A ", F),
 ("im", "accents dropped from a title", "dc", sub("récit d'une traversée", "recit d'une traversee"), "A ", F),
 ("im", "invented value", "dc", sub("<dc:publisher>Éditions du Môle", "<dc:publisher>Gallimard"), "absent from the source: publisher", F),
 ("im", "mojibake", "dc", sub("Annuaire des marées", "Annuaire des marÃ©es"), "A ", F),
 ("im", "invented language", "dc", sub("<dc:language>fre", "<dc:language>ger"), "absent: language", F),
 ("im", "identifier of the other record", "dc", sub(X.NO(BOOK), X.NO(CORP)), "identifier", F),
 ("im", "a title as subject", "dc", sub("<dc:subject>Kerbrat, Yann (1820-1890)", "<dc:subject>Annuaire des marées"), "subject", F),
 ("im", "a publisher described as a collection", "dc", sub("Collection : Rives ; 12", "Collection : Éditions du Môle"), "note", F),
 ("im", "type of another content", "dc", sub("<dc:type>text<", "<dc:type>sound<"), "type not that of the content", F),
 ("im", "record dropped", "dc", rx(r"<metadata><dc:title>Annuaire.*?</metadata>", ""), "absent from the output and the converter does not say so", B),
 ("im", "record written twice", "dc", rx(r"(<metadata><dc:title>Annuaire.*?</metadata>)", r"\1\1"), "written 2 times", F),
 ("im", "values moved to the other record", "dc", seq(sub("<dc:publisher>Presses de l'estuaire</dc:publisher>", ""), sub("<dc:publisher>Éditions du Môle", "<dc:publisher>Presses de l'estuaire</dc:publisher><dc:publisher>Éditions du Môle")), "absent from the source: publisher", F),
 ("im", "title parts put in another order", "dc", sub("Le port de sel : récit d'une traversée", "récit d'une traversée : Le port de sel"), "another order", "read"),
 ("um", "note on one copy written description", "dc", sub("<dc:description>Texte abrégé", "<dc:description>Exemplaire annoté par l'auteur"), "note on one copy", F),
 ("um", "cancelled ISBN given as valid", "dc", sub("<dc:type>", "<dc:identifier>ISBN 2-07-037924-7</dc:identifier><dc:type>"), "cancelled or erroneous", F),

 ("im", "wrong date of a century", "mods", sub("<dateIssued>1987<", "<dateIssued>1887<"), "A ", F),
 ("im", "date of printing written date of publication", "mods", sub("<dateIssued>1987<", "<dateIssued>1988<"), "date taken from another role", F),
 ("im", "title truncated", "mods", sub("<title>port de sel<", "<title>port de<"), "truncated: title", F),
 ("im", "name truncated", "mods", sub("<namePart>Drêve, Élodie<", "<namePart>Drêve<"), "truncated: agent name", F),
 ("im", "replacement character", "mods", sub("Annuaire des marées", "Annuaire des mar\ufffdes"), "control or replacement", F),
 ("im", "language of the original given as that of the text", "mods", sub('iso639-2b">fre<', 'iso639-2b">eng<'), "language in another role", F),
 ("im", "series written title of the record", "mods", sub("<nonSort>Le</nonSort><title>port de sel<", "<title>Rives<"), "title_main taken from another role", F),
 ("im", "function swapped between two agents", "mods", swap(">trl<", ">ill<"), "wrong function", F),
 ("im", "place of printing written place of publication", "mods", sub(">Lyon<", ">Dijon<"), "place taken from another role", F),
 ("im", "not well-formed", "mods", sub("</modsCollection>", ""), "not well-formed", B),
 ("im", "element MODS does not have", "mods", sub("<note>Bibliogr. p. 209. Index des lieux</note>", "<remark>Bibliogr. p. 209. Index des lieux</remark>"), "XSD", B),
 ("im", "note cut short", "mods", sub("Bibliogr. p. 209. Index des lieux", "Bibliogr. p. 209"), "note cut short", F),
 ("im", "free term said to come from RAMEAU", "mods", sub("<subject><topic>Paludiers", '<subject authority="rameau"><topic>Paludiers'), "uncontrolled term", F),
 ("im", "subject said to come from another list", "mods", sub('<subject authority="rameau"><topic>Marais', '<subject authority="lcsh"><topic>Marais'), "another list", F),
 ("im", "publishers' places swapped", "mods", swap(">Metz<", ">Nancy<"), "statements of several publishers mixed", F),
 ("im", "publishers' dates swapped", "mods", swap("<dateIssued>1961<", "<dateIssued>1962<"), "statements of several publishers mixed", F),
 ("im", "publisher beside the place of another", "mods", sub(X.origin("Metz", "Alpha", "1961") + X.origin("Nancy", "Beta", "1962"), "<originInfo><place><placeTerm type=\"text\">Metz</placeTerm></place><publisher>Alpha</publisher><dateIssued>1961</dateIssued><publisher>Beta</publisher></originInfo>"), "left beside the place of another", F),
 ("im", "publisher given as distributor", "mods", swap("Films du Cap", "Studio Nord"), "given as distributor", F),
 ("im", "performance given an originInfo", "mods", sub("<note>Texte en vers", "<originInfo><publisher>Petit-Théâtre</publisher></originInfo><note>Texte en vers"), "performance stated as a publication", F),
 ("im", "composer of a film written primary", "mods", sub('<name type="personal"><namePart>Astruc', '<name type="personal" usage="primary"><namePart>Astruc'), "written its creator", F),
 ("im", "composer of a film written creator", "dc", sub("<dc:contributor>Astruc, Solange</dc:contributor>", "<dc:creator>Astruc, Solange</dc:creator>"), "written its creator", F),
 ("um", "subtitle given to another title", "mods", sub("<title>Les sables</title><subTitle>roman", "<title>Les sables</title></titleInfo><titleInfo><title>Dunes</title><subTitle>roman"), "another title", F),

 ("im", "accents dropped from a name", "marc21", sub("Drêve, Élodie", "Dreve, Elodie"), "agent name", F),
 ("im", "corporate name cut to its parent body", "marc21", sub(sf("b", "Section de Nantes"), ""), "truncated: agent name", F),
 ("im", "two fields merged in one value", "marc21", sub("Le port de sel</subfield>", "Le port de sel Lyon</subfield>"), "A ", F),
 ("im", "subtitle merged in the title proper", "marc21", sub('Le port de sel</subfield><subfield code="b">récit', "Le port de sel : récit"), "title proper merged", F),
 ("im", "initial article dropped", "marc21", sub("Le port de sel", "port de sel"), "truncated: title", F),
 ("im", "ISBN with a wrong digit", "marc21", sub("2070379248", "2070379247"), "identifier", F),
 ("im", "translator given the author's function", "marc21", sub(sf("4", "trl"), sf("4", "aut")), "wrong function", F),
 ("im", "subject loses its subdivisions", "marc21", sub(sf("z", "Bretagne") + sf("y", "19e siècle"), ""), "truncated: subject", F),
 ("im", "topic tagged as a geographic name", "marc21", sub('tag="650"', 'tag="651"'), "subject kind", F),
 ("im", "person tagged as a corporate body", "marc21", sub('tag="700"', 'tag="710"'), "given as corporate", F),
 ("im", "authority number of another person", "marc21", sub("(FrPBN)55555555", "(FrPBN)66666666"), "another authority's id", F),
 ("im", "authority number of one element on a compound subject", "marc21", sub(sf("y", "19e siècle"), sf("y", "19e siècle") + sf("0", "(FrPBN)33333333")), "compound heading", F),
 ("im", "authority number of another subject", "marc21", sub("(FrPBN)33333336", "(FrPBN)33333333"), "subject carries another authority's id", F),
 ("im", "free term given as controlled", "marc21", sub(df("653", "  ", ("a", "Paludiers")), df("650", " 7", ("a", "Paludiers"), ("2", "ram"))), "uncontrolled term", F),
 ("um", "free term (UNIMARC 610) given as controlled", "marc21", sub(df("653", "  ", ("a", "Oyats")), df("650", " 4", ("a", "Oyats"))), "uncontrolled term", F),
 ("um", "note on one copy written general note", "marc21", sub("Texte abrégé", "Exemplaire annoté par l'auteur"), "note on one copy", F),
 ("im", "text typed as notated music", "marc21", sub("00000nam", "00000ncm"), "LDR/06", F),
 ("im", "monograph typed as serial", "marc21", sub("00000nam", "00000nas"), "LDR/07", F),
 ("im", "country wrong in 008", "marc21", sub("1987    fr ", "1987    gw "), "country", F),
 ("im", "language wrong in 008", "marc21", sub("fre  <", "ger  <"), "language", F),
 ("im", "single date given as several years", "marc21", sub("010101s1987    ", "010101m19871987"), "several years", F),
 ("im", "year of 008 that is not the source's", "marc21", sub("010101s1987", "010101s1978"), "date that is not the source's", F),
 ("im", "place and publisher swapped", "marc21", seq(sub('"a">Lyon<', '"a">Éditions du Môle<'), sub('"b">Éditions du Môle<', '"b">Lyon<')), "taken from another role", F),
 ("im", "publishers swapped in 260", "marc21", swap(sf("b", "Alpha"), sf("b", "Beta")), "statements of several publishers mixed", F),
 ("im", "distributor in 264 with the indicator of publication", "marc21", sub('<datafield tag="264" ind1=" " ind2="2">', '<datafield tag="264" ind1=" " ind2="1">'), "distributor, so called", F),
 ("im", "publisher in 264 with the indicator of manufacture", "marc21", sub('<datafield tag="264" ind1=" " ind2="1">', '<datafield tag="264" ind1=" " ind2="3">'), "another role", F),
 ("im", "performance written as a bibliographic record", "marc21", sub("</collection>", X.m21(SHOW, "nam", X.c008("s", "1985"), X.f("245", "00", a="Volte-face")) + "</collection>"), "performance stated as", F),
 ("im", "nonfiling characters miscounted", "marc21", sub('tag="245" ind1="1" ind2="3"', 'tag="245" ind1="1" ind2="0"'), "245 second indicator", F),
 ("im", "245 first indicator 1 with no main entry", "marc21", sub('tag="245" ind1="0"', 'tag="245" ind1="1"'), "245 first indicator", B),
 ("im", "245 second indicator blank", "marc21", sub('tag="245" ind1="1" ind2="3"', 'tag="245" ind1="1" ind2=" "'), "245: indicator 2", B),
 ("im", "264 second indicator blank", "marc21", sub('tag="264" ind1=" " ind2="2"', 'tag="264" ind1=" " ind2=" "'), "264: indicator 2", B),
 ("im", "245 duplicated", "marc21", rx(r'(<datafield tag="245".*?</datafield>)', r"\1\1"), "non-repeatable field", B),
 ("im", "second 1XX", "marc21", sub(df("700", "1 ", ("a", "Ostrowski, Hanna"), ("4", "ill")), df("110", "1 ", ("a", "Ostrowski, Hanna"), ("4", "ill"))), "more than one 1XX", B),
 ("im", "$b of 245 repeated", "marc21", sub('<subfield code="n">2<', '<subfield code="b">2<'), "non-repeatable subfield", B),
 ("im", "subfield that the field does not have", "marc21", sub(sf("v", "12"), sf("q", "12")), "has no subfield", B),
 ("im", "880 with an indicator its field does not have", "marc21", sub("</record>", df("880", "1 ", ("6", "245-01"), ("a", "塩の港")) + "</record>"), "880: indicator 2", B),
 ("im", "245 removed", "marc21", rx(r'<datafield tag="245".*?</datafield>', ""), "mandatory field", B),
 ("im", "control field 003 removed", "marc21", rx(r'<controlfield tag="003">.*?</controlfield>', ""), "national level", B),
 ("im", "008 one character short", "marc21", sub("fre  <", "fre <"), "not 40 characters", B),
 ("im", "type of date that is no code", "marc21", sub("010101s1987", "010101z1987"), "type of date 'z'", B),
 ("im", "questionable date without its range", "marc21", sub("010101s1987", "010101q1987"), "latest possible date", B),
 ("im", "country that is no MARC code", "marc21", sub("1987    fr ", "1987    zq "), "country 'zq' is not a code", B),
 ("im", "041 says no translation beside an original language", "marc21", sub('tag="041" ind1="1"', 'tag="041" ind1="0"'), "041 first indicator", F),
 ("im", "041 language that is no MARC code", "marc21", sub(sf("h", "eng"), sf("h", "zz9")), "is not a MARC language code", B),
 ("im", "720 with the dates of a person in a subfield of their own", "marc21", sub(df("700", "1 ", ("a", "Quenneville, Paul"), ("4", "trl"), ("0", "(FrPBN)55555555")), df("720", "1 ", ("a", "Quenneville, Paul"), ("d", "1950-"), ("4", "trl"))), "720", B),
 ("im", "$0 without its source", "marc21", sub("(FrPBN)55555555", "55555555"), "$0 without", B),
 ("im", "035 without its organization", "marc21", sub("(FrPBN)" + X.NO(BOOK), X.NO(BOOK)), "035 $a without", B),
 ("im", "ISBN with its hyphens", "marc21", sub("2070379248", "2-07-037924-8"), "hyphens", B),
 ("im", "ISBN in 024", "marc21", sub(df("020", "  ", ("a", "2070379248")), df("024", "8 ", ("a", "2070379248"))), "written in 024", B),
 ("um", "erroneous ISBN in 020 $a", "marc21", sub(sf("z", "2-07-037924-7"), sf("a", "2070379247")), "not valid in 020", B),
]
# ------------------------------------------------------------ errors in what the graph outputs say, in RDF and in Linked Art
def put(key, value, *path):
    """Change one value of the description."""
    def f(g):
        x = g
        for k in path: x = x[k]
        x[key] = value(x[key]) if callable(value) else value
        return g
    return f
def both(*fs):
    def f(g):
        for x in fs: x(g)
        return g
    return f
AB = lambda a, b: [("F30", *a), ("F30", *b)]
GRAPH = [  # (source, what is broken, change, family in RDF, family in Linked Art)
 ("im", "publishers' dates swapped", put("events", AB(("Alpha", "Metz", "1962"), ("Beta", "Nancy", "1961")), TWO), "statements of several publishers mixed", "statements of several publishers mixed"),
 ("um", "publishers' places swapped", put("events", AB(("Alpha", "Nancy", "1961"), ("Beta", "Metz", "1962")), COPY), "statements of several publishers mixed", "statements of several publishers mixed"),
 ("im", "printer on the publication", put("events", [("F30", "Impr. Vauquelin", "Lyon", "1987")], BOOK), "taken from another role", "taken from another role"),
 ("im", "publisher on the manufacture", put("events", [("F32", "Éditions du Môle", "Lyon", "1987")], BOOK), "taken from another role", "taken from another role"),
 ("im", "distributor on the publication", put("events", lambda e: [e[0], ("F30", "Studio Nord", None, None)], FILM), "distributor, so called", "distributor, so called"),
 ("im", "publisher as distributor", put("events", [("E7", "Films du Cap", "Marseille", "1994")], FILM), "given as distributor", "given as distributor"),
 ("im", "function word in the name of an actor", put("events", lambda e: [("F30", "Films du Cap prod.", "Marseille", "1994")], FILM), "function word", "function word"),
 ("im", "composer of a film as creator of its Work", put("work", ["astr"], FILM), "creator of the Work", None),
 ("im", "composer of a film as its creator", put("text", ["vern", "astr"], FILM), "stated as the creator", "stated as the creator"),
 ("im", "illustrator as creator of the text", put("text", ["dreve", "ostr"], BOOK), "stated as the creator", "stated as the creator"),
 ("im", "function of another agent", put("parts", [("quen", "Illustrateur", "0440"), ("ostr", "Traducteur", "0680")], BOOK), "wrong function", "wrong function"),
 ("im", "former owner as a part of the creation", put("parts", lambda p: p + [("bell", "Ancien possesseur", "4010")], BOOK), "item-level agent", "item-level agent"),
 ("im", "ISNI that is not valid", put("isni", "0000000121467565", "agents", "dreve"), "ISNI that is not valid", "ISNI that is not valid"),
 ("im", "ISNI of another agent", put("isni", X.ISNI2, "agents", "dreve"), "ISNI that the agent's own field does not state", "ISNI that the agent's own field does not state"),
 ("im", "ISNI for an agent without one", put("isni", X.ISNI2, "agents", "quen"), "ISNI that the agent's own field does not state", "ISNI that the agent's own field does not state"),
 ("im", "person given as a corporate body", put("cls", "E74_Group", "agents", "quen"), "personal given as group", "personal given as group"),
 ("im", "trade mark made an agent", both(put("agents", lambda a: {**a, "mark": X.person("Carthame", "18181818", cls="E74_Group")}), put("assigned", [("mark", "Fabricant", "0")], TWO)), "trade mark", "trade mark"),
 ("im", "performance stated as a publication", put("show", None, SHOW), "performance stated as a publication", "performance stated as an object"),
 ("im", "record said to have no title", put("title", "[no title in its source]", CORP), "said to have no title", "said to have no title"),
 ("im", "statement of a wrong kind", put("statements", [("Edition Statement", "212 p. : ill. ; 21 cm")], BOOK), "Edition Statement taken from another role", "Edition Statement taken from another role"),
 ("im", "note cut short", put("notes", ["Bibliogr. p. 209"], BOOK), "note cut short", "note cut short"),
 ("um", "note on one copy", put("notes", ["Exemplaire annoté par l'auteur"], COPY), "note on one copy", "note on one copy"),
 ("im", "place of the other record", both(put("events", [("F30", "Éditions du Môle", "Nantes", "1987")], BOOK), put("events", [("F30", "Presses de l'estuaire", "Lyon", "1992")], CORP)), "absent from the source: ", "absent from the source: "),
 ("im", "wrong year", put("events", [("F30", "Presses de l'estuaire", "Nantes", "1929")], CORP), "A ", "A "),
 ("im", "authority number of one element on a compound subject", put("about", lambda a: [("E55_Type", a[0][1], "33333333", "rameau")] + a[1:], BOOK), "compound heading", None),
 ("im", "free term in the list of a controlled vocabulary", put("about", lambda a: a[:2] + [("E55_Type", "Paludiers", None, "rameau")], BOOK), "uncontrolled term", None),
 ("um", "free term (UNIMARC 610) in a controlled vocabulary", put("about", [("E55_Type", "Oyats", None, "rameau")], COPY), "uncontrolled term", None),
 ("im", "illustrator as creator of the Work", put("work", ["dreve", "ostr"], BOOK), "creator of the Work", None),
 ("im", "birth dated by an uncertain year", put("birth", "19", "agents", "astr"), "birth dated by", None),
 ("im", "death dated by an uncertain year", put("death", "1919", "agents", "lorm"), "death dated by", None),
 ("im", "life dates of another person", put("life", "1930-2001", "agents", "dreve"), "altered: agent dates", None),
 ("im", "authority number of another agent", put("no", "55555555", "agents", "ostr"), "another authority's id", None),
 ("im", "class of another content", put("class", "VisualItem", CORP), None, "class VisualItem"),
]
R = lambda n: X.Triples.TERM[n]
NT = [  # errors of the graph itself
 ("R16 and R17 swapped", swap("<%s>" % R("R16"), "<%s>" % R("R17")), "RDF ", F),
 ("a property that does not exist", sub("R4_embodies", "R4_embodied_by"), "does not exist", F),
 ("a class that does not exist", sub("F3_Manifestation>", "F3_Manifestation_Product_Type>"), "does not exist", F),
 ("author on the creation of the Manifestation", sub("<urn:x:%s.F27> <%s>" % (CORP, R("P14")), "<urn:x:%s.F30.0> <%s>" % (CORP, R("P14"))), "taken from another role", F),
 ("two Works merged", sub("urn:x:%s.F1>" % CORP, "urn:x:%s.F1>" % BOOK, 0), "sharing one Work", F),
 ("two Manifestations merged", sub("urn:x:%s.F3>" % CORP, "urn:x:%s.F3>" % BOOK, 0), "two records merged", F),
 ("two persons merged", sub("urn:x:agent.bell>", "urn:x:agent.quen>", 0), "two authority records", F),
 ("creation event without its product", without(r"%s\.F28> <\S+R17_created" % BOOK), "with no F2", F),
 ("N-Triples syntax", sub('"Le port de sel" .', '"Le port de sel .'), "syntax", B)]
LA = [
 ("class that may not have the property", sub('"type": "LinguisticObject", "_label": "Annuaire', '"type": "PropositionalObject", "_label": "Annuaire'), "may not have used_for", B),
 ("property of a wrong type", rx(r'"timespan": (\{.*?\}\]\})', r'"timespan": [\1]'), "schema", B),
 ("label that is not that of the AAT term", sub('"_label": "Physical Statement"', '"_label": "Edition Statement"'), "AAT term", B)]
LOST = [  # a value left out is no finding; the count of losses must see it, under its element
 ("im", "language left out", "dc", sub("<dc:language>fre</dc:language>", ""), "language"), ("im", "function left off an agent", "marc21", sub(sf("4", "trl"), ""), "function of a kept agent"),
 ("im", "second publisher left out", "marc21", sub(sf("b", "Beta"), ""), "publisher"), ("im", "title left out", "mods", sub(X.TI("Annuaire des marées"), ""), "title proper"),
 ("um", "note left out", "mods", sub("<note>Texte abrégé</note>", ""), "notes (3XX)"), ("um", "free term left out", "dc", sub("<dc:subject>Oyats</dc:subject>", ""), "uncontrolled index term"),
 ("im", "subdivision left out", "marc21", sub(sf("y", "19e siècle"), ""), "subject heading (6XX)"), ("um", "life dates left out", "marc21", sub(sf("d", "1920-1999"), ""), "life dates of a kept agent"), ("im", "distributor left out", "mods", sub("<publisher>Studio Nord</publisher>", "<dateIssued>1994</dateIssued>"), "publisher"),
]
def injections():
    """[(source, target, what, mutated output, family, level)]"""
    out = [(fmt, t, what, m(X.GOOD[(fmt, t)]), fam, lv) for fmt, what, t, m, fam, lv in TEXT]
    for fmt, what, change, nt, la in GRAPH:
        for t, fam, write in (("ntriples", nt, X.nt), ("linked-art", la, X.linked_art)):
            if fam: out.append((fmt, t, what, write(change({"im": X.graph_im, "um": X.graph_um}[fmt]())), fam, F))
    for t, xs in (("ntriples", NT), ("linked-art", LA)): out += [("im", t, what, m(X.GOOD[("im", t)]), fam, lv) for what, m, fam, lv in xs]
    return out

class Bench:
    def __init__(self, vocab, d):
        self.vocab, self.d, self.src = vocab, d, {}
        for fmt, text in (("im", X.IM), ("um", X.UM)): self.src[fmt] = source.read(self.file(fmt + ".xml", text), fmt)
    def file(self, name, text):
        p = os.path.join(self.d, name)
        with open(p, "w", encoding="utf-8") as f: f.write(text)
        return p
    def run(self, fmt, target, text, src=None, said="", loaded=None):
        """said: the converter's own report. By default it names the performance, which MARC 21 cannot hold."""
        self.file("x.loss", said or ("(1 record the target cannot write)" if target == "marc21" and src is None else ""))
        r = accept.Run(self.vocab, loaded=loaded); r.check_file(src or self.src[fmt], fmt, target, self.file("x." + target, text), os.path.join(self.d, "x.report.json")); return r
    def source(self, fmt, *records): return source.read(self.file("c.xml", X.wrap(records)), fmt)
def correct(b):
    """The correct outputs raise nothing at all. -> {output: families}, faults"""
    bad = 0
    for (fmt, t), x in X.GOOD.items():
        fs = b.run(fmt, t, x).find; bad += len(fs); print("%s→%-10s correct output: %d findings" % (fmt, t, len(fs)))
        for f in fs: print("    ", f["level"], f["family"], f["output"][:80], "|", f["note"][:80])
    return bad
def seen(b):
    bad = 0; xs = injections()
    for fmt, t, what, text, fam, lv in xs:
        fs = b.run(fmt, t, text).find; hit = [f for f in fs if fam in f["family"] and f["level"] == lv]; bad += not hit
        print("%-7s %s→%-10s %-58s %s" % ("seen" if hit else "MISSED", fmt, t, what, hit[0]["family"] if hit else "expected %r, got %s" % (fam, sorted({f["level"] + " " + f["family"] for f in fs}))))
    print("%d injected errors, %d detected" % (len(xs), len(xs) - bad)); return bad
VERDICT = ("false", "breach", "read")
def tell(what, fs, fam, lv):
    """A right output (fam None) raises no finding; a wrong one, the finding expected. -> 1 when it is not so"""
    hit = [f for f in fs if (f["level"] in VERDICT if fam is None else fam in f["family"] and f["level"] == lv)]; bad = bool(hit) == (fam is None)
    print("%-8s %-70s %s" % (("FALSE ALARM" if fam is None else "MISSED") if bad else "accepted" if fam is None else "seen", what, "; ".join(sorted({f["level"] + " " + f["family"] for f in (hit if fam else fs)})) or "-")); return bad
def patterns(b):
    """The patterns of cases.py: the right output accepted, the wrong one seen."""
    bad = sum(tell("%s→%s %s" % (fmt, t, what), b.run(fmt, t, out, b.source(fmt, rec)).find, fam, lv) for what, fmt, rec, t, out, fam, lv in cases.CASES + cases_model.MODEL + cases_links.LINKS + cases_words.WORDS + cases_lots.LOTS + cases_broad.BROAD + cases_codes.CODES + cases_notes.NOTES + cases_entity.ENTITIES + cases_form.FORM)
    bad += sum(tell("im→marc21 " + what, b.run("im", "marc21", out, b.source("im", cases.im()), loaded=when).find, fam, lv) for what, when, out, fam, lv in cases_links.TIME)
    bad += sum(tell(what, b.run("im", "ntriples", out, b.source("im", *recs)).find, fam, F) for what, recs, out, fam in cases.SHARED)
    for what, a, outa, u, outu, ref, fam, lv in cases.CROSS:
        r = accept.Run(b.vocab); d = outputs.Doc(BOOK); r.ref = {BOOK: d}
        for k, v in ref.items(): d.add(k, v, "dc:" + k)
        for fmt, rec, out in (("im", a, outa), ("um", u, outu)): r.check_file(b.source(fmt, rec), fmt, "dc", b.file("x.dc", out))
        r.find = []; r.cross(); bad += tell(what, r.find, fam, lv)
    gone = X.GOOD["im", "dc"]; gone = re.sub(r"<metadata><dc:title>Annuaire.*?</metadata>", "", gone, flags=re.S)
    bad += tell("a record left out, and reported", b.run("im", "dc", gone, said="incomplete: 4 of 5 records written; refused 1").find, None, F)
    bad += tell("two records left out, one reported", b.run("im", "dc", re.sub(r"<metadata>\s*<dc:title>Volte.*?</metadata>", "", gone, flags=re.S), said="incomplete: 4 of 5 records written; refused 1").find, "does not say so", B)
    n = len(cases.CASES) + len(cases_model.MODEL) + len(cases_links.LINKS) + len(cases_words.WORDS) + len(cases_lots.LOTS) + len(cases_broad.BROAD) + len(cases_codes.CODES) + len(cases_notes.NOTES) + len(cases_entity.ENTITIES + cases_form.FORM) + len(cases_links.TIME) + len(cases.SHARED) + len(cases.CROSS) + 2; print("%d patterns, %d as expected" % (n, n - bad)); return bad
# what inject.py changes in the correct outputs and the records of fixtures.py cannot show: the other value is there too, or there is one record
NOT_HERE = {"um mods dateIssued point=end": "the one date of its field", "im marc21 240 ind2 4": "The is an article", "um marc21 245 ind2 4, no article": "Les is one", "im marc21 260 $c given as $g": "the years of publication and of printing are both there",
            "marc21 500 given as 504": "the note has a bibliography", "marc21 008/07-10 a year later": "1988 and 1962 are in the source", "linked-art statement Description given as Provenance Statement": "one record has such a note",
            "um linked-art creator in created_by of another record": "one record", "um ntriples R4 to the text of another record": "one record", "um ntriples R24 to another record": "one record", "um ntriples rdfs:label of another record": "one record"}
def everywhere(b):
    """Every fault of inject.py, one in each thing that an output says, in the correct outputs: seen, or counted."""
    bad = n = 0
    for fmt, t in X.GOOD:
        for what, st, fams in inject.on_fixture(b, fmt, t):
            if st == "no place" or any(k in "%s %s %s" % (fmt, t, what) for k in NOT_HERE): continue
            n += 1; bad += st == "UNSEEN"; st == "UNSEEN" and print("MISSED  %s→%-10s %s" % (fmt, t, what))
    print("%d faults in what is not text, %d seen or counted" % (n, n - bad)); return bad
def counted(b):
    bad = 0; n = lambda r, el: sum(k for (_, _, name, st), k in r.miss.items() if name == el and st in ("missing", "truncated", "altered"))
    for fmt, what, t, m, el in LOST:
        ok = n(b.run(fmt, t, m(X.GOOD[(fmt, t)])), el) == n(b.run(fmt, t, X.GOOD[(fmt, t)]), el) + 1; bad += not ok
        print("%-7s %s→%-10s %s" % ("counted" if ok else "MISSED", fmt, t, what))
    for what, fmt, rec, t, out, el, n in cases_words.LOST + cases_lots.LOST + cases_broad.LOST + cases_entity.LOST + cases_codes.LOST:        # with a loss report that declares nothing
        recs = b.source(fmt, rec); doc = b.run(fmt, t, out, recs).docs[(fmt, t)][BOOK]; r = next(iter(recs.values()))
        gone = sum(name == el and st in ("missing", "as text", "truncated") for name, _, _, st in lost.missing(r, doc, t)) + sum(k for (name, _), k in lost.silent(r, doc, {}, t).items() if name == el); ok = gone == n; bad += not ok
        print("%-7s %s→%-10s %s%s" % ("counted" if ok else "MISSED", fmt, t, what, "" if ok else ": %d, not %d" % (gone, n)))
    k = len(LOST) + len(cases_words.LOST) + len(cases_lots.LOST) + len(cases_broad.LOST) + len(cases_entity.LOST) + len(cases_codes.LOST); print("%d losses, %d counted as expected" % (k, k - bad))
    short = lost.undeclared({("publisher", "f260_c"): 2, ("language", "f041_a"): 1}, {"intermarc/f260_c": 1, "intermarc/f041_a": 1}, "im")     # a report that counts one of two lost publishers
    if short != {"publisher": 1}: print("MISSED  a loss the converter's report does not count: %s" % dict(short)); bad += 1
    one = lost.unsaid({("publisher", "f260_c"): 2, ("language", "f041_a"): 1, ("subtitle", "f245_e"): 1}, {"intermarc/f260_c": 1, "canon/title": 1}, "im")      # the report of one record: a field is named, or it is not
    if one != {"language": 1}: print("MISSED  a loss that the report of the record does not name: %s" % dict(one)); bad += 1
    return bad
def judged(b):
    """The verdict of a lot (lot.py): each fault stands against its own criterion, for its own format and target, and against no other."""
    good = X.GOOD["im", "mods"]; bad = 0; clean = lot.verdicts(b.run("im", "mods", good))["im", "mods"]
    for what, out, n in (("false value", good.replace("<dateIssued>1987<", "<dateIssued>1887<"), 1), ("breach", good.replace("<note>Bibliogr. p. 209. Index des lieux</note>", "<remark>Bibliogr. p. 209. Index des lieux</remark>"), 2),
                         ("record absent", re.sub(r"<mods version=\"3.7\"><titleInfo><title>Annuaire.*?</mods>", "", good, flags=re.S), 3), ("title lost", good.replace(X.TI("Annuaire des marées"), ""), 6)):
        v = lot.verdicts(b.run("im", "mods", out))["im", "mods"]; ok = v[n] and v[n] != clean[n] and not clean[1] and not clean[2] and (n == 1 or not v[1]); bad += not ok; print("%-7s verdict, criterion %d: %s" % ("seen" if ok else "MISSED", n, what))
    return bad
def rules(b):
    """What the criteria add to the findings: raw codes, small populations, the draw of the records to read, the sheet of the reader."""
    bad = 0
    def ask(what, got, want): nonlocal bad; bad += got != want; print("%-7s %s%s" % ("as asked" if got == want else "MISSED", what, "" if got == want else ": %r, not %r" % (got, want)))
    for what, fmt, rec, t, out, n in cases_form.RAW + cases_codes.RAW: r = b.run(fmt, t, out, b.source(fmt, rec)); ask("raw code: " + what, sum(map(len, r.raw.values())), n)
    for name, k, n, ok in (("title proper", 98, 99, False), ("publisher", 10, 11, True), ("publisher", 9, 11, False), ("publisher", 0, 1, False), ("publisher", 98, 100, False), ("publisher", 990, 1000, True), ("dimensions", 1, 2, True), ("dimensions", 90, 100, True), ("dimensions", 89, 100, False)): ask("%s kept %d/%d" % (name, k, n), lost.enough(name, k, n), ok)
    by = {k: ["%s%02d" % (k, i) for i in range(40)] for k in "aceghv"}; x = reading.draw(by); ask("25 records to read, of each kind", (len(set(x)), sorted({k for k, _ in x}), x == reading.draw({k: v[::-1] for k, v in by.items()})), (25, list("aceghv"), True))
    reading.TURN = 2; y = reading.draw(by); reading.TURN = 1; ask("the second 25, none of the first", (len(set(y)), set(x) & set(y)), (25, set()))
    os.makedirs(os.path.join(b.d, "reading"), exist_ok=True); b.file("reading/reading.tsv", "ark\tkind\tread\tmiss\na00\tx\tyes\t\na01\tx\tyes\twrong place\na02\tx\t\t\n"); ask("the sheet of the reader", reading.result(b.d, [("a", "a00"), ("a", "a01"), ("a", "a02")]), (2, ["a01: wrong place"])); return bad
def main():
    vocab = sys.argv[sys.argv.index("--vocab") + 1] if "--vocab" in sys.argv else None
    with tempfile.TemporaryDirectory() as d: b = Bench(vocab, d); bad = correct(b) + seen(b) + patterns(b) + everywhere(b) + counted(b) + judged(b) + rules(b)
    sys.exit(1 if bad else 0)
if __name__ == "__main__": main()
