"""Freeze the V9 control sample: the SHA-256 of every file it holds.

    python3 -I dev/control/freeze.py <control-dir> <oracle-dir> <out.json>

<control-dir> holds one directory per drawn corpus (dev/control/sample.py),
<oracle-dir> the institutions' own conversions of the same records
(dev/oracle/*_harvest.py). The manifest lists, per directory, the seed and
draw counts of its manifest.json when it has one, and the SHA-256 of each
file. A later reading of the sample checks the files against it: a file
changed after the freeze is no longer the sample. The files are hashed,
not read.
"""
import hashlib, json, os, sys


def digest(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def tree(root):
    out = {}
    for d in sorted(os.listdir(root)):
        base = os.path.join(root, d)
        if not os.path.isdir(base) or d == "logs":
            continue
        files = {}
        for dirpath, _, names in os.walk(base):
            for n in sorted(names):
                p = os.path.join(dirpath, n)
                files[os.path.relpath(p, base)] = digest(p)
        entry = {"files": dict(sorted(files.items()))}
        man = os.path.join(base, "manifest.json")
        if os.path.exists(man):
            m = json.load(open(man, encoding="utf-8"))
            entry.update({k: m[k] for k in ("source", "format", "seed", "records", "listed", "harvested") if k in m})
        out[d] = entry
    return out


control, oracle, dest = sys.argv[1:4]
json.dump({"control": tree(control), "oracle": tree(oracle)},
          open(dest, "w", encoding="utf-8"), indent=1, ensure_ascii=False, sort_keys=True)
print(dest)
