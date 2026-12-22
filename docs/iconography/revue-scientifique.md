# L'interopérabilité des systèmes iconographiques : revue

État au 22 décembre 2026. Les renvois [A 12], [B 5], [C 46] désignent la référence numérotée dans la bibliographie de l'annexe [A](./annexe-a-systemes.md) (les systèmes, 66 références), [B](./annexe-b-alignements.md) (l'alignement, 71) ou [C](./annexe-c-travaux-recents.md) (2015-2026, 62). Chaque référence y porte son état de lecture : texte intégral, partiel, résumé, ou notice seule. « Mesure propre » signale un chiffre compté pour cette revue sur les fichiers publiés.

La recherche a été menée par trois explorations documentaires automatisées, puis relue et recoupée. Les DOI cités ont été contrôlés auprès de Crossref, DataCite et doi.org ; deux DOI déclarés par une revue n'y existent pas et ont été remplacés par l'adresse de l'article. Ce n'est pas une revue systématique au sens d'un protocole enregistré : les bases payantes n'ont pas été interrogées, et plusieurs serveurs ont refusé l'accès (chaque annexe en donne la liste).

## 1. Le problème n'est pas d'abord technique

Une image montre des choses, représente des sujets et porte des significations. Panofsky en a tiré trois niveaux [A 1, A 2], Shatford la distinction, devenue norme de catalogage, entre ce dont l'image est l'image (*of*) et ce dont elle traite (*about*) [A 3, A 43]. Deux descripteurs peuvent donc porter le même mot et ne rien dire de commun : le lion animal, le lion de saint Jérôme et le lion de Marc sont trois objets documentaires.

Les systèmes existants se rangent en trois familles, selon ce qu'est leur unité :

- **la classification à notation**, où le code est le concept et se compose : Iconclass, dont `25F23(LION)(+12)` est un lion héraldique [A 12] ;
- **le descripteur combiné à l'indexation**, où le sens naît de la chaîne ou de la liste : Garnier et Joconde (`scène (labour : bœuf, charrue)`) [A 27, A 28], Mandragore, l'AAT, le TGM ;
- **l'index de sujets nommés**, où la scène entière est une entrée : Initiale, Princeton, Warburg, le LIMC, l'autorité iconographique du Getty.

La filiation ne protège pas de l'écart. Joconde, Mandragore et Initiale descendent tous trois de Garnier : le premier est un arbre à syntaxe, le deuxième une liste presque plate (1 406 relations génériques pour 20 448 concepts), le troisième un graphe de scènes où 6 050 concepts ont plusieurs parents (mesure propre).

Aucun n'est neutre. Environ 40 % de la base d'Iconclass relève du christianisme et de la Bible, et l'hindouisme, le bouddhisme et le jaïnisme y partagent une sous-classe (mesure propre, annexe A § 2.2). Le Chinese Iconography Thesaurus [A 52, A 53], DiGA pour le Gandhara [A 54] et le thésaurus de Dunhuang [A 55, A 60] sont nés de cette insuffisance ; 11,2 % seulement des entrées examinées de Dunhuang ont un équivalent dans l'AAT. Prendre Iconclass comme passage obligé reconduirait ce déséquilibre.

Enfin l'indexation humaine est elle-même peu stable : 10,8 à 48,0 % de cohérence entre indexeurs d'images à la National Library of Wales [A 9]. Tout alignement hérite de ce flou.

## 2. Les fondations, jusqu'en 2010

### 2.1 Les concordances faites à la main

MACS relie LCSH, RAMEAU et SWD par des liens entre vedettes, sans pivot, chaque bibliothèque gardant la main sur les siens [B 17, B 18]. HILT et Renardus prennent au contraire la Dewey pour pivot, et en mesurent le prix : sur 200 correspondances, 13 % d'équivalences exactes et 56,5 % de relations vers plus spécifique [B 19]. CrissCross gradue ses liens en quatre degrés de déterminité [B 22].

KoMoHe est l'entreprise la plus vaste, 64 concordances et 513 000 relations, et la plus instructive [B 23]. Elle consigne **12 % de relations nulles**, c'est-à-dire de constats qu'il n'y a pas d'équivalent. Elle montre surtout où l'alignement paie : +135,6 % de rappel entre disciplines éloignées, +11,1 % entre voisines. Relier Mandragore à Initiale rapportera moins que relier l'une ou l'autre à Iconclass.

### 2.2 STITCH, de La Haye à la BnF

STITCH, mené dans le programme néerlandais CATCH, est le premier projet d'alignement automatique de vocabulaires iconographiques que nous ayons rencontré. Une confusion circule à son sujet : les chiffres de précision souvent cités, 46 % pour S-Match et 16 % pour Falcon, viennent de l'alignement d'Iconclass avec **ARIA**, le petit vocabulaire du Rijksmuseum [B 1], non avec Mandragore. L'expérience menée ensuite avec la BnF reposait sur une comparaison d'étiquettes ; ses pages disaient elles-mêmes que les liens « have not been validated » [B 4], et nous n'avons trouvé aucune évaluation chiffrée publiée. Le démonstrateur est éteint, et la BnF tient les fichiers à disposition sur demande [B 6].

Ce qui en reste tient en trois idées. L'alignement sert à **regarder une collection à travers le vocabulaire d'une autre**, plus qu'à produire une table. Certaines correspondances sont composées : `11U4` Déisis vaut chez Mandragore *s. Marie + s. Jean-Baptiste + Christ + jugement dernier*. Et une correspondance doit porter ses propres propriétés, producteur, confiance, évaluation, ce que le service de CATCH demandait déjà [B 7].

Sur les thésaurus de la Bibliothèque royale, l'équipe établit que la valeur d'un alignement dépend de son usage : le même résultat de Falcon obtient 97 % de précision jugé comme fusion de thésaurus et 53 % jugé comme réindexation [B 5, B 12]. Les correspondances d'ensemble à ensemble, elles, ne se laissent pas générer (6,6 % de précision) [B 9].

### 2.3 Musées et campagnes d'évaluation

MultimediaN défend un alignement minimal et lexical [B 30]. Tordai le mesure : la base lexicale seule atteint 0,93 de précision pour 0,55 de rappel, et un jugement humain coûte une vingtaine de secondes [B 32]. Hollink montre qu'il vaut mieux corriger les correspondances **les plus employées** que des correspondances prises au hasard [B 34]. Les campagnes OAEI de 2007 à 2014 confirment qu'une base lexicale triviale tient tête aux systèmes [B 14] et que les relations hiérarchiques échappent aux machines [B 45].

## 3. Les normes : ce que chacune sait dire

SKOS donne cinq relations entre concepts [B 52]. Il ne sait dire ni l'absence, ni la composition, ni qui a établi le lien. ISO 25964-2 ajoute l'équivalence composée et distingue l'intersection (*Women executives* = *Women + Executives*) du cumul (*Inland waterways* = *Rivers | Canals*) [B 50, B 51] ; les confondre inverse un ET et un OU. SSSOM fait de chaque correspondance une ligne avec prédicat, justification obligatoire, auteur et date [B 55]. JSKOS réunit composition et justification et équipe coli-conc [B 56, B 58].

`exactMatch` est transitif, et c'est un piège. Le jugement humain ne valide que 51 % des `owl:sameAs` d'un échantillon du web de données [B 67], et la fermeture de 558 millions de liens range Einstein avec des pays dans une classe de 177 794 termes [B 68]. Une chaîne de deux correspondances est une proposition, non une équivalence.

## 4. Depuis 2015

### 4.1 Les ontologies décrivent l'interprétation, pas l'alignement

VIR [C 2], ICON [C 5] et leurs suites modélisent les niveaux de sens, l'auteur et la confiance d'une interprétation. Linked Art sépare ce qui est représenté (`represents`), le type d'une chose représentée et le thème (`about`) [C 8]. IICONGRAPH reconstruit 150 000 peintures sur ces bases, mais écarte explicitement les renvois aux taxonomies extérieures [C 10]. L'interopérabilité des vocabulaires est donc un manque déclaré de ces travaux.

### 4.2 Les machines attribuent des codes, avec deux réserves

Attribuer une notation à une image est devenu un domaine à part : 87 000 images de test [C 15], puis 477 569 images et plus de 20 000 concepts [C 21]. Les modèles multimodaux obtiennent de bons scores sur des corpus fermés, 90 % sur dix saints [C 23], F1 de 0,825 sur des gravures religieuses [C 24], et chutent dès que la tradition change, 0,59 sur la Wenzelsbibel [C 25]. Un modèle sans accès à la table invente : `25F4` donné pour le lion désigne les reptiles [C 29]. Ces travaux classent des images ; ils ne relient pas des vocabulaires.

### 4.3 Les modèles de langue n'ont pas changé l'alignement des thésaurus

Sur la piste « Digital Humanities » d'OAEI, le meilleur F1 moyen est de 0,64 en 2025 et de 0,61 en 2026 ; l'agent fondé sur un LLM atteint 0,70 à 0,88 de précision pour environ 0,30 de rappel [C 36, C 37]. Seule l'équivalence y est notée, alors que les relations hiérarchiques sont fréquentes entre systèmes iconographiques. Employés comme juges, certains modèles valident presque tout [C 39], et leurs erreurs types, un terme trop étroit [C 40], sont celles qu'un relecteur pressé laisse passer.

### 4.4 Iconclass et l'AAT, le précédent le plus direct

Breit aligne en 2020 les mots-clés d'Iconclass sur l'AAT [B 39]. Deux annotateurs ne s'accordent que sur 37 % des candidats, et le système dépasse de trois points à peine la règle « tout accepter » sur la vérité la plus stricte. C'est aujourd'hui le seul alignement automatique d'Iconclass évalué et publié que nous ayons trouvé.

### 4.5 Des tables publiques existent, et elles se taisent sur l'essentiel

La fondation qui maintient Iconclass établit depuis 2024 des concordances à la main, téléchargeables [C 51]. Mesure propre :

| Table | Concepts reliés à Iconclass | Part du vocabulaire | Relation déclarée |
|---|---|---|---|
| AAT | 498 | 0,85 % | aucune |
| Biblissima | 618 | 2,6 % | aucune |
| Chinese Iconography Thesaurus | 528 | 3,6 % | aucune |
| Index of Medieval Art (Princeton) | 2 385 | 9,5 % | aucune |
| Warburg | 1 636 | 92 % des 1 776 notices publiées, sur 53 855 catégories | aucune |
| Wikidata (P1256) | 4 110 | s. o. | 20 énoncés sur 4 234 |
| **Joconde (th285, ministère de la Culture)** | **118** | 0,36 % | **toutes** : 102 exactes, 8 larges, 5 proches, 3 étroites |

La table de Joconde n'est signalée dans aucune publication consultée. Les tables de la fondation n'énoncent ni licence ni relation, et la perte y est invisible : 49 notices de Princeton aboutissent au même « abbé », et « Aaron » chez Biblissima désigne à la fois le personnage et quatre scènes.

Un prédicat publié n'est pas une garantie non plus. La BnF annonce pour Mandragore des liens `closeMatch` non vérifiés ; le fichier contient 6 712 `exactMatch`, dont *armoiries* [C 52]. Biblissima publie 33 970 `exactMatch` engendrés automatiquement à partir de tous ses identifiants externes [C 54].

Mandragore n'a toujours aucun lien publié vers Iconclass, près de vingt ans après l'expérience de STITCH. En composant toutes les tables publiques, on atteint 5,2 % de ses concepts (mesure propre). Wikidata transporte les objets, non les scènes : sur les couples Iconclass–AAT qu'il permet, 1 126 relèvent de la division 4, douze des divisions 7 à 9.

### 4.6 Le socle est fragile

Iconclass vit de 8 403,75 € de recettes en 2025 [C 51]. Les interfaces de l'autorité iconographique du Getty fermeront en juin 2027 [A 41]. Emblematica Online est hors ligne [A 48], le démonstrateur de STITCH et le dépôt de CATCH ont disparu. Les vocabulaires et les tables se copient et se datent ; on ne construit pas sur leurs services.

## 5. Ce qui est acquis

1. **Proposer, ne pas convertir en silence.** Les méthodes automatiques se tiennent entre 0,6 et 0,8 de F1 selon les campagnes, et l'accord entre humains est lui-même limité.
2. **Le type de la relation est l'information principale.** Sans lui, on ne sait pas si l'image montre encore ce que dit le concept d'arrivée.
3. **L'absence d'équivalent est un résultat** et s'enregistre.
4. **La composition est nécessaire** entre une notation et des descripteurs, et ne se génère pas.
5. **On travaille par fréquence** : à vingt secondes par jugement, mille correspondances prennent cinq à six heures.
6. **Le filtre au meilleur rendement est le type** de chose nommée, personne, scène, objet, notion (annexe B § 7.3).
7. **Une chaîne de tables dérive** : elle propose, avec son chemin.

## 6. Ce que personne ne fait

Trois fonctions existent séparément et nous ne les avons trouvées réunies nulle part pour l'iconographie : appliquer une table typée aux descriptions de notices réelles, distinguer dans le résultat ce qu'une personne a décidé de ce qu'une machine propose, et rendre compte de la perte sujet par sujet. Cocoda et Amalgame éditent des tables, OpenRefine réconcilie des chaînes, Linked Art publie. Notre recherche n'établit pas qu'un tel outil n'existe pas ; elle ne l'a pas rencontré.

C'est la place étudiée dans l'[étude d'architecture](./etude-architecture.md).
