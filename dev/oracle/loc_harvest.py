"""Fetch, for every record of a LoC corpus, the LoC's own MARCXML, MODS and
DC of the same record (lx2 SRU, by rec.id), 10 records a request."""
import glob, os, re, sys, time, urllib.parse, urllib.request
corpus, out = sys.argv[1], sys.argv[2]
ids = []
for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
    s = open(f, encoding="utf-8").read()
    ids += re.findall(r'<(?:\w+:)?controlfield tag="001">([^<]+)<', s)
    ids += re.findall(r'<(?:\w+:)?recordIdentifier[^>]*>\s*([^<\s]+)\s*<', s)
ids = list(dict.fromkeys(i.strip() for i in ids))
print(len(ids), "ids", flush=True)
for schema in ["marcxml", "mods", "dc"]:
    d = os.path.join(out, schema); os.makedirs(d, exist_ok=True)
    for b in range(0, len(ids), 10):
        path = os.path.join(d, "batch-%04d.xml" % (b // 10))
        if os.path.exists(path): continue
        q = " or ".join("rec.id=%s" % i for i in ids[b:b + 10])
        url = "https://lx2.loc.gov/sru/lcdb?" + urllib.parse.urlencode(
            {"version": "1.1", "operation": "searchRetrieve", "query": q, "recordSchema": schema, "maximumRecords": "50"})
        for attempt in range(4):
            try:
                req = urllib.request.Request(url, headers={"User-Agent": "schema-fetch/1.0"})
                data = urllib.request.urlopen(req, timeout=120).read()
                if b"searchRetrieveResponse" not in data[:400]: raise ValueError("not SRU")
                open(path, "wb").write(data); break
            except Exception as e:
                print("retry", schema, b, e, flush=True); time.sleep(10 * (attempt + 1))
        time.sleep(2)
    print(schema, "done", flush=True)
