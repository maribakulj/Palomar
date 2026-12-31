"""The oracle explains no truncation (final review of 2026-12-30, C1 and
C2): a value that is a strict part of the institution's, or of the field
it was read from, is a value to examine, never `explained`; and the
oracle's readings of a source do not copy Palomar's.

    python3 -I dev/oracle/test_compare.py
"""
import importlib.util
import json
import os
import tempfile
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("compare", os.path.join(HERE, "compare.py"))
compare = importlib.util.module_from_spec(spec)
spec.loader.exec_module(compare)


def run(oracle, pal, source=None):
    with tempfile.TemporaryDirectory() as d:
        return compare.compare(oracle, pal, os.path.join(d, "out.json"), source)


class Explains(compare.Explainer):
    """A source that has every value Palomar states."""

    def __init__(self, vs):
        super().__init__({"k": {"canon/title": [compare.norm(v) for v in vs], "canon/agent": [compare.norm(v) for v in vs]}})


class SubPart(unittest.TestCase):
    def test_a_strict_part_of_the_institution_s_value_is_to_examine(self):
        res = run({"k": [("canon/title", None, "Annual report. Part 2, Statistics")]},
                  {"k": [("canon/title", None, "Annual report.")]},
                  Explains(["Annual report."]))
        self.assertEqual(1, res["tally"].get("canon/title|sub-part"))
        self.assertEqual(1, res["records-to-explain"])
        self.assertIn("to-examine", res["classes"])
        self.assertNotIn("explained", res["classes"])

    def test_a_value_that_holds_the_institution_s_and_more_is_to_examine(self):
        res = run({"k": [("canon/agent", None, "Louis")]},
                  {"k": [("canon/agent", None, "Louis XIV, roi de France")]},
                  Explains([]))
        self.assertEqual(1, res["tally"].get("canon/agent|super-part"))
        self.assertEqual(1, res["records-to-explain"])

    def test_the_source_s_whole_value_where_the_institution_writes_a_part(self):
        res = run({"k": [("canon/date", None, "1963")]},
                  {"k": [("canon/date", None, "cop. 1963")]},
                  type("S", (compare.Explainer,), {})({"k": {"canon/date": ["cop. 1963"]}}))
        self.assertEqual(1, res["tally"].get("canon/date|institution-part"))
        self.assertEqual(0, res["records-to-explain"])

    def test_a_name_without_its_dates_or_fuller_form_is_less_precise(self):
        res = run({"k": [("canon/agent", None, "Mayer, J. C. A. (Johann Christoph Andreas), 1747-1801")]},
                  {"k": [("canon/agent", None, "Mayer, J. C. A.")]})
        self.assertEqual(1, res["tally"].get("canon/agent|name-unqualified"))
        self.assertEqual({"less-precise": 1, "loss": 1}, res["classes"])

    def test_an_entry_element_is_not_a_name_without_its_qualifiers(self):
        res = run({"k": [("canon/agent", None, "Louis XIV, roi de France (1638-1715)")]},
                  {"k": [("canon/agent", None, "Louis")]})
        self.assertEqual(1, res["tally"].get("canon/agent|sub-part"))

    def test_a_role_the_institution_gives_the_name_with_its_qualifier(self):
        res = run({"k": [("canon/agent", "creator", ["Observatoire de l'enfance (Nord)"]),
                         ("canon/agent", "publisher", ["Observatoire de l'enfance"])]},
                  {"k": [("canon/agent", "creator", "Observatoire de l'enfance")]})
        self.assertEqual(1, res["tally"].get("canon/agent|name-unqualified"))
        self.assertIsNone(res["tally"].get("canon/agent|role"))
        res = run({"k": [("canon/agent", "creator", ["Blay-Foldex (Fondettes, Indre-et-Loire)"]),
                         ("canon/agent", "publisher", ["Blay-Foldex"])]},
                  {"k": [("canon/agent", "creator", "Blay-Foldex"), ("canon/agent", "contributor", "Blay-Foldex")]})
        self.assertEqual(1, res["tally"].get("canon/agent|role-weaker"))
        res = run({"k": [("canon/agent", "publisher", ["Observatoire de l'enfance"])]},
                  {"k": [("canon/agent", "creator", "Observatoire de l'enfance")]})
        self.assertEqual(1, res["tally"].get("canon/agent|role"))

    def test_a_relator_of_a_name_without_its_fuller_form_is_less_precise(self):
        self.assertTrue(compare.relator_unqualified("hughes, david w|aut", "hughes, david w. (david wolstenholme)|aut"))
        self.assertFalse(compare.relator_unqualified("hughes, david w|ill", "hughes, david w. (david wolstenholme)|aut"))
        self.assertFalse(compare.relator_unqualified("hughes|aut", "hughes, david w. (david wolstenholme)|aut"))

    def test_an_equal_value_agrees(self):
        res = run({"k": [("canon/title", None, "Annual report.")]}, {"k": [("canon/title", None, "Annual report")]})
        self.assertEqual({"exact": 1}, res["classes"])


MXC = "info:lc/xmlns/marcxchange-v2"


def mxc(fmt, *fields):
    body = "".join('<mxc:datafield tag="%s" ind1=" " ind2=" ">%s</mxc:datafield>' % (
        tag, "".join('<mxc:subfield code="%s">%s</mxc:subfield>' % (c, v) for c, v in sfs)) for tag, sfs in fields)
    return ('<r xmlns:mxc="%s"><mxc:record format="%s" id="ark:/12148/cb12345678x">'
            '<mxc:controlfield tag="001">FRBNF12345678</mxc:controlfield>%s</mxc:record></r>' % (MXC, fmt, body))


def marcx(fmt, *fields):
    with tempfile.TemporaryDirectory() as d:
        with open(os.path.join(d, "p.xml"), "w", encoding="utf-8") as w:
            w.write(mxc(fmt, *fields))
        return compare.MarcxExplainer(compare.marcx_source(d, fmt.lower()))


class MarcxReading(unittest.TestCase):
    def test_a_name_cut_from_its_heading_is_no_reading_of_the_source(self):
        src = marcx("UNIMARC", ("700", [("a", "Louis"), ("d", "XIV"), ("c", "roi de France"), ("f", "1638-1715")]))
        self.assertEqual("sub-part-of-source", src.palomar("12345678", "canon/agent", "louis"))
        self.assertIn(src.palomar("12345678", "canon/agent", compare.norm("Louis XIV, roi de France")),
                      ("as-in-source", "as-in-source-but-punctuation"))

    def test_a_name_without_its_dates_is_its_heading(self):
        src = marcx("INTERMARC", ("700", [("a", "Hugo"), ("m", "Victor"), ("d", "1802-1885"), ("4", "0070")]))
        self.assertIn(src.palomar("12345678", "canon/agent", compare.norm("Hugo, Victor")),
                      ("as-in-source", "as-in-source-but-punctuation"))

    def test_a_subject_reduced_to_its_head_is_no_reading_of_the_source(self):
        src = marcx("UNIMARC", ("600", [("a", "Hugo"), ("b", "Victor"), ("f", "1802-1885"), ("x", "Correspondance")]))
        self.assertEqual("sub-part-of-source", src.palomar("12345678", "canon/subject", compare.norm("Hugo, Victor")))

    def test_a_reordered_heading_is_no_composition_of_one_field(self):
        src = marcx("UNIMARC", ("606", [("a", "Gravure"), ("y", "France"), ("z", "17e siècle")]))
        self.assertNotIn(src.palomar("12345678", "canon/subject", compare.norm("France -- Gravure -- 17e siècle")),
                         ("as-in-source", "composed-from-one-field"))

    def test_a_title_with_its_part_and_a_title_proper(self):
        src = marcx("UNIMARC", ("200", [("a", "Aspasie"), ("h", "Acte 2"), ("i", "Le tombeau"), ("f", "par X")]))
        self.assertIn(src.palomar("12345678", "canon/title", compare.norm("Aspasie. Acte 2. Le tombeau")),
                      ("as-in-source", "as-in-source-but-punctuation"))
        self.assertEqual("sub-part-of-source", src.palomar("12345678", "canon/title", compare.norm("Aspasie")))

    def test_a_publisher_is_its_own_subfield(self):
        src = marcx("UNIMARC", ("210", [("a", "Paris"), ("c", "Hachette"), ("d", "1890")]))
        self.assertEqual("as-in-source", src.palomar("12345678", "canon/agent", "hachette"))
        self.assertEqual("as-in-source", src.palomar("12345678", "canon/date", "1890"))


MODS = "http://www.loc.gov/mods/v3"


def mods(body):
    return ET.fromstring('<mods xmlns="%s"><recordInfo><recordIdentifier>k</recordIdentifier></recordInfo>%s</mods>' % (MODS, body))


class ModsReading(unittest.TestCase):
    def facts(self, body, field):
        _, fs = compare.mods_facts(mods(body))
        out = []
        for f, _, v in fs:
            if f == field:
                out += v if isinstance(v, list) else [v]
        return [compare.norm(x) for x in out]

    def test_a_term_of_address_is_part_of_the_name(self):
        fs = self.facts('<name type="personal"><namePart>Louis</namePart><namePart type="termsOfAddress">XIV, King of France</namePart></name>', "canon/agent")
        self.assertNotIn("louis", fs)
        self.assertIn(compare.norm("Louis XIV, King of France"), fs)

    def test_the_first_part_of_a_body_is_not_its_name(self):
        fs = self.facts('<name type="corporate"><namePart>United States.</namePart><namePart>Congress.</namePart></name>', "canon/agent")
        self.assertNotIn(compare.norm("United States."), fs)

    def test_a_relator_term_is_its_code(self):
        _, fs = compare.mods_facts(mods('<name type="personal"><namePart>Hughes, David W. (David Wolstenholme),</namePart>'
                                        '<namePart type="date">1941-</namePart><role><roleTerm type="text">author</roleTerm></role></name>'))
        rel = [(r, v) for f, r, v in fs if f == "canon/relator"]
        self.assertEqual(["aut"], [v for _, v in rel])
        self.assertIn("Hughes, David W. (David Wolstenholme),", rel[0][0])

    def test_an_invalid_identifier_is_not_the_resource_s(self):
        fs = self.facts('<identifier type="isbn" invalid="yes">123</identifier><identifier type="isbn">456</identifier>', "canon/identifier")
        self.assertEqual(["456"], fs)


MARC = "http://www.loc.gov/MARC21/slim"


class MarcReading(unittest.TestCase):
    def test_a_uniform_title_is_read_whole(self):
        rec = ET.fromstring('<record xmlns="%s"><controlfield tag="001">k</controlfield>'
                            '<datafield tag="240" ind1="1" ind2="0"><subfield code="a">Poems.</subfield>'
                            '<subfield code="k">Selections.</subfield><subfield code="l">English</subfield>'
                            '</datafield></record>' % MARC)
        _, fs = compare.marc_facts(rec)
        self.assertEqual([compare.norm("Poems. Selections. English")],
                         [compare.norm(v) for f, _, v in fs if f == "canon/uniform-title"])

    def test_a_title_with_a_part_is_read_whole(self):
        rec = ET.fromstring('<record xmlns="%s"><controlfield tag="001">k</controlfield>'
                            '<datafield tag="245" ind1="1" ind2="0"><subfield code="a">Annual report.</subfield>'
                            '<subfield code="n">Part 2,</subfield><subfield code="p">Statistics /</subfield>'
                            '<subfield code="c">by X.</subfield></datafield></record>' % MARC)
        _, fs = compare.marc_facts(rec)
        titles = [compare.norm(x) for f, _, v in fs if f == "canon/title" for x in (v if isinstance(v, list) else [v])]
        self.assertIn(compare.norm("Annual report. Part 2, Statistics"), titles)
        self.assertNotIn(compare.norm("Annual report."), titles)

    def test_a_subject_s_head_alone_is_not_the_subject(self):
        rec = ET.fromstring('<record xmlns="%s"><controlfield tag="001">k</controlfield>'
                            '<datafield tag="600" ind1="1" ind2="0"><subfield code="a">Hugo, Victor,</subfield>'
                            '<subfield code="d">1802-1885</subfield><subfield code="v">Correspondence.</subfield></datafield></record>' % MARC)
        _, fs = compare.marc_facts(rec)
        subjects = [compare.norm(x) for f, _, v in fs if f == "canon/subject" for x in (v if isinstance(v, list) else [v])]
        self.assertNotIn(compare.norm("Hugo, Victor"), subjects)
        self.assertNotIn(compare.norm("Correspondence."), subjects)



class ReviewOfV14(unittest.TestCase):
    """The oracle's own faults the independent review of the V14 control
    lot found (C1, C2, C4, C5): a meeting read as a person, two subjects
    agreeing with their join, a main entry made a creator whatever its
    function, a publisher of any event, and an excuse blind to the role."""

    def marc(self, *fields):
        body = "".join('<datafield tag="%s" ind1=" " ind2=" ">%s</datafield>' % (t, "".join(
            '<subfield code="%s">%s</subfield>' % (c, v) for c, v in sfs)) for t, sfs in fields)
        return compare.marc_facts(ET.fromstring('<record xmlns="%s"><controlfield tag="001">k</controlfield>%s</record>' % (MARC, body)))[1]

    def agents(self, fs):
        return [(r, compare.norm(x)) for f, r, v in fs if f == "canon/agent" for x in (v if isinstance(v, list) else [v])]

    def test_a_meeting_s_name_is_without_its_number_date_and_place(self):
        names = [v for _, v in self.agents(self.marc(("111", [("a", "Symposium on Lipids"), ("n", "(3 :"), ("d", "1990 :"), ("c", "Basel)")])))]
        self.assertIn(compare.norm("Symposium on Lipids"), names)

    def test_two_terms_are_not_their_join(self):
        res = run({"k": [("canon/subject", None, "Alpha--Beta")]}, {"k": [("canon/subject", None, "Alpha Beta")]})
        self.assertIsNone(res["tally"].get("canon/subject|agree-but-punctuation"))
        res = run({"k": [("canon/subject", None, "Alpha -- Beta.")]}, {"k": [("canon/subject", None, "Alpha--Beta")]})
        self.assertEqual(1, res["tally"].get("canon/subject|agree"))

    def test_an_editor_s_main_entry_is_a_contributor(self):
        self.assertIn(("contributor", compare.norm("Mitzschke, Gustav Adolf")),
                      self.agents(self.marc(("100", [("a", "Mitzschke, Gustav Adolf,"), ("e", "ed.")]))))
        self.assertIn(("creator", compare.norm("Muller, Hans")), self.agents(self.marc(("100", [("a", "Muller, Hans,"), ("e", "author.")]))))
        self.assertIn(("creator", compare.norm("Muller, Hans")), self.agents(self.marc(("100", [("a", "Muller, Hans,"), ("4", "cmp")]))))
        self.assertIn((compare.UNSTATED, compare.norm("Muller, Hans")), self.agents(self.marc(("100", [("a", "Muller, Hans,"), ("e", "redactor.")]))))
        _, fs = compare.mods_facts(mods('<name type="personal" usage="primary"><namePart>Mitzschke, Gustav Adolf</namePart>'
                                        '<role><roleTerm type="text">ed.</roleTerm></role></name>'))
        self.assertIn(("contributor", compare.norm("Mitzschke, Gustav Adolf")), self.agents(fs))

    def test_a_publisher_is_the_agent_of_a_publication(self):
        _, fs = compare.mods_facts(mods('<originInfo eventType="digitization"><publisher>Digitizer</publisher></originInfo>'
                                        '<originInfo><publisher>Publisher</publisher></originInfo>'))
        self.assertIn(("publisher", compare.norm("Publisher")), self.agents(fs))
        self.assertNotIn(("publisher", compare.norm("Digitizer")), self.agents(fs))

    def test_an_excuse_of_the_source_checks_the_role(self):
        class Src(compare.Explainer):
            def __init__(self):
                super().__init__({"k": {"canon/agent": [compare.norm("Muller, Hans")],
                                        "role:canon/agent:" + compare.norm("Muller, Hans"): ["contributor"]}})
        res = run({"k": [("canon/agent", "contributor", "Muller, H.")]}, {"k": [("canon/agent", "creator", "Muller, Hans")]}, Src())
        self.assertEqual(1, res["tally"].get("canon/agent|role-not-in-source"))
        self.assertIn("error", res["classes"])


class ReadingMutations(unittest.TestCase):
    """C3: an error of reading, not of writing, is seen: the oracle compares
    what Palomar reads with what the institution says, field by field and
    kind by kind."""

    def test_a_name_reduced_to_its_entry_element_is_to_examine(self):
        res = run({"k": [("canon/agent", "creator", "Louis XIV, King of France")]},
                  {"k": [("canon/agent", "creator", "Louis")]})
        self.assertEqual(1, res["tally"].get("canon/agent|sub-part"))
        self.assertEqual(1, res["records-to-explain"])

    def test_a_subject_of_another_kind_is_an_error(self):
        sj = mods('<subject authority="lcsh"><geographic>Scotland</geographic><topic>History</topic></subject>')
        _, fs = compare.mods_facts(sj)
        self.assertIn(("canon/subject", "place", ["Scotland--History"]), fs)
        res = run({"k": [("canon/subject", "place", ["Scotland--History"])]},
                  {"k": [("canon/subject", "topic", "Scotland--History")]})
        self.assertEqual(1, res["tally"].get("canon/subject|role"))
        self.assertIn("error", res["classes"])

    def test_the_kind_marc_states_of_a_subject(self):
        self.assertEqual("work", compare.marc_subject_kind("600", "1", [("a", "Shakespeare, William,"), ("t", "Hamlet")]))
        self.assertEqual("family", compare.marc_subject_kind("600", "3", [("a", "Medici")]))
        self.assertEqual("place", compare.marc_subject_kind("651", " ", [("a", "Scotland")]))
        self.assertIsNone(compare.marc_subject_kind("653", " ", [("a", "x")]))
        name_title = ET.fromstring('<subject xmlns="http://www.loc.gov/mods/v3"><name type="personal"><namePart>X</namePart></name>'
                                   '<titleInfo><title>T</title></titleInfo></subject>')
        self.assertEqual("work", compare.mods_subject_kind(name_title))

    def test_a_date_without_its_qualifier_is_to_examine(self):
        res = run({"k": [("canon/date", compare.UNSTATED, "ca. 1850")]},
                  {"k": [("canon/date", "unspecified", "1850")]})
        self.assertEqual(1, res["tally"].get("canon/date|sub-part"))

    def test_a_host_s_title_read_as_the_resource_s_is_an_error(self):
        res = run({"k": [("canon/title", None, "An article")]},
                  {"k": [("canon/title", None, "An article"), ("canon/title", None, "The journal of things")]})
        self.assertEqual(1, res["tally"].get("canon/title|palomar-only"))
        self.assertIn("error", res["classes"])


class Bound(unittest.TestCase):
    """The bound is the exact one, not the rule of three (final review, D3)."""

    def test_the_exact_bound_of_none_in_300(self):
        self.assertAlmostEqual(0.00994, compare.bound_95(300), places=5)
        self.assertLess(compare.bound_95(300), 3.0 / 300)


class DnbOfOtherRepresentations(unittest.TestCase):
    """The V13 lot's DNB MODS and Dublin Core are compared with the DNB's
    MARC 21 of the same record: the keys meet, and the Dublin Core
    record's own reading is keyed by its IDN."""

    def test_the_keys_are_the_idn(self):
        self.assertEqual("1140967452", compare.KEYS["dnb-marc-of-dc"]("oai_3Adnb_2Ede_2Fdnb_2F1140967452"))
        self.assertEqual("210204877", compare.KEYS["dnb-marc-of-mods"]("r210204877"))

    def test_the_dublin_core_is_read_by_its_idn(self):
        rec = ('<OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/"><GetRecord><record><header>'
               '<identifier>oai:dnb.de/dnb/1140967452</identifier></header><metadata>'
               '<dc xmlns="http://www.openarchives.org/OAI/2.0/oai_dc/" xmlns:dc="http://purl.org/dc/elements/1.1/">'
               '<dc:title>Ein Titel</dc:title></dc></metadata></record></GetRecord></OAI-PMH>')
        with tempfile.TemporaryDirectory() as d:
            open(os.path.join(d, "page-0001.xml"), "w", encoding="utf-8").write(rec)
            got = compare.oai_dc_source(d, r"oai:dnb\.de/dnb/(\w+)$")
        self.assertEqual(["ein titel"], got["1140967452"]["canon/title"])



class DcSourceRole(unittest.TestCase):
    def test_a_role_the_dublin_core_states_is_as_in_source(self):
        with tempfile.TemporaryDirectory() as d:
            with open(os.path.join(d, "page-0001.xml"), "w", encoding="utf-8") as w:
                w.write('<OAI-PMH xmlns="http://www.openarchives.org/OAI/2.0/"><GetRecord><record><header>'
                        '<identifier>oai:dnb.de/dnb/1082320773</identifier></header><metadata>'
                        '<oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/" xmlns:dc="http://purl.org/dc/elements/1.1/">'
                        '<dc:creator>Deutsche Multiple Sklerose Gesellschaft</dc:creator></oai_dc:dc></metadata></record>'
                        '</GetRecord></OAI-PMH>')
            src = compare.Explainer(compare.oai_dc_source(d, r"oai:dnb\.de/dnb/(\w+)$"))
        res = run({"1082320773": [("canon/agent", "contributor", "Deutsche Multiple Sklerose Gesellschaft")]},
                  {"1082320773": [("canon/agent", "creator", "Deutsche Multiple Sklerose Gesellschaft")]}, src)
        self.assertEqual(1, res["tally"].get("canon/agent|role-as-in-source"))
        self.assertEqual(0, res["records-to-explain"])


if __name__ == "__main__":
    unittest.main()
