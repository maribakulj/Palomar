"""Draw a control sample (V9, then V10): records taken at random from each institution's
catalogue, frozen before any correction, read only by the final campaign.

    python3 -I dev/control/sample.py <source> <n> <seed> <out-dir>

Sources: loc (MARC 21, Library of Congress), dnb (MARC 21, DNB), bnf
(INTERMARC, BnF), hal (oai_dc, HAL), staedel, md (museum-digital), ycba
(LIDO); for the V13 lot, bnfu (UNIMARC, BnF), dnbmods (MODS, DNB), dnbdc
(oai_dc, DNB) and iiif (IIIF Presentation 3 manifests, Wellcome Collection).

How a record is drawn:

- SRU catalogues (loc, dnb, bnf): a year is drawn with a weight equal to
  the number of records the catalogue gives for it (1600 to 2025, counted
  first), then a position at random among the first records of that year
  (the catalogue serves no deeper: 10,000 at the LoC, 5,000 at the DNB and
  the BnF), and the record at that position is fetched alone.
- HAL: a deposit number (docid) at random below 6,000,000, resolved by the
  search API to its identifier and version; a missing number is drawn again.
- Städel and YCBA: one identifier at random from the provider's whole
  OAI-PMH identifier list, walked first.
- museum-digital: a rank at random, without replacement, over the three
  instances' lists together (each list's resumption token is a rank), then
  the record at that rank, fetched by GetRecord. Object numbers are sparse
  and not monotonic, so a number below a probed highest would not be a
  uniform draw.

Each record is written alone as page-NNNN.xml, as the provider served it,
and manifest.json records the seed, the draw (year and position, day, or
number), the URL and the page's SHA-256. The same seed gives the same draws,
not the same records, since a catalogue changes. A generic User-Agent, one
request at a time, a pause between two.
"""
import datetime
import hashlib
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

UA = "schema-fetch/1.0"
# the sample's name in its manifest (CONTROL_LABEL; the V9 sample had none)
LABEL = os.environ.get("CONTROL_LABEL", "V9 control sample")
PAUSE = 1.0


def fetch(url, tries=5, timeout=120):
    delay = 5
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.read()
        except (urllib.error.URLError, TimeoutError, ConnectionError, OSError) as e:
            if getattr(e, "code", None) in (400, 401, 403, 404, 410) or i == tries - 1:
                raise
            time.sleep(delay)
            delay *= 2


class Writer:
    def __init__(self, out, source, fmt, licence, note, seed):
        self.dir = out
        os.makedirs(out, exist_ok=True)
        self.meta = {"source": source, "format": fmt, "licence": licence, "note": note,
                     "control": True, "seed": seed, "pages": []}

    def page(self, url, body, draw, ext="xml"):
        fn = "page-%04d.%s" % (len(self.meta["pages"]) + 1, ext)
        with open(os.path.join(self.dir, fn), "wb") as f:
            f.write(body)
        self.meta["pages"].append({"file": fn, "url": url, "records": 1, "draw": draw,
                                   "sha256": hashlib.sha256(body).hexdigest()})
        self.flush()

    def flush(self):
        self.meta["records"] = len(self.meta["pages"])
        self.meta["harvested"] = datetime.datetime.now(datetime.timezone.utc).isoformat()
        with open(os.path.join(self.dir, "manifest.json"), "w") as f:
            json.dump(self.meta, f, indent=1)


# --- SRU catalogues ----------------------------------------------------------

SRU = {
    "loc": {"base": "https://lx2.loc.gov/sru/lcdb", "version": "1.1", "schema": "marcxml",
            "year": "dc.date=%d", "count": rb"<zs:numberOfRecords>(\d+)", "record": rb"<zs:record>",
            "cap": 10000, "fmt": "marc21", "licence": "Public domain (Library of Congress)",
            "name": "loc-marc21"},
    "dnb": {"base": "https://services.dnb.de/sru/dnb", "version": "1.1", "schema": "MARC21-xml",
            "year": "jhr=%d", "count": rb"<numberOfRecords>(\d+)", "record": rb"<record><recordSchema>",
            "cap": 5000, "fmt": "marc21", "licence": "CC0 1.0 (Deutsche Nationalbibliothek)",
            "name": "dnb-marc21"},
    "bnf": {"base": "https://catalogue.bnf.fr/api/SRU", "version": "1.2", "schema": "intermarcxchange",
            "year": 'bib.date all "%d"', "count": rb"numberOfRecords>(\d+)", "record": rb"<srw:record>",
            "cap": 5000, "fmt": "intermarc", "licence": "Licence Ouverte / Open Licence 2.0 (BnF)",
            "name": "bnf-intermarc-bib"},
    # the V13 lot: the BnF's UNIMARC, and the DNB's MODS, drawn as above
    "bnfu": {"base": "https://catalogue.bnf.fr/api/SRU", "version": "1.2", "schema": "unimarcxchange",
             "year": 'bib.date all "%d"', "count": rb"numberOfRecords>(\d+)", "record": rb"<srw:record>",
             "cap": 5000, "fmt": "unimarc", "licence": "Licence Ouverte / Open Licence 2.0 (BnF)",
             "name": "bnf-unimarc-bib"},
    "dnbmods": {"base": "https://services.dnb.de/sru/dnb", "version": "1.1", "schema": "mods-xml",
                "year": "jhr=%d", "count": rb"<numberOfRecords>(\d+)", "record": rb"<record><recordSchema>",
                "cap": 5000, "fmt": "mods", "licence": "CC0 1.0 (Deutsche Nationalbibliothek)",
                "name": "dnb-mods"},
}
YEARS = range(1600, 2026)


def sru_url(c, query, maximum, start=1, schema=None):
    return "%s?version=%s&operation=searchRetrieve&query=%s&recordSchema=%s&maximumRecords=%d&startRecord=%d" % (
        c["base"], c["version"], urllib.parse.quote(query), schema or c["schema"], maximum, start)


def year_counts(c, cache):
    if os.path.exists(cache):
        return {int(k): v for k, v in json.load(open(cache)).items()}
    counts = {}
    for y in YEARS:
        body = fetch(sru_url(c, c["year"] % y, 0))
        m = re.search(c["count"], body)
        counts[y] = int(m.group(1)) if m else 0
        time.sleep(PAUSE / 2)
    json.dump(counts, open(cache, "w"))
    return counts


def sample_sru(key, n, seed, out):
    c = SRU[key]
    rng = random.Random(seed)
    w = Writer(out, c["name"], c["fmt"], c["licence"],
               LABEL + ": year weighted by its count, then a random position", seed)
    counts = year_counts(c, os.path.join(out, "year-counts.json"))
    years = [y for y in YEARS if counts[y] > 0]
    weights = [counts[y] for y in years]
    while len(w.meta["pages"]) < n:
        y = rng.choices(years, weights)[0]
        pos = rng.randint(1, min(counts[y], c["cap"]))
        url = sru_url(c, c["year"] % y, 1, pos)
        try:
            body = fetch(url)
        except Exception as e:
            print("  skip", y, pos, e, file=sys.stderr)
            continue
        if len(re.findall(c["record"], body)) != 1:
            print("  no record", y, pos, file=sys.stderr)
            continue
        if re.search(rb"<(?:\w+:)?diagnostic\b", body):
            # the catalogue's diagnostic in the record's place (the BnF's
            # "erreur de traitement", info:srw/diagnostic/1/131): no record
            print("  diagnostic", y, pos, file=sys.stderr)
            continue
        w.page(url, body, {"year": y, "position": pos})
        print("  %s %d/%d" % (key, len(w.meta["pages"]), n), file=sys.stderr)
        time.sleep(PAUSE)


# --- OAI-PMH -----------------------------------------------------------------

def oai_ids(base, prefix, frm, until):
    url = "%s?verb=ListIdentifiers&metadataPrefix=%s&from=%s&until=%s" % (base, prefix, frm, until)
    body = fetch(url)
    return re.findall(rb"<header(?![^>]*deleted)[^>]*>\s*<identifier>([^<]+)</identifier>", body)


def get_record(base, prefix, ident):
    url = "%s?verb=GetRecord&metadataPrefix=%s&identifier=%s" % (base, prefix, urllib.parse.quote(ident))
    body = fetch(url)
    ok = re.search(rb"<GetRecord[\s>]", body) and not re.search(rb'<header[^>]*status="deleted"', body[:3000])
    return url, (body if ok else None)


def sample_hal(n, seed, out):
    rng = random.Random(seed)
    w = Writer(out, "hal-dc", "oai", "Etalab Licence Ouverte (HAL metadata)",
               LABEL + ": a random deposit number, then its record", seed)
    base = "https://api.archives-ouvertes.fr/oai/hal/"
    while len(w.meta["pages"]) < n:
        docid = rng.randint(1, 6000000)
        try:
            d = json.loads(fetch("https://api.archives-ouvertes.fr/search/?q=docid:%d&rows=1&fl=halId_s,version_i&wt=json" % docid))
            docs = d["response"]["docs"]
            time.sleep(PAUSE / 2)
            if not docs:
                continue
            ident = "oai:HAL:%sv%d" % (docs[0]["halId_s"], docs[0]["version_i"])
            url, body = get_record(base, "oai_dc", ident)
        except Exception as e:
            print("  skip", docid, e, file=sys.stderr)
            continue
        if body:
            w.page(url, body, {"docid": docid, "identifier": ident})
            print("  hal %d/%d" % (len(w.meta["pages"]), n), file=sys.stderr)
        time.sleep(PAUSE)


def all_ids(base, prefix, cache):
    """Every identifier of the instance's list, not deleted. The list is
    checkpointed after each page (`<cache>.partial`: the identifiers so far
    and the next URL), so that a run stopped part way resumes there."""
    if os.path.exists(cache):
        return json.load(open(cache))
    partial = cache + ".partial"
    if os.path.exists(partial):
        st = json.load(open(partial))
        ids, url = st["ids"], st["url"]
        print("  resumed at %d" % len(ids), file=sys.stderr)
    else:
        ids, url = [], "%s?verb=ListIdentifiers&metadataPrefix=%s" % (base, prefix)
    while url:
        body = fetch(url)
        ids += [i.decode() for i in re.findall(rb"<header(?![^>]*deleted)[^>]*>\s*<identifier>([^<]+)</identifier>", body)]
        t = re.search(rb"<resumptionToken[^>]*>([^<]+)</resumptionToken>", body)
        url = ("%s?verb=ListIdentifiers&resumptionToken=%s" % (base, urllib.parse.quote(t.group(1).decode()))) if t else None
        json.dump({"ids": ids, "url": url}, open(partial + ".tmp", "w"))
        os.replace(partial + ".tmp", partial)
        print("  listed %d" % len(ids), file=sys.stderr)
        time.sleep(PAUSE)
    json.dump(ids, open(cache, "w"))
    os.remove(partial)
    return ids


def sample_from_list(name, base, prefix, fmt, licence, n, seed, out):
    rng = random.Random(seed)
    w = Writer(out, name, fmt, licence, LABEL + ": random identifiers from the whole list", seed)
    ids = all_ids(base, prefix, os.path.join(out, "identifiers.json"))
    w.meta["listed"] = len(ids)
    for ident in rng.sample(ids, min(len(ids), 3 * n)):
        if len(w.meta["pages"]) >= n:
            break
        try:
            url, body = get_record(base, prefix, ident)
        except Exception as e:
            print("  skip", ident, e, file=sys.stderr)
            continue
        if body:
            w.page(url, body, {"identifier": ident})
            print("  %s %d/%d" % (name, len(w.meta["pages"]), n), file=sys.stderr)
        time.sleep(PAUSE)


def list_size(base, prefix):
    """The number of records the instance lists (`completeListSize`)."""
    body = fetch("%s?verb=ListIdentifiers&metadataPrefix=%s" % (base, prefix))
    m = re.search(rb'completeListSize="(\d+)"', body)
    return int(m.group(1)) if m else 0


def identifier_at(base, prefix, k):
    """The identifier at rank `k` of the instance's list: its resumption
    token is the rank itself (`{"format": prefix, "offset": k}`)."""
    token = json.dumps({"format": prefix, "offset": k}, separators=(",", ":"))
    body = fetch("%s?verb=ListIdentifiers&resumptionToken=%s" % (base, urllib.parse.quote(token)))
    m = re.search(rb"<identifier>([^<]+)</identifier>", body)
    return m.group(1).decode("utf-8") if m else None


def sample_by_rank(name, bases, prefix, fmt, licence, n, seed, out):
    """Records drawn without replacement, uniformly over the union of the
    instances' lists: a rank at random over their total size, then the
    record at that rank of its instance's list."""
    rng = random.Random(seed)
    w = Writer(out, name, fmt, licence, LABEL + ": a random rank in the instances' lists, then its record", seed)
    sizes = {b: list_size(b, prefix) for b in bases}
    w.meta["listed"] = sizes
    total = sum(sizes.values())
    for r in rng.sample(range(total), min(total, 3 * n)):
        if len(w.meta["pages"]) >= n:
            break
        for base in bases:
            if r < sizes[base]:
                break
            r -= sizes[base]
        try:
            ident = identifier_at(base, prefix, r)
            url, body = get_record(base, prefix, ident) if ident else (None, None)
        except Exception as e:
            print("  skip", base, r, e, file=sys.stderr)
            continue
        if body:
            w.page(url, body, {"base": base, "rank": r, "identifier": ident})
            print("  %s %d/%d" % (name, len(w.meta["pages"]), n), file=sys.stderr)
        time.sleep(PAUSE)


def sample_dnb_dc(n, seed, out):
    """The DNB's Dublin Core over OAI-PMH (V13 lot): a day at random,
    uniform over 2005-2025, then one record at random among those its
    ListRecords serves first for that day (one page). Days are not
    weighted by their size, and only a day's first page is drawn from:
    both biases are the draw's, stated in its manifest."""
    rng = random.Random(seed)
    base = "https://services.dnb.de/oai/repository"
    w = Writer(out, "dnb-dc", "oai", "CC0 1.0 (Deutsche Nationalbibliothek)",
               LABEL + ": a day at random (2005-2025, unweighted), then a record at random of its first ListRecords page", seed)
    start = datetime.date(2005, 1, 1).toordinal()
    end = datetime.date(2025, 12, 31).toordinal()
    while len(w.meta["pages"]) < n:
        day = datetime.date.fromordinal(rng.randint(start, end)).isoformat()
        try:
            body = fetch("%s?verb=ListIdentifiers&metadataPrefix=oai_dc&set=dnb&from=%s&until=%s" % (base, day, day))
            ids = [i.decode() for i in re.findall(rb"<header(?![^>]*deleted)[^>]*>\s*<identifier>([^<]+)</identifier>", body)]
            time.sleep(PAUSE / 2)
            if not ids:
                continue
            k = rng.randrange(len(ids))
            url, rec = get_record(base, "oai_dc", ids[k])
        except Exception as e:
            print("  skip", day, e, file=sys.stderr)
            continue
        if rec:
            w.page(url, rec, {"day": day, "listed": len(ids), "index": k, "identifier": ids[k]})
            print("  dnb-dc %d/%d" % (len(w.meta["pages"]), n), file=sys.stderr)
        time.sleep(PAUSE)


WELLCOME = "https://api.wellcomecollection.org/catalogue/v2/works?items.locations.locationType=iiif-presentation"


def sample_iiif(n, seed, out):
    """IIIF Presentation 3 manifests (V13 lot), the Wellcome Collection's,
    drawn as the SRU catalogues are: a year of production weighted by the
    number of works with a manifest the catalogue API gives for it
    (1500-2025, counted first), then a position at random among the first
    10,000 of that year (the API serves no deeper), and that work's
    manifest, in Presentation 3. A work of no production date is never
    drawn: the draw's bias, stated in its manifest."""
    rng = random.Random(seed)
    w = Writer(out, "iiif-wellcome", "iiif", "CC0 1.0 (Wellcome Collection metadata)",
               LABEL + ": a year of production weighted by its count of works with a manifest, then a random position; works of no date never drawn", seed)
    q = lambda y: "%s&production.dates.from=%d-01-01&production.dates.to=%d-12-31" % (WELLCOME, y, y)
    cache = os.path.join(out, "year-counts.json")
    if os.path.exists(cache):
        counts = {int(k): v for k, v in json.load(open(cache)).items()}
    else:
        counts = {}
        for y in range(1500, 2026):
            counts[y] = json.loads(fetch(q(y) + "&pageSize=1")).get("totalResults", 0)
            time.sleep(PAUSE / 2)
        json.dump(counts, open(cache, "w"))
    years = [y for y in sorted(counts) if counts[y] > 0]
    seen = set()
    while len(w.meta["pages"]) < n:
        y = rng.choices(years, [counts[y] for y in years])[0]
        pos = rng.randint(1, min(counts[y], 10000))
        try:
            d = json.loads(fetch(q(y) + "&include=items&pageSize=1&page=%d" % pos))
            urls = [l.get("url") for r in d.get("results", []) for it in r.get("items", [])
                    for l in it.get("locations", []) if (l.get("locationType") or {}).get("id") == "iiif-presentation"]
            if not urls or urls[0] in seen:
                continue
            url = re.sub(r"/presentation/v2/", "/presentation/v3/", urls[0])
            body = fetch(url)
            m = json.loads(body)
        except Exception as e:
            print("  skip", y, pos, e, file=sys.stderr)
            continue
        if "presentation/3" not in json.dumps(m.get("@context")) or m.get("type") != "Manifest":
            print("  not a Presentation 3 manifest", url, file=sys.stderr)
            continue
        seen.add(urls[0])
        w.page(url, body, {"year": y, "position": pos}, "json")
        print("  iiif %d/%d" % (len(w.meta["pages"]), n), file=sys.stderr)
        time.sleep(PAUSE)


MD = ["https://hessen.museum-digital.de/oai", "https://westfalen.museum-digital.de/oai",
      "https://global.museum-digital.org/oai"]
YCBA = "https://harvester-bl.britishart.yale.edu/oaicatmuseum/OAIHandler"


def main():
    source, n, seed, out = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4]
    if source in SRU:
        sample_sru(source, n, seed, out)
    elif source == "hal":
        sample_hal(n, seed, out)
    elif source == "dnbdc":
        sample_dnb_dc(n, seed, out)
    elif source == "iiif":
        sample_iiif(n, seed, out)
    elif source == "staedel":
        sample_from_list("staedel-lido", "https://sammlung.staedelmuseum.de/api/oai", "lido", "oai-lido",
                         "CC0 1.0 (Städel Museum)", n, seed, out)
    elif source == "ycba":
        sample_from_list("ycba-lido", YCBA, "lido", "oai-lido",
                         "YCBA Open Data terms (attribution required)", n, seed, out)
    elif source == "md":
        sample_by_rank("museum-digital-lido", MD, "lido", "oai-lido", "CC0 1.0 per record (museum-digital)",
                       n, seed, out)
    else:
        sys.exit("unknown source " + source)


if __name__ == "__main__":
    main()
