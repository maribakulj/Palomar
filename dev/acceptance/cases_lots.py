"""Small records for what the lots never seen before taught: each output that is right and was raised, and the wrong one that the same rule must
still see. The same form as cases.py; LOST as in cases_words.py."""
import fixtures as X
from fixtures import f
from cases import im, um, many, dc, mods, marc, nt, la, TITLE, IMPRINT
from cases_model import la_with, made_object, compound, show
from cases_words import says, person, label
F, B, S = "false", "breach", "source"
TI = X.TI

SUITES = im(many("247", ("a", "Kleine Suite"), ("e", "op. 13"), ("b", "Improvisation"), ("e", "op. 29b")))
BROWN = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1987")), IMPRINT(("c", "distribué en France par Mindscape France")))
SENT = im(many("700", ("3", "18181820"), ("a", "Kerbrat"), ("m", "Yann"), ("4", "4020"))); SENT_UM = um(many("703", ("3", "18181820"), ("a", "Kerbrat"), ("b", "Yann"), ("4", "690")))
ATLAS = um(many("615", ("a", "Atlas"), ("2", "frTAV")), many("606", ("3", "12010336"), ("a", "Atlas"), ("2", "rameau")))
TWO_LISTS = um(many("615", ("a", "Jeux"), ("2", "lcsh")), many("615", ("a", "Jeux"), ("2", "lcgft")))
SERIES = im(many("295", ("a", "Dokeo +"))); KEY = im(many("222", ("a", "Revue du port"), ("b", "Brest")))
REACHED = um(many("200", ("a", TITLE), ("a", "Autre port"), ind="1 "))
COIN = im(IMPRINT(("d", "1554-1580")), content="tdf", form="o"); SWATCH = im(IMPRINT(("d", "1725")), content="tdf", form="p")
NUMBER = um(f("856", "4 ", u="520480")); ADDRESS = um(f("856", "4 ", u="https://example.org/r1"))
LATER = im(c8="010101q 1910     cq 1870 1910frfre     b  001 ", title=("245", "1 ", [("a", TITLE)]))
VIA = um(lang=("101", "1 ", [("a", "fre"), ("b", "eng"), ("c", "rus")]))
MAPPER = im(many("710", ("3", "18181820"), ("a", "Alpha"), ("4", "0070")))
FORMER = im(many("619", ("a", "Jeux"), ("z", "HA")))
STUDIO = im(many("726", ("3", "18181820"), ("a", "Kerbrat"), ("m", "Yann"), ("4", "0070"))); YAOUNDE = im(c8="010101s 1987                 cmfre     b  001 ")
LINKED = im(many("461", ("t", "ISSN et normes"), ("x", "1765-9337"))); CENTURY = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "2...")))
BODY = many("710", ("3", "18181820"), ("a", "Alpha"), ("4", "0070"))
LOTS = [
 # --- titles
 ("the subtitle of each parallel title", "im", SUITES, "marc21", marc(f("246", "31", a="Kleine Suite", b="op. 13"), f("246", "31", a="Improvisation", b="op. 29b")), None, F),
 ("the subtitles of two parallel titles after the first", "im", SUITES, "dc", dc(title=[TITLE, "Kleine Suite : op. 13 : op. 29b"]), "subtitle given to another title", F), ("the same", "im", SUITES, "marc21", marc(f("246", "31", a="Kleine Suite", b="op. 13 : op. 29b")), "subtitle given to another title", F),
 ("second $a of UNIMARC 200, a further title", "um", X.rec(X.BOOK, "", [("100", "  ", [("a", "20010101d1987    m  y0frey50      ba")]), ("101", "0 ", [("a", "fre")]), f("102", a="FR"), ("200", "1 ", [("a", TITLE), ("a", "Autre port")])], "UNIMARC", "00000cam  22002771  450 "), "dc", dc(title=[TITLE, "Autre port"]), None, F),
 ("key title and its qualifier", "im", KEY, "marc21", marc(f("222", " 0", a="Revue du port", b="(Brest)")), None, F), ("another qualifier", "im", KEY, "marc21", marc(f("222", " 0", a="Revue du port", b="(Lyon)")), "absent", F),
 ("sign of a title kept", "im", SERIES, "marc21", marc(f("490", "0 ", a="Dokeo +")), None, F), ("sign of a title dropped", "im", SERIES, "marc21", marc(f("490", "0 ", a="Dokeo")), "sign of the value dropped", F),
 # --- publishers and distributors
 ("distributor in a phrase, by his name", "im", BROWN, "ntriples", nt(events=[("F30", "Alpha", "Paris", "1987"), ("E7", "Mindscape France", None, None)]), None, F), ("the phrase as his name", "im", BROWN, "ntriples", nt(events=[("E7", "distribué en France par Mindscape France", None, None)]), "function word", F), ("the same man as publisher", "im", BROWN, "ntriples", nt(events=[("F30", "Mindscape France", None, None)]), "distributor, so called", F),
 # --- functions toward a copy
 ("one who signed a copy", "im", SENT, "dc", dc(description="Auteur de l'envoi : Kerbrat, Yann"), None, F), ("the same, called a binder", "im", SENT, "dc", dc(description="Relieur : Kerbrat, Yann"), "wrong function in words", F), ("the same, by the word for all", "im", SENT, "dc", dc(description="Intervenant sur l'exemplaire : Kerbrat, Yann"), None, F),
 ("a scenarist in a provenance statement", "um", SENT_UM, "ntriples", nt(statements=says("Provenance Statement", "Scénariste : Kerbrat, Yann")), "provenance stated of one who had no copy", F),
 # --- lists and numbers of subjects
 ("a term found in two lists, no number", "um", TWO_LISTS, "marc21", marc(f("650", " 7", a="Jeux", _2="lcgft")), None, F), ("a term with a list that the record does not use", "um", TWO_LISTS, "marc21", marc(f("650", " 7", a="Jeux", _2="ram")), "another list", F),
 # --- languages
 ("language of the intermediate translation", "um", VIA, "dc", dc(description=["Langue de la traduction intermédiaire : eng", "Langue de l'original : rus"]), None, F), ("the original given as the intermediate", "um", VIA, "dc", dc(description="Langue de la traduction intermédiaire : rus"), "label that is not true", F),
 # --- addresses and dates
 ("an address", "um", ADDRESS, "marc21", marc(f("856", "4 ", u="https://example.org/r1")), None, F), ("a number in $u, as its source", "um", NUMBER, "marc21", marc(f("856", "4 ", u="520480")), "address that is none", S),
 ("earlier and later year", "im", LATER, "marc21", marc(c8=X.c008("q", "1870", "1910")), None, F), ("the later year first", "im", LATER, "marc21", marc(c8=X.c008("q", "1910", "1870")), "later year written first", F),
 ("a year known by its first figure", "im", CENTURY, "marc21", marc(c8=X.c008("s", "2uuu")), None, F), ("another millennium", "im", CENTURY, "marc21", marc(c8=X.c008("s", "3uuu")), "date that is not the source's", F),
 ("Cameroon", "im", YAOUNDE, "marc21", marc(c8=X.c008("s", "1987", country="cm ")), None, F), ("Cambodia for Cameroon", "im", YAOUNDE, "marc21", marc(c8=X.c008("s", "1987", country="cb ")), "country", F),
 # --- agents and related records
 ("agent of field 726", "im", STUDIO, "dc", dc(contributor="Kerbrat, Yann"), None, F), ("another agent", "im", STUDIO, "dc", dc(contributor="Kerbrat, Jean"), "agent", F),
 ("a related title that holds the word ISSN", "im", LINKED, "dc", dc(relation="ISSN et normes"), None, F), ("another title", "im", LINKED, "dc", dc(relation="ISSN et règles"), "related resource", F),
 # --- objects
 ("the making of a sample of cloth", "im", SWATCH, "ntriples", made_object(title=TITLE, date="1725"), None, F), ("another year", "im", SWATCH, "ntriples", made_object(title=TITLE, date="1752"), "absent", F),
]
MUSEUM = im(many("710", ("3", "18181820"), ("a", "Musée du port"), ("c", "Brest"), ("4", "0070"))); body = lambda n: marc(many("710", ("a", n), ("0", "(FrPBN)18181820"), ("4", "aut"), ind="2 "))
REPRINT = im(c8="010101s 1987     fs 1835      frfre     b  001 "); OLD = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1987"), ("r", "A Paris, chez la veuve Alpha")))
QUAL, ORIG, WORDING, MADE, LIST = "qualifier of the name of a kept agent", "date of what a reproduction reproduces (008/100)", "place, printer or wording of an old imprint (260 $e $f $g $h $r)", "date of the making of an object, as an event (E12)", "list that a kept heading comes from"
COINED = la_with({"class": "HumanMadeObject", "lang": None, "statements": says("Production Statement", "1554-1580")})
GND = um(many("615", ("a", "Jeux"), ("2", "GND")))
LOST = [
 ("qualifier of a body", "im", MUSEUM, "marc21", body("Musée du port (Brest)"), QUAL, 0), ("qualifier of a body left out", "im", MUSEUM, "marc21", body("Musée du port"), QUAL, 1),
 ("date of the original", "im", REPRINT, "marc21", marc(c8=X.c008("r", "1987", "1835")), ORIG, 0), ("date of the original left out", "im", REPRINT, "marc21", marc(), ORIG, 1),
 ("imprint as transcribed", "im", OLD, "marc21", marc(f("500", a="A Paris, chez la veuve Alpha")), WORDING, 0), ("imprint as transcribed left out", "im", OLD, "marc21", marc(f("260", a="Paris", b="Alpha", c="1987")), WORDING, 1),
 ("date of a coin by its making", "im", COIN, "ntriples", made_object(title=TITLE, date="1554"), MADE, 0), ("date of a coin in words alone", "im", COIN, "linked-art", COINED, MADE, 1),
 ("list that has a code", "um", GND, "marc21", marc(f("650", " 7", a="Jeux", _2="gnd")), LIST, 0), ("list that has a code, left out", "um", GND, "marc21", marc(f("650", " 4", a="Jeux")), LIST, 1),
]
