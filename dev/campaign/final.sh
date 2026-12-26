#!/usr/bin/env bash
# The final campaign: every instrument on every corpus of <corpora-dir>.
#
#   dev/campaign/final.sh <corpora-dir> <out-dir> [<max-records>]
#
# Per corpus (one directory of <corpora-dir> with a manifest.json): the run
# (run.clj, every target, DUMP=1 for oracle.py), the independent oracle
# (oracle.py), the mutations (mutate.clj, 150 records), the Linked Art
# schema (la_validate.clj) and the losses (losses.clj, 300 records). The
# log of each step is <out-dir>/logs/<corpus>.<step>.log; a step that fails
# is named in <out-dir>/failures.log and the campaign goes on, but its end
# says so and its exit status is 1: a campaign with a failed step is not
# done. A step whose
# output is already in <out-dir> is not run again: a campaign that was
# stopped is resumed by running the same command.
set -uo pipefail
corpora=${1:?corpora-dir}; out=${2:?out-dir}; max=${3:-2000}
mkdir -p "$out/logs"
rm -f "$out/failures.log"   # a resumed step that failed is run again
# step <name> <output-that-says-done> <command…>
step() { local name=$1 done=$2; shift 2; [ -s "$done" ] && return 0
         "$@" > "$out/logs/$name.log" 2>&1 || echo "$name" >> "$out/failures.log"; }
for dir in "$corpora"/*/; do
  c=$(basename "$dir"); [ -f "$dir/manifest.json" ] || continue
  s=$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["source"])' "$dir/manifest.json")
  echo "=== $c $(date -u +%FT%TZ)"
  step "$c.run"    "$out/$s.summary.edn"      env DUMP=1 clojure -J-Xmx4g -M:sandbox:dev dev/campaign/run.clj "$dir" "$max" "$out"
  step "$c.oracle" "$out/$s.oracle.json"      python3 -I dev/campaign/oracle.py "$dir" "$out"
  step "$c.mutate" "$out/$s.mutations.edn"   clojure -J-Xmx4g -M:sandbox:dev dev/campaign/mutate.clj "$dir" 150 "$out"
  step "$c.la"     "$out/$s.la-schema.edn"   clojure -J-Xmx4g -M:sandbox:dev dev/campaign/la_validate.clj "$dir" "$max" "$out"
  step "$c.losses" "$out/$c.losses.edn"      clojure -J-Xmx4g -M:sandbox:dev dev/campaign/losses.clj "$dir" 300 "$out/$c.losses.edn"
done
if [ -s "$out/failures.log" ]; then
  echo "campaign FAILED $(date -u +%FT%TZ): $(wc -l < "$out/failures.log") step(s) failed: $(tr '\n' ' ' < "$out/failures.log")"
  exit 1
fi
echo "campaign done $(date -u +%FT%TZ)"
