"""Fetch, for every record of the DNB corpora (MARC21, and for the V13 lot
MODS and oai_dc), the DNB's own MARC 21, MODS, DC and RDF of the same record
(SRU, by IDN), 40 records a request.

    python3 -I dev/oracle/dnb_harvest.py <corpus> <out> [<corpus> ...]"""
import glob, os, re, sys, time, urllib.parse, urllib.request
corpus, out = sys.argv[1], sys.argv[2]
ids = []
# the IDN of each record: a MARC 21 record's 001, a MODS record's DNB
# recordIdentifier, an oai_dc record's OAI identifier; further corpora
# may follow the output directory
for c in [corpus] + sys.argv[3:]:
    for f in sorted(glob.glob(os.path.join(c, "page-*.xml"))):
        body = open(f, encoding="utf-8").read()
        ids += re.findall(r'<(?:marc:)?controlfield tag="001">([^<]+)<', body)
        ids += re.findall(r'<(?:mods:)?recordIdentifier source="dnb">(\w+)<', body)
        ids += re.findall(r'<identifier>oai:dnb\.de/dnb/(\w+)</identifier>', body)
ids = list(dict.fromkeys(i.strip() for i in ids))
print(len(ids), "ids", flush=True)
for schema in ["MARC21-xml", "RDFxml", "mods-xml", "oai_dc"]:
    d = os.path.join(out, schema); os.makedirs(d, exist_ok=True)
    for b in range(0, len(ids), 40):
        path = os.path.join(d, "batch-%04d.xml" % (b // 40))
        if os.path.exists(path): continue
        q = " or ".join("idn=%s" % i for i in ids[b:b + 40])
        url = "https://services.dnb.de/sru/dnb?" + urllib.parse.urlencode(
            {"version": "1.1", "operation": "searchRetrieve", "query": q, "recordSchema": schema, "maximumRecords": "100"})
        for attempt in range(4):
            try:
                req = urllib.request.Request(url, headers={"User-Agent": "schema-fetch/1.0"})
                data = urllib.request.urlopen(req, timeout=90).read()
                open(path, "wb").write(data); break
            except Exception as e:
                print("retry", schema, b, e, flush=True); time.sleep(5 * (attempt + 1))
        time.sleep(3)
    print(schema, "done", flush=True)
