"""Names of languages and of countries, in French, as the French edition of ISO 639-2 (languages.tsv) and ISO 3166-1 write them, with the current short forms.
An output may show a reader "norvégien" where the source has the code nor: read back as the code, the name is then judged as the code was: of this record, in this role.
A name that no list has stays as it is, and is then absent from the source. "français moyen (1400-1600)" is frm and never fre."""
import os, re
from source import fold, norm
HERE = os.path.dirname(os.path.abspath(__file__))
LANGUAGE = {}
for line in open(os.path.join(HERE, "languages.tsv"), encoding="utf-8"):
    code, said = line.rstrip("\n").split("\t")
    for x in said.split("; ") + [said]: LANGUAGE.setdefault(fold(x), code)
COUNTRIES = """ad Andorre|ae Émirats arabes unis|af Afghanistan|ag Antigua-et-Barbuda|ai Anguilla|al Albanie|am Arménie|an Antilles néerlandaises|ao Angola|aq Antarctique|ar Argentine|as Samoa américaines|at Autriche|au Australie|aw Aruba|ax Îles Åland;Åland, Îles|az Azerbaïdjan|ba Bosnie-Herzégovine
|bb Barbade|bd Bangladesh|be Belgique|bf Burkina Faso|bg Bulgarie|bh Bahreïn|bi Burundi|bj Bénin|bl Saint-Barthélemy|bm Bermudes|bn Brunei;Brunéi Darussalam|bo Bolivie;Bolivie, État plurinational de|bq Bonaire, Saint-Eustache et Saba|br Brésil|bs Bahamas|bt Bhoutan|bu Birmanie|bv Bouvet, Île;Île Bouvet|bw Botswana|by Biélorussie;Bélarus|bz Belize
|ca Canada|cc Îles Cocos;Cocos (Keeling), Îles|cd République démocratique du Congo;Congo, République démocratique du|cf République centrafricaine|cg Congo|ch Suisse|ci Côte d'Ivoire|ck Îles Cook;Cook, Îles|cl Chili|cm Cameroun|cn Chine|co Colombie|cr Costa Rica|cs Tchécoslovaquie;Serbie-et-Monténégro|cu Cuba|cv Cap-Vert;Cabo Verde|cw Curaçao|cx Île Christmas;Christmas, Île|cy Chypre|cz République tchèque;Tchéquie;Tchèque, République
|dd République démocratique allemande;Allemagne (République démocratique);Allemagne de l'Est|de Allemagne|dj Djibouti|dk Danemark|dm Dominique|do République dominicaine;Dominicaine, République|dz Algérie|ec Équateur|ee Estonie|eg Égypte|eh Sahara occidental|er Érythrée|es Espagne|et Éthiopie|fi Finlande|fj Fidji|fk Îles Malouines;Îles Falkland;Falkland, Îles (Malvinas)|fm Micronésie;Micronésie, États fédérés de|fo Îles Féroé;Féroé, Îles|fr France
|ga Gabon|gb Royaume-Uni;Grande-Bretagne|gd Grenade|ge Géorgie|gf Guyane française;Guyane|gg Guernesey|gh Ghana|gi Gibraltar|gl Groenland|gm Gambie|gn Guinée|gp Guadeloupe|gq Guinée équatoriale|gr Grèce|gs Géorgie du Sud-et-les îles Sandwich du Sud|gt Guatemala|gu Guam|gw Guinée-Bissau|gy Guyana|hk Hong Kong;Hong-Kong|hm Îles Heard-et-MacDonald|hn Honduras|hr Croatie|ht Haïti|hu Hongrie|id Indonésie|ie Irlande|il Israël|im Île de Man|in Inde
|io Territoire britannique de l'océan Indien|iq Irak;Iraq|ir Iran;Iran, République islamique d'|is Islande|it Italie|je Jersey|jm Jamaïque|jo Jordanie|jp Japon|ke Kenya|kg Kirghizistan;Kirghizstan|kh Cambodge|ki Kiribati|km Comores|kn Saint-Kitts-et-Nevis;Saint-Christophe-et-Niévès|kp Corée du Nord;Corée, République populaire démocratique de|kr Corée du Sud;Corée, République de|kw Koweït|ky Îles Caïmans;Caïmans, Îles|kz Kazakhstan
|la Laos;Lao, République démocratique populaire|lb Liban|lc Sainte-Lucie|li Liechtenstein|lk Sri Lanka|lr Liberia;Libéria|ls Lesotho|lt Lituanie|lu Luxembourg|lv Lettonie|ly Libye|ma Maroc|mc Monaco|md Moldavie;Moldova, République de|me Monténégro|mf Saint-Martin;Saint-Martin (partie française)|mg Madagascar|mh Îles Marshall;Marshall, Îles|mk Macédoine;Macédoine du Nord|ml Mali|mm Birmanie;Myanmar|mn Mongolie|mo Macao|mp Îles Mariannes du Nord;Mariannes du Nord, Îles|mq Martinique|mr Mauritanie|ms Montserrat|mt Malte|mu Maurice;Île Maurice|mv Maldives|mw Malawi|mx Mexique|my Malaisie|mz Mozambique
|na Namibie|nc Nouvelle-Calédonie|ne Niger|nf Île Norfolk;Norfolk, Île|ng Nigeria;Nigéria|ni Nicaragua|nl Pays-Bas|no Norvège|np Népal|nr Nauru|nu Niue;Nioué|nz Nouvelle-Zélande|om Oman|pa Panama|pe Pérou|pf Polynésie française|pg Papouasie-Nouvelle-Guinée|ph Philippines|pk Pakistan|pl Pologne|pm Saint-Pierre-et-Miquelon|pn Pitcairn;Îles Pitcairn|pr Porto Rico|ps Palestine;État de Palestine;Palestine, État de;Territoires palestiniens;Palestinien occupé, Territoire|pt Portugal|pw Palaos|py Paraguay|qa Qatar
|re Réunion;La Réunion|ro Roumanie|rs Serbie|ru Russie;Russie, Fédération de;Fédération de Russie|rw Rwanda|sa Arabie saoudite|sb Îles Salomon;Salomon, Îles|sc Seychelles|sd Soudan|se Suède|sg Singapour|sh Sainte-Hélène;Sainte-Hélène, Ascension et Tristan da Cunha|si Slovénie|sj Svalbard et île Jan Mayen|sk Slovaquie|sl Sierra Leone|sm Saint-Marin|sn Sénégal|so Somalie|sr Suriname;Surinam|ss Soudan du Sud|st Sao Tomé-et-Principe|su URSS;Union soviétique|sv Salvador;El Salvador|sx Saint-Martin (partie néerlandaise)|sy Syrie;République arabe syrienne;Syrienne, République arabe|sz Swaziland;Eswatini
|tc Îles Turques-et-Caïques;Turks-et-Caïcos, Îles|td Tchad|tf Terres australes françaises|tg Togo|th Thaïlande|tj Tadjikistan|tk Tokelau|tl Timor oriental;Timor-Leste|tm Turkménistan|tn Tunisie|to Tonga|tr Turquie|tt Trinité-et-Tobago|tv Tuvalu|tw Taïwan;Taïwan, Province de Chine;Taïwan (Province de Chine)|tz Tanzanie;Tanzanie, République-Unie de|ua Ukraine|ug Ouganda|um Îles mineures éloignées des États-Unis|us États-Unis;États-Unis d'Amérique|uy Uruguay|uz Ouzbékistan
|va Vatican;Saint-Siège (État de la Cité du Vatican);Cité du Vatican|vc Saint-Vincent-et-les-Grenadines|ve Venezuela;Venezuela, République bolivarienne du|vg Îles Vierges britanniques|vi Îles Vierges américaines;Îles Vierges des États-Unis|vn Viet Nam;Viêt Nam;Vietnam|vu Vanuatu|wf Wallis-et-Futuna|ws Samoa|ye Yémen|yt Mayotte|yu Yougoslavie|za Afrique du Sud|zm Zambie|zr Zaïre|zw Zimbabwe"""
COUNTRY = {}
for x in COUNTRIES.replace("\n", "").split("|"):
    for v in x[3:].split(";"): COUNTRY.setdefault(fold(v), set()).add(x[:2])
LABEL = re.compile(r"(Langue (?:des?|du|de la) ?[^:]{2,60}|Langue de l['’][^:]{2,60}|Langue|Pays[^:]{0,40})( : )(.+)")
TONGUE = {"lang", "lang_orig", "lang_other"}
def codes_of(rec, roles): return {f.value.lower() for f in rec.get(*roles)}
def country(rec, v):
    """The code of a country of this name; where two had it (Birmanie, bu then mm), that of the record."""
    c = COUNTRY.get(fold(v), set()); own = c & codes_of(rec, ("country",)); return (sorted(own) or sorted(c) or [None])[0]
def decode(rec, doc):
    """Each claim that shows a name for a code, given back its code; what was shown stays in a["shown"]."""
    words = None; away = set(); more = []
    for c in doc.claims:
        v = str(c.value); kinds = " ".join(c.a.get("kinds", ())); new = None
        if c.el in TONGUE or "anguage" in kinds: new = LANGUAGE.get(fold(v)) if len(v) > 3 or fold(v) not in codes_of(rec, TONGUE) else None
        elif c.el == "country" or "Country of" in kinds: new = len(v) > 2 and country(rec, v); new = new and new.upper()
        elif c.el.endswith("place") and c.a.get("node") and len(v) > 2:
            k = country(rec, v)
            if k and k in codes_of(rec, ("country",)):
                if any(fold(f.value) == fold(v) and "?" not in f.value for f in rec.facts if f.role.endswith("place")): more.append((k.upper(), c))        # 210 $a France, 102 FR: one node for both
                else: new = k.upper(); c.el = "country"; away.add(v)
        elif c.el == "note" and v[:6] in ("Langue", "Pays d", "Pays :"):
            m = LABEL.fullmatch(v); words = words if words is not None else {fold(f.value) for f in rec.facts}
            if m and fold(v) not in words: k = LANGUAGE.get(fold(m.group(3))) if v[0] == "L" else country(rec, m.group(3)); new = k and m.group(1) + m.group(2) + (k if v[0] == "L" else k.upper())
        if new and new != v: c.a["shown"] = v; c.value = c.a["raw"] = new
    for k, c in more: doc.claims.append(type(c)("country", k, c.path, **{**c.a, "shown": c.value, "raw": k}))
    for e in doc.events if away else ():       # the country of the record, among the places of its publication, is no place that the imprint names
        e["place"] = [x for x in e.get("place") or [] if x not in away]
