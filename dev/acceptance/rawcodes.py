"""A code of the source shown to readers as if it were a word: "Technique et support : pap", "Langue des sous-titres : por", a genre named 11702. It says nothing
false, and it says nothing to a reader. A code in its own place is right (dc:language, MODS @type="code", MARC 21 041 and 655 $0, P72, a class number, an identifier)."""
import re
from source import norm
import codes as C
SKIP = {"lang", "lang_orig", "lang_other", "country", "country21", "id", "isbn", "isbn_bad", "issn", "pubno", "class", "date", "date008", "ldr06", "admin", "make_date", "creation_date", "math34", "ensemble", "soloist", "carto_code", "title", "title_any", "title_main", "title_alt",
        "subtitle", "resp", "agent", "publisher", "maker", "distributor", "printer", "place", "make_place", "url", "life", "la_type", "form", "series"}
WORDS_285 = {"fer", "lin", "jet", "zinc", "cuir", "bois", "soie", "plâtre", "or"}        # words of three letters in INTERMARC 285 and 286, among codes of three (pap, ver, cal, boi, pal)
def coded(rec):
    """{code: what it is} of the record: the values of the subfields that hold codes."""
    out = {}
    for t, _, ss, _ in rec.fields:
        for c, v in ss:
            v = norm(v); k = None
            if rec.fmt == "im":
                if t in ("640", "645") and v.isdigit() or t == "833" and c in "lmntv" or t in ("641", "646", "647", "648") and c == "a" and re.fullmatch("[a-z]{4,6}", v): k = "genre"
                elif t == "689" and c == "c" and v.isdigit(): k = "subject list of the trade"
                elif t in ("285", "286") and re.fullmatch("[a-z]{3}", v) and v not in WORDS_285: k = "material or technique"
                elif t == "243" and c == "p": k = "kind of title"
                elif t == "051" and re.fullmatch(r"[a-z]{2}[a-z\d]", v): k = "content"
            elif t in ("181", "182", "183") and re.fullmatch(r"[a-z]{1,3}\d?", v): k = "content"
            if t == ("041" if rec.fmt == "im" else "101") and v.lower() in C.LANGUAGE: k = "language"
            if t == ("102" if rec.fmt == "um" else "044") and re.fullmatch("[A-Z]{2}", v): k = "country"
            if k: out[v] = k
    m = re.match(r".{17}.*?", rec.cf.get("008", "")) if rec.fmt == "im" else None
    if m: out.update({v.value: k for r, k in (("lang", "language"), ("country", "country")) for v in rec.get(r) if v.tag == "008" and re.fullmatch("[a-zA-Z]{2,3}", v.value)})
    return out
def raw(rec, doc):
    """[(kind of code, path, value as shown)]"""
    have = coded(rec); functions = {x for h in rec.heads for x in h.codes}; out = []
    for c in doc.claims if doc else ():
        if any(norm(f.value) == norm(str(c.value)) for f in rec.get("uniform")): continue       # 145 $m lat: the heading itself is so worded
        if c.el in SKIP or c.path.startswith(("LDR", "00")): continue
        v = norm(str(c.value)); label, _, rest = v.partition(" : ")
        if label in functions and rest: out.append(("function", c.path, v)); continue
        parts = re.split(r"\s*(?: : |;|,)\s*", v) if len(v) < 120 else [v]
        for x in dict.fromkeys(parts):
            if x in have and not (x != v and have[x] in ("language", "country", "content") and not (rest == x or c.el == "note" and all(y in have for y in parts[1:]))): out.append((have[x], c.path, v)); break
    return list(dict.fromkeys(out))
