# Lot de contrôle V13 : résultats à l'aveugle

Date : 2026-12-31. Code mesuré : `main` à ee94f73 (ADR 0147–0159, les
corrections W1–W15 de la revue finale du 2026-12-30), sans modification
locale du code ; seuls les outils de tirage et d'oracle (`dev/`) ont
changé depuis. Lot : `docs/eval/controle-v13-manifeste.json`, figé le
2026-12-31 à 00:19:26 UTC.

Ce document consigne ce que la campagne et la batterie d'oracles ont
mesuré sur ce lot, avant que la moindre notice en soit lue. Il est écrit
tel quel et n'est pas révisé ensuite. Si le lot est ensuite consulté pour
corriger le code, il devient une donnée de développement (arbitrage du
2026-12-26, point 6). La mesure ci-dessous reste celle du code à ee94f73.

## Le lot

Onze sources, 300 tirages chacune (graines 20300101 à 20300111) :
LoC MARC21, DNB MARC21, BnF INTERMARC, HAL DC, Städel LIDO,
museum-digital LIDO, YCBA LIDO, et, nouvelles par rapport au lot V12,
BnF UNIMARC, DNB MODS (un MODS d'un autre producteur que la LoC), DNB
Dublin Core (un second producteur de DC) et IIIF Presentation 3 de la
Wellcome Collection.

Les tirages SRU (LoC, DNB MARC21 et MODS, BnF INTERMARC et UNIMARC)
pondèrent l'année par son compte puis tirent une position au hasard ; les
comptes par année sont ceux relevés pour le lot V12 (ils ne dépendent pas
du schéma de la notice ; l'UNIMARC reprend ceux de l'INTERMARC, le MODS
ceux du MARC21 de la DNB). Les listes d'identifiants complètes du Städel
et de YCBA sont celles du lot V12. La DNB DC est tirée par un jour au
hasard de 2005 à 2025 (OAI-PMH, ensemble `dnb`), puis une notice au hasard
de la première page de ce jour : les jours ne sont pas pondérés par leur
nombre de notices, et une notice hors de la première page d'un jour n'est
jamais tirée. Le IIIF de la Wellcome est tiré par une année pondérée par
son compte (360 444 œuvres datées sur 363 722), puis une position au
hasard : une œuvre sans date n'est jamais tirée ; seuls les manifestes
Presentation 3 de type `Manifest` sont gardés.

Pendant les tirages parallèles, la BnF a limité le débit (réponses 403 et
429 : 38 tirages INTERMARC et 57 UNIMARC sautés). Un tirage sauté est
remplacé par un nouveau tirage au hasard ; l'UNIMARC a été retiré seul,
après l'INTERMARC. Ces refus ne dépendent pas de la notice, mais le lot
n'en est pas moins le résultat d'un tirage où certains tirages ont été
refaits.

Recoupement avec toutes les données de développement (corpus, oracles,
lots V9 à V12 et leurs vérifications, `test/fixtures` : 70 053
identifiants) : 36 pages écartées (`docs/eval/controle-v13-exclusions.json`),
1 BnF INTERMARC, 1 BnF UNIMARC, 2 DNB MODS, 1 LoC, 27 Städel, 4 YCBA. Un
premier recoupement en avait écarté 139 de la DNB MODS : il prenait
l'identifiant de la collection (`relatedItem`) d'une notice MODS pour le
sien. L'outil a été corrigé (les `relatedItem` sont retirés avant
l'extraction des identifiants), les pages remises, le recoupement refait ;
il n'a changé que la DNB MODS. Le recoupement rapproche le numéro de
notice d'une même notice d'une représentation à l'autre (MARC 001, MODS
`recordIdentifier`, identifiant OAI de la DNB).

Une page UNIMARC (page-0191) contient, à la place de la notice, un
diagnostic de la BnF (« erreur de traitement », `info:srw/diagnostic/1/131`) :
l'outil de tirage la gardait ; il l'écarte désormais. Le lot compte donc
3 264 pages et 3 263 notices.

Conversions des institutions moissonnées avant toute lecture
(`target/control-v13-oracle`) : BnF 597 identifiants (les deux lots BnF,
31 reprises), DNB 898 (MARC21, MODS et DC), HAL 300, LoC 298, museum-digital
300, Städel 273, YCBA 296, toutes avec un code de sortie 0. Pour la DNB, la
conversion de contrôle est celle de la notice tirée, lue par son numéro
dans le lot : la recherche SRU par numéro rendait aussi une notice qui
porte ce numéro comme ancien numéro (cause des 301 notices pour 300 du lot
V12).

## Campagne (`dev/campaign/final.sh target/control-v13 target/campaign/v13c 300`)

Statut final : `campaign done`, code de sortie 0, aucune étape en échec.

| Source | Notices | Sorties fidèles | Refusées (vides) | Signalées |
|---|---|---|---|---|
| BnF INTERMARC | 299 | 3 488 | 399 | 0 |
| BnF UNIMARC | 298 | 3 575 | 298 | 1 |
| DNB DC | 300 | 3 300 | 600 | 0 |
| DNB MARC21 | 300 | 3 600 | 300 | 0 |
| DNB MODS | 298 | 3 277 | 596 | 1 |
| HAL DC | 300 | 3 300 | 600 | 0 |
| IIIF Wellcome | 300 | 3 595 | 305 | 0 |
| LoC MARC21 | 299 | 3 588 | 299 | 0 |
| museum-digital LIDO | 300 | 3 163 | 137 | 0 |
| Städel LIDO | 273 | 3 003 | 0 | 0 |
| YCBA LIDO | 296 | 3 248 | 8 | 0 |
| **Total** | **3 263** | **37 137** | **3 542** | **2** |

Aucune erreur d'invariant ni d'export. Une erreur d'import : la page
UNIMARC du diagnostic de la BnF, que Palomar refuse (« no record »).

Les sorties signalées, telles que la campagne les décrit :

- BnF UNIMARC cb43638217r, vers MARC21 : le rôle créateur de « Parti
  communiste français. Fédération » n'est ni écrit ni déclaré perdu.
- DNB MODS r911237615, vers Dublin Core : le rôle de la date « 1991 »
  n'est ni écrit ni déclaré perdu.

Mutations : 20 995 altérations détectées, 17 manquées, 35 238 non
applicables.

| Source | Cible | Mutation | Manquées |
|---|---|---|---|
| BnF UNIMARC | DC | `contributor-to-creator` | 14 |
| BnF INTERMARC | DC | `contributor-to-creator` | 1 (cb41094061n) |
| LoC | DC | `contributor-to-creator` | 1 (22559659) |
| DNB MODS | MODS | `creator-role-dropped` | 1 (r1425069703) |

Le `contributor-to-creator` du DC est un résidu déclaré (le DC écrit
créateur par la zone, ADR 0119) ; le `creator-role-dropped` du MODS n'avait
pas été manqué sur le lot V12.

Schéma Linked Art : 5 documents BnF INTERMARC sur 299 refusés, pour
`/part_of/*/type`, résidu déclaré (ADR 0133) ; 1 document DNB MODS sur
298 (r455359288) refusé, pour `/used_for/*/carried_out_by/*` (`required`
et `const` de `type`), qui n'avait pas été vu sur le lot V12. Les
300 documents IIIF sont des `DigitalObject`, que le validateur n'a pas de
schéma pour vérifier. Toutes les autres sources sont valides à 100 %.

## Batterie d'oracles (`dev/oracle/battery.sh control target/campaign/v13c-oracle`)

Statut : code de sortie 0, aucune comparaison en échec. La batterie a été
relancée à l'identique (`target/campaign/v13c-oracle-detail`) après
l'ajout à `compare.py` de la liste des notices en erreur à proprement
parler (`error-keys`) : tous les comptes, toutes les clés et tous les
exemples sont identiques à ceux de la première exécution.

Depuis la revue finale du 2026-12-30 (C1), une valeur de Palomar qui est
une partie stricte de celle de l'institution, ou qui la contient et plus,
n'est plus expliquée : la notice est « à examiner » et la borne n'est pas
donnée. Les chiffres ci-dessous ne sont donc pas comparables à ceux du lot
V12, où ces valeurs n'étaient pas comptées. Une notice « en désaccord » a
au moins une valeur en erreur ou à examiner ; une notice « en erreur » a au
moins une valeur que l'oracle contredit (Palomar seul, rôle autre, champ
autre).

| Source | Notices comparées | En désaccord | dont en erreur | Borne à 95 % |
|---|---|---|---|---|
| DNB MARC21 (MODS, RDF et DC de la DNB) | 300 | 295 | 1 | aucune |
| DNB MODS (MARC21 de la DNB) | 298 | 3 | 0 | aucune |
| DNB DC (MARC21 de la DNB) | 300 | 101 | 4 | aucune |
| LoC | 298 | 114 | 8 | aucune |
| BnF INTERMARC (DC de la BnF) | 497 | 47 | 3 | aucune |
| BnF UNIMARC (DC de la BnF) | 545 | 44 | 2 | aucune |
| HAL | 300 | 2 | 0 | aucune |
| museum-digital | 300 | 1 | 0 | aucune |
| Städel | 273 | 3 | 0 | aucune |
| YCBA | 296 | 0 | 0 | 1,007 % |
| IIIF Wellcome | 300 | 0 | 0 | 0,994 % |

Les vues BnF sont moissonnées pour les deux lots BnF ensemble (597
identifiants) : chaque comparaison BnF porte sur les notices des deux lots
que la BnF sert dans ce format, soit environ 500 et 550, et une notice d'un
lot peut figurer dans les deux comparaisons. La borne, exacte à 95 % sans
erreur (1 − 0,05^(1/n)), n'est donnée que pour une source sans notice en
désaccord.

Par comparaison :

| Comparaison | Notices | En erreur | À examiner seulement | Issues des notices en désaccord |
|---|---|---|---|---|
| `dnb-rdf` | 294 | 0 | 293 | sub-part 293, super-part 2 |
| `dnb-dc` (lecture et sortie) | 300 | 0 | 66 | sub-part 65, super-part 1 |
| `dnb-mods` (lecture et sortie) | 300 | 1 | 6 | palomar-only 1, sub-part 6 |
| `dnb-marc-of-mods` (lecture et sortie) | 298 | 0 | 3 | sub-part 3 |
| `dnb-marc-of-dc` | 300 | 4 | 97 | role 4, sub-part 97 |
| `loc-mods-of-marc` (lecture et sortie) | 298 | 7 | 14 | palomar-only 7, sub-part 17 |
| `loc-marc-of-mods` | 298 | 1 | 98 | palomar-only 1, sub-part 98 |
| `bnf-dc-intermarc` (lecture et sortie) | 497 | 3 | 44 | palomar-only 1, role 2, sub-part 44 |
| `bnf-dc-unimarc` (lecture et sortie) | 545 | 2 | 42 | role 2, sub-part 38, sub-part-of-source 5 |
| `hal` | 300 | 0 | 2 | sub-part 2 |
| `md` | 300 | 0 | 1 | sub-part 1 |
| `staedel-dc` | 273 | 0 | 3 | sub-part 3 |
| `ycba-dc` | 296 | 0 | 0 | — |
| `iiif` | 300 | 0 | 0 | — |

Les notices en erreur, telles que la batterie les décrit :

- BnF 39266668 et 48566081 : Palomar écrit « Observatoire inter
  partenarial de l'enfance en danger » et « Blay-Foldex » créateurs, la
  conversion Dublin Core de la BnF éditeurs (INTERMARC et UNIMARC ; en
  UNIMARC, Blay-Foldex aussi contributeur).
- BnF 47394722 (INTERMARC) : Palomar écrit le titre « Schleithal. Tome 1.
  Les naissances. De 1792-1820 », que le Dublin Core de la BnF ne donne
  pas.
- DNB 1121115896 (MODS) : Palomar écrit le titre « Amtliches
  Fernsprechbuch für den Bezirk der Oberpostdirektion München [...] 1952
  Teil München und Regierungsbezirk Oberbayern », que la conversion MODS de
  la DNB ne donne pas ; son RDF en donne le début seul, son Dublin Core
  « 1952 ».
- DNB DC 1082320773, 1143546040, 1210822555, 1219160032 : lu du Dublin
  Core de la DNB, Palomar écrit créatrices des collectivités que le MARC21
  de la DNB donne contributrices.
- LoC 18504748, 19397639, 19408074, 20588733, 20600392, 21289547,
  22332531 (lecture et sortie) : Palomar écrit pour un nom un code de
  fonction (`aut`, `ill`, `ive`) que la conversion MODS de la LoC ne donne
  pas.
- LoC 24010240 (MODS de la LoC lu, contre son MARC) : Palomar écrit pour
  « 조 옥경 » le code `aut`, que le MARC de la LoC ne donne pas.

Les valeurs à examiner, par nature, telles que la batterie les décrit :

- Identifiant sans le préfixe de l'institution : le numéro de la DNB sans
  « (DE-101) » (RDF, 293 notices), le numéro OCLC sans « (OCoLC) » (MODS
  de la LoC lu, contre son MARC, 74), l'ISBN sans « ISBN » (DC de la BnF), l'identifiant LoC
  sans « DLC » (MODS de la LoC, 11), un DOI ou un numéro d'article sans l'URL qui le porte
  (DC de la DNB, 30).
- Nom sans ce que l'institution y joint : la fonction (« [Verfasser »,
  DC de la DNB, 70 valeurs ; « Traducteur », DC de la BnF) ; la
  subdivision ou le lieu d'une collectivité (« Sozialdemokratische Partei
  Deutschlands. Ortsverein » pour « …, Ortsverein, Dürkheim », MODS de la
  DNB, 6 ; « Paris » pour « Paris. Peace Conference, 1919. American
  Commission… », LoC) ; « Tariana » pour « Tariana people »
  (museum-digital).
- Titre sans ce que l'institution y joint : la mention de responsabilité
  ou d'édition (DC de la BnF, 40 et 27) ; la partie (« Abbott & Costello
  cartoons » pour « … Two on the isle », MODS de la LoC lu, contre son MARC, 8) ; le titre
  propre d'une partie seul (« 2024, Nr. 24 » pour « Rheinschau 2024, Nr.
  24 », DC de la DNB contre son MARC, 95) ; le complément du titre
  (Städel, 2).
- Sujet réduit à une subdivision : « Biography » pour « Great
  Britain--Kings and rulers--Biography » (MODS de la LoC lu, contre son
  MARC, 23).
- Nom que la lecture UNIMARC ne trouve que comme partie stricte d'un
  champ (`sub-part-of-source`, 5 : Cramoisy, Delâtre, Houry).

## Lecture

Le lot V13 signale 2 sorties sur 40 681, manque 17 mutations sur 21 012,
dont une d'un type que le lot V12 n'avait pas manqué, refuse au
schéma Linked Art un document d'une nature nouvelle, et met 18 notices en
erreur selon les oracles, auxquelles s'ajoutent des centaines de notices
à examiner. Les deux sources sans désaccord, YCBA et IIIF, sont les
seules à recevoir une borne. Ce ne sont pas encore des erreurs avérées de
Palomar : beaucoup des valeurs à examiner tiennent visiblement à une
convention de l'institution (un préfixe d'identifiant, une fonction
jointe au nom, une mention jointe au titre), mais cela ne se constate
qu'en lisant ces notices, ce qui fait du lot V13 une donnée de
développement.
