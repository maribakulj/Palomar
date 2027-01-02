"""More small records, for the ways a converter may use the models: each right output, and the wrong one it resembles. The same form as
cases.py: (what, source format, source record, target, output, family expected or None when the output is right, level)."""
import json
import fixtures as X
from fixtures import BOOK, f
from cases import im, um, many, dc, mods, marc, nt, la, origin, TITLE, SHOW_LEADER, IMPRINT, DEVISED, UNIFORM, TWO_ONE_YEAR, COUNTRY
F, B, S = "false", "breach", "source"

# ------------------------------------------------------------ outputs
def la_with(k=(), **top):
    """A Linked Art record with more properties."""
    return json.dumps({**json.loads(la(**dict(k))), **top}, ensure_ascii=False)
def nt_with(add, **k):
    """An RDF record to which add(graph, node prefix) gives more triples."""
    g = X.Triples({"agents": {}, BOOK: X.say(k.pop("title", TITLE), **k)}); g.k = 500; add(g, BOOK); return g.text()
def assigned(x, prop=None): return [{"type": "AttributeAssignment", "assigned": [x], **({"assigned_property": prop} if prop else {})}]
WORK = lambda n: {"id": "urn:x:w", "type": "PropositionalObject", "_label": n}; PERSON = {"id": "urn:x:p", "type": "Person", "_label": "Kerbrat, Yann"}
def parts(*who, date="1990", kind=None):
    """One F30 whose parts (P9) are the activities of each co-publisher: name, place."""
    def add(g, ark):
        e = g.node(ark + ".F30", "F30_Manifestation_Creation"); g.link(e, "R24", "urn:x:%s.F3" % ark); date and g.years(e, ark + ".ts", date)
        for i, (n, p) in enumerate(who):
            q = g.made(e, "P9", "%s.p%d" % (ark, i), "E7_Activity"); g.name(g.made(q, "P14", "who.%d" % i, "E39_Actor"), n); p and g.name(g.made(q, "P7", "place." + p, "E53_Place"), p)
    return nt_with(add)
def compound(label, *elements, number=None):
    """A heading created of the concepts it joins: E55 P94i E65 P15 E55, or E53 for a place."""
    def add(g, ark):
        s = g.made("urn:x:%s.F2" % ark, "P129", ark + ".s", "E55_Type"); g.name(s, label); number and g.name(s, number, "E42_Identifier"); c = g.made(s, "P94i", ark + ".sc", "E65_Creation")
        for i, (v, no) in enumerate(elements): e = g.made(c, "P15", "%s.e%d" % (ark, i), "E53_Place" if v == "Bretagne" else "E55_Type"); g.name(e, v); g.name(e, no, "E42_Identifier")
    return nt_with(add)
def la_compound(label, *elements):
    return la_with(about=[{"id": "urn:x:s", "type": "Type", "_label": label, "created_by": {"type": "Creation", "influenced_by": [{"id": "urn:x:e%d" % i, "type": "Type", "_label": v, "identified_by": [{"type": "Identifier", "content": n}]} for i, (v, n) in enumerate(elements)]}}])
def made_object(title="Costume", maker=None, place=None, date=None, material=None, size=None):
    """An object that is its own record: E22, produced by E12."""
    g = X.Triples({"agents": {}}); s = g.node("o", "E22_Human-Made_Object"); g.name(s, title); g.name(s, "ark:/12148/" + BOOK, "E42_Identifier"); e = g.made(s, "P108i", "o.made", "E12_Production")
    if maker: g.name(g.made(e, "P14", "o.who", "E39_Actor"), maker)
    if place: g.name(g.made(e, "P7", "o.place", "E53_Place"), place)
    if date: g.years(e, "o.ts", date)
    if material: g.name(g.made(s, "P45", "o.mat", "E57_Material"), material)
    return g.text()
def name(kind, *parts, role="aut"): return '<name type="%s">%s<role><roleTerm type="code" authority="marcrelator">%s</roleTerm></role></name>' % (kind, "".join("<namePart%s>%s</namePart>" % (t and ' type="%s"' % t, v) for t, v in parts), role)
def said(text, who="Kerbrat, Yann", term="text"): return '<name type="personal"><namePart>%s</namePart><role><roleTerm type="%s">%s</roleTerm></role></name>' % (who, term, text)
def klass(v, authority="", edition=""): return "<classification%s%s>%s</classification>" % (authority and ' authority="%s"' % authority, edition and ' edition="%s"' % edition, v)
def event(kind="Activity", place="Paris", date="19850306", word=None, **k):
    """A show in Linked Art."""
    o = {"@context": "https://linked.art/ns/v1/linked-art.json", "id": "urn:x:show", "type": kind, "_label": TITLE, "identified_by": [{"type": "Name", "content": TITLE}, {"type": "Identifier", "content": "ark:/12148/" + BOOK}, {"type": "Identifier", "content": X.NO(BOOK)}],
         "took_place_at": [{"id": "urn:x:pl", "type": "Place", "_label": place}], "timespan": {"type": "TimeSpan", "identified_by": [{"type": "Name", "content": date}], "begin_of_the_begin": k.get("begin", "1985-03-06T00:00:00Z")}}
    if word: o["classified_as"] = [{"id": "urn:x:t", "type": "Type", "_label": word}]
    return json.dumps(o, ensure_ascii=False)
def e7(place="Paris", date="19850306"):
    g = X.Triples({"agents": {}}); e = g.node("s", "E7_Activity"); g.name(e, TITLE); g.name(e, "ark:/12148/" + BOOK, "E42_Identifier"); g.name(g.made(e, "P7", "s.pl", "E53_Place"), place); g.years(e, "s.ts", date); return g.text()

# ------------------------------------------------------------ sources
AUTHOR = im(many("700", ("3", "18181820"), ("a", "Kerbrat"), ("m", "Yann"), ("d", "1820-1890"), ("4", "0680")), many("700", ("a", "Oriel"), ("m", "Marc"), ("d", "1920-1999"), ("4", "0440"))); HOUSE = im(many("700", ("a", "Grimaldi"), ("e", "maison"), ("4", "0070"))); BODY = im(many("710", ("a", "Alpha"), ("4", "0070")))
WRITER = im(many("700", ("a", "Kerbrat"), ("m", "Yann"), ("4", "0070")))
COMPOUND = im(many("606", ("3", "33333339"), ("a", "Ports"), ("3", "33333340"), ("y", "Bretagne"), ("3", "33333341"), ("z", "+* 1945......- 1970......+:1945-1970:")))
HEADING = "Ports -- Bretagne -- 1945-1970"; ELEMENTS = [("Ports", "33333339"), ("Bretagne", "33333340"), ("1945-1970", "33333341")]
BACO = im(IMPRINT(("c", "Alpha"), ("c", "Baco distrib"))); BOTH = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1968")), many("260", ("c", "Alpha"), ind=" 2"))
TOKYO = im(f("260", a="Tōkyō", c="Sukuwea"), f("260", a="[Tokyo]", c="Squaresoft"))
KEY = im(title=f("222", a="Revue des digues")); KEYED = im(f("222", a="Revue des digues"))
MARKED = im(f("723", a="Crisis"), IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1987")))
DEWEY = im(f("676", i="841.912", v="22", a="Poésie")); OTHER = im(f("680", a="804")); DEWEY_UM = um(f("676", a="841.912", v="22"))
COSTUME = im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1987")), f("280", a="1 costume", d="30 cm"), f("285", a="soie"), title=f("245", "1 ", a="Costume"), content="tdf")
def show(*fields): return im(*fields, leader=SHOW_LEADER)
D265 = f("265", a="Paris", c="Petit-Théâtre", d="19850306"); TWO_DATES = show(f("044", e="d18960212"), f("265", a="Paris", c="Athénée", d="18950212"), f("315", "1 ", a="Paris", c="Athénée", d="18960212")); REVIVED = show(D265, f("315", "1 ", a="Lyon", c="Grand-Théâtre", d="19790501")); CREATED = show(D265, f("315", "1 ", a="Paris", c="Petit-Théâtre", d="19850306")); CODED = show(f("044", c="r19460123"))
VARIANTS = im(f("247", a="The harbour"), many("750", ("a", "Port et sel"), ind=" 4"), many("750", ("a", "Le sel"), ind="  ")); VARIANTS_UM = um(f("510", "1 ", a="The harbour"), f("512", "1 ", a="Port et sel"))
SERIAL_CODE = im(IMPRINT(("d", "1987-1990")), c8="010101d 1987 1990            frfre     b  001 ")
TRANSCRIBED = im()
first = lambda w, v="Lyon, Grand-Théâtre, 19790501": "<note>%s : %s</note>" % (w, v)
def at005(v): return marc().replace("20010101000000.0", v)
DATED = um(many("801", ("a", "FR"), ("b", "FR-751131015"), ("c", "20150312"), ind=" 0"))

MODEL = [
 # --- Linked Art AttributeAssignment: the property says what the assigned entity is (core.json, CIDOC CRM P177)
 ("uniform title assigned as the work it belongs to", "im", UNIFORM, "linked-art", la_with(attributed_by=assigned(WORK("The salt harbour"), "conceptually_part_of")), None, F),
 ("uniform title assigned as subject", "im", UNIFORM, "linked-art", la_with(attributed_by=assigned(WORK("The salt harbour"), "about")), "subject taken from another role", F),
 ("person assigned as the work it belongs to", "im", WRITER, "linked-art", la_with(attributed_by=assigned(PERSON, "conceptually_part_of")), "uniform taken from another role", F),
 ("property that is in no context", "im", UNIFORM, "linked-art", la_with(attributed_by=assigned(WORK("The salt harbour"), "uniform title")), "no relationship of the Linked Art context", B),
 ("the work, by its own property", "im", im(many("145", ("a", "The salt harbour")), content="ntm"), "linked-art", la_with({"class": "PropositionalObject", "lang": None}, conceptually_part_of=[WORK("The salt harbour")]), None, F),
 ("a series as the work", "im", im(f("295", a="Rives"), content="ntm"), "linked-art", la_with({"class": "PropositionalObject", "lang": None}, conceptually_part_of=[WORK("Rives")]), "uniform taken from another role", F),
 # --- co-publishers, each in a part of F30 (CIDOC CRM P9)
 ("each co-publisher in a part of the creation", "im", TWO_ONE_YEAR, "ntriples", parts(("Alpha", "Paris"), ("Beta", "Lyon")), None, F),
 ("places of the parts swapped", "im", TWO_ONE_YEAR, "ntriples", parts(("Alpha", "Lyon"), ("Beta", "Paris")), "several publishers mixed", F),
 ("a printer as a part of the publication", "im", im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1990")), f("270", a="Dijon", c="Impr. Gamma")), "ntriples", parts(("Alpha", "Paris"), ("Impr. Gamma", None)), "maker taken from another role", F),
 ("date of another statement on the whole", "im", im(IMPRINT(("a", "Paris"), ("c", "Alpha"), ("d", "1989")), IMPRINT(("a", "Lyon"), ("c", "Beta"), ("d", "1990"))), "ntriples", parts(("Alpha", "Paris"), ("Beta", "Lyon")), "several publishers mixed", F),
 # --- families
 ("a house is a family", "im", HOUSE, "mods", mods(name("family", ("", "Grimaldi"))), None, F), ("a family as a person", "im", HOUSE, "mods", mods(name("personal", ("", "Grimaldi"))), "family given as personal", F),
 ("a family as a body", "im", HOUSE, "mods", mods(name("corporate", ("", "Grimaldi"))), "family given as corporate", F), ("a person as a family", "im", WRITER, "mods", mods(name("family", ("", "Kerbrat, Yann"))), "personal given as family", F),
 ("a family, first indicator 3", "im", HOUSE, "marc21", marc(many("700", ("a", "Grimaldi"), ("4", "aut"), ind="3 ")), None, F), ("a family, first indicator 1", "im", HOUSE, "marc21", marc(many("700", ("a", "Grimaldi"), ("4", "aut"), ind="1 ")), "family given as personal", F),
 ("a body, first indicator 3 of 700", "im", BODY, "marc21", marc(many("700", ("a", "Alpha"), ("4", "aut"), ind="3 ")), "corporate given as family", F),
 ("a family is a group", "im", HOUSE, "linked-art", la_with(attributed_by=assigned({"id": "urn:x:g", "type": "Group", "_label": "Grimaldi"})), None, F),
 # --- statements
 ("trade mark in a statement", "im", MARKED, "ntriples", nt(statements=[("Trade Mark", "Crisis")]), None, F), ("publisher as a trade mark", "im", MARKED, "ntriples", nt(statements=[("Trade Mark", "Alpha")]), "Trade Mark taken from another role", F),
 ("country in a statement", "im", MARKED, "linked-art", la(statements=[("Country of Publication or Production", "FR")]), None, F), ("another country in a statement", "im", MARKED, "linked-art", la(statements=[("Country of Publication or Production", "DE")]), "absent from the source: country", F),
 ("coded year in a statement", "im", MARKED, "linked-art", la(statements=[("Date of Publication or Production", "1987")]), None, F), ("another year in a statement", "im", MARKED, "linked-art", la(statements=[("Date of Publication or Production", "1978")]), "absent from the source: date", F),
 ("imprint in a statement", "im", MARKED, "linked-art", la(statements=[("Imprint Statement", "Paris : Alpha, 1987")]), None, F), ("title as an imprint", "im", MARKED, "linked-art", la(statements=[("Imprint Statement", TITLE)]), "Imprint Statement taken from another role", F),
 # --- compound subjects and the concepts they join
 ("each concept with its number", "im", COMPOUND, "ntriples", compound(HEADING, *ELEMENTS), None, F), ("how a concept was made, in a reference to it", "im", COMPOUND, "linked-art", la_compound(HEADING, *ELEMENTS), "may not have created_by", B),
 ("number of one concept on another", "im", COMPOUND, "ntriples", compound(HEADING, ("Ports", "33333340"), *ELEMENTS[1:]), "one element given to another", F), ("number of one concept on another", "im", COMPOUND, "linked-art", la_compound(HEADING, ("Ports", "33333340"), *ELEMENTS[1:]), "one element given to another", F),
 ("number of one concept on the whole", "im", COMPOUND, "ntriples", compound(HEADING, *ELEMENTS, number="33333339"), "compound heading", F), ("number of the whole on its first concept", "im", im(many("606", ("3", "33333339"), ("a", "Ports"), ("y", "Bretagne"))), "ntriples", compound("Ports -- Bretagne", ("Ports", "33333339")), "one element given to another", F),
 ("concept that the heading does not have", "im", COMPOUND, "ntriples", compound(HEADING, ("Dunes", "33333339")), "subject element", F), ("number that is in no heading", "im", COMPOUND, "ntriples", compound(HEADING, ("Ports", "44444444")), "another authority's id", F),
 # --- publishers and distributors
 ("distributor, its abbreviated function left out", "im", BACO, "ntriples", nt(events=[("E7", "Baco", None, None)]), None, F), ("the same, stated as publisher", "im", BACO, "ntriples", nt(events=[("F30", "Baco", None, None)]), "distributor, so called", F),
 ("the same, its name cut", "im", im(IMPRINT(("c", "Alpha"), ("c", "Baco Nord distrib"))), "ntriples", nt(events=[("E7", "Baco", None, None)]), "truncated: distributor", F),
 ("one company, publisher and distributor", "im", BOTH, "ntriples", nt(events=[("F30", "Alpha", "Paris", "1968"), ("E7", "Alpha", None, None)]), None, F), ("publisher alone, given as distributor", "im", MARKED, "ntriples", nt(events=[("E7", "Alpha", None, None)]), "publisher given as distributor", F),
 ("the place of its own field, in its own script", "im", TOKYO, "mods", mods(origin('<place><placeTerm type="text">[Tokyo]</placeTerm></place><publisher>Squaresoft</publisher>')), None, F),
 ("the place of another field, transcribed", "im", TOKYO, "mods", mods(origin('<place><placeTerm type="text">Tōkyō</placeTerm></place><publisher>Squaresoft</publisher>')), "several publishers mixed", F),
 # --- MARC 21 005
 ("005 of the conversion", "um", DATED, "marc21", at005("20260101120000.0"), None, F), ("005 of the last transaction", "um", DATED, "marc21", at005("20150312000000.0"), None, F), ("005 earlier than the last transaction", "um", DATED, "marc21", at005("20140312000000.0"), "005 earlier", F),
 ("005 that is a date alone", "um", DATED, "marc21", at005("20150312"), "005 that is no date and time", B), ("005 absent", "um", DATED, "marc21", marc().replace('<controlfield tag="005">20010101000000.0</controlfield>', ""), "absent: 005", B),
 # --- titles
 ("key title of a serial that has no other", "im", KEY, "mods", mods(title=X.TI("Revue des digues")), None, F), ("key title of a serial that has no other", "im", KEY, "linked-art", la(title="Revue des digues"), None, F), ("key title in place of the title proper", "im", KEYED, "linked-art", la(title="Revue des digues"), "taken from its key_title", F), ("key title in place of the title proper", "im", KEYED, "mods", mods(title=X.TI("Revue des digues")), "taken from its key_title", F),
 ("transcribed title marked as supplied", "im", TRANSCRIBED, "mods", mods(title='<titleInfo supplied="yes"><title>%s</title></titleInfo>' % TITLE), "transcribed title marked", F), ("transcribed title in brackets", "im", TRANSCRIBED, "marc21", marc(title=f("245", "00", a="[%s]" % TITLE)), "transcribed title marked", F),
 ("supplied title over $a and $b, closed at the end", "im", im(title=many("243", ("a", "Portrait"), ("e", "étude"), ind="1 ")), "marc21", marc(title=f("245", "00", a="[Portrait", b="étude]")), None, F), ("bracket of a supplied title not closed", "im", im(title=many("243", ("a", "Portrait"), ("e", "étude"), ind="1 ")), "marc21", marc(title=f("245", "00", a="[Portrait", b="étude")), "bracket of 245", F),
 ("version of a uniform title in $s, its language in $l", "um", um(f("500", "11", a="The salt harbour", m="Français", q="Atari ST", i="Hiver")), "marc21", marc(f("130", "0 ", a="The salt harbour", p="Hiver", s="Atari ST", l="Français"), title=f("245", "10", a=TITLE)), None, F),
 ("language of a uniform title as its version", "um", um(f("500", "11", a="The salt harbour", m="Français")), "marc21", marc(f("240", "10", a="The salt harbour", s="Français")), "subfield of another", F),
 ("medium of music in $m", "im", im(many("144", ("a", "Sonates"), ("b", "Piano"), ("p", "Op. 39"))), "marc21", marc(f("130", "0 ", a="Sonates", m="Piano", n="Op. 39"), title=f("245", "10", a=TITLE)), None, F), ("medium of music as a number", "im", im(many("144", ("a", "Sonates"), ("b", "Piano"), ("p", "Op. 39"))), "marc21", marc(f("240", "10", a="Sonates", n="Piano")), "subfield of another", F),
 ("types of the variant titles", "im", VARIANTS, "marc21", marc(f("246", "31", a="The harbour"), f("246", "34", a="Port et sel"), f("246", "3 ", a="Le sel")), None, F), ("parallel title typed as a cover title", "im", VARIANTS, "marc21", marc(f("246", "34", a="The harbour")), "type that its field does not say", F), ("variant title typed as a spine title", "im", VARIANTS, "marc21", marc(f("246", "38", a="Le sel")), "type that its field does not say", F),
 ("types of the variant titles", "um", VARIANTS_UM, "marc21", marc(f("246", "31", a="The harbour"), f("246", "34", a="Port et sel")), None, F), ("cover title typed as a parallel title", "um", VARIANTS_UM, "marc21", marc(f("246", "31", a="Port et sel")), "type that its field does not say", F), ("parallel title as a key title", "um", VARIANTS_UM, "marc21", marc(f("222", " 0", a="The harbour")), "title written in 222", F),
 # --- type of date
 ("m for a monograph of several years that its source codes d", "im", SERIAL_CODE, "marc21", marc(c8=X.c008("m", "1987", "1990")), None, F), ("d for a monograph, as its source", "im", SERIAL_CODE, "marc21", marc(c8=X.c008("d", "1987", "1990")), "code of a serial, the source's own", S),
 # --- performances
 ("first performance, so called", "im", REVIVED, "mods", mods(first("Création")), None, F), ("first performance, so called", "im", REVIVED, "dc", dc(description="Première représentation : Lyon, Grand-Théâtre, 19790501"), None, F), ("first performance as another one", "im", REVIVED, "mods", mods(first("Autre représentation")), None, F),
 ("first performance as the one described", "im", REVIVED, "mods", mods(first("Représentation")), "another performance", F), ("the one described as the first", "im", REVIVED, "mods", mods(first("Création", "Paris, Petit-Théâtre, 19850306")), "given as the first one", F), ("the one described as another", "im", REVIVED, "mods", mods(first("Autre représentation", "Paris, Petit-Théâtre, 19850306")), "given as another one", F),
 ("the first is the one described", "im", CREATED, "mods", mods(first("Création", "Paris, Petit-Théâtre, 19850306")), None, F), ("the one described, in 265 and 315, as another", "im", CREATED, "mods", mods(first("Autre représentation", "Paris, Petit-Théâtre, 19850306")), "given as another one", F),
 ("a show that its source dates twice", "im", TWO_DATES, "mods", mods(first("Représentation", "Paris, Athénée, 18960212")), None, F), ("a show that its source dates twice", "im", TWO_DATES, "mods", mods(first("Autre représentation", "Paris, Athénée, 18960212")), None, F),
 ("coded year of the show", "im", CODED, "mods", mods(first("Représentation", "1946")), None, F), ("another year than the coded one", "im", CODED, "mods", mods(first("Représentation", "1947")), "absent from the source: note", F),
 ("a show as an activity", "im", REVIVED, "linked-art", event(word="Spectacle"), None, F), ("a show as an event, its date with hyphens", "im", REVIVED, "linked-art", event("Event", date="1985-03-06"), None, F), ("a show at the place of its first performance", "im", REVIVED, "ntriples", e7(place="Bruxelles"), "perf_place", F),
 ("a show on another day", "im", REVIVED, "linked-art", event(date="1985-03-07"), "absent from the source: date", F), ("a span that begins on another day", "im", REVIVED, "linked-art", event(begin="1985-03-16T00:00:00Z"), "month and day", F), ("a show as E7", "im", REVIVED, "ntriples", e7(), None, F), ("a show as a book", "im", REVIVED, "linked-art", la(), "performance stated as an object", F),
 # --- objects in three dimensions
 ("a made object, by its production", "im", COSTUME, "linked-art", la_with({"title": "Costume", "class": "HumanMadeObject"}, produced_by={"type": "Production", "carried_out_by": [{"id": "urn:x:g", "type": "Group", "_label": "Alpha"}], "took_place_at": [{"id": "urn:x:pl", "type": "Place", "_label": "Paris"}], "timespan": {"type": "TimeSpan", "identified_by": [{"type": "Name", "content": "1987"}]}}, made_of=[{"id": "urn:x:m", "type": "Material", "_label": "soie"}]).replace('"created_by": {"type": "Creation"}, ', ""), None, F),
 ("a made object in RDF", "im", COSTUME, "ntriples", made_object(maker="Alpha", place="Paris", date="1987", material="soie"), None, F), ("another maker of the object", "im", COSTUME, "ntriples", made_object(maker="Paris"), "object_maker taken from another role", F), ("another year of the object", "im", COSTUME, "ntriples", made_object(date="1978"), "A absent from the source: date", F), ("another material of the object", "im", COSTUME, "ntriples", made_object(material="laine"), "material", F),
 ("a text as a made object", "im", im(), "linked-art", la(**{"class": "HumanMadeObject", "lang": None}).replace(', "created_by": {"type": "Creation"}', ""), "class HumanMadeObject", F),
 # --- classification
 ("Dewey number with its edition", "im", DEWEY, "marc21", marc(f("082", "04", a="841.912", _2="22")), None, F), ("Dewey number with its edition", "um", DEWEY_UM, "mods", mods(klass("841.912", "ddc", "22")), None, F), ("Dewey number of another edition", "im", DEWEY, "marc21", marc(f("082", "04", a="841.912", _2="23")), "edition of the scheme", F),
 ("Dewey number given as UDC", "um", DEWEY_UM, "mods", mods(klass("841.912", "udc")), "another scheme", F), ("caption of a class as its number", "im", DEWEY, "marc21", marc(f("082", "04", a="Poésie", _2="22")), "caption or edition", F), ("class altered", "im", DEWEY, "marc21", marc(f("082", "04", a="841.921", _2="22")), "class", F),
 ("class of the national bibliography", "im", OTHER, "marc21", marc(f("500", a="Cadre de classement de la Bibliographie nationale française : 804")), None, F), ("the same, under a code that no list of the LoC gives", "im", OTHER, "marc21", marc(f("084", a="804", _2="frbnpnav")), "not in the list of classification", B), ("the same, without its scheme", "im", OTHER, "marc21", marc(f("084", a="804")), "084 without $2", B), ("the same, as a Dewey number", "im", OTHER, "marc21", marc(f("082", "04", a="804", _2="22")), "another scheme", F),
 # --- functions by their words, dates of names
 ("MARC relator term", "im", AUTHOR, "mods", mods(said("translator")), None, F), ("BnF label", "im", AUTHOR, "mods", mods(said("Traducteur")), None, F), ("another relator term", "im", AUTHOR, "mods", mods(said("illustrator")), "wrong function", F), ("another BnF label", "im", AUTHOR, "mods", mods(said("Illustrateur")), "wrong function", F),
 ("relator term in $e", "im", AUTHOR, "marc21", marc(many("700", ("a", "Kerbrat, Yann,"), ("d", "1820-1890,"), ("e", "translator."), ind="1 ")), None, F), ("another relator term in $e", "im", AUTHOR, "marc21", marc(many("700", ("a", "Kerbrat, Yann,"), ("e", "illustrator."), ind="1 ")), "wrong function", F),
 ("dates of a person, apart", "im", AUTHOR, "mods", mods(name("personal", ("", "Kerbrat, Yann"), ("date", "1820-1890"), role="trl")), None, F), ("dates of another person", "im", AUTHOR, "mods", mods(name("personal", ("", "Kerbrat, Yann"), ("date", "1920-1999"), role="trl")), "agent dates", F),
]
