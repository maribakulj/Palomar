#!/usr/bin/env python3
"""One whole lot, from the records to the verdict: convert, check, report, and say whether CRITERIA.md is met.

  python3 -I lot.py <workdir> [--im DIR… --um DIR…] [--vocab DIR] [--bnf-dc DIR] [--report DIR] [--reading N] [--palomar DIR] [--chunk 425] [--checked] [--jobs N] [--heap 6g]

<workdir> holds in/<im|um>-NNN.xml, or is filled from --im and --um. --checked: the outputs are there, do not convert again. --jobs, --heap: conversions at once and
memory of the JVM, otherwise what the machine has free.
Exit code: 0 every criterion that a machine can measure is met by every target; 1 not met; 2 the lot could not be converted or checked.
The report is <workdir>/report/report.md; the verdict, criterion by criterion, is <workdir>/report/verdict.md;
<workdir>/report/reading/index.html, the 25 records that a cataloguer reads, source beside outputs, and reading.tsv beside it, the sheet to fill.
--reading 2: the 25 records after those, in report/reading-2, when the same lot is read again."""
import os, sys; sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import argparse, glob, resource, shutil, subprocess, time
from lxml import etree
import accept, convert, lost, reading, report
from source import ARK, MXC
from report import TS, HEAD, FMT
HERE = os.path.dirname(os.path.abspath(__file__))

def singles(work):
    """One file for each record, <workdir>/one/<page>/<ark>.xml: the loss report of a file of one record is that of the record."""
    shutil.rmtree(os.path.join(work, "one"), ignore_errors=True)
    for src in sorted(glob.glob(os.path.join(work, "in", "*.xml"))):
        d = os.path.join(work, "one", os.path.basename(src)[:-4]); os.makedirs(d)
        for r in etree.parse(src, accept.source.PARSER).iter(MXC + "record"):
            m = ARK.search(r.get("id") or "")
            if not m: continue
            root = etree.Element(MXC + "collection", nsmap={"mxc": MXC.strip("{}")}); r.tail = None; root.append(r)
            etree.ElementTree(root).write(os.path.join(d, m.group(1) + ".xml"), xml_declaration=True, encoding="UTF-8")
def means(jobs=None, heap=None):
    """(conversions at once, heap of the JVM): one for each processor, as far as 1.5 GB for each are free; 2 GB are left to the machine."""
    free = accept.free_memory() - 2; n = jobs or max(1, min(os.cpu_count() or 1, int(free / 1.5))); return n, heap or "%dg" % max(2, min(free, 2 * n))
def converted(work, palomar, heap, jobs):
    """Palomar's command line, in one JVM, several conversions at once. -> True when it ran to its end"""
    jobs, heap = means(jobs, heap); print("converting: %d at once, heap %s" % (jobs, heap), file=sys.stderr)
    singles(work); cmd = ["clojure", "-J-Xmx" + heap, "-M:sandbox:dev", os.path.join(HERE, "convert.clj"), os.path.abspath(work)]
    return subprocess.run(cmd, cwd=palomar, env={**os.environ, "LOT_JOBS": str(jobs)}).returncode == 0

# ------------------------------------------------------------ the criteria, each for one source format and one target
def count(run, fmt, target, level, family=""):
    """Findings that concern this conversion: its own, and those that compare it with the other format."""
    own = {target, "turtle"} if target == "ntriples" else {target}
    return sum(f.get("count", 1) for f in run.find if f["level"] == level and f["target"] in own and f["from"] in (fmt, "im+um") and f["family"].startswith(family))
def kept(run, fmt, target, elements):
    """The elements that are kept less than asked: ["ISBN 109/111"]"""
    return ["%s %d/%d" % (n, k, s) for n, f, t, k, s in report.below(run) if (f, t) == (fmt, target) and elements(n)]
REST = lambda n: n not in lost.IDENTITY and n not in lost.ACCESS
CRITERIA = [     # (number in CRITERIA.md, title, what stands against it: a number or a list)
 (1, "no false value", lambda r, f, t: count(r, f, t, "false")), (2, "no breach of the format", lambda r, f, t: count(r, f, t, "breach") - count(r, f, t, "breach", "M ")),
 (3, "every record written or reported", lambda r, f, t: count(r, f, t, "breach", "M ")), (4, "no record refused", lambda r, f, t: kept(r, f, t, lambda n: n == "ARK")),
 (5, "every loss declared", lambda r, f, t: sum(n for (x, y, _), n in r.undeclared.items() if (x, y) == (t, f))), (6, "identity kept, 100 %", lambda r, f, t: kept(r, f, t, lambda n: n in lost.IDENTITY and n != "ARK")),
 (7, "access kept, 99 %", lambda r, f, t: kept(r, f, t, lambda n: n in lost.ACCESS)), (8, "the rest kept, 90 %", lambda r, f, t: kept(r, f, t, REST)), (9, "nothing left to read", lambda r, f, t: count(r, f, t, "read")),
 (11, "no raw code as a word", lambda r, f, t: sum(len(x) for (a, b, _), x in r.raw.items() if (a, b) == (f, t)))]
def verdicts(run):
    """{(source format, target): {criterion: what stands against it}}"""
    done = sorted({(f, t) for f, t, _ in run.n if t in TS}, key=lambda x: (x[0], TS.index(x[1])))
    return {(f, t): {n: rule(run, f, t) for n, _, rule in CRITERIA} for f, t in done}
def table(vs):
    head = ["| from | to | " + " | ".join("%d. %s" % (n, title) for n, title, _ in CRITERIA) + " | fit |", "|---" * (len(CRITERIA) + 3) + "|"]
    say = lambda x: "met" if not x else str(x) if isinstance(x, int) else "%d elements" % len(x)
    return head + ["| %s | %s | %s | %s |" % (FMT[f], HEAD[t], " | ".join(say(v[n]) for n, *_ in CRITERIA), "no" if any(v.values()) else "yes") for (f, t), v in vs.items()]
def page(run, vs, trusted, read=(0, [], 0)):
    fit = [k for k, v in vs.items() if not any(v.values())]; L = ["# Verdict on this lot, by the criteria of CRITERIA.md", "", "A number is what stands against the criterion.", ""] + table(vs) + [""]
    L += ["- %s → %s, %s: %s" % (FMT[f], HEAD[t], title, "; ".join(v[n])) for (f, t), v in vs.items() for n, title, _ in CRITERIA if isinstance(v[n], list) and v[n]]
    L += ["", "- Criterion 10, the checker: self-test %s. Reading by hand (reading/index.html): %d of %d records read, %d misses%s." % ("passed" if trusted else "FAILED", read[0], read[2], len(read[1]), "".join("; " + m for m in read[1])), "- Losses: checked %s." % ("for each record" if run.by_record else "on the totals of each file only, which favours the converter"),
          "- Conversions that meet every criterion measured here: %s." % (", ".join("%s → %s" % (FMT[f], HEAD[t]) for f, t in fit) or "none"), "- A version is fit when this holds on two lots in a row, never seen before.", ""]
    return "\n".join(L)
def trusted(vocab):
    """The self-test, in a process of its own beside the checks. -> a function that waits for its result"""
    r = subprocess.Popen([sys.executable, "-I", os.path.join(HERE, "selftest.py")] + (["--vocab", vocab] if vocab else []), stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    def result():
        out, err = r.communicate()
        if r.returncode: print("\n".join(l for l in out.splitlines() if l.startswith(("MISSED", "FALSE ALARM"))), err[-2000:], file=sys.stderr)
        return r.returncode == 0
    return result
def fill(work, im, um, chunk):
    ims = convert.records(im); ums = {k: v for k, v in convert.records(um).items() if not ims or k in ims}
    for key, recs in (("im", ims), ("um", ums)): convert.merge(recs, work, key, chunk)
def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0]); ap.add_argument("workdir"); ap.add_argument("--im", action="append", default=[]); ap.add_argument("--um", action="append", default=[])
    ap.add_argument("--vocab"); ap.add_argument("--bnf-dc"); ap.add_argument("--report"); ap.add_argument("--reading", type=int, default=1); ap.add_argument("--palomar", default=os.path.dirname(os.path.dirname(HERE))); ap.add_argument("--chunk", type=int, default=425); ap.add_argument("--heap"); ap.add_argument("--jobs", type=int); ap.add_argument("--checked", action="store_true")
    o = ap.parse_args(); reading.TURN = max(1, o.reading); t0 = time.time(); work = os.path.abspath(o.workdir); out = o.report or os.path.join(work, "report")
    if o.im or o.um: fill(work, o.im, o.um, o.chunk)
    pages = sorted(glob.glob(os.path.join(work, "in", "*.xml")))
    if not pages: print("no records in", os.path.join(work, "in"), file=sys.stderr); sys.exit(2)
    if not o.checked and not converted(work, o.palomar, o.heap, o.jobs): print("the conversion did not run to its end", file=sys.stderr); sys.exit(2)
    t1 = time.time(); tested = trusted(o.vocab); run = accept.Run(o.vocab, o.bnf_dc, accept.loaded(work))
    accept.check_all(run, work, pages, accept.TARGETS, max(1, accept.processors() - 1)); ok = tested(); run.cross(); report.write(run, out, time.time() - t1); vs = verdicts(run); picked = reading.write(run, work, out); text = page(run, vs, ok, (*reading.result(out, picked), len(picked)))
    with open(os.path.join(out, "verdict.md"), "w", encoding="utf-8") as f: f.write(text)
    print(text); print("conversion %.0f s, check %.0f s, %d MB" % (t1 - t0, time.time() - t1, resource.getrusage(resource.RUSAGE_SELF).ru_maxrss // 1024))
    sys.exit(0 if ok and vs and not reading.result(out, picked)[1] and not any(any(v.values()) for v in vs.values()) else 1)
if __name__ == "__main__": main()
