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
# is named in <out-dir>/failures.log and the campaign goes on.
set -uo pipefail
corpora=${1:?corpora-dir}; out=${2:?out-dir}; max=${3:-2000}
mkdir -p "$out/logs"
step() { local name=$1; shift; "$@" > "$out/logs/$name.log" 2>&1 || echo "$name" >> "$out/failures.log"; }
for dir in "$corpora"/*/; do
  c=$(basename "$dir"); [ -f "$dir/manifest.json" ] || continue
  echo "=== $c $(date -u +%FT%TZ)"
  step "$c.run"    env DUMP=1 clojure -J-Xmx4g -M:sandbox:dev dev/campaign/run.clj "$dir" "$max" "$out"
  step "$c.oracle" python3 -I dev/campaign/oracle.py "$dir" "$out"
  step "$c.mutate" clojure -J-Xmx4g -M:sandbox:dev dev/campaign/mutate.clj "$dir" 150 "$out"
  step "$c.la"     clojure -J-Xmx4g -M:sandbox:dev dev/campaign/la_validate.clj "$dir" "$max" "$out"
  step "$c.losses" clojure -J-Xmx4g -M:sandbox:dev dev/campaign/losses.clj "$dir" 300 "$out/$c.losses.edn"
done
echo "campaign done $(date -u +%FT%TZ)"
