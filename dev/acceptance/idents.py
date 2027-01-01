"""Identifiers: the source gives this number, in this role, to this resource."""
import re, difflib
from source import norm
from text import judge

def strip_id(s):
    s = norm(s); s = re.sub(r"^(https?://(catalogue|data)\.bnf\.fr/)", "", s); s = re.sub(r"^(urn:)?(isbn|issn|ean|isni|ismn)[ :]*", "", s, flags=re.I); s = re.sub(r"^\((frpbn|uri|isni)\)", "", s, flags=re.I)
    return re.sub(r"[\s\-‐]", "", s).upper()
def isbn13(s):
    if re.fullmatch(r"\d{9}[\dX]", s):
        b = "978" + s[:9]; return b + str(-sum(int(c) * (3 if i % 2 else 1) for i, c in enumerate(b)) % 10)
    return s

def isbn_ok(s):
    """Length and check digit (ISO 2108)."""
    if re.fullmatch(r"\d{9}[\dX]", s): return sum((10 - i) * (10 if c == "X" else int(c)) for i, c in enumerate(s)) % 11 == 0
    return bool(re.fullmatch(r"97[89]\d{10}", s)) and sum(int(c) * (3 if i % 2 else 1) for i, c in enumerate(s)) % 10 == 0
def publisher_number(rec, c, add, src):
    """028 and MODS identifier: the kind of number is the one UNIMARC 071 ind1 gives (LoC conversion table: 071 ind1 -> 028 ind1)."""
    st, fs, n = judge(c.value, ("pubno", "label", "qualif", "extid", "ismn", "ean"), rec)
    if st != "ok": ident(rec, c, add, src); return
    said = {"issue number": "0", "matrix number": "1", "music plate": "2", "music publisher": "3", "videorecording identifier": "4"}.get(c.a.get("type")) or (c.a["ind"][0] if c.path == "028$a" else None)
    own = {ind[0] for t, ind, _, n in rec.fields if t == "071" for f in fs if f.n == n}
    if said and own & set("01234") and said not in own: add("false", "R publisher's number of another kind", c, src(fs), "UNIMARC 071 ind1; MARC 21 028 ind1", "stated %s, source %s" % (said, "/".join(own)))

def ident(rec, c, add, src):
    s = strip_id(c.value); el, ty = c.el, (c.a.get("type") or "").lower()
    eq = lambda f: strip_id(f.value) == s or isbn13(strip_id(f.value)) == s or (len(s) > 6 and strip_id(f.value) == s)
    if c.a.get("qual") and "isbn" in str(c.a["qual"]).lower(): el = "isbn"
    roles = {"isbn": ("isbn",), "issn": ("issn", "issnl"), "isbn_bad": ("badid",) if isbn_ok(s) else ("badid", "isbn", "issn")}.get(el) or {"ismn": ("ismn",), "ean": ("ean",)}.get(ty)
    fs = [f for f in rec.facts if f.role in ("recno", "ark", "isbn", "issn", "issnl", "ismn", "ean", "pubno", "natbib", "extid", "oldid", "badid", "link_issn", "link_isbn", "link_id", "url", "url_id", "repro") and eq(f)]
    if not fs:
        near = [f for f in rec.facts if f.role in ("recno", "ark", "isbn", "issn", "ismn", "ean", "pubno", "natbib", "extid") and difflib.SequenceMatcher(None, strip_id(f.value), s, autojunk=False).ratio() > .8]
        cov = judge(c.value, ("pubno", "label", "extid", "natbib", "qualif"), rec)
        if cov[0] == "ok": return
        add("false", "A altered: identifier" if near else "A absent from the source: identifier", c, src(near)); return
    if c.path == "024$a" and all(f.role in ("isbn", "issn", "issnl") for f in fs): add("breach", "V ISBN or ISSN written in 024, not in 020 / 022", c, src(fs), "MARC 21 024: only for a number that cannot be accommodated in another field (020, 022), 020 $z for an invalid ISBN"); return
    if c.path == "024$a" and c.a["ind"][0] in "23" and not any(f.role == {"2": "ismn", "3": "ean"}[c.a["ind"][0]] for f in fs): add("false", "R number of 024 given as " + {"2": "an ISMN", "3": "an EAN"}[c.a["ind"][0]], c, src(fs), "MARC 21 024 ind1")
    if c.path == "identifier" and not ty and any(f.role in ("isbn", "issn", "issnl", "ismn", "ean") for f in fs): add("read", "R standard number without its type", c, src(fs), "MODS identifier@type")
    if roles and not any(f.role in roles or (el == "isbn" and f.role == "ean" and s[:3] in ("978", "979")) for f in fs):
        add("false", "R identifier typed %s is a %s" % (el if el != "id" else ty, fs[0].role), c, src(fs)); return
    if not roles and all(f.role in ("link_issn", "link_isbn", "link_id") for f in fs): add("false", "R identifier of another resource given to this one", c, src(fs)); return
    if all(f.role == "badid" for f in fs) and not c.a.get("invalid") and el != "isbn_bad": add("false", "R cancelled or erroneous identifier given as valid", c, src(fs)); return
    if el == "id" and all(f.role == "oldid" for f in fs): add("read", "R internal number of an older catalogue as identifier", c, src(fs))
