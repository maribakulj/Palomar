"""Small records for codes shown by their names (language, country, function) and for the indicators and voices that MARC 21 words otherwise than the
source: each output that is right, and the wrong one that the same rule must still see. The same form as cases.py."""
import fixtures as X
from fixtures import f
from cases import im, um, many, dc, mods, marc, nt, la, TITLE, IMPRINT
from cases_model import la_with, made_object
from cases_words import says
F = "false"
KIT = im(f("051", a="txt"), f("051", a="tdi"), f("028", a="M 04525", e="NMPP"), content=None); FILM = im(f("028", a="M 04525", e="Gamma"), content="tdi")
VOICE = im(f("048", a="vz01")); FAN = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1987")), f("051", a="tdf"), f("051", a="sti"), content=None, form="p"); BOOKLET = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1987")))
AGENT = lambda fmt, tag, code: (im if fmt == "im" else um)(many(tag, ("3", "18181820"), ("a", "Kerbrat"), ("m" if fmt == "im" else "b", "Yann"), ("4", code)))
CUT, MADE = AGENT("im", "700", "3310"), AGENT("im", "700", "3150"); ENGLISH = im(many("041", ("a", "fre"), ("c", "eng")))
WHO = {"id": "urn:x:p", "type": "Person", "_label": "Kerbrat, Yann"}; TYPE = lambda l: {"id": "urn:x:t", "type": "Type", "_label": l}
told = lambda l: la_with(attributed_by=[{"type": "AttributeAssignment", "classified_as": [TYPE(l)], "assigned": [WHO]}])
issued = lambda p, date="1987": la_with(used_for=[{"type": "Activity", "classified_as": [{"id": "http://vocab.getty.edu/aat/300054686", "type": "Type", "_label": "Publishing"}], "took_place_at": [{"id": "urn:x:pl", "type": "Place", "_label": p}], "timespan": {"type": "TimeSpan", "identified_by": [{"type": "Name", "content": date}]}}])
in_words = lambda v: la(statements=says("Language of the Original", v))
CODES = [
 ("a language by its name", "im", ENGLISH, "linked-art", in_words("anglais"), None, F), ("another language by its name", "im", ENGLISH, "linked-art", in_words("allemand"), "Language of the Original", F), ("a name of no language", "im", ENGLISH, "linked-art", in_words("angloys"), "Language of the Original", F),
 ("a language by its name, Dublin Core", "im", ENGLISH, "dc", dc(description="Langue de l'original : anglais"), None, F), ("another, Dublin Core", "im", ENGLISH, "dc", dc(description="Langue de l'original : danois"), "absent", F),
 ("the country of publication by its name", "im", BOOKLET, "linked-art", issued("France"), None, F), ("another country", "im", BOOKLET, "linked-art", issued("Allemagne"), "place", F), ("a country of no list", "im", BOOKLET, "linked-art", issued("Francie"), "place", F),
 ("function beside the assignment", "im", CUT, "linked-art", told("Graveur"), None, F), ("another function", "im", CUT, "linked-art", told("Imprimeur"), "wrong function", F), ("a producer", "im", MADE, "linked-art", told("Producteur"), None, F), ("a producer called engraver", "im", MADE, "linked-art", told("Graveur"), "wrong function", F),
 ("a voice of another kind", "im", VOICE, "marc21", marc(f("048", a="vu01")), None, F), ("the number of voices", "im", VOICE, "marc21", marc(f("048", a="vu02")), "ensemble", F), ("a soprano for it", "im", VOICE, "marc21", marc(f("048", a="va01")), "ensemble", F),
 ("the number of a kit is the distributor's", "im", KIT, "marc21", marc(f("028", "50", a="M 04525", b="NMPP")), None, F), ("the plate number of a kit", "im", KIT, "marc21", marc(f("028", "20", a="M 04525", b="NMPP")), "number of a kind", F), ("a film has no distributor's number", "im", FILM, "marc21", marc(f("028", "50", a="M 04525", b="Gamma")), "number of a kind", F),
 ("the making of a printed fan", "im", FAN, "ntriples", nt(title=TITLE, statements=says("Production Statement", "Paris : Alpha, 1987")), None, F), ("the making of a book", "im", BOOKLET, "ntriples", nt(title=TITLE, statements=says("Production Statement", "Paris : Alpha, 1987")), "Production Statement taken", F),
]
GUIDE = im(many("745", ("3", "16574662"), ("a", "The old harbour"), ("m", "français"))); PRINT = im(many("745", ("k", "Hennin, 8088")), content="sti"); SHOWN = im(many("745", ("a", "The old harbour")), leader="00000n6 m 22000271v 45a ")
SAME_TOWN = im(many("260", ("a", "Paris"), ("c", "Alpha"), ("a", "Paris"), ("c", "distrib. Beta"), ("d", "1987"))); PAIR = im(many("040", ("a", "es"), ("a", "fr")), c8="010101s 1987                 zzfre     b  001 ")
COUNTRY = lambda *cs: dc() if not cs else mods("".join('<originInfo><place><placeTerm type="code" authority="iso3166">%s</placeTerm></place></originInfo>' % c for c in cs))
work = lambda label, **k: marc(f("787", "08", i=label, **k))
def sold(*places): return la_with(used_for=[{"type": "Activity", "classified_as": [{"id": "http://vocab.getty.edu/aat/" + a, "type": "Type", "_label": l}], "referred_to_by": [{"type": "LinguisticObject", "content": n, "classified_as": [{"id": "http://vocab.getty.edu/aat/300418049", "type": "Type", "_label": "Brief Text"}]}], **({"took_place_at": [{"id": "urn:x:pl", "type": "Place", "_label": p}]} if p else {})} for (a, l, n), p in zip((("300054686", "Publishing", "Alpha"), ("300137595", "Distributing", "Beta")), places)])
CODES += [
 ("one more uniform title", "im", GUIDE, "marc21", marc(f("730", "0 ", a="The old harbour.", l="français")), None, F), ("a guide that performs a work", "im", GUIDE, "marc21", work("Œuvre représentée :", t="The old harbour"), "relation that is not", F), ("a print that performs the number of a catalogue", "im", PRINT, "marc21", work("Œuvre représentée :", o="Hennin, 8088"), "relation that is not", F),
 ("one town for two", "im", SAME_TOWN, "linked-art", sold("Paris", "Paris"), None, F), ("the town of the publisher left to the distributor", "im", SAME_TOWN, "linked-art", sold(None, "Paris"), "given to the distributor alone", F),
 ("two countries of publication", "im", PAIR, "mods", COUNTRY("ES", "FR"), None, F), ("a third one", "im", PAIR, "mods", COUNTRY("ES", "IT"), "country", F),
]
NATION = im(IMPRINT(("a", "France"), ("c", "Alpha"), ("d", "1987")))
CODES += [("the imprint names the country itself", "im", NATION, "linked-art", issued("France"), None, F)]
LOST = [("one node for the place and the country", "im", NATION, "linked-art", issued("France"), "country", 0), ("another country in its stead", "im", NATION, "linked-art", issued("Italie"), "country", 1), ("two countries of publication, kept", "im", PAIR, "mods", COUNTRY("ES", "FR"), "country", 0), ("two countries of publication, left out", "im", PAIR, "mods", COUNTRY("ES"), "country", 1)]
CODED = im(many("145", ("3", "22222222"), ("a", "Graduel"), ("m", "lat")), many("041", ("a", "lat"))); WORDED = im(many("145", ("3", "22222222"), ("a", "Graduel"), ("m", "latin")), many("041", ("a", "lat")))
RAW = [("a heading so worded", "im", CODED, "marc21", marc(f("130", "0 ", a="Graduel.", l="lat")), 0), ("the code of 041 for the word of the heading", "im", WORDED, "marc21", marc(f("130", "0 ", a="Graduel.", l="lat")), 1)]
