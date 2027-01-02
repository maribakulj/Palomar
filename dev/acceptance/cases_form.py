"""Small records for what an output says otherwise than by the text of its elements (form.py, form_marc.py, form_graph.py): an indicator, a coded position,
an attribute, an encoded date. The same form as cases.py; inject.py makes the other faults."""
from cases import im, um, many, mods, marc, dc, nt, la, origin, IMPRINT, TITLE
from fixtures import f, c008, TI, nm
import fixtures as X
from cases_model import la_with
F, B = "false", "breach"
OURS = "before our era given as one of our era"
COIN = im(many("260", ("d", "475-470 av. J.-C.")), content="tdf", c8="010101m-0475-0470            frgrc     b  001 ")
BETWEEN = lambda a, b, enc="w3cdtf": origin('<dateCreated encoding="%s" point="start">%s</dateCreated><dateCreated encoding="%s" point="end">%s</dateCreated>' % (enc, a, enc, b), "production")
GREEK = dict(c8=c008("b", "    ").replace("fre  ", "grc  "), kind="nrm")
ARTICLE = im(title=("245", "1 ", [("a", "Les digues")])); THESE = im(title=("245", "1 ", [("a", "Latitudes")]))
LES = lambda n: marc(title=f("245", "0%d" % n, a="Les digues")); LAT = lambda n: marc(title=f("245", "0%d" % n, a="Latitudes"))
SCORE = im(content="txt", leader="00000n6 m 22000271  45a ", form="t "); PRINTED = im()
SERIES = im(many("295", ("a", "Rives"), ("v", "12")), IMPRINT(("a", "Lyon"), ("c", "Alpha"), ("d", "1987")))
TWO_SERIES = im(many("295", ("a", "Rives"), ("v", "12")), many("295", ("a", "Marées"), ("v", "3")))
GAME = im(many("028", ("e", "Alpha"), ("a", "PX 4012")), content="cop"); DISC = im(many("028", ("e", "Alpha"), ("a", "PX 4012")), content="prm")
NUM = lambda i: marc(f("028", i + "2", a="PX 4012", b="Alpha"), kind="nmm")
ERRONEOUS = um(many("010", ("z", "2-07-037924-7"))); GOOD_ISBN = um(many("010", ("a", "2-07-037924-8")))
REVERSED = um(many("210", ("a", "Lyon"), ("c", "Alpha"), ("d", "1890-1855")))
SPAN = um(many("210", ("a", "Lyon"), ("c", "Alpha"), ("d", "1961-1962")))
FREE = um(f("610", "0 ", a="Oyats")); PLACE = im(many("607", ("3", "33333333"), ("a", "Bretagne")))
THESIS = um(f("328", " 0", b="Thèse de doctorat", c="Lettres", e="Lyon 2", d="1987")); PLAIN = um(f("300", a="Papier vergé à grandes marges"))
AUD = im(f("369", a="Adolescents - À partir de 13 ans", _2="Electre")); OWNER = im(many("700", ("3", "13891733"), ("a", "Boulanger"), ("m", "Nadia"), ("4", "4010"), ("4", "0320")))
HELD = '<location><holdingSimple><copyInformation><note type="ownership">%s</note></copyInformation></holdingSimple></location>'
CRITIC = im(f("833", a="Un manuel clair et complet.")); SUMMARY = um(f("330", a="Un pêcheur rentre au port.")); PAPER = im(many("285", ("g", "pap")))
DOUBTFUL = um(many("702", ("3", "12075877"), ("a", "Rochefort"), ("b", "Charles de"), ("4", "330"))); WHO = '<name type="personal"><namePart>Rochefort, Charles de</namePart><role><roleTerm type="text">%s</roleTerm></role></name>'
ATARI = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("c", "distribuido por Atari"), ("d", "1987")))
DIST = lambda v: la(events=[("F30", "Alpha", "Paris", "1987"), ("E7", "Zzz", None, None)]).replace("Zzz", v)
# from the reading by hand of 25 records
WORKED = im(many("100", ("3", "15151515"), ("a", "Lormel"), ("m", "Anne"), ("4", "0220")), many("144", ("a", "Ständchen"), ("l", "Arr. pour orgue"))); NAMELESS = im(many("145", ("a", "Ars moriendi")))
CHOSEN = im(many("100", ("3", "15151515"), ("a", "Lormel"), ("m", "Anne"), ("4", "0220")), many("144", ("a", "Ständchen"), ("l", "Choix")))
BOOK_AND_DISC = im(many("028", ("e", "Alpha"), ("a", "8793"), ("b", "livre"), ("a", "70152"), ("b", "disque compact")), content="prm"); AUTHOR = nm("100", "Lormel, Anne", "cmp", "15151515")
NUMBER_OF = lambda i, n, q: marc(f("028", i + "0", a=n, b="Alpha", q=q), kind="njm")
LINKED = lambda u: la_with(subject_of=[{"type": "LinguisticObject", "digitally_carried_by": [{"type": "DigitalObject", "access_point": [{"id": u, "type": "DigitalObject"}]}]}])
FAN_AND_TEXT = im(many("051", ("a", "tdf"), ("a", "sti")), title=many("245", ("a", "Le port"), ("d", "Objet"), ind="1 ")); KIT = im(many("051", ("a", "tdf"), ("a", "txt")), title=many("245", ("a", "Le port"), ("d", "Multimédia multisupport"), ind="1 "))
OF_CLASS = lambda k: la_with({"title": "Le port", "class": k, "lang": None})
FORM = [
 ("uniform title under an author", "im", CHOSEN, "marc21", marc(AUTHOR, f("240", "10", a="Ständchen", k="Choix"), title=f("245", "10", a=TITLE)), None, F), ("uniform title of a work without an author, in 240", "im", NAMELESS, "marc21", marc(f("240", "10", a="Ars moriendi")), "qualifies no main entry", B),
 ("the same as the main entry", "im", NAMELESS, "marc21", marc(f("130", "0 ", a="Ars moriendi"), title=f("245", "10", a=TITLE)), None, F),
 ("an arrangement, in $o", "im", WORKED, "marc21", marc(AUTHOR, f("240", "10", a="Ständchen", o="Arr. pour orgue"), title=f("245", "10", a=TITLE)), None, F), ("an arrangement as a form", "im", WORKED, "marc21", marc(AUTHOR, f("240", "10", a="Ständchen", k="Arr. pour orgue"), title=f("245", "10", a=TITLE)), "subfield of another", F),
 ("number of a disc beside a book", "im", BOOK_AND_DISC, "marc21", NUMBER_OF("0", "70152", "disque compact"), None, F), ("number of the book as that of a recording", "im", BOOK_AND_DISC, "marc21", NUMBER_OF("0", "8793", "livre"), "number of a kind", F), ("number of the book", "im", BOOK_AND_DISC, "marc21", NUMBER_OF("5", "8793", "livre"), None, F),
 ("an address, its access point", "um", um(f("856", "4 ", u="https://example.org/r1")), "linked-art", LINKED("https://example.org/r1"), None, F), ("a bare number as an access point", "um", um(f("856", " 2", u="162522")), "linked-art", LINKED("162522"), "no URI", B),
 ("an object that bears a picture and words, as a thing", "im", FAN_AND_TEXT, "linked-art", OF_CLASS("HumanMadeObject").replace(', "created_by": {"type": "Creation"}', ""), None, F), ("the same as an immaterial thing", "im", FAN_AND_TEXT, "linked-art", OF_CLASS("PropositionalObject"), "class PropositionalObject", F), ("the same as an image", "im", FAN_AND_TEXT, "linked-art", OF_CLASS("VisualItem"), "class VisualItem", F),
 ("a kit with an object in it, as an immaterial thing", "im", KIT, "linked-art", OF_CLASS("PropositionalObject"), None, F),
 ("a year before our era, in Dublin Core, as of ours", "im", COIN, "dc", dc(date="0475-0470", language="grc"), OURS, F), ("the same, in words", "im", COIN, "dc", dc(date="475-470 av. J.-C.", language="grc"), None, F),
 ("a year before our era, w3cdtf 0475", "im", COIN, "mods", mods(BETWEEN("0475", "0470")).replace(">fre<", ">grc<"), OURS, F), ("the same, -0474 (ISO 8601 has a year 0)", "im", COIN, "mods", mods(BETWEEN("-0474", "-0469", "iso8601")).replace(">fre<", ">grc<"), None, F),
 ("a year before our era, 008 m04750470", "im", COIN, "marc21", marc(c8=c008("m", "0475", "0470").replace("fre  ", "grc  "), kind="nrm"), OURS, F), ("the same, 008/06 b and blanks", "im", COIN, "marc21", marc(**GREEK), None, F),
 ("an article passed over: Les", "im", ARTICLE, "marc21", LES(4), None, F), ("an article not passed over whole: Les", "im", ARTICLE, "marc21", LES(3), "filing", F), ("a word that begins like an article: Latitudes", "im", THESE, "marc21", LAT(2), "filing", F), ("the same, nothing passed over", "im", THESE, "marc21", LAT(0), None, F),
 ("nonSort that is no article", "im", THESE, "mods", mods(title="<titleInfo><nonSort>La</nonSort><title>titudes</title></titleInfo>"), "", F),
 ("print said to be a manuscript", "im", PRINTED, "marc21", marc(kind="ntm"), "said to be a manuscript", F), ("manuscript said to be printed", "im", SCORE, "marc21", marc(kind="nam"), "a manuscript said to be printed", F), ("manuscript, LDR/06 t", "im", SCORE, "marc21", marc(kind="ntm"), None, F),
 ("490 traced, and its 830", "im", SERIES, "marc21", marc(f("490", "1 ", a="Rives", v="12"), f("830", " 0", a="Rives", v="12")), None, F), ("490 said to be traced, no 830", "im", SERIES, "marc21", marc(f("490", "1 ", a="Rives", v="12")), "490 first indicator 1 and no 8XX", B),
 ("490 said not to be traced, and its 830", "im", SERIES, "marc21", marc(f("490", "0 ", a="Rives", v="12"), f("830", " 0", a="Rives", v="12")), "490 first indicator 0 and an 8XX", B),
 ("two series, each with its number", "im", TWO_SERIES, "marc21", marc(f("490", "0 ", a="Rives", v="12"), f("490", "0 ", a="Marées", v="3")), None, F), ("two series, their numbers exchanged", "im", TWO_SERIES, "marc21", marc(f("490", "0 ", a="Rives", v="3"), f("490", "0 ", a="Marées", v="12")), "", F),
 ("number of a game said to be of a recording", "im", GAME, "marc21", NUM("0"), "number of a kind", F), ("number of a game, other", "im", GAME, "marc21", NUM("5"), None, F), ("number of a disc", "im", DISC, "marc21", NUM("0").replace("00000nmm", "00000njm"), None, F),
 ("a good ISBN called invalid", "um", GOOD_ISBN, "mods", mods('<identifier type="isbn" invalid="yes">2-07-037924-8</identifier>'), "a good number called invalid", F), ("a wrong ISBN called invalid", "um", ERRONEOUS, "mods", mods('<identifier type="isbn" invalid="yes">2-07-037924-7</identifier>'), None, F),
 ("a span", "um", SPAN, "mods", mods(origin('<dateIssued encoding="w3cdtf" point="start">1961</dateIssued><dateIssued encoding="w3cdtf" point="end">1962</dateIssued>')), None, F), ("its bounds exchanged", "um", SPAN, "mods", mods(origin('<dateIssued encoding="w3cdtf" point="start">1962</dateIssued><dateIssued encoding="w3cdtf" point="end">1961</dateIssued>')), "bounds of a span", F),
 ("a doubt that the source states", "im", im(IMPRINT(("d", "[1987?]"))), "mods", mods(origin('<dateIssued qualifier="questionable">1987</dateIssued>')), None, F), ("a doubt that it does not", "im", im(IMPRINT(("d", "1987"))), "mods", mods(origin('<dateIssued qualifier="questionable">1987</dateIssued>')), "a doubt about a date", F),
 ("a free term, of no kind", "um", FREE, "marc21", marc(f("653", a="Oyats")), None, F), ("a free term given as a person", "um", FREE, "marc21", marc(f("653", " 1", a="Oyats")), "given as another kind", F),
 ("a free term that is a person, by its dates", "im", im(f("619", " 0", a="Henri IV (roi de France ; 1553-1610)")), "marc21", marc(f("653", " 1", a="Henri IV (roi de France ; 1553-1610)")), None, F),
 ("a place as a place", "im", PLACE, "mods", mods("<subject><geographic>Bretagne</geographic></subject>"), None, F), ("a place as a topic", "im", PLACE, "mods", mods("<subject><topic>Bretagne</topic></subject>"), "", F),
 ("the note of a thesis", "um", THESIS, "marc21", marc(f("502", a="Thèse de doctorat : Lettres : Lyon 2 : 1987")), None, F), ("any note given as that of a thesis", "um", PLAIN, "marc21", marc(f("502", a="Papier vergé à grandes marges")), "note of a kind", F),
 ("the title said to be in French", "um", um(), "dc", dc().replace("<dc:title>", '<dc:title xml:lang="fr">'), None, F), ("the title said to be in German", "um", um(), "dc", dc().replace("<dc:title>", '<dc:title xml:lang="de">'), "a language given to a text", F),
 ("an audience of Electre (369 $a)", "im", AUD, "mods", mods("<targetAudience>Adolescents - À partir de 13 ans</targetAudience>"), None, F), ("any note given as an audience", "um", PLAIN, "mods", mods("<targetAudience>Papier vergé à grandes marges</targetAudience>"), "an audience that the source", F),
 ("numbering of a serial without words", "um", um(f("207", " 0", a="[...]")), "mods", mods('<note type="date/sequential designation">[...]</note>'), None, F), ("numbering that the source does not have", "um", PLAIN, "mods", mods('<note type="date/sequential designation">[...]</note>'), "note of a kind", F),
 ("two functions toward a copy, one name", "im", OWNER, "mods", mods(HELD % "Ancien possesseur, Destinataire de lettres : Boulanger, Nadia"), None, F),
 ("includes translations, UNIMARC 101 2", "um", um(lang=("101", "2 ", [("a", "fre"), ("a", "ara")])), "marc21", marc(("041", "1 ", [("a", "fre"), ("a", "ara")])), None, F),
 ("a review, so called", "im", CRITIC, "mods", mods('<abstract displayLabel="Review">Un manuel clair et complet.</abstract>'), None, F), ("a summary called a review", "um", SUMMARY, "mods", mods('<abstract displayLabel="Review">Un pêcheur rentre au port.</abstract>'), "a summary called a review", F),
 ("the word of the code pap", "im", PAPER, "dc", dc(description="Technique et support : papier"), None, F), ("another word for it", "im", PAPER, "dc", dc(description="Technique et support : verre"), "", F),
 ("UNIMARC 330, presumed or claimed", "um", DOUBTFUL, "mods", mods(WHO % "Auteur présumé ou prétendu"), None, F), ("UNIMARC 330, said to be certain", "um", DOUBTFUL, "mods", mods(WHO % "Auteur du texte"), "wrong function", F), ("UNIMARC 330, called a continuer", "um", DOUBTFUL, "mods", mods(WHO % "Continuateur"), "wrong function", F),
 ("the distributor of the activity, in words", "im", ATARI, "linked-art", DIST("Atari"), None, F), ("the publisher of it as its distributor, in words", "im", ATARI, "linked-art", DIST("Alpha"), "", F),
]
# (what, source format, record, target, output, how many raw codes it shows as words: rawcodes.py)
PRINT = im(many("285", ("f", "estampe"), ("g", "pap"))); DUBBED = im(many("041", ("a", "fre"), ("e", "por"))); CITY = im(many("641", ("a", "payur")))
RAW = [("the code of a material in a note", "im", PRINT, "dc", dc(description="Technique et support : pap"), 1), ("its word", "im", PRINT, "dc", dc(description="Technique et support : papier"), 0),
 ("the code of a language in a note", "im", DUBBED, "dc", dc(description="Langue des sous-titres : por"), 1), ("its name", "im", DUBBED, "dc", dc(description="Langue des sous-titres : portugais"), 0), ("the code of a language in dc:language", "im", DUBBED, "dc", dc(), 0),
 ("the code of a genre", "im", CITY, "mods", mods("<genre>payur</genre>"), 1), ("the code of a language in a statement", "im", DUBBED, "ntriples", nt(statements=[("Language Statement", "por")]), 1)]
