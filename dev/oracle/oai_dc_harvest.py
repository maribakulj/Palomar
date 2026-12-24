"""Fetch, for every record of an OAI-PMH LIDO corpus, the same record in
the provider's own oai_dc (GetRecord), one file per record.

    python3 -I oai_dc_harvest.py <corpus-dir> <oai-base-url> <out-dir>
"""
import glob, os, re, sys, time, urllib.parse, urllib.request
corpus, base, out = sys.argv[1], sys.argv[2], sys.argv[3]
ids = []
for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
    ids += re.findall(r"<header>\s*<identifier>([^<]+)</identifier>", open(f, encoding="utf-8").read())
ids = list(dict.fromkeys(ids))
print(len(ids), "ids", flush=True)
os.makedirs(out, exist_ok=True)
for n, i in enumerate(ids):
    path = os.path.join(out, "rec-%05d.xml" % n)
    if os.path.exists(path):
        continue
    url = base + "?" + urllib.parse.urlencode({"verb": "GetRecord", "metadataPrefix": "oai_dc", "identifier": i})
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "schema-fetch/1.0"})
            data = urllib.request.urlopen(req, timeout=120).read()
            if b"<GetRecord>" not in data and b"idDoesNotExist" not in data:
                raise ValueError("no record")
            open(path, "wb").write(data)
            break
        except Exception as e:
            print("retry", n, e, flush=True)
            time.sleep(10 * (attempt + 1))
    time.sleep(0.5)
print("done", flush=True)
