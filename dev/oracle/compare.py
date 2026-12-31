"""V5: Palomar's reading of each record against the institution's own
conversion of the same record. No Palomar code is run here.

    python3 -I dev/oracle/compare.py <oracle> <palomar.jsonl> <oracle-dir> <out.json>

`<palomar.jsonl>` is written by dev/oracle/facts.clj: one record a line,
its key in the source and its canonical facts `[field role value]`.
`<oracle>` names a reader below; it reads the institution's records in
`<oracle-dir>` into the same shape, keyed the same way, with the fields
the institution's conversion states. Both sides are normalised alike
(NFC, case folded, spaces collapsed, ISBD punctuation trimmed at the
edges).

For each record both sides hold, each value of a field the oracle covers
is:

- agree        : both state it in that field, in the same roles;
- agree-but-punctuation : both state it, but for its ISBD punctuation;
- role         : both state it in that field, and Palomar states a role
                 the oracle does not (the roles of a value are compared as
                 sets: a name may be a creator's and a publisher's);
- role-weaker  : Palomar writes a contributor, the oracle the same name a
                 creator or a publisher (the BnF writes an added entry by
                 the function it codes; the LoC's MODS writes a main entry
                 primary whose coded function denies it created, ADR 0119):
                 contributor says less and nothing contrary;
- role-unconfirmed : Palomar states a role, and the oracle gives the value
                 with no role it says (`UNSTATED`: a LoC MODS name with no
                 `usage`, a `dc:date`, a MARC 008 date): the role is not
                 contrary to the institution's, nor confirmed by it;
- role-missed  : both state it in that field, and the oracle a role
                 Palomar does not (a loss, as oracle-only is);
- elsewhere    : both state it, in different fields;
- palomar-only : Palomar states it and the oracle nowhere;
- oracle-only  : the oracle states it and Palomar nowhere.

The readers say the role of each value as the institution's form states
it, and assume none: a date is a publication's only where the form says so
(a MARC 260 or 264 of second indicator 1, a MODS `dateIssued`,
`dcterms:issued`, HAL's `publicationDate_s`, ADR 0128).

Each outcome is of one of four classes (`CLASSES`, `outcome_class`):
`exact` (agree, agree-but-punctuation), `less-precise` (role-weaker,
role-unconfirmed), `loss` (oracle-only…, role-missed) and `error`
(`DISAGREEMENTS`: palomar-only, role, elsewhere, in-source-other-field);
an outcome the source's explainer gives (`as-in-source`,
`composed-from-one-field`…) is counted as `explained`. A record with an
error is a record to explain; the bound, the exact one-sided 95 % upper
bound of a binomial proportion with no record in error among the n in
common, 1 - 0.05^(1/n) (`bound_95`), is given only when there is none and
the records in common are at least `MIN_SHARED`.

A field the oracle does not cover is not compared: `coverage` counts, per
Palomar field, how many of its values the oracle confirms exactly, in value and roles (`exact`). Writes the
tallies and up to 20 examples of each (field, outcome) to `<out.json>`
and a summary to stdout.
"""
import collections
import glob
import json
import os
import re
import sys
import unicodedata
import xml.etree.ElementTree as ET

ISBD_EDGES = re.compile(r"^[\s\[\]:;,/=.+\-–—\"'«»“”]+|[\s\[\]:;,/=.+\-–—\"'«»“”]+$")


def norm(s):
    s = unicodedata.normalize("NFC", str(s)).casefold()
    s = re.sub(r"\s+", " ", s)
    s = re.sub(r" ?: ", " : ", s)
    s = re.sub(r"\s*--\s*", "--", s)
    return ISBD_EDGES.sub("", s)


def bare(s):
    """`s` normalised, then without anything but letters and digits: two
    values of one bare form have the same words in the same order."""
    return re.sub(r"[\W_]+", "", norm(s))


def shape(s):
    """`s`'s bare form, part by part of a subject heading ("--"): two values
    of one shape differ only by punctuation, and a separator of
    subdivision is no punctuation. "A--B" is no "A B": two terms are not
    one."""
    return "|".join(bare(p) for p in norm(s).split("--"))


def sru_records(path):
    """The recordData children of an SRU response file."""
    root = ET.parse(path).getroot()
    for rd in root.iter("{http://www.loc.gov/zing/srw/}recordData"):
        for child in rd:
            yield child


RDF = "{http://www.w3.org/1999/02/22-rdf-syntax-ns#}"
NS = {
    "dc": "http://purl.org/dc/elements/1.1/",
    "dcterms": "http://purl.org/dc/terms/",
    "bibo": "http://purl.org/ontology/bibo/",
    "gndo": "https://d-nb.info/standards/elementset/gnd#",
    "marcRole": "http://id.loc.gov/vocabulary/relators/",
    "rdau": "http://rdaregistry.info/Elements/u/",
    "isbd": "http://iflastandards.info/ns/isbd/elements/",
    "skos": "http://www.w3.org/2004/02/skos/core#",
    "mods": "http://www.loc.gov/mods/v3",
    "oai_dc": "http://www.openarchives.org/OAI/2.0/oai_dc/",
}


def q(prefix, local):
    return "{%s}%s" % (NS[prefix], local)


def text_of(e):
    return (e.text or "").strip()


def agent_name(e):
    """The name of an agent node: its preferredName, else its label, with
    the DNB's "@" (the first sorting word's mark) taken out."""
    for p in (q("gndo", "preferredName"), q("skos", "prefLabel")):
        n = e.find(".//" + p)
        if n is not None and text_of(n):
            return text_of(n).replace("@", "")
    return text_of(e).replace("@", "") or None


DNB_BY_ID = {}

DNB_ROLE_BY_ID = {}
"""Per record, the (GND id, role) of each creator or contributor the
DNB's RDF names by its GND URI only."""


def dnb_rdf(d):
    """The DNB's RDF of each record (SRU `RDFxml`): key = the IDN of
    `https://d-nb.info/<idn>`."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "RDFxml", "*.xml"))):
        for rdf in sru_records(f):
            for desc in rdf.findall(RDF + "Description"):
                about = desc.get(RDF + "about") or ""
                m = re.match(r"https?://d-nb\.info/(\w+)$", about)
                if not m:
                    continue
                facts = []
                for el in desc:
                    tag = el.tag
                    if tag == q("dc", "title"):
                        # the DNB marks the first sorting word with "@"
                        facts.append(("canon/title", None, [text_of(el), text_of(el).replace("@", "")]))
                    elif tag == q("dcterms", "creator") or tag == q("dcterms", "contributor"):
                        # the DNB writes a creator (its 100) and a contributor
                        # (its 700) apart
                        n = agent_name(el)
                        role = "creator" if tag == q("dcterms", "creator") else "contributor"
                        if n:
                            facts.append(("canon/agent", role, n))
                        elif el.get(RDF + "resource"):
                            DNB_ROLE_BY_ID.setdefault(m.group(1), set()).add(
                                (el.get(RDF + "resource").rsplit("/", 1)[1].lower(), role))
                    elif tag.startswith("{%s}" % NS["marcRole"]):
                        code = tag.split("}")[1]
                        n = agent_name(el)
                        if n:
                            facts.append(("canon/agent", None, n))
                            facts.append(("canon/relator", norm(n), code))
                        elif el.get(RDF + "resource"):
                            # an agent named by its GND URI only: no name
                            # to compare, its id is checked apart
                            DNB_BY_ID.setdefault(m.group(1), set()).add(
                                (el.get(RDF + "resource").rsplit("/", 1)[1].lower(), code))
                    elif tag == q("dc", "publisher"):
                        facts.append(("canon/agent", "publisher", text_of(el)))
                    elif tag == q("dcterms", "issued"):
                        facts.append(("canon/date", "publication", text_of(el)))
                    elif tag in (q("bibo", "isbn13"), q("bibo", "isbn10"), q("bibo", "issn"), q("dc", "identifier")):
                        facts.append(("canon/identifier", None, text_of(el)))
                    elif tag == q("dcterms", "subject"):
                        n = agent_name(el)
                        if n:
                            facts.append(("canon/subject", None, n))
                out.setdefault(m.group(1), []).extend((f, r, v) for f, r, v in facts if v)
    return out


def dnb_mods(d):
    """The DNB's MODS of each record: key = its recordIdentifier."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "mods-xml", "*.xml"))):
        for mods in sru_records(f):
            rid = mods.find(".//" + q("mods", "recordIdentifier"))
            if rid is None:
                continue
            facts = []
            for ti in mods.findall(q("mods", "titleInfo")):
                if ti.get("type"):
                    continue
                parts = [text_of(x) for x in (ti.find(q("mods", "nonSort")), ti.find(q("mods", "title"))) if x is not None]
                if parts:
                    facts.append(("canon/title", None, " ".join(p for p in parts if p)))
            for nm in mods.findall(q("mods", "name")):
                fam = nm.find(q("mods", "namePart") + "[@type='family']")
                giv = nm.find(q("mods", "namePart") + "[@type='given']")
                if fam is not None:
                    n = text_of(fam) + (", " + text_of(giv) if giv is not None else "")
                else:
                    parts = [text_of(p) for p in nm.findall(q("mods", "namePart"))]
                    n = ", ".join(p for p in parts if p) or None
                if not n:
                    dfm = nm.find(q("mods", "displayForm"))
                    n = text_of(dfm) if dfm is not None else None
                if n:
                    facts.append(("canon/agent", None, n))
                    for rt in nm.findall(".//" + q("mods", "roleTerm")):
                        if rt.get("type") == "code":
                            facts.append(("canon/relator", norm(n), text_of(rt)))
            out[text_of(rid)] = facts
    return out


def dnb_dc(d):
    """The DNB's oai_dc of each record: key = the IDN of its d-nb.info
    identifier."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "oai_dc", "*.xml"))):
        for dc in sru_records(f):
            key, facts = None, []
            for el in dc:
                local = el.tag.split("}")[1]
                v = text_of(el)
                if not v:
                    continue
                if local == "identifier":
                    # the record's IDN, typed dnb:IDN, or its d-nb.info IRI
                    m = re.match(r"https?://d-nb\.info/(\w+)$", v)
                    if m or el.get(XSI + "type") == "dnb:IDN":
                        key = m.group(1) if m else v.strip()
                        continue
                    # an identifier the DNB writes as the address that
                    # resolves it (d-nb.info/<IDN>, nbn-resolving.de/<URN>,
                    # doi.org/<DOI>) is that identifier too
                    m = re.match(r"^(?:https?://)?(?:d-nb\.info/(\w+)(?:/\d+)?|nbn-resolving\.(?:de|org)/(urn:\S+)|(?:dx\.)?doi\.org/(10\.\S+))$", v.strip())
                    plain = re.sub(r"^\w+:\s*", "", v)
                    facts.append(("canon/identifier", None, [plain] + ([next(g for g in m.groups() if g)] if m else [])))
                elif local == "title":
                    # ISBD: the title proper ends at the other title
                    # information (" : ") or the statement of responsibility
                    # (" / ")
                    facts.append(("canon/title", None, [v, re.split(r"\s+/\s+", v)[0], re.split(r"\s+[:/]\s+", v)[0]]))
                elif local in ("creator", "contributor"):
                    # "Rekel, Gerhard J. [Verfasser]": the name, its role in
                    # brackets, the bracket sometimes unclosed
                    # ("Braconi, Chiara [Sonstige")
                    facts.append(("canon/agent", None, [re.sub(r"\s*\[[^\]]*\]?\s*$", "", v), v]))
                elif local == "publisher":
                    # "München : Gloriella Music": its place, then its name
                    facts.append(("canon/agent", "publisher", [v, re.split(r"\s+:\s+", v)[-1]]))
                elif local == "date":
                    # dc:date states no event (DCMI: "associated with an
                    # event in the lifecycle of the resource")
                    facts.append(("canon/date", UNSTATED, v))
                elif local == "subject":
                    facts.append(("canon/subject", None, v))
            if key:
                out[key] = facts
    return out


def creators_only(facts):
    """The DNB's MODS writes the title and the main entry (1XX) with its
    relators, and no added entry or publisher: only those of Palomar's
    facts are in its scope."""
    creators = {norm(v) for f, r, v in facts if f == "canon/agent" and r == "creator"}
    return [(f, r, v) for f, r, v in facts
            if f == "canon/title"
            or (f == "canon/agent" and r == "creator")
            or (f == "canon/relator" and norm(r or "") in creators)]


def strip_tags(s):
    return re.sub(r"<[^>]+>", "", s)


def hal_names(doc):
    """Each author as HAL's oai_dc writes it, "Last, First" or
    "Last, First, M." with the middle names of the full name."""
    out = []
    for full, last, first in zip(doc.get("authFullName_s", []), doc.get("authLastName_s", []),
                                 doc.get("authFirstName_s", [])):
        middle = full
        for part in (first, last):
            middle = middle.replace(part, "", 1)
        middle = " ".join(middle.split())
        forms = ["%s, %s" % (last, first)]
        if middle:
            forms.insert(0, "%s, %s, %s" % (last, first, middle))
        out.append(forms)
    return out


HAL_IDS = {"doiId_s": "DOI", "arxivId_s": "arXiv", "pubmedId_s": "PUBMED", "prodinraId_s": "PRODINRA",
           "nntId_s": "NNT", "isbn_s": "ISBN", "irdId_s": "IRD", "wosId_s": "WOS", "bibcodeId_s": "BibCode",
           "pubmedcentralId_s": "PMC", "oataoId_s": "OATAO", "cernId_s": "CERN", "inspireId_s": "INSPIRE",
           "sciencespoId_s": "SCIENCESPO", "ensamId_s": "SAM", "okinaId_s": "OKINA", "swhidId_s": "SWHID"}


def as_list(x):
    return [] if x is None else (x if isinstance(x, list) else [x])


def hal_json(d):
    """HAL's own structured record of each deposit (search API): key = its
    halId."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "*.json"))):
        for doc in json.load(open(f, encoding="utf-8"))["response"]["docs"]:
            facts = []
            for t in as_list(doc.get("title_s")):
                subs = as_list(doc.get("subTitle_s"))
                facts.append(("canon/title", None, [t] + ["%s : %s" % (t, s) for s in subs]))
            for forms in hal_names(doc):
                facts.append(("canon/agent", "creator", forms))
            for v in as_list(doc.get("contributorFullName_s")):
                pass  # the depositor: not in oai_dc
            for lab in as_list(doc.get("labStructName_s")):
                facts.append(("canon/agent", "contributor", lab))
            for k in ("journalPublisher_s", "publisher_s"):
                for v in as_list(doc.get(k)):
                    facts.append(("canon/agent", "publisher", v))
            facts.append(("canon/agent", "publisher", "CCSD"))
            for k in ("producedDate_s", "publicationDate_s", "defenseDate_s", "conferenceStartDate_s"):
                for v in as_list(doc.get(k)):
                    # HAL names the event of a publication date only
                    facts.append(("canon/date", "publication" if k == "publicationDate_s" else UNSTATED, [v, v[:4]]))
            hid = doc["halId_s"]
            facts.append(("canon/identifier", None, hid))
            uri = re.sub(r"v\d+$", "", doc.get("uri_s") or "")
            facts.append(("canon/identifier", None, [uri, "https://hal.science/" + hid, doc.get("uri_s")]))
            for v in as_list(doc.get("fileMain_s")):
                facts.append(("canon/identifier", None, [v, v.replace("/" + hid + "/", "/%s/" % doc.get("halId_s") + "")]))
            for v in as_list(doc.get("files_s")):
                facts.append(("canon/identifier", None, v))
            for k, label in HAL_IDS.items():
                for v in as_list(doc.get(k)):
                    facts.append(("canon/identifier", None, ["%s: %s" % (label, v), v]))
            for v in as_list(doc.get("abstract_s")):
                facts.append(("canon/note", None, v))
            for v in as_list(doc.get("comment_s")):
                facts.append(("canon/note", None, v))
            for v in as_list(doc.get("description_s")):
                facts.append(("canon/note", None, v))
            for v in as_list(doc.get("keyword_s")):
                facts.append(("canon/subject", "term", v))
            for v in as_list(doc.get("en_domainAllCodeLabel_fs")):
                code, _, label = v.partition("_FacetSep_")
                facts.append(("canon/subject", "term", "[%s]%s" % (code.upper(), label)))
            # language_s is the deposit's language, which oai_dc writes in
            # dc:language and Palomar keeps native; canon/lang is the
            # language of a value, which HAL keys as <lang>_title_s etc.
            langs = {k.split("_")[0] for k in doc if re.match(r"^[a-z]{2}_(title|abstract|keyword|subTitle)_s$", k)}
            for v in sorted(langs):
                facts.append(("canon/lang", None, v))
            for k in ("publisherLink_s", "linkExtUrl_s"):
                for v in as_list(doc.get(k)):
                    facts.append(("canon/relation", None, v))
            for v in as_list(doc.get("doiId_s")):
                facts.append(("canon/relation", None, "info:eu-repo/semantics/altidentifier/doi/" + v))
            for k in ("journalTitle_s", "bookTitle_s", "conferenceTitle_s"):
                for v in as_list(doc.get(k)):
                    facts.append(("canon/relation", None, v))
            for v in as_list(doc.get("journalIssn_s")):
                facts.append(("canon/relation", None, "ISSN: " + v))
            for v in as_list(doc.get("journalEissn_s")):
                facts.append(("canon/relation", None, "EISSN: " + v))
            for v in as_list(doc.get("citationRef_s")):
                facts.append(("canon/relation", None, strip_tags(v)))
            facts.append(("canon/relation", None, [uri, "https://hal.science/" + hid, doc.get("uri_s")]))
            out[hid] = facts
    return out


DC = "{http://purl.org/dc/elements/1.1/}"
DC_FIELDS = {"title": "canon/title", "creator": "canon/agent", "contributor": "canon/agent",
             "publisher": "canon/agent", "date": "canon/date", "identifier": "canon/identifier",
             "description": "canon/note", "subject": "canon/subject", "source": "canon/relation",
             "relation": "canon/relation", "language": "canon/lang", "rights": "canon/rights"}


def oai_dc_source(corpus, key=r"([a-z][a-z0-9_]*-\d{8})"):
    """An independent reading of the source records themselves: for each
    OAI record, the text of each DC element, under the field the element
    names, keyed by the part of its OAI identifier `key` matches (a HAL
    id; the DNB's IDN). Used to sort a disagreement, never to agree."""
    out = {}
    for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
        root = ET.parse(f).getroot()
        for rec in root.iter("{http://www.openarchives.org/OAI/2.0/}record"):
            hid = rec.find(".//{http://www.openarchives.org/OAI/2.0/}identifier")
            m = re.search(key, hid.text if hid is not None else "")
            if not m:
                continue
            by = collections.defaultdict(list)
            for el in rec.iter():
                if el.tag.startswith(DC) and el.text and el.text.strip():
                    fld = DC_FIELDS.get(el.tag[len(DC):])
                    if fld:
                        by[fld].append(norm(el.text))
                    if el.tag[len(DC):] in ("creator", "contributor", "publisher"):
                        # the role the element itself says (`Explainer.role`)
                        by["role:canon/agent:" + norm(el.text)].append(el.tag[len(DC):])
                    lang = el.get("{http://www.w3.org/XML/1998/namespace}lang")
                    if lang:
                        by["canon/lang"].append(norm(lang))
            out[m.group(1)] = by
    return out


MARC = "{http://www.loc.gov/MARC21/slim}"
XSI = "{http://www.w3.org/2001/XMLSchema-instance}"


def dnb_marc_source(d):
    """The DNB's MARC of each record (fetched with the oracle): for each
    agent field (1XX, 7XX, 264 $b), its name under canon/agent and, under
    "gnd", the GND ids of its $0, keyed by the name."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "MARC21-xml", "*.xml"))):
        for rec in ET.parse(f).getroot().iter(MARC + "record"):
            c1 = rec.find(MARC + "controlfield[@tag='001']")
            if c1 is None:
                continue
            by = collections.defaultdict(list)
            for df in rec.findall(MARC + "datafield"):
                tag = df.get("tag")
                subs = [(sf.get("code"), (sf.text or "")) for sf in df.findall(MARC + "subfield")]
                if tag in ("100", "110", "111", "700", "710", "711", "720"):
                    for c, v in subs:
                        if c == "a":
                            if tag in ("110", "710"):
                                # a body with its subordinate units, ". " (ADR 0101)
                                v = ". ".join([v] + [x for cb, x in subs if cb == "b"])
                            elif tag in ("100", "700"):
                                # a person's name with its numeration ($b) and
                                # titles ($c): its entry element alone is not
                                # the name (MARC 21 X00)
                                v = " ".join(x for cb, x in subs if cb in "abc")
                            elif tag in ("111", "711"):
                                # a meeting's name, a meeting's under a
                                # jurisdiction ($q) and its units ($e)
                                v = " ".join(x for cb, x in subs if cb in "aqe")
                            # the non-sorting marks (NSB/NSE) are no text
                            n = norm(re.sub("[\u0098\u009c]", "", v))
                            by["canon/agent"].append(n)
                            # the role the field states: an added entry a
                            # contributor's, a main entry by its function
                            # (`main_entry_role`)
                            fterm = "j" if tag in ("111", "711") else "e"
                            fns = [x.strip() for cx, x in subs if cx == "4" and x.strip()] + \
                                [RELATOR_TERMS.get(t, "?") for cx, x in subs if cx == fterm
                                 for t in [re.sub(r"[\s.,;:]+$", "", x.strip().lower())] if t]
                            by["role:canon/agent:" + n].append(main_entry_role(fns) if tag[0] == "1" else "contributor")
                            by["canon/relator"] += ["%s|%s" % (n, v4.strip()) for c4, v4 in subs if c4 == "4"]
                            # a relator term of the Library of Congress's list
                            # (loc_relators.json, its labels), as for the LoC:
                            # "$4 oth $e Interviewer" names an interviewer; a
                            # meeting's term is its $j ($e a subordinate unit)
                            term = "j" if tag in ("111", "711") else "e"
                            by["canon/relator"] += ["%s|%s" % (n, RELATOR_TERMS[t]) for ce, e in subs if ce == term
                                                    for t in [re.sub(r"[\s.,;:]+$", "", e.strip().lower())] if t in RELATOR_TERMS]
                            for c0, v0 in subs:
                                mm = re.match(r"\(DE-588\)(\S+)", v0) if c0 == "0" else None
                                if mm:
                                    by["gnd:" + n].append(mm.group(1).lower())
                elif tag == "264":
                    by["canon/agent"] += [norm(v) for c, v in subs if c == "b"]
                if tag in ("260", "264"):
                    by["canon/date"] += [norm(v) for c, v in subs if c == "c"]
                if tag == "264":
                    # the event the 264 dates, by its second indicator, as
                    # MARC 21 defines it (4, a copyright date, no event)
                    ev = EVENT_OF_264.get(df.get("ind2"), "publication" if df.get("ind2") == "1" else None)
                    if ev:
                        for c, v in subs:
                            if c == "c":
                                by["role:canon/date:" + norm(v)].append(ev)
                if tag in ("010", "015", "016", "017", "020", "022", "024", "025", "027", "028", "030", "032", "035", "037"):
                    by["canon/identifier"] += [norm(v) for c, v in subs if c == "a"]
                if tag == "016":
                    by["canon/identifier"] += [norm("(%s)%s" % (dict(subs).get("2", ""), v)) for c, v in subs if c == "a"]
                if tag == "245":
                    # a part's title is the title proper and the part's
                    # number and name ($n, $p), MARC 21 245
                    tp = [v for c, v in subs if c == "a" or (c in "np" and any(cc in "np" for cc, _ in subs))]
                    by["canon/title"] += [norm(re.sub("[\u0098\u009c]", "", " ".join(tp)))] if any(c in "np" for c, _ in subs) \
                        else [norm(re.sub("[\u0098\u009c]", "", v)) for c, v in subs if c == "a"]
                    by["part-title"] += [norm(v) for c, v in subs if c == "p"]
            out[c1.text.strip()] = by
    return out


class Explainer:
    """Sorts a disagreement by an independent reading of the source, for
    the fields that reading covers (all, when `fields` is None)."""

    def __init__(self, by, fields=None):
        self.by = by
        self.fields = fields

    def agent_roles(self, k, v):
        """The roles the source's fields state of the agent named `v`
        (`role:canon/agent:`), or None when this reading states none."""
        rs = self.by.get(k, {}).get("role:canon/agent:" + v)
        return set(rs) if rs else None

    def roles_by_id(self, k, v):
        """The roles the oracle states of the agent named `v`, by the GND
        ids the source gives that name, where the oracle names it by id
        only."""
        ids = set(self.by.get(k, {}).get("gnd:" + v, ()))
        return {r for g, r in DNB_ROLE_BY_ID.get(k, ()) if g in ids}

    def palomar(self, k, f, v):
        src = self.by.get(k, {})
        if f in ("canon/agent", "canon/relator") and k in DNB_BY_ID:
            name, _, code = v.partition("|")
            ids = set(src.get("gnd:" + name, ()))
            named = DNB_BY_ID[k] if f == "canon/relator" else {(g, None) for g, _ in DNB_BY_ID[k]}
            if {(g, code or None) for g in ids} & named:
                return "named-by-id-in-oracle"
        if v in src.get(f, ()):
            return "as-in-source"
        if bare(v) and bare(v) in {bare(x) for x in src.get(f, ())}:
            return "as-in-source-but-punctuation"
        return None

    def role(self, k, f, v, prs):
        """True when the source itself codes value `v` in each of the roles
        Palomar gives it (`prs`): a date a MARC 264 of second indicator 0
        dates a production, whatever the institution's conversion makes of
        it. The source is read by the standard, not by Palomar."""
        coded = set(self.by.get(k, {}).get("role:%s:%s" % (f, v), ()))
        return bool(prs) and prs <= coded

    def oracle(self, k, f, ns):
        if self.fields is not None and f not in self.fields:
            return "oracle-only"
        by = self.by.get(k, {})
        src = by.get(f, ())
        if any(v in src for v in ns):
            return "missed"
        if f == "canon/title" and any(v in by.get("part-title", ()) for v in ns):
            return "part-title-in-source"
        if any(v in sv for v in ns for sv in src):
            return "packed-in-source"
        if any(v.startswith(sv + ",") or v.startswith(sv + " ") for v in ns for sv in src):
            return "composed-in-oracle"
        return "not-in-source"


MODS = "{http://www.loc.gov/mods/v3}"
CTRL = re.compile("[\u0080-\u009f]")


LOC_RELATORS = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "loc_relators.json"), encoding="utf-8"))

AACR2_TERMS = {"ed": "edt", "eds": "edt", "joint ed": "edt", "comp": "com", "comps": "com", "joint comp": "com",
               "tr": "trl", "trans": "trl", "joint tr": "trl", "ill": "ill", "illus": "ill", "joint ill": "ill",
               "arr": "arr", "joint author": "aut", "author-compiler": "aut"}
"""The designations of function AACR2 abbreviates in a heading (21.0D,
and the "joint" forms of AACR1), as the relator terms they abbreviate."""

RELATOR_TERMS = {**AACR2_TERMS, **LOC_RELATORS}
"""A relator term, lowercased and without its closing punctuation, ->
its code: a label of the Library of Congress's list, or an abbreviation of
AACR2."""

NON_CREATOR_CODES = {"edt", "edc", "trl", "ill", "arr", "ctb", "pbl", "prt", "dst", "aui", "aft", "ann",
                     "wpr", "trc", "own", "fmo", "dnr", "pat", "red", "isb"}
"""Functions that do not create the resource (RDA's contributors and the
LoC list's agents of a manifestation or an item): an editor, a translator,
an illustrator, an arranger, a publisher, a printer, a writer of a preface."""


def main_entry_role(functions):
    """The role a main entry (MARC 1XX, MODS `usage="primary"`) states, by
    the functions its field states (codes; "?" a term the oracle does not
    know): a creator when it states none, or one not in
    `NON_CREATOR_CODES`; a contributor when every one is; otherwise, an
    unknown term among contributors' functions, none (`UNSTATED`). The main
    entry of an editor does not say the editor created the resource."""
    fs = set(functions)
    if not fs or fs - NON_CREATOR_CODES - {"?"}:
        return "creator"
    return UNSTATED if "?" in fs else "contributor"


def edge(v):
    """`v` without the ISBD punctuation at its edges."""
    return ISBD_EDGES.sub("", v.strip())


# MARC 21 6XX second indicator -> the vocabulary's code (Subject Heading
# and Term Source Codes: 5 is "cash", Canadian subject headings)
MARC_SCHEMES = {"0": "lcsh", "1": "lcshac", "2": "mesh", "3": "nal", "5": "cash", "6": "rvm"}


MODS_SUBJECT_KINDS = {"topic": "topic", "geographic": "place", "hierarchicalGeographic": "place",
                      "cartographics": "place", "temporal": "period", "genre": "genre", "titleInfo": "work"}
MODS_NAME_KINDS = {"personal": "person", "family": "family", "corporate": "corporate", "conference": "meeting"}
MARC_SUBJECT_KINDS = {"610": "corporate", "611": "meeting", "630": "work", "647": "event", "648": "period",
                      "650": "topic", "651": "place", "655": "genre"}


def mods_subject_kind(sj):
    """The kind of a MODS subject, as its first element says it (MODS 3.7:
    `topic`, `geographic`, `temporal`, `genre`, `titleInfo`, a `name` by its
    `@type`; a name followed by a title names a work), or None when it says
    none (an untyped name, an occupation)."""
    chs = [ch for ch in sj if isinstance(ch.tag, str)]
    if not chs:
        return None
    local = chs[0].tag.split("}")[1]
    if local == "name":
        if any(ch.tag == MODS + "titleInfo" for ch in chs[1:]):
            return "work"
        return MODS_NAME_KINDS.get(chs[0].get("type"))
    return MODS_SUBJECT_KINDS.get(local)


def marc_subject_kind(tag, ind1, subs):
    """The kind of a MARC 21 subject heading, as its tag says it: a 600 a
    person's, or a family's of first indicator 3; a 600, 610 or 611 with a
    title (`$t`) a work's; 653 says none."""
    if tag in ("600", "610", "611") and any(c == "t" for c, v in subs if v.strip()):
        return "work"
    if tag == "600":
        return "family" if ind1 == "3" else "person"
    return MARC_SUBJECT_KINDS.get(tag)


def marc_facts(rec):
    """`(key, facts)` of a MARCXML record, read by the MARC 21 field
    definitions: 245 $a title (and its $b, $n, $p as parts), 130/240
    uniform title, 1XX/7XX names with their $4/$e, 260/264 $b publisher
    and $c date, 010/020/022/024/035/016 $a identifiers, 5XX $a notes,
    6XX headings (subfields joined by "--"), 856 $u."""
    c1 = rec.find(MARC + "controlfield[@tag='001']")
    key = c1.text.strip() if c1 is not None else None
    facts = []
    # Leader/06 types an unpublished resource (manuscript music,
    # cartographic or language material, mixed materials): its 260 records
    # its production, and $c the date of its creation (MARC 21 260)
    ldr = rec.find(MARC + "leader")
    unpublished = ldr is not None and ldr.text and len(ldr.text) > 6 and ldr.text[6] in "dfpt"
    c8 = rec.find(MARC + "controlfield[@tag='008']")
    if c8 is not None and c8.text and len(c8.text) >= 15:
        # their nature is coded in 008/06 (a single date, a range, a
        # reprint's…), not read here: no event is assumed
        facts += [("canon/date", UNSTATED, d) for d in (c8.text[7:11], c8.text[11:15]) if d.strip() and d.strip() != "9999"]
    for df in rec.findall(MARC + "datafield"):
        tag = df.get("tag")
        subs = [(sf.get("code"), CTRL.sub("", sf.text or "")) for sf in df.findall(MARC + "subfield")]
        a = [v for c, v in subs if c == "a"]
        if tag == "245":
            # the title proper, and the number and name of its part ($n,
            # $p): a part's title is all of them (MARC 21 245); $b, the
            # remainder of the title, is a part of the title apart
            if any(c in "np" for c, v in subs if v.strip()):
                facts.append(("canon/title", None, " ".join(v for c, v in subs if c in "anp")))
            else:
                facts += [("canon/title", None, v) for v in a]
            facts += [("part", None, v) for c, v in subs if c in "bnp"]
        elif tag in ("130", "240"):
            # a uniform title is its whole access point, in the field's
            # order ($a $k $l: "Poems. Selections. English")
            facts.append(("canon/uniform-title", None, " ".join(v.strip() for c, v in subs if not c.isdigit() and v.strip())))
        elif tag in ("100", "110", "111", "700", "710", "711", "720"):
            # a main entry is a creator unless its function says otherwise
            # (`main_entry_role`): its $4 codes and its terms ($e, a
            # meeting's $j), a term the oracle does not know a function
            # all the same
            fterm = "j" if tag in ("111", "711") else "e"
            functions = [c4.strip().rsplit("/", 1)[-1] for c, c4 in subs if c == "4" and c4.strip()] + \
                [RELATOR_TERMS.get(t, "?") for c, e in subs if c == fterm
                 for t in [re.sub(r"[\s.,;:]+$", "", e.strip().lower())] if t]
            role = main_entry_role(functions) if tag[0] == "1" else "contributor"
            for v in a:
                if tag in ("110", "710"):
                    # a body with its subordinate units ($b), in order
                    forms = [" ".join([v] + [x for c, x in subs if c == "b"])]
                elif tag in ("111", "711"):
                    # a meeting: its name, the name of a meeting entered
                    # under a jurisdiction ($q) and its subordinate units
                    # ($e), in order; its number, date and place ($n $d $c)
                    # are no part of its name, and a heading may give them
                    # (MARC 21 X11)
                    forms = [" ".join(x for c, x in subs if c in "aqe"), " ".join(x for c, x in subs if c in "aqendc")]
                else:
                    # a name with its numeration ($b), titles ($c) and fuller
                    # form ($q), in order, with its dates ($d) or without:
                    # the dates are no part of the name (ADR 0147); its
                    # entry element alone is not the name
                    forms = [" ".join(x for c, x in subs if c in "abcqd"), " ".join(x for c, x in subs if c in "abcq")]
                facts.append(("canon/agent", role, forms))
                # $4 a code or its id.loc.gov IRI; $e a term of the Library
                # of Congress's relator list (loc_relators.json, its labels);
                # a relator is its agent's, under any form of the agent's name
                facts += [("canon/relator", forms, c4.strip().rsplit("/", 1)[-1]) for c, c4 in subs if c == "4"]
                # a meeting's relator term is its $j ($e is a subordinate unit)
                term = "j" if tag in ("111", "711") else "e"
                facts += [("canon/relator", forms, RELATOR_TERMS[t]) for c, e in subs if c == term
                          for t in [re.sub(r"[\s.,;:]+$", "", e.strip().lower())] if t in RELATOR_TERMS]
                # $0 the authority record of the name, $1 the agent itself;
                # a name/title entry's identify the work
                if not any(c == "t" for c, _ in subs):
                    facts += [("canon/agent-authority", forms, x.strip()) for c, x in subs if c == "0" and x.strip()]
                    facts += [("canon/agent-id", forms, x.strip()) for c, x in subs if c == "1" and x.strip()]
        elif tag in ("260", "264"):
            if tag == "264" and df.get("ind2") == "4":
                continue  # a copyright notice: no date of the resource (ADR 0086)
            # the event the field states: a 260 is the imprint, a
            # publication; a 264 says it by its second indicator, 1 a
            # publication, 0, 2 and 3 a production, a distribution and a
            # manufacture (ADR 0120); a 264 of another or no indicator
            # states no event, and its name no role
            ev = ("production" if unpublished else "publication") if tag == "260" else \
                EVENT_OF_264.get(df.get("ind2"), "publication" if df.get("ind2") == "1" else UNSTATED)
            facts += [("canon/agent", AGENT_OF_EVENT.get(ev, UNSTATED), v) for c, v in subs if c == "b"]
            facts += [("canon/date", "creation" if (tag == "260" and unpublished) else ev, v) for c, v in subs if c == "c"]
        elif tag in ("010", "015", "016", "017", "020", "022", "024", "025", "027", "028", "030", "032", "035", "037"):
            facts += [("canon/identifier", None, v) for v in a]
            if tag == "028":
                facts += [("canon/identifier", None, " ".join(v for c, v in subs if c in "ab"))]
        elif tag == "336":
            facts += [("canon/subject", None, v) for v in a]
        elif tag.startswith("5"):
            facts += [("canon/note", None, v) for v in a]
        elif tag.startswith("6"):
            # a heading: its name or term subfields joined by ", ", its
            # subdivisions ($v $x $y $z) by "--"
            head = [edge(v) for c, v in subs if c in "abcdgqtnp"]
            subd = [edge(v) for c, v in subs if c in "vxyz"]
            parts = [v for c, v in subs if c in "abcdgvxyztnp"]
            if parts:
                h = ", ".join(head)
                # the whole heading: its head alone, or one of its parts, is
                # another subject; of the kind its tag says (C3)
                facts.append(("canon/subject", marc_subject_kind(tag, df.get("ind1"), subs),
                              ["--".join([h] + subd), "--".join([" ".join(head)] + subd),
                               "--".join(edge(p) for p in parts)]))
                # its vocabulary: the second indicator, or $2 when it is 7
                ind2 = df.get("ind2")
                code = dict(subs).get("2") if ind2 == "7" else MARC_SCHEMES.get(ind2)
                if code:
                    # or the label the LoC stylesheet gives a 655's vocabulary
                    facts.append(("canon/subject-scheme", " ".join(head + subd),
                                  [code.strip()] + [l for l, c in SCHEME_LABELS.items() if c == code.strip() and tag == "655"]))
        elif tag == "856":
            facts += [("canon/digital-object", None, v) for c, v in subs if c == "u"]
    return key, facts


# the LoC stylesheet names two vocabularies of a 655 by their label
SCHEME_LABELS = {"Library of Congress Subject Headings": "lcsh", "Medical Subject Headings": "mesh"}


def mods_name_forms(nm):
    """The forms of a MODS `name`, by the MODS definitions: its parts
    other than its dates in document order, a term of address
    (`termsOfAddress`) among them, joined by ", " or " " (a personal name)
    or ". " or " " (a body's units); a family name before a given name too.
    Its first part alone is not the name."""
    ps = [(e.get("type"), e.text.strip()) for e in nm.findall(MODS + "namePart") if e.text and e.text.strip()]
    parts = [v for ty, v in ps if ty != "date"]
    if not parts:
        return []
    personal = nm.get("type") == "personal"
    forms = [", ".join(parts), " ".join(parts)] if personal else [". ".join(parts), " ".join(parts)]
    fam = [v for ty, v in ps if ty == "family"]
    giv = [v for ty, v in ps if ty == "given"]
    if fam and giv:
        rest = [v for ty, v in ps if ty not in ("date", "family", "given")]
        forms.append(", ".join([" ".join(fam), " ".join(giv)] + rest))
    return forms


def mods_facts(m):
    """`(key, facts)` of a MODS record, read by the MODS element
    definitions."""
    rid = m.find(MODS + "recordInfo/" + MODS + "recordIdentifier")
    key = rid.text.strip() if rid is not None and rid.text else None
    facts = []
    for ti in m.findall(MODS + "titleInfo"):
        t = ti.find(MODS + "title")
        ns = ti.find(MODS + "nonSort")
        if t is None or not t.text:
            continue
        full = ((ns.text or "") + t.text) if ns is not None else t.text
        typ = ti.get("type")
        fld = "canon/uniform-title" if typ == "uniform" else ("alt-title" if typ else "canon/title")
        facts.append((fld, None, [full, t.text, (ns.text or "").strip() + " " + t.text if ns is not None else t.text]))
        for part in ("subTitle", "partNumber", "partName"):
            facts += [("part", None, e.text) for e in ti.findall(MODS + part) if e.text]
    for nm in m.findall(MODS + "name"):
        forms = mods_name_forms(nm)
        if not forms:
            continue
        n = forms[0]
        allp = [e.text for e in nm.findall(MODS + "namePart") if e.text]
        facts.append(("canon/agent", None, [", ".join(allp), " ".join(allp)]))
        # `usage="primary"` says the main entry, a creator. Its absence says
        # no role: the LoC's MODS gives it to a personal name only (none of
        # 1 531 corporate and 33 conference names of its MODS of the LoC
        # corpus has it), and the LoC's own Dublin Core of the same records
        # writes every name, main or added, a dc:creator. Any role agrees
        # with a name of no stated role (`UNSTATED`)
        # A main entry of a stated function is a creator only if that
        # function is an author's (`main_entry_role`)
        terms = [rt for rt in nm.findall(".//" + MODS + "roleTerm") if (rt.text or "").strip()]
        functions = [rt.text.strip() if rt.get("type") == "code" else
                     RELATOR_TERMS.get(re.sub(r"[\s.,;:]+$", "", rt.text.strip().lower()), "?") for rt in terms]
        role = main_entry_role(functions) if nm.get("usage") == "primary" else UNSTATED
        facts.append(("canon/agent", role, forms))
        # a code, or a term of the Library of Congress's relator list
        # (loc_relators.json, its labels), as a MARC $e: a relator is its
        # agent's, under any form of the agent's name
        for rt in nm.findall(".//" + MODS + "roleTerm"):
            t = re.sub(r"[\s.,;:]+$", "", (rt.text or "").strip().lower())
            if rt.text and rt.get("type") == "code":
                facts.append(("canon/relator", forms, rt.text.strip()))
            elif t in RELATOR_TERMS:
                facts.append(("canon/relator", forms, RELATOR_TERMS[t]))
        # the name's authority record (@valueURI), the agent's ids
        forms = forms + [", ".join(allp), " ".join(allp)]
        if (nm.get("valueURI") or "").strip():
            facts.append(("canon/agent-authority", forms, nm.get("valueURI").strip()))
        facts += [("canon/agent-id", forms, e.text.strip()) for e in nm.findall(MODS + "nameIdentifier") if e.text and e.text.strip()]
    # the author of a work the resource contains (a MARC 700 or 710 of
    # second indicator 2 with a $t), which the LoC writes as the name of a
    # constituent `relatedItem`: a contributor of the resource (ADR 0086)
    for ri in m.findall(MODS + "relatedItem"):
        if ri.get("type") != "constituent":
            continue
        for nm in ri.findall(MODS + "name"):
            forms = mods_name_forms(nm)
            if forms:
                facts.append(("canon/agent", "contributor", forms))
    for oi in m.findall(MODS + "originInfo"):
        # the `publisher` of an originInfo is the agent of its event: a
        # publication's when it names none (MODS 3.5 `eventType`), else
        # the event's (a printer of a manufacture), or of no role the
        # oracle reads (a digitization's)
        ev = oi.get("eventType")
        prole = "publisher" if ev in (None, "publication") else AGENT_OF_EVENT.get(ev, UNSTATED)
        facts += [("canon/agent", prole, e.text) for e in oi.findall(MODS + "publisher") if e.text]
        # MODS 3.8 writes a 260 or 264 $b as an `agent` of the originInfo
        # (LoC 11801860: `<agent><namePart>Northwest Wisconsin History
        # Center</namePart></agent>`), a publisher unless its role, or the
        # event (`eventType` production, distribution, manufacture), says otherwise
        for ag in (oi.findall(MODS + "agent") if oi.get("eventType") in (None, "publication") else []):
            terms = [t.text.strip().lower() for t in ag.findall(".//" + MODS + "roleTerm") if t.text]
            names = [e.text for e in ag.findall(MODS + "namePart") if e.text]
            if names and (not terms or "publisher" in terms):
                facts.append(("canon/agent", "publisher", " ".join(names)))
        # the date of issue is of the originInfo's event, a publication's
        # when it names none; a `dateOther` of an event (`eventType`) is
        # that event's (ADR 0120); a `dateCreated` the creation's; a
        # `dateOther` of no event says none. MODS's `@encoding` marks a
        # machine form: beside a transcription, it is another form of that
        # date; alone, it is the date, a range (`@point`) one
        ev = oi.get("eventType")
        role = "publication" if ev in (None, "publication") else (ev if ev in EVENT_OF_264.values() else UNSTATED)
        for el, r in (("dateIssued", role), ("dateCreated", "creation")):
            ds = [e for e in oi.findall(MODS + el) if e.text and e.text.strip()]
            plain = [e.text.strip() for e in ds if not e.get("encoding")]
            enc = [e for e in ds if e.get("encoding")]
            if plain:
                facts += [("canon/date", r, [p] + [e.text.strip() for e in enc]) for p in plain]
            else:
                pt = {e.get("point"): e.text.strip() for e in enc if e.get("point")}
                if "start" in pt:
                    end = pt.get("end", "9999")
                    facts.append(("canon/date", r, [pt["start"] + "-" + ("" if end in ("9999", "uuuu") else end), pt["start"]]))
                facts += [("canon/date", r, e.text.strip()) for e in enc
                          if not e.get("point") and e.text.strip() not in ("9999", "uuuu")]
        facts += [("canon/date", ev if ev in EVENT_OF_264.values() else UNSTATED, e.text)
                  for e in oi.findall(MODS + "dateOther") if e.text]
    for g in m.findall(MODS + "genre"):
        if g.text:
            facts.append(("canon/subject", None, g.text))
            if g.get("authority"):
                a = g.get("authority")
                facts.append(("canon/subject-scheme", g.text, [SCHEME_LABELS.get(a, a), a]))
    # an identifier the record says is invalid (`@invalid`) is not the
    # resource's
    for e in m.findall(MODS + "identifier"):
        if e.text and (e.get("invalid") or "").strip().lower() != "yes":
            facts.append(("canon/identifier", None, e.text))
    for t in ("note", "abstract", "tableOfContents"):
        facts += [("canon/note", None, e.text) for e in m.findall(MODS + t) if e.text]
    for sj in m.findall(MODS + "subject"):
        kind = mods_subject_kind(sj)
        parts = []
        for ch in sj:
            if ch.tag == MODS + "name":
                parts += [", ".join(e.text for e in ch.findall(MODS + "namePart") if e.text)]
            elif ch.tag == MODS + "titleInfo":
                parts += [" ".join(e.text for e in ch if e.text and e.tag in (MODS + "title", MODS + "partName", MODS + "partNumber"))]
            elif ch.text and ch.text.strip():
                parts.append(ch.text)
        if parts:
            # the whole heading: its first part alone is another subject;
            # of the kind its first element says (C3)
            facts.append(("canon/subject", kind, ["--".join(parts)]))
            # the vocabulary: the subject's own authority, else its first part's
            auth = sj.get("authority") or next((ch.get("authority") for ch in sj if ch.get("authority")), None)
            if auth:
                facts.append(("canon/subject-scheme", "--".join(parts), auth))
    for u in m.findall(MODS + "location/" + MODS + "url"):
        if u.text:
            facts.append(("canon/digital-object", None, u.text))
    return key, facts


def sru_read(d, reader, tag):
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "*.xml"))):
        for rec in ET.parse(f).getroot().iter(tag):
            k, facts = reader(rec)
            if k:
                out[k] = facts
    return out


def md_json(d):
    """museum-digital's own JSON of each object (`json/object`), keyed
    `<instance>-<object id>` as its file is named: its name, inventory
    number, description, images, and the people and time of its production
    (event type 1, "Hergestellt")."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "*.json"))):
        key = os.path.basename(f)[:-5]
        host = key.rsplit("-", 1)[0]
        o = json.load(open(f, encoding="utf-8"))
        facts = [("canon/title", None, o.get("object_name")),
                 ("canon/identifier", None, o.get("object_inventory_number")),
                 ("canon/note", None, o.get("object_description"))]
        for im in o.get("object_images") or []:
            # the images are served under the object's subset (`md_subset`:
            # "san" of a global object), not its instance
            base = "https://assets.museum-digital.org/%s/%s/" % (o.get("md_subset") or host, (im.get("folder") or "").strip("/"))
            # a document's file name may be its whole URL already
            facts += [("canon/digital-object", None, im[n] if re.match(r"https?://", im[n]) else base + im[n])
                      for n in ("filename_loc", "preview") if im.get(n)]
        for e in o.get("object_events") or []:
            if e.get("event_type") != 1:
                continue
            ps = e.get("people") or []
            for p in (ps if isinstance(ps, list) else [ps]):
                names = [p.get(n) for n in ("displayname", "people_name", "people_display_name") if p.get(n)]
                if names:
                    facts.append(("canon/agent", "creator", names))
            t = e.get("time") or {}
            if isinstance(t, dict) and t.get("time_name"):
                facts.append(("canon/date", UNSTATED, [t["time_name"]] + [t[n] for n in ("time_start", "time_end") if t.get(n)]))
        out[key] = [x for x in facts if x[2]]
    return out


LIDO = "{http://www.lido-schema.org}"


def lido_source(corpus):
    """An independent reading of each LIDO record, keyed as `md_json`: its
    titles, work ids, descriptions, linked resources, and the actors and
    display dates of its events."""
    by = {}
    for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
        for rec in ET.parse(f).getroot().iter(LIDO + "lido"):
            link = rec.find(".//" + LIDO + "recordInfoLink")
            m = link is not None and re.match(r"https?://([\w-]+)\.museum-digital\.(?:de|org)/object/(\d+)", (link.text or "").strip())
            if not m:
                continue
            b = collections.defaultdict(list)
            for path, fld in ((".//" + LIDO + "titleSet/" + LIDO + "appellationValue", "canon/title"),
                              (".//" + LIDO + "workID", "canon/identifier"),
                              (".//" + LIDO + "descriptiveNoteValue", "canon/note"),
                              (".//" + LIDO + "linkResource", "canon/digital-object"),
                              (".//" + LIDO + "actorInRole//" + LIDO + "appellationValue", "canon/agent"),
                              (".//" + LIDO + "eventDate/" + LIDO + "displayDate", "canon/date"),
                              (".//" + LIDO + "eventDate//" + LIDO + "earliestDate", "canon/date"),
                              (".//" + LIDO + "eventDate//" + LIDO + "latestDate", "canon/date")):
                b[fld] += [norm(e.text) for e in rec.findall(path) if e.text and e.text.strip()]
            by["%s-%s" % m.groups()] = b
    return by


OAI = "{http://www.openarchives.org/OAI/2.0/}"


def oai_lido_source(corpus):
    """`lido_source`'s reading of each record of an OAI-PMH LIDO corpus,
    keyed by the last part of its OAI identifier (`oai:tms.ycba.yale.edu:
    21230` → 21230), with its subjects' terms and names and its rights'
    terms and holders too."""
    by = {}
    for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
        for rec in ET.parse(f).getroot().iter(OAI + "record"):
            h = rec.find(OAI + "header")
            i = h.find(OAI + "identifier") if h is not None else None
            if i is None or h.get("status") == "deleted":
                continue
            b = collections.defaultdict(list)
            for path, fld in ((".//" + LIDO + "titleSet/" + LIDO + "appellationValue", "canon/title"),
                              (".//" + LIDO + "workID", "canon/identifier"),
                              (".//" + LIDO + "descriptiveNoteValue", "canon/note"),
                              (".//" + LIDO + "linkResource", "canon/digital-object"),
                              (".//" + LIDO + "actorInRole//" + LIDO + "appellationValue", "canon/agent"),
                              (".//" + LIDO + "eventDate/" + LIDO + "displayDate", "canon/date"),
                              (".//" + LIDO + "eventDate//" + LIDO + "earliestDate", "canon/date"),
                              (".//" + LIDO + "eventDate//" + LIDO + "latestDate", "canon/date"),
                              (".//" + LIDO + "subjectConcept/" + LIDO + "term", "canon/subject"),
                              (".//" + LIDO + "subject//" + LIDO + "appellationValue", "canon/subject"),
                              (".//" + LIDO + "rightsType/" + LIDO + "term", "canon/rights"),
                              (".//" + LIDO + "rightsHolder//" + LIDO + "appellationValue", "canon/rights"),
                              (".//" + LIDO + "creditLine", "canon/rights")):
                b[fld] += [norm(e.text) for e in rec.findall(path) if e.text and e.text.strip()]
            by[i.text.strip().rsplit(":", 1)[-1]] = b
    return by


def museum_oai_dc(d):
    """A museum's own oai_dc of each record (OAI GetRecord), keyed by the
    last part of its OAI identifier: titles, creators and contributors,
    dates, subjects, rights and identifiers, in every language given."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "oai_dc", "rec-*.xml"))):
        root = ET.parse(f).getroot()
        for rec in root.iter(OAI + "record"):
            i = rec.find(OAI + "header/" + OAI + "identifier")
            dc = rec.find(".//" + "{http://www.openarchives.org/OAI/2.0/oai_dc/}dc")
            if i is None or dc is None:
                continue
            facts = []
            for el in dc:
                t = (el.text or "").strip()
                if not t:
                    continue
                tag = el.tag.split("}")[-1]
                fld = {"title": ("canon/title", None), "creator": ("canon/agent", "creator"),
                       "contributor": ("canon/agent", "contributor"), "date": ("canon/date", UNSTATED),
                       "subject": ("canon/subject", None), "rights": ("canon/rights", None),
                       "identifier": ("canon/identifier", None), "description": ("canon/note", None)}.get(tag)
                if fld:
                    facts.append((fld[0], fld[1], t))
            out[i.text.strip().rsplit(":", 1)[-1]] = facts
    return out


def bnf_dc(d):
    """The BnF's Dublin Core of each record (SRU `recordSchema=dublincore`),
    keyed by the 8 digits of its ARK, as its FRBNF number reads. A name is
    "Name (dates). Role": the name, and the name with its dates, are its
    alternatives; a publisher is "Name (Place)"."""
    out = {}
    OAI = "{http://www.openarchives.org/OAI/2.0/oai_dc/}dc"
    DCNS = "{http://purl.org/dc/elements/1.1/}"
    for f in sorted(glob.glob(os.path.join(d, "dublincore", "*.xml"))):
        for dc in ET.parse(f).getroot().iter(OAI):
            key, facts = None, []
            for el in dc:
                local = el.tag.replace(DCNS, "")
                v = (el.text or "").strip()
                if not v:
                    continue
                if local == "identifier":
                    m = re.search(r"ark:/12148/cb(\d{8})", v)
                    if m and key is None:
                        key = m.group(1)
                    facts.append(("canon/identifier", None, v))
                elif local == "title":
                    # ISBD: the title proper ends at the other title
                    # information (" : ") or the statement of responsibility
                    # (" / ")
                    facts.append(("canon/title", None, [v, re.split(r"\s*/\s*", v)[0], re.split(r"\s+[:/]\s+", v)[0]]))
                elif local in ("creator", "contributor"):
                    # "Name (dates ; qualifier). Role": the name, the name
                    # with its qualifiers and no dates, the name with all
                    name = re.sub(r"\.\s+[^.]*$", "", v)
                    m = re.match(r"^(.*?)\s*\(([^()]*)\)\s*$", name)
                    bare_name = m.group(1) if m else name
                    quals = [q.strip() for q in m.group(2).split(";") if q.strip() and not re.search(r"\d", q)] if m else []
                    forms = [name, v] + ([", ".join([bare_name] + quals)] if quals else [bare_name])
                    facts.append(("canon/agent", "creator" if local == "creator" else "contributor", forms))
                elif local == "publisher":
                    facts.append(("canon/agent", "publisher", [re.sub(r"\s*\([^)]*\)\s*$", "", v), v]))
                elif local == "date":
                    # dc:date states no event (DCMI: "associated with an
                    # event in the lifecycle of the resource"); a range of
                    # one year ("1976-1976") is that year
                    m = re.match(r"^(\d{4})-(\d{4})$", v)
                    facts.append(("canon/date", UNSTATED, [v, m.group(1)] if m and m.group(1) == m.group(2) else v))
                elif local == "subject":
                    facts.append(("canon/subject", None, v))
                elif local == "description":
                    facts.append(("canon/note", None, v))
            if key:
                out[key] = facts
    return out


MXC = "{info:lc/xmlns/marcxchange-v2}"
SEPS = (", ", " ", " -- ", "--", ". ", " : ", " ; ", "")

# Each tag of a format, by the canonical field its text may give: the
# BnF's field definitions (INTERMARC: 245 title, 1XX/7XX names, 260 $c
# publisher and $d date, 3XX notes, 6XX subjects; UNIMARC: 200 title,
# 5XX uniform titles, 7XX names, 210/214 $c publisher and $d date, 3XX
# notes, 6XX subjects), and the identifying fields of both.
MARCX_FIELDS = {
    "intermarc": [(r"24[0-9]|14[0-9]|5[0-9][0-9]", "canon/title"), (r"[17][0-4][0-9]", "canon/agent"),
                  (r"26[0-9]", "canon/agent"), (r"26[0-9]|008", "canon/date"), (r"3[0-9][0-9]", "canon/note"),
                  (r"6[0-9][0-9]", "canon/subject"), (r"00[13]|0[1-4][0-9]", "canon/identifier"),
                  (r"856", "canon/digital-object"), (r"14[0-9]|24[0-9]|5[0-9][0-9]", "canon/uniform-title")],
    "unimarc": [(r"2[0-9][0-9]|5[0-9][0-9]|4[0-9][0-9]", "canon/title"), (r"7[0-2][0-9]", "canon/agent"),
                (r"21[0-9]", "canon/agent"), (r"21[0-9]|100", "canon/date"), (r"3[0-9][0-9]", "canon/note"),
                (r"6[0-9][0-9]", "canon/subject"), (r"00[13]|0[1-9][0-9]", "canon/identifier"),
                (r"856", "canon/digital-object"), (r"5[0-9][0-9]", "canon/uniform-title")],
}


DATE_CODE = {"intermarc": "d", "unimarc": "f"}
"""The subfield of a BnF name heading that holds its dates (INTERMARC
1XX/7XX `$d`, UNIMARC 7XX `$f`), which are no part of the name: the BnF's
Dublin Core gives them in brackets after it."""

PART_CODES = {"intermarc": "hi", "unimarc": "hi"}
"""The subfields of a BnF title field that number and name a part (`$h`,
`$i`): the part's title is the title proper and these (ISBD 1.1.5.3)."""


def joins(vs):
    """`vs` joined by each separator of `SEPS`, edges trimmed, normalised."""
    part = [edge(x) for x in vs]
    return {norm(sep.join(part)) for sep in SEPS} | {norm(" ".join(vs))}


def documented(fmt, tag, f, subs, text):
    """The values field `tag` (its subfields `subs`, its text `text`) gives
    canonical field `f`, as the BnF's documentation of the format composes
    them: the whole field's text; a name heading without its dates; a title
    proper with the number and name of its part, or each title proper of a
    field that names no part; a subject heading (`marcx_heading`); and,
    for the fields of one value a subfield (an identifier, a note, a
    publisher, a date, a URL), each subfield."""
    out = joins(text) if text else set()
    if f == "canon/agent" and tag[0] in "17":
        dc = DATE_CODE[fmt]
        out |= joins([v for c, v in subs if not c.isdigit() and c != dc and v])
    elif f == "canon/uniform-title":
        # its whole access point, in the field's order
        out |= joins([v for c, v in subs if not c.isdigit() and v])
    elif f == "canon/title":
        pc = PART_CODES[fmt]
        a = [v for c, v in subs if c == "a" and v]
        if any(c in pc for c, v in subs if v):
            out |= joins([v for c, v in subs if (c == "a" or c in pc) and v])
        else:
            out |= {norm(edge(v)) for v in a}
    elif f == "canon/subject":
        out |= marcx_heading(subs, fmt)
    else:
        out |= {norm(edge(v)) for c, v in subs if not c.isdigit() and v}
    out.discard("")
    return out


def marcx_source(d, fmt):
    """An independent reading of each BnF INTERMARC or UNIMARC record
    (marcXchange), keyed as `bnf_dc`: for each field, the values its tag
    may give each canonical field (`MARCX_FIELDS`) as the format's
    documentation composes them (`documented`), and apart, under
    "sub:<field>", every other run of its consecutive text subfields (the
    numeric ones are control subfields), a strict part of the field, which
    explains nothing (`TO_EXAMINE`); every run under "any"; a control
    field's text and its four-digit years under its own."""
    by = {}
    fams = [(re.compile(r), f) for r, f in MARCX_FIELDS[fmt]]
    for path in sorted(glob.glob(os.path.join(d, "*.xml"))):
        for rec in ET.parse(path).getroot().iter(MXC + "record"):
            m = re.search(r"cb(\d{8})", rec.get("id") or "")
            if not m:
                continue
            b = collections.defaultdict(set)
            for cf in rec.findall(MXC + "controlfield"):
                tag, v = cf.get("tag"), (cf.text or "")
                vals = {norm(v)} | {y for y in re.findall(r"\d{4}", v)}
                for rx, f in fams:
                    if rx.fullmatch(tag):
                        b[f] |= vals
                b["any"] |= vals
            for df in rec.findall(MXC + "datafield"):
                tag = df.get("tag")
                subs = [(sf.get("code"), (sf.text or "").strip()) for sf in df.findall(MXC + "subfield")]
                text = [v for c, v in subs if not c.isdigit() and v]
                runs = set()
                for i in range(len(text)):
                    for j in range(i + 1, min(len(text), i + 8) + 1):
                        runs |= joins(text[i:j])
                if tag.startswith("6"):
                    # every word of the field's text in order, coded periods
                    # by their label
                    ws = []
                    for c, v in subs:
                        # INTERMARC's subject $7 is text (a free subdivision)
                        if (not c.isdigit() or (fmt == "intermarc" and c == "7")) and v:
                            lab = re.search(r"\+:([^:]+):|:([^:+]+):", v)
                            ws += bare_words(lab.group(1) or lab.group(2) if lab else v)
                    b["6xx-fields"].add(tuple(ws))
                if tag[0] in "17" and len(tag) == 3:
                    dc = DATE_CODE[fmt]
                    b["7xx-fields"].add(tuple(w for c, v in subs if not c.isdigit() and c != dc and v for w in bare_words(v)))
                runs.discard("")
                for rx, f in fams:
                    if rx.fullmatch(tag):
                        doc = documented(fmt, tag, f, subs, text)
                        b[f] |= doc
                        b["sub:" + f] |= runs - doc
                b["any"] |= runs
            for f in [x for x in b if x.startswith("sub:")]:
                b[f] -= b[f[4:]]
            by[m.group(1)] = b
    return by


def marcx_heading(subs, fmt):
    """A BnF subject field read as its documentation composes it: the entry
    element ($a), its subdivisions of a body ($b, by ", "), its qualifier
    ($g, in brackets), then the subdivisions by "--" ($x, $y, $z; UNIMARC
    $j too), a coded period ("+* 1601…- 1700…+:XVIIe siècle:") by its
    label."""
    main, subd = [], []
    for c, v in subs:
        v = v.strip()
        if not v or c.isdigit():
            continue
        lab = re.search(r"\+:([^:]+):", v)
        if lab:
            v = lab.group(1)
        if c == "a":
            main.append(v)
        elif c == "b":
            main.append(", " + v)
        elif c in ("g", "c") and fmt == "intermarc" and c == "g":
            main.append(" (" + v + ")")
        elif c in ("x", "y", "z") or (fmt == "unimarc" and c == "j"):
            subd.append(v)
    if not main:
        return set()
    h = "".join(main)
    # the head alone is the heading only of a field with no subdivision
    return {norm("--".join([h] + subd)), norm(" -- ".join([h] + subd))}


def bare_words(v):
    return [w for w in re.split(r"[^\w]+", unicodedata.normalize("NFC", v).casefold()) if w]


class MarcxExplainer(Explainer):
    """As `Explainer`; a subject heading or a name that has the words of
    one subject or name field of the source, in their order, is
    "composed-from-one-field" (its composition, ADR 0078, has no oracle:
    the BnF's DC omits these fields); one that has only some of them, or a
    value only a strict run of a field gives, is "sub-part-of-source", and
    one that has them in another order "reordered-in-source": to examine
    (`TO_EXAMINE`); a Palomar value found in a field of another family is
    "in-source-other-field": to be looked at."""

    def palomar(self, k, f, v):
        r = super().palomar(k, f, v)
        if r:
            return r
        src = self.by.get(k, {})
        sub = src.get("sub:" + f, ())
        if v in sub or (bare(v) and bare(v) in {bare(x) for x in sub}):
            return "sub-part-of-source"
        fields = src.get({"canon/subject": "6xx-fields", "canon/agent": "7xx-fields"}.get(f), ())
        ws = bare_words(v)
        if ws and any(ws == list(fw) for fw in fields):
            return "composed-from-one-field"
        if ws and any(set(ws) < set(fw) or (len(ws) < len(fw) and set(ws) <= set(fw)) for fw in fields):
            return "sub-part-of-source"
        if ws and any(sorted(ws) == sorted(fw) for fw in fields):
            return "reordered-in-source"
        if v in src.get("any", ()) or (bare(v) and bare(v) in {bare(x) for x in src.get("any", ())}):
            return "in-source-other-field"
        return None


class FactsExplainer(Explainer):
    """An explainer over an independent reading that gives facts in the
    oracle's own shape."""

    def __init__(self, facts, fields=None):
        by = {}
        for k, fs in facts.items():
            b = collections.defaultdict(list)
            for f, r, v in fs:
                for x in (v if isinstance(v, list) else [v]):
                    if x:
                        b[f].append(norm(x))
                        if f == "part":
                            b["part-title"].append(norm(x))
                    # the role the source states of it, by the standard
                    # (`role`): a 600 of first indicator 3 names a family
                    if x and isinstance(r, str):
                        b["role:%s:%s" % (f, norm(x))].append(r)
                if f in ("canon/relator", "canon/agent-authority", "canon/agent-id"):
                    b[f] += [norm("%s|%s" % (norm(x), v)) for x in (r if isinstance(r, list) else [r or ""])]
                if f == "canon/subject-scheme":
                    # keyed as `compare` keys it: the heading's bare form and the code
                    b[f] += [norm("%s|%s" % (bare(r[0] if isinstance(r, list) else (r or "")), x)) for x in (v if isinstance(v, list) else [v])]
            by[k] = b
        super().__init__(by, fields)


def lang_values(m):
    """Every string of a IIIF language map (or a bare string)."""
    if isinstance(m, str):
        return [m]
    if isinstance(m, dict):
        return [v for vs in m.values() for v in (vs if isinstance(vs, list) else [vs]) if isinstance(v, str)]
    return []


def iiif_json(d):
    """An independent reading of each IIIF Presentation 3 manifest, keyed
    by its id: its label (title), id, painting bodies (digital objects:
    each Choice item), summary, metadata ("label: value", in any language
    of each), required statement and rights, and its providers' labels.
    There is no other published encoding of these manifests: this is a
    second reading of the same JSON, weaker than an institution's."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "page-*.json"))):
        try:
            m = json.load(open(f, encoding="utf-8"))
        except ValueError:
            continue
        ctx = m.get("@context")
        ctxs = ctx if isinstance(ctx, list) else [ctx]
        if not isinstance(m, dict) or m.get("type") != "Manifest" or not any("presentation/3" in str(c) for c in ctxs):
            continue
        k = m.get("id")
        if not isinstance(k, str) or not k.strip():
            continue
        k = k.strip()
        facts = [("canon/identifier", None, k)]
        facts += [("canon/title", None, v) for v in lang_values(m.get("label"))]
        facts += [("canon/note", None, v) for v in lang_values(m.get("summary"))]
        for e in m.get("metadata") or []:
            ls, vs = lang_values(e.get("label")), lang_values(e.get("value"))
            for v in vs:
                facts.append(("canon/note", None, [v] + ["%s: %s" % (l, v) for l in ls]))
        rs = m.get("requiredStatement") or {}
        facts += [("canon/note", None, v) for v in lang_values(rs.get("value"))]
        if isinstance(m.get("rights"), str):
            facts.append(("canon/rights", None, m["rights"]))
        for p in m.get("provider") or []:
            facts += [("canon/agent", "provider", v) for v in lang_values(p.get("label"))]

        def bodies(b):
            for x in (b if isinstance(b, list) else [b]):
                if isinstance(x, dict) and x.get("type") == "Choice":
                    yield from bodies(x.get("items") or [])
                elif isinstance(x, dict) and x.get("id"):
                    yield x
        for c in m.get("items") or []:
            for page in c.get("items") or []:
                for a in page.get("items") or []:
                    if a.get("motivation") == "painting":
                        facts += [("canon/digital-object", None, b["id"]) for b in bodies(a.get("body"))]
        out[k] = facts
    return out


SOURCES = {"hal": lambda c: Explainer(oai_dc_source(c)), "dnb-rdf": lambda c: Explainer(dnb_marc_source(c), {"canon/agent", "canon/date", "canon/identifier", "canon/title", "canon/relator"}),
           "dnb-mods": lambda c: Explainer(dnb_marc_source(c), {"canon/agent", "canon/title", "canon/relator"}),
           "loc-mods-of-marc": lambda c: FactsExplainer(sru_read(os.path.join(c, "marcxml"), marc_facts, MARC + "record")),
           "loc-marc-of-mods": lambda c: FactsExplainer(sru_read(os.path.join(c, "mods"), mods_facts, MODS + "mods")),
           "md": lambda c: Explainer(lido_source(c)),
           "ycba-dc": lambda c: Explainer(oai_lido_source(c)),
           "staedel-dc": lambda c: Explainer(oai_lido_source(c)),
           "bnf-dc-intermarc": lambda c: MarcxExplainer(marcx_source(os.path.join(c, "intermarcxchange"), "intermarc")),
           "bnf-dc-unimarc": lambda c: MarcxExplainer(marcx_source(os.path.join(c, "unimarcxchange"), "unimarc")),
           "dnb-dc": lambda c: FactsExplainer(sru_read(os.path.join(c, "MARC21-xml"), marc_facts, MARC + "record")),
           # the V13 lot: Palomar reading the DNB's MODS, and its Dublin
           # Core, against the DNB's MARC 21 of the same record; the source
           # explainer reads the lot's own records
           "dnb-marc-of-mods": lambda c: FactsExplainer(sru_read(c, mods_facts, MODS + "mods")),
           "dnb-marc-of-dc": lambda c: Explainer(oai_dc_source(c, r"oai:dnb\.de/dnb/(\w+)$"))}

ORACLES = {"ycba-dc": museum_oai_dc, "staedel-dc": museum_oai_dc, "iiif": iiif_json, "dnb-rdf": dnb_rdf, "dnb-mods": dnb_mods, "dnb-dc": dnb_dc, "hal": hal_json,
           # LoC: its MODS of a MARC record, and its MARC of a MODS record
           "loc-mods-of-marc": lambda d: sru_read(os.path.join(d, "mods"), mods_facts, MODS + "mods"),
           "loc-marc-of-mods": lambda d: sru_read(os.path.join(d, "marcxml"), marc_facts, MARC + "record"),
           "md": md_json, "bnf-dc-intermarc": bnf_dc, "bnf-dc-unimarc": bnf_dc,
           "dnb-marc-of-mods": lambda d: sru_read(os.path.join(d, "MARC21-xml"), marc_facts, MARC + "record"),
           "dnb-marc-of-dc": lambda d: sru_read(os.path.join(d, "MARC21-xml"), marc_facts, MARC + "record")}

# How Palomar's key of a record reads as the oracle's.
KEYS = {"ycba-dc": lambda k: re.search(r"TMS-(\d+)$", k).group(1),
        "staedel-dc": lambda k: re.search(r"lido_2F([^_]+)$", k).group(1),
        "bnf-dc-intermarc": lambda k: (re.search(r"FRBNF(\d{8})", k) or re.search(r"cb(\d{8})", k) or re.search(r"(.*)", k)).group(1),
        "bnf-dc-unimarc": lambda k: (re.search(r"FRBNF(\d{8})", k) or re.search(r"cb(\d{8})", k) or re.search(r"(.*)", k)).group(1),
        "loc-marc-of-mods": lambda k: re.sub(r"^r", "", k), "loc-mods-of-marc": lambda k: re.sub(r"^r", "", k),
        "dnb-marc-of-mods": lambda k: re.sub(r"^r", "", k),
        "dnb-marc-of-dc": lambda k: re.sub(r"^.*_2F", "", k),
        "hal": lambda k: (re.search(r"([a-z][a-z0-9_]*-\d{8})", k) or re.search(r"(.*)", k)).group(1)}

# What of Palomar's facts each oracle is expected to state (default: all
# of the fields it states at all).
SCOPES = {"dnb-mods": creators_only}


def bound_95(n):
    """The exact one-sided 95 % upper bound of a binomial proportion when
    none of `n` trials failed (Clopper-Pearson): the p at which 0 failures
    in n has probability 0.05, 1 - 0.05^(1/n); 0.994 % for 300, a little
    under the rule of three's 3/n."""
    return 1 - 0.05 ** (1.0 / n)


def held(known, ns):
    """Whether Palomar holds one of the forms `ns` of a fact among the
    `known` values of its record (`facts.clj`): equal, equal but for
    punctuation, or a word sequence of one of them."""
    kb = {bare(x) for x in known}
    for v in ns:
        if v in known or (bare(v) and bare(v) in kb):
            return True
        w = re.compile(r"(?<![\w])" + re.escape(v) + r"(?![\w])")
        if any(w.search(x) for x in known):
            return True
    return False


def parts_held(known, ns):
    """Whether each word of one of the forms `ns` is in a `known` value."""
    text = " ".join(known)
    return any(re.findall(r"\w+", v) and all(w in text for w in re.findall(r"\w+", v)) for v in ns)


def compare(oracle, pal, out, source=None, known=None):
    tally = collections.Counter()
    ex = collections.defaultdict(list)
    cov = collections.defaultdict(lambda: [0, 0])
    oracle_fields = {f for facts in oracle.values() for f, _, _ in facts}
    shared = [k for k in pal if k in oracle]

    disagree = collections.defaultdict(set)

    def note(field, outcome, key, *detail):
        tally[(field, outcome)] += 1
        if outcome in DISAGREEMENTS or outcome in TO_EXAMINE:
            disagree[outcome].add(key)
        if len(ex[(field, outcome)]) < 20:
            ex[(field, outcome)].append([key] + list(detail))

    def keyed(facts):
        # a relator is the pair of its agent's name and its code: two
        # authors' "aut" are two facts
        for f, r, v in facts:
            if f in ("canon/relator", "canon/agent-authority", "canon/agent-id"):
                code = v if not isinstance(v, list) else v[0]
                # an agent's name may come in several forms: any of them agrees
                yield f, None, (["%s|%s" % (norm(x), code) for x in r] if isinstance(r, list) else "%s|%s" % (norm(r or ""), code))
            elif f == "canon/subject-scheme":
                # a scheme is the pair of its heading and its code
                h = r[0] if isinstance(r, list) else (r or "")
                yield f, None, (["%s|%s" % (bare(h), x) for x in v] if isinstance(v, list) else "%s|%s" % (bare(h), v))
            else:
                yield f, r, v

    for k in shared:
        pal[k] = list(keyed(pal[k]))
        oracle[k] = list(keyed(oracle[k]))
        p = {(f, norm(v)): r for f, r, v in pal[k] if v and norm(v)}
        # the roles each side states of a value: a name may be a creator's
        # and a publisher's at once, which one role per value would hide
        p_roles = collections.defaultdict(set)
        # Palomar writes a date of no event (`:canon/role`) as a
        # publication's (ADR 0120), and one it reads with no event stated
        # (`unspecified`, ADR 0128) as of none
        def p_role_of(f, r):
            if f == "canon/date":
                return UNSTATED if r == "unspecified" else (r if isinstance(r, str) else "publication")
            return r if isinstance(r, str) else None
        for f, r, v in pal[k]:
            if v and norm(v) and p_role_of(f, r):
                p_roles[(f, norm(v))].add(p_role_of(f, r))
        # the oracle's readers say the event of each date the institution
        # states; none is assumed (a date of none is `UNSTATED`)
        def o_role_of(f, r):
            return r if isinstance(r, str) else (UNSTATED if f == "canon/date" else None)
        # An oracle value may be a list of the forms the institution's
        # conversion is known to give the same fact (HAL writes a name with
        # or without its middle initial): any of them agrees.
        ofacts = [(f, r, v if isinstance(v, list) else [v]) for f, r, v in oracle[k] if v]
        o = {(f, norm(a)): r for f, r, alts in ofacts for a in alts if a}
        o_roles = collections.defaultdict(set)
        for f, r, alts in ofacts:
            for a in alts:
                if a and o_role_of(f, r):
                    o_roles[(f, norm(a))].add(o_role_of(f, r))
        p_by_v = collections.defaultdict(set)
        for f, v in p:
            p_by_v[v].add(f)
        o_bare = {(f, shape(v)) for f, v in o}
        p_bare = {(f, bare(v)) for f, v in p}
        o_by_v = collections.defaultdict(set)
        o_of_f = collections.defaultdict(set)
        for f, v in o:
            o_by_v[v].add(f)
            o_of_f[f].add(v)
        for (f, v), r in p.items():
            if f not in oracle_fields:
                continue
            cov[f][1] += 1
            if (f, v) in o:
                # confirmed: an exact agreement only, value and roles
                prs, ors = p_roles[(f, v)], o_roles[(f, v)]
                if f == "canon/agent" and hasattr(source, "roles_by_id"):
                    ors = ors | source.roles_by_id(k, v)
                # a role Palomar states that the oracle does not; where the
                # oracle gives the value with no role it says (`UNSTATED`),
                # the role is not contrary, and not confirmed either
                extra = prs - ors - {UNSTATED}
                missed = ors - {UNSTATED} - prs
                # the roles the institution gives the name with a qualifier
                # Palomar keeps out of it ("Name (Nord)", ADR 0101, 0147)
                q_roles = set().union(*(o_roles[(f, ov)] for ov in o_of_f.get(f, ())
                                        if ov != v and unqualified(ov) == bare(v))) if f == "canon/agent" and extra else set()
                if extra and extra <= q_roles:
                    note(f, "name-unqualified", k, v, sorted(prs), sorted(ors | q_roles))
                elif q_roles & extra and extra - q_roles == {"contributor"} and missed <= {"creator", "publisher"}:
                    # and, besides, a contributor the institution writes a
                    # publisher: less precise, nothing contrary
                    note(f, "role-weaker", k, v, sorted(prs), sorted(ors | q_roles))
                elif extra and (ors - {UNSTATED}) and hasattr(source, "role") and source.role(k, f, v, prs):
                    # the role the source codes, where the institution's
                    # conversion gives another (the DNB's RDF, dcterms:issued
                    # for a manuscript's date of production)
                    note(f, "role-as-in-source", k, v, sorted(prs), sorted(ors))
                elif prs and ors and extra and UNSTATED not in ors and f != "canon/relator":
                    # a name Palomar writes a contributor that the institution
                    # writes a creator or a publisher (the BnF, by the
                    # function it codes; the LoC, a main entry whose function
                    # does not assert it created, ADR 0119): contributor says
                    # less, nothing contrary
                    weaker = (extra == {"contributor"} and missed <= {"creator", "publisher"}) or \
                        (f == "canon/subject" and extra == {"term"})  # a heading of no stated kind (653)
                    note(f, "role-weaker" if weaker else "role", k, v, sorted(prs), sorted(ors))
                elif prs and missed and f != "canon/relator":
                    # a role the oracle states and Palomar does not (a BnF
                    # publisher, which Palomar keeps native): a loss
                    note(f, "role-missed", k, v, sorted(prs), sorted(ors))
                elif prs and ors and extra and f != "canon/relator":
                    # the oracle also gives the value with no role: Palomar's
                    # role is not contrary to it, nor confirmed by it
                    note(f, "role-unconfirmed", k, v, sorted(prs), sorted(ors))
                else:
                    cov[f][0] += 1
                    note(f, "agree", k, v)
            elif (f, shape(v)) in o_bare and bare(v):
                cov[f][0] += 1
                note(f, "agree-but-punctuation", k, v)
            elif f == "canon/agent" and any(bare(v) == unqualified(ov) for ov in o_of_f.get(f, ())):
                # the institution's name with its dates or a fuller form in
                # brackets, which Palomar keeps out of the name and reports
                # (ADR 0147): it says less, nothing contrary
                note(f, "name-unqualified", k, v, sorted(ov for ov in o_of_f[f] if bare(v) == unqualified(ov)))
            elif f == "canon/relator" and any(relator_unqualified(v, ov) for ov in o_of_f.get(f, ())):
                # the institution's relator, of the name without its dates or
                # fuller form, as Palomar writes the name (ADR 0147)
                note(f, "name-unqualified", k, v, sorted(ov for ov in o_of_f[f] if relator_unqualified(v, ov)))
            elif f not in PART_FIELDS_SKIPPED and any(strict_part(v, ov) for ov in o_of_f.get(f, ())):
                # a strict part of the institution's value: never explained
                note(f, "sub-part", k, v, sorted(ov for ov in o_of_f[f] if strict_part(v, ov)))
            elif f not in PART_FIELDS_SKIPPED and any(strict_part(ov, v) for ov in o_of_f.get(f, ())):
                # the institution's value is a strict part of Palomar's: where
                # the source's field gives Palomar's whole (`as-in-source`),
                # the institution writes less than its source, and Palomar
                # what it says; otherwise to examine
                whole = source is not None and source.palomar(k, f, v) in ("as-in-source", "as-in-source-but-punctuation")
                note(f, "institution-part" if whole else "super-part", k, v, sorted(ov for ov in o_of_f[f] if strict_part(ov, v)))
            elif source is not None and source.palomar(k, f, v):
                # the value as the source gives it; for an agent, under a role
                # the source's field states: a creator of an added entry is
                # no reading of the source
                srs = source.agent_roles(k, v) if f == "canon/agent" else None
                bad = (p_roles[(f, v)] - srs - {"contributor", UNSTATED}) if srs is not None and UNSTATED not in srs else set()
                if bad:
                    note(f, "role-not-in-source", k, v, sorted(p_roles[(f, v)]), sorted(srs))
                else:
                    note(f, source.palomar(k, f, v), k, v)
            elif o_by_v.get(v):
                note(f, "elsewhere", k, v, sorted(o_by_v[v]))
            else:
                note(f, "palomar-only", k, v)
        for f, _, alts in ofacts:
            ns = [norm(a) for a in alts if a and norm(a)]
            if ns and not any((f, v) in p or p_by_v.get(v) or (f, bare(v)) in p_bare for v in ns):
                c = "oracle-only" if source is None else source.oracle(k, f, ns)
                if f not in PART_FIELDS_SKIPPED and any(strict_part(pv, v) or strict_part(v, pv)
                                                        for v in ns for pf, pv in p if pf == f):
                    # Palomar states a part of it, or it and more (`sub-part`,
                    # `super-part`): what the institution states is not
                    # explained away
                    c = "oracle-only-part"
                if known is not None and c in ("missed", "oracle-only"):
                    # held natively or reported unread by Palomar, each of
                    # its words held (a value composed from several
                    # subfields), or silent
                    kn = known.get(k, set())
                    if not any(re.search(r"\w", v) for v in ns):
                        c += "-no-text"  # fill characters ("||||"): no fact
                    else:
                        c += "-held" if held(kn, ns) else "-parts-held" if parts_held(kn, ns) else "-silent"
                note(f, c, k, ns[0])
    wrong = set().union(*disagree.values()) if disagree else set()
    classes = collections.Counter()
    for (f, outcome), n in tally.items():
        classes[outcome_class(outcome)] += n
    res = {
        "palomar-records": len(pal), "oracle-records": len(oracle), "shared": len(shared),
        # the records with a fact to explain, by outcome, and all of them;
        # the bound (exact, 95 %, of 0 in n) holds only when there is none
        "disagreeing-records": {o: len(ks) for o, ks in sorted(disagree.items())},
        "records-to-explain": len(wrong),
        # and only on enough records: below MIN_SHARED it is not given
        "bound-95": bound_95(len(shared)) if len(shared) >= MIN_SHARED and not wrong else None,
        "classes": dict(sorted(classes.items())),
        # the records themselves, so that several comparisons of one
        # record count it once (aggregate.py)
        "shared-keys": sorted(map(str, shared)),
        "wrong-keys": sorted(map(str, wrong)),
        # of them, those with an error (`DISAGREEMENTS`), not only a value
        # to examine
        "error-keys": sorted(map(str, set().union(*(ks for o, ks in disagree.items() if o in DISAGREEMENTS)))),
        "tally": {"%s|%s" % key: n for key, n in sorted(tally.items())},
        "coverage": {f: {"confirmed": c, "values": t} for f, (c, t) in sorted(cov.items())},
        "examples": {"%s|%s" % key: xs for key, xs in sorted(ex.items())},
    }
    with open(out, "w", encoding="utf-8") as w:
        json.dump(res, w, ensure_ascii=False, indent=1)
    return res


FACT_KEYS = {"iiif": "canon/identifier"}

# The outcomes that are a disagreement to explain (V9): a value Palomar
# states that the oracle does not (palomar-only), states in another role
# (role) or another field (elsewhere), or that the source has in another
# field (in-source-other-field). A record with any of them is not counted
# in the bound until it is explained.
EVENT_OF_264 = {"0": "production", "2": "distribution", "3": "manufacture"}
"""The event a MARC 264 of a second indicator dates, other than a
publication (ADR 0120)."""

UNSTATED = "unstated"
"""The role of an agent whose institution's conversion does not say it: any
role Palomar states agrees with it."""

DISAGREEMENTS = {"palomar-only", "role", "elsewhere", "in-source-other-field", "role-not-in-source"}

TO_EXAMINE = {"sub-part", "super-part", "sub-part-of-source", "reordered-in-source"}
"""The outcomes of a value that is a strict part of the institution's
(`sub-part`) or holds it and more (`super-part`), or that the source's
reading finds only as a strict part of one field (`sub-part-of-source`) or
with the words of one field in another order (`reordered-in-source`): a
truncation, a value composed of more than its source says, a heading
reduced to its head look like these. None is explained; each is a record to
examine, and keeps the bound from being given (final review of
2026-12-30, C1)."""

PART_FIELDS_SKIPPED = {"canon/relator", "canon/agent-authority", "canon/agent-id", "canon/subject-scheme"}
"""The fields whose value is a pair (a name and a code): no part of one is
compared."""


def unqualified(s):
    """Name `s` without what qualifies it and is no part of it, in its bare
    form: a group in brackets (a fuller form, "(Johann Christoph Andreas)";
    a qualifier, "(poète)") and its dates at its end ("1747-1801", "ca.
    1500-")."""
    s = re.sub(r"\s*\([^()]*\)", "", norm(s))
    s = re.sub(r"[,\s]+(?:(?:ca|fl|b|d|active|approximately)\.?\s*)?\d[\d\s?\-–.,]*$", "", s)
    return bare(s)


def relator_unqualified(v, ov):
    """Whether relator `v` (a name and its code, "name|code") is relator
    `ov` of the same code, of the name without its qualifiers
    (`unqualified`)."""
    n, _, c = v.rpartition("|")
    on, _, oc = ov.rpartition("|")
    return bool(n) and c == oc and bare(n) == unqualified(on)


def words(s):
    return re.findall(r"\w+", norm(s))


def strict_part(a, b):
    """Whether the words of `a` are a strict run of the words of `b`."""
    wa, wb = words(a), words(b)
    if not wa or len(wa) >= len(wb):
        return False
    return any(wb[i:i + len(wa)] == wa for i in range(len(wb) - len(wa) + 1))

AGENT_OF_EVENT = {"publication": "publisher", "production": "producer",
                  "distribution": "distributor", "manufacture": "manufacturer"}
"""The role of the name a MARC 264 `$b` gives, by the event of its field."""

MIN_SHARED = 100
"""The fewest records in common for which a bound is given: on fewer, the
bound (3 % and more) says too little to be published."""

CLASSES = {
    "exact": {"agree", "agree-but-punctuation"},
    # less precise, nothing contrary: a contributor for a creator, a role
    # the institution does not state (neither confirmed nor contradicted)
    "less-precise": {"role-weaker", "role-unconfirmed", "name-unqualified"},
    "error": DISAGREEMENTS,
    "to-examine": TO_EXAMINE,
}
"""The four classes of an outcome: an exact agreement, a statement less
precise than the institution's but not contrary to it, a loss (what the
institution states and Palomar does not), a semantic error (what Palomar
states and the institution does not, or states otherwise), and, apart, a
value to examine (`TO_EXAMINE`), a strict part of the other side's. An
outcome of the source's explainer that is none of these (a value as the
source's field gives it whole, or as its documented reading composes it)
is counted apart, as `explained`."""


def outcome_class(outcome):
    for c, os_ in CLASSES.items():
        if outcome in os_:
            return c
    if outcome.startswith(("oracle-only", "missed")) or outcome == "role-missed":
        return "loss"
    return "explained"


def main():
    name, pal_path, d, out = sys.argv[1:5]
    corpus = sys.argv[5] if len(sys.argv) > 5 else None
    pal = {}
    known = None
    refused = 0
    with open(pal_path, encoding="utf-8") as fh:
        for line in fh:
            r = json.loads(line)
            if r.get("refused"):
                # an output the target does not write: not compared
                refused += 1
                continue
            if "known" in r:
                known = known if known is not None else collections.defaultdict(set)
            key = KEYS.get(name, lambda k: k)(r["key"])
            if name in FACT_KEYS:
                # keyed by a fact of the record (a IIIF manifest's id)
                key = next((v for f, _, v in r["facts"] if f == FACT_KEYS[name]), key)
            pal.setdefault(key, [])
            pal[key].extend(r["facts"])
            if "known" in r:
                known[key] |= {norm(x) for x in r["known"] if x and norm(x)}
    oracle = ORACLES[name](d)
    if name in SCOPES:
        pal = {k: SCOPES[name](v) for k, v in pal.items()}
    source = SOURCES[name](corpus) if corpus and name in SOURCES else None
    if source is not None and not source.by:
        # a source that gives no record would explain nothing: every fact
        # the oracle does not confirm would pass for palomar-only
        sys.exit("%s: the source %s gives no record" % (name, corpus))
    res = compare(oracle, pal, out, source, known)
    if refused:
        res["refused-outputs"] = refused
        with open(out, "w", encoding="utf-8") as w:
            json.dump(res, w, ensure_ascii=False, indent=1)
    print("%s: palomar %d, oracle %d, shared %d%s" % (name, res["palomar-records"], res["oracle-records"], res["shared"],
                                                    ", refused outputs %d" % refused if refused else ""))
    print("  records to explain %d %s; bound (95 %%) %s" % (
        res["records-to-explain"], json.dumps(res["disagreeing-records"]),
        "%.3f %%" % (100 * res["bound-95"]) if res["bound-95"] is not None else "none"))
    print("  classes %s" % json.dumps(res["classes"]))
    for key, n in sorted(res["tally"].items(), key=lambda kv: (kv[0].split("|")[0], -kv[1])):
        print("  %-22s %-13s %6d" % tuple(key.split("|") + [n]))
    for f, c in res["coverage"].items():
        print("  coverage %-20s %6d / %6d" % (f, c["confirmed"], c["values"]))


if __name__ == "__main__":
    main()
