#!/usr/bin/env python3
"""Fetch, from the BnF SRU, the UNIMARC and Dublin Core of every INTERMARC record of a corpus directory.

  python3 -I fetch.py <corpus-dir with *.xml>[,<another>…] <out-dir> [--watch SECONDS]

One request at a time, 50 ids per query. Resumable: a batch already written is skipped, and an id is only
asked again if no batch holds it. Writes <out>/<schema>/batch-<sha1>.xml, never into the repository."""
import hashlib, os, re, sys, time, urllib.parse, urllib.request
SCHEMAS = {"um": "unimarcxchange", "dc": "dublincore"}
ID = re.compile(rb'<mxc:record\b[^>]*\bid="(ark:/12148/cb[0-9a-z]+)"')
BASE = "https://catalogue.bnf.fr/api/SRU?"

def ids_of(d):
    seen = {}
    for f in sorted(os.listdir(d)):
        if f.endswith(".xml"):
            for m in ID.finditer(open(os.path.join(d, f), "rb").read()):
                seen.setdefault(m.group(1).decode())
    return list(seen)

def get(ids, schema):
    q = " or ".join('bib.persistentid all "%s"' % i for i in ids)
    url = BASE + urllib.parse.urlencode({"version": "1.2", "operation": "searchRetrieve", "query": q,
                                         "recordSchema": schema, "maximumRecords": len(ids)})
    for a in range(15):
        try:
            r = urllib.request.Request(url, headers={"User-Agent": "schema-fetch/1.0"})
            d = urllib.request.urlopen(r, timeout=120).read()
            if b"searchRetrieveResponse" in d[:900] and d.rstrip().endswith(b"searchRetrieveResponse>"):
                return d
            raise ValueError(d[:200])
        except Exception as e:  # resets are frequent: retry, slower each time
            print("  retry", a, type(e).__name__, str(e)[:100], flush=True)
            time.sleep(min(3 + 2 * a, 20))

def run(corpus, out):
    want = list(dict.fromkeys(i for d in corpus.split(",") for i in ids_of(d)))
    for k, schema in SCHEMAS.items():
        dd = os.path.join(out, k); os.makedirs(dd, exist_ok=True)
        asked = os.path.join(dd, "asked.txt")
        done = set(open(asked).read().split()) if os.path.exists(asked) else set()
        todo = [i for i in want if i not in done]
        for n in range(0, len(todo), 50):
            b = todo[n:n + 50]
            d = get(b, schema)
            if d is None:
                print(schema, "gave up on a batch", flush=True); continue
            name = "batch-%s.xml" % hashlib.sha1(" ".join(b).encode()).hexdigest()[:12]
            with open(os.path.join(dd, name + ".part"), "wb") as f: f.write(d)
            os.rename(os.path.join(dd, name + ".part"), os.path.join(dd, name))
            with open(asked, "a") as f: f.write("\n".join(b) + "\n")
            print(schema, name, len(b), "asked", d.count(b"<srw:recordData"), "received", flush=True)
            time.sleep(1.5)
    return len(want)

if __name__ == "__main__":
    corpus, out = sys.argv[1:3]
    every = int(sys.argv[sys.argv.index("--watch") + 1]) if "--watch" in sys.argv else 0
    while True:
        print("ids:", run(corpus, out), flush=True)
        if not every: break
        time.sleep(every)
