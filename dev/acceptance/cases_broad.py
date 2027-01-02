"""Small records for what the broad development lot taught (broad.plan): each output that is right and was raised, and the wrong one that the same
rule must still see. The same form as cases_lots.py."""
import fixtures as X
from fixtures import f
from cases import im, um, many, dc, mods, marc, nt, la, TITLE, IMPRINT
from cases_lots import says
from cases_model import compound
F, S = "false", "source"

SCORE = im(many("024", ("a", "979-0-04-201480-1"), ("b", "br."), ("z", "979-0-04-201480-2"), ("d", "12 EUR")))
PAPER = um(many("010", ("a", "2-07-037924-8"), ("z", "2-07-037924-7"), ("b", "br."))); SMALL_X = im(f("020", a="2-07-036822-x"))
SACRED = im(many("602", ("3", "33333339"), ("a", "Bible")))
OTHER_LIST = im(many("615", ("a", "Alpha"), ("2", "lcsh"), ind=" 1"))
PARALLEL = im(many("247", ("a", "Kleine Suite"), ("h", "2"), ("i", "Improvisation"))); KING = im(many("503", ("a", "Ordonnance"), ("h", "roi de France")))
PARTED = im(title=many("245", ("a", TITLE), ("h", "2"), ("i", "Le port"), ("e", "roman"), ind="1 "))
LETTER = im(IMPRINT(("a", "Paris"), ("d", "1725")), form="tx"); BOOK = im(IMPRINT(("a", "Paris"), ("d", "1725")), form="ax")
SITE = im(c8="010101c 1999                 frfre w   b  001 ", leader="00000n6 s 22000271  45a "); BLOG = im(c8="010101c 1999                 frfre p   b  001 ", leader="00000n6 s 22000271  45a ")
TWICE = im(many("606", ("3", "33333339"), ("a", "Ports"), ("3", "33333340"), ("x", "Histoire")), many("606", ("3", "33333340"), ("a", "Histoire"), ("3", "33333339"), ("x", "Ports")))
HIDDEN = im(title=("245", "1 ", [("a", "Le \u200bport")]))
SPELT = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1987")), IMPRINT(("c", "distribué par Gallé-Port")))
ASIDE = im(many("750", ("a", "Port et sel"), ind=" 4"), title=many("245", ("a", TITLE), ("e", "roman"), ind="1 "))
TALK = im(many("700", ("3", "18181820"), ("a", "Kerbrat"), ("m", "Yann"), ("4", "0200"))); TALK_UM = um(many("702", ("3", "18181820"), ("a", "Kerbrat"), ("b", "Yann"), ("4", "470")))
SHOP = um(many("214", ("a", "Paris"), ("b", "5, rue du Port"), ("c", "Alpha"), ("d", "1987"), ind=" 3"))
statement = lambda kind, text: nt(statements=says(kind, text))
BROAD = [
 # --- numbers
 ("qualifier of an ISMN", "im", SCORE, "mods", mods('<identifier type="ismn" displayLabel="br.">979-0-04-201480-1</identifier>'), None, F),
 ("the wrong ISMN, as a good one", "im", SCORE, "mods", mods('<identifier type="ismn">979-0-04-201480-2</identifier>'), "", F),
 ("$b after $z, of the number in $a", "um", PAPER, "marc21", marc(f("020", a="2070379248", q="br.")), None, F), ("another label", "um", PAPER, "marc21", marc(f("020", a="2070379248", q="rel.")), "", F),
 ("check character in lower case", "im", SMALL_X, "marc21", marc(f("020", a="207036822X")), None, F), ("another check character", "im", SMALL_X, "marc21", marc(f("020", a="2070368221")), "", F),
 # --- subjects
 ("a uniform title, INTERMARC 602", "im", SACRED, "marc21", marc(f("630", "07", a="Bible", _2="ram", _0="(FrPBN)33333339")), None, F), ("the same as a body", "im", SACRED, "marc21", marc(f("610", "27", a="Bible", _2="ram", _0="(FrPBN)33333339")), "", F),
 ("a body of another list, 615 second indicator 1", "im", OTHER_LIST, "marc21", marc(f("610", "20", a="Alpha")), None, F), ("the same as a person", "im", OTHER_LIST, "marc21", marc(f("600", "10", a="Alpha")), "", F),
 ("the second of two headings of the same words", "im", TWICE, "ntriples", compound("Histoire -- Ports", ("Histoire", "33333340"), ("Ports", "33333339")), None, F), ("the same, its numbers exchanged", "im", TWICE, "ntriples", compound("Histoire -- Ports", ("Histoire", "33333339"), ("Ports", "33333340")), "one element given to another", F),
 # --- titles
 ("number and title of a part, of a parallel title", "im", PARALLEL, "marc21", marc(f("246", "31", a="Kleine Suite", n="2", p="Improvisation")), None, F), ("the same exchanged", "im", PARALLEL, "marc21", marc(f("246", "31", a="Kleine Suite", n="Improvisation", p="2")), "", F),
 ("the quality of a person, as the number of a part", "im", KING, "marc21", marc(f("246", "3 ", a="Ordonnance", n="roi de France")), "", F),
 ("title of a part with its subtitle", "im", PARTED, "marc21", marc(title=f("245", "00", a=TITLE, n="2", p="Le port : roman")), None, F), ("the subtitle alone as the title of a part", "im", PARTED, "marc21", marc(title=f("245", "00", a=TITLE, n="2", p="roman")), "", F),
 ("a title that no eye can tell from the source's", "im", HIDDEN, "dc", dc(title="Le port"), None, F), ("another title", "im", HIDDEN, "dc", dc(title="Les ports"), "", F),
 ("a title of its own field", "im", ASIDE, "marc21", marc(f("246", "3 ", a="Port et sel"), title=f("245", "00", a=TITLE, b="roman")), None, F),
 # --- what is made and not published
 ("a manuscript is produced", "im", LETTER, "ntriples", statement("Production Statement", "Paris, 1725"), None, F), ("a book is published", "im", BOOK, "ntriples", statement("Production Statement", "Paris, 1725"), "", F),
 ("address of a printer", "um", SHOP, "marc21", marc(f("264", " 3", a="Paris", b="Alpha", c="1987")), None, F), ("the address as his name", "um", SHOP, "marc21", marc(f("264", " 3", a="Paris", b="5, rue du Port", c="1987")), "", F),
 ("one distributor, two spellings", "im", SPELT, "ntriples", nt(events=[("F30", "Alpha", "Paris", "1987"), ("E7", "Gallé Port", None, None)]), None, F), ("another distributor", "im", SPELT, "ntriples", nt(events=[("F30", "Alpha", "Paris", "1987"), ("E7", "Galli Port", None, None)]), "", F),
 # --- kinds of record
 ("a Web site that is updated, integrating resource", "im", SITE, "marc21", marc(kind="nai", c8=X.c008("c", "1999", "9999")), None, F), ("the same, a serial", "im", SITE, "marc21", marc(kind="nas", c8=X.c008("c", "1999", "9999")), "Web site", F),
 ("a periodical, a serial", "im", BLOG, "marc21", marc(kind="nas", c8=X.c008("c", "1999", "9999")), None, F),
 # --- functions in words
 ("curator of an exhibition", "im", TALK, "dc", dc(description="Commissaire d'exposition : Kerbrat, Yann"), None, F), ("the same, a compiler", "im", TALK, "dc", dc(description="Compilateur : Kerbrat, Yann"), "wrong function in words", F),
 ("interviewer", "um", TALK_UM, "dc", dc(description="Intervieweur : Kerbrat, Yann"), None, F), ("the same, a dedicatee", "um", TALK_UM, "dc", dc(description="Dédicataire : Kerbrat, Yann"), "wrong function in words", F),
]
OWNED = im(many("700", ("3", "18181820"), ("a", "Kerbrat"), ("m", "Yann"), ("4", "0440"), ("4", "4010"))); WHO = '<name type="personal"><namePart>Kerbrat, Yann</namePart><role><roleTerm type="code" authority="marcrelator">ill</roleTerm></role></name>'
SPOKEN = im(many("041", ("a", "eng"), ind="0 ")); SAME = im(many("606", ("3", "33333339"), ("a", "Ports"), ("3", "33333340"), ("x", "Histoire"), ("3", "33333340"), ("x", "Histoire")))
ENGLISH = lambda *xs: mods(*xs).replace(">fre<", ">eng<"); ROLE, PLATE = "function of a kept agent", "place of a print in its book or set (245 $v)"
PLAIN = im(many("606", ("3", "33333339"), ("a", "Ports"), ("g", "sculpture")))
PRINT = im(title=many("245", ("v", "P. 318 a"), ("a", TITLE), ind="1 "))
LOST = [
 ("an owner who also drew, his ownership in words", "im", OWNED, "mods", mods(WHO, "<note>Ancien possesseur : Kerbrat, Yann</note>"), ROLE, 0), ("the same, his ownership left out", "im", OWNED, "mods", mods(WHO), ROLE, 1), ("the same, said of another", "im", OWNED, "mods", mods(WHO, "<note>Ancien possesseur : Oriel, Marc</note>"), ROLE, 1),
 ("a language that the record's own 041 corrects", "im", SPOKEN, "mods", ENGLISH(), "language", 0), ("the language of 041 left out", "im", SPOKEN, "mods", mods(), "language", 1),
 ("a heading with one subdivision twice", "im", SAME, "dc", dc(subject="Ports -- Histoire"), "subject heading (6XX)", 0), ("its subdivision left out", "im", SAME, "dc", dc(subject="Ports"), "subject heading (6XX)", 1),
 ("a subject in a statement of its own", "im", PLAIN, "ntriples", statement("Subject Heading", "Ports (sculpture)"), "subject heading (6XX)", 0), ("another subject in it", "im", PLAIN, "ntriples", statement("Subject Heading", "Dunes (sculpture)"), "subject heading (6XX)", 1),
 ("place of a print in its book", "im", PRINT, "dc", dc(description="P. 318 a"), PLATE, 0), ("the same left out", "im", PRINT, "dc", dc(), PLATE, 1),
]
