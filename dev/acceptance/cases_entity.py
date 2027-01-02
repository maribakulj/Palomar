"""Small records for the entities of an imprint (entity.py): a Place or an actor is a plain name; the phrase around it stands in a statement only.
The same form as cases.py."""
from cases import im, um, many, mods, marc, nt, la, IMPRINT
from fixtures import f
F = "false"
PLACE, ACTOR = "phrase of the imprint made a place", "phrase of the imprint made an actor"
both = lambda what, fmt, rec, fam, *ev: [(what, fmt, rec, t, w(events=list(ev)), fam, F) for t, w in (("ntriples", nt), ("linked-art", la))]
one = lambda *xs: im(IMPRINT(*xs)); um1 = lambda *xs: um(many("210", *xs))
def places(*vs): return sum([both("a place: " + v, "im", one(("a", v), ("d", "1987")), fam, ("F30", None, v, "1987")) for v, fam in vs], [])
def actors(*vs): return sum([both("an actor: " + v, "im", one(("a", "Paris"), ("c", v), ("d", "1987")), fam, ("F30", v, "Paris", "1987")) for v, fam in vs], [])
SPAIN = one(("a", "Paris"), ("c", "Alpha"), ("a", "impr. en Espagne"), ("d", "1987")); THEN = one(("a", "Paris"), ("a", "puis Chicago"), ("c", "Alpha"), ("d", "1987")); MASSON = one(("a", "Paris, Masson"), ("d", "1987"))
ATARI = one(("a", "Paris"), ("c", "Alpha"), ("c", "distribuido por Atari"), ("d", "1987")); SAEM = one(("a", "Paris"), ("c", "Alpha"), ("c", "distribution SAEM Transport presse"), ("d", "1987"))
DRUCK = one(("a", "Wien"), ("c", "Druck von B. Paul"), ("d", "1887")); VOSTRE = one(("a", "Paris"), ("c", "Philippe Pigouchet pour Simon Vostre"), ("d", "1498"))
ISSUED = lambda place, name, ev="publication": '<originInfo eventType="%s"><place><placeTerm type="text">%s</placeTerm></place><publisher>%s</publisher><dateIssued>1987</dateIssued></originInfo>' % (ev, place, name)
NAMED = lambda name, ev: '<originInfo eventType="%s"><publisher>%s</publisher></originInfo>' % (ev, name)
ENTITIES = sum([
 places(("impr. en Espagne", PLACE), ("puis Chicago", PLACE), ("In Venetia", PLACE), ("De l'imprimerie de Charles Chappelain, ruë des Carmes", PLACE), ("Paris ; Lyon", PLACE), ("[S.l.]", "made a place"),
        ("Cambridge, Mass.", None), ("01-Péronnas", None), ("Paris 75008", None), ("A Coruña", None), ("Port-au-Prince", None), ("London, U.K.", None), ("Le Plessis-Trévise", None), ("Saint-Martin-de-Ré", None)),
 both("a place: Paris, Masson", "im", MASSON, PLACE, ("F30", None, "Paris, Masson", "1987")), both("a place taken out of it: Paris", "im", MASSON, None, ("F30", "Masson", "Paris", "1987")),
 both("a place taken out of a phrase: Chicago", "im", THEN, None, ("F30", "Alpha", "Chicago", "1987")), both("a country where it was printed", "im", SPAIN, None, ("F30", "Alpha", "Paris", "1987"), ("F32", None, "Espagne", None)),
 both("a country of printing as that of publication", "im", SPAIN, "", ("F30", "Alpha", "Espagne", "1987")),
 actors(("Druck von B. Paul", ACTOR), ("chez Brunet", ACTOR), ("Philippe Pigouchet pour Simon Vostre", ACTOR), ("Lyon chez Brunet", ACTOR), ("Alpha ; Beta", ACTOR), ("imprimé par Alpha", ACTOR),
        ("Impr. Corlet", None), ("Presses de l'estuaire", None), ("Société pour la diffusion du livre", None), ("DG Diffusion", None), ("Alpha et Beta", None), ("Éd. du Port", None), ("Librairie Alpha", None), ("Typographie de Chaix", None)),
 both("a distributor: distribuido por Atari", "im", ATARI, ACTOR, ("F30", "Alpha", "Paris", "1987"), ("E7", "distribuido por Atari", None, None)), both("a distributor taken out of it: Atari", "im", ATARI, None, ("F30", "Alpha", "Paris", "1987"), ("E7", "Atari", None, None)),
 both("who distributes, as the publisher", "im", ATARI, "", ("F30", "Atari", "Paris", "1987")), both("a distributor: distribution SAEM", "im", SAEM, ACTOR, ("F30", "distribution SAEM Transport presse", "Paris", "1987")),
 both("an UNIMARC place: puis Chicago", "um", um1(("a", "puis Chicago"), ("c", "Alpha"), ("d", "1987")), PLACE, ("F30", "Alpha", "puis Chicago", "1987")), both("an UNIMARC place: Chicago", "um", um1(("a", "Chicago"), ("c", "Alpha"), ("d", "1987")), None, ("F30", "Alpha", "Chicago", "1987")),
 both("an UNIMARC actor: Druck von", "um", um1(("a", "Wien"), ("c", "Druck von B. Paul"), ("d", "1887")), ACTOR, ("F30", "Druck von B. Paul", "Wien", "1887")),
 [("the phrase, in a statement", "im", x, "ntriples", nt(statements=[("Publication Statement", s)]), None, F) for x, s in ((THEN, "Paris ; puis Chicago : Alpha, 1987"), (DRUCK, "Wien : Druck von B. Paul, 1887"), (VOSTRE, "Paris : Philippe Pigouchet pour Simon Vostre, 1498"))],
 [("the phrase, transcribed: MODS", "im", THEN, "mods", mods(ISSUED("puis Chicago", "Alpha")), None, F), ("the phrase, transcribed: MARC 21", "im", DRUCK, "marc21", marc(f("264", " 1", a="Wien :", b="Druck von B. Paul,", c="1887")), None, F),
  ("distribuido por, distribution in MODS", "im", ATARI, "mods", mods(ISSUED("Paris", "Alpha"), NAMED("distribuido por Atari", "distribution")), None, F), ("distribuido por, publication in MODS", "im", ATARI, "mods", mods(ISSUED("Paris", "Alpha"), NAMED("distribuido por Atari", "publication")), "distributor, so called", F),
  ("distribuido por, 264 _2", "im", ATARI, "marc21", marc(f("264", " 1", a="Paris :", b="Alpha,", c="1987"), f("264", " 2", b="distribuido por Atari")), None, F), ("distribuido por, 264 _1", "im", ATARI, "marc21", marc(f("264", " 1", a="Paris :", b="Alpha,", c="1987"), f("264", " 1", b="distribuido por Atari")), "distributor, so called", F),
  ("distribution SAEM, 264 _1", "im", SAEM, "marc21", marc(f("264", " 1", a="Paris :", b="Alpha,", c="1987"), f("264", " 1", b="distribution SAEM Transport presse")), "distributor, so called", F)],
], [])

# a plain name left in the words of a statement is a loss; a phrase left there is none (lost.imprint)
AS_PLACE, AS_ACTOR = "plain place name of an imprint, as an entity", "plain name of a publisher, printer or distributor, as an entity"
SAID = lambda s: nt(statements=[("Publication Statement", s)])
LOST = [("a publisher's name with a small letter inside", "im", one(("a", "Tōkyō"), ("c", "Iwanami shoten"), ("d", "1987")), "ntriples", SAID("Tōkyō : Iwanami shoten, 1987"), AS_ACTOR, 1),
 ("the same as an actor", "im", one(("a", "Tōkyō"), ("c", "Iwanami shoten"), ("d", "1987")), "ntriples", nt(events=[("F30", "Iwanami shoten", "Tōkyō", "1987")]), AS_ACTOR, 0),
 ("a place in Arabic script", "im", one(("a", "دمشق"), ("c", "Alpha"), ("d", "1987")), "ntriples", SAID("دمشق : Alpha, 1987"), AS_PLACE, 1), ("the same as a Place", "im", one(("a", "دمشق"), ("c", "Alpha"), ("d", "1987")), "linked-art", la(events=[("F30", "Alpha", "دمشق", "1987")]), AS_PLACE, 0),
 ("a phrase, in the statement alone", "im", DRUCK, "ntriples", SAID("Wien : Druck von B. Paul, 1887"), AS_ACTOR, 0), ("a place in a phrase, in the statement alone", "im", MASSON, "ntriples", SAID("Paris, Masson, 1987"), AS_PLACE, 0)]
