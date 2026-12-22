# Annexe C. Iconographie computationnelle et alignement de vocabulaires, 2015-2026

Annexe de la [revue scientifique](./revue-scientifique.md). Elle couvre les ontologies, la vision par ordinateur, les modèles de langue et les correspondances récentes entre systèmes iconographiques.


Date des vérifications et des mesures : 22 décembre 2026.

**Conventions.** Chaque référence porte son état de lecture : *[lu : texte intégral]*, *[lu : partiel]* (les parties lues sont indiquées), *[lu : résumé]*, *[notice seule]* (existence, auteurs et identifiant contrôlés, contenu non lu). Les chiffres précédés de « mesure propre » ont été obtenus en téléchargeant les données publiques et en les comptant ; ils ne proviennent d'aucune publication et doivent être refaits si les fichiers changent. Les traductions des citations sont de l'auteur de cette note. Les systèmes iconographiques eux-mêmes et les alignements antérieurs (STITCH, MACS, piste « bibliothèques » d'OAEI) sont traités ailleurs.

## 1. Vue d'ensemble

Trois lignes de travail se sont développées presque séparément depuis 2015. La première modélise l'interprétation iconographique en ontologies. La deuxième apprend à des machines à attribuer des notations, surtout Iconclass, à des images. La troisième améliore l'alignement automatique de vocabulaires, d'abord par des modèles de langue de type BERT, puis par de grands modèles génératifs. Leur intersection, c'est-à-dire la correspondance entre *systèmes iconographiques*, reste peu fréquentée : un seul article évalué a été trouvé qui porte directement sur Iconclass et un autre vocabulaire [1], et il aligne les mots-clés d'Iconclass, non ses concepts.

Le fait le plus important de la période récente est pourtant ailleurs. Des tables de correspondance existent désormais, publiques et téléchargeables, produites à la main par l'équipe d'Iconclass (§ 5.2). La BnF et le ministère de la Culture publient par ailleurs Mandragore et le vocabulaire Garnier/Joconde sous licence ouverte (§ 5.3 et 5.4). Ces tables ont trois limites constantes : une couverture faible, des liens sans type, et aucune indication de ce que la conversion fait perdre.

## 2. Ontologies et graphes de connaissances

### 2.1 Modèles

| Modèle | Apport | Rapport à l'interopérabilité des vocabulaires | Réf. |
|---|---|---|---|
| VIR (2019) | Extension du CIDOC CRM pour les représentations visuelles et leurs attributs | Modélise l'énoncé iconographique, non la correspondance entre vocabulaires | [2] |
| Baroncini, Daquino, Tomasi (2021) | Onze cas d'étude, termes proposés pour l'iconologie, prolongeant le CIDOC CRM | Constate que l'iconologie manque aux ontologies existantes | [3] |
| Simulation Ontology / HyperReal (2021) | Relations symboliques (un signifiant, un signifié, un contexte) | Source des significations symboliques d'IICONGRAPH | [4] |
| ICON (2023) | Niveaux de Panofsky, provenance et confiance des interprétations | Aligné sur ArCo, CIDOC CRM, VIR, DOLCE, CiTO | [5] |
| SICON (2026) | Prolongement récent dans la même lignée | Voir [6] | [6] |
| ArCo (2019) | Graphe du patrimoine culturel italien | Source réexploitée par IICONGRAPH | [7] |
| Linked Art 1.0 | Profil d'usage du CIDOC CRM pour les musées | Distingue ce qui est *représenté* de ce dont l'œuvre *traite* | [8] |

La distinction faite par Linked Art est directement utile à un convertisseur. Le modèle emploie `represents` pour une entité identifiée, `represents_instance_of_type` pour une chose reconnue par son seul type (« une plage ») et `about` pour le sujet que l'œuvre évoque, par opposition à l'objet montré [8]. Une notation Iconclass peut relever de n'importe lequel des trois : `25F23(LION)` désigne un type, `11H(…)` un individu, un code allégorique un sujet. La page de documentation consultée ne mentionne pas Iconclass et ne dit donc pas comment répartir ses notations.

### 2.2 Évaluation des graphes existants

Baroncini et ses coauteurs ont évalué les énoncés iconographiques de plusieurs graphes [9]. Ils les trouvent « generally correct but often not complete » et concluent à « the unsuitability of the KG schemas to describe icon information with the required granularity ». IICONGRAPH [10] répond en partie à ce constat. Sartini relève que Wikidata aplatit les niveaux de Panofsky dans une seule propriété, *depicts*, avec plus de 372 000 énoncés sur des peintures en décembre 2023. Il reconstruit un graphe d'environ 150 000 peintures et 29 millions de triplets. Le critère d'évaluation CR6, qui mesure les références à des taxonomies extérieures, est toutefois écarté explicitement : le travail ne traite pas « referring to external taxonomies of art and culture (CR6) ». C'est une lacune déclarée par l'auteur, et c'est exactement celle de l'interopérabilité des vocabulaires.

D'un autre côté, Adamou et Picca montrent que la variété émotionnelle des images « remains largely unexpressed » par Iconclass [11]. Convertir vers Iconclass perd donc de l'information même quand la correspondance est juste.

## 3. Iconclass calculé : de la vision par ordinateur aux modèles multimodaux

### 3.1 Avant les modèles génératifs

Crowley et Zisserman ont établi que des classifieurs appris sur des photographies retrouvent des objets dans des peintures [12]. Le Rijksmuseum a publié plus de 350 000 objets en données liées en 2016 [13]. L'équipe d'Iconclass a ensuite diffusé un jeu de test de 87 000 images environ (86 530 utilisées dans [14]), devenu la référence du domaine [15]. À partir de là, Cetinic génère des légendes iconographiques [14], Milani et Fraternali classent dix saints avec un F1 de 70,25 % [16], Cioni et ses coauteurs augmentent les données de légendage par diffusion [17], et la plateforme iART combine recherche par mots et par image [18].

Banar, Daelemans et Kestemont ont posé le problème comme une recherche multimodale de codes, et avertissent que « out-of-domain and zero-shot experiments show poor results » [19]. Santini et ses coauteurs réunissent 531 172 images et 2 526 145 attributions de 90 347 notations distinctes [20] ; leurs évaluateurs ne départagent pas CLIP de TF-IDF (105 préférences contre 104). Springstein et ses coauteurs travaillent à l'échelle de 477 569 images et plus de 20 000 concepts [21], jeu publié en 2026 avec 1 328 417 annotations issues de 19 collections [22].

### 3.2 Depuis 2023

| Étude | Tâche | Résultat | Réserve |
|---|---|---|---|
| Spinaci et al. 2025 [23] | 10 classes de saints | Gemini 2.5 Pro 90,45 %, GPT-4o 88,20 % sur ArtDL ; le meilleur modèle tombe à environ 65 % sur Wikidata | Cohérence entre deux images de la même œuvre : 25 à 33 % pour GPT-4o et Gemini, contre 86 % au mieux pour CLIP ; contamination possible des données d'entraînement, reconnue par les auteurs |
| Thomas 2025 [24] | Description par LLM puis recherche dans Iconclass, gravures religieuses | F1 0,825 à pleine profondeur ; 0,87 et 0,92 après suppression d'un puis de deux niveaux | Les « 87 % et 92 % » du résumé sont donc des scores sur notations *tronquées* |
| Thomas et Hintersteiner 2026 [25] | Même chaîne, Wenzelsbibel | F1 d'environ 0,59 à pleine profondeur ; 0,64 puis 0,73 en tronquant | Transfert difficile d'une tradition à l'autre |
| IconoBench 2026 [26] | 87 002 images, 34 013 codes | Qwen2.5-VL : 66,7 % sur un choix entre quatre réponses | Résumé seul lu |
| Jolivet, Terriel, Vidal-Gorène 2026 [27] | Enluminures médiévales, thésaurus TIMEL, 9 735 images, 2 333 concepts | Précision au premier rang 0,804 et MRR 0,867 (classifieur) ; F1 hiérarchique 0,559 (VLM) | La prépublication donnait 0,696 et 0,806 ; hallucinations jusqu'à 29 % dans une variante |
| Kutt et Baczyński 2026 [28] | Règles de YOLOv8 vers Iconclass | 1 231 notations portent le mot-clé « human being » | Irrégularité des mots-clés, qui rend toute conversion par mots-clés ambiguë |

Deux enseignements valent pour un convertisseur. D'abord, un modèle génératif sans accès à la classification invente des notations : Brandhorst documente ChatGPT 4o attribuant `25F4` au lion, alors que ce code désigne les reptiles, et `41C` aux fortifications, alors que ce code désigne l'alimentation [29]. La syntaxe d'une notation ne dit rien de sa vérité, et seule la consultation de la table permet de vérifier. Ensuite, la troncature hiérarchique est déjà employée comme compromis entre finesse et exactitude [24, 25], mais elle sert à noter les systèmes, non à informer l'utilisateur de la perte.

Le domaine n'est pas limité à Iconclass : le projet O.D.I.L. (Biblissima+) s'appuie sur TIMEL, le thésaurus de l'EHESS, 4 660 nœuds [27]. Aucun alignement TIMEL-Iconclass publié n'a été trouvé.

## 4. Alignement de vocabulaires par modèles de langue

### 4.1 Méthodes

BERTMap [30] a ouvert la voie en 2022. OLaLa [31], LLMs4OM [32], Agent-OM [33] et MILA [34] partagent ensuite un même schéma : une recherche large de candidats, puis un jugement par le modèle. Leurs évaluations portent surtout sur des ontologies biomédicales ou de conférence. He et ses coauteurs mesurent une précision de 0,075 pour GPT-3.5 sur un sous-ensemble volontairement difficile de SNOMED-FMA [35].

### 4.2 Résultats sur des thésaurus en SKOS des humanités

La piste « Digital Humanities » d'OAEI, dont la vérité de référence est manuelle, est le meilleur indicateur disponible.

| Édition | Meilleur F1 moyen | Précision et rappel | F1 moyen de tous les systèmes | Agent-OM (LLM) |
|---|---|---|---|---|
| 2025 [36] | Matcha 0,64 | 0,67 / 0,71 | 0,40 | P 0,88 ; R 0,31 ; F1 0,43 |
| 2026 [37] | LogMapKG 0,61 (Matcha 0,59) | 0,68 / 0,65 | 0,45 | P 0,70 ; R 0,28 ; F1 0,39 |

Le plafond ne monte donc pas entre les deux éditions. Le rapport de 2025 note que « SKOS vocabularies are still not well-supported by many matching systems » et que « languages other than English are not well-supported » ; sur la piste d'archéologie multilingue, le F1 moyen est de 0,17 en français-français et de 0,04 en français-italien [36]. La relation évaluée est la seule équivalence. Les correspondances « plus large » et « plus étroite », les plus fréquentes entre systèmes iconographiques de granularité différente, ne sont pas mesurées. Un article de 2026 présente encore le traitement conjoint de l'équivalence et de la subsomption comme une nouveauté [38].

### 4.3 Fiabilité d'un LLM comme juge

Lushnei et ses coauteurs réservent le modèle aux seules correspondances incertaines d'un aligneur classique [39]. Le meilleur modèle dépasse 0,5 d'indice de Youden en moyenne. Certains modèles atteignent toutefois 0,99 de sensibilité pour 0,32 à 0,41 de spécificité : ils valident presque tout. OAEI-LLM-T classe les erreurs et trouve surtout des correspondances « disputed » et « align-down », c'est-à-dire vers un terme trop étroit, plutôt que des fautes évidentes [40]. Ces erreurs sont précisément celles qu'un relecteur pressé laisse passer.

En contexte patrimonial, Kraus et ses coauteurs traduisent des thésaurus SKOS avant de les aligner [41]. Chen et Wang signalent, sur trente concepts de l'AAT, un risque de « semantic compression and pragmatic overextension » [42]. Pour l'indexation matière, la DNB trouve les classifieurs supervisés meilleurs sur les mesures binaires, et les LLM meilleurs sur la pertinence graduée et les notions rares [43] ; voir aussi Annif [44] et SemEval-2025 [45].

## 5. Correspondances entre systèmes iconographiques

### 5.1 Travaux publiés

Breit [1] aligne les mots-clés (*Subjects*) d'Iconclass sur l'AAT. Son constat fonde la difficulté du problème : les deux ressources « have very different foci which makes matching quite challenging », et « Matching AAT and IC data on concept level would therefore not add much information to the entities ». Sur 100 sujets et 242 candidats, l'accord entre deux annotateurs non experts est de **37 %**. Le système obtient un F1 de 0,57, et une règle qui accepterait tous les candidats fait mieux ou presque autant (0,73 et 0,54 selon la vérité retenue). L'article publie ses correspondances sur GitHub (1 984 liens, CC BY 4.0, vérifié : annexe B, § 7.1), et rappelle que celles de Weda (2017) « were not made publicly available ».

Le cas du Badisches Landesmuseum, décrit par Brandhorst en 2023 [46], explique cette difficulté. Les 500 mots-clés les plus fréquents, sur environ 7 000, sont reliés à Iconclass à la main. « Kaiserstuhl » peut désigner un trône ou un massif du pays de Bade : « without a visual check we cannot decide ». L'auteur conclut que « standardization thus always brings with it some reduction of information about specific details », et doute fortement que ces considérations puissent s'exprimer dans du code.

Deux travaux voisins confirment cette structure de perte. Daquino, Mambelli et Kozlov constatent dans les photothèques d'histoire de l'art que la réconciliation est rarement de un à un et appellent à « model uncertainty explicitly » [47]. Zhang et Yan alignent 44 éléments du patrimoine immatériel chinois : l'AAT donne 2 équivalences exactes, 22 correspondances plus larges et 14 absences [48].

Hors d'Europe, le thésaurus DiGA pour l'art du Gandhara juge Iconclass et l'AAT « limited in their treatment of non-Western iconographies ». Plus de 350 concepts y sont reliés à l'AAT par `skos:closeMatch` après contrôle manuel ; l'alignement à Iconclass est seulement annoncé [49]. Le Chinese Iconography Thesaurus propose 17 419 termes et 12 893 œuvres selon son site [50].

### 5.2 Les concordances manuelles d'Iconclass (2024-2025)

Le rapport 2025 de la Fondation Henri van de Waal [51] indique que des concordances entre Iconclass et d'autres vocabulaires sont établies « handmatig, d.w.z. uitsluitend met 'menselijke intelligentie' » (à la main, uniquement par intelligence humaine), et pourraient servir à entraîner une IA. L'annexe 2 énumère 31 bases. Chaque table se télécharge en texte à l'adresse `https://iconclass.org/view/<id>.dmp`.

Mesure propre :

| Source (identifiant) | Notices | Avec notation | Part | Liens | Notices à plusieurs notations |
|---|---|---|---|---|---|
| AAT (`biblio_aat_300000000`) | 58 552 | 498 | 0,85 % | 524 | 23 |
| Biblissima (`biblissima_2025`) | 620 | 618 | 2,6 % des 23 672 descripteurs | 809 | 107 |
| Chinese Iconography Thesaurus (`BIBLIOCITROOT`) | 14 618 | 528 | 3,6 % | 611 | 72 |
| Princeton Index of Medieval Art (`princetonima_000`) | 24 990 | 2 385 | 9,5 % | 2 515 | 109 |
| Warburg Institute (`WIIC_London`) | 1 776 | 1 636 | 92 % des notices publiées | 1 783 | 109 |
| Wikidata (`wikidata_icon_240310`) | 5 611 | 5 610 | s. o. | 5 627 | 16 |

Les liens ne portent ni type, ni sens, ni degré de confiance, ni auteur. Aucune licence n'est énoncée : la page des conditions d'usage est provisoire. La perte est donc réelle mais invisible :

- **regroupement de plusieurs sources** : les « frets » et les « meanders » de l'AAT vont tous deux vers `48A98111` (ornement, méandre) ; 49 notices de Princeton partagent `11P315311` (abbé) ; 21 descripteurs de Biblissima partagent `47I2133` (agneau) ;
- **éclatement d'une source** : « Aaron » (Biblissima) correspond à la fois à `11I62(AARON)`, `71E1`, `71E11`, `71E12` et `71E13`, c'est-à-dire au personnage et aux scènes ;
- **élargissement** : les monnaies occidentales par dénomination de l'AAT vont vers `46B311` (pièce de monnaie).

Aucune concordance avec Garnier ou Joconde ne figure dans la liste.

### 5.3 Mandragore

La BnF publie Mandragore en SKOS (RDF/XML et Turtle) sous Licence ouverte [52]. Le fichier téléchargé est daté du 10 août 2026. Mesure propre : 20 448 concepts, dont 18 761 avec une définition, 1 406 avec un terme générique, et 162 collections thématiques inspirées de Dewey. 6 731 concepts (32,9 %) portent un lien vers une autorité BnF : 6 712 `exactMatch` et 19 `closeMatch`.

La note éditoriale appelle trois réserves. Ces alignements viennent « pour la plupart » de Biblissima, « sans vérification systématique ». Elle annonce que les liens vers Rameau sont en `closeMatch`, alors que le fichier n'en compte que 19 et donne en `exactMatch` des noms communs comme « armoiries » ou « œillet ». Enfin, les URI ne font pas « l'objet d'un engagement de pérennité ». Le fichier ne contient **aucun lien vers Iconclass** ; Garnier n'y est cité que comme inspiration. Les notices d'enluminures sont aussi téléchargeables : environ 210 000 unités de décor en EAD et en tableur, même licence [53]. Il n'y a donc pas lieu de moissonner le site.

### 5.4 Biblissima, Joconde, Wikidata

**Biblissima.** Le thésaurus unifie Mandragore (état 2018) et Initiale (état 2020) ; il est sous licence Etalab 2.0 [54]. Mesure propre sur l'export de 2023 : 33 970 `skos:exactMatch` et aucune autre relation de correspondance. Ces liens sont produits automatiquement à partir de tous les identifiants externes de la base, y compris vers des articles ou des notices encyclopédiques : ils ne prouvent pas une équivalence de sens. 9 883 descripteurs sont reliés à Wikidata, 6 425 au catalogue de la BnF, 107 liens vont vers le Getty, **aucun vers Iconclass**. L'API publique répond (testée sur « dragon », Q291430), et l'accès SPARQL est restreint.

**Garnier/Joconde.** Le catalogue du ministère annonce « Représentation - Joconde (th285) » et « Sources de la représentation (th286) » en SKOS et CSV sous Licence ouverte Etalab [55]. Le 22 décembre 2026, le portail du ministère a refusé la requête, mais l'API d'Opentheso a fourni le fichier SKOS de th285 après plusieurs erreurs 500. Mesure propre : 32 895 concepts, et **118 correspondances vers Iconclass**, dont 102 `exactMatch`, 8 `broadMatch`, 5 `closeMatch` et 3 `narrowMatch`. C'est la seule table typée vers Iconclass publiée par une institution que cette revue ait trouvée ; elle est petite, et n'est signalée dans aucune publication consultée.

**Wikidata.** Mesure propre : 4 110 éléments portent une notation Iconclass (P1256), avec 4 222 valeurs. Le qualificatif qui préciserait le type de correspondance (P4390) figure sur **20 énoncés sur 4 234**, soit 0,5 %. La propriété P1257 (« depicts Iconclass notation ») est d'un autre ordre, puisqu'elle décrit des œuvres : 245 488 énoncés. Une propriété existe pour les représentations de Joconde (P10237) mais n'est employée par aucun élément ; aucune n'a été trouvée pour Mandragore, Garnier ou le Chinese Iconography Thesaurus.

### 5.5 Ce que donne la composition des tables publiques

Mesure propre, sans aucun appariement par modèle :

| Trajet | Résultat |
|---|---|
| Biblissima vers Iconclass, toutes voies réunies | 1 324 descripteurs (5,6 %) |
| Mandragore vers Iconclass, par autorité BnF puis Wikidata | 425 concepts (2,1 %) |
| Mandragore vers Iconclass, toutes voies réunies (autorité BnF ou libellé français identique, puis Biblissima ou Wikidata) | 1 068 concepts (**5,2 %**), dont 144 avec plusieurs notations |
| Accord entre deux voies distinctes, Biblissima (non garanties indépendantes) | 88 sur 103 (85 %) partagent au moins une notation |
| Accord entre Wikidata P1256 et la concordance Wikidata d'Iconclass | 3 746 sur 3 866 (96,9 %) |

Le résultat est modeste en étendue, et la voie par libellé reste exposée aux homonymes. Les divergences sont instructives. Janvier est tantôt le mois personnifié (`23I11`), tantôt le mois et ses travaux (`23K11`). L'Ascension est tantôt la fête (`11Q764`), tantôt l'événement (`73E42`). Scylla est tantôt le monstre marin (`92I751`), tantôt une héroïne des légendes grecques (`95B(SCYLLA)`), ce qui peut désigner deux personnages différents. L'Annonciation reçoit `73A5`, l'annonce au sens large, ou `73A52`, la scène avec l'ange. La plupart de ces réponses ne sont pas fausses : elles correspondent à des choix d'indexation différents, qu'un convertisseur doit montrer plutôt que trancher en silence.

### 5.6 Formats d'échange

SSSOM [56] fournit un format tabulaire où chaque correspondance porte son prédicat, sa justification, son auteur et sa confiance. Un cadre communautaire pour des spécifications de correspondance FAIR a été proposé en 2026 [57]. Aucune table iconographique publiée en SSSOM n'a été trouvée.

## 6. Gouvernance et évolution d'Iconclass

Un consortium créé en juillet 2024 finance le service par cotisations [58, 59]. Ses responsables écrivent que « in the long run this cannot depend on the commitment of two individuals ». Les recettes de 2025 sont de 8 403,75 € [51] : la ressource pivot du domaine repose sur des moyens très faibles, ce qui plaide pour des copies locales datées. NFDI4Culture a tenu un atelier en juin et juillet 2025 [60], et un projet de septembre 2025 à mars 2026 a ajouté Iconclass aux services terminologiques de NFDI [61].

La classification change : ajouts en 2025 de `52A14` (intelligence artificielle), `31A333` (olfaction) ou `49K111` (trésor), et retrait du mot « tribal » dans l'art africain [51]. Une correspondance doit donc être datée. Van den Heuvel rappelle que la conception d'origine, centrée sur l'art figuratif occidental de l'époque moderne, « still shapes the potential of its application » [62].

## 7. Lacunes et conséquences pour un convertisseur

| Lacune constatée | Preuve | Un outil déterministe y répond-il ? |
|---|---|---|
| Liens sans type ni sens | Tables d'Iconclass ; P4390 à 0,5 % | Oui, s'il exige une relation SKOS et refuse de promouvoir un lien non typé en équivalence |
| Perte non signalée | § 5.2 ; [46] | Oui, c'est l'apport le plus net : regroupement, élargissement, troncature et absence sont calculables |
| Équivalences affirmées à l'excès | Biblissima, Mandragore | En partie : l'outil peut conserver la provenance, non corriger le jugement |
| Syntaxe d'Iconclass (clés, noms entre parenthèses, troncature) mal prise en charge | [24, 28, 29] | Oui |
| Divergences entre sources | § 5.5 | Oui, en montrant toutes les réponses |
| Couverture faible | 0,85 à 9,5 % selon les tables | **Non** : il faut un travail humain, éventuellement aidé par un modèle |
| Désaccord sur la vérité | 37 % [1] | **Non** |
| Contexte visuel nécessaire | « Kaiserstuhl » [46] | **Non** |

La production de correspondances est active, et un convertisseur déterministe n'y ajoutera rien : il ne rendra pas alignés des vocabulaires qui ne le sont pas. Sur Mandragore, il laisserait aujourd'hui près de 95 % des concepts sans notation Iconclass. Sa contribution défendable est plus étroite. Elle consiste à appliquer des tables existantes, à les faire porter par des relations typées et datées, et à rendre un compte exact de la perte. Aucun outil publié qui réunisse ces trois fonctions pour l'iconographie n'a été trouvé, ce qui n'établit pas qu'il n'en existe pas.

Trois conditions en découlent : ne jamais déduire une équivalence d'un lien non typé ; ne pas redistribuer les tables d'Iconclass sans accord écrit, faute de licence ; ne présenter une proposition de modèle de langue que comme candidate à une validation humaine.

## 8. Non vérifié

- Nombre de collections de Mandragore : les annexes A et C en comptent 149 et 162. Le fichier des concepts, retéléchargé, n'en contient aucune ; l'écart n'est pas expliqué.
- Licence des concordances d'Iconclass et du code sur GitHub.
- Registre de concordances coli-conc et fiche BARTOC d'Iconclass : serveurs inaccessibles. Une concordance GND-Iconclass a pu y échapper.
- 211 des 592 identifiants Biblissima de la concordance d'Iconclass sont absents de l'export de 2023, sans cause établie.
- Europeana et ARIADNE : aucun travail évalué sur l'alignement iconographique trouvé, recherche peu approfondie.
- Références marquées *[notice seule]* ou *[lu : résumé]* : leurs résultats sont cités d'après le résumé ou ne le sont pas.
- Synthèse écrite d'OAEI 2026 : non trouvée ; les chiffres viennent de la page de résultats des organisateurs, lue par un outil de conversion de page.

## Bibliographie

1. Breit, A. (2020). « Interlinking Iconclass Data with Concepts of Art & Architecture Thesaurus ». Atelier AI4HI, LREC 2020, 11-15. https://aclanthology.org/2020.ai4hi-1.2.pdf *[lu : texte intégral]*
2. Carboni, N., De Luca, L. (2019). « An Ontological Approach to the Description of Visual and Iconographical Representations ». *Heritage* 2(2), 1191-1210. https://doi.org/10.3390/heritage2020078 *[lu : résumé]*
3. Baroncini, S., Daquino, M., Tomasi, F. (2021). « Modelling Art Interpretation and Meaning. A Data Model for Describing Iconology and Iconography ». https://arxiv.org/abs/2106.12967 *[lu : résumé]*
4. Sartini, B., van Erp, M., Gangemi, A. (2021). « Marriage is a Peach and a Chalice: Modelling Cultural Symbolism on the Semantic Web ». https://doi.org/10.1145/3460210.3493552 ; https://arxiv.org/abs/2111.02123 *[notice seule]*
5. Sartini, B., Baroncini, S., van Erp, M. et al. (2023). « ICON: An Ontology for Comprehensive Artistic Interpretations ». *JOCCH* 16(3). https://doi.org/10.1145/3594724 *[lu : résumé]*
6. Schneider, P. (2026). SICON. https://ceur-ws.org/Vol-4320/paper7.pdf *[lu : résumé et introduction]*
7. Carriero, V. A. et al. (2019). « ArCo: The Italian Cultural Heritage Knowledge Graph ». https://doi.org/10.1007/978-3-030-30796-7_3 *[notice seule]*
8. Linked Art. « Objects: Aboutness », modèle 1.0. https://linked.art/model/object/aboutness/ *[lu : page consultée]*
9. Baroncini, S., Sartini, B., van Erp, M. et al. (2023). « Is dc:subject enough? A landscape on iconography and iconology statements of knowledge graphs in the semantic web ». *Journal of Documentation* 79(7), 115-136. https://doi.org/10.1108/JD-09-2022-0207 *[lu : résumé]*
10. Sartini, B. (2024). « IICONGRAPH: Improved Iconographic and Iconological Statements in Knowledge Graphs ». https://doi.org/10.1007/978-3-031-60635-9_4 ; https://arxiv.org/abs/2402.00048 *[lu : partiel, majeure partie du texte]*
11. Adamou, A., Picca, D. (2024). « Assessing the Expressivity of Iconclass to Embody Emotional Features in Classical Iconography ». https://ceur-ws.org/Vol-3809/paper4.pdf *[lu : résumé]*
12. Crowley, E. J., Zisserman, A. (2014). « The State of the Art: Object Retrieval in Paintings using Discriminative Regions ». https://doi.org/10.5244/c.28.38 ; « In Search of Art » (2015), https://doi.org/10.1007/978-3-319-16178-5_4 *[notice seule]*
13. Dijkshoorn, C. et al. « The Rijksmuseum collection as Linked Data ». *Semantic Web* 9(2), 221-230. https://doi.org/10.3233/sw-170257 *[lu : résumé]*
14. Cetinic, E. (2021). « Iconographic Image Captioning for Artworks ». https://doi.org/10.1007/978-3-030-68796-0_36 ; https://arxiv.org/abs/2102.03942 *[lu : résumé]*
15. Posthumus, E. et al. (2022). « Art Historian's Bicycle Becomes an E-Bike ». https://doi.org/10.5281/zenodo.7225425 *[lu : résumé]*
16. Milani, F., Fraternali, P. (2021). « A Dataset and a Convolutional Model for Iconography Classification in Paintings » (ArtDL). *JOCCH* 14(4). https://doi.org/10.1145/3458885 ; https://arxiv.org/abs/2010.11697 *[lu : résumé]*
17. Cioni, D., Berlincioni, L., Becattini, F., Del Bimbo, A. (2023). « Diffusion Based Augmentation for Captioning and Retrieval in Cultural Heritage ». https://doi.org/10.1109/iccvw60793.2023.00186 ; https://arxiv.org/abs/2308.07151 *[notice seule]*
18. Springstein, M. et al. (2021). « iART: A Search Engine for Art-Historical Images to Support Research in the Humanities ». https://doi.org/10.1145/3474085.3478564 *[lu : résumé]*
19. Banar, N., Daelemans, W., Kestemont, M. (2023). « Transfer Learning for the Visual Arts: The Multi-modal Retrieval of Iconclass Codes ». https://doi.org/10.1145/3575865 *[lu : résumé]*
20. Santini, C. et al. (2023). « Multimodal Search on Iconclass Using Vision-Language Pre-Trained Models ». JCDL, 285-287. https://doi.org/10.1109/JCDL57899.2023.00061 ; https://arxiv.org/abs/2306.16529 *[lu : texte intégral]*
21. Springstein, M. et al. (2024). « Visual Narratives: Large-scale Hierarchical Classification of Art-historical Images ». WACV, 7195-7205. https://doi.org/10.1109/WACV57701.2024.00705 *[lu : résumé]*
22. ICARUS, jeu de données (2026). https://doi.org/10.5281/zenodo.18980669 *[lu : description]*
23. Spinaci, G., Klic, L., Colavizza, G. (2025). « Benchmarking Vision-Language and Multimodal Large Language Models in Zero-shot and Few-shot Scenarios: A study on Christian Iconography ». https://arxiv.org/abs/2509.18839 *[lu : partiel, résumé, résultats, discussion]*. Le meilleur score sur Wikidata est de 64,86 % dans le résumé et de 66,29 % dans le corps.
24. Thomas, D. B. (2025). « Automating Iconclass: LLMs and RAG for Large-Scale Classification of Religious Woodcuts ». https://arxiv.org/abs/2510.19986 *[lu : partiel, résumé, introduction, tableaux]*
25. Thomas, D. B., Hintersteiner, J. (2026). « Transferring AI-Based Iconclass Classification Across Image Traditions: A RAG Pipeline for the Wenzelsbibel ». *Histories* 6(1), 17. https://doi.org/10.3390/histories6010017 *[lu : partiel, résumé et tableaux]*
26. Borodulin, A. S. et al. (2026). « IconoBench: Can VLMs Understand Cultural Symbols and Iconography? ». https://doi.org/10.1145/3840472.3841745 *[lu : résumé]*
27. Jolivet, V., Terriel, L., Vidal-Gorène, C. (2026). « Automatic Iconographic Annotation of Medieval Illuminations ». https://doi.org/10.63744/xsfiqfez3k3h *[lu : résumé]* ; prépublication https://arxiv.org/abs/2610.38462 *[lu : partiel, première moitié]*
28. Kutt, K., Baczyński, M. (2026). « Iconographic Classification and Content-Based Recommendation for Digitized Artworks ». https://arxiv.org/abs/2602.19698 *[lu : partiel, résumé et évaluation]*
29. Brandhorst, H. (2025). « The elephant in the room ». https://iconclass.org/z/read/2025_elephant_in_the_room.pdf *[lu : partiel, majeure partie]*
30. He, Y. et al. (2022). « BERTMap: A BERT-Based Ontology Alignment System ». AAAI 36(5), 5684-5691. https://doi.org/10.1609/aaai.v36i5.20510 *[notice seule]*
31. Hertling, S., Paulheim, H. (2023). « OLaLa: Ontology Matching with Large Language Models ». K-CAP, 131-139. https://doi.org/10.1145/3587259.3627571 ; https://arxiv.org/abs/2311.03837 *[lu : résumé]*
32. LLMs4OM (2024). https://doi.org/10.1007/978-3-031-78952-6_3 ; https://arxiv.org/abs/2404.10317 *[lu : résumé]*
33. Qiang, Z., Wang, W., Taylor, K. (2024). « Agent-OM: Leveraging LLM Agents for Ontology Matching ». *PVLDB* 18(3), 516-529. https://doi.org/10.14778/3712221.3712222 ; https://arxiv.org/abs/2312.00326 *[lu : résumé]*
34. Taboada, M. et al. (2025). « Ontology matching with Large Language Models and prioritized depth-first search » (MILA). *Information Fusion* 123, 103254. https://doi.org/10.1016/j.inffus.2025.103254 ; https://arxiv.org/abs/2501.11441 *[lu : résumé]*
35. He, Y. et al. (2023). https://arxiv.org/abs/2309.07172 *[lu : texte intégral]*
36. « Results of the Ontology Alignment Evaluation Initiative 2025 ». https://ceur-ws.org/Vol-4144/om2025-oaei-paper0.pdf *[lu : partiel, pistes DH et archéologie]*
37. OAEI 2026, piste Digital Humanities, résultats des organisateurs. https://github.com/FelixFrizzy/DH-benchmark/blob/main/results/OAEI2026/results.md *[lu : tableaux]*
38. AgentMap (2026). https://arxiv.org/abs/2607.27130 *[lu : résumé]*
39. Lushnei, S. et al. (2026). « Large Language Models as Oracles for Ontology Alignment ». EACL, 2435-2449. https://doi.org/10.18653/v1/2026.eacl-long.110 *[lu : partiel]*
40. OAEI-LLM-T (2025). https://arxiv.org/abs/2503.21813 *[lu : partiel]*
41. Kraus et al. (2025). « Mind the Language Gap in Digital Humanities: LLM-Aided Translation of SKOS Thesauri ». https://doi.org/10.63744/a98mev2x4ugw ; https://arxiv.org/abs/2507.19537 *[lu : résumé]*
42. Chen, S., Wang, J.-S. (2026). « SimRAG as Traceable Governance for Multilingual Thesaurus Localization: Evidence From AAT ». *Knowledge Organization* 53(5), 52642. https://doi.org/10.31083/KO52642 *[lu : résumé]*
43. Kähler et al. (2026). https://arxiv.org/abs/2607.14882 *[lu : résumé]*
44. Suominen, O., Lehtinen, M., Inkinen, J. 2022. Annif and Finto AI: Developing and Implementing Automated Subject Indexing. *JLIS.it* 13(1), 265-282. https://doi.org/10.4403/jlis.it-12740 *[notice seule]*
45. SemEval-2025, tâche 5. https://arxiv.org/abs/2504.07199 *[lu : résumé]*
46. Brandhorst, H. (17 décembre 2023). Étude de cas, Badisches Landesmuseum. https://iconclass.org/z/read/2023_datalab.pdf *[lu : texte intégral]*
47. Daquino, M., Mambelli, F., Kozlov, A. (2026). « Many-to-many. Usability challenges of entity reconciliation in art history and photographic studies ». *Journal of Documentation* 82(2), 362-380. https://doi.org/10.1108/jd-09-2025-0284 *[lu : résumé]*
48. Zhang, J., Yan, X. (2026). « Multilingual Crosswalks for Chinese Intangible Cultural Heritage ». *Knowledge Organization* 53(4), 52928. https://doi.org/10.31083/KO52928 *[lu : partiel, résumé et résultats]*
49. Autiero, S., Elwert, F., Moscatelli, C., Pons, J. (2023). « The Seven Steps: Building the DiGA Thesaurus ». *JOHD* 9, 11. https://doi.org/10.5334/johd.111 *[lu : résumé et passages sur les alignements]*
50. Chinese Iconography Thesaurus, V&A et Brill. https://chineseiconography.org/ *[lu : page d'accueil]*
51. Henri van de Waal Foundation (2026). *Jaarverslag 2025*. https://henrivandewaalfoundation.org/HvdW%20Jaarverslag%202025.pdf *[lu : texte intégral, en néerlandais]*
52. BnF. « Thésaurus iconographique de Mandragore ». https://api.bnf.fr/fr/thesaurus-mandragore ; fichier Turtle https://transfert.bnf.fr/link/0abe820e-6acd-4266-9086-76624c920fe7 *[lu : page et données]*
53. BnF. « Dumps Mandragore ». https://api.bnf.fr/fr/dumps-mandragore *[lu : page ; données non téléchargées]*
54. Biblissima (2023). Thésaurus iconographique. https://doi.org/10.5281/zenodo.7988061 *[lu : notice, README et données]*
55. Ministère de la Culture. « Vocabulaires du ministère de la Culture ». https://www.data.gouv.fr/datasets/vocabulaires-du-ministere-de-la-culture-1 *[lu : catalogue ; données non obtenues]*
56. Matentzoglu, N. et al. (2022). SSSOM. *Database*. https://doi.org/10.1093/database/baac035 *[notice seule]*
57. Kesäniemi et al. (2026). « A community framework for documenting, sharing, and reusing FAIR mapping specifications ». https://arxiv.org/abs/2612.01680 *[notice seule]*
58. Iconclass. « Consortium ». https://iconclass.org/help/consortium *[lu : page]*
59. Rubach, B. (12 mai 2025). « TIB ist Mitglied im ICONCLASS-Konsortium ». https://doi.org/10.65527/2vdct-kh837 *[lu : texte intégral]*
60. NFDI4Culture. Atelier Iconclass, 30 juin et 1er juillet 2025. https://nfdi4culture.de/events/details/save-the-date-two-part-iconclass-workshop.html *[lu : page]*
61. TS4NFDI. Projet ICONCLASS, 3 septembre 2025 - 31 mars 2026. https://terminology.services.base4nfdi.de/incubators *[lu : page]*
62. Van den Heuvel, C. (2025). « Globus Iconographicus: Designing a Tool for Mapping Knowledge of the Arts ». *Knowledge Organization* 52(1), 39355. https://doi.org/10.31083/KO39355 *[lu : partiel]*
