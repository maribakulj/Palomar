#!/usr/bin/env bash
# The V5 oracle battery: Palomar's facts against each institution's own
# conversion, every comparison in one run.
#
#   dev/oracle/battery.sh corpora <out-dir>   # the campaign corpora (target/corpora, target/oracle)
#   dev/oracle/battery.sh control <out-dir>   # a control sample: CONTROL, CONTROL_ORACLE
#                                             # (default the V9 one: target/control, target/control-oracle)
#
# Each comparison of Palomar's reading has a twin, <name>-out, of its
# output: the DC or MODS Palomar writes, read back (facts.clj <target>).
#
# Each comparison writes <out-dir>/<name>.json and its summary to
# <out-dir>/<name>.log; <out-dir>/<name>.jsonl holds Palomar's facts. A
# source read from the oracle's own harvest (DNB MARC21, BnF MARCXChange,
# the paired LoC MODS) is keyed as the oracle is. Downloaded data is
# untrusted: the Python is run with -I, from the repository root, and no
# script is written into a data directory. A failed step is named in
# <out-dir>/failures.log, the others go on, and the battery exits 1.
set -euo pipefail
mode=${1:?corpora|control}; out=${2:?out-dir}
mkdir -p "$out"; rm -f "$out/failures.log"
case "$mode" in
  corpora) C=target/corpora; O=target/oracle; DNB_SRC=$O/dnb-src
           LOC_SRC=$O/loc-src; LOCMODS=$O/locmods; LOCMODS_SRC=$O/locmods-src
           STAEDEL=$O/staedel; YCBA=$O/ycba
           BNFI=$O/bnf/intermarcxchange; BNFU=$O/bnf/unimarcxchange ;;
  control) C=${CONTROL:-target/control}; O=${CONTROL_ORACLE:-target/control-oracle}
           # views of the frozen sample, in <out-dir>: nothing is written in it
           V=$(cd "$out" && pwd)/views; mkdir -p "$V"
           # the LoC MARC records the sample holds, where the explainer
           # reads a source (its marcxml/)
           mkdir -p "$V/loc-src"; ln -sfn "$(pwd)/$C/loc-marc21" "$V/loc-src/marcxml"
           LOC_SRC=$V/loc-src; LOCMODS=$O/loc; LOCMODS_SRC=$V/loc-mods-src
           # the DNB's records as drawn: a query by IDN also returns a record
           # that gives that IDN as a former one (016), which was not drawn,
           # and the harvest holds the MARC 21 of the lot's MODS and DC too
           DNB_SRC=$C/dnb-marc21
           # the museums' oai_dc was harvested flat: the reader looks under oai_dc/
           STAEDEL=$V/staedel-dc; YCBA=$V/ycba-dc
           for m in staedel ycba; do mkdir -p "$V/$m-dc"; ln -sfn "$(pwd)/$O/$m" "$V/$m-dc/oai_dc"; done
           # the paired sources, as the oracle's harvest gives them
           mkdir -p "$V/dnb-src" "$V/loc-mods-src" "$V/bnfi-src" "$V/bnfu-src"
           BNFI=$V/bnfi-src; BNFU=$V/bnfu-src
           python3 -I - "$(pwd)/$O" "$V" <<'EOF'
import glob, json, os, sys
o, v = sys.argv[1], sys.argv[2]
for d, fmt, src in [("dnb-src", "marc21", "dnb/MARC21-xml"), ("loc-mods-src", "mods", "loc/mods"),
                    ("bnfi-src", "intermarc", "bnf/intermarcxchange"), ("bnfu-src", "unimarc", "bnf/unimarcxchange")]:
    pages = [{"file": os.path.relpath(p, os.path.join(v, d))} for p in sorted(glob.glob(os.path.join(o, src, "*.xml")))]
    json.dump({"format": fmt, "source": "control sample: " + src + ", harvested with the oracle", "pages": pages},
              open(os.path.join(v, d, "manifest.json"), "w"), indent=1)
EOF
           ;;
  *) echo "mode: corpora or control" >&2; exit 2 ;;
esac

facts() { clojure -J-Xmx3g -M:sandbox:dev dev/oracle/facts.clj "$1" "$out/$2.jsonl" ${3:+"$3"} > "$out/$2.facts.log" 2>&1 || echo "facts $2 failed" >> "$out/failures.log"; }
cmp() { python3 -I dev/oracle/compare.py "$1" "$out/$2.jsonl" "$3" "$out/$4.json" ${5:+"$5"} > "$out/$4.log" 2>&1 || echo "compare $4 failed" >> "$out/failures.log"; }

facts "$DNB_SRC" dnb
cmp dnb-mods dnb "$O/dnb" dnb-mods "$O/dnb"
cmp dnb-rdf  dnb "$O/dnb" dnb-rdf  "$O/dnb"
cmp dnb-dc   dnb "$O/dnb" dnb-dc   "$O/dnb"
facts "$C/loc-marc21" locmarc
cmp loc-mods-of-marc locmarc "$O/loc" loc-mods-of-marc "$LOC_SRC"
facts "$LOCMODS_SRC" locmods
cmp loc-marc-of-mods locmods "$LOCMODS" loc-marc-of-mods "$LOCMODS"
facts "$C/hal-dc" hal
cmp hal hal "$O/hal" hal "$C/hal-dc"
facts "$BNFI" bnfi
cmp bnf-dc-intermarc bnfi "$O/bnf" bnf-dc-intermarc "$O/bnf"
facts "$BNFU" bnfu
cmp bnf-dc-unimarc bnfu "$O/bnf" bnf-dc-unimarc "$O/bnf"
facts "$C/museum-digital-lido" md
cmp md md "$O/md" md "$C/museum-digital-lido"
facts "$C/staedel-lido" staedel
cmp staedel-dc staedel "$STAEDEL" staedel-dc "$C/staedel-lido"
facts "$C/ycba-lido" ycba
cmp ycba-dc ycba "$YCBA" ycba-dc "$C/ycba-lido"
if [ "$mode" = corpora ]; then
  facts "$C/iiif-manifests" iiif
  cmp iiif iiif "$C/iiif-manifests" iiif
fi
# The V13 lot's further sources, where the lot holds them: the DNB's MODS
# and its Dublin Core (OAI-PMH), each against the DNB's MARC 21 of the same
# record (dnb_harvest.py over the three DNB corpora), and IIIF manifests
# read by the manifest reading
if [ -d "$C/dnb-mods" ]; then
  facts "$C/dnb-mods" dnbmods
  cmp dnb-marc-of-mods dnbmods "$O/dnb" dnb-marc-of-mods "$C/dnb-mods"
  facts "$C/dnb-mods" dnbmods-out-mods mods
  cmp dnb-marc-of-mods dnbmods-out-mods "$O/dnb" dnb-marc-of-mods-out "$C/dnb-mods"
fi
if [ -d "$C/dnb-dc" ]; then
  facts "$C/dnb-dc" dnbdc
  cmp dnb-marc-of-dc dnbdc "$O/dnb" dnb-marc-of-dc "$C/dnb-dc"
fi
for d in "$C"/iiif-*/; do
  [ "$mode" = control ] && [ -f "$d/manifest.json" ] || continue
  facts "$d" iiif
  cmp iiif iiif "$d" iiif
done
# What Palomar publishes, apart from what it reads: its DC and MODS outputs,
# read back, against the institution's own conversion to the same format
facts "$DNB_SRC" dnb-out-mods mods
cmp dnb-mods dnb-out-mods "$O/dnb" dnb-mods-out "$O/dnb"
facts "$DNB_SRC" dnb-out-dc dc
cmp dnb-dc dnb-out-dc "$O/dnb" dnb-dc-out "$O/dnb"
facts "$C/loc-marc21" locmarc-out-mods mods
cmp loc-mods-of-marc locmarc-out-mods "$O/loc" loc-mods-of-marc-out "$LOC_SRC"
facts "$BNFI" bnfi-out-dc dc
cmp bnf-dc-intermarc bnfi-out-dc "$O/bnf" bnf-dc-intermarc-out "$O/bnf"
facts "$BNFU" bnfu-out-dc dc
cmp bnf-dc-unimarc bnfu-out-dc "$O/bnf" bnf-dc-unimarc-out "$O/bnf"
# each institution's record once, however many comparisons read it
python3 -I dev/oracle/aggregate.py "$out" > "$out/aggregate.log" 2>&1 || echo "aggregate failed" >> "$out/failures.log"
if [ -s "$out/failures.log" ]; then
  echo "battery $mode FAILED: $(tr '\n' ';' < "$out/failures.log")"; exit 1
fi
echo "battery $mode done: $out"
