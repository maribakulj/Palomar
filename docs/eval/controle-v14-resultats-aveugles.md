# Lot de contrôle V14 : résultats à l'aveugle

Date : 2026-12-31. Code mesuré : la branche à cf4b57b, dont le code est
celui de `main` à 5b29172 (PR 169 : ADR 0160 à 0164, les corrections
tirées de l'instruction du lot V13, `docs/eval/controle-v13-instruction.md`),
sans modification locale. Lot : `docs/eval/controle-v14-manifeste.json`,
figé le 2026-12-31 à 04:35:24 UTC.

Ce document consigne ce que la campagne et la batterie d'oracles ont
mesuré sur ce lot, avant que la moindre notice en soit lue. Il est écrit
tel quel et n'est pas révisé ensuite. Le lot V13 ayant été consulté pour
corriger le code, il est devenu une donnée de développement (arbitrage du
2026-12-26, point 6) ; le lot V14 a été tiré après, pour mesurer le code
corrigé sur des notices que personne n'a lues.

## Le lot

Onze sources, 300 tirages chacune (graines 20300201 à 20300211), les
mêmes que pour le lot V13 : LoC MARC21, DNB MARC21, BnF INTERMARC, BnF
UNIMARC, DNB MODS, DNB Dublin Core, HAL DC, IIIF Presentation 3 de la
Wellcome Collection, Städel LIDO, museum-digital LIDO, YCBA LIDO.

Les méthodes de tirage sont celles du lot V13, et ses biais aussi. Les
tirages SRU (LoC, DNB MARC21 et MODS, BnF INTERMARC et UNIMARC) pondèrent
l'année par son compte, puis tirent une position au hasard ; les comptes
par année sont ceux du lot V13. Les listes d'identifiants complètes du
Städel et du YCBA sont celles du lot V12. La DNB DC est tirée par un jour
au hasard de 2005 à 2025, puis une notice au hasard de la première page
de ce jour : les jours ne sont pas pondérés par leur nombre de notices, et
une notice hors de la première page d'un jour n'est jamais tirée. Le IIIF
de la Wellcome est tiré par une année pondérée par son compte, puis une
position au hasard : une œuvre sans date n'est jamais tirée.

La BnF a de nouveau limité le débit, bien que ses deux tirages aient été
faits l'un après l'autre et non en parallèle : 336 tirages INTERMARC sautés
(335 réponses 403, une 429) et 325 UNIMARC (323 et 2). Deux positions
UNIMARC ont rendu un diagnostic de la BnF au lieu d'une notice et ont été
écartées. Un tirage sauté ou écarté est remplacé par un nouveau tirage au
hasard. Ces refus ne dépendent pas de la notice, mais le lot BnF n'en est
pas moins le résultat d'un tirage dont plus d'un tirage sur deux a été
refait.

Recoupement avec toutes les données de développement : corpus, oracles,
lots V9 à V13 et leurs vérifications, `test/fixtures`, soit 75 981
identifiants dans 21 ensembles. 37 pages ont été écartées
(`docs/eval/controle-v14-exclusions.json`) : 2 BnF INTERMARC, 1 BnF
UNIMARC, 1 DNB DC, 2 DNB MARC21, 2 DNB MODS, 1 LoC, 21 Städel et 7 YCBA.
Le lot compte 3 263 notices.

Les conversions des institutions ont été moissonnées avant toute lecture
(`target/control-v14-oracle`), toutes avec un code de sortie 0 :

| Institution | Identifiants moissonnés |
|---|---|
| BnF (les deux lots) | 596 |
| DNB (MARC21, MODS et DC) | 894 |
| HAL | 300 |
| LoC | 299 |
| museum-digital | 300 |
| Städel | 279 |
| YCBA | 293 |

La moisson de la BnF a dû reprendre 49 requêtes (403, connexions
coupées).

## Campagne (`dev/campaign/final.sh target/control-v14 target/campaign/v14c 300`)

Statut final : `campaign done`, code de sortie 0, aucune étape en échec.

| Source | Notices | Sorties fidèles | Refusées (vides) | Signalées |
|---|---|---|---|---|
| BnF INTERMARC | 298 | 3 494 | 380 | 0 |
| BnF UNIMARC | 299 | 3 588 | 299 | 0 |
| DNB DC | 299 | 3 289 | 598 | 0 |
| DNB MARC21 | 298 | 3 576 | 298 | 0 |
| DNB MODS | 298 | 3 274 | 596 | 4 |
| HAL DC | 300 | 3 300 | 600 | 0 |
| IIIF Wellcome | 300 | 3 597 | 303 | 0 |
| LoC MARC21 | 299 | 3 588 | 299 | 0 |
| museum-digital LIDO | 300 | 3 172 | 128 | 0 |
| Städel LIDO | 279 | 3 069 | 0 | 0 |
| YCBA LIDO | 293 | 3 211 | 12 | 0 |
| **Total** | **3 263** | **37 158** | **3 513** | **4** |

Aucune erreur d'import, d'invariant ni d'export.

Les quatre sorties signalées, telles que la campagne les décrit, sont des
sorties Dublin Core de la DNB MODS. Pour chacune, le rôle d'une date n'est
ni écrit ni déclaré perdu : r1002907268 « 1988 », r994085796 « 1918 »,
r948752262 « 1995 », r979912164 « 1940 ». C'est la nature du signalement
de r911237615 sur le lot V13, laissé comme signalement conservateur par
l'instruction de ce lot.

Mutations : 21 152 altérations détectées, une manquée, 35 097 non
applicables. La manquée est HAL dumas-01081624, N-Triples,
`realisation-reversed`. L'audit ne l'a pas jugée : il a levé une exception
sur la sortie altérée (`:audit-error`), ce que l'outil compte comme
manquée. Aucune des 17 mutations manquées du lot V13 (16
`contributor-to-creator` en DC, corrigées par l'ADR 0163, et un
`creator-role-dropped` en MODS) ne l'est sur ce lot.

Schéma Linked Art : 2 documents BnF INTERMARC sur 298 sont refusés, pour
`/part_of/*/type` (cb500334559, cb42284770t). C'est le résidu déclaré de
l'ADR 0133. Les 300 documents IIIF sont des `DigitalObject`, pour lesquels
le validateur n'a pas de schéma. Toutes les autres sources sont valides à
100 %, la DNB MODS comprise (le refus de r455359288 sur le lot V13 a été
corrigé par l'ADR 0161).

## Batterie d'oracles (`CONTROL=target/control-v14 CONTROL_ORACLE=target/control-v14-oracle dev/oracle/battery.sh control target/campaign/v14c-oracle`)

Statut : code de sortie 0, aucune comparaison en échec.

Les classes sont celles du lot V13 (ADR 0154), avec les corrections
d'oracle tirées de son instruction : une fonction en texte qui est un
libellé du vocabulaire MARC donne son code, un nom sans son qualificatif
est « moins précis », un rôle plus faible est « moins précis ». Une notice
« en désaccord » a au moins une valeur en erreur ou à examiner ; une
notice « en erreur » a au moins une valeur que l'oracle contredit (Palomar
seul, rôle autre, champ autre). La borne, exacte à 95 % sans erreur
(1 − 0,05^(1/n)), n'est donnée que pour une source sans notice en
désaccord. Elle porte sur les notices que l'oracle classerait en
désaccord, non sur ce que voient les autres instruments.

| Source | Notices comparées | En désaccord | dont en erreur | Borne à 95 % |
|---|---|---|---|---|
| DNB MARC21 (MODS, RDF et DC de la DNB) | 298 | 296 | 1 | aucune |
| DNB MODS (MARC21 de la DNB) | 298 | 5 | 0 | aucune |
| DNB DC (MARC21 de la DNB) | 299 | 104 | 0 | aucune |
| LoC | 299 | 96 | 1 | aucune |
| BnF INTERMARC (DC de la BnF) | 450 | 40 | 0 | aucune |
| BnF UNIMARC (DC de la BnF) | 449 | 37 | 0 | aucune |
| HAL | 300 | 3 | 0 | aucune |
| museum-digital | 300 | 1 | 0 | aucune |
| Städel | 279 | 7 | 0 | aucune |
| YCBA | 293 | 0 | 0 | 1,017 % |
| IIIF Wellcome | 300 | 0 | 0 | 0,994 % |

Les vues BnF sont moissonnées pour les deux lots BnF ensemble (596
identifiants). Chaque comparaison BnF porte sur les notices des deux lots
que la BnF sert dans ce format, et une notice d'un lot peut figurer dans
les deux comparaisons. Pour HAL, museum-digital, le Städel, le YCBA et le
IIIF, seule la lecture est comparée : l'institution ne publie aucune
conversion qui corresponde à une sortie de Palomar.

Par comparaison (la sortie `-out` donne les mêmes notices en désaccord que
la lecture, sauf pour la BnF INTERMARC, 39 au lieu de 40) :

| Comparaison | Notices | En erreur | À examiner seulement | Issues des notices en désaccord |
|---|---|---|---|---|
| `dnb-rdf` | 295 | 0 | 294 | sub-part 294, super-part 4 |
| `dnb-dc` (lecture et sortie) | 298 | 1 | 55 | palomar-only 1, sub-part 55 |
| `dnb-mods` (lecture et sortie) | 298 | 0 | 2 | sub-part 2 |
| `dnb-marc-of-mods` (lecture et sortie) | 298 | 0 | 5 | sub-part 5 |
| `dnb-marc-of-dc` | 299 | 0 | 104 | sub-part 104 |
| `loc-mods-of-marc` (lecture et sortie) | 299 | 1 | 25 | palomar-only 1, sub-part 25 |
| `loc-marc-of-mods` | 299 | 0 | 77 | sub-part 77 |
| `bnf-dc-intermarc` (lecture ; sortie) | 450 | 0 | 40 ; 39 | sub-part 38, super-part 2 ; 1 |
| `bnf-dc-unimarc` (lecture et sortie) | 449 | 0 | 37 | sub-part 33, sub-part-of-source 3, super-part 1 |
| `hal` | 300 | 0 | 3 | sub-part 3 |
| `md` | 300 | 0 | 1 | sub-part 1 |
| `staedel-dc` | 279 | 0 | 7 | sub-part 7 |
| `ycba-dc` | 293 | 0 | 0 | — |
| `iiif` | 300 | 0 | 0 | — |

Les deux notices en erreur, telles que la batterie les décrit :

- DNB 368845389, lecture et sortie Dublin Core. Palomar écrit l'agent
  « International Congress on X-Ray Optics and Microanalysis », que le
  Dublin Core de la DNB ne donne pas.
- LoC 19031896, lecture et sortie MODS. Palomar écrit pour la réunion
  « Naučni skup "Slovo o Aleksi Šantiću, Antunu Branku Šimiću i Zuki
  Džumhuru… » le code de fonction `aut`, que le MODS de la LoC ne donne
  pas.

Les valeurs à examiner, par nature, telles que la batterie les décrit :

- **Identifiant sans le préfixe de l'institution.** Le numéro de la DNB
  sans « (DE-101) » (RDF, 294 notices). Le numéro OCLC sans « (OCoLC) »
  (MODS de la LoC lu, contre son MARC, 60). L'identifiant LoC sans « DLC »
  (MODS de la LoC, 10). L'ISBN sans « ISBN » (DC de la BnF UNIMARC, 4). Un
  DOI ou un ISSN sans l'URL ou la mention qui le porte (DC de la DNB, 28).
  Le numéro d'inventaire du Städel sans son suffixe (1).
- **Nom sans ce que l'institution y joint.** La fonction : « [Verfasser »
  (DC de la DNB, 51), « auteur de lettres » (DC de la BnF, 8). Le lieu, le
  numéro ou la date d'une collectivité ou d'une réunion (MODS de la DNB,
  2 ; MODS de la LoC, 1). La forme développée d'une collectivité : « Univ.-Stadt
  Tübingen » pour « Tübingen » (RDF de la DNB, 2 ; DC de la DNB contre son
  MARC, 1). « Haida » pour « Haida people » (museum-digital). Une
  structure parmi plusieurs (HAL, 1).
- **Nom plus long que celui de l'institution.** « Kantonspolizei St.
  Gallen » pour « Kantonspolizei » (RDF de la DNB, 4), « Valoria Films »
  pour « Valoria » (DC de la BnF UNIMARC, 1).
- **Titre sans ce que l'institution y joint.** La mention d'édition ou de
  responsabilité (DC de la BnF, 29 en INTERMARC et 22 en UNIMARC). Le
  titre propre d'une partie seul : « Jg.30.2024,Nr.3 » pour
  « Kammer-Spiegel Jg.30.2024,Nr.3 » (DC de la DNB contre son MARC, 103 ;
  MARC de la DNB contre son MODS, 5). Le titre de la ressource sans le
  titre uniforme ou la mention que la DNB y joint (DC de la DNB, 6). Le
  complément du titre (Städel, 6). Le titre uniforme sans sa date ou son
  numéro (MARC de la LoC contre son MODS, 2).
- **Sujet.** Le sujet réduit à une subdivision : « Biography » pour
  « Poets, American--20th century--Biography » (MARC de la LoC contre son
  MODS, 13). Une vedette plus longue ou plus courte que celle de la BnF
  (3).
- **Note ou relation plus courte que celle de l'institution.** Une note de
  la LoC (19), une note UNIMARC sans « Comprend : » (1), le titre d'un
  congrès HAL sans son lieu (2).
- **Nom que la lecture UNIMARC ne trouve que comme partie stricte d'un
  champ** (`sub-part-of-source`, 3 : Éducagri éditions, Henriet).

## Lecture

Le lot V14 signale 4 sorties sur 40 675, toutes de la même nature que le
signalement conservateur r911237615 du lot V13. Il manque une mutation sur
21 153, par une exception de l'audit et non par un jugement. Il refuse au
schéma Linked Art deux documents du résidu déclaré `part_of`. Il met deux
notices en erreur selon les oracles, auxquelles s'ajoutent des centaines
de notices à examiner. Les deux sources sans désaccord, YCBA et IIIF, sont
les seules à recevoir une borne, et pour elles seule la lecture est
comparée.

Aucun de ces chiffres n'est encore une erreur ou une absence d'erreur
avérée de Palomar. Les deux notices en erreur, l'exception de l'audit et
les quatre signalements ne se jugent qu'en lisant les notices. Les valeurs
à examiner ressemblent pour la plupart aux conventions d'institution
relevées sur le lot V13, mais cela aussi ne se constate qu'en les lisant.
Ces lectures, et toute correction qui en sortirait, font du lot V14 une
donnée de développement.
