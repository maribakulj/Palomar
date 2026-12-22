"""Extract some notations of the published Iconclass data as a small directory
of the same layout, for the tests.

    python3 dev/iconography/extract_iconclass.py $ICONCLASS_DATA <out-dir> <notations-file> [lang ...]

Each notation of <notations-file> (one per line) comes with its ancestors by
syntax, the schedules' `(...)` form of each name, and its key set."""
import os
import re
import sys


def read(path):
    recs, cur, last = [], [], None
    for line in open(path, encoding="utf8"):
        line = line.rstrip("\n")
        if line == "$":
            if cur:
                recs.append(cur)
            cur = []
        elif line:
            cur.append(line)
    return recs


def up(n):
    out = []
    n = re.sub(r"\(\+\d+\)$", "", n)
    while n:
        out.append(n)
        g = re.sub(r"\([^()]*\)", "(...)", n)
        out.append(g)
        n = n[:-5] if n.endswith("(...)") else n[: n.rindex("(")] + "(...)" if n.endswith(")") else n[:-1]
    return out


def main(src, dst, wanted, langs):
    want = set()
    for n in open(wanted, encoding="utf8"):
        if n.strip():
            want.update(up(n.strip()))
    kept, keysets = [], set()
    for r in read(f"{src}/notations.txt"):
        n = next((l[2:] for l in r if l.startswith("N ")), None)
        if n in want:
            out, field = [], None
            for l in r:
                field = field if l.startswith("; ") else l[0]
                if field == "C":
                    continue
                out.append(l)
                if field == "K":
                    keysets.add(l[2:])
            kept.append((n, out))
    os.makedirs(dst, exist_ok=True)
    with open(f"{dst}/notations.txt", "w", encoding="utf8") as f:
        for _, out in kept:
            f.write("\n".join(out) + "\n$\n")
    with open(f"{dst}/keys.txt", "w", encoding="utf8") as f:
        for r in read(f"{src}/keys.txt"):
            if r[0][2:] in keysets:
                f.write("\n".join(r) + "\n$\n")
    names = {n for n, _ in kept}
    for kind in ("txt", "kw"):
        for lang in langs:
            os.makedirs(f"{dst}/{kind}/{lang}", exist_ok=True)
            lines = set()
            for fn in os.listdir(f"{src}/{kind}/{lang}"):
                if not fn.endswith(".txt"):
                    continue
                for l in open(f"{src}/{kind}/{lang}/{fn}", encoding="utf8"):
                    code = l.split("|")[0]
                    if code in names or any(re.fullmatch(re.escape(k) + r"\d+", code) for k in keysets if code.startswith(k)):
                        lines.add(l.rstrip("\n"))
            with open(f"{dst}/{kind}/{lang}/extract.txt", "w", encoding="utf8") as f:
                f.write("\n".join(sorted(lines)) + "\n")
    print(len(kept), "notations,", len(keysets), "key sets")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:] or ["en"])
