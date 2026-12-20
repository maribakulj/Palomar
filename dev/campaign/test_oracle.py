"""The oracle aligns each source record with its own output (review of
2026-12-20, D3): two records whose authors an exporter swaps score 0 % in
role, not 100 %.

    python3 -I dev/campaign/test_oracle.py
"""
import importlib.util
import json
import os
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("oracle", os.path.join(HERE, "oracle.py"))
oracle = importlib.util.module_from_spec(spec)
spec.loader.exec_module(oracle)

MARC = "http://www.loc.gov/MARC21/slim"


def record(cn, author, title):
    return ('<record><leader>00000cam a2200000 i 4500</leader>'
            '<controlfield tag="001">%s</controlfield>'
            '<datafield tag="100" ind1="1" ind2=" "><subfield code="a">%s</subfield></datafield>'
            '<datafield tag="245" ind1="0" ind2="0"><subfield code="a">%s</subfield></datafield>'
            '</record>' % (cn, author, title))


def collection(*recs):
    return '<collection xmlns="%s">%s</collection>' % (MARC, "".join(recs))


SOURCE = [("a1", "Hugo, Victor", "Les Misérables"), ("a2", "Sand, George", "Indiana")]


def run(outputs):
    """The oracle's rows for a two-record MARC21 page whose output, record by
    record, is `outputs` ([(key, author, title)])."""
    d = tempfile.mkdtemp()
    corpus, camp = os.path.join(d, "corpus"), os.path.join(d, "camp")
    os.makedirs(corpus)
    os.makedirs(os.path.join(camp, "out", "t"))
    with open(os.path.join(corpus, "p1.xml"), "w") as f:
        f.write(collection(*(record(*r) for r in SOURCE)))
    with open(os.path.join(corpus, "manifest.json"), "w") as f:
        json.dump({"source": "t", "format": "marc21", "pages": [{"file": "p1.xml"}]}, f)
    with open(os.path.join(camp, "out", "t", "p1.marc21.jsonl"), "w") as f:
        for key, author, title in outputs:
            f.write(json.dumps({"key": key, "record": key, "output": collection(record(key, author, title))}) + "\n")
    oracle.main(corpus, camp)
    rows = json.load(open(os.path.join(camp, "t.oracle.json")))["rows"]
    return {r["element"]: r for r in rows if r["to"] == "marc21"}


class Alignment(unittest.TestCase):
    def test_an_honest_output_keeps_every_author_in_role(self):
        rows = run(SOURCE)
        self.assertEqual((2, 2, 2), (rows["creator"]["n"], rows["creator"]["found"], rows["creator"]["in_role"]))

    def test_swapped_authors_are_neither_found_nor_in_role(self):
        rows = run([("a1", "Sand, George", "Les Misérables"), ("a2", "Hugo, Victor", "Indiana")])
        self.assertEqual(0, rows["creator"]["in_role"])
        self.assertEqual(0, rows["creator"]["found"])
        self.assertEqual(2, rows["title"]["in_role"])

    def test_a_record_with_no_output_of_its_key_is_unaligned(self):
        rows = run([("a1", "Hugo, Victor", "Les Misérables")])
        self.assertEqual(1, rows["creator"]["unaligned"])
        self.assertEqual(1, rows["creator"]["in_role"])



LIDO = "http://www.lido-schema.org"


class LidoDate(unittest.TestCase):
    def test_the_date_is_the_event_s_not_its_actor_s_life(self):
        # campaign E1 (review of 2026-12-20): an actor's birth year was read as
        # the object's date, so museum-digital dates scored 0 % in role
        from lxml import etree
        l = etree.fromstring(
            '<lido:lido xmlns:lido="%s"><lido:event><lido:eventType><lido:term>Hergestellt</lido:term></lido:eventType>'
            '<lido:eventActor><lido:actorInRole><lido:actor><lido:nameActorSet><lido:appellationValue>Barlach, Ernst'
            '</lido:appellationValue></lido:nameActorSet><lido:vitalDatesActor><lido:earliestDate>1870</lido:earliestDate>'
            '</lido:vitalDatesActor></lido:actor></lido:actorInRole></lido:eventActor>'
            '<lido:eventDate><lido:date><lido:earliestDate>1901</lido:earliestDate></lido:date></lido:eventDate>'
            '</lido:event></lido:lido>' % LIDO)
        self.assertEqual(["1901"], oracle.lido_values(l)["date"])


if __name__ == "__main__":
    unittest.main()
