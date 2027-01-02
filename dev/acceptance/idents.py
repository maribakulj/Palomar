"""Identifiers: the source gives this number, in this role, to this resource."""
import re, difflib
from functools import lru_cache
from source import norm, toks
from text import judge, cover, verdict

@lru_cache(1 << 16)
def strip_id(s):
    s = norm(s); s = re.sub(r"^(https?://(catalogue|data)\.bnf\.fr/)", "", s); s = re.sub(r"^(urn:)?(isbn|issn|ean|isni|ismn)[ :]*", "", s, flags=re.I); s = re.sub(r"^\((frpbn|uri|isni)\)", "", s, flags=re.I)
    return re.sub(r"[\s\-‐]", "", s).upper()
def isbn13(s):
    if re.fullmatch(r"\d{9}[\dX]", s):
        b = "978" + s[:9]; return b + str(-sum(int(c) * (3 if i % 2 else 1) for i, c in enumerate(b)) % 10)
    return s

def isbn_ok(s):
    """Length and check digit (ISO 2108)."""
    s = s.upper()
    if re.fullmatch(r"\d{9}[\dX]", s): return sum((10 - i) * (10 if c == "X" else int(c)) for i, c in enumerate(s)) % 11 == 0
    return bool(re.fullmatch(r"97[89]\d{10}", s)) and sum(int(c) * (3 if i % 2 else 1) for i, c in enumerate(s)) % 10 == 0
NOID = "0123456789bcdfghjkmnpqrstvwxz"
def ark_ok(s):
    """The last character of a BnF ARK checks the others (NOID check digit algorithm): of cb119343463, the last 3."""
    m = re.search(r"ARK:?/?12148/(\w+)", s, re.I); a = m and m.group(1).lower(); return not a or NOID[sum(i * max(NOID.find(c), 0) for i, c in enumerate(a[:-1], 1)) % 29] == a[-1]
def ean_ok(s): return bool(re.fullmatch(r"\d{13}|\d{8}", s)) and sum(int(c) * (3 if i % 2 else 1) for i, c in enumerate(reversed(s))) % 10 == 0
NUMBER = ("pubno", "isbn", "issn", "ismn", "ean", "badid")
NONE = re.compile(r"[\[(]?\s*(sans|no|ohne)\s+(r[ée]f(érence|\.)?|num[ée]ro|n[°o]\.?|number|nummer)\s*[\])]?\.?", re.I)
def no_number(c, fs, add, src):
    """The words that say that the document bears no number: they may stand where the number is transcribed (MARC 21 028 $a, as
    UNIMARC 071 $a), they are not an identifier."""
    if c.path == "028$a" or not NONE.fullmatch(c.value): return False
    add("false", "E a statement that there is no number, given as an identifier", c, src(fs), "CIDOC CRM E42; DCMES 1.1 identifier; MODS 3.7 identifier"); return True
def labels(rec, f):
    """What a field says of this number of its own: $a 4008 $b chapitre 1 $a 4009 $b chapitre 2. The label follows the number, or
    precedes it when the field begins with a label."""
    xs = [x for x in sorted(rec.fbyn[f.n], key=lambda x: x.pos) if x.role in NUMBER + ("qualif",)]; i = next(k for k, x in enumerate(xs) if x.pos == f.pos); out = []
    for x in xs[i + 1:] if xs[0].role != "qualif" else xs[:i][::-1]:
        if x.role != "qualif": break
        out.append(x)
    return out
def of_field(rec, f):
    """UNIMARC 010 $b qualifies the ISBN of $a, and $z is the wrong number that the document gives for it: $a X $z Y $b br. says that X is a paperback.
    -> (the labels that follow the number f, whatever wrong numbers stand between, and whether the field has several numbers)"""
    xs = sorted((x for x in rec.fbyn[f.n] if x.role in NUMBER + ("qualif",)), key=lambda x: x.pos); out = []
    for x in xs:
        if x.pos <= f.pos: continue
        if x.role not in ("qualif", "badid"): break
        if x.role == "qualif": out.append(x)
    return out, sum(x.role not in ("qualif", "badid") for x in xs) > 1
def numbered(rec, v): return [f for f in rec.get(*NUMBER) if strip_id(f.value) == strip_id(v) or isbn13(strip_id(f.value)) == strip_id(v)]
def labelled(rec, c, number, label, add, src):
    """A label stated beside a number is the one the source gives to that number."""
    fs = [f for n in number for f in numbered(rec, n)]
    if not fs: add("false", "A absent from the source: identifier", c, src(rec.get(*NUMBER)), "", str(number)); return
    if any(not cover(toks(label), labels(rec, f) + [x._replace(value=w) for x in [f] for w in re.findall(r"\(([^)]*)\)", f.value)])[1] for f in fs): return
    for f in fs:
        xs, several = of_field(rec, f) if f.role in ("isbn", "ismn") and any(x.role == "badid" for x in rec.fbyn[f.n]) else ([], False)
        if xs and not cover(toks(label), xs)[1]:
            if several: add("source", "R label after a wrong number, in a field of several numbers: the source does not say of which", c, src(fs), "UNIMARC 010 $b, $z")
            return
    st, x, n = judge(label, ("qualif",), rec)
    if st in ("ok", "multi"): add("false", "R label of one number given to another", c, src(fs), "MODS 3.7 relatedItem/part; MARC 21 $q", "%s: the source says %s" % (number, [x.value for f in fs for x in labels(rec, f)]))
    else: verdict(st, x, n, c, add, src, "qualifier of a number")
def qualifier(rec, c, target, add, src): labelled(rec, c, c.a["of"], c.value, add, src)
def component(rec, c, target, add, src):
    if not no_number(c, rec.get("pubno"), add, src): labelled(rec, c, [c.value], c.a["label"], add, src)
SPOKEN = re.compile(r"((?:ISBN|ISSN|ISMN|EAN)(?: erronée?)?|référence commerciale|issue number|publisher number|numéro d'éditeur)\s*:?\s+(.+)", re.I)
def part_number(rec, c, add, src):
    """A number of one part, in words: "ISBN 8431305614 (v. 1)", "Référence commerciale 4008 (chapitre 1)". The number is of the kind that
    the words name, its label the one the source gives to it. -> True when the value is of that form and its number is the source's"""
    m = SPOKEN.fullmatch(c.value)
    if not m: return False
    kind = m.group(1).lower(); wrong = " erron" in kind; role = "badid" if wrong else kind if kind in NUMBER else "pubno"; value = m.group(2)
    fs = [f for f in rec.get(*NUMBER) for n in {f.value, strip_id(f.value), isbn13(strip_id(f.value))} if value == n or value.startswith(n + " (")]
    if not fs: add("false", "A absent from the source: identifier", c, src(rec.get(*NUMBER)), "", value); return True
    if wrong and not any(f.role == "badid" or not (isbn_ok(strip_id(f.value)) or ean_ok(strip_id(f.value))) for f in fs): add("false", "R valid number called erroneous", c, src(fs)); return True
    if not any(f.role == role or {f.role, role} <= {"isbn", "ean", "badid"} for f in fs): add("false", "R number called %s, which is another kind" % m.group(1), c, src(fs)); return True
    f = max(fs, key=lambda f: len(f.value)); rest = next(value[len(n):] for n in (f.value, strip_id(f.value), isbn13(strip_id(f.value))) if value.startswith(n)).strip()
    if rest: labelled(rec, c, [f.value], re.sub(r"^\(|\)$", "", rest), add, src)
    return True
def publisher_number(rec, c, add, src):
    """028 and MODS identifier: the kind of number is the one UNIMARC 071 ind1 gives (LoC conversion table: 071 ind1 -> 028 ind1)."""
    st, fs, n = judge(c.value, ("pubno", "label", "qualif", "extid", "ismn", "ean"), rec)
    if st != "ok": ident(rec, c, add, src); return
    said = {"issue number": "0", "matrix number": "1", "music plate": "2", "music publisher": "3", "videorecording identifier": "4"}.get(c.a.get("type")) or (c.a["ind"][0] if c.path == "028$a" else None)
    own = {ind[0] for t, ind, _, n in rec.fields if t == "071" for f in fs if f.n == n}
    if said and own & set("01234") and said not in own: add("false", "R publisher's number of another kind", c, src(fs), "UNIMARC 071 ind1; MARC 21 028 ind1", "stated %s, source %s" % (said, "/".join(own)))

def ident(rec, c, add, src):
    if no_number(c, rec.get("pubno"), add, src): return
    s = strip_id(c.value); el, ty = c.el, (c.a.get("type") or "").lower()
    eq = lambda f: strip_id(f.value) == s or isbn13(strip_id(f.value)) == s or (len(s) > 6 and strip_id(f.value) == s)
    if c.a.get("qual") and "isbn" in str(c.a["qual"]).lower(): el = "isbn"
    roles = {"isbn": ("isbn",), "issn": ("issn", "issnl"), "isbn_bad": ("badid",) if isbn_ok(s) else ("badid", "isbn", "issn") + (() if ean_ok(s) else ("ean",))}.get(el) or {"ismn": ("ismn",), "ean": ("ean",)}.get(ty)
    fs = [f for f in rec.facts if f.role in ("recno", "ark", "isbn", "issn", "issnl", "ismn", "ean", "pubno", "natbib", "extid", "oldid", "badid", "link_issn", "link_isbn", "link_id", "url", "url_id", "repro") and eq(f)]
    if not fs:
        near = [f for f in rec.facts if f.role in ("recno", "ark", "isbn", "issn", "ismn", "ean", "pubno", "natbib", "extid") and difflib.SequenceMatcher(None, strip_id(f.value), s, autojunk=False).ratio() > .8]
        cov = judge(c.value, ("pubno", "label", "extid", "natbib", "qualif"), rec)
        if cov[0] == "ok": return
        add("false", "A altered: identifier" if near else "A absent from the source: identifier", c, src(near)); return
    if c.path == "024$a" and all(f.role in ("isbn", "issn", "issnl") for f in fs): add("breach", "V ISBN or ISSN written in 024, not in 020 / 022", c, src(fs), "MARC 21 024: only for a number that cannot be accommodated in another field (020, 022), 020 $z for an invalid ISBN"); return
    if c.path == "024$a" and c.a["ind"][0] in "23" and not any(f.role == {"2": "ismn", "3": "ean"}[c.a["ind"][0]] for f in fs): add("false", "R number of 024 given as " + {"2": "an ISMN", "3": "an EAN"}[c.a["ind"][0]], c, src(fs), "MARC 21 024 ind1")
    if c.path == "identifier" and not ty and all(f.role in ("isbn", "issn", "issnl", "ismn", "ean") for f in fs): add("read", "R standard number without its type", c, src(fs), "MODS identifier@type")
    if roles and not any(f.role in roles or c.a.get("invalid") and f.role == "badid" or (el == "isbn" and f.role == "ean" and s[:3] in ("978", "979")) for f in fs):
        add("false", "R identifier typed %s is a %s" % (el if el != "id" else ty, fs[0].role), c, src(fs)); return
    if not roles and all(f.role in ("link_issn", "link_isbn", "link_id") for f in fs): add("false", "R identifier of another resource given to this one", c, src(fs)); return
    if all(f.role == "badid" for f in fs) and not c.a.get("invalid") and el != "isbn_bad": add("false", "R cancelled or erroneous identifier given as valid", c, src(fs)); return
    if el == "id" and all(f.role == "oldid" for f in fs): add("read", "R internal number of an older catalogue as identifier", c, src(fs))
