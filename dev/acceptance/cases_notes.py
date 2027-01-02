"""Small records for the labelled notes, the terms of codes and the kinds of field that the converter adds since September 2026: each that is true
of the source, and the wrong one that the same rule must still see. The same form as cases.py."""
from cases import im, um, many, dc, mods, marc, TITLE
from fixtures import f, TI
from cases_broad import statement
from cases_words import label
F = "false"
note = lambda x: dc(description=x)
MEDAL = im(many("280", ("a", "1 médaille"), ("p", "3,2 g"), ("x", "6")), many("545", ("a", "LVDOVICVS"), ("l", "tête à droite"), ind=" 1"), many("545", ("a", "SPES"), ("l", "ancre"), ind=" 2"), content="tdf", form="o")
MAP = im(many("044", ("b", "a1978"))); SURVEY = im(many("044", ("a", "a1950"))); OLD = im(many("260", ("r", "A Paris, chez Urbain Alpha, ruë du Port. 1697"), ("e", "Paris"), ("f", "Alpha, Urbain"), ("d", "1697"), ind="1 "))
COPY = im(many("260", ("a", "Paris"), ("c", "Alpha"), ("i", "2019"), ind=" 1")); COPY_UM = um(many("214", ("a", "Paris"), ("c", "Alpha"), ind=" 0"), many("214", ("d", "C 2019"), ind=" 4"))
THESIS = im(many("328", ("a", "Thèse"), ("b", "Médecine"), ("c", "Paris"), ("d", "1874"), ("u", "431"), ind="0 ")); WRONG = im(many("020", ("a", "2-07-037924-8"), ("z", "2-07-037924-7")))
CRITIC = um(many("329", ("c", "Bravo !"), ("a", "Un port sous la brume, et du métier."))); SUMMARY = um(many("330", ("a", "Un port sous la brume, et du métier.")))
ROCK = im(many("640", ("a", "11512"), ("b", "11500"), ind="1 ")); ABOUT = im(many("890", ("a", "Né à Brest, il a pêché dix ans.")))
LISTS = im(many("615", ("a", "Arrhythmia"), ("2", "Faceted application of subject terminology"), ind=" 6")); MESH = im(many("615", ("a", "Arrhythmia"), ("2", "mesh"), ind=" 6"))
SCALE = im(many("042", ("a", "a"), ("b", "288"), ind="0 "), title=("245", "1 ", [("a", TITLE + " [1 : 288]")])); PARTED = im(many("750", ("a", "Annales"), ("h", "XXI"), ("i", "New York"), ind=" 5")); DRAWN = im(many("142", ("a", "The salt harbour"), ("m", "français"), ind="10"))
WRITER = um(many("702", ("3", "18181820"), ("a", "Kerbrat"), ("b", "Yann"), ("4", "090"))); BOOKLET = im(many("041", ("a", "hin"), ("h", "eng"), ind="3 "))
PLACED = im(many("042", ("a", "a"), ("b", "288"), ("d", "E0200000"), ind="0 ")); PLAYED = um(many("128", ("a", "sn"), ("b", "ka01"))); UNIFORM = im(many("741", ("a", "Upaniṣad"))); PRICED = im(many("020", ("a", "2-07-037924-8"), ("d", "13,90 EUR")))
MEETING = im(many("710", ("3", "18181821"), ("a", "Congrès des ports"), ("q", "3"), ("d", "1987"), ("c", "Brest"), ("4", "0070"))); body = lambda k: '<name type="%s"><namePart>Congrès des ports (3 ; 1987 ; Brest)</namePart><role><roleTerm type="code" authority="marcrelator">aut</roleTerm></role></name>' % k
scale = lambda x: "<subject><cartographics><scale>%s</scale></cartographics></subject>" % x
def pair(what, fmt, rec, target, right, wrong, family=""): return [(what, fmt, rec, target, right, None, F), (what + ": a wrong one", fmt, rec, target, wrong, family, F)]
NOTES = sum([
 pair("weight of a medal", "im", MEDAL, "dc", note("Poids : 3,2 g"), note("Dénomination : 3,2 g"), "label that is not true"),
 pair("legend of the obverse", "im", MEDAL, "dc", note("Légende du droit : LVDOVICVS"), note("Légende du revers : LVDOVICVS"), "label that is not true"),
 pair("draft of a map, 044 $b a", "im", MAP, "dc", note("Minute : 1978"), note("Lever topographique : 1978")), pair("survey of a map, 044 $a a", "im", SURVEY, "dc", note("Lever topographique : 1950"), note("Minute : 1950")),
 pair("imprint in the words of the book", "im", OLD, "dc", note("Adresse transcrite : A Paris, chez Urbain Alpha, ruë du Port. 1697"), note("Mention d'impression transcrite : A Paris, chez Urbain Alpha, ruë du Port. 1697"), "label that is not true"),
 pair("place and printer in their modern form", "im", OLD, "marc21", marc(f("264", " 1", a="Paris", b="Alpha, Urbain", c="1697")), marc(f("264", " 1", a="Paris", b="Alpha, Urbain", c="1679"))),
 pair("copyright, INTERMARC 260 $i", "im", COPY, "ntriples", statement("Copyright Statement", "2019"), statement("Edition Statement", "2019")),
 pair("number of a thesis", "im", THESIS, "dc", note("Thèse : Médecine : Paris, 1874 ; n° 431"), note("Thèse : Médecine : Paris, 1874 ; n° 413")),
 pair("wrong ISBN, in words", "im", WRONG, "dc", note("ISBN erroné : 2-07-037924-7"), note("ISBN erroné : 2-07-037924-8"), "valid number called erroneous"),
 pair("wrong ISBN, MODS invalid", "im", WRONG, "mods", mods('<identifier type="isbn" invalid="yes">2-07-037924-7</identifier>'), mods('<identifier type="isbn">2-07-037924-7</identifier>')),
 pair("a review, 520 1#", "um", CRITIC, "marc21", marc(f("520", "1 ", a="Un port sous la brume, et du métier.")), marc(f("520", a="Un port sous la brume, et du métier.")), "critical review presented as a summary"),
 pair("a summary, 520 ##", "um", SUMMARY, "marc21", marc(f("520", a="Un port sous la brume, et du métier.")), marc(f("520", "1 ", a="Un port sous la brume, et du métier.")), "summary presented as a review"),
 pair("genre that a code says", "im", ROCK, "dc", dc(type=["disco, rap", "rock"]), dc(type=["opéra"]), ""), pair("life of the author", "im", ABOUT, "dc", note("Biographie : Né à Brest, il a pêché dix ans."), note("Incipit : Né à Brest, il a pêché dix ans."), "label that is not true"),
 pair("list FAST by its name", "im", LISTS, "marc21", marc(f("650", " 7", a="Arrhythmia", _2="fast")), marc(f("650", " 0", a="Arrhythmia")), "another list"), pair("list MeSH, second indicator 2", "im", MESH, "marc21", marc(f("650", " 2", a="Arrhythmia")), marc(f("650", " 7", a="Arrhythmia", _2="fast")), "another list"),
 pair("coded scale that the title says too", "im", SCALE, "mods", *(mods(scale(x), title=TI(TITLE + " [1 : 288]")) for x in ("1:288", "1:828"))), pair("part of a variant title", "im", PARTED, "marc21", marc(f("246", "3 ", a="Annales.", n="XXI,", p="New York")), marc(f("246", "3 ", a="Annales.", n="New York,", p="XXI"))),
 pair("original title, 142", "im", DRAWN, "marc21", marc(f("765", "0 ", t="The salt harbour")), marc(f("767", "0 ", t="The salt harbour")), "relation that is not"),
 pair("writer of the dialogue", "um", WRITER, "dc", note("Dialoguiste : Kerbrat, Yann"), note("Technicien graphique : Kerbrat, Yann"), "wrong function in words"),
 pair("language of the booklet, 041 $h", "im", BOOKLET, "dc", dc(language="hin", description="Langue du matériel d'accompagnement : eng"), dc(language="hin", description="Langue des sous-titres : eng"), ""),
 pair("coordinates and scale, 034", "im", PLACED, "marc21", marc(f("034", "1 ", a="a", b="288", d="E0200000")), marc(f("034", "1 ", a="a", b="288", d="W0200000"))), pair("medium of performance, 048", "um", PLAYED, "marc21", marc(f("048", a="ka01")), marc(f("048", a="kb01"))),
 pair("added uniform title, 730", "im", UNIFORM, "marc21", marc(f("730", "0 ", a="Upaniṣad")), marc(f("730", "0 ", a="Āraṇyaka"))), pair("price, 020 $c", "im", PRICED, "marc21", marc(f("020", a="2070379248", c="13,90 EUR")), marc(f("020", a="2070379248", c="19,30 EUR"))),
 pair("date of a meeting, 110 $d", "im", MEETING, "marc21", marc(f("710", "2 ", a="Congrès des ports", n="(3 :", d="1987 :", c="Brest)", _4="aut")), marc(f("710", "2 ", a="Congrès des ports", n="(3 :", d="1978 :", c="Brest)", _4="aut"))),
 pair("a meeting, MODS conference", "im", MEETING, "mods", mods(body("conference")), mods(body("personal"))),
], [])
