"""Copy a campaign's aggregate results, never its data, into a docs folder.

  python3 -I dev/campaign/publish.py <corpora-dir> <dest> <label>=<run-dir> ...

For each corpus of <corpora-dir> that has a manifest, <dest>/manifests/<corpus>.json
is its manifest (page URLs and SHA-256, no record). For each labelled run,
<dest>/<label>/ receives the per-corpus summaries, page tallies, oracle
tallies and mutation tallies, plus compare.edn when the run has one. Per-record
rows and dumps stay out: they quote the sources and are rebuilt by the commands
of the README.

Runs written before run.clj reported seconds stored milliseconds under
:seconds; --ms-as-seconds converts them.
"""
import json
import os
import re
import shutil
import sys

AGGREGATES = (".summary.edn", ".pages.edn", ".errors.edn", ".oracle.json", ".mutations.edn")


def seconds(text):
    return re.sub(r":seconds ([0-9.]+)", lambda m: ":seconds %.1f" % (float(m.group(1)) / 1000), text)


def main(argv):
    fix = "--ms-as-seconds" in argv
    args = [a for a in argv if a != "--ms-as-seconds"]
    corpora, dest, runs = args[0], args[1], args[2:]
    os.makedirs(os.path.join(dest, "manifests"), exist_ok=True)
    for c in sorted(os.listdir(corpora)):
        m = os.path.join(corpora, c, "manifest.json")
        if os.path.isfile(m):
            with open(m) as f:
                json.load(f)  # a manifest that does not parse is not published
            shutil.copyfile(m, os.path.join(dest, "manifests", c + ".json"))
    for run in runs:
        label, d = run.split("=", 1)
        out = os.path.join(dest, label)
        os.makedirs(out, exist_ok=True)
        for name in sorted(os.listdir(d)):
            if name.endswith(AGGREGATES) or name == "compare.edn":
                with open(os.path.join(d, name)) as f:
                    text = f.read()
                if fix and name.endswith(".summary.edn"):
                    text = seconds(text)
                with open(os.path.join(out, name), "w") as f:
                    f.write(text)


if __name__ == "__main__":
    main(sys.argv[1:])
