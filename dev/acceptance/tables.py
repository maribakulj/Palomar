"""What each source subfield means, by the format documentation, and the code tables the checks use.

INTERMARC: BnF "Manuel INTERMARC" (kitcat.bnf.fr), "Référentiels INTERMARC" (function codes), and the pairing of
~960 records the BnF publishes in both formats: every line below was confirmed by the UNIMARC field that carries
the same string. UNIMARC: IFLA UNIMARC Bibliographic and the BnF's "Format UNIMARC des notices bibliographiques"."""
import re

# role of a subfield: tag -> {code: role}; '*' is the default for a tag. Codes left out carry no display value.
IM = {
 "015": {"a": "natbib"}, "017": {"a": "extid"}, "020": {"a": "isbn", "b": "qualif", "d": "price", "z": "badid"},
 "022": {"a": "issn", "c": "issnl", "d": "price", "z": "badid"}, "030": {"a": "extid"}, "890": {"*": "note"}, "023": {"a": "pubno", "e": "label"}, "024": {"a": "ismn", "b": "qualif", "d": "price", "z": "badid"},
 "027": {"m": "pubno", "a": "pubno", "e": "label"}, "028": {"a": "pubno", "e": "label", "*": "qualif"}, "038": {"a": "ean", "b": "qualif"},
 "040": {"a": "country"}, "041": {"a": "lang", "c": "lang_orig", "*": "lang_other"},
 "042": {"*": "mathcode"}, "044": {"*": "codeddate"}, "051": {"a": "content"}, "072": {"*": "code"},
 "140": {"*": "form_title"}, "141": {"*": "uniform"}, "142": {"a": "orig_title", "m": "lang_name", "*": "orig_title"},
 "143": {"*": "form_title"}, "144": {"*": "uniform"}, "145": {"*": "uniform"},
 "210": {"*": "abbr_title"}, "217": {"*": "added_title"}, "222": {"*": "key_title"},
 "243": {"a": "title", "e": "title_other", "f": "resp", "g": "resp", "h": "part_no", "i": "part_title", "d": "gmd", "p": "code", "*": "title_rest"},      # $p eof: a code of the coins, on 35 of them, shown nowhere
 "245": {"a": "title", "b": "title_same", "c": "title_diff", "e": "title_other", "f": "resp", "g": "resp", "j": "resp",
         "h": "part_no", "i": "part_title", "r": "title_rest", "d": "gmd", "t": "duration", "u": "sortno", "v": "pubno"},
 "247": {"a": "parallel", "b": "parallel", "e": "parallel_other", "*": "parallel_other"},
 "250": {"a": "edition", "*": "edition"}, "255": {"*": "numbering"}, "256": {"*": "carto_math"}, "257": {"*": "file_type"}, "248": {"f": "resp", "g": "resp", "*": "variant"}, "297": {"*": "series"}, "741": {"*": "uniform"}, "743": {"*": "form_title"}, "761": {"0": "link_id", "3": "link_id", "x": "link_issn", "y": "link_isbn", "*": "link"}, "768": {"0": "link_id", "3": "link_id", "x": "link_issn", "y": "link_isbn", "*": "link"},
 "259": {"*": "denomination"}, "282": {"l": "duration", "*": "carrier"}, "545": {"a": "legend", "l": "face", "c": "countermark", "*": "note"}, "829": {"*": "contents"}, "832": {"a": "abstract", "2": "said_by", "*": "admin"}, "833": {"a": "review", "*": "admin"}, "048": {"a": "ensemble", "b": "soloist"},
 "258": {"*": "music_format"},
 "260": {"a": "place", "b": "address", "c": "publisher", "d": "date", "e": "place_norm", "f": "printer_norm", "g": "place_norm",
         "h": "printer_norm", "i": "copyright_date", "j": "date_other", "r": "imprint_transcribed"},
 "261": {"a": "prod_place", "c": "producer", "d": "prod_date"},
 "263": {"a": "place", "b": "address", "c": "publisher", "d": "date"},
 "265": {"a": "perf_place", "c": "theatre", "e": "theatre", "d": "perf_date", "*": "perf_other"},      # $e: a house too (Opéra national de Paris-Bastille, cb500147658); $n: who directs it
 "270": {"a": "print_place", "b": "address", "c": "printer", "d": "print_date", "r": "imprint_transcribed"},
 "280": {"a": "extent", "c": "illus", "d": "dims", "e": "accomp", "p": "weight", "x": "die_axis", "f": "code"}, "285": {"*": "technique"}, "286": {"*": "technique"},
 "290": {"*": "series"}, "295": {"*": "series"},
 "314": {"p": "capture_country", "a": "capture_place", "c": "capture_place", "d": "capture_date", "*": "capture_place"},
 "326": {"*": "frequency"}, "331": {"*": "contents"}, "327": {"*": "contents"}, "830": {"*": "abstract"}, "330": {"*": "abstract"},
 "385": {"*": "collection"}, "393": {"c": "code", "*": "collection"},      # what the BnF holds of it: not in its UNIMARC of the same records
 "313": {"*": "contents"}, "376": {"u": "url", "*": "repro"}, "950": {"a": "url_id", "u": "url", "*": "repro"}, "856": {"u": "url", "*": "repro"},
 "676": {"i": "class", "*": "class_other"}, "680": {"*": "class"}, "675": {"*": "class"},
 "723": {"*": "label"}, "748": {"*": "analytic_title"}, "749": {"*": "analytic_title"}, "750": {"k": "title_label", "*": "variant"}, "751": {"k": "title_label", "*": "variant"}, "753": {"*": "variant"},
 "752": {"*": "variant"}, "754": {"*": "variant"}, "933": {"*": "holding"}, "934": {"*": "holding"}, "938": {"*": "holding"}, "941": {"*": "holding"},
 "646": {"*": "genre"}, "647": {"*": "genre"}, "641": {"*": "genre"}, "648": {"*": "genre"}, "640": {"*": "genre_code"}, "645": {"*": "genre_code"},
 "630": {"*": "code"}, "690": {"*": "local"}, "917": {"*": "oldid"}, "918": {"*": "oldid"}, "919": {"*": "oldid"}, "996": {"*": "oldid"}, "998": {"*": "oldid"}, "987": {"*": "oldid"},
}
UM = {
 "016": {"a": "extid"}, "010": {"a": "isbn", "b": "qualif", "d": "price", "z": "badid"}, "011": {"a": "issn", "f": "issnl", "d": "price", "*": "badid"},
 "013": {"a": "ismn", "*": "qualif"}, "020": {"b": "natbib"}, "021": {"b": "natbib"}, "035": {"a": "extid"}, "036": {"*": "incipit"},
 "039": {"*": "oldid"}, "071": {"a": "pubno", "b": "label", "*": "qualif"}, "073": {"a": "ean", "b": "qualif"},
 "101": {"a": "lang", "c": "lang_orig", "*": "lang_other"}, "102": {"a": "country"}, "120": {"*": "code"}, "128": {"b": "ensemble", "c": "soloist", "*": "code"}, "123": {"*": "mathcode"},
 "181": {"c": "content"}, "182": {"c": "media"},
 "200": {"a": "title", "c": "title_diff", "e": "title_other", "f": "resp", "g": "resp", "h": "part_no", "i": "part_title", "b": "gmd", "d": "parallel", "v": "volume"},
 "205": {"*": "edition"}, "206": {"*": "carto_math"}, "207": {"*": "numbering"}, "208": {"*": "music_format"},
 "210": {"a": "place", "b": "address", "c": "publisher", "d": "date", "e": "print_place", "f": "address", "g": "printer", "h": "print_date",
         "r": "imprint_transcribed", "s": "imprint_transcribed"},
 "230": {"*": "file_type"}, "215": {"a": "extent", "c": "illus", "d": "dims", "e": "accomp"}, "225": {"*": "series"},
 "321": {"*": "note"}, "325": {"u": "url", "*": "repro"}, "326": {"*": "frequency"}, "327": {"*": "contents"}, "329": {"*": "review"}, "330": {"*": "abstract"}, "323": {"*": "contents"},
 "423": {"*": "analytic_title"}, "454": {"*": "orig_title"}, "464": {"*": "contents"},
 "500": {"*": "uniform"}, "501": {"*": "form_title"}, "503": {"*": "form_title"},
 "510": {"a": "parallel", "*": "parallel_other"}, "512": {"*": "variant"}, "517": {"*": "variant"}, "518": {"*": "variant"}, "520": {"*": "variant"}, "532": {"*": "variant"},
 "530": {"*": "key_title"}, "531": {"*": "abbr_title"}, "540": {"*": "added_title"},
 "608": {"*": "genre"}, "620": {"a": "capture_country", "d": "capture_place", "e": "capture_place", "f": "capture_date", "*": "capture_place"},
 "675": {"a": "class"}, "676": {"a": "class", "*": "class_other"}, "686": {"a": "class", "*": "class_other"},
 "716": {"*": "label"}, "801": {"*": "admin"}, "802": {"*": "admin"}, "856": {"u": "url", "*": "repro"}, "930": {"*": "holding"}, "316": {"*": "holding"},
}
# UNIMARC 214 second indicator (IFLA update 2017): 0 publication, 1 production, 2 distribution, 3 manufacture, 4 copyright
UM214 = {"0": UM["210"], " ": UM["210"],
         "1": {"a": "prod_place", "b": "address", "c": "producer", "d": "prod_date", "*": "imprint_transcribed"},
         "2": {"a": "dist_place", "b": "address", "c": "distributor", "d": "dist_date", "*": "imprint_transcribed"},
         "3": {"a": "print_place", "b": "address", "c": "printer", "d": "print_date", "*": "imprint_transcribed"},
         "4": {"d": "copyright_date", "*": "imprint_transcribed"}}
# INTERMARC 260 second indicator, read off the 214 the BnF's UNIMARC gives for it: 1 → #0 publication, 2 and 4 → #2 distribution
IM260 = {i: {"a": "dist_place", "b": "address", "c": "distributor", "d": "dist_date", "i": "copyright_date", "*": "date_other"} for i in "24"}
SKIP = {"im": set("w0123456789") | {"zz"}, "um": set("0123456789")}   # links, control and authority subfields: never a display value
def _terms():
    import os
    rows = [l.rstrip("\n").split("\t") for l in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "terms.tsv"), encoding="utf-8") if l[0] != "#"]
    return {(t, c, v): term for t, c, v, _, term in rows}
TERMS = _terms()
# the codes of three letters of INTERMARC 285 and 286 whose word other fields of the same records give: "1 photogr. nég. sur verre" and $g ver (6 records of 6), "dess. sur calque", "buis et
# bois", "plume, gouache et aquarelle"; pap: "papier albuminé", "papier salé" are the only words in $g that it begins. pal, cyn, pav, msa: not known.
MATERIAL = {"pap": "papier", "ver": "verre", "cal": "calque", "boi": "bois", "aqr": "aquarelle", "gou": "gouache", "plu": "plume", "reh": "rehauts"}
LEVER = {"aa": "Lever topographique", "ad": "Lever photogrammétrique ou stéréographique", "ac": "Photographie aérienne verticale", "az": "Date de création", "bb": "Dessin cartographique", "ba": "Minute"}      # INTERMARC 044 $a, $b, by the letter of the date: 315 of the BnF's UNIMARC
def spelled(tag, c, v):
    """What an INTERMARC code says, in the words of the BnF's UNIMARC of the same records: [(role, value)]. None: v is no code."""
    if tag in ("640", "645") or tag == "833" and c in "lmn":
        t = TERMS.get((tag, c, v)); return [] if not t else [({"m": "audience", "n": "review"}.get(c, "genre") if tag == "833" else "genre", t)]
    if tag == "044" and c + v[:1] in LEVER: return [("note", "%s : %s" % (LEVER[c + v[:1]], v[1:])), ("date_other", v[1:])]
    if tag in ("285", "286") and v in MATERIAL: return [("technique", MATERIAL[v])]
    if tag == "369" and c == "d" and v.isdigit(): return [("audience", "À partir de %s ans" % v)]
    return None
# The word by which the BnF's own UNIMARC and Dublin Core introduce a coded INTERMARC note: (tag, first indicator or None for any) -> word.
# Read off the pairs of the same record in both formats. 265 is the performance described; 315 is another performance, and has no word.
INTRO = {("314", "2"): "Enregistrement", ("314", "3"): "Tournage", ("316", None): "Première diffusion", ("325", None): "Source", ("265", None): "Représentation"}

# heading subfields: name parts that make the identity (required), and qualifiers
HEAD = {("im", "p"): ("amh", "dercqxn"), ("im", "c"): ("ab", "cdeilqnkgu"),
        ("um", "p"): ("abd", "cfgp"), ("um", "c"): ("ab", "cdefgh")}
IM_AGENT = {t: "p" for t in "100 101 103 700 701 702 703 720 721 722 725 726 727".split()}
IM_AGENT.update({t: "c" for t in "110 111 113 710 711 712 713 730 731 732 733 734 735 736 737".split()})
UM_AGENT = {t: "p" for t in "700 701 702 703".split()}
UM_AGENT.update({t: "c" for t in "710 711 712 713".split()})
MAIN = {"im": {"100", "101", "110", "111"}, "um": {"700", "710", "701", "711", "720", "721"}}
FAMILY_TAGS = {"720", "721", "722"}   # UNIMARC families
UM_AGENT.update({t: "c" for t in FAMILY_TAGS})

IM_SUBJ = {"600": "person", "601": "title", "602": "title", "603": "title", "605": "nametitle", "606": "topic", "607": "geo", "608": "genre",
           "609": "topic", "610": "corp", "615": "topic", "616": "topic", "617": "geo", "619": "free", "620": "free", "649": "free", "689": "free", "604": "nametitle"}
KIND_615 = {"0": "person", "1": "corp", "2": "corp", "5": "title", "6": "topic", "7": "geo"}     # INTERMARC 615, heading of another list ($2): its second indicator says of what, as the last figure of 60X
UM_SUBJ = {"600": "person", "601": "corp", "602": "family", "604": "nametitle", "605": "title", "606": "topic", "607": "geo", "608": "genre",
           "610": "free", "615": "topic", "616": "corp"}
IM745 = {"3": "link_id", "k": "note", "*": "uniform"}        # $k: the number of the print in a printed catalogue (Hennin, 8088)
LINKS = {"im": {"410", "421", "422", "423", "430", "431", "432", "433", "440", "450", "451", "452", "455", "460", "461", "470", "480", "490", "763", "765", "770", "772", "775", "780", "785", "787", "790"},
         "um": {str(t) for t in range(410, 489)} - {"423", "454", "464"}}

# UNIMARC function code -> MARC 21 relators (UNIMARC Appendix C gives the first; the others say the same or a narrower term)
UM_REL = {k: set(v.split()) for k, v in {
 "005": "act prf", "010": "adp", "018": "aut anm", "020": "ann", "030": "arr", "040": "art", "050": "asg", "060": "asn", "065": "auc", "070": "aut", "072": "aqt aut ant",
 "075": "aft", "080": "aui wpr win", "090": "aud", "100": "ant", "110": "bnd", "120": "bdd", "130": "bkd", "140": "bjd", "150": "bpd", "160": "bsl",
 "170": "cll", "180": "ctg", "190": "cns", "195": "cnd chr", "200": "chr", "205": "clb ctb", "207": "cmm act", "210": "cmm", "212": "cwt wac", "220": "com", "230": "cmp",
 "240": "cmt", "245": "ccp", "250": "cnd", "255": "csl", "257": "ctb com", "260": "cph", "270": "crr", "273": "cur", "275": "dnc prf", "280": "dte", "290": "dto",
 "295": "dgg", "300": "drt fmd tld", "310": "dst", "320": "dnr", "330": "dub", "340": "edt", "350": "egr", "360": "etr", "365": "exp", "370": "flm",
 "380": "frg", "390": "fmo own col", "395": "fon", "400": "fnd", "410": "grt art prm", "420": "hnr", "430": "ilu", "440": "ill", "450": "ins", "460": "ive",
 "470": "ivr", "480": "lbt", "490": "lse", "500": "lso", "510": "ltg", "520": "lyr", "530": "mte egr", "540": "mon", "545": "mus itr prf", "550": "nrt spk prf",
 "555": "opn", "560": "org", "570": "oth ctb", "580": "ppm", "590": "prf mus", "595": "res", "600": "pht", "605": "pre", "610": "prt", "620": "pop",
 "630": "pro", "632": "ard prd", "633": "prd", "635": "prg", "637": "pdr", "640": "pfr", "650": "pbl", "651": "pbd", "660": "rcp", "670": "rce", "673": "rth",
 "675": "rev", "677": "rtm", "680": "rbr", "690": "aus sce", "695": "sad", "700": "scr", "705": "scl", "710": "sec red", "720": "sgn", "721": "sng prf voc", "723": "spn",
 "725": "stn", "727": "ths", "730": "trl", "740": "tyd", "750": "tyg", "753": "vdr sll", "755": "voc sng prf", "760": "wde wdc egr", "770": "wam"}.items()}
# INTERMARC function code -> (label in the BnF référentiel, MARC 21 relators that say it)
IM_REL = {k: set(v.split()) for k, v in {
 "0010": "adp", "0020": "ann", "0030": "pht oth", "0040": "ann", "0050": "arr", "0060": "aut com", "0070": "aut", "0072": "ant aqt aut", "0080": "aut aus", "0090": "anm", "0100": "aut cre ccp org",
 "0110": "aut crp", "0120": "cwt wac aut", "0130": "wam", "0140": "cll", "0150": "ctg", "0160": "chr", "0170": "clb ctb", "0180": "col com", "0190": "pat fnd", "0200": "cur",
 "0210": "com", "0220": "cmp", "0230": "ccp dsr", "0240": "pdr", "0250": "csl sad", "0260": "aut ctb", "0270": "scr", "0280": "crr pfr", "0290": "dte", "0300": "dto",
 "0310": "ill art drm", "0312": "ill art dsr", "0314": "ill art", "0320": "rcp", "0330": "pbd edt", "0340": "aud aus aut", "0350": "aut drt", "0360": "edt", "0365": "exp",
 "0370": "isb oth", "0380": "grt bkd dsr", "0390": "srv ctg", "0400": "srv ctg", "0410": "egr etr prm", "0420": "egr", "0430": "arr", "0440": "ill", "0450": "ivr", "0460": "rpt",
 "0470": "lbt", "0480": "ltg", "0485": "prm art", "0490": "mcp scl", "0500": "sgd drt", "0510": "lyr", "0520": "art pnc", "0530": "pht", "0540": "aft", "0550": "aui wpr win",
 "0560": "pre", "0570": "pro prd", "0580": "pro", "0590": "prg dvp", "0600": "prg", "0610": "drt fmd flm", "0620": "red aut sec", "0630": "aus sce", "0640": "scl", "0650": "sgn",
 "0660": "grt", "0670": "tst", "0680": "trl", "0690": "ccp cre org", "0700": "ann com", "0710": "ilu", "0720": "rev", "0730": "trc", "0740": "mte", "0750": "art", "0760": "egr mte",
 "0770": "arr", "0780": "arr", "0790": "arr", "0800": "aut", "0810": "pdr", "0820": "rbr", "0830": "ltr", "0900": "prg pgm", "0910": "ldr", "0920": "ive", "0980": "aut oth ctb", "0990": "aut oth ctb",
 "1010": "act prf", "1017": "prf act cmm", "1018": "prf sng", "1020": "prf", "1030": "sng prf voc", "1040": "cnd msd", "1050": "ppt prf", "1060": "dnc prf", "1080": "cnd", "1090": "prf", "1100": "itr mus prf",
 "1110": "nrt spk prf voc", "1840": "prf", "1850": "prf", "1860": "prf rcp mxr arr", "1990": "prf mus",
 "2020": "drt asn oth", "2050": "clr", "2060": "tcd csl", "2080": "cst", "2090": "std prs", "2095": "prs std", "2100": "ard adi", "2120": "msd", "2130": "res", "2140": "lgd", "2145": "lgd", "2170": "caster", "2190": "bkd",
 "2230": "flm edm", "2235": "flm edm", "2240": "pht", "2250": "cng vdg", "2255": "cng", "2270": "bnd", "2280": "std", "2300": "sds rce", "2305": "rce", "2310": "tyg", "2360": "grt bkd",
 "3010": "auc", "3020": "lse", "3040": "exp", "3050": "ppm", "3060": "prt", "3080": "pro", "3090": "pht dtm", "3120": "fnd pat spn", "3130": "cph", "3140": "pmn", "3150": "pro", "3160": "pro", "3170": "pro",
 "3180": "spn", "3190": "dst brd dtr", "3200": "pro", "3210": "dst", "3220": "", "3250": "pbl", "3260": "bsl prt pbl", "3280": "bsl", "3300": "vdr sll bsl", "3310": "egr", "3320": "prt", "3990": "pbl dst",
 "4010": "fmo", "4020": "dto ins sgn", "4030": "col fmo", "4040": "dnr", "4070": "ins", "4080": "dte rcp", "4090": "fmo", "4140": "bnd", "4150": "sll vdr", "4170": "ann", "4210": "dpt", "9990": "oth ctb asn"}.items()}

def rel_ok(fmt, code):
    """MARC relators that say what a source function code says; None when the code is unknown here."""
    if fmt == "um": return UM_REL.get(code)
    if code in IM_REL: return IM_REL[code]
    base = code[:3] + "0"
    if code[0] == "1": return {"sng", "prf", "voc"} if "1120" <= code <= "1209" else {"mus", "itr", "prf"} | ({"sng", "voc"} if code in ("1807", "1800", "1810", "1817", "1818", "1820", "1827", "1828") else set())
    if code[3:] in "1234" and base in IM_REL: return IM_REL[base]
    return None

def certainty(fmt, code):
    """INTERMARC function suffix: 1 présumé (probable), 3 prétendu (claimed, not held true)."""
    if fmt != "im" or code[:1] not in "0": return None
    return {"1": "présumé", "3": "prétendu"}.get(code[3:])

# The label of each function code. INTERMARC: as the BnF writes it after the same name in its Dublin Core ("Volat, Gérard. Auteur
# du texte"). UNIMARC: Appendix C, in the BnF's French edition. Two codes may share a label.
# 4030 is 390, former owner, in the UNIMARC that the BnF makes of the same records (cb457129832, cb48507837p).
def label_key(s): return re.sub(r"\W+", " ", s.replace("œ", "oe").replace("’", "'")).strip().lower()
def _labels(t):
    out = {}
    for x in " ".join(t.split("\n")).split("|"): out.setdefault(label_key(x.strip()[len(x.split()[0]) + 1:]), set()).add(x.split()[0])
    return out
# functions toward one copy; a word that is true of them all ("Intervenant sur l'exemplaire") is less than the function, and not false
COPY_CODES = {"im": ("4010", "4020", "4030", "4040", "4070", "4080", "4090", "4140", "4150", "4170", "4210"), "um": ("390", "320", "110", "753", "450", "020", "280")}
def of_copy(fmt, code): return level(fmt, code) == "item" or code in COPY_CODES[fmt]
LABEL = {"im": _labels("""0010 Adaptateur|0050 Arrangeur|0070 Auteur du texte|0071 Auteur présumé du texte|0072 Auteur adapté|0080 Auteur de l'argument|0110 Auteur de
lettres|0120 Auteur du commentaire|0150 Cartographe|0160 Chorégraphe|0170 Collaborateur|0190 Commanditaire du contenu|0220 Compositeur|0230
Concepteur|0250 Conseiller scientifique|0300 Dédicateur|0310 Dessinateur|0312 Dessinateur du modèle|0314 Dessinateur de l'oeuvre reproduite|0320
Destinataire de lettres|0330 Directeur de publication|0350 Dramaturge|0360 Éditeur scientifique|0370 Autorité émettrice de monnaie|0410 Graveur|0420
Graveur en lettres|0430 Harmonisateur|0440 Illustrateur|0470 Librettiste|0485 Sérigraphe|0490 Médailleur|0500 Metteur en scène|0505 Assistant metteur
en scène|0510 Parolier|0520 Peintre|0530 Photographe|0550 Préfacier|0560 Présentateur|0570 Producteur artistique|0590 Développeur|0600
Programmeur|0610 Réalisateur|0620 Rédacteur|0630 Scénariste|0640 Sculpteur|0642 Sculpteur du modèle|0680 Traducteur|0690 Créateur de spectacle|0745
Atelier monétaire|0880 Créateur de l'objet|0900 Programmateur|0920 Participant|0990 Auteur ou responsable intellectuel|0BE0 Créateur de l'estampe|1010
Acteur|1030 Chant|1040 Direction d'orchestre|1060 Danse|1080 Direction de choeur|1110 Voix parlée|1120 Soprano|1130 Mezzo-soprano|1140 Alto (voix)|1150 Ténor|1160 Baryton (voix)|1170
Baryton-basse|1180 Basse (voix)|1240 Contrebasse|1280 Guitare|1450 Saxophone|1490 Cornet à pistons|1520 Trombone|1560 Piano|1760 Synthétiseur|1780 Orchestre|1790
Ensemble instrumental|1797 Groupe instrumental|1800 Choeur mixte|1807 Choeur à voix égales|1817 Groupe vocal|1827 Groupe vocal et instrumental|1850
Disc jockey|1860 Remixeur|1950 Performeur|1990 Interprète|3050 Fabricant du papier|3060 Imprimeur|3210 Distributeur|4010 Ancien possesseur|4030 Ancien possesseur|4040 Donateur|4020 Auteur de l'envoi|4140 Relieur|4150 Vendeur|4210 Dépositaire|0200 Commissaire d'exposition|0210 Compilateur|0290 Dédicataire|2305 Ingénieur du son|%s3250 Éditeur commercial|3260 Libraire|9990
Fonction indéterminée""" % "".join(k + " Intervenant sur l'exemplaire|" for k in COPY_CODES["im"])),
 "um": _labels("""005 Acteur|205 Collaborateur|010 Adaptateur|030 Arrangeur|040 Artiste|070 Auteur|080 Préfacier, etc.|100 Antécédent bibliographique|160 Libraire|180 Cartographe|200
Chorégraphe|212 Auteur du commentaire|230 Compositeur|245 Concepteur|250 Chef d'orchestre|290 Dédicateur|300 Metteur en scène ou réalisateur|310
Distributeur|340 Éditeur scientifique|350 Graveur|440 Illustrateur|460 Personne interviewée|480 Librettiste|520 Parolier|545 Musicien|550
Narrateur|560 Instigateur|570 Fonction indéterminée|580 Fabricant du papier|590 Interprète|600 Photographe|610 Imprimeur|630 Producteur|635
Programmeur|650 Éditeur commercial|651 Directeur de publication|660 Destinataire de lettres|690 Scénariste|695 Conseiller scientifique|705
Sculpteur|710 Secrétaire|721 Chanteur|730 Traducteur|390 Ancien possesseur|320 Donateur|075 Auteur de la postface, du colophon, etc.|470 Intervieweur|220 Compilateur|273 Commissaire d'exposition|280 Dédicataire|275 Danseur|450 Auteur de l'envoi|670 Ingénieur du son|700 Copiste|110 Relieur|753 Vendeur|%s""" % "|".join(k + " Intervenant sur l'exemplaire" for k in COPY_CODES["um"]))}

# More labels, each the one that the BnF's Dublin Core writes after the name, in the records whose heading has that one function; for the
# instruments and voices of UNIMARC (three letters), the label of the INTERMARC function of the same heading.
_MORE = {"im": """0010 Adaptateur|0020 Agence de publicité (création)|0030 Agence photographique (commanditaire)|0040 Notes éditoriales|0050 Arrangeur|0060 Rédaction d'une notice descriptive|0070 Auteur du texte|0071 Auteur présumé du texte|0072 Auteur adapté|0073 Auteur prétendu du texte|0080 Auteur de l'argument|0090 Auteur de l'animation|0100 Auteur de l'idée originale|0110 Auteur de lettres|0120 Auteur du commentaire|0123 Auteur prétendu du commentaire|0150 Cartographe|0152 Cartographe du modèle|0160 Chorégraphe|0170 Collaborateur|0180 Collecteur|0190 Commanditaire du contenu|0200 Commissaire d'exposition|0210 Compilateur|0220 Compositeur|0221 Compositeur présumé|0230 Concepteur|0250 Conseiller scientifique|0260 Continuateur|0290 Dédicataire|0300 Dédicateur|0310 Dessinateur|0311 Dessinateur présumé|0312 Dessinateur du modèle|0314 Dessinateur de l'oeuvre reproduite|0320 Destinataire de lettres|0321 Destinataire de lettres présumé|0330 Directeur de publication|0340 Dialoguiste|0350 Dramaturge|0360 Éditeur scientifique|0365 Expert|0370 Autorité émettrice de monnaie|0371 Autorité émettrice de monnaie présumée|0373 Autorité émettrice de monnaie prétendue|0375 Émetteur|0376 Émetteur présumé|0377 Émetteur prétendu|0380 Graphiste|0410 Graveur|0412 Graveur du modèle|0420 Graveur en lettres|0422 Graveur en lettres du modèle|0430 Harmonisateur|0440 Illustrateur|0450 Interviewer|0470 Librettiste|0485 Sérigraphe|0490 Médailleur|0500 Metteur en scène|0505 Assistant metteur en scène|0510 Parolier|0520 Peintre|0522 Peintre du modèle|0530 Photographe|0534 Photographe de l'oeuvre reproduite|0540 Postfacier|0550 Préfacier|0560 Présentateur|0570 Producteur artistique|0580 Producteur d'un fonds d'archives|0590 Développeur|0600 Programmeur|0610 Réalisateur|0620 Rédacteur|0630 Scénariste|0640 Sculpteur|0642 Sculpteur du modèle|0650 Signataire|0660 Technicien graphique|0680 Traducteur|0690 Créateur de spectacle|0700 Auteur de la collation|0730 Transcripteur|0740 Monétaire|0745 Atelier monétaire|0748 Magistrat monétaire|0750 Orfèvre|0790 Auteur de la réduction musicale|0810 Directeur d'atelier|0870 Fondateur de la publication|0880 Créateur de l'objet|0891 Plasticien|0900 Programmateur|0920 Participant|0930 Vidéaste|0980 Auteur ou responsable intellectuel (autre)|0990 Auteur ou responsable intellectuel|0BE0 Créateur de l'estampe / Créatrice de l'estampe|0BE0 Graveur (Manifestation)|1010 Acteur|1017 Humoriste|1030 Chant|1040 Direction d'orchestre|1050 Marionnettiste|1050 Metteur en scène|1060 Danse|1080 Direction de choeur|1110 Voix parlée|1120 Soprano|1130 Mezzo-soprano|1140 Alto (voix)|1150 Ténor|1160 Baryton (voix)|1170 Baryton-basse|1180 Basse (voix)|1210 Violon|1230 Violoncelle|1240 Contrebasse|1280 Guitare|1299 Guitare basse électrique|1350 Banjo|1360 Cithare|1420 Clarinette|1450 Saxophone|1460 Basson|1470 Trompette|1490 Cornet à pistons|1520 Trombone|1550 Harmonica|1560 Piano|1630 Accordéon|1650 Batterie|1667 Percussions|1700 Vibraphone|1760 Synthétiseur|1767 Instrument électronique|1780 Orchestre|1790 Ensemble instrumental|1797 Groupe instrumental|1800 Choeur mixte|1807 Choeur à voix égales|1810 Ensemble vocal|1817 Groupe vocal|1820 Ensemble vocal et instrumental|1827 Groupe vocal et instrumental|1840 Bruitages|1850 Disc jockey|1860 Remixeur|1950 Performeur|1980 Interprète (autre)|1990 Interprète""",
 "um": """018 Auteur de l'animation|090 Dialoguiste|330 Auteur présumé|410 Technicien graphique|bco Cornet à pistons|btb Trombone|btr Trompette|cmi Choeur mixte|cve Groupe vocal|czz Choeur à voix égales|esy Synthétiseur|eun Instrument électronique|kac Accordéon|kpf Piano|mha Harmonica|oie Groupe instrumental|oun Orchestre|pds Batterie|pvi Vibraphone|sdb Contrebasse|svc Violoncelle|svl Violon|tbj Banjo|tgu Guitare|tzi Cithare|vbr Baryton-basse|vbs Basse (voix)|vms Mezzo-soprano|vre Voix parlée|vso Soprano|vte Ténor|wba Basson|wcl Clarinette|wsa Saxophone"""}
# the same, read on the lots of 2027-01: UNIMARC functions by the label of the BnF's Dublin Core. 330 is there for INTERMARC 0071 (présumé) and 0073 (prétendu): UNIMARC does not say which, a label
# that names both is true. 365, "Expert" in Appendix C, stands for INTERMARC 0060.
_MORE["um"] += """|070 Auteur du texte|075 Postfacier|080 Préfacier|195 Direction de choeur|207 Humoriste|250 Direction d'orchestre|257 Continuateur|275 Danse|300 Réalisateur|330 Auteur présumé ou prétendu|330 Auteur présumé du texte|365 Expert|365 Rédaction
d'une notice descriptive|460 Participant|560 Commanditaire du contenu|605 Présentateur|630 Producteur artistique|635 Développeur|710 Rédacteur|721 Chant"""
_MORE["im"] += """|3150 Producteur|3160 Producteur|3170 Producteur|3310 Graveur|0030 Agence photographique|0071 Auteur du texte (incertain)|0120 Auteur du commentaire (audiovisuel)|0220 Compositeur de l'oeuvre adaptée|0312 Créateur de l'oeuvre source (Dessinateur)|0360 Éditeur intellectuel|0522 Créateur de l'oeuvre source (Peintre)|0990 Créateur de l'oeuvre"""
def words_of(t):
    """A label and, as the BnF writes some since 2024, its feminine: "Traducteur / Traductrice"."""
    return label_key(t.split(" / ")[0]) if " / " in t else label_key(t)
for _f, _t in _MORE.items():
    for _k, _v in _labels(_t).items(): LABEL[_f][_k] = LABEL[_f].get(_k, set()) | _v

# functions that are not "primary responsibility for making the content" (DCMES creator; MARC 21 1XX; MODS usage primary)
def secondary(fmt, code):
    if fmt == "im":
        return code[:1] in "234" or code[:3] + "0" in {"0040", "0120", "0130", "0190", "0250", "0280", "0290", "0320", "0330", "0360", "0440", "0540", "0550", "0560", "0570", "0580", "0660", "0680", "0700", "0710", "0820"}
    return code in {"020", "075", "080", "110", "120", "130", "150", "160", "190", "210", "212", "255", "260", "270", "280", "290", "310", "320", "340", "365", "380", "390", "400", "420", "430", "440",
                    "490", "500", "540", "580", "605", "610", "620", "630", "633", "637", "640", "650", "651", "660", "670", "680", "695", "700", "723", "725", "727", "730", "740", "750", "753", "770"}
def performer(fmt, code): return code[:1] == "1" if fmt == "im" else code in {"005", "250", "275", "545", "550", "590", "721", "755"}
def authorial(fmt, code):
    return (code in {"0070", "0220", "0110", "0210"}) if fmt == "im" else code in {"070", "230", "220"}
def level(fmt, code):
    """LRMoo: which creation event an agent of this function belongs to (F27/F28 'expression', F30 'manifestation', F32/F5 'item')."""
    if fmt == "im":
        if code[0] == "4": return "item"
        if code[0] == "3": return "manifestation"
        return "expression"
    if code in {"390", "320", "110"}: return "item"
    if code in {"160", "310", "580", "610", "620", "650", "750", "753", "740", "120", "130", "150"}: return "manifestation"      # 651, director of a publication: not one who issues it; the BnF writes him creator or contributor
    return "expression"

LDR06 = {"si3": "kg", "txt": "at", "ntm": "cd", "cri": "ef", "crm": "ef", "prm": "j", "snd": "ij", "spw": "i", "tdi": "g", "sti": "k", "tdf": "r", "cod": "m", "cop": "m", "crd": "m", "tcm": "cd", "tct": "at"}

# LRMoo 1.0 (cidoc-crm.org/extensions/lrmoo, read as published): class -> superclass, property -> (domain, range)
LRM = "http://iflastandards.info/ns/lrm/lrmoo/"; CRM = "http://www.cidoc-crm.org/cidoc-crm/"; RDF_TYPE = "http://www.w3.org/1999/02/22-rdf-syntax-ns#type"
LRM_CLASS = {"F1_Work": "E89_Propositional_Object", "F2_Expression": "E73_Information_Object", "F3_Manifestation": "E73_Information_Object", "F5_Item": "E24_Physical_Human-Made_Thing",
 "F11_Corporate_Body": "E74_Group", "F12_Nomen": "E41_Appellation", "F18_Serial_Work": "F1_Work", "F27_Work_Creation": "E65_Creation", "F28_Expression_Creation": "E65_Creation", "F30_Manifestation_Creation": "E65_Creation",
 "F31_Performance": "E7_Activity", "F32_Item_Production_Event": "E12_Production", "F33_Reproduction_Event": "F32_Item_Production_Event", "F36_Script_Conversion": "E29_Design_or_Procedure", "F39_Family": "E74_Group", "F55_Collective_Agent": "E39_Actor"}
W, X, M, I, N = "F1_Work", "F2_Expression", "F3_Manifestation", "F5_Item", "F12_Nomen"
LRM_PROP = {"R1_is_logical_successor_of": (W, W), "R2_is_derivative_of": (W, W), "R3_is_realised_in": (W, X), "R4_embodies": (M, X), "R5_has_component": (X, X), "R7_exemplifies": (I, M), "R8_combines": (N, N),
 "R10_is_member_of": (W, "E28_Conceptual_Object"), "R11_has_issuing_rule": ("F18_Serial_Work", "E29_Design_or_Procedure"), "R15_has_fragment": (X, "E90_Symbolic_Object"), "R16_created": ("F27_Work_Creation", W),
 "R17_created": ("F28_Expression_Creation", X), "R19_created_a_realisation_of": ("F28_Expression_Creation", W), "R24_created": ("F30_Manifestation_Creation", M), "R27_materialized": ("F32_Item_Production_Event", M),
 "R28_produced": ("F32_Item_Production_Event", I), "R29_reproduced_object": ("F33_Reproduction_Event", I), "R30_reproduced_publication": ("F33_Reproduction_Event", M), "R33_has_string": (N, None), "R35_is_specified_by": (N, X),
 "R36_uses_script_conversion": (N, "F36_Script_Conversion"), "R54_has_language": (N, "E56_Language"), "R56_has_related_form": (N, N), "R67_has_part": (W, W), "R68_is_inspired_by": (W, "E1_CRM_Entity"), "R69_has_physical_form": (M, "E55_Type"),
 "R70_has_dimension": (M, "E54_Dimension"), "R71_has_part": (M, M), "R73_takes_representative_attribute_from": (W, X), "R74_uses_expression_of": (W, W), "R75_incorporates": (X, X), "R76_is_derivative_of": (X, X),
 "R77_accompanies_or_complements": (W, W), "R78_has_alternate": (M, M), "R79_has_representative_expression_attribute": (W, "E55_Type"), "R80_performed": ("F31_Performance", W), "R81_recorded": ("F28_Expression_Creation", "F31_Performance")}
CRM_GONE = set("E38 E40 E44 E45 E46 E47 E48 E49 E50 E51 E75 E82 E84".split())   # classes CIDOC CRM 7.1 no longer has
