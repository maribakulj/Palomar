"""Published schemas, from local copies: the Library of Congress XSDs (MODS, MARCXML) and the JSON Schemas of Linked Art."""
import json, os, re, sys
from lxml import etree
from source import PARSER

class XSD:
    """MODS imports two schemas by URL: they are resolved to files of --vocab."""
    def __init__(self, d):
        self.s = {}
        if not d: return
        class R(etree.Resolver):
            def resolve(s, url, i, ctx):
                n = os.path.basename(url)
                if n in ("xlink.xsd", "xml.xsd"): return s.resolve_filename(os.path.join(d, n), ctx)
        p = etree.XMLParser(no_network=True); p.resolvers.add(R())
        for t, f in (("mods", "mods-3-7.xsd"), ("marc21", "MARC21slim.xsd")):
            try: self.s[t] = etree.XMLSchema(etree.parse(os.path.join(d, f), p))
            except (OSError, etree.Error) as e: print("schema %s not used: %s" % (f, e), file=sys.stderr)
    def check(self, t, path):
        x = self.s.get(t)
        if not x: return []
        x.validate(etree.parse(path, PARSER)); return [(e.line, e.message) for e in x.error_log]

TYPES = {"object": dict, "array": list, "string": str, "boolean": bool, "null": type(None)}
class LinkedArt:
    """The part of JSON Schema the Linked Art schemas use; a keyword this class does not know stops the check with an error."""
    FILE = {"LinguisticObject": "text", "VisualItem": "image", "PropositionalObject": "abstract", "DigitalObject": "digital", "HumanMadeObject": "object", "Activity": "event", "Event": "event", "Set": "set"}
    IGNORED = {"Title", "$schema", "$id", "title", "description", "examples", "$defs", "$comment", "format", "default", "deprecated"}
    def __init__(self, d):
        self.s = {}; d = d and os.path.join(d, "la")
        for f in sorted(os.listdir(d)) if d and os.path.isdir(d) else []:
            if f.endswith(".json"): self.s[f[:-5]] = json.load(open(os.path.join(d, f), encoding="utf-8"))
        if not self.s: print("Linked Art schemas (--vocab/la) not used", file=sys.stderr)
    def check(self, o):
        if not self.s: return []
        f = self.FILE.get(o.get("type"))
        if f not in self.s: return [("", "class %r has no Linked Art endpoint" % o.get("type"))]
        return list(self.errors(o, self.s[f], f, ""))
    def target(self, ref, f):
        u, _, path = ref.partition("#"); f = os.path.basename(u)[:-5] if u else f; s = self.s[f]
        for k in path.strip("/").split("/") if path.strip("/") else []: s = s[k]
        return s, f
    def errors(self, x, s, f, p):
        """Yield (path, message). Of a failed choice (anyOf, oneOf), only the errors of the branch that fits best: the one of the
        right class (its constants hold), with the fewest errors."""
        for k, v in s.items():
            if k == "$ref": t, g = self.target(v, f); yield from self.errors(x, t, g, p)
            elif k == "allOf":
                for t in v: yield from self.errors(x, t, f, p)
            elif k in ("anyOf", "oneOf"):
                es = [list(self.errors(x, t, f, p)) for t in v]
                if all(es): yield from min(es, key=lambda e: (any(m.startswith("is not '") for _, m in e), len(e)))
            elif k == "type":
                if not isinstance(x, TYPES.get(v, (int, float))): yield p, "is not of type " + v
            elif k == "const":
                if x != v: yield p, "is not %r" % v
            elif k == "enum":
                if x not in v: yield p, "is not one of %s" % str(v)[:80]
            elif k == "pattern":
                if isinstance(x, str) and not re.search(v, x): yield p, "does not match " + v
            elif k == "minItems":
                if isinstance(x, list) and len(x) < v: yield p, "has fewer than %d items" % v
            elif k == "maxItems":
                if isinstance(x, list) and len(x) > v: yield p, "has more than %d items" % v
            elif k == "items":
                if isinstance(x, list):
                    for y in x: yield from self.errors(y, v, f, p + "[]")
            elif k == "required":
                if isinstance(x, dict):
                    for q in v:
                        if q not in x: yield p, "lacks " + q
            elif k == "properties":
                if isinstance(x, dict):
                    for q, t in v.items():
                        if q in x: yield from self.errors(x[q], t, f, p + "." + q)
            elif k == "additionalProperties":
                if v is False and isinstance(x, dict):
                    for q in x:
                        if q not in s.get("properties", {}): yield p, "may not have " + q
            elif k not in self.IGNORED: raise NotImplementedError("JSON Schema keyword " + k)
