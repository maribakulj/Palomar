"""Fetch, for every record of the HAL oai_dc corpus, HAL's own structured
record of the same deposit (search API, all fields), 50 deposits a request."""
import glob, json, os, re, sys, time, urllib.parse, urllib.request
corpus, out = sys.argv[1], sys.argv[2]
ids = []
for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
    ids += re.findall(r'<identifier>oai:HAL:([^<]+?)(?:v\d+)?</identifier>', open(f, encoding="utf-8").read())
ids = list(dict.fromkeys(ids))
print(len(ids), "ids", flush=True)
os.makedirs(out, exist_ok=True)
for b in range(0, len(ids), 50):
    path = os.path.join(out, "batch-%04d.json" % (b // 50))
    if os.path.exists(path): continue
    q = "halId_s:(%s)" % " OR ".join('"%s"' % i for i in ids[b:b + 50])
    url = "https://api.archives-ouvertes.fr/search/?" + urllib.parse.urlencode({"q": q, "fl": "*", "rows": "100", "wt": "json"})
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "schema-fetch/1.0"})
            data = urllib.request.urlopen(req, timeout=120).read()
            json.loads(data); open(path, "wb").write(data); break
        except Exception as e:
            print("retry", b, e, flush=True); time.sleep(10 * (attempt + 1))
    time.sleep(2)
print("done", flush=True)
