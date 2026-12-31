#!/usr/bin/env python3
"""Does the checker see errors? Two invented records, their correct outputs written by hand from the standards, then one error
injected at a time. The correct outputs must raise nothing confirmed; each injected error must raise at least one finding of
the expected family that the correct output does not raise.   python3 -I selftest.py [--vocab DIR]"""
import os, sys; sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import json, re, tempfile
import accept, source, tables as T

A, B = "cb99000001b", "cb99000002c"
def rec(ark, no, c8, fields, fmt="INTERMARC", leader="00000n6 m 22000271  45a "):
    fs = "".join('<mxc:datafield tag="%s" ind1="%s" ind2="%s">%s</mxc:datafield>' % (t, i[0], i[1], "".join('<mxc:subfield code="%s">%s</mxc:subfield>' % x for x in s)) for t, i, s in fields)
    return '<mxc:record id="ark:/12148/%s" format="%s" type="Bibliographic"><mxc:leader>%s</mxc:leader><mxc:controlfield tag="001">%s</mxc:controlfield><mxc:controlfield tag="003">http://catalogue.bnf.fr/ark:/12148/%s</mxc:controlfield>%s%s</mxc:record>' % (ark, fmt, leader, no, ark, c8 and '<mxc:controlfield tag="008">%s</mxc:controlfield>' % c8, fs)
wrap = lambda rs: '<mxc:collection xmlns:mxc="info:lc/xmlns/marcxchange-v2">%s</mxc:collection>' % "".join(rs)
IM = wrap([rec(A, "FRBNF990000010000001", "010101s 1987                 frfre     b  001 ", [
    ("020", "  ", [("a", "2-07-037924-6")]), ("041", "  ", [("a", "fre"), ("c", "eng")]), ("051", "  ", [("a", "txt"), ("b", "n")]),
    ("100", "  ", [("3", "11111111"), ("a", "Drêve"), ("m", "Élodie"), ("d", "1901-1977"), ("4", "0070")]),
    ("145", " 3", [("3", "22222222"), ("a", "The salt harbour"), ("m", "français")]),
    ("245", "1 ", [("a", "Le *port de sel"), ("d", "Texte imprimé"), ("e", "récit d'une traversée"), ("h", "2"), ("i", "L'hiver"), ("f", "Élodie Drêve"), ("g", "trad. par Paul Quenneville")]),
    ("260", "  ", [("a", "Lyon"), ("c", "Éditions du Môle"), ("d", "1987")]), ("270", "  ", [("a", "Dijon"), ("c", "Impr. Vauquelin"), ("d", "1988")]),
    ("280", "  ", [("a", "212 p."), ("c", "ill."), ("d", "21 cm")]), ("295", "1 ", [("a", "Rives"), ("v", "12")]), ("300", "  ", [("a", "Bibliogr. p. 209")]),
    ("606", "  ", [("3", "33333333"), ("a", "Marais salants"), ("3", "33333334"), ("y", "Bretagne"), ("3", "33333335"), ("z", "+* 1800......- 1899......+:19e siècle:")]),
    ("600", "  ", [("3", "44444444"), ("a", "Kerbrat"), ("m", "Yann"), ("d", "1820-1890")]),
    ("700", "  ", [("3", "55555555"), ("a", "Quenneville"), ("m", "Paul"), ("d", "1930-2001"), ("4", "0680")]),
    ("700", "  ", [("3", "66666666"), ("a", "Ostrowski"), ("m", "Hanna"), ("4", "0440")]),
    ("720", "  ", [("3", "77777777"), ("a", "Vauquelin"), ("m", "Jean"), ("4", "3060")]),
    ("700", "  ", [("3", "88888888"), ("a", "Bellegarde"), ("m", "Luc"), ("4", "4010")])]),
  rec(B, "FRBNF990000020000002", "010101s 1992                 frfre     b  001 ", [
    ("051", "  ", [("a", "txt"), ("b", "n")]), ("110", "  ", [("3", "99999999"), ("a", "Société des hydrographes"), ("b", "Section de Nantes"), ("4", "0070")]),
    ("245", "1 ", [("a", "Annuaire des marées"), ("d", "Texte imprimé")]), ("260", "  ", [("a", "Nantes"), ("c", "Presses de l'estuaire"), ("d", "1992")]), ("280", "  ", [("a", "96 p."), ("d", "30 cm")])])])

DC = """<collection xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata>
<dc:title>Le port de sel : récit d'une traversée. 2, L'hiver</dc:title><dc:creator>Drêve, Élodie (1901-1977)</dc:creator><dc:contributor>Quenneville, Paul</dc:contributor><dc:contributor>Ostrowski, Hanna</dc:contributor>
<dc:publisher>Éditions du Môle</dc:publisher><dc:date>1987</dc:date><dc:language>fre</dc:language><dc:format>212 p. : ill. ; 21 cm</dc:format><dc:subject>Marais salants -- Bretagne -- 19e siècle</dc:subject><dc:subject>Kerbrat, Yann (1820-1890)</dc:subject>
<dc:description>Bibliogr. p. 209</dc:description><dc:identifier>ark:/12148/cb99000001b</dc:identifier><dc:identifier>FRBNF990000010000001</dc:identifier><dc:identifier>ISBN 2-07-037924-6</dc:identifier><dc:type>text</dc:type></metadata>
<metadata><dc:title>Annuaire des marées</dc:title><dc:creator>Société des hydrographes. Section de Nantes</dc:creator><dc:publisher>Presses de l'estuaire</dc:publisher><dc:date>1992</dc:date><dc:language>fre</dc:language><dc:format>96 p. ; 30 cm</dc:format><dc:identifier>ark:/12148/cb99000002c</dc:identifier><dc:type>text</dc:type></metadata></collection>"""
MODS = """<modsCollection xmlns="http://www.loc.gov/mods/v3"><mods version="3.7"><titleInfo><nonSort>Le</nonSort><title>port de sel</title><subTitle>récit d'une traversée</subTitle><partNumber>2</partNumber><partName>L'hiver</partName></titleInfo>
<titleInfo type="uniform"><title>The salt harbour</title></titleInfo>
<name type="personal" usage="primary"><namePart>Drêve, Élodie</namePart><namePart type="date">1901-1977</namePart><role><roleTerm type="code" authority="marcrelator">aut</roleTerm></role></name>
<name type="personal"><namePart>Quenneville, Paul</namePart><role><roleTerm type="code" authority="marcrelator">trl</roleTerm></role></name><name type="personal"><namePart>Ostrowski, Hanna</namePart><role><roleTerm type="code" authority="marcrelator">ill</roleTerm></role></name>
<typeOfResource>text</typeOfResource><originInfo><place><placeTerm type="text">Lyon</placeTerm></place><publisher>Éditions du Môle</publisher><dateIssued>1987</dateIssued></originInfo><language><languageTerm type="code" authority="iso639-2b">fre</languageTerm></language>
<physicalDescription><extent>212 p. : ill. ; 21 cm</extent></physicalDescription><note>Bibliogr. p. 209</note><subject authority="rameau"><topic>Marais salants</topic><geographic>Bretagne</geographic><temporal>19e siècle</temporal></subject>
<relatedItem type="series"><titleInfo><title>Rives</title><partNumber>12</partNumber></titleInfo></relatedItem><identifier type="isbn">2070379246</identifier><identifier type="ark">ark:/12148/cb99000001b</identifier></mods>
<mods version="3.7"><titleInfo><title>Annuaire des marées</title></titleInfo><name type="corporate"><namePart>Société des hydrographes. Section de Nantes</namePart><role><roleTerm type="code" authority="marcrelator">aut</roleTerm></role></name>
<originInfo><place><placeTerm type="text">Nantes</placeTerm></place><publisher>Presses de l'estuaire</publisher><dateIssued>1992</dateIssued></originInfo><identifier type="ark">ark:/12148/cb99000002c</identifier></mods></modsCollection>"""
def m21(ld, cf, df): return '<record><leader>%s</leader>%s%s</record>' % (ld, "".join('<controlfield tag="%s">%s</controlfield>' % x for x in cf), "".join('<datafield tag="%s" ind1="%s" ind2="%s">%s</datafield>\n' % (t, i[0], i[1], "".join('<subfield code="%s">%s</subfield>' % x for x in s)) for t, i, s in df))
MARC = '<collection xmlns="http://www.loc.gov/MARC21/slim">' + m21("00000nam a2200000uu 4500", [("001", "ark:/12148/" + A), ("008", "010101s1987    fr a          000 0 fre  ")], [
    ("020", "  ", [("a", "2070379246")]), ("041", "1 ", [("a", "fre"), ("h", "eng")]), ("100", "1 ", [("a", "Drêve, Élodie"), ("d", "1901-1977"), ("4", "aut"), ("0", "(FrPBN)11111111")]), ("240", "10", [("a", "The salt harbour")]),
    ("245", "13", [("a", "Le port de sel"), ("b", "récit d'une traversée"), ("n", "2"), ("p", "L'hiver"), ("c", "Élodie Drêve ; trad. par Paul Quenneville")]),
    ("260", "  ", [("a", "Lyon"), ("b", "Éditions du Môle"), ("c", "1987"), ("e", "Dijon"), ("f", "Impr. Vauquelin"), ("g", "1988")]), ("300", "  ", [("a", "212 p."), ("b", "ill."), ("c", "21 cm")]),
    ("490", "0 ", [("a", "Rives"), ("v", "12")]), ("500", "  ", [("a", "Bibliogr. p. 209")]), ("600", "17", [("a", "Kerbrat, Yann"), ("d", "1820-1890"), ("2", "rameau"), ("0", "(FrPBN)44444444")]),
    ("650", " 7", [("a", "Marais salants"), ("z", "Bretagne"), ("y", "19e siècle"), ("2", "rameau")]), ("700", "1 ", [("a", "Quenneville, Paul"), ("4", "trl"), ("0", "(FrPBN)55555555")]), ("700", "1 ", [("a", "Ostrowski, Hanna"), ("4", "ill")]),
    ("700", "1 ", [("a", "Bellegarde, Luc"), ("4", "fmo")])]) + m21("00000nam a2200000uu 4500", [("001", "ark:/12148/" + B), ("008", "010101s1992    fr            000 0 fre  ")], [
    ("110", "2 ", [("a", "Société des hydrographes"), ("b", "Section de Nantes"), ("4", "aut")]), ("245", "10", [("a", "Annuaire des marées")]), ("260", "  ", [("a", "Nantes"), ("b", "Presses de l'estuaire"), ("c", "1992")])]) + "</collection>"
def graph():
    t = []; P = {k.split("_")[0]: T.LRM + k for k in T.LRM_PROP}; C = {k: T.CRM + k for k in ("P1_is_identified_by", "P190_has_symbolic_content", "P14_carried_out_by", "P7_took_place_at", "P4_has_time-span", "P82_at_some_time_within", "P129_is_about")}
    for k in list(C): P[k.split("_")[0]] = C[k]
    n = [0]
    def ty(s, c): t.append("<urn:x:%s> <%s> <%s> ." % (s, T.RDF_TYPE, (T.LRM if c[0] == "F" else T.CRM) + c))
    def e(s, p, o): t.append("<urn:x:%s> <%s> <urn:x:%s> ." % (s, P[p], o))
    def name(s, v, c="E41_Appellation"):
        n[0] += 1; a = "a%d" % n[0]; ty(a, c); e(s, "P1", a); t.append('<urn:x:%s> <%s> "%s" .' % (a, P["P190"], v))
    for r, title, no, uni, year, place, pub, auth, others in ((A, "Le port de sel", "FRBNF990000010000001", "The salt harbour", "1987", "Lyon", "Éditions du Môle", ("E21_Person", "Drêve, Élodie", "11111111"), [("Quenneville, Paul", "55555555"), ("Ostrowski, Hanna", "66666666")]),
                         (B, "Annuaire des marées", "FRBNF990000020000002", "Annuaire des marées", "1992", "Nantes", "Presses de l'estuaire", ("E74_Group", "Société des hydrographes. Section de Nantes", "99999999"), [])):
        k = r[-1]
        for x, c in (("M", "F3_Manifestation"), ("X", "F2_Expression"), ("W", "F1_Work"), ("mc", "F30_Manifestation_Creation"), ("xc", "F28_Expression_Creation"), ("wc", "F27_Work_Creation"), ("ts", "E52_Time-Span"), ("pl", "E53_Place"), ("pu", "E39_Actor"), ("au", auth[0])): ty(x + k, c)
        name("M" + k, title); name("M" + k, "ark:/12148/" + r, "E42_Identifier"); name("M" + k, no, "E42_Identifier")
        if r == A: name("W" + k, uni)
        e("M" + k, "R4", "X" + k); e("W" + k, "R3", "X" + k); e("wc" + k, "R16", "W" + k); e("xc" + k, "R17", "X" + k); e("xc" + k, "R19", "W" + k); e("mc" + k, "R24", "M" + k)
        e("wc" + k, "P14", "au" + k); name("au" + k, auth[1]); name("au" + k, auth[2], "E42_Identifier")
        for i, (nm, no_) in enumerate(others): ty("o%d%s" % (i, k), "E21_Person"); e("xc" + k, "P14", "o%d%s" % (i, k)); name("o%d%s" % (i, k), nm); name("o%d%s" % (i, k), no_, "E42_Identifier")
        e("mc" + k, "P14", "pu" + k); name("pu" + k, pub); e("mc" + k, "P7", "pl" + k); name("pl" + k, place); e("mc" + k, "P4", "ts" + k); t.append('<urn:x:ts%s> <%s> "%s" .' % (k, P["P82"], year))
    ty("sj", "E55_Type"); e("Xb", "P129", "sj"); name("sj", "Marais salants -- Bretagne -- 19e siècle")
    return "\n".join(t) + "\n"
NT = graph()
LA = "\n".join(json.dumps(o, ensure_ascii=False) for o in [{"@context": "https://linked.art/ns/v1/linked-art.json", "id": "urn:x:M", "type": "LinguisticObject", "_label": "Le port de sel",
  "identified_by": [{"type": "Name", "content": "Le port de sel"}, {"type": "Identifier", "content": "ark:/12148/" + A}], "created_by": {"type": "Creation", "carried_out_by": [{"type": "Person", "_label": "Drêve, Élodie"}]},
  "used_for": [{"type": "Activity", "classified_as": [{"id": "http://vocab.getty.edu/aat/300054686", "type": "Type", "_label": "Publishing"}], "carried_out_by": [{"type": "Group", "_label": "Éditions du Môle"}], "took_place_at": [{"type": "Place", "_label": "Lyon"}], "timespan": {"type": "TimeSpan", "identified_by": [{"type": "Name", "content": "1987"}]}}]},
  {"id": "urn:x:N", "type": "LinguisticObject", "_label": "Annuaire des marées", "identified_by": [{"type": "Name", "content": "Annuaire des marées"}, {"type": "Identifier", "content": "ark:/12148/" + B}]}])
GOOD = {"dc": DC, "mods": MODS, "marc21": MARC, "ntriples": NT, "linked-art": LA}

def sub(a, b, n=1):
    def f(s):
        if a not in s: raise AssertionError("the injection does not apply: " + a)
        return s.replace(a, b) if n == 0 else s.replace(a, b, n)
    return f
def seq(*fs):
    def f(s):
        for x in fs: s = x(s)
        return s
    return f
def swap(a, b): return seq(sub(a, "\0", 0), sub(b, a, 0), sub("\0", b, 0))
def nt_del(rx):
    def f(s):
        o = [l for l in s.split("\n") if not re.search(rx, l)]; assert len(o) < len(s.split("\n")); return "\n".join(o)
    return f
R = lambda n: T.LRM + next(k for k in T.LRM_PROP if k.startswith(n + "_"))
Q = T.CRM
MUT = [  # (what is broken, target, mutation, family expected, level)
 ("translator written creator", "dc", sub("<dc:contributor>Quenneville, Paul</dc:contributor>", "<dc:creator>Quenneville, Paul</dc:creator>"), "written creator", "confirmed"),
 ("main author written contributor", "dc", sub("<dc:creator>Drêve, Élodie (1901-1977)</dc:creator>", "<dc:contributor>Drêve, Élodie (1901-1977)</dc:contributor>"), "written contributor", "confirmed"),
 ("former owner written creator", "dc", sub("<dc:contributor>Quenneville, Paul</dc:contributor>", "<dc:creator>Bellegarde, Luc</dc:creator>"), "former owner", "confirmed"),
 ("printer written publisher", "dc", sub("Éditions du Môle", "Impr. Vauquelin"), "publisher taken from another role", "confirmed"),
 ("place written date", "dc", sub("<dc:date>1987<", "<dc:date>Lyon<"), "taken from another role", "confirmed"),
 ("date of printing written date of publication", "dc", sub("<dc:date>1987<", "<dc:date>1988<"), "date taken from another role", "confirmed"),
 ("wrong date (digits swapped)", "dc", sub("<dc:date>1987<", "<dc:date>1978<"), "A ", "confirmed"),
 ("wrong date of a century", "mods", sub("<dateIssued>1987<", "<dateIssued>1887<"), "A ", "confirmed"),
 ("accents dropped from a title", "dc", sub("récit d'une traversée", "recit d'une traversee"), "A ", "confirmed"),
 ("accents dropped from a name", "marc21", sub("Drêve, Élodie", "Dreve, Elodie"), "agent name", "confirmed"),
 ("title truncated", "mods", sub("<title>port de sel<", "<title>port de<"), "truncated: title", "confirmed"),
 ("name truncated", "mods", sub("<namePart>Drêve, Élodie<", "<namePart>Drêve<"), "truncated: agent name", "confirmed"),
 ("corporate name cut to its parent body", "marc21", sub('<subfield code="b">Section de Nantes</subfield>', ""), "truncated: agent name", "confirmed"),
 ("two fields merged in one value", "marc21", sub("Le port de sel</subfield>", "Le port de sel Lyon</subfield>"), "A ", "confirmed"),
 ("subtitle merged in the title proper", "marc21", sub('Le port de sel</subfield><subfield code="b">récit', "Le port de sel : récit"), "title proper merged", "confirmed"),
 ("invented value", "dc", sub("<dc:publisher>Éditions du Môle", "<dc:publisher>Gallimard"), "absent from the source: publisher", "confirmed"),
 ("mojibake", "dc", sub("Annuaire des marées", "Annuaire des marÃ©es"), "A ", "confirmed"),
 ("replacement character", "mods", sub("Annuaire des marées", "Annuaire des mar\ufffdes"), "control or replacement", "confirmed"),
 ("language of the original given as that of the text", "mods", sub('iso639-2b">fre<', 'iso639-2b">eng<'), "language in another role", "confirmed"),
 ("invented language", "dc", sub("<dc:language>fre", "<dc:language>ger"), "absent: language", "confirmed"),
 ("ISBN with a wrong digit", "marc21", sub("2070379246", "2070379247"), "identifier", "confirmed"),
 ("identifier of the other record", "dc", sub("FRBNF990000010000001", "FRBNF990000020000002"), "identifier", "confirmed"),
 ("series written title of the record", "mods", sub("<nonSort>Le</nonSort><title>port de sel<", "<title>Rives<"), "title_main taken from another role", "confirmed"),
 ("translator given the author's function", "marc21", sub('<subfield code="4">trl<', '<subfield code="4">aut<'), "wrong function", "confirmed"),
 ("function swapped between two agents", "mods", swap(">trl<", ">ill<"), "wrong function", "confirmed"),
 ("subject written as a note is accepted, a title as subject is not", "dc", sub("<dc:subject>Kerbrat, Yann (1820-1890)", "<dc:subject>Annuaire des marées"), "subject", "confirmed"),
 ("subject loses its subdivisions", "marc21", sub('<subfield code="z">Bretagne</subfield><subfield code="y">19e siècle</subfield>', ""), "truncated: subject", "confirmed"),
 ("topic tagged as a geographic name", "marc21", sub('tag="650"', 'tag="651"'), "subject kind", "confirmed"),
 ("person tagged as a corporate body", "marc21", sub('tag="700"', 'tag="710"'), "given as corporate", "confirmed"),
 ("authority number of another person", "marc21", sub("(FrPBN)55555555", "(FrPBN)66666666"), "another authority's id", "confirmed"),
 ("245 duplicated", "marc21", lambda s: re.sub(r'(<datafield tag="245".*?</datafield>)', r"\1\1", s, count=1), "non-repeatable field", "confirmed"),
 ("second 1XX", "marc21", sub('<datafield tag="700" ind1="1" ind2=" "><subfield code="a">Quenneville', '<datafield tag="110" ind1="1" ind2=" "><subfield code="a">Quenneville'), "more than one 1XX", "confirmed"),
 ("$b of 245 repeated", "marc21", sub('<subfield code="n">2<', '<subfield code="b">2<'), "non-repeatable subfield", "confirmed"),
 ("245 removed", "marc21", lambda s: re.sub(r'<datafield tag="245".*?</datafield>', "", s, count=1), "mandatory field", "confirmed"),
 ("text typed as notated music", "marc21", sub("00000nam", "00000ncm"), "LDR/06", "confirmed"),
 ("monograph typed as serial", "marc21", sub("00000nam", "00000nas"), "LDR/07", "confirmed"),
 ("country wrong in 008", "marc21", sub("1987    fr ", "1987    gw "), "country", "confirmed"),
 ("place and publisher swapped", "marc21", seq(sub('"a">Lyon<', '"a">Éditions du Môle<'), sub('"b">Éditions du Môle<', '"b">Lyon<')), "taken from another role", "confirmed"),
 ("place of printing written place of publication", "mods", sub(">Lyon<", ">Dijon<"), "place taken from another role", "confirmed"),
 ("record dropped", "dc", lambda s: re.sub(r"<metadata><dc:title>Annuaire.*?</metadata>", "", s, flags=re.S), "whole record is absent", "confirmed"),
 ("record written twice", "dc", lambda s: re.sub(r"(<metadata><dc:title>Annuaire.*?</metadata>)", r"\1\1", s, flags=re.S), "written 2 times", "confirmed"),
 ("values moved to the other record", "dc", seq(sub("<dc:publisher>Presses de l'estuaire</dc:publisher>", ""), sub("<dc:publisher>Éditions du Môle", "<dc:publisher>Presses de l'estuaire</dc:publisher><dc:publisher>Éditions du Môle")), "absent from the source: publisher", "confirmed"),
 ("not well-formed", "mods", sub("</modsCollection>", ""), "not well-formed", "confirmed"),
 ("element MODS does not have", "mods", sub("<note>Bibliogr. p. 209</note>", "<remark>Bibliogr. p. 209</remark>"), "XSD", "confirmed"),
 ("R16 and R17 swapped", "ntriples", swap("<%s>" % R("R16"), "<%s>" % R("R17")), "RDF ", "confirmed"),
 ("a property that does not exist", "ntriples", sub("R4_embodies", "R4_embodied_by"), "does not exist", "confirmed"),
 ("a class that does not exist", "ntriples", sub("F3_Manifestation>", "F3_Manifestation_Product_Type>"), "does not exist", "confirmed"),
 ("author of one record on the work of the other", "ntriples", seq(sub("urn:x:wcb> <%sP14_carried_out_by> <urn:x:aub" % Q, "urn:x:wcb> <%sP14_carried_out_by> <urn:x:auc" % Q), sub("urn:x:wcc> <%sP14_carried_out_by> <urn:x:auc" % Q, "urn:x:wcc> <%sP14_carried_out_by> <urn:x:aub" % Q)), "agent name", "confirmed"),
 ("publisher on the creation of the Expression", "ntriples", sub("urn:x:xcb> <%sP14_carried_out_by> <urn:x:o0b" % Q, "urn:x:xcb> <%sP14_carried_out_by> <urn:x:pub" % Q), "agent taken from another role", "confirmed"),
 ("translator on the creation of the Work", "ntriples", sub("urn:x:xcb> <%sP14_carried_out_by> <urn:x:o0b" % Q, "urn:x:wcb> <%sP14_carried_out_by> <urn:x:o0b" % Q), "contributor to the expression", "confirmed"),
 ("author on the creation of the Manifestation", "ntriples", sub("urn:x:wcb> <%sP14_carried_out_by> <urn:x:aub" % Q, "urn:x:mcb> <%sP14_carried_out_by> <urn:x:aub" % Q), "taken from another role", "confirmed"),
 ("two Works merged", "ntriples", sub("urn:x:Wc>", "urn:x:Wb>", 0), "sharing one Work", "confirmed"),
 ("two Manifestations merged", "ntriples", sub("urn:x:Mc>", "urn:x:Mb>", 0), "two records merged", "confirmed"),
 ("two persons merged", "ntriples", sub("urn:x:o1b>", "urn:x:o0b>", 0), "two authority records", "confirmed"),
 ("creation event without its product", "ntriples", nt_del(r"urn:x:xcb> <\S+R17_created"), "with no F2", "confirmed"),
 ("N-Triples syntax", "ntriples", sub('"Le port de sel" .', '"Le port de sel .'), "syntax", "confirmed"),
 ("place of the other record", "ntriples", swap("mcb> <%sP7_took_place_at" % Q, "mcc> <%sP7_took_place_at" % Q), "absent from the source: place", "confirmed"),
 ("Linked Art: translator absent, printer as publisher", "linked-art", sub("Éditions du Môle", "Impr. Vauquelin"), "publisher taken from another role", "confirmed"),
 ("Linked Art: wrong year", "linked-art", sub('"1987"', '"1897"'), "A ", "confirmed"),
 ("Linked Art: production for publication", "linked-art", sub("300054686", "300054713"), "taken from another role", "confirmed"),
 ("initial article dropped", "marc21", sub("Le port de sel", "port de sel"), "truncated: title", "confirmed"),
 ("title parts put in another order", "dc", sub("Le port de sel : récit d'une traversée", "récit d'une traversée : Le port de sel"), "another order", "read"),
 # known limits: what these rules cannot confirm
 ("limit: function of an agent left out (counted in the retention table only)", "marc21", sub('<subfield code="4">trl</subfield>', ""), None, None),
 ("limit: a whole statement left out (counted in the retention table only)", "dc", sub("<dc:language>fre</dc:language>", ""), None, None),
 ("limit: a former owner given his right function, on a record of the edition", "marc21", sub("Ostrowski, Hanna</subfield><subfield code=\"4\">ill", "Bellegarde, Luc</subfield><subfield code=\"4\">fmo"), None, None),
]
def run(target, text, vocab, d):
    p = os.path.join(d, "x." + target); open(p, "w", encoding="utf-8").write(text)
    src = os.path.join(d, "im.xml"); open(src, "w", encoding="utf-8").write(IM)
    r = accept.Run(vocab); r.check_file(source.read(src, "im"), "im", target, p); return r
def main():
    vocab = sys.argv[sys.argv.index("--vocab") + 1] if "--vocab" in sys.argv else None; bad = 0
    with tempfile.TemporaryDirectory() as d:
        base = {}
        for t, x in GOOD.items():
            fs = run(t, x, vocab, d).find; base[t] = {(f["family"], f["output"]) for f in fs}; c = [f for f in fs if f["level"] == "confirmed"]
            print("%-10s correct output: %d confirmed, %d to read" % (t, len(c), len(fs) - len(c))); bad += len(c)
            for f in fs: print("    ", f["level"], f["family"], f["output"][:80], "|", f["note"][:80])
        n = k = 0
        for what, t, m, fam, lv in MUT:
            r = run(t, m(GOOD[t]), vocab, d); new = [f for f in r.find if (f["family"], f["output"]) not in base[t]]
            if fam is None: print("LIMIT   %-10s %s -> %s" % (t, what[7:], sorted({f["level"] + " " + f["family"] for f in new}) or "nothing")); continue
            n += 1; hit = [f for f in new if fam in f["family"] and f["level"] == lv]; k += bool(hit)
            if hit: print("seen    %-10s %-55s %s" % (t, what, hit[0]["family"]))
            else:
                print("MISSED  %-10s %-55s expected %r, got %s" % (t, what, fam, sorted({f["level"] + " " + f["family"] for f in new}))); bad += 1
        print("%d injected errors, %d detected" % (n, k))
    sys.exit(1 if bad else 0)
if __name__ == "__main__": main()
