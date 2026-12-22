# Annexe B. L'alignement des vocabulaires, de STITCH à SSSOM

Annexe de la [revue scientifique](./revue-scientifique.md). Elle couvre les projets d'alignement, les campagnes d'évaluation, les normes et les données réutilisables.


Recherche arrêtée au 22 décembre 2026. Chaque référence porte la mention de ce qui a été effectivement consulté : **[lu : texte intégral]**, **[lu : partiel]** (sections indiquées ou passages ciblés d'un texte intégral obtenu), **[lu : résumé]**, **[notice seule]** (existence bibliographique vérifiée, contenu non lu), **[extraits via moteur]** (page inaccessible, connue seulement par les extraits d'un moteur de recherche). Les mesures signalées « mesure propre » ont été faites pour ce document ; leur protocole est donné au § 7.

## 0. Ce qu'il faut retenir

1. L'alignement automatique de vocabulaires d'indexation reste, de 2006 à 2014 au moins, une affaire de comparaison d'étiquettes. Dans les campagnes OAEI, une base lexicale triviale fait jeu égal avec les systèmes ou les dépasse (F 0,720 contre 0,674 au mieux en 2012 [14]) ; seule l'édition 2014 voit un système la dépasser nettement, 0,80 contre 0,74 [16].
2. Iconclass est un cas défavorable. Ses intitulés sont des gloses et des scènes, non des termes. Les matchers testés par STITCH y tombent à 46 % et 16 % de précision [1] ; l'essai le plus récent, limité aux mots-clés d'Iconclass face à l'AAT, laisse deux annotateurs d'accord sur 37 % seulement des candidats [39].
3. Une correspondance n'est pas vraie dans l'absolu. La même table donne 97 % de précision jugée comme fusion de thésaurus et 53 % jugée comme réindexation [5][12]. Il faut donc enregistrer l'usage visé, l'auteur, la méthode et l'état de validation.
4. La correspondance un-à-un est structurellement insuffisante entre un système précoordonné (Iconclass) et un système à descripteurs plats (Mandragore) : *11U4 Déisis* vaut quatre descripteurs combinés [4]. ISO 25964-2 prévoit ce cas ; SKOS non.
5. Les données réutilisables existent mais couvrent les objets, pas les scènes. Wikidata relie 1 538 notations Iconclass à l'AAT, dont 73 % dans la division 4 (société, civilisation, culture) et 12 en tout dans les divisions 7 à 9, celles de la Bible, de la littérature et de la mythologie (mesure propre).

## 1. STITCH et l'expérience Mandragore–Iconclass

### 1.1 Une confusion à lever

La littérature secondaire amalgame volontiers deux expériences. **L'article d'ECDL 2006 [1], d'où viennent les chiffres de Falcon et de S-Match, aligne Iconclass avec ARIA**, le petit vocabulaire du Rijksmuseum, et non avec Mandragore. L'expérience BnF–KB lui succède (collaboration de 2006-2007 [3]) et repose sur une simple comparaison d'étiquettes, sans évaluation chiffrée publiée que nous ayons pu retrouver.

### 1.2 Iconclass–ARIA (2006)

Deux collections : 10 000 enluminures de la KB décrites par Iconclass (environ 25 000 éléments retenus) et 700 objets phares du Rijksmuseum décrits par ARIA (environ 500 termes, deux niveaux).

| Matcher | Principe | Précision | Limite observée |
|---|---|---|---|
| S-Match | lexique, WordNet et logique propositionnelle sur les chemins | 46 % (sous-ensemble de 1 500 concepts Iconclass × 500 ARIA) | cinq heures pour l'alignement complet ; produit presque uniquement Iconclass ⊑ ARIA |
| Falcon | lexique, puis propagation dans le graphe | 16 % | matrices en mémoire, inapplicable à Iconclass entier |

Source : [1], complété par la version courte présentée à BNAIC [2]. Le rappel n'est pas mesuré : les auteurs privilégient la précision, parce qu'un faux lien se voit immédiatement dans un navigateur.

Les causes d'échec sont encore instructives. Les intitulés d'Iconclass sont des gloses, et le matcher en ignore la syntaxe : « other than landscapes » (23H) est rattaché à *Landscapes*. WordNet introduit des sens étrangers : les formes naturelles dans les pierres (29D) deviennent *Jewellery*. ARIA est trop plat pour que la structure aide ; l'étape de graphe de Falcon dégrade ce que l'étape lexicale avait trouvé. Les correspondances vont presque toutes du spécifique vers le générique, si bien que l'on peut remonter d'Iconclass vers ARIA mais non redescendre. Enfin la conversion en SKOS de l'époque perdait les clés et le réseau de mots-clés d'Iconclass, c'est-à-dire sa part la plus proche d'un thésaurus.

L'interface proposait trois vues : une vue simple (une collection vue par son vocabulaire ou par l'autre), une vue combinée (deux arborescences dont on croise les facettes) et une vue fusionnée (les concepts alignés réunis dans un même arbre). C'est l'apport le plus durable du projet : **l'alignement y sert à regarder une collection à travers le vocabulaire d'une autre**, non à produire une table.

### 1.3 Mandragore–Iconclass (2006-2007)

La page du démonstrateur [4] précise que les liens sont « built automatically (based for the moment on label comparison…) », qu'ils « have not been validated » et que la base n'est qu'un échantillon. Cinq vues étaient offertes ; les correspondances pouvaient être activées ou coupées, ce qui rendait leur effet visible. Le serveur ne répond plus.

Le cas d'usage déposé au W3C [4 bis] décrit les deux systèmes (Mandragore : environ 16 000 sujets, français seulement, descripteurs plats groupés en classes thématiques ; Iconclass : 28 000 concepts) et donne les exemples que tout modèle doit savoir exprimer :

| Iconclass | Relation | Mandragore |
|---|---|---|
| 25F72 mollusques | équivalence | mollusques |
| 25F711 insectes | plus spécifique que | autres invertébrés (vers, arachnides, insectes…) |
| 25F(+441) troupeau (clé) | équivalence | troupeau |
| 11U4 Déisis | équivalence avec une **combinaison** | s. Marie + s. Jean-Baptiste + Christ + jugement dernier |

La troisième ligne aligne une clé, qui n'est pas un concept autonome ; la quatrième est une équivalence composée. Ce sont les deux objets que SKOS ne sait pas porter.

La communication d'Angjeli et Isaac à l'IFLA (2008) [3] conclut à l'utilité de SKOS comme pivot et de « simple automatic techniques » lexicales. Nous n'avons eu accès qu'au résumé.

### 1.4 État des vestiges

La BnF indique que le prototype n'est plus maintenu et que « les fichiers produits dans le cadre de cette expérimentation sont disponibles sur demande » [6]. **Aucun alignement issu de STITCH n'est téléchargeable.** Le dépôt CATCH [7] servait quinze alignements, soit près d'un million de cellules, mais Mandragore et les alignements n'étaient accessibles que dans son instance privée ; le service est éteint. Les auteurs y formulaient déjà l'exigence retrouvée vingt ans plus tard par SSSOM : une correspondance doit porter ses propres propriétés, confiance, producteur, évaluation.

En revanche le thésaurus Mandragore est aujourd'hui publié [6] : licence ouverte de l'État, cinq langues, export SKOS de 2026. La fiche annonce 20 453 concepts ; nous en comptons 20 448 dans le fichier.

## 2. Le laboratoire des bibliothèques : GTT et Brinkman

C'est sur les deux thésaurus de la KB que STITCH a produit ses résultats méthodologiques.

**Appariement par les instances** [8]. Environ 250 000 livres étaient indexés à la fois en GTT (35 000 termes) et en Brinkman (plus de 5 000). La comparaison exacte des étiquettes ne couvrait que 8,2 % de GTT et 55,4 % de Brinkman. La cooccurrence des concepts sur les mêmes livres dépasse 90 % de précision pour les mille premiers couples et 70 % à un rappel estimé de 70 % ; le simple indice de Jaccard fait mieux que les mesures plus élaborées. La méthode suppose un corpus doublement indexé, condition rarement remplie en iconographie, sauf chez les agrégateurs.

**Évaluation selon l'usage** [5]. L'article d'ESWC 2008 distingue six scénarios : recherche par concept, réindexation, intégration, fusion, recherche en texte libre, navigation. Les mêmes alignements OAEI 2007 changent de valeur selon l'usage.

| Système | Précision, fusion | Couverture | Réindexation, précision | Réindexation, rappel |
|---|---|---|---|---|
| Falcon | 0,9725 | 0,870 | 52,63 % | 36,69 % |
| Silas | 0,786 | 0,661 | 53,00 % | 35,12 % |
| DSSim | 0,134 | 0,31 | 13,41 % | 9,43 % |

Jugée par quatre indexeurs sur 96 livres, la réindexation de Falcon remonte à 74,95 % de précision et 46,40 % de rappel. Les indexeurs ne s'accordent entre eux qu'à 60 % (Jaccard ; α de Krippendorff 0,62), et ils refusent près d'un index d'origine sur cinq. Le plafond n'est donc pas 100 %.

**Correspondances multiples** [9]. « Gases; mechanics » n'existe comme concept unique que dans Brinkman. Les tentatives de générer automatiquement des correspondances d'ensemble à ensemble échouent : l'utilité est « low at the moment », avec 6,60 % de précision sur les annotations pour la meilleure variante par rang et une explosion combinatoire. L'équivalence composée doit rester une saisie assistée, non une sortie de matcher.

**Suggestion** [10]. En faisant de l'alignement un moteur de propositions pour l'indexeur, la classe la plus sûre atteint 72,7 % de précision et 47,9 % de rappel ; toutes classes réunies, 81 % de rappel mais 9,4 % de précision. C'est la proposition graduée, non l'écriture automatique, qui est exploitable.

## 3. Avant et autour de STITCH

### 3.1 Les concordances intellectuelles

**MACS** relie LCSH, RAMEAU et SWD sans pivot, par des liens entre vedettes que chaque bibliothèque garde sous son contrôle [17][18]. Ses données ont servi de référence à l'OAEI 2009 : 87 183 correspondances LCSH–RAMEAU, 13 723 RAMEAU–SWD, 12 203 LCSH–SWD, pour des vocabulaires d'environ 340 000, 150 000 et 800 000 vedettes [13]. L'asymétrie dit la réalité du travail humain : la couverture suit les moyens, non les besoins. **TELplus** a repris le problème par les instances sur les trois mêmes vocabulaires, avec des correspondances de qualité « surprisingly good » même à partir de traductions naïves [11].

**HILT** et **Renardus** choisissent au contraire un pivot, la Dewey [19][20][21]. L'étude de McCulloch et Macgregor sur 200 correspondances vers la Dewey [19] montre le coût du pivot : 56,5 % sont des relations vers plus spécifique, 13 % seulement des équivalences exactes ; l'accord entre les deux auteurs est de 82 %, de 98 % pour le MeSH à 68 % pour l'UNESCO. **CrissCross** (2006-2010) attribue aux liens SWD→Dewey un « degré de déterminité » à quatre valeurs, relation dirigée et pondérée [22].

**KoMoHe** [23], qui absorbe les concordances de CARMEN et d'infoconnex, est l'entreprise la plus vaste : 25 vocabulaires, 11 disciplines, 64 concordances, plus de 513 000 relations. Elles se répartissent en 45 % d'équivalences, 20 % de relations vers plus générique, 14 % associatives, 9 % vers plus spécifique et 12 % de **relations nulles**, c'est-à-dire de constats explicites qu'il n'y a pas d'équivalent. Les concordances bilatérales ne sont pas symétriques, et des combinaisons de termes sont admises. L'effet sur la recherche a été mesuré :

| Test | Rappel | Précision |
|---|---|---|
| Recherche contrôlée, 13 concordances | +91,8 % | +53,2 % |
| dont interdisciplinaires (8) | +135,6 % | +67,8 % |
| dont intradisciplinaires monolingues | +11,1 % | +17,4 % |
| Ajout des termes à une recherche en texte libre (8) | +20,7 % | −13,6 % |

**L'alignement rapporte d'autant plus que les vocabulaires sont éloignés**, et presque rien entre voisins ; ajouté à l'aveugle à une requête libre, il fait perdre en précision. Le bénéfice d'une relation nulle est également pratique : elle distingue « cherché, absent » de « jamais examiné ».

**AGROVOC**, aligné à la fois à la main et par machine, fournit la comparaison la plus nette [24]. Plus de 40 % des correspondances manuelles avec la SWD, dans le groupe des termes divers, relèvent des trois classes de difficulté les plus hautes (savoir d'arrière-plan notamment) ; l'automatique y trouve moins de 4 % des siennes, et 13,77 % de ses propositions y sont fausses. Le vocabulaire est aujourd'hui un nœud de données liées [25][26]. OCLC a exposé très tôt des vocabulaires et leurs correspondances sous forme de services web [27] ; Zeng et Chan ont donné la typologie de référence de ces approches [28], et Doerr l'analyse théorique : l'alignement doit porter sur le sens voulu par les créateurs, et le passage d'un vocabulaire à l'autre introduit un flou que l'on peut limiter [29].

### 3.2 Les musées et l'audiovisuel

**MultimediaN E-Culture** [30] défend l'alignement minimal : peu de liens, lexicaux, triviaux, mais suffisants pour qu'une recherche traverse les collections (« a little semantics goes a long way »). **CHIP** fonde sur les mêmes vocabulaires un système de recommandation au Rijksmuseum [31].

Les travaux de **Tordai** en sont le pendant rigoureux. Entre le thésaurus du RKD (3 576 concepts) et Cornetto [32], la base lexicale donne 0,93 de précision pour 0,55 de rappel ; Falcon ajoute des liens à 67 % de précision, en vingt heures. La procédure recommandée (accepter la base ; retenir l'intersection des techniques ; lever les homonymies par la concordance d'un parent ou d'un enfant ; traiter le reste à la main) atteint 0,82 de précision, 0,80 de rappel. Le jugement humain coûte environ vingt secondes par correspondance. À l'échelle AAT–WordNet [33], 27 992 concepts : la base lexicale en couvre 8 %, la combinaison des techniques 32,9 % à une précision voisine de 0,70.

**Hollink et al.** [34] montrent qu'il est plus rentable de corriger les correspondances **les plus utilisées** que des correspondances tirées au hasard. ARIA et WordNet plafonnent vers 0,70 de précision face à l'AAT ; un vocabulaire plus proche et mieux structuré, SVCN, atteint 0,90.

**Amalgame** [35] puis **CultuurLink** renoncent à la boîte noire : l'alignement devient une chaîne d'étapes simples, chacune produisant un sous-ensemble nommé que l'on sonde séparément. Sur MIMO [36], la simple égalité d'étiquettes retrouve plus de 50 % et jusqu'à 80 % des alignements possibles, avec des faux amis de polysémie (« zang », chant ou cymbale), que l'utilisateur écarte à la main. Amalgame est toujours maintenu (version 1.1.0 de 2026 sur Zenodo).

**Europeana.** L'évaluation comparée de sept outils d'enrichissement [37] oppose les champs structurés (EF 0,985 de précision relâchée et 0,965 stricte ; TEL 0,982 et 0,982) au texte libre (VocMatch 0,774 et 0,312 ; Ontotext v2 0,924 et 0,632). L'écart entre relâchée et stricte mesure exactement l'enrichissement *vrai mais trop large*. Le rapport associé [38] conseille de choisir la cible selon sa licence, sa couverture et sa granularité, puis de la tester sur un échantillon. **ATHENA** et **Linked Heritage** ont produit des guides de conversion en SKOS et une plateforme terminologique, la TMP [40] ; nous n'avons trouvé aucune trace documentée d'une « TMP2 ». **HIVE** relève de l'indexation assistée multi-vocabulaire plus que de l'alignement [41].

### 3.3 Iconclass et l'AAT : le précédent le plus direct

Trois tentatives se suivent. Weda (2017) apparie les mots-clés d'Iconclass à l'AAT avec OpenRefine puis CultuurLink et rapporte environ 35 %, puis 50 % de termes trouvés [42] ; ses données n'ont pas été publiées. David et Kamerling (2019) en font un moteur de recommandation, avec beaucoup de faux positifs selon Breit [43][39]. Breit (2020) [39] ajoute une désambiguïsation par le contexte, évaluée sur 100 mots-clés ambigus (242 candidats) :

| Vérité retenue | Système : P / R / F1 | Tout accepter : P / R / F1 |
|---|---|---|
| union des deux annotateurs | 0,76 / 0,46 / 0,57 | 0,57 / 1,00 / 0,73 |
| intersection | 0,59 / 0,54 / 0,57 | 0,37 / 1,00 / 0,54 |

Le système ne bat donc « tout accepter » que de trois points sur la vérité la plus stricte. Deux enseignements demeurent. L'auteure écarte d'emblée l'alignement notation–concept et prend pour objet les mots-clés, plus proches d'un thésaurus. Et elle constate que le contexte tiré des divisions 6 à 9 est du bruit : un crabe du combat contre l'Hydre ne se laisse pas désambiguïser par ses voisins narratifs. **Ses résultats sont les seuls publiés sous une forme téléchargeable** (§ 7).

### 3.4 Biblissima

L'agrégateur a réuni les notices d'Initiale et de Mandragore et rapproché leurs deux vocabulaires iconographiques, plus de 27 000 descripteurs en tout, pour plus de 306 000 notices [44]. Le référentiel public attribue à chaque descripteur un identifiant BnF et, quand il existe, un identifiant Wikidata ou d'autres référentiels. Il ne contient aucune propriété Iconclass (recherche par l'API, résultat vide).

## 4. Les campagnes OAEI

| Année, données | Résultat marquant | Référence |
|---|---|---|
| 2007 alimentation, AGROVOC–NALT | Falcon : rappel 0,49 toutes relations, 0,90 pour les seules équivalences exactes | [12] |
| 2007 bibliothèque, GTT–Brinkman | Falcon 97 % de précision ; 3 493 de ses 3 697 liens se trouvent déjà dans la référence lexicale | [12] |
| 2008 bibliothèque | DSSim 93,3 % / 68,0 % ; relations non exactes de TaxoMap : 25,1 % correctes | [45] |
| 2009 LCSH–RAMEAU–SWD | un seul participant ; précision 72,1 / 27,1 / 44,4 %, couverture 5,7 / 1,4 / 0,03 % | [13] |
| 2012 STW–TheSoz | base lexicale F 0,720 ; meilleur système 0,674 ; 38 à 251 correspondances justes absentes de la référence | [14] |
| 2013 STW–TheSoz | F 0,76 contre 0,74 pour la base | [15] |
| 2014 STW–TheSoz | F 0,80 en exploitant les annotations SKOS ; approches « still based exclusively on lexical approaches » | [16] |

Trois constats traversent ces années. Les équivalences exactes se trouvent, les relations hiérarchiques non. La conversion de SKOS vers OWL, exigée par les matchers, détruit une part de l'information. Aucune référence humaine n'est complète. LogMap, AgreementMakerLight, Silk et LIMES [46][47][48][49] sont conçus pour des ontologies ou des bases à propriétés comparables ; rien dans ce que nous avons lu ne montre un avantage pour des vocabulaires d'indexation pauvres en structure.

## 5. Normes et formats

### 5.1 Ce que chaque modèle sait dire

| Modèle | Équivalence graduée | Hiérarchie, association | Composée | Absence | Provenance par lien |
|---|---|---|---|---|---|
| ISO 25964-2 [50][51] | exacte, inexacte, partielle | oui | **intersection (EQ +) et cumul (EQ \|)** | non vérifié | recommandée, sans format imposé |
| SKOS [52] | exactMatch, closeMatch | broad, narrow, relatedMatch | non | non | non (triplet nu) |
| SKOS-THES [53] | — | partitif, instanciel, générique | `CompoundEquivalence`, **entre termes d'un même thésaurus** | non | non |
| EDOAL [54] | = , < , >, mesure | oui | oui (opérateurs algébriques) | non | annotations |
| SSSOM [55] | prédicat libre, confiance | oui | hors modèle de base | par prédicat nié (`predicate_modifier`) | **oui, justification obligatoire** |
| JSKOS 0.7.1 [56] | types SKOS, `mappingRelevance` | oui | **oui : `memberSet`, `memberList`, `memberChoice`** | non vérifié | oui, `justification` de type SEMAPV |

ISO 25964-2 donne les deux figures de la composition. L'**intersection** : *Women executives* EQ *Women + Executives*. Le **cumul** : *Inland waterways* EQ *Rivers | Canals* [51]. La confusion des deux est une faute de logique aux effets concrets, puisque la première se traduit en requête par ET, la seconde par OU. La Déisis relève de l'intersection ; les « autres invertébrés » de Mandragore, du cumul. La norme de 2013 est signalée comme devant être révisée (stade 90.92, août 2026) [50].

JSKOS est le seul format d'échange de cette liste à réunir équivalence composée, justification et service web éprouvé. SSSOM est le plus simple à relire et à versionner, un tableau dont seuls le prédicat et la justification sont obligatoires, au prix d'une convention locale pour les composées.

### 5.2 L'intégrité SKOS

`skos:exactMatch` est symétrique et **transitif** (S45) ; `closeMatch` ne l'est pas, délibérément. `exactMatch` est disjoint de `broadMatch` et de `relatedMatch` (S46), donc aussi de `narrowMatch` par symétrie [52]. `broadMatch` est sous-propriété de `broader` (S41) : charger des correspondances dans le même graphe que les vocabulaires en modifie la hiérarchie. Deux contrôles découlent de là : refuser qu'un couple porte à la fois une équivalence exacte et une relation hiérarchique, **y compris après fermeture transitive** ; stocker les correspondances à part des vocabulaires. Baker et al. rappellent que ce minimalisme est voulu [57].

### 5.3 Infrastructures vivantes

**coli-conc** réunit un registre de vocabulaires (alimenté par BARTOC), un registre de concordances, l'éditeur Cocoda et le serveur JSKOS [58][59]. Il comptait 385 000 correspondances en 2019, plus 360 000 tirées de Wikidata [60]. Son domaine étant inaccessible depuis notre réseau, nous ne savons pas s'il contient des correspondances Iconclass.

**Wikidata** sert de carrefour. Neubert, qui y a versé la concordance STW–GND, relève sur 50 identifiants GND sondés 42 équivalences exactes et 7 autres relations, et propose de qualifier le type de relation [61]. Cette qualification (P4390) existe ; elle est à peu près absente pour Iconclass (§ 7).

**Opentheso** (CNRS, licence CeCILL-C) gère et expose des thésaurus conformes à ISO 25964 avec import et export SKOS et API [62] ; **Ginco**, du ministère de la Culture, déclare prendre en charge les alignements [63] ; **Skosmos** est un outil de publication (site inaccessible, 403). L'**API de réconciliation** du W3C Entity Reconciliation Community Group [64], employée par OpenRefine [65], est le contrat le plus simple à implémenter : une chaîne en entrée, des candidats notés en sortie. Elle propose, elle ne consigne pas.

**Linked Art** [66] distingue ce que la plupart des alignements confondent : `represents` (telle personne, tel lieu), `represents_instance_of_type` (un parasol quelconque) et `about` (le thème évoqué, la guerre dans un portrait de général). Deux codes peuvent désigner la même chose et n'avoir pas le même rapport à l'image ; *Prospérité*, allégorie dans l'un, notion dans l'autre, en est l'exemple courant.

## 6. Leçons de méthode

**Le sens de la relation compte.** Une table A→B n'est pas l'inverse d'une table B→A [23]. La granularité étant inégale, la plupart des correspondances vers un pivot ou un système plus pauvre sont hiérarchiques : 56,5 % dans le cas HILT.

**La transitivité dérive.** Sur le web de données, seulement 51 % (±21) des `owl:sameAs` d'un échantillon jugé sont corrects [67]. La fermeture transitive de 558 millions de liens produit une classe de 177 794 termes où Albert Einstein voisine avec des pays et la chaîne vide [68] ; les estimations du taux d'erreur vont de 2,8 à 20 % selon les études recensées [69]. Raad et al. repèrent les liens douteux par la structure de communauté du graphe [70]. Conséquence : un chemin Iconclass → Wikidata → AAT est une **proposition dérivée**, à afficher avec son chemin, jamais une équivalence acquise.

**L'accord humain borne la mesure.**

| Étude | Tâche | Accord |
|---|---|---|
| Tordai 2009 [32] | 6 catégories, puis 2 | κ 0,58 ; 0,70 |
| Tordai 2011 [71] | 7 catégories, cinq juges, trois expériences | κ moyen 0,47 à 0,61 |
| Tordai 2011 [71] | 2 catégories | κ moyen 0,51 à 0,71 |
| Halpin 2010 [67] | type d'identité, 6 catégories | κ 0,16 ; 0,32 après regroupement |
| Europeana 2016 [37] | enrichissements, 16 juges | κ de Fleiss 0,33 malgré 79,9 % d'accord brut |
| Isaac 2008 [5] | index acceptables | α 0,62 |
| Breit 2020 [39] | mot-clé Iconclass–AAT, 2 non-experts | 37 % |

Les désaccords se concentrent entre *associé* et *sans rapport* (24 %) et entre *exact* et *proche* (20 %) ; le sens de la hiérarchie, lui, n'est presque jamais disputé (0,19 %) [71]. Il est donc raisonnable de demander à un relecteur « même chose, plus large, plus étroit, rien », et de traiter la distinction exact/proche comme secondaire.

**L'évaluation doit dire son protocole.** Le rappel absolu est presque toujours inconnu ; on emploie le rappel relatif à l'union des systèmes, qui dépend des participants [37][45]. Un échantillon stratifié, pondéré par la fréquence d'usage réelle, est plus informatif qu'un échantillon uniforme [34].

## 7. Ce qui est téléchargeable aujourd'hui (tests du 22 décembre 2026)

### 7.1 Sources

| Source | Contenu mesuré | Licence | HTTP |
|---|---|---|---|
| Iconclass, dépôt de données (Zenodo 7074601) | 39 977 notations de schéma, 1 346 423 notations développées ; textes et mots-clés multilingues | CC0 | 200 |
| iconclass.org, JSON par notation | une notice par code | CC0 | 200 |
| Mandragore, SKOS Turtle, 6,38 Mo | 20 448 concepts ; 6 731 liés à la BnF ; 1 406 relations `broader` seulement | Licence ouverte de l'État | 200 |
| Initiale, sujets (Opentheso th1156, API) | 19 364 concepts, 26 655 `broader` (polyhiérarchie), français seul, **aucun alignement** | **non déclarée** dans l'export | 200 |
| Breit 2020, mots-clés Iconclass → AAT | 1 801 mots-clés anglais, 1 984 liens, non validés | CC BY 4.0 | 200 |
| Wikidata P1256 | 4 110 éléments, 4 145 notations distinctes | CC0 | 200 |
| MACS | — | — | site injoignable |
| STITCH (Mandragore–Iconclass, ARIA) | sur demande à la BnF pour Mandragore | — | démonstrateur éteint |
| OAEI bibliothèque 2007-2014 | pages en ligne, aucune donnée iconographique | variable | 200 |
| Zenodo, requête « iconclass » | 33 dépôts, aucun alignement vers un autre vocabulaire | — | 200 |

### 7.2 Wikidata comme pont

Nombre d'éléments portant une notation Iconclass **et** l'identifiant indiqué :

| Référentiel | Propriété | Éléments |
|---|---|---|
| GND | P227 | 2 325 |
| Bibliothèque du Congrès | P244 | 2 082 |
| AAT | P1014 | 1 530 |
| BnF | P268 | 1 401 |
| Dewey | P1036 | 1 270 |
| Biblissima | P11493 | 948 |
| Thésaurus RKD | P8519 | 715 |
| IdRef | P269 | 431 |
| TGM | P5160 | 350 |
| Getty Iconography Authority | P5986 | 260 |
| Initiale | P10236 | 0 |
| Joconde, représentation | P10237 | 0 (propriété créée, jamais employée) |

P6839, parfois citée pour la GND, est l'identifiant TV Tropes ; la GND est P227. Il n'existe pas de propriété pour le thésaurus de Garnier. Le type de relation (P4390) n'est renseigné que sur une vingtaine d'énoncés : 9 exacts, 6 proches, 3 plus étroits, 2 plus larges, contre 4 214 sans qualification.

**Qualité.** Sur 4 145 notations distinctes, 4 116 (99,3 %) existent dans Iconclass ; les 29 absentes sont surtout des noms entre crochets mal formés (`95A(ORESTES)2(Pylades)5`, `82A(DON-QUIXOTE)`). 72 codes sont portés par plusieurs éléments, 107 éléments portent plusieurs codes.

**Couverture.** 4 110 éléments face à près de 40 000 notations, soit environ un dixième. Les 1 663 couples Iconclass–AAT se répartissent ainsi par division : 4 (société, civilisation, culture) 1 126 notations ; 2 (nature) 199 ; 1 (religion) 92 ; 3 (être humain) 85 ; 5 (idées abstraites) 23 ; 9 (mythologie) 5 ; 7 (Bible) 4 ; 8 (littérature) 3 ; 0 (art abstrait) 1. **Le pont transporte les objets, il ne transporte pas les scènes.** C'est cohérent avec l'AAT, qui exclut les sujets iconographiques nommés, et cela désigne la Getty Iconography Authority (260 éléments) comme la cible manquante.

### 7.3 Mandragore ↔ Iconclass, expérience reproduite en petit

Mesure propre : étiquettes françaises, normalisation élémentaire (casse, accents, article initial), égalité stricte.

| Voie | Concepts Mandragore couverts | dont vers une seule notation |
|---|---|---|
| texte Iconclass complet | 495 (2,4 %) | 473 |
| segments du texte (découpé aux virgules et points-virgules, parenthèses ôtées) | 2 402 (11,7 %) | 979 |
| mots-clés français d'Iconclass | 2 956 (14,5 %) | 961 |
| Wikidata, par l'identifiant BnF | 425 | — |
| segments ou Wikidata | 2 537 (12,4 %) | — |

Un intitulé français d'Iconclass compte neuf mots en médiane ; 15 % seulement en ont trois ou moins. L'égalité de termes a donc peu de prise. Les deux voies, lorsqu'elles proposent toutes deux quelque chose (290 concepts), ont au moins une notation commune dans 258 cas, soit 89 % : **leur concordance est un bon signal de confiance, mais ne concerne que 1,3 % du vocabulaire.**

Nous avons parcouru soixante correspondances « segment » à candidat unique : 46 paraissent justes ou très proches (77 % ; intervalle de Wilson à 95 % : 65-86 %). Ce jugement est celui d'un seul lecteur, un modèle de langue, non d'un iconographe ; il vaut comme ordre de grandeur. Les quatorze erreurs sont typées :

- homonymie de personnes : *Eurydice*, nymphe, rattachée à la femme de Créon (94B1613) ; *Ozias*, roi de Juda, à celui de Judith (71U411) ;
- **personne prise pour une scène où elle figure** : *Hadad*, *Néhémie*, *Arphaxad* ;
- chose et notion : *rage*, maladie, et la colère (56E2) ; *angélique*, plante, et l'héroïne de l'Arioste ;
- nom propre et vertu : *Constance*, reine de France, et la constance (53A21).

Presque toutes auraient été arrêtées par un contrôle du **type** (personne, scène, objet, notion). La définition de Mandragore (« plante apiacée », « roi de Juda ») et la division d'Iconclass suffisent souvent à l'établir. C'est le filtre au meilleur rendement.

La voie Wikidata, sondée sur quarante cas, se trompe autrement : une seule erreur franche (Léonidas Iᵉʳ rattaché à `98B(LEONIDAS II)`), mais environ un quart de décalages de granularité (*Ovide* → « portrait d'Ovide », *Dédale* → ses attributs, *cellier* → « cave à vin »).

Enfin l'export de Mandragore illustre le problème général. Sa note annonce que les liens vers RAMEAU sont des `closeMatch`, « sans vérification systématique » ; le fichier contient 6 712 `exactMatch` et 19 `closeMatch`, et *armoiries* y est en `exactMatch`. **Le prédicat reçu n'est pas une garantie** ; il faut conserver la source et l'état de validation.

Pour Initiale, 2 573 des 19 364 sujets (13 %) retrouvent une étiquette de Mandragore, parenthèses ôtées. Beaucoup sont des phrases (« Tentatives d'Adras, roi de Crète, pour faire disparaître son fils »), plus proches d'Iconclass par l'esprit que de Mandragore.

## 8. Conséquences pour la conception d'un outil

1. **Proposer, ne pas écrire.** Aucune méthode n'autorise la conversion silencieuse d'une notation. L'outil affiche des candidats, leur voie et leur chemin ; une personne accepte, corrige ou refuse. Le refus et l'absence d'équivalent sont enregistrés au même titre.
2. **La correspondance est un objet** : sources et versions, deux côtés, relation, justification SEMAPV, auteur, date, état, usage. SSSOM comme format de dépôt, JSKOS comme format d'échange avec coli-conc.
3. **Chaque côté est un ensemble**, avec un opérateur explicite ET ou OU, à un élément dans le cas ordinaire. Ce choix est peu coûteux au départ et très coûteux après coup. Les clés d'Iconclass et les noms entre crochets doivent être adressables.
4. **Lexique d'abord, type ensuite, structure en départage.** Égalité normalisée sur les mots-clés et les segments ; rejet par incompatibilité de type ; parent ou enfant commun pour lever l'homonymie ; pont par identifiants externes comme seconde voie indépendante.
5. **Pas de fermeture transitive automatique.** Un chemin de deux liens produit une proposition étiquetée comme dérivée.
6. **Contrôle S46** à l'import et à la saisie, après fermeture.
7. **L'usage avant la table.** Le gain mesuré vient de la recherche à travers des vocabulaires éloignés ; la vue d'une collection par le vocabulaire d'une autre, coupable d'un geste, est la fonction à construire en premier.
8. **Travailler par fréquence.** Aligner d'abord les descripteurs réellement employés dans le corpus ouvert, non le thésaurus entier. À vingt secondes par jugement [32], mille correspondances demandent cinq à six heures ; les 20 448 concepts de Mandragore, plus de cent.
9. **Mesurer et publier** l'accord entre relecteurs, avec un jeu de contrôle de quelques centaines de cas, stratifié par type.

## 9. Ce qui n'a pas pu être vérifié

- Texte intégral d'Angjeli et Isaac (IFLA 2008) et des articles IEEE 2009 et CHSW 2007 (serveurs fermés ou protégés contre les robots) ; aucun chiffre d'évaluation de l'alignement Mandragore–Iconclass n'a été trouvé.
- Contenu actuel du registre coli-conc et de BARTOC (domaines inaccessibles depuis notre réseau) ; présence d'Iconclass inconnue.
- CrissCross : pages en erreur ; le total des vedettes alignées n'est pas établi.
- Weda 2017 : les taux de 35 et 50 % viennent d'extraits de moteur de recherche ; le PDF du CIDOC répond 404.
- ISO 25964-2 : norme payante, connue par sa table des matières et par les diapositives de la responsable du projet.
- Licence de l'export Initiale : absente du fichier ; à demander à l'IRHT avant toute redistribution.
- Skosmos, OnaGUI, HIVE, CHIP, Silk, LIMES, LogMap, AML : notices vérifiées ou sites inaccessibles, documents non lus.
- Jugements du § 7.3 : lecteur unique, non expert.

## Bibliographie

1. van Gendt M., Isaac A., van der Meij L., Schlobach S., « Semantic Web Techniques for Multiple Views on Heterogeneous Collections: A Case Study », *ECDL 2006*, LNCS 4172, p. 426-437. DOI 10.1007/11863878_36 ; https://www.cs.vu.nl/STITCH/papers/STITCH-ECDL06.pdf [lu : texte intégral]
2. Version courte et démonstration, BNAIC 2006, liées depuis https://www.cs.vu.nl/STITCH/publications.html [lu : texte intégral]
3. Angjeli A., Isaac A., « Web sémantique et interopérabilité des vocabulaires », communication à l'IFLA, 2008. HAL hal-00876135 [lu : résumé]
4. Démonstrateur BnF–KB, https://www.cs.vu.nl/STITCH/BNF_KB_demo.html [lu : texte intégral]. — 4 bis. W3C SWD, cas d'usage *EucManuscriptsDetailed*, https://www.w3.org/2006/07/SWD/wiki/EucManuscriptsDetailed [lu : texte intégral]
5. Isaac A. et al., « Putting Ontology Alignment in Context: Usage Scenarios, Deployment and Evaluation in a Library Case », *ESWC 2008*, p. 402-417. DOI 10.1007/978-3-540-68234-9_31 [lu : texte intégral]. Voir aussi Isaac A. et al., « Evaluating Thesaurus Alignments for Semantic Interoperability in the Library Domain », *IEEE Intelligent Systems* 24(2), 2009, p. 76-86. DOI 10.1109/MIS.2009.26 [notice seule]
6. BnF, « Thésaurus Mandragore », https://api.bnf.fr/fr/thesaurus-mandragore [lu : texte intégral ; fichier Turtle téléchargé]
7. van der Meij L., Isaac A., Zinn C., « A Web-Based Repository Service for Vocabularies and Alignments in the Cultural Heritage Domain », *ESWC 2010*. DOI 10.1007/978-3-642-13486-9_27 [lu : partiel]
8. Isaac A., van der Meij L., Schlobach S., Wang S., « An Empirical Study of Instance-Based Ontology Matching », *ISWC 2007*, p. 253-266. DOI 10.1007/978-3-540-76298-0_19 [lu : texte intégral]
9. Wang S., Isaac A., van der Meij L., Schlobach S., « Multi-Concept Alignment and Evaluation », *OM 2007*, CEUR 304. https://ceur-ws.org/Vol-304/paper6.pdf [lu : texte intégral]
10. Isaac A. et al., « Vocabulary Matching for Book Indexing Suggestion in Linked Libraries – A Prototype Implementation and Evaluation », *ISWC 2009*, p. 843-859. DOI 10.1007/978-3-642-04930-9_53 [lu : partiel]
11. Wang S. et al., « Matching Multi-lingual Subject Vocabularies », *ECDL 2009*, p. 125-137. DOI 10.1007/978-3-642-04346-8_14 [lu : résumé]
12. Euzenat J. et al., « Results of the Ontology Alignment Evaluation Initiative 2007 », CEUR 304. https://ceur-ws.org/Vol-304/paper9.pdf [lu : partiel, sections alimentation et bibliothèque]
13. Résultats OAEI 2009, CEUR 551 [lu : partiel, section bibliothèque]
14. Résultats OAEI 2012, CEUR 946 [lu : partiel, section bibliothèque]
15. Résultats OAEI 2013, CEUR 1111 [lu : partiel, section bibliothèque]
16. Résultats OAEI 2014, CEUR 1317 [lu : partiel, section bibliothèque]
17. Landry P., « Multilingual Subject Access: The Linking Approach of MACS », *Cataloging & Classification Quarterly* 37(3-4), 2004, p. 177-191. DOI 10.1300/J104v37n03_11 [notice seule]
18. Clavel-Merrin G., « MACS (Multilingual Access to Subjects): A Virtual Authority File Across Languages », *Cataloging & Classification Quarterly* 39(1-2), 2004, p. 323-330. DOI 10.1300/J104v39n01_02 [notice seule]
19. McCulloch E., Macgregor G., « Analysis of equivalence mapping for terminology services », *Journal of Information Science* 34(1), p. 70-92. DOI 10.1177/0165551507079130 [lu : partiel]
20. Nicholson D., Dunsire G., Neill S., « HILT: Moving Towards Interoperability in Subject Terminologies », *Journal of Internet Cataloging* 5(4), 2002, p. 97-111. DOI 10.1300/J141v05n04_07 [notice seule]
21. Koch T., Neuroth H., Day M., « Renardus: Cross-browsing European subject gateways via a common classification system (DDC) », 2003, p. 25-34. DOI 10.1515/9783110964912.25 [notice seule]
22. Projet CrissCross, https://ixtrieve.fh-koeln.de/crisscross/swd-ddc-mapping_en.html [extraits via moteur ; page en erreur 503]
23. Mayr P., Petras V., « Cross-concordances: terminology mapping and its effectiveness for information retrieval », 2008. arXiv 0806.3765 [lu : texte intégral]
24. Lauser B. et al., « Comparing human and automatic thesaurus mapping approaches in the agricultural domain », *DC-2008*. arXiv 0808.2246 ; DOI 10.18452/1251 [lu : partiel]
25. Caracciolo C. et al., « The AGROVOC Linked Dataset », *Semantic Web* 4(3), 2013, p. 341-348. DOI 10.3233/SW-130106 [notice seule]
26. Subirats-Coll I. et al., « AGROVOC: The linked data concept hub for food and agriculture », *Computers and Electronics in Agriculture* 196, 2022, 105965. DOI 10.1016/j.compag.2020.105965 [notice seule]
27. Vizine-Goetz D., Houghton A., Childress E., « Web services for controlled vocabularies », *Bulletin of ASIS&T* 32(5), 2006, p. 9-12. DOI 10.1002/bult.2006.1720320505 [notice seule]
28. Zeng M. L., Chan L. M., « Trends and issues in establishing interoperability among knowledge organization systems », *JASIST* 55(5), p. 377-395. DOI 10.1002/asi.10387 [notice seule]
29. Doerr M., « Semantic Problems of Thesaurus Mapping », *Journal of Digital Information* 1(8), 2001. https://jodi-ojs-tdl.tdl.org/jodi/index.php/jodi/article/view/31 [lu : résumé]
30. Schreiber G. et al., « Semantic annotation and search of cultural-heritage collections: The MultimediaN E-Culture demonstrator », *Journal of Web Semantics* 6(4), 2008, p. 243-249. DOI 10.1016/j.websem.2008.08.001 [lu : partiel]
31. Aroyo L. et al., « CHIP Demonstrator: Semantics-Driven Recommendations and Museum Tour Generation », *ISWC 2007*, p. 879-886. DOI 10.1007/978-3-540-76298-0_64 [notice seule]
32. Tordai A. et al., « Combining Vocabulary Alignment Techniques », *K-CAP 2009*, p. 25-32. DOI 10.1145/1597735.1597741 ; https://www.cs.vu.nl/~guus/papers/Tordai09a.pdf [lu : texte intégral]
33. Tordai A. et al., « Aligning Large SKOS-Like Vocabularies: Two Case Studies », *ESWC 2010*, p. 198-212. DOI 10.1007/978-3-642-13486-9_14 [lu : partiel]
34. Hollink L., van Assem M., Wang S., Isaac A., Schreiber G., « Two Variations on Ontology Alignment Evaluation: Methodological Issues », *ESWC 2008*, p. 388-401. DOI 10.1007/978-3-540-68234-9_30 [lu : partiel]
35. van Ossenbruggen J., Hildebrand M., de Boer V., « Interactive Vocabulary Alignment », *TPDL 2011*, p. 296-307. DOI 10.1007/978-3-642-24469-8_31 [lu : partiel]
36. Manguinhas H. et al., « Linking Subject Labels in Cultural Heritage Metadata to MIMO Vocabulary using CultuurLink », *NKOS 2016*, CEUR 1676, p. 32-35. https://ceur-ws.org/Vol-1676/paper4.pdf [lu : texte intégral]
37. Manguinhas H., Freire N., Isaac A., Stiller J., Charles V. et al., « Exploring Comparative Evaluation of Semantic Enrichment Tools for Cultural Heritage Metadata », *TPDL 2016*, p. 266-278. DOI 10.1007/978-3-319-43997-6_21 [lu : partiel]
38. Europeana Task Force, *Final report on Evaluation and Enrichment*, 2015, http://pro.europeana.eu/taskforce/evaluation-and-enrichments [lu : partiel]
39. Breit A., « Interlinking Iconclass Data with Concepts of Art & Architecture Thesaurus », *AI4HI-2020* (LREC), p. 11-15. https://aclanthology.org/2020.ai4hi-1.2 ; données : https://github.com/annabreit/vocabulary-interlinking (CC BY 4.0) [lu : texte intégral]
40. Linked Heritage, D3.1, rapport sur la terminologie (CORDIS 270905), https://cordis.europa.eu/docs/projects/cnect/5/270905/080/deliverables/001-D31Terminology10.pdf [lu : partiel]
41. Greenberg J. et al., « HIVE: Helping interdisciplinary vocabulary engineering », *Bulletin of ASIS&T* 37(4), 2011, p. 23-26. DOI 10.1002/bult.2011.1720370407 [notice seule]
42. Weda R., communication CIDOC 2017, Tbilissi, https://www.slideshare.net/slideshow/iconclass-aat-cidoc-2017-tbilisi/80643213 [extraits via moteur ; décrite aussi dans 39]
43. David R., Kamerling T., « Relevancy Scoring for Knowledge-based Recommender Systems », *IC3K 2019*, p. 233-239. DOI 10.5220/0008068602330239 [notice seule ; décrit d'après 39]
44. Biblissima, page de projet, https://projet.biblissima.fr/en/node/1276 [lu : texte intégral] ; référentiel https://data.biblissima.fr [API testée]
45. Résultats OAEI 2008, CEUR 431, https://ceur-ws.org/Vol-431/oaei08_paper0.pdf [lu : partiel, section bibliothèque]
46. Jiménez-Ruiz E., Cuenca Grau B., Zhou Y., « LogMap 2.0 », *Nature Precedings*, 2011. DOI 10.1038/npre.2011.6670.1 [notice seule]
47. Faria D. et al., « The AgreementMakerLight Ontology Matching System », 2013, p. 527-541. DOI 10.1007/978-3-642-41030-7_38 [notice seule]
48. Volz J., Bizer C., Gaedke M., Kobilarov G., « Discovering and Maintaining Links on the Web of Data » (Silk), *ISWC 2009*, p. 650-665. DOI 10.1007/978-3-642-04930-9_41 [notice seule]
49. Ngonga Ngomo A.-C., « On Link Discovery using a Hybrid Approach » (LIMES), *Journal on Data Semantics* 1(4), 2012, p. 203-217. DOI 10.1007/s13740-012-0012-y [notice seule]
50. ISO 25964-2:2013, fiche et table des matières, https://standards.iteh.ai/catalog/standards/iso/7f6e5752-acbf-4f7f-9a8a-6e29f23c69d0/iso-25964-2-2013 ; page NISO https://www.niso.org/schemas/iso25964 [lu : table des matières]. Voir aussi Dextre Clarke S., Zeng M. L., *Information Standards Quarterly* 24(1), 2012. DOI 10.3789/isqv24n1.2012.04 [notice seule]
51. Dextre Clarke S., diapositives 2011 (https://zenodo.org/records/8287211) et NKOS 2014 (https://nkos-eu.github.io/2014/content/NKOS2014-presentation-dextreclarke-ISO25964Mappings.pdf) [lu : texte intégral]
52. Miles A., Bechhofer S., *SKOS Simple Knowledge Organization System Reference*, W3C, 18 août 2009, § 10. https://www.w3.org/TR/skos-reference/ [lu : partiel]. SKOS-XL : https://www.w3.org/TR/skos-reference/skos-xl.html [lu : partiel]
53. ISO-THES, http://purl.org/iso25964/skos-thes (HTTP 200) [lu : partiel]
54. EDOAL, https://moex.gitlabpages.inria.fr/alignapi/edoal.html [lu : partiel] ; David J. et al., « The Alignment API 4.0 », *Semantic Web* 2(1), 2011, p. 3-10. DOI 10.3233/SW-2011-0028 [notice seule]. Synthèse sur l'appariement complexe : Thiéblin É. et al., « Survey on complex ontology matching », *Semantic Web* 11(4), 2020, p. 689-727. DOI 10.3233/SW-190366 [notice seule]
55. Matentzoglu N. et al., « A Simple Standard for Sharing Ontological Mappings (SSSOM) », *Database* 2022, baac035. DOI 10.1093/database/baac035 [lu : partiel] ; modèle de données : https://mapping-commons.github.io/sssom/dev/Mapping/ [lu : partiel]
56. JSKOS 0.7.1, https://gbv.github.io/jskos/ [lu : partiel]
57. Baker T., Bechhofer S., Isaac A., Miles A. et al., « Key Choices in the Design of Simple Knowledge Organization System (SKOS) », *Journal of Web Semantics* 20, 2013, p. 35-49. DOI 10.1016/j.websem.2013.05.001 [notice seule]
58. Balakrishnan U., Akter M., « Project Coli-conc: Mapping Library Knowledge Organisation Systems », *NKOS 2017*, CEUR 1937. https://ceur-ws.org/Vol-1937/paper5.pdf [lu : partiel]
59. Balakrishnan U., Voß J., Soergel D., « Towards integrated systems for KOS management, mapping, and access », 2018, p. 693-701. DOI 10.5771/9783956504211-693 [notice seule]
60. Rapport DFG coli-conc, 2019, https://zenodo.org/records/2668205 [lu : partiel]
61. Neubert J., « Wikidata as a Linking Hub for Knowledge Organization Systems? », *NKOS 2017*, CEUR 1937. https://ceur-ws.org/Vol-1937/paper2.pdf [lu : partiel]
62. Opentheso, fichier de présentation du dépôt miledrousset/opentheso [lu : texte intégral] ; Rousset M., Nouvel B., 2014, HAL halshs-02973874 [notice seule]
63. Ginco, fichier de présentation du dépôt culturecommunication/ginco [lu : texte intégral]
64. *Reconciliation Service API v0.2*, W3C Community Group, 10 avril 2023, https://www.w3.org/community/reports/reconciliation/CG-FINAL-specs-0.2-20230410/ [lu : partiel ; n'est pas une norme du W3C]
65. Delpeuch A., « A survey of OpenRefine reconciliation services », 2019. arXiv 1906.08092 [notice seule]
66. Linked Art, « Aboutness », https://linked.art/model/object/aboutness/ [lu : partiel]
67. Halpin H., Hayes P., McCusker J., McGuinness D., Thompson H., « When owl:sameAs Isn't the Same », *ISWC 2010*, p. 305-320. DOI 10.1007/978-3-642-17746-0_20 [lu : partiel]
68. Beek W. et al., « sameAs.cc », *ESWC 2018*, p. 65-80. DOI 10.1007/978-3-319-93417-4_5 [lu : partiel]
69. Raad J., Pernelle N., Saïs F., Beek W., van Harmelen F., « The sameAs Problem: A Survey on Identity Management in the Web of Data », 2019. arXiv 1907.10528 [lu : partiel]
70. Raad J. et al., « Detecting Erroneous Identity Links on the Web Using Network Metrics », *ISWC 2018*, p. 391-407. DOI 10.1007/978-3-030-00671-6_23 [notice seule]
71. Tordai A. et al., « Let's Agree to Disagree: On the Evaluation of Vocabulary Alignment », *K-CAP 2011*, p. 65-72. DOI 10.1145/1999676.1999689 [lu : texte intégral]
