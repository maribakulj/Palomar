"""Harvest real metadata corpora over public APIs for the scale campaign.

Writes each source under target/corpora/<source>/ as the pages the API served
(page-0001.xml, ...), plus manifest.json: the URLs, the harvest date, the
licence, the number of records and each page's SHA-256. Nothing harvested is
versioned (target/ is ignored).

Polite by construction: one request at a time per source, a pause between
two, retries with backoff, a generic User-Agent.

    python3 -I dev/campaign/harvest.py <source> [--max N] [--out DIR]
    python3 -I dev/campaign/harvest.py all

Sources: see SOURCES below.
"""
import datetime
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

UA = "palomar-campaign/0.1 (metadata conversion test harness)"
PAUSE = 1.0


def fetch(url, tries=6, timeout=90):
    delay = 3
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.read()
        except (urllib.error.URLError, TimeoutError, ConnectionError, OSError) as e:
            code = getattr(e, "code", None)
            if code in (400, 401, 403, 404, 410):
                raise
            if i == tries - 1:
                raise
            time.sleep(delay)
            delay *= 2


class Writer:
    def __init__(self, out, name, licence, fmt, note=""):
        self.dir = os.path.join(out, name)
        os.makedirs(self.dir, exist_ok=True)
        self.name, self.licence, self.fmt, self.note = name, licence, fmt, note
        self.pages, self.records = [], 0

    def page(self, url, body, n, ext="xml"):
        fn = "page-%04d.%s" % (len(self.pages) + 1, ext)
        with open(os.path.join(self.dir, fn), "wb") as f:
            f.write(body)
        self.pages.append({"file": fn, "url": url, "records": n,
                           "sha256": hashlib.sha256(body).hexdigest()})
        self.records += n
        self.flush()

    def flush(self):
        with open(os.path.join(self.dir, "manifest.json"), "w") as f:
            json.dump({"source": self.name, "format": self.fmt, "licence": self.licence,
                       "note": self.note,
                       "harvested": datetime.datetime.now(datetime.timezone.utc).isoformat(),
                       "records": self.records, "pages": self.pages}, f, indent=1)


# --- SRU -------------------------------------------------------------------

def sru(w, base, queries, schema, version, per_page, max_records, count_re, extra=""):
    seen = 0
    for q in queries:
        start = 1
        while seen < max_records:
            url = "%s?version=%s&operation=searchRetrieve&query=%s&recordSchema=%s&maximumRecords=%d&startRecord=%d%s" % (
                base, version, urllib.parse.quote(q), schema, per_page, start, extra)
            try:
                body = fetch(url)
            except Exception as e:
                print("  skip", q, start, e, file=sys.stderr)
                break
            n = len(re.findall(count_re, body))
            if n == 0:
                break
            w.page(url, body, n)
            seen += n
            start += n
            print("  %s: %d records" % (w.name, seen), file=sys.stderr)
            time.sleep(PAUSE)
            if start > 1000:   # stay in the shallow, cheap part of each result set
                break
        if seen >= max_records:
            break


BNF = "https://catalogue.bnf.fr/api/SRU"
YEARS = ["1680", "1789", "1830", "1857", "1885", "1900", "1913", "1925", "1937", "1950",
         "1962", "1975", "1988", "1999", "2005", "2012", "2019", "2024"]
DOCTYPES = ["a", "c", "g", "k", "i", "e"]   # printed text, score, sound?, map, image, …


def bnf_queries():
    for y in YEARS:
        for d in DOCTYPES:
            yield 'bib.doctype any "%s" and bib.date all "%s"' % (d, y)


SURNAMES = ["martin", "bernard", "dubois", "thomas", "robert", "richard", "petit", "durand",
            "leroy", "moreau", "simon", "laurent", "lefebvre", "michel", "garcia", "david",
            "bertrand", "roux", "vincent", "fournier", "morel", "girard", "andre", "mercier",
            "dupont", "lambert", "bonnet", "francois", "martinez", "legrand"]

WORDS = ["history", "poetry", "art", "music", "law", "medicine", "travel", "war", "religion",
         "philosophy", "children", "science", "economics", "theater", "architecture", "maps",
         "photography", "letters", "biography", "manuscripts", "dance", "cookery", "botany"]


def h_bnf_intermarc(out, mx):
    w = Writer(out, "bnf-intermarc-bib", "Licence Ouverte / Open Licence 2.0 (BnF)", "intermarc",
               "BnF catalogue SRU, intermarcXchange, by document type and year")
    sru(w, BNF, bnf_queries(), "intermarcXchange", "1.2", 50, mx, rb"<srw:record>", "")


def h_bnf_unimarc(out, mx):
    w = Writer(out, "bnf-unimarc-bib", "Licence Ouverte / Open Licence 2.0 (BnF)", "unimarc",
               "BnF catalogue SRU, unimarcXchange, by document type and year")
    qs = list(bnf_queries())
    sru(w, BNF, qs[1::3], "unimarcXchange", "1.2", 50, mx, rb"<srw:record>", "")


def h_bnf_aut(out, mx):
    w = Writer(out, "bnf-intermarc-aut", "Licence Ouverte / Open Licence 2.0 (BnF)", "intermarc",
               "BnF authority SRU, intermarcXchange, by surname")
    sru(w, BNF, ('aut.accesspoint all "%s"' % s for s in SURNAMES), "intermarcXchange", "1.2", 50, mx,
        rb"<srw:record>", "")


def h_loc_marc(out, mx):
    w = Writer(out, "loc-marc21", "Public domain (Library of Congress)", "marc21",
               "LC catalogue SRU (lx2.loc.gov/sru/lcdb), marcxml, by keyword")
    sru(w, "https://lx2.loc.gov/sru/lcdb", WORDS, "marcxml", "1.1", 100, mx, rb"<zs:record>")


def h_loc_mods(out, mx):
    w = Writer(out, "loc-mods", "Public domain (Library of Congress)", "mods",
               "LC catalogue SRU (lx2.loc.gov/sru/lcdb), mods, by keyword")
    sru(w, "https://lx2.loc.gov/sru/lcdb", WORDS[::2], "mods", "1.1", 100, mx, rb"<zs:record>")


def h_dnb(out, mx):
    w = Writer(out, "dnb-marc21", "CC0 1.0 (Deutsche Nationalbibliothek)", "marc21",
               "DNB SRU (services.dnb.de/sru/dnb), MARC21-xml, by title word")
    words = ["roman", "geschichte", "kunst", "musik", "recht", "medizin", "reise", "krieg",
             "kirche", "philosophie", "kinder", "briefe", "karte", "theater", "gedichte"]
    sru(w, "https://services.dnb.de/sru/dnb", ("tit=%s" % x for x in words), "MARC21-xml", "1.1", 100, mx,
        rb"<record><recordSchema>")


# --- OAI-PMH ---------------------------------------------------------------

def oai(w, base, prefix, mx, sets=(None,), count_re=rb"<record>", per_set=None):
    total = 0
    for s in sets:
        got = 0
        url = "%s?verb=ListRecords&metadataPrefix=%s%s" % (base, prefix, "&set=" + urllib.parse.quote(s) if s else "")
        while url and total < mx and (per_set is None or got < per_set):
            try:
                body = fetch(url)
            except Exception as e:
                print("  stop", url, e, file=sys.stderr)
                break
            n = len(re.findall(count_re, body))
            w.page(url, body, n)
            total += n
            got += n
            print("  %s: %d records" % (w.name, total), file=sys.stderr)
            m = re.search(rb"<resumptionToken[^>]*>([^<]+)</resumptionToken>", body)
            url = ("%s?verb=ListRecords&resumptionToken=%s" % (base, urllib.parse.quote(m.group(1).decode()))) if m else None
            time.sleep(PAUSE)


def h_hal(out, mx):
    w = Writer(out, "hal-dc", "Etalab Licence Ouverte (HAL metadata)", "oai",
               "HAL OAI-PMH, oai_dc")
    oai(w, "https://api.archives-ouvertes.fr/oai/hal/", "oai_dc", mx, count_re=rb"<record>|<record ")


def h_staedel(out, mx):
    w = Writer(out, "staedel-lido", "CC0 1.0 (Städel Museum)", "oai-lido",
               "Städel OAI-PMH, lido, sets scope:major and scope:graphics")
    oai(w, "https://sammlung.staedelmuseum.de/api/oai", "lido", mx, sets=("scope:major", "scope:graphics"),
        count_re=rb"<record>|<record ", per_set=mx // 2)


def h_museum_digital(out, mx):
    w = Writer(out, "museum-digital-lido", "CC0 1.0 per record (museum-digital)", "oai-lido",
               "museum-digital OAI-PMH, lido: hessen, westfalen, global")
    for inst in ["hessen", "westfalen", "global"]:
        base = "https://%s.museum-digital.%s/oai" % (inst, "org" if inst == "global" else "de")
        before = w.records
        oai(w, base, "lido", w.records + mx // 3, count_re=rb"<record>|<record ")
        print("  %s: +%d" % (inst, w.records - before), file=sys.stderr)


def h_ycba(out, mx):
    w = Writer(out, "ycba-lido", "YCBA Open Data terms (attribution required)", "oai-lido",
               "Yale Center for British Art OAI-PMH, lido. Data Source: Yale Center for British Art")
    oai(w, "https://harvester-bl.britishart.yale.edu/oaicatmuseum/OAIHandler", "lido", mx,
        count_re=rb"<record>|<record ")


# --- IIIF ------------------------------------------------------------------

def manifests_in(coll, limit, depth=0):
    """Manifest URLs under a IIIF collection (v2 or v3), breadth first."""
    found, queue = [], [coll]
    while queue and len(found) < limit:
        u = queue.pop(0)
        try:
            d = json.loads(fetch(u))
        except Exception as e:
            print("  skip", u, e, file=sys.stderr)
            continue
        items = d.get("items") or (d.get("manifests", []) + d.get("collections", [])) or d.get("members", [])
        for it in items:
            t = it.get("type") or it.get("@type", "")
            i = it.get("id") or it.get("@id")
            if "Manifest" in t:
                found.append(i)
            elif "Collection" in t:
                queue.append(i)
        time.sleep(PAUSE)
    return found[:limit]


IIIF_COLLECTIONS = [
    ("bodleian", "https://iiif.bodleian.ox.ac.uk/iiif/collection/top", "Bodleian Libraries (CC-BY-NC metadata)"),
    ("wellcome", "https://iiif.wellcomecollection.org/presentation/v3/collections/genres", "Wellcome Collection (CC0 metadata)"),
]

COOKBOOK = ["0001-mvm-image", "0002-mvm-audio", "0003-mvm-video", "0004-canvas-size", "0005-image-service",
            "0006-text-language", "0007-string-formats", "0008-rights", "0009-book-1", "0010-book-2-viewing-direction",
            "0011-book-3-behavior", "0013-placeholderCanvas", "0014-accompanyingcanvas", "0015-start", "0017-transcription-av",
            "0019-html-in-annotations", "0021-tagging", "0024-book-4-toc", "0026-toc-opera", "0029-metadata-anywhere",
            "0030-multi-volume", "0031-bound-multivolume", "0032-collection", "0035-foldouts", "0036-composition-from-multiple-images",
            "0040-image-rotation-service", "0046-rendering", "0047-homepage", "0053-seeAlso", "0057-publisher",
            "0064-opera-one-canvas", "0068-newspaper", "0117-add-image-thumbnail", "0118-multivalue",
            "0135-annotating-point-in-canvas", "0139-geolocate-canvas-fragment", "0154-geo-extension",
            "0229-behavior-ranges", "0230-navdate", "0234-provider", "0258-tagging-external-resource",
            "0261-non-rectangular-commenting", "0266-full-canvas-annotation", "0299-region",
            "0306-linking-annotations-to-manifests", "0309-annotation-collection", "0318-navPlace-navDate",
            "0326-annotating-image-layer"]


def h_iiif(out, mx):
    w = Writer(out, "iiif-manifests", "per institution (see note)", "iiif",
               "; ".join(l for _, _, l in IIIF_COLLECTIONS) + "; IIIF Cookbook (CC-BY 4.0)")
    urls = ["https://iiif.io/api/cookbook/recipe/%s/manifest.json" % r for r in COOKBOOK]
    for _, c, _ in IIIF_COLLECTIONS:
        urls += manifests_in(c, (mx - len(COOKBOOK)) // len(IIIF_COLLECTIONS))
    for u in urls[:mx]:
        try:
            body = fetch(u)
        except Exception as e:
            print("  skip", u, e, file=sys.stderr)
            continue
        w.page(u, body, 1, "json")
        time.sleep(PAUSE / 2)
    print("  iiif: %d manifests" % w.records, file=sys.stderr)


SOURCES = {
    "bnf-intermarc-bib": (h_bnf_intermarc, 6000),
    "bnf-unimarc-bib": (h_bnf_unimarc, 2500),
    "bnf-intermarc-aut": (h_bnf_aut, 2500),
    "loc-marc21": (h_loc_marc, 4000),
    "loc-mods": (h_loc_mods, 1500),
    "dnb-marc21": (h_dnb, 3000),
    "hal-dc": (h_hal, 3000),
    "staedel-lido": (h_staedel, 1500),
    "museum-digital-lido": (h_museum_digital, 1500),
    "ycba-lido": (h_ycba, 1000),
    "iiif-manifests": (h_iiif, 400),
}


def main(argv):
    out = "target/corpora"
    mx = None
    if "--out" in argv:
        out = argv[argv.index("--out") + 1]
    if "--max" in argv:
        mx = int(argv[argv.index("--max") + 1])
    names = list(SOURCES) if argv[0] == "all" else [argv[0]]
    for n in names:
        f, default = SOURCES[n]
        print("harvesting", n, file=sys.stderr)
        f(out, mx or default)


if __name__ == "__main__":
    main(sys.argv[1:])
