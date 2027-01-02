"""The entities of an imprint. A Place or an actor of RDF and Linked Art is one thing, known by its name: "Chicago", "Masson". What the book or the
cataloguer says around the name ("impr. en Espagne", "puis Chicago", "Paris, Masson", "Druck von B. Paul") is the wording of a statement, and is right
only there. ISBD area 4 and RDA 2.8 transcribe; CIDOC CRM E41 and Linked Art Name are "the name of" the entity."""
import re
from source import toks
VERBS = r"impr?\.|imprim\w*|impress\w*|impreso|printed|gedruckt|druck|stampat\w*|excud\w*|publi(?:é|shed)\w*|édité\w*|achevé|distribu\w*|diffus\w*|vertrieb\w*|vend(?:u|ido)\w*|se vend\w*|typis|sumptibus|impensis"
PLACE_WORDING = re.compile(r"\b(?:%s)(?!\w)|\b(?:officin\w*|librairie|libr\.|apud|chez|éditions?|éd\.|editions?|ediciones|publications|publishers?|publishing|verlag|press|academy press|imprimeur|libraire)(?!\w)" % VERBS, re.I)
SEVERAL = re.compile(r"(?:^|\s)(?:puis|i\.\s?e\.|etc\.?|&|;)(?:\s|$)|\s(?:et|and|und|y|e)\s(?=[A-ZÀ-Þ])|\s;|;\s", re.I); ALSO = re.compile(r"\s(?:et|and|und|y|e)\s(?=[A-ZÀ-Þ])")
COUNTRY_AND = re.compile(r"Trini(dad|té)|Bosni|Antigua|Saint[- ]Kitts|São Tomé|Sao Tom|Serbi[ae]|Terre-Neuve|Newfoundland|Tyne|Wallis", re.I)       # one place whose name holds "et"
STREET = re.compile(r"\b(?:rue|ruë|avenue|av\.|boulevard|bd|quai|place|street|road|strasse|straße|via|calle|allée|chemin)\b.*\d|\d.*\b(?:rue|ruë|avenue|av\.|boulevard|bd|quai|street|road|strasse|straße|calle|allée|chemin)\b", re.I)
SENTENCE = re.compile(r"\b(?:M\.? ?D\.? ?[CLXVI]|1[4-9]\d\d\b|20[0-2]\d\b)|\.\s+-\s|\w{3,}\.\s+[A-ZÀ-Þ]\w{2,}", re.U)        # a date, or a second sentence
NO_PLACE = re.compile(r"\W*(?:s\.?\s?l\.?(?:\W.*)?|lieux? (?:divers|non .*)|sans lieu.*|édition non .*|@.*)", re.I)
PREPOSITION = re.compile(r"(?:À|A|In|En|Zu|Te|Tot|Ex|Pro|Impressum|Chez)\s+[A-ZÀ-Þ]"); GALICIAN = re.compile(r"A (?:Coruña|Estrada|Guarda|Pobra|Rúa|Cañiza|Ponte)")
REGION = re.compile(r"""(?:U\.? ?S\.? ?A\.?|U\. ?K\.?|UK|[A-Z]{2}|[A-Z]\. ?[A-Z]\.?|Calif\.?|Cal|Conn|Conne[c]ticut|Mass|Md|Ill|Ind|Fla|La|Mo|Pa|Va|Wash|Tex|Ont|Minn|Mich|Wis|Ariz|Colo|Ga|Ohio|Iowa|Utah|Ny|R\.? ?P\.? ?C\.?|RPC
|New (?:York|Jersey|Mexico|Hampshire|South Wales)|California|Florida|Illinois|Indiana|Texas|Louisian[ea]|Michigan|Ontario|Québec|Virginia|England|Scotland|Wales|Ireland|United[- ]Kingdom|Canada|France|Belgi(?:um|que)|Suisse|Switzerland|Allemagne|Germany|Deutschland|Ostdsch|Espagne|Spain|España
|Ital(?:ie|ia|y)|Autriche|Austria|Liechtenstein|Luxembourg|Netherlands|Pays-Bas|Portugal|Danemark|Denmark|Suède|Sweden|Norvège|Norway|Finlande|Finland|Pologne|Poland|Russie|Russia|Ukraine|Roumanie|Hongrie|Grèce|Greece|Turquie|Turkey|Malte|Malta|Chypre|Cyprus|Israël|Israel|Liban|Lebanon|Égypte|Egypte|Egypt
|Miṣr|al-Maġrib|Maroc|Morocco|Algérie|Tunisie|Sénégal|Cameroun|Cameroon|Mali|Madagascar|Inde|India|Chine|China|Japon|Japan|Corée.*|Korea|Vietnam|Thaïlande|Singapore|Australi[ae]|New Zealand|Mexico|México|Mexique|Argentin[ae]|República Argentina|Uruguay|Chile|Chili|Brasil|Brésil|Brazil|Colombi[ae]|Perú|Pérou|Cuba|Venezuela|Middlesex|Surrey|Sussex|Kent|Essex|Bretagne|Catalogne|Attique|Morbihan)\.?(?:\s[\d-]+)?""".replace("\n", ""), re.I)
ISLET = re.compile(r"(?:Saint|Sainte|San|Santa|St|Sankt)[- ][\w'’-]+")         # Venise, Saint-Lazare: a place within another
def place(rec, v):
    """What makes of this value more, or other, than the name of one place; None when nothing does. A department or a post code beside the
    name is accepted (01-Péronnas, Paris 75008), and a country or a state after it (Cambridge, Mass.)."""
    if NO_PLACE.fullmatch(v): return "no place at all"
    if PLACE_WORDING.search(v): return "words of the statement"
    if PREPOSITION.match(v) and not GALICIAN.match(v): return "a preposition before the name"
    if STREET.search(v): return "an address"
    if re.search(r"(?:^|\s)(?:puis|i\.\s?e\.|etc\.?)(?:\s|$)|;|\s:|:\s", v) or ALSO.search(v) and not COUNTRY_AND.search(v): return "several places, or a place and another"
    if SENTENCE.search(re.sub(r"\bSt\.\s|\bMt\.\s", "", v)): return "a sentence"
    tail = v.partition(",")[2].strip()
    if tail and not REGION.fullmatch(v.partition(",")[0]) and not all(REGION.fullmatch(x.strip()) or ISLET.fullmatch(x.strip()) for x in tail.split(",")):
        alone = [f.n for f in rec.get("place", "print_place", "prod_place", "dist_place") if toks(f.value) == toks(v)]
        if alone and not any(x.role in ("publisher", "printer", "producer", "distributor") for n in alone for x in rec.fbyn.get(n, ())): return "a place and a publisher"
    return None
ACTOR_WORDING = re.compile(r"(?:%s|typogr\.?|presses? de|imprint:)\s+(?:von|vom|by|per|par|por|da|dal|de chez|chez|bei|for|pour|für)\b|(?:chez|apud|per|par|por|pour|by|für|puis|ex|in officina|typis|sumptibus|impensis|bey|presso|appresso|se vend\w*|achevé)\s|imprint:|(?:distribué|distributed|distribuido|distribuito|distribuição|vertrieb|diffusé|imprimé|printed|gedruckt|stampato)\w*\s" % VERBS, re.I)
LOWER_ROLE = re.compile(r"(?:distribution|diffusion|diffuseur|distributeur|édition|production|impression)\s+(?!de\b|du\b|des\b|d')\S")          # "distribution SAEM", in lower case: what it does, not its name
BETWEEN = re.compile(r"\s(?:chez|apud|avec)\s+\S|(?:\s|\()(?:pour|per|par|por)\s+[A-ZÀ-ÞḤ]\w*\.?(?:\s|$)|\s(?:et|und|and|&)\s*$")
def actor(v):
    """The same for who published, printed or distributed."""
    if ACTOR_WORDING.match(v) or LOWER_ROLE.match(v): return "words of the statement"
    if BETWEEN.search(v): return "two actors, or a place and an actor"
    if STREET.search(v): return "an address"
    if re.search(r"\s;|;\s|\s:|:\s|\betc\.?$", v): return "several actors, or an actor and another thing"
    return None
NOT_BARE_SIGN = re.compile(r"[(\[\]?=+,/\d]|^\W*(?:impr?|ipr|distrib|diff|éd|ed|prod|typ|lith|druck)\b|\b(?:impr\.|imprimeur|éditeur|libraire|graveur)", re.I); LOWER = re.compile(r"[^\w'’]*[a-zß-öø-ÿ]")
def bare_name(rec, v, kind):
    """Is this value, beyond doubt, one name and nothing else? Asked before its absence is counted: no sign, no comma, no figure, no abbreviated
    function, no small letter at its head (Iwanami shoten, Livraria Duas cidades, دمشق, Đà nẵng). Narrower than place() and actor(), which judge what is written."""
    w = v.strip().strip("[]").strip(); return bool(w) and not LOWER.match(w) and not NOT_BARE_SIGN.search(w) and not (place(rec, w) if kind == "place" else actor(w))
PRINTS = re.compile(r"\b(?:impr?\.|imprim\w*|impress\w*|impreso|printed|gedruckt|druck|stampat\w*|achevé d'imprimer)(?!\w)", re.I); DISTRIBUTED = re.compile(r"\b(?:distribu\w*|diffus\w*|diff\.|vertrieb\w*)(?!\w)", re.I)
def taken_out(rec, el, v):
    """The plain name taken out of a phrase of the source: Chicago of "puis Chicago", Masson of "Paris, Masson", Atari of "distribuido por Atari".
    It is right in the event that the phrase states: who is "distribuido por" has distributed, where it is "impr. en" it was printed."""
    t = toks(v); what = place if el.endswith("place") else lambda r, x: actor(x) or place(r, x)
    for f in rec.get("place", "publisher", "address", "print_place", "printer", "dist_place", "distributor", "prod_place", "producer"):
        ft = toks(f.value)
        if len(ft) <= len(t) or not any(ft[i:i + len(t)] == t for i in range(len(ft))) or not what(rec, f.value): continue
        before = f.value[:f.value.find(v)] if v in f.value else f.value
        says = "print" if PRINTS.search(before) else "dist" if DISTRIBUTED.search(before) else ""
        if el in {"print": ("print_place", "printer", "made_by", "made_place", "object_maker", "thing_place"), "dist": ("dist_place", "distributor")}.get(says, ()) or not says and el not in ("dist_place", "distributor"): return True
    return False
