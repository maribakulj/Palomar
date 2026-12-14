#!/usr/bin/env bash
# Smoke test of the installable artefact (remediation 2026-12, C4): the
# uberjar built by `clojure -T:build uber`, run with `java -jar` from a
# directory outside the checkout, under a POSIX locale.
#
#   dev/release/jar-smoke.sh target/palomar-<v>-standalone.jar
#
# Checks: the .sha256 beside the jar verifies; the SBOM beside it is CycloneDX
# JSON naming Clojure; a conversion of a French INTERMARC fixture exits 0 and
# writes its accented values as UTF-8; the run manifest names the jar's version.
set -euo pipefail

jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
repo=$(cd "$(dirname "$0")/../.." && pwd)
dir=$(dirname "$jar")
name=$(basename "$jar")
version=${name#palomar-}; version=${version%-standalone.jar}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

(cd "$dir" && sha256sum -c "$name.sha256")

python3 - "$dir/palomar-$version.cdx.json" <<'PY'
import json, sys
bom = json.load(open(sys.argv[1]))
assert bom["bomFormat"] == "CycloneDX", bom["bomFormat"]
names = {c["group"] + "/" + c["name"] for c in bom["components"]}
assert "org.clojure/clojure" in names, names
print(f"SBOM: {len(bom['components'])} components")
PY

cp "$repo/test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml" "$work/in.xml"
cd "$work"
LANG=C LC_ALL=C java -jar "$jar" convert in.xml --from intermarc --to ntriples --manifest run.edn > out.nt 2> err.txt
grep -q "Éditions" out.nt || { echo "out.nt: no UTF-8 'Éditions'"; head -c 2000 out.nt; exit 1; }
grep -q ":version \"$version\"" run.edn || { echo "run.edn: version $version not named"; exit 1; }
echo "jar smoke test passed: $name ($(wc -l < out.nt) triples)"
