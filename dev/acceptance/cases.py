"""One small record for each pattern of the BnF's records that a rule must know: an output that is right, which must raise nothing,
and the wrong one it resembles, which the same rule must still see. Used by selftest.py.

CASES: (what, source format, source record, target, output, family expected or None when the output is right, level)."""
import fixtures as X
from fixtures import BOOK, CORP, f
from idents import isbn13
TITLE = "Essai"
SHOW_LEADER = "00381c66v 22000271h 45v "

# ------------------------------------------------------------ the source
def im(*fields, title=("245", "1 ", [("a", TITLE)]), content="txt", leader="00000n6 m 22000271  45a ", c8="010101s 1987                 frfre     b  001 ", ark=BOOK, form=None):
    """form: the type of document, INTERMARC 009."""
    r = X.rec(ark, c8, ([f("051", a=content)] if content else []) + [title, *fields], leader=leader)
    return r.replace('<mxc:controlfield tag="008">', '<mxc:controlfield tag="009">%s   </mxc:controlfield><mxc:controlfield tag="008">' % form) if form else r
def um(*fields, lang=("101", "0 ", [("a", "fre")]), ark=BOOK, content="txt", kind="a"):
    return X.rec(ark, "", [("100", "  ", [("a", "20010101d1987    m  y0frey50      ba")]), lang, f("102", a="FR"), *([f("181", "  ", c=content, _2="rdacontent")] if content else []), f("200", "1 ", a=TITLE), *fields], "UNIMARC", "00000c%sm  22002771  450 " % kind)
def many(tag, *subs, ind="  "): return (tag, ind, list(subs))
IMPRINT = lambda *subs: many("260", *subs)

# ------------------------------------------------------------ the outputs
def dc(**k): return X.dc_doc(X.dc(**{"title": TITLE, "identifier": X.ids(BOOK), **k}))
def mods(*xs, title=X.TI(TITLE)): return X.mods_doc(X.mods(BOOK, title, *xs))
def marc(*df, kind="nam", c8=X.c008("s", "1987"), title=f("245", "00", a=TITLE)): return X.m21_doc(X.m21(BOOK, kind, c8, title, *df))
def graph(write, **k): return write({"agents": {}, BOOK: X.say(k.pop("title", TITLE), **k)})
def nt(**k): return graph(X.nt, **k)
def la(**k): return graph(X.linked_art, **k)
def with_second(text, who, place):
    """The same graph, whose first F30 has one more publisher and one more place."""
    g = X.Triples({"agents": {}}); g.k = 900; e = "urn:x:%s.F30.0" % BOOK
    g.name(g.made(e, "P14", "second.who", "E39_Actor"), who); g.name(g.made(e, "P7", "place." + place, "E53_Place"), place); return text + g.text()
part = lambda label, number, kind="": "<relatedItem type=\"constituent\"><part><text>%s</text></part><identifier%s>%s</identifier></relatedItem>" % (label, kind, number)
origin = lambda inner, ev="": "<originInfo%s>%s</originInfo>" % (ev and ' eventType="%s"' % ev, inner)
COUNTRY = '<place><placeTerm type="code" authority="iso3166">FR</placeTerm></place>'

F, B, S = "false", "breach", "source"
RECORDING = im(f("314", "2 ", a="Paris", d="19990102")); SHOOTING = im(f("314", "3 ", a="Paris", d="19990102"))
SHOW = im(f("265", a="Paris", c="Petit-Théâtre", d="19850306"), f("315", "1 ", a="Lyon", c="Grand-Théâtre", d="19990501"), leader=SHOW_LEADER)
REELS = im(many("028", ("e", "Pathé"), ("b", "chapitre 1"), ("a", "4008"), ("b", "chapitre 2"), ("a", "4009"))); VOLUMES = im(many("020", ("a", "2-07-037924-8"), ("b", "v. 1"), ("a", "2-07-036822-X"), ("b", "v. 2")))
NUMBERLESS = im(f("028", e="Label", a="[sans réf.]"))
TWO_ONE_YEAR = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("a", "Lyon"), ("c", "Beta"), ("d", "1990"))); TWO_TWO_YEARS = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1989"), ("a", "Lyon"), ("c", "Beta"), ("d", "1990")))
TOGETHER = [("Publication Statement", "Paris : Alpha ; Lyon : Beta, 1990")]
DEVISED = im(title=many("243", ("a", "Portrait de femme"), ("d", "Image fixe"), ind="1 "))
UNIFORM = im(many("145", ("3", "22222222"), ("a", "The salt harbour"), ("m", "français"), ("q", "Atari ST")))
CASES = [
 ("recording introduced by the BnF's word", "im", RECORDING, "dc", dc(description="Enregistrement : Paris, 19990102"), None, F),
 ("recording introduced as a shooting", "im", RECORDING, "dc", dc(description="Tournage : Paris, 19990102"), "introduced as one of another kind", F),
 ("shooting introduced as a recording", "im", SHOOTING, "mods", mods("<note>Enregistrement : Paris, 19990102</note>"), "introduced as one of another kind", F),
 ("introductory word, with a place that is not the field's", "im", RECORDING, "dc", dc(description="Enregistrement : Lyon, 19990102"), "note", F),
 ("first words of a note, INTERMARC $k", "im", im(f("337", k="Configuration requise", a="PC")), "dc", dc(description="Configuration requise : PC"), None, F),
 ("first words of a note, altered", "im", im(f("337", k="Configuration requise", a="PC")), "dc", dc(description="Configuration conseillée : PC"), "note", F),
 ("the performance described", "im", SHOW, "dc", dc(description="Représentation : Paris, Petit-Théâtre, 19850306"), None, F),
 ("another performance given as the one described", "im", SHOW, "dc", dc(description="Représentation : Lyon, Grand-Théâtre, 19990501"), "another performance", F),
 ("another performance given as the one described", "im", SHOW, "mods", mods("<note>Représentation : Lyon, Grand-Théâtre, 19990501</note>"), "another performance", F),
 ("country and year of a show in originInfo", "im", SHOW, "mods", mods(origin(COUNTRY + '<dateOther type="performance">19850306</dateOther>')), None, F),
 ("place of a show in originInfo", "im", SHOW, "mods", mods(origin('<place><placeTerm type="text">Paris</placeTerm></place>')), None, F),
 ("date of a show as date of issue", "im", SHOW, "mods", mods(origin("<dateIssued>19850306</dateIssued>")), "performance stated as a publication", F),
 ("show said to be published", "im", SHOW, "mods", mods(origin(COUNTRY, "publication")), "performance stated as a publication", F),

 ("number of each part, label before the number", "im", REELS, "mods", mods(part("chapitre 1", "4008"), part("chapitre 2", "4009")), None, F),
 ("number of a part given to the next one", "im", REELS, "mods", mods(part("chapitre 2", "4008")), "label of one number given to another", F),
 ("label of a publisher's number", "im", REELS, "marc21", marc(f("028", "50", a="4009", q="chapitre 2")), None, F),
 ("label of another publisher's number", "im", REELS, "marc21", marc(f("028", "50", a="4008", q="chapitre 2")), "label of one number given to another", F),
 ("ISBN of each volume, label after the number", "im", VOLUMES, "mods", mods(part("v. 2", "2-07-036822-X", ' type="isbn"')), None, F),
 ("ISBN of another volume", "im", VOLUMES, "mods", mods(part("v. 1", "2-07-036822-X", ' type="isbn"')), "label of one number given to another", F),
 ("label of an ISBN that the source does not give", "im", VOLUMES, "marc21", marc(f("020", a="2070379248", q="broché")), "qualifier of a number", F),
 ("number of a part that is in no source field", "im", REELS, "mods", mods(part("chapitre 2", "4010")), "absent from the source: identifier", F),
 ("words for no number, where the number is transcribed", "im", NUMBERLESS, "marc21", marc(f("028", "50", a="[sans réf.]", b="Label")), None, F),
 ("words for no number, as an identifier", "im", NUMBERLESS, "dc", dc(identifier=X.ids(BOOK, "[sans réf.]")), "no number", F),
 ("words for no number, as an identifier", "im", NUMBERLESS, "mods", mods('<identifier type="issue number">[sans réf.]</identifier>'), "no number", F),
 ("valid ISBN behind a prefix", "im", im(f("020", a="ISBN2070379248")), "marc21", marc(f("020", a="2070379248")), None, F),
 ("valid ISBN behind a prefix, said invalid", "im", im(f("020", a="ISBN2070379248")), "marc21", marc(f("020", z="ISBN2070379248")), "isbn_bad is a isbn", F),
 ("malformed ISBN said invalid", "im", im(f("020", a="ISBN058255818")), "marc21", marc(f("020", z="ISBN058255818")), None, F),
 ("malformed EAN said invalid", "im", im(f("038", a="978233287708")), "marc21", marc(f("024", "3 ", z="978233287708")), None, F),
 ("valid EAN said invalid", "im", im(f("038", a=isbn13("2070379248"))), "marc21", marc(f("024", "3 ", z=isbn13("2070379248"))), "isbn_bad is a ean", F),
 ("publisher's number that is also an EAN, without a type", "im", im(f("038", a="3260050123452"), f("028", a="3260050123452")), "mods", mods("<identifier>3260050123452</identifier>"), None, F),

 ("one authority number for a whole compound heading", "im", im(many("606", ("3", "33333339"), ("a", "Ports"), ("y", "Bretagne"))), "marc21", marc(many("650", ("a", "Ports"), ("z", "Bretagne"), ("2", "ram"), ("0", "(FrPBN)33333339"), ind=" 7")), None, F),
 ("number of the first element for the whole heading", "im", im(many("606", ("3", "33333339"), ("a", "Ports"), ("3", "33333340"), ("y", "Bretagne"))), "marc21", marc(many("650", ("a", "Ports"), ("z", "Bretagne"), ("2", "ram"), ("0", "(FrPBN)33333339"), ind=" 7")), "compound heading", F),
 ("genre stated as a statement", "um", um(f("608", "  ", a="Affiches", _2="rameau")), "ntriples", nt(statements=[("Genre or Form Term", "Affiches")]), None, F),
 ("publisher stated as a genre", "um", um(f("210", a="Paris", c="Alpha")), "ntriples", nt(statements=[("Genre or Form Term", "Alpha")]), "Genre or Form Term taken from another role", F),
 ("free term stated as an index term", "im", im(f("619", a="Paludiers")), "linked-art", la(statements=[("Index Term", "Paludiers")]), None, F),
 ("title stated as an index term", "im", im(f("619", a="Paludiers")), "linked-art", la(statements=[("Index Term", TITLE)]), "Index Term taken from another role", F),
 ("host stated as a host", "um", um(f("461", " 0", t="Revue du port", v="3")), "ntriples", nt(statements=[("Host Publication Statement", "Revue du port. 3")]), None, F),
 ("series stated as a host", "um", um(f("225", "  ", a="Rives")), "ntriples", nt(statements=[("Host Publication Statement", "Rives")]), "Host Publication Statement taken from another role", F),

 ("co-publishers of one date in one event, with the statement", "im", TWO_ONE_YEAR, "ntriples", with_second(nt(events=[("F30", "Alpha", "Paris", "1990")], statements=TOGETHER), "Beta", "Lyon"), None, F),
 ("co-publishers in one event, without the statement", "im", TWO_ONE_YEAR, "ntriples", with_second(nt(events=[("F30", "Alpha", "Paris", "1990")]), "Beta", "Lyon"), "several publishers mixed", F),
 ("successive publishers in one event", "im", TWO_TWO_YEARS, "ntriples", with_second(nt(events=[("F30", "Alpha", "Paris", "1990")], statements=[("Publication Statement", "Paris : Alpha, 1989 ; Lyon : Beta, 1990")]), "Beta", "Lyon"), "several publishers mixed", F),
 ("the same place in two scripts", "im", im(f("260", a="Tōkyō", c="Sukuwea"), f("260", a="[Tokyo]", c="Squaresoft")), "ntriples", nt(events=[("F30", "Squaresoft", "Tōkyō", None)]), None, F),
 ("two publishers in the order of the source", "im", TWO_ONE_YEAR, "mods", mods(origin('<place><placeTerm type="text">Paris</placeTerm></place><publisher>Alpha</publisher><place><placeTerm type="text">Lyon</placeTerm></place><publisher>Beta</publisher><dateIssued>1990</dateIssued>')), None, F),
 ("date of printing, by its own word, on the printing", "im", im(IMPRINT(("c", "Alpha"), ("d", "impr. 2015"))), "ntriples", nt(events=[("F32", None, None, "impr. 2015")]), None, F),
 ("date of publication on the printing", "im", im(IMPRINT(("c", "Alpha"), ("d", "2015"))), "ntriples", nt(events=[("F32", None, None, "2015")]), "date taken from another role", F),
 ("distributed by", "im", im(IMPRINT(("c", "Alpha"), ("c", "distributed [...] by Beta"))), "ntriples", nt(events=[("E7", "Beta", None, None)]), None, F),
 ("distributed by, stated as publisher", "im", im(IMPRINT(("c", "Alpha"), ("c", "distributed [...] by Beta"))), "ntriples", nt(events=[("F30", "Beta", None, None)]), "distributor, so called", F),
 ("a name with the word diffusion is no statement of distribution", "im", im(IMPRINT(("c", "Société pour la diffusion du livre"))), "ntriples", nt(events=[("F30", "Société pour la diffusion du livre", None, None)]), None, F),
 ("name of a node without its brackets, its query mark kept", "im", im(IMPRINT(("c", "[Alpha ?]"))), "ntriples", nt(events=[("F30", "Alpha ?", None, None)]), None, F),
 ("date in the place subfield of the source", "im", im(IMPRINT(("a", "Paris 1987"))), "mods", mods(origin('<place><placeTerm type="text">Paris 1987</placeTerm></place>')), "date in its place subfield", S),

 ("supplied year", "im", im(IMPRINT(("d", "[1987]"))), "dc", dc(date="1987"), None, F),
 ("uncertain year given as certain", "im", im(IMPRINT(("d", "[1987 ou 1988]"))), "dc", dc(date="1987"), "uncertainty dropped", F),
 ("approximate year given as certain", "im", im(IMPRINT(("d", "[vers 1987]"))), "dc", dc(date="1987"), "uncertainty dropped", F),
 ("first year of an open range", "im", im(IMPRINT(("d", "cop. 1987-"))), "dc", dc(date="1987"), None, F),
 ("range reduced to one year", "im", im(IMPRINT(("d", "1987-1990"))), "dc", dc(date="1987"), "range reduced", F),
 ("008, date of a serial that has ceased, for a monograph", "im", im(IMPRINT(("d", "1987-1990"))), "marc21", marc(c8=X.c008("d", "1987", "1990")), "continuing resource", B),
 ("008, date of a monograph of several years", "im", im(IMPRINT(("d", "1987-1990")), c8="010101m 1987 1990            frfre     b  001 "), "marc21", marc(c8=X.c008("m", "1987", "1990")), None, F),

 ("041, original language in the language of the text", "um", um(lang=many("101", ("a", "fre"), ("c", "fre"), ind="0 ")), "marc21", marc(f("041", "0 ", a="fre", h="fre")), None, F),
 ("041, a translation said to be none", "um", um(lang=many("101", ("a", "fre"), ("c", "eng"), ind="1 ")), "marc21", marc(f("041", "0 ", a="fre", h="eng")), "041 first indicator", F),
 ("title made by the cataloguer, in brackets", "im", DEVISED, "marc21", marc(title=f("245", "00", a="[Portrait de femme]")), None, F),
 ("title made by the cataloguer, as transcribed", "im", DEVISED, "marc21", marc(title=f("245", "00", a="Portrait de femme")), "made by the cataloguer", F),
 ("title made by the cataloguer, marked", "im", DEVISED, "mods", mods(title='<titleInfo supplied="yes"><title>Portrait de femme</title></titleInfo>'), None, F),
 ("title made by the cataloguer, not marked", "im", DEVISED, "mods", mods(title=X.TI("Portrait de femme")), "made by the cataloguer", F),
 ("uniform title in its subfields", "im", UNIFORM, "marc21", marc(f("130", "0 ", a="The salt harbour", s="Atari ST", l="français"), title=f("245", "10", a=TITLE)), None, F),
 ("language and version in $a of the uniform title", "im", UNIFORM, "marc21", marc(f("240", "10", a="The salt harbour. français. Atari ST")), "uniform title written in its $a", F),
 ("880 that repeats a field", "im", im(f("300", a="塩の港")), "marc21", marc(many("880", ("6", "500-00"), ("a", "塩の港"))), None, F),
 ("880 with a value of its own", "im", im(f("300", a="塩の港")), "marc21", marc(many("880", ("6", "500-00"), ("a", "砂の港"))), "note", F),

 ("object as a made object", "im", im(content="tdf"), "linked-art", la(**{"class": "HumanMadeObject", "lang": None}).replace(', "created_by": {"type": "Creation"}', ""), None, F),
 ("object as an immaterial thing", "im", im(content="tdf"), "linked-art", la(**{"class": "PropositionalObject", "lang": None}), "class PropositionalObject", F),
 ("publisher's heading as contributor", "um", um(many("712", ("3", "18181819"), ("a", "Alpha"), ("4", "650"), ind="02")), "dc", dc(contributor="Alpha"), None, F),
 ("publisher's heading as creator", "um", um(many("712", ("3", "18181819"), ("a", "Alpha"), ("4", "650"), ind="02")), "dc", dc(creator="Alpha"), "written creator", F),
 ("co-author as contributor", "um", um(many("701", ("3", "18181820"), ("a", "Kerbrat"), ("b", "Yann"), ("4", "070"), ind=" |")), "dc", dc(contributor="Kerbrat, Yann"), None, F),
]
# ------------------------------------------------------------ two records, or two outputs of one
def one_work(number): return im(many("145", ("3", number), ("a", "The salt harbour")), title=many("245", ("a", "Le port"), ind="1 ")), im(many("145", ("3", "22222222"), ("a", "The salt harbor")), title=many("245", ("a", "Le havre"), ind="1 "), ark=CORP)
def one_work_graph():
    s = X.nt({"agents": {}, BOOK: X.say("Le port"), CORP: X.say("Le havre")}); return s.replace("urn:x:%s.F1>" % CORP, "urn:x:%s.F1>" % BOOK)
SHARED = [("one Work, one authority record of its uniform title", one_work("22222222"), one_work_graph(), None), ("one Work, two authority records", one_work("22222229"), one_work_graph(), "sharing one Work")]
# (what, INTERMARC record, its output, UNIMARC record, its output, the BnF's Dublin Core {element: value}, family, level)
LONGER = im(title=many("245", ("a", TITLE), ("e", "roman"), ind="1 "))
CROSS = [
 ("each title its own source's", LONGER, dc(title=TITLE + " : roman"), um(), dc(), {"title": TITLE}, None, F),
 ("another title than the other format's", LONGER, dc(title=TITLE + " : roman"), um(f("517", "1 ", a="Mémoire")), dc(title="Mémoire"), {}, "differ: title", F),
 ("the source's transcribed year, when the BnF writes the coded one", im(IMPRINT(("d", "1986"))), dc(date="1986"), um(f("210", d="1986")), dc(date="1986"), {"date": "1987"}, "Dublin Core: date", S),
 ("another year than the BnF's, and than the imprint's", im(IMPRINT(("d", "1987"))), dc(date="1978"), um(), dc(), {"date": "1987"}, "Dublin Core: date", "read"),
 ("a 710 of INTERMARC, contributor, that is the main author in UNIMARC", im(many("710", ("3", "18181820"), ("a", "Alpha"), ("4", "0070"))), dc(contributor="Alpha"), um(many("710", ("3", "18181820"), ("a", "Alpha"), ("4", "070"), ind="02")), dc(creator="Alpha"), {}, "creator/contributor", S),
 ("the main author of both, contributor in one", im(many("110", ("3", "18181820"), ("a", "Alpha"), ("4", "0070"))), dc(contributor="Alpha"), um(many("710", ("3", "18181820"), ("a", "Alpha"), ("4", "070"), ind="02")), dc(creator="Alpha"), {}, "creator/contributor", F),
 ("two languages, as the two sources", im(c8="010101s 1987                 frger     b  001 "), dc(language="ger"), um(), dc(language="fre"), {}, "differ: lang", S),
 ("two languages, when the two sources agree", im(), dc(language="ger"), um(), dc(language="fre"), {}, "differ: lang", F),
]
