#!/usr/bin/env python3
"""Draw a lot of records at random from the BnF's catalogue, and fetch each one in INTERMARC, UNIMARC and Dublin Core.

  python3 -I draw.py <new-directory> --seed N --exclude PATH [--exclude PATH…] [--per-type 50] [--types a=300,c,e,g,h,i,o,p,r,s,t,v]

--exclude: a file, or a directory of files, that name ARKs already used (earlier lots, the corpora of development); mandatory, so
that nobody forgets it ("none" for no list). The lot is stratified by document type (SRU index bib.doctype): --per-type of each, or the number given with the
type; printed text has more by default, being two thirds of the catalogue (CRITERIA.md says what such a lot can prove).

How a record is drawn. ARKs are numbers: cb, eight digits, a check character. Numbers are drawn uniformly among those the
catalogue gives to its bibliographic records, 200 at a time, and the SRU is asked which exist and are of the type; they are kept in
the order drawn, so that every record of a type has the same chance. For a type too rare for that (fewer than RARE records), a
position in the list of the type is drawn instead.

--plan FILE, in place of --types: a lot for development, broad on purpose (broad.plan): each line is a name, a number of records and a CQL query. A
position is drawn in the list of the query, and some of the records that stand there; neighbours resemble each other, so such a lot finds kinds of
errors and proves no rate.

Writes <dir>/im, um, dc (SRU answers, for convert.py and accept.py), arks.txt (for the next --exclude) and lot.json (seed, date,
queries, size of each type, ARKs). The same seed draws the same numbers; the catalogue changes, so lot.json is what identifies
a lot. One request at a time, a pause after each, a longer one when the server says that it has had too many. Each answer is kept in
<dir>.answers, so that a draw that was cut off goes on where it stopped when the same command is given again; delete it afterwards. It prints counts only: nobody reads a lot before the converter has run on it."""
import argparse, hashlib, json, os, random, re, sys, time, urllib.error, urllib.parse, urllib.request
TYPES = {"a": "printed text", "c": "printed music", "e": "map", "g": "sound recording", "h": "moving images", "i": "still image", "o": "coin, medal, object", "p": "object", "r": "multimedia kit", "s": "electronic resource", "t": "manuscript, archives", "v": "show"}
SCHEMAS = {"im": "intermarcxchange", "um": "unimarcxchange", "dc": "dublincore"}
BASE = "https://catalogue.bnf.fr/api/SRU?"
FIRST, LAST = 30_000_000, 51_000_000     # no bibliographic record was found outside (probes of 50 numbers, 2027-01)
RARE, BATCH, PAUSE, RETRY, TOO_MANY = 100_000, 200, 1.5, 2, 60; KEPT = None
ALPHABET = "0123456789bcdfghjkmnpqrstvwxz"
ARK = re.compile(r"ark:/12148/(cb\d{8}[0-9a-z])")

def check_character(name):
    """The NOID check character, over cb and the eight digits."""
    return ALPHABET[sum(i * (ALPHABET.index(c) if c in ALPHABET else 0) for i, c in enumerate(name, 1)) % len(ALPHABET)]
def ark(number): name = "cb%08d" % number; return name + check_character(name)
def excluded(paths):
    out = set()
    for p in paths:
        if p == "none": continue
        files = [os.path.join(d, f) for d, _, fs in os.walk(p) for f in fs] if os.path.isdir(p) else [p]
        for f in files:
            with open(f, encoding="utf-8", errors="replace") as s: out |= set(ARK.findall(s.read()))
    return out

def ask(query, schema="dublincore", size=1, start=1):
    """One SRU answer. The server resets about one connection in three: try again after two seconds."""
    url = BASE + urllib.parse.urlencode({"version": "1.2", "operation": "searchRetrieve", "query": query, "recordSchema": schema, "maximumRecords": size, "startRecord": start})
    kept = KEPT and os.path.join(KEPT, hashlib.sha256(url.encode()).hexdigest())
    if kept and os.path.exists(kept):
        with open(kept, encoding="utf-8") as f: return f.read()
    for n in range(40):
        try:
            d = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "generic-client/1.0"}), timeout=120).read().decode("utf-8")
            if d.rstrip().endswith("searchRetrieveResponse>") and "numberOfRecords>" in d:
                if kept:
                    with open(kept + ".part", "w", encoding="utf-8") as f: f.write(d)
                    os.replace(kept + ".part", kept)
                time.sleep(PAUSE); return d
        except urllib.error.HTTPError as e:
            if e.code in (429, 503): time.sleep(TOO_MANY)
        except (OSError, UnicodeDecodeError): pass
        time.sleep(RETRY)
    sys.exit("the SRU does not answer: " + query[:120])
def total(answer): return int(re.search(r"numberOfRecords>(\d+)<", answer).group(1))
def found(answer): return re.findall(r"recordIdentifier>\s*ark:/12148/(cb\d{8}[0-9a-z])", answer)
def any_of(arks): return 'bib.persistentid any "%s"' % " ".join("ark:/12148/" + a for a in arks)

def draw(kind, wanted, rng, out, log):
    """ARKs of one document type, in the order drawn."""
    of_kind = 'bib.doctype any "%s"' % kind; size = total(ask(of_kind)); got = []; log.append({"type": kind, "records in the catalogue": size, "queries": []}); said = log[-1]["queries"]
    for _ in range(40 * wanted):
        if len(got) >= min(wanted, size): break
        if size < RARE:
            n = rng.randrange(1, size + 1); said.append("%s, startRecord=%d" % (of_kind, n)); new = found(ask(of_kind, start=n))
        else:
            numbers = [ark(rng.randrange(FIRST, LAST)) for _ in range(BATCH)]; q = "(%s) and %s" % (any_of(numbers), of_kind); said.append(q); there = set(found(ask(q, size=BATCH))); new = [a for a in numbers if a in there]
        got += [a for a in dict.fromkeys(new) if a not in out and a not in got]
    return got[:wanted]
def planned(path):
    with open(path, encoding="utf-8") as f: return [(n, int(k), q) for n, k, q in ([x.strip() for x in l.split("|", 2)] for l in f if l.strip() and l[0] != "#")]
def draw_query(name, wanted, query, rng, out, log):
    """ARKs that a query finds: GROUP of the PAGE records that follow a position drawn."""
    size = total(ask(query)); got = []; log.append({"type": name, "query": query, "records in the catalogue": size, "positions": []})
    for _ in range(3 * wanted // GROUP + 3):
        if len(got) >= min(wanted, size): break
        n = rng.randrange(1, max(1, size - PAGE) + 1); log[-1]["positions"].append(n); new = [a for a in dict.fromkeys(found(ask(query, size=PAGE, start=n))) if a not in out and a not in got]; got += rng.sample(new, min(GROUP, len(new)))
    return got[:wanted]
PAGE, GROUP = 20, 6
RECEIVED = re.compile(r'<(?:\w+:)?record\b[^>]*\bid="ark:/12148/(\w+)"'), re.compile(r"recordIdentifier>\s*ark:/12148/(\w+)")
def fetch(arks, directory):
    """The same records in the three formats. -> {format: number received}"""
    n = {}
    for k, schema in SCHEMAS.items():
        os.makedirs(os.path.join(directory, k)); n[k] = 0
        for i in range(0, len(arks), 50):
            d = ask(any_of(arks[i:i + 50]), schema, 50); n[k] += len(set(RECEIVED[k == "dc"].findall(d)))      # some records are not published in UNIMARC: numberOfRecords counts them all the same
            with open(os.path.join(directory, k, "batch-%03d.xml" % (i // 50)), "w", encoding="utf-8") as f: f.write(d)
    return n
def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0]); ap.add_argument("directory"); ap.add_argument("--seed", type=int, required=True); ap.add_argument("--exclude", action="append", required=True)
    ap.add_argument("--per-type", type=int, default=50); ap.add_argument("--plan"); ap.add_argument("--types", default=",".join(TYPES).replace("a,", "a=300,", 1)); o = ap.parse_args()
    if os.path.exists(o.directory): sys.exit("%s exists: a lot is drawn once" % o.directory)
    global KEPT; KEPT = o.directory.rstrip("/") + ".answers"; os.makedirs(KEPT, exist_ok=True)
    out = excluded(o.exclude); log = []; lot = {}; taken = set(out)
    for name, n, query in planned(o.plan) if o.plan else ():
        lot[name] = draw_query(name, n, query, random.Random("%d:%s" % (o.seed, name)), taken, log); taken |= set(lot[name]); print("%s: %d of %d" % (name, len(lot[name]), n), flush=True)
    for kind, n in () if o.plan else ((k, int(n or o.per_type)) for k, _, n in (x.partition("=") for x in o.types.split(","))):
        lot[kind] = draw(kind, n, random.Random("%d:%s" % (o.seed, kind)), taken, log); taken |= set(lot[kind]); print("%s (%s): %d of %d" % (kind, TYPES.get(kind, "?"), len(lot[kind]), n), flush=True)
    arks = [a for xs in lot.values() for a in xs]; os.makedirs(o.directory); n = fetch(arks, o.directory)
    with open(os.path.join(o.directory, "arks.txt"), "w") as f: f.write("".join("ark:/12148/%s\n" % a for a in arks))
    with open(os.path.join(o.directory, "lot.json"), "w", encoding="utf-8") as f:
        json.dump({"seed": o.seed, "drawn": time.strftime("%Y-%m-%d"), "per type": o.per_type, "plan": o.plan, "numbers": [FIRST, LAST], "excluded": {"paths": o.exclude, "arks": len(out), "sha256": hashlib.sha256("\n".join(sorted(out)).encode()).hexdigest()}, "lot": lot, "received": n, "drawing": log}, f, ensure_ascii=False, indent=1)
    print("%d records drawn, %d ARKs excluded; received: %s" % (len(arks), len(out), n))
if __name__ == "__main__": main()
