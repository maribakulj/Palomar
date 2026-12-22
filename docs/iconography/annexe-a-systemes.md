# Annexe A. Les systèmes de description et de classification iconographiques

Annexe de la [revue scientifique](./revue-scientifique.md). Elle décrit les systèmes eux-mêmes, leur structure et la disponibilité de leurs données.


État des sources et des URL au 22 décembre 2026. Les renvois [n] désignent la bibliographie numérotée en fin de document. « Mesuré » signale un chiffre calculé par nous sur le fichier publié ; il peut différer du chiffre annoncé par le producteur. « Via moteur » signale une information aperçue dans un résultat de recherche sans que la page ait pu être lue : elle ne doit pas être reprise sans contrôle. Les projets d'alignement et les travaux récents d'ontologie et d'apprentissage automatique relèvent d'autres volets et ne sont mentionnés que s'ils décrivent la structure d'un système.

## 1. Le problème : ce que « sujet d'une image » recouvre

Trois traditions théoriques sous-tendent les systèmes existants. Panofsky distingue la description pré-iconographique (motifs reconnus par l'expérience ordinaire), l'analyse iconographique (thèmes et histoires connus par les textes) et l'interprétation iconologique [1, 2]. Shatford transpose cette échelle à l'indexation et la croise avec une seconde distinction, entre ce dont l'image est l'image (*of*) et ce dont elle traite (*about*) [3], après un premier article sur le catalogage descriptif des images [4]. Shatford Layne range ensuite les attributs indexables d'une image en quatre catégories et pose que l'indexation doit aussi permettre de constituer des groupes utiles d'images [5]. Les normes de catalogage en ont fait une règle opératoire, CDWA et son prolongement CCO [43]. CDWA définit *of* comme ce qu'un observateur non spécialiste verrait et *about* comme la signification iconographique, narrative, thématique ou symbolique ; il ajoute *isness* (ce que l'objet est) et recommande de consigner le type d'indexation à côté du terme [40]. Le thésaurus de la Library of Congress applique la même distinction dans son guide d'emploi [45].

La conséquence pour toute mise en relation est directe : deux descripteurs peuvent porter le même mot et ne pas appartenir au même niveau. Un lion animal, un lion attribut de saint Jérôme et un lion emblème de Marc sont trois objets documentaires. Peu de systèmes rendent cette différence explicite dans leurs données. Iconclass la porte dans la structure de la notation, Garnier dans le contexte syntaxique (genre de scène, déterminant « signification »), CDWA dans un champ séparé, et une liste plate comme Mandragore la laisse au libellé.

Armitage et Enser ont montré, à partir des demandes reçues par sept services d'archives d'images, que ces requêtes se laissent ranger dans une grille à facettes dérivée des niveaux de sens de l'image [7]. Enser soutient que les fonds d'archives continueront de dépendre d'une recherche par concepts plutôt que par le seul contenu visuel [6, 8]. Le travail de Jörgensen sur les attributs mobilisés pour décrire des images est signalé sans avoir été lu [65]. La cohérence entre indexeurs est faible même sous contrôle terminologique : Vaughan Hughes et Rafferty mesurent, à la National Library of Wales, une cohérence de 10,8 à 48,0 %, pour une moyenne de 3,8 termes par image, avec un effet positif de l'exhaustivité et peu d'effet du support [9]. Cette étude porte sur des descripteurs thématiques généraux. Nous n'avons trouvé aucune mesure propre à Iconclass ni à Garnier. Markey (1984) est l'étude fondatrice régulièrement citée, mais nous n'avons pu en lire ni le texte ni les chiffres ; les pourcentages qui circulent sous son nom ne sont donc pas repris ici.

## 2. Iconclass

### 2.1 Unité et syntaxe

L'unité d'Iconclass est la *notation*, code alphanumérique associé à un « corrélat textuel » qui en donne le sens, et à des mots clés [12]. Le code incorpore toute sa chaîne hiérarchique : `7` Bible, `71` Ancien Testament, `71H` David, `71H7` David et Bethsabée, `71H71` David la voit au bain, `71H713` elle reçoit une lettre. Dix divisions principales : 0 art abstrait (ajoutée en 1996), 1 religion et magie, 2 nature, 3 être humain, 4 société, 5 idées abstraites, 6 histoire, 7 Bible, 8 littérature, 9 mythologie classique et histoire ancienne. Les divisions 1 à 5 sont générales, 6 à 9 narratives. La séquence est chiffre, chiffre, lettre majuscule (J exclue à l'origine), puis chiffres [12].

Quatre dispositifs auxiliaires étendent la notation [12] :

- **Texte entre parenthèses** : ouverture d'une liste de noms dans la hiérarchie, `25G41(ROSE)`, `11H(FRANCIS)`. Le gabarit `(...)` signale une liste ouverte ; seuls les noms attestés dans la bibliographie d'Iconclass figurent d'ordinaire dans la base.
- **Chiffres structuraux** : après un nom, ils codent un épisode récurrent d'un type de personnage. `11H(FRANCIS)59` est la stigmatisation, `98B(CAESAR)68` la mort d'un personnage antique.
- **Doublement de la lettre** : inversion ou variation de sens valable localement. `25F` animaux, `25FF` animaux fabuleux ; `31A` figure nue, `31AA` figure féminine ; `42D25` repas de noces, `42DD25` le même en plein air.
- **Clés** : suffixes `(+n)`, dont le sens dépend de la branche. `25F23(LION)(+12)` est un lion héraldique. Le suffixe `(+1)` désigne la Trinité sous `11R1`, l'usage symbolique sous `25F` et des membres surdimensionnés sous `25FF` (mesuré). Une clé peut recevoir une « queue » empruntée à une autre liste.

Iconclass est donc une classification monohiérarchique, précoordonnée et partiellement synthétique, que l'on postcoordonne en attribuant plusieurs notations à une même image. L'usage courant sépare ces notations par un deux-points ; une fiche italienne porte ainsi `11 B 32 31 : 11 H (GIOVANNI BATTISTA) : 11 H (ALBERTO CARMELITANO)` (via moteur, SIGECweb). Les espaces de la version imprimée sont aujourd'hui déconseillés [12], mais des fonds rétroconvertis les conservent : toute lecture automatique doit commencer par une normalisation.

### 2.2 Taille, langues, biais mesurés

La documentation annonce 39 956 notations de base et 1 346 423 avec les clés [13]. Le dépôt cloné donne 40 716 notations de base uniques, 58 listes de clés totalisant 2 931 suffixes et exactement 1 346 423 notations développées, dont 1 306 617 portent une clé (mesuré, [14]). Le chiffre de 28 000 définitions, encore repris par plusieurs registres, ne correspond plus au fichier.

Les libellés anglais, allemands, français, italiens, tchèques et japonais couvrent la quasi-totalité de la base, le portugais 99 %. La couverture tombe à 33 % en finnois, 29 % en espagnol, 16 % en chinois, 5 % en néerlandais et 4 % en polonais (mesuré).

La répartition documente le biais culturel mieux que tout jugement général. La classe 11, religion chrétienne, compte 10 335 notations de base ; la classe 12, qui réunit toutes les religions non chrétiennes, 1 859. En y ajoutant l'Ancien (4 114) et le Nouveau Testament (1 896), environ 40 % de la base relève du christianisme et de la Bible (mesuré). L'hindouisme, le bouddhisme et le jaïnisme partagent une seule sous-classe, `12H`.

Van Straten lui a rapporté la théorie de Panofsky en proposant quatre niveaux au lieu de trois [20]. Les présentations du système le donnaient comme un outil pour l'art occidental [19, 22]. Van den Heuvel parle de ses « Western culture biases » et de sa focalisation sur l'art figuratif, tout en relevant les révisions entreprises [26]. Les mainteneurs ont ouvert en 2022 un espace consacré aux questions de diversité [16], reconnaissent un biais masculin dans `54A8` (courage associé à virilité) [15], et ont remplacé dans `32B` les « races » par des peuples et groupes ethniques. La révision n'est pas propagée partout : les libellés néerlandais, polonais, finnois, japonais et chinois de `32B` conservent une terminologie raciale (mesuré). Un affichage multilingue issu de ces fichiers peut donc exposer un terme retiré en anglais. Nous n'avons pas trouvé d'article évalué par les pairs consacré spécifiquement au biais de genre d'Iconclass.

### 2.3 Histoire, gouvernance, données

Le système a été conçu par Henri van de Waal à Leyde et publié en 17 volumes entre 1973 et 1985 après sa mort [10, 11], à la suite du *Decimal Index of the Art of the Low Countries* [24] ; voir aussi [23]. Des corrections en ont été proposées dès 1988 [21], et ses mainteneurs en ont rendu compte à plusieurs reprises [25, 59]. La maintenance, longtemps associée au RKD, repose aujourd'hui sur la Henri van de Waal Foundation, créée le 14 juin 2021 et désignée comme entité juridique responsable ; un consortium de membres a été lancé avec la quatrième édition du navigateur en 2024, les mainteneurs qualifiant l'état antérieur de service essentiellement bénévole [17]. Plusieurs registres nomment encore le RKD comme mainteneur. Nous n'avons trouvé aucun acte de transfert publié.

Les données sources sont publiées sur GitHub sous CC0 1.0, dernier commit le 10 novembre 2026 [14]. Le format est un texte à champs (`N` notation, `K` clé, `C` enfants, `R` renvois), complété par des fichiers de libellés et de mots clés par langue. Les URI ont la forme `https://iconclass.org/{notation}`, avec représentations RDF/XML et JSON-LD. Il n'existe pas de Turtle à cette adresse : l'extension renvoie du HTML. Le `+` des clés doit être encodé `%2B`. L'identifiant de schéma (`skos:inScheme`) diffère entre RDF et JSON-LD, ce qu'un moissonneur strict signalera. Aucun point d'accès SPARQL n'est ouvert.

Les mainteneurs expliquent eux-mêmes pourquoi SKOS convient mal : développer les clés multiplie la base par plus de trente, les omettre perd du sens [13]. La réponse raisonnable est de stocker la base et les listes de clés, puis de composer et valider la notation à la demande.

## 3. La filiation Garnier

### 3.1 Le thésaurus de 1984

Le *Thesaurus iconographique* de François Garnier est un « système descriptif des représentations » de 239 pages [27]. Il est épuisé ; le ministère de la Culture en diffuse une numérisation en mode image, sans texte, avec un avertissement sur les termes datés. Dix-sept chapitres thématiques vont des caractères généraux au sujet biblique, le dix-huitième donne des listes ouvertes ; quatre rubriques complètent l'indexation : description, sujet particulier, source écrite, datation.

Deux traits l'opposent à Iconclass. D'abord, la numérotation indique le rang hiérarchique mais, selon la page des signes conventionnels, ne fait pas partie du descripteur (p. 37). C'est donc le mot, et non le code, qui identifie. Ensuite, l'indexation est postcoordonnée par une syntaxe locale : un genre ouvre une parenthèse contenant les éléments, le deux-points introduit un qualificatif. Exemple de la page 92 : `Scène (labour à la charrue : bœuf, machine agricole, bâton)`.

### 3.2 Joconde

La base Joconde applique ce modèle dans le champ aujourd'hui exporté sous le nom `Sujet_Represente`, avec des champs distincts pour les précisions, la date et la source du sujet. Le guide du ministère décrit un vocabulaire encyclopédique à relations hiérarchiques et d'équivalence, des listes ouvertes et fermées et huit familles de déterminants ; les renvois associatifs de Garnier n'y sont pas repris [28, 29]. Il donne pour Charlotte Corday : `scène historique (rétrospectif, Corday Charlotte, meurtre, Marat Jean-Paul, personnage politique, baignoire, couteau, …)`.

L'ordre et la parenthèse portent un sens (qui est qualifié, à quelle scène l'élément appartient) qu'une découpe naïve sur la virgule détruit. Sur les 1 074 350 notices de l'export, 413 324 ont un sujet représenté ; 96 747 de ces champs n'ont aucune parenthèse, 4 368 en ont d'imbriquées, et 478 ne sont pas équilibrés (mesuré sur l'export entier). On y trouve aussi des jetons « ? ». L'analyseur doit tolérer l'erreur et conserver la chaîne d'origine.

La liste d'autorité correspondante est publiée dans Opentheso sous l'identifiant `th285` : 32 895 concepts en français seulement, monohiérarchiques, jusqu'à 12 niveaux, 32 502 notations de type `07.02.04.03` (mesuré). La classe 24, des noms de personnes, en rassemble 17 967, soit plus de la moitié, et la classe géographique 5 481. Le vocabulaire iconographique proprement dit est donc bien plus petit que le total. Le fichier contient déjà 118 liens vers Iconclass (102 `exactMatch`, 8 `broadMatch`, 5 `closeMatch`, 3 `narrowMatch`), 128 vers Wikidata, 70 vers data.bnf.fr et 402 vers Frantiq (mesuré). Une liste sœur, `th286`, décrit les sources de la représentation (1 790 concepts).

Un export Mémoire relatif à Mérimée et Palissy existe sous ODbL. Nous n'avons pas vérifié le champ sujet de Palissy, ni l'usage effectif de Garnier dans la base Enluminures, que le guide de Joconde affirme [28].

### 3.3 Mandragore

Le thésaurus des enluminures de la BnF, conçu à partir de 1989, dérive de Garnier dont la hiérarchie fut abandonnée pour des raisons techniques ; un chantier de 2020-2022 l'a rapproché d'ISO 25964 [30]. La politique est d'indexer les éléments visibles au plus spécifique. L'export du 10 août 2026 compte 20 448 concepts, 149 collections, seulement 1 406 relations génériques, 453 associatives et 18 761 définitions ; environ 2 100 à 2 300 concepts ont un libellé anglais, italien, allemand ou espagnol (mesuré). 6 712 liens d'équivalence vers data.bnf.fr proviennent de Biblissima et n'ont pas été validés par la BnF, qui ne garantit pas non plus la pérennité des identifiants `mdgc` [30]. C'est donc une liste à facettes plutôt qu'un arbre : un alignement ne peut pas s'appuyer sur le voisinage hiérarchique.

### 3.4 Initiale

Le thésaurus d'Initiale (IRHT) est lui aussi construit à partir de Garnier et enrichi au fil du dépouillement [31]. Le résultat est très différent. L'export `th1156` compte 19 364 concepts et 26 655 relations génériques ; environ 6 050 concepts ont plusieurs parents (mesuré). Les entrées sont souvent des scènes entières : « Saint Jean-Baptiste au désert », « Chien poursuivant un lapin », « Job éprouvé par le diable, et ses amis ». Beaucoup portent la mention « (à préciser) », reflet d'un travail en cours. Joconde, Mandragore et Initiale ont donc un ancêtre commun et trois structures : descripteurs à syntaxe, liste plate, énoncés de scènes polyhiérarchiques.

## 4. Index de thèmes et corpus spécialisés

**Index of Medieval Art** (Princeton). Fondé en 1917 par C. R. Morey, il compte plus de 26 000 sujets sous cinq rubriques et se définit comme un réseau plus que comme une hiérarchie stricte [32]. Un sujet y est un nom ou une scène établie accompagnés d'une description. Le fonds comprend environ 200 000 images, dont la moitié en base ; l'accès est gratuit depuis 2023 [33, 34]. Nous n'avons trouvé ni API, ni téléchargement, ni licence de données.

**Warburg Institute Iconographic Database**. La page d'accueil annonce 107 528 images dans 53 855 catégories, sous 19 rubriques qui comprennent « Asian Iconography », « Non-Eurasian Iconography » et « Gestures and Expression » [35]. La classification prolonge celle que Wittkower et Wind donnèrent à la photothèque dans les années 1930 [35, 36]. Les catégories vont du thème à l'épisode ; ce sont des chemins de classement, sans note d'application repérée. Gartner propose d'y substituer une iconographie fondée sur une ontologie [64]. Images et métadonnées sont sous CC BY-NC 3.0 ; aucun téléchargement global n'est proposé.

**LIMC**. Le *Lexicon Iconographicum Mythologiae Classicae* (1981-1999, supplément 2009) est un lexique : l'unité est l'article sur un personnage, subdivisé en scènes, auquel se rattachent des objets numérotés. Sa forme numérique bâloise décrit environ 50 000 objets, avec des listes en quatre langues, sous CC BY-NC 4.0 hors images [37]. La fondation a été dissoute en 2014. LIMC-France a bâti son propre thésaurus sur l'Antiquité, TheA, en neuf langues, et l'a rapporté au CIDOC CRM [38, 39] ; son site actuel est sous CC BY-NC-ND 4.0. Aucun export de TheA n'a été trouvé. Pour les **Beazley Archives**, seules des notices de publications ont été vérifiées [62, 63] ; le site a opposé une page de contrôle à nos requêtes.

**Emblèmes et héraldique**. Emblematica Online, qui employait Iconclass, a été volontairement mis hors ligne pour des raisons de sécurité, sans date de retour [48]. En héraldique, le vocabulaire de référence reste le blasonnement, langage formel propre ; la *Digital Heraldry Ontology* de l'université Humboldt le modélise [61], mais ni sa licence ni sa stabilité n'ont été vérifiées. Iconclass ne traite l'héraldique que par quelques classes et clés.

**Contes et motifs**. Aucune ressource iconographique structurée et ouverte fondée sur le Motif-Index de Thompson n'a été trouvée ; l'ontologie TMO n'a pas pu être jointe.

## 5. Vocabulaires généraux mobilisés pour les sujets

**Getty**. L'AAT décrit des notions génériques et exclut les noms propres ; les thèmes nommés, personnages religieux ou légendaires et événements relèvent de l'Iconography Authority (IA), liée à CONA [41]. L'AAT est un thésaurus à facettes, polyhiérarchique et multilingue, qui exclut expressément les sujets iconographiques nommés [66] ; nous n'avons pas pu en vérifier la taille actuelle, les sources tierces se contredisant. La situation est en mouvement : nouvelle plateforme lancée le 7 décembre 2026, modèle Linked Art, passage d'ODC-By à **CC0** [42]. Les anciens exports complets répondent 404 et les nouveaux sont promis sous quelques semaines. Surtout, **les interfaces de CONA et de l'IA fermeront en juin 2027** ; Getty dit vouloir préserver les données, sans avoir arrêté les modalités d'accès [41]. Il serait imprudent de fonder un pivot sur l'IA. CDWA recommande lui-même de combiner AAT, Iconclass, Garnier et LIMC, au motif qu'aucune source complète de sujets iconographiques n'est disponible [40].

**TGM** (Library of Congress). Thésaurus Z39.19 issu de la fusion en 2007 de TGM I (sujets) et II (genres). Le guide annonce plus de 7 500 termes autorisés [44] ; le fichier contient 7 855 concepts (mesuré). Il exclut les noms propres et admet des subdivisions géographiques, chronologiques ou de nationalité : le terme est postcoordonné, la vedette est précoordonnée.

**Vedettes-matière**. LCSH et RAMEAU sont des langages précoordonnés de bibliothèque : une tête et des subdivisions. Ils nomment des sujets d'ouvrages, non des motifs visibles ; la BnF applique pourtant RAMEAU aussi aux documents iconographiques [46]. La GND allemande publie 208 435 notices de mots matières sous CC0 [47]. Ces fichiers sont utiles comme identifiants de personnes et de notions, peu comme descriptions de scènes. Klenczon et Rygiel discutent, pour la bibliothèque numérique polonaise Polona, les limites de ces outils appliqués à l'image [56].

## 6. Musées et photothèques

Ces institutions sont d'abord des utilisatrices. **Bildindex / Foto Marburg** agrège environ 80 institutions et serait, selon les mainteneurs d'Iconclass, le plus grand ensemble d'objets ainsi classés [18] ; aucun décompte n'a été obtenu. Le **Rijksmuseum** publie des exports en triplets où les classifications renvoient à Iconclass et les concepts à l'AAT, avec une politique CC0 / domaine public [49, 50]. C'est la meilleure source ouverte repérée pour disposer d'objets réels indexés en Iconclass. Les légendes du musée affichées dans le navigateur d'Iconclass ne sont pas resynchronisées ; un message du forum l'a signalé en 2022 à propos de termes offensants [51].

**RKDimages** emploie Iconclass surtout pour les sujets bibliques et mythologiques (via moteur) ; les adresses de données testées répondent 404. L'**ICCD** italien prévoit dans ses fiches un groupe `DES` où `DESO` décrit l'objet, `DESI` code Iconclass et `DESS` décrit le sujet (via moteur, sur fiches SIGECweb) ; le caractère obligatoire de `DESI` n'a pas été vérifié, les sites normatifs étant injoignables. La **Fototeca Zeri** a publié un export RDF selon CIDOC CRM [57, 58] ; la licence diffère entre le dépôt (CC BY-NC 4.0) et le site (CC BY 4.0). La **Bibliotheca Hertziana** répond sans que son système d'indexation ait pu être établi. L'API du **V&A** répond, mais le paramètre d'iconographie essayé est apparemment ignoré. Le **British Museum** refuse nos requêtes (403). Rien n'a pu être établi pour **Yale** ni pour **Bilderfahrzeuge**, dont seul le carnet a été joint et qui est un programme de recherche, pas un vocabulaire. **Utpictura18** est une base française de confrontation du texte et de l'image ; son indexation n'a pas été étudiée.

## 7. Systèmes non occidentaux

Le **Chinese Iconography Thesaurus** (V&A) part d'un constat explicite : l'art chinois est souvent catalogué selon des classifications eurocentrées [52]. Il reprend les principes d'Iconclass mais tire ses termes de catalogues impériaux chinois [53]. Le dépôt contient 14 626 concepts en chinois et en anglais, avec pinyin, hiérarchie, synonymes et 1 229 relations associatives ; le point SPARQL en compte 14 844 (mesuré). L'identifiant est opaque (`CITnnnnnn`), contrairement à Iconclass. Licence CC0, dernier commit en août 2025.

Le **thésaurus DiGA** (Bochum) décrit l'art bouddhique du Gandhara à partir du répertoire italien de Faccenna et Filigenzi ; il sépare scènes narratives et personnages [54]. Environ 2 530 concepts, en anglais, italien et sanskrit, CC0. Il comprend 371 correspondances proches vers l'AAT et 257 correspondances exactes vers les objets de la base Onama de Salzbourg (mesuré).

Le **Dunhuang Mural Thesaurus** (Wuhan) est à facettes : agents, objets, activités, temps, attributs physiques ; 4 276 termes, dont 11,2 % des entrées examinées ont trouvé un équivalent dans l'AAT [55, 60]. Cette proportion donne un ordre de grandeur de ce qu'un vocabulaire occidental ne couvre pas. Son site répond 403. **Himalayan Art Resources** organise des ensembles thématiques bouddhiques, bön et hindous, sans export repéré. Pour l'iconographie hindoue, jaïne, islamique, africaine ou précolombienne, nous n'avons trouvé aucun thésaurus dédié, structuré et téléchargeable. C'est un constat de recherche, non une preuve d'absence.

## 8. Tableau comparatif

« Pré » et « post » désignent la coordination. « M » : mesuré par nous.

| Système | Unité | Coordination | Structure | Identifiant | Langues | Taille | Mainteneur, état |
|---|---|---|---|---|---|---|---|
| Iconclass | notation signifiante | pré, synthétique ; plusieurs notations par image | monohiérarchie | URI = notation | 7 à 99-100 %, 6 partielles | 40 716 de base ; 1 346 423 avec clés (M) | Henri van de Waal Foundation, actif |
| Garnier 1984 | descripteur en mots | post, syntaxe à parenthèses | hiérarchie numérotée | aucun | fr | non compté | ministère, document historique |
| Joconde th285 | descripteur | post, même syntaxe | monohiérarchie, 12 niveaux | ARK | fr | 32 895 (M) | ministère, actif |
| Mandragore | descripteur | post | presque plate, 149 collections | `mdgc…`, non garanti | fr ; 4 autres à 10 % | 20 448 (M) | BnF, actif |
| Initiale th1156 | scène ou motif | pré, énumérative | polyhiérarchie | identifiant Opentheso | fr | 19 364 (M) | IRHT |
| Index of Medieval Art | sujet nommé et décrit | pré | réseau, 5 rubriques | interne | en | > 26 000 | Princeton, actif |
| Warburg | catégorie | pré | arbre, 19 rubriques | interne | en | 53 855 | Warburg Institute, actif |
| LIMC | article, scène, objet | pré | lexique | DaSCH | 4 | env. 50 000 objets | Bâle / DaSCH |
| Getty AAT | concept générique | post | facettes, polyhiérarchie | URI numérique | multilingue | non vérifiée | Getty, migration |
| Getty IA | sujet nommé | pré | hiérarchie | numérique | multilingue | non vérifiée | fermeture de l'interface juin 2027 |
| TGM | terme | post, subdivisions | thésaurus | URI `tgm…` | en | 7 855 (M) | Library of Congress, actif |
| LCSH, RAMEAU | vedette | pré | réseau générique | URI, ARK | en ; fr | non vérifiée | LC ; BnF |
| GND | notice | post et pré | réseau | URI | de | 208 435 mots matières | DNB, actif |
| CIT | concept | post | hiérarchie et associations | URI opaque | zh, en | 14 626 (M) | V&A, dernier commit août 2025 |
| DiGA | concept | post | hiérarchies (scènes, figures) | w3id | en, it, sa | env. 2 530 (M) | Bochum |
| Dunhuang | terme | post | 5 facettes | URI | zh, en (non contrôlé) | 4 276 termes | Wuhan, 403 |

## 9. Données lisibles par machine : ce qui se télécharge maintenant

Tests du 22 décembre 2026. 206 indique une réponse partielle volontaire (téléchargement interrompu par nous), donc un fichier disponible.

| Ressource | URL | HTTP | Format | Licence |
|---|---|---|---|---|
| Iconclass, base complète | https://github.com/iconclass/data | clone réussi | texte à champs | **CC0** |
| Iconclass, notice | `https://iconclass.org/25F23.rdf`, `.json`, `.jsonld` | 200 | RDF/XML, JSON, JSON-LD | CC0 (dépôt) |
| Joconde, vocabulaire | https://opentheso.huma-num.fr/openapi/v1/thesaurus/th285 (`Accept: application/rdf+xml`) | 200 | SKOS RDF/XML, 28 Mo ; en-tête faussement `application/json` | le fichier porte « CC-BY-SA » ; le catalogue du ministère annonce la Licence Ouverte Etalab : **contradictoire** |
| Initiale, vocabulaire | même API, `th1156` | 200 | SKOS RDF/XML, 19,6 Mo | **non établie** |
| Joconde, notices | https://ministere-culture.s3.sbg.io.cloud.ovh.net/POP/joconde.csv | 206 | CSV, séparateur barre verticale, 1,26 Go, hebdomadaire | Licence Ouverte 2.0 |
| Mémoire (Mérimée, Palissy) | même dossier, `memoire_palissy_merimee.csv` | 206 | CSV | ODbL |
| Mandragore | https://api.bnf.fr/fr/thesaurus-mandragore ; `concepts.ttl` : https://transfert.bnf.fr/link/90bc1465-4251-4d0e-9368-74acc4a06c5c | page 200 ; fichier 200 puis échec de connexion | SKOS Turtle et RDF/XML | Licence Ouverte |
| CIT | https://github.com/iconclass/cit ; https://chineseiconography.org/sparql | clone ; 200 | Turtle, JSKOS, SPARQL | **CC0** |
| DiGA | https://github.com/DiGArtefacts/thesaurus | clone | Turtle SKOS | **CC0** |
| TGM | https://id.loc.gov/download/vocabulary/graphicMaterials.skosrdf.jsonld.gz | 200 | JSON-LD, 2,2 Mo | non confirmée |
| LCSH | https://id.loc.gov/download/authorities/subjects.skosrdf.jsonld.gz | 206 | JSON-LD | non confirmée |
| GND, mots matières | https://data.dnb.de/opendata/authorities-gnd-sachbegriff_lds.ttl.gz | 206 | Turtle, RDF/XML, JSON-LD | **CC0** |
| Getty AAT, notice | https://data.getty.edu/vocab/aat/300198841 | 200 | Linked Art JSON-LD, SKOS ; SPARQL ouvert | **CC0** |
| Getty AAT, export complet | http://vocab.getty.edu/dataset/aat/full.zip | **404** | nouveaux exports annoncés | |
| Getty IA | http://vocab.getty.edu/ia/… | **404** | page HTML seulement | |
| Rijksmuseum | https://data.rijksmuseum.nl/docs/data-dumps/ | 200 ; archive `concept` 200 (en-tête seul) | N-Triples, export du 7 novembre 2024 | CC0 ou domaine public, exceptions CC BY |
| Zeri | https://amsacta.unibo.it/id/eprint/5497/ | 200 (archive de 326 Mo non téléchargée) ; SPARQL 502 | RDF | CC BY-NC 4.0 ou CC BY 4.0 selon la page |
| LIMC (Bâle) | https://api.dasch.swiss/admin/projects/shortcode/080E | 200 | JSON, API | CC BY-NC 4.0 |
| RAMEAU | https://data.bnf.fr/sparql | 206 ; pages d'export injoignables | SPARQL | non vérifiée |
| Warburg, Index of Medieval Art, Himalayan Art | sites | 200 | HTML | CC BY-NC 3.0 (Warburg) ; autres non trouvées |
| Garnier 1984 | https://www.culture.gouv.fr/mc/content/download/310938/file/thesaurus_garnier_integral.pdf | 200, mais transfert intégral coupé à 8,4 Mo sur 17 | PDF image, sans texte | non établie |
| Dunhuang | http://dh.whu.edu.cn/dhvocab/home | **403** | | |
| Emblematica Online | | **hors ligne** | | |

Le résolveur `data.culture.fr/thesaurus`, qui porte les URI ARK de Joconde, répondait 503, et l'ancienne liste `/api/all/theso` d'Opentheso 500. Les URI sont donc à conserver comme identifiants, sans dépendre de leur résolution.

## 10. Conséquences pour une mise en relation

**Trois familles.** La première est la classification notationnelle, où le code est le concept et se compose (Iconclass). La deuxième est le descripteur combiné à l'indexation, où le sens naît de la chaîne (Garnier, Joconde) ou de la simple liste (Mandragore, AAT, TGM). La troisième est l'index de sujets nommés, où la scène est une entrée (Initiale, Index of Medieval Art, Warburg, LIMC, IA). Les systèmes d'une même filiation peuvent appartenir à des familles différentes.

**L'équivalence terme à terme est l'exception.** Une notation comme `71H71` correspond, côté Joconde, à une expression de plusieurs descripteurs ; côté Initiale, éventuellement à un seul concept. Le modèle doit donc admettre une correspondance d'un concept vers une combinaison, que les propriétés SKOS usuelles, limitées à des paires de concepts, n'expriment pas.

**L'indexation compte autant que le vocabulaire.** Aligner `th285` ne suffit pas à convertir une notice Joconde : il faut analyser sa syntaxe, garder les groupes et conserver la chaîne source. De même, une notation Iconclass doit être normalisée, décomposée et validée avant d'être recherchée.

**Le pivot unique est discutable.** Iconclass est le candidat le plus solide par la licence, la taille et le multilinguisme, mais sa couverture non chrétienne est faible. L'employer comme passage obligé reproduirait ce déséquilibre. Des correspondances directes entre vocabulaires, CIT et DiGA en particulier, restent nécessaires.

**Le socle ouvert est étroit et net.** Iconclass, CIT, DiGA et GND sont en CC0, Mandragore et les notices Joconde sous Licence Ouverte. La licence de `th285` est contradictoire selon la source et celle de `th1156` n'est pas déclarée : il faut les demander avant toute redistribution. Warburg et LIMC excluent l'usage commercial. Les ressources doivent être copiées localement et datées : plusieurs services officiels étaient en panne le jour des tests, un corpus a disparu et l'IA est menacée.

## 11. Points non vérifiés

- Nombre de collections de Mandragore : les annexes A et C en comptent 149 et 162. Le fichier des concepts, retéléchargé, n'en contient aucune ; l'écart n'est pas expliqué.
- Licence de `th285` (deux mentions contradictoires) et de `th1156` (aucune) ; licence des fichiers de la Library of Congress.
- Taille actuelle de l'AAT, de l'IA, de RAMEAU et de LCSH.
- Texte et chiffres de Markey 1984 ; texte de Markey 1988 et de Beaudoin 2006 (accès refusé).
- Passage de la maintenance d'Iconclass du RKD à la fondation : aucun acte trouvé.
- Syntaxe et vocabulaire réels de Palissy et d'Enluminures.
- Caractère obligatoire d'Iconclass dans les normes ICCD ; usage d'Iconclass à la Fototeca Zeri, à la Hertziana, au British Museum et à Yale.
- Contenu des archives Rijksmuseum et Zeri, non ouvertes.
- Beazley Archive, TMO : sites non accessibles à nos requêtes. LIMC-France : base Heurist accessible, thésaurus TheA non localisé.
- Rattachement de l'ancienne SWD à la GND : fait couramment admis, non recontrôlé ici.
- L'introduction de Garnier n'a été lue que par pages isolées (p. 37 et 92, sommaire).

## Bibliographie

Mentions : [lu: texte intégral], [lu: résumé], [notice seule]. « + passages » : des extraits du texte ont aussi été consultés, sans lecture complète. Les pages web lues sont marquées [lu: page].

**Théorie et cohérence**

1. Panofsky, E. *Studies in Iconology*. 1939. BnF, notice cb325062982. [notice seule]
2. Panofsky, E. *Meaning in the Visual Arts*. 1955. BnF, notice cb32506294p. [notice seule]
3. Shatford, S. 1986. Analyzing the Subject of a Picture: A Theoretical Approach. *Cataloging & Classification Quarterly* 6(3), 39-62. https://doi.org/10.1300/j104v06n03_04 [lu: résumé]
4. Shatford, S. 1984. Describing a Picture: A Thousand Words are Seldom Cost Effective. *Cataloging & Classification Quarterly* 4(4), 13-30. https://doi.org/10.1300/j104v04n04_02 [lu: résumé]
5. Shatford Layne, S. 1994. Some Issues in the Indexing of Images. *JASIS* 45(8), 583-588. https://doi.org/10.1002/(sici)1097-4571(199409)45:8<583::aid-asi13>3.0.co;2-n [lu: résumé]
6. Enser, P. G. B. 1995. Pictorial Information Retrieval. *Journal of Documentation* 51(2), 126-170. https://doi.org/10.1108/eb026946 [lu: résumé]
7. Armitage, L. H., Enser, P. G. B. 1997. Analysis of User Need in Image Archives. *Journal of Information Science* 23(4), 287-299. https://doi.org/10.1177/016555159702300403 [lu: résumé]
8. Enser, P. G. B. 2000. Visual image retrieval: seeking the alliance of concept-based and content-based paradigms. *Journal of Information Science* 26(4), 199-210. https://doi.org/10.1177/016555150002600401 [lu: résumé]
9. Vaughan Hughes, A., Rafferty, P. 2011. Inter-indexer consistency in graphic materials indexing at the National Library of Wales. *Journal of Documentation* 67(1), 9-32. https://doi.org/10.1108/00220411111105434 [lu: résumé]

**Iconclass**

10. Waal, H. van de. *Iconclass: an iconographic classification system*. Amsterdam, North-Holland, 1973-1985. BnF, notices cb35530033h (vol. 7) et cb35530039k (index). [notice seule]
11. Iconclass, General introduction. https://iconclass.org/help/about [lu: page]
12. Iconclass basics. https://iconclass.org/help/basics [lu: page]
13. Iconclass, SKOS et SPARQL. https://iconclass.org/help/skos_sparql [lu: page]
14. Iconclass data, dépôt, commit 0595358 du 10 novembre 2026. https://github.com/iconclass/data [données analysées]
15. Iconclass, données. https://iconclass.org/help/data [lu: page]
16. Forum Iconclass, catégorie « Diversity issues », 29 août 2022. https://forum.iconclass.org/t/about-the-diversity-issues-category/28 [lu: page]
17. Iconclass Consortium. https://iconclass.org/help/consortium [lu: page]
18. Iconclass, utilisateurs. https://iconclass.org/help/aboutc [lu: page]
19. Couprie, L. D. 1983. Iconclass: an iconographic classification system. *Art Libraries Journal* 8(2), 32-49. https://doi.org/10.1017/s0307472200003436 [lu: résumé]
20. Straten, R. van. 1986. Panofsky and ICONCLASS. *Artibus et Historiae* 7(13), 165 sq. https://doi.org/10.2307/1483254 [lu: résumé]
21. Straten, R. van, Couprie, L. D. 1988. Corrections of the ICONCLASS System. *Visual Resources* 5(2), 123-134. https://doi.org/10.1080/01973762.1988.9659170 [notice seule]
22. Grund, A. 1993. ICONCLASS. On subject analysis of iconographic representations of works of art. *Knowledge Organization* 20(1), 20-29. https://doi.org/10.5771/0943-7444-1993-1-20 [lu: résumé, + passages]
23. Couprie, L. D. 1978. Iconclass, a device for the iconographical analysis of art objects. *Museum* 30(3-4), 194-198. https://doi.org/10.1111/j.1468-0033.1978.tb02136.x [notice seule]
24. Brandhorst, H., Posthumus, E. 2016. Iconclass. *The Routledge Companion to Medieval Iconography*, 201-218. https://doi.org/10.4324/9781315298375-19 [lu: résumé]
25. Brandhorst, H. 2024. Standardization at Babel. Iconclass at the next level: a laboratory for image research. *Art Libraries Journal* 49(3), 100-104. https://doi.org/10.1017/alj.2024.14 [lu: résumé]
26. Heuvel, C. van den. 2024. Henri van de Waal's (1910-1972) unfinished Beeldleer. *Oud Holland* 137(4), 201-236. https://doi.org/10.1163/18750176-13704004 [lu: résumé, + passages]

**Filiation Garnier et manuscrits**

27. Garnier, F. 1984. *Thesaurus iconographique : système descriptif des représentations*. Paris, Le Léopard d'or. 239 p. ISBN 2-86377-032-2. BnF, notice cb34864348b. [notice, + pages 37 et 92 et sommaire]
28. Ministère de la Culture, guide d'indexation iconographique de Joconde, 31 juillet 2015. https://www.culture.gouv.fr/Media/Medias-creation-rapide/iconographie.pdf [lu: texte intégral]
29. *Id.*, déterminants. https://www.culture.gouv.fr/Media/Medias-creation-rapide/determinants-iconographie.pdf [lu: texte intégral]
30. BnF, Thésaurus Mandragore. https://api.bnf.fr/fr/thesaurus-mandragore [lu: page ; données analysées]
31. Lalou, É. [2001]. Une base de données sur les manuscrits enluminés des bibliothèques. *Bulletin des bibliothèques de France*. https://bbf.enssib.fr/consulter/06-lalou.pdf [lu: passages]

**Index et corpus**

32. Index of Medieval Art, 27 juillet 2021. https://ima.princeton.edu/2021/07/27/browsing-a-new-network-of-medieval-iconography/ [lu: page]
33. Index of Medieval Art, Scope. https://ima.princeton.edu/scope/ [lu: page]
34. Index of Medieval Art, History. https://ima.princeton.edu/history/ [lu: page]. Voir aussi Hourihane, C. P. 2014. Classifying Subject Matter in Medieval Art: The Index of Christian Art at Princeton University. *Visual Resources* 30(3), 255-262. https://doi.org/10.1080/01973762.2014.936103 [lu: résumé]
35. Warburg Institute Iconographic Database. https://iconographic.warburg.sas.ac.uk [lu: page]
36. Duits, R. 2014. A New Resource Based on Old Principles: The Warburg Institute Iconographic Database. *Visual Resources* 30(3), 263-275. https://doi.org/10.1080/01973762.2014.936104 [lu: résumé]
37. Digital LIMC. https://weblimc.org [lu: page]
38. Szabados, A.-V. Du système documentaire du LIMC au portail CLAROS. *Archeologia e Calcolatori*, suppl. 3. https://www.archcalc.cnr.it/indice/Suppl_3/01-szabados.pdf [lu: passages]
39. Linant de Bellefonds, P., Szabados, A.-V. 2006. L'iconographie de la mythologie antique sur le web : le site LIMC-France et ses bases de données. *Archeologia e Calcolatori* 17, 25-43. https://www.archcalc.cnr.it/journal/articles/418 (la revue déclare le DOI 10.19282/ac.17.2006.02, que doi.org ne connaît pas) [lu: résumé, + passages]

**Vocabulaires généraux et normes**

40. CDWA, 16. Subject Matter. Getty, 2024. https://www.getty.edu/publications/categories-description-works-art/categories/object-architecture-group/16/ [lu: texte intégral du chapitre]
41. Getty Vocabularies, FAQ. https://www.getty.edu/research-conservation/tools-databases/vocabularies/faqs/ [lu: page]
42. Getty Vocabularies, documentation des données, 3 décembre 2026. https://data.getty.edu/vocabularies/docs/ [lu: page]
43. Baca, M. *et al.* 2006. *Cataloging Cultural Objects*. Chicago, ALA. ISBN 0-8389-3564-8. BnF, notice cb424823143. [notice seule]
44. Library of Congress, *Thesaurus for Graphic Materials*, guide. https://guides.loc.gov/tgm-i [lu: page]
45. *Id.*, section sur l'indexation *of* / *about*. Même adresse. [lu: page]
46. BnF, Indexation sujet. https://www.bnf.fr/fr/indexation-sujet-les-referentiels-utilises-par-la-bnf [lu: page]
47. DNB, données ouvertes de la GND, état du 13 octobre 2026. https://data.dnb.de/opendata/ [lu: page]

**Musées et bases**

48. University of Illinois Library, Emblematica Online. https://www.library.illinois.edu/rbx/emblematica-online-has-been-intentionally-taken-offline/ [lu: page]
49. Rijksmuseum, Data Dumps. https://data.rijksmuseum.nl/docs/data-dumps/ [lu: page]
50. Rijksmuseum, Information and Data Policy. https://data.rijksmuseum.nl/policy/information-and-data-policy [lu: passages]
51. Forum Iconclass, 8-10 décembre 2022. https://forum.iconclass.org/t/non-synchronization-between-iconclass-browser-and-collection-databases/162 [lu: page]

**Systèmes non occidentaux et compléments**

52. Chinese Iconography Thesaurus. https://chineseiconography.org ; édition Brill, https://doi.org/10.1163/9789004425156 [lu: page ; notice seule pour l'édition]
53. Posthumus, E., Zhang, H. 2023. Présentation du CIT à l'atelier NKOS. [lu: diapositives]
54. Autiero, S., Elwert, F., Moscatelli, C., Pons, J. 2023. The Seven Steps: Building the DiGA Thesaurus. *Journal of Open Humanities Data* 9, 11. https://doi.org/10.5334/johd.111 [lu: résumé]
55. Wang, X. *et al.* 2020. Construction of Smart Data toward Dunhuang Grottoes. *Library Trends* 69(1), 177-200. https://doi.org/10.1353/lib.2020.0021 [lu: résumé]
56. Klenczon, W., Rygiel, P. 2013. Librarian Cornered by Images, or How to Index Visual Resources. *Cataloging & Classification Quarterly* 52(1), 42-61. https://doi.org/10.1080/01639374.2013.848123 [lu: résumé]
57. Daquino, M., Mambelli, F., Peroni, S., Tomasi, F. 2017. Enhancing Semantic Expressivity in the Cultural Heritage Domain. *JOCCH* 10(4), 1-21. https://doi.org/10.1145/3051487 [lu: résumé]
58. Zeri Photo Archive RDF dataset. https://amsacta.unibo.it/id/eprint/5497/ [lu: page]
59. Brandhorst, H., Huisstede, P. van. 1992. ICONCLASS: Recent Developments. *Visual Resources* 8(4), 367-382. https://doi.org/10.1080/01973762.1992.9658941 [notice seule]
60. Dunhuang Mural Thesaurus, présentation à l'International Terminology Working Group du Getty, 2020. [lu: diapositives]
61. Schneider, P., Hiltmann, T. 2023. Knowledge Graph Design in der Forschungspraxis (Digital Heraldry Ontology). Zenodo. https://doi.org/10.5281/zenodo.7715479 [notice seule]
62. Kurtz, D. C. 2009. www.beazley.ox.ac.uk. From apparatus of scholarship to web resource. The Beazley Archive 1970-2008. *Archeologia e Calcolatori* 20, 37-46. https://www.archcalc.cnr.it/journal/articles/502 [lu: résumé]
63. Lissarrague, F. 2007. Métamorphoses d'une expertise : de Sir John Beazley au Beazley Archive d'Oxford. *Perspective* 2, 305-309. https://doi.org/10.4000/perspective.3816 [notice seule]
64. Gartner, R. 2019. Towards an ontology-based iconography. *Digital Scholarship in the Humanities*, 43-53. https://doi.org/10.1093/llc/fqz009 [lu: résumé]
65. Jörgensen, C. 1998. Attributes of images in describing tasks. *Information Processing & Management* 34(2-3), 161-174. https://doi.org/10.1016/s0306-4573(97)00077-0 [notice seule]
66. Getty, *AAT Editorial Guidelines*, 1.1. https://www.getty.edu/publications/vocabularies-editorial-guidelines/aat-guidelines/1_about_aat/1.1/ [lu: passages]
