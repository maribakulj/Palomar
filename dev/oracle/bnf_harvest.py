"""Fetch, for every record of the BnF corpora, the BnF's own DC, INTERMARC
and UNIMARC of the same record (catalogue SRU, by ARK), 50 records a request."""
import glob, os, re, sys, time, urllib.parse, urllib.request
out = sys.argv[1]
ids = []
for corpus in sys.argv[2:]:
    for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
        ids += re.findall(r'id="(ark:/12148/cb\w+)"', open(f, encoding="utf-8").read())
ids = list(dict.fromkeys(ids))
print(len(ids), "ids", flush=True)
for schema in ["dublincore", "intermarcxchange", "unimarcxchange"]:
    d = os.path.join(out, schema); os.makedirs(d, exist_ok=True)
    for b in range(0, len(ids), 50):
        path = os.path.join(d, "batch-%04d.xml" % (b // 50))
        if os.path.exists(path): continue
        q = " or ".join('bib.persistentid all "%s"' % i for i in ids[b:b + 50])
        url = "https://catalogue.bnf.fr/api/SRU?" + urllib.parse.urlencode(
            {"version": "1.2", "operation": "searchRetrieve", "query": q, "recordSchema": schema, "maximumRecords": "100"})
        for attempt in range(4):
            try:
                req = urllib.request.Request(url, headers={"User-Agent": "schema-fetch/1.0"})
                data = urllib.request.urlopen(req, timeout=120).read()
                if b"searchRetrieveResponse" not in data[:600]: raise ValueError("not SRU")
                open(path, "wb").write(data); break
            except Exception as e:
                print("retry", schema, b, e, flush=True); time.sleep(10 * (attempt + 1))
        time.sleep(5)
    print(schema, "done", flush=True)
