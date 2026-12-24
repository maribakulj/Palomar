"""Fetch, for every record of the museum-digital LIDO corpus, museum-digital's
own JSON of the same object (json/object API), one object a request."""
import glob, json, os, re, sys, time, urllib.request
corpus, out = sys.argv[1], sys.argv[2]
urls = []
for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
    s = open(f, encoding="utf-8").read()
    for rec in re.findall(r"<lido:lido\b.*?</lido:lido>", s, re.S):
        # the record's own link: the first object URL of a record may be
        # another object's (a related object, a series)
        m = re.search(r"<lido:recordInfoLink[^>]*>\s*(https?://[\w.-]+\.museum-digital\.(?:de|org)/object/\d+)\s*<", rec)
        if m: urls.append(m.group(1))
urls = list(dict.fromkeys(urls))
print(len(urls), "objects", flush=True)
os.makedirs(out, exist_ok=True)
for u in urls:
    host, oid = u.split("/")[2], u.rsplit("/", 1)[1]
    path = os.path.join(out, "%s-%s.json" % (host.split(".")[0], oid))
    if os.path.exists(path): continue
    api = u.replace("/object/", "/json/object/")
    for attempt in range(4):
        try:
            req = urllib.request.Request(api, headers={"User-Agent": "schema-fetch/1.0", "Accept": "application/json"})
            data = urllib.request.urlopen(req, timeout=90).read()
            json.loads(data); open(path, "wb").write(data); break
        except Exception as e:
            print("retry", api, e, flush=True); time.sleep(10 * (attempt + 1))
    time.sleep(1.5)
print("done", flush=True)
