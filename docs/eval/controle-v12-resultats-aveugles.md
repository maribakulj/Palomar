# Lot de contrôle V12 : résultats à l'aveugle

Date : 2026-12-27. Code mesuré : `main` à 82caaf9 (ADR 0140–0146), sans
modification locale. Lot : `docs/eval/controle-v12-manifeste.json`, 2 083
notices de sept sources (graines 20290101 à 20290107), tirées, recoupées
avec toutes les données de développement, dont les lots V9, V10 et V11,
et figées avant toute lecture (`docs/eval/controle-v12-exclusions.json` :
17 pages écartées, 1 LoC, 13 Städel, 3 YCBA). Les listes d'identifiants
complètes de YCBA et du Städel, et les comptes par année des catalogues
SRU, sont ceux relevés le même jour pour le lot V11 ; les tirages, eux,
sont neufs.

Ce document consigne ce que la campagne et la batterie d'oracles ont
mesuré sur ce lot, avant que la moindre notice en soit lue. Il est écrit
tel quel et n'est pas révisé ensuite. Si le lot est ensuite consulté pour
corriger le code, il devient une donnée de développement (arbitrage du
2026-12-26, point 6). La mesure ci-dessous reste celle du code à 82caaf9.

## Campagne (`dev/campaign/final.sh target/control-v12 target/campaign/v12c 300`)

Statut final : `campaign done`, code de sortie 0, aucune étape en échec.

| Source | Notices | Sorties fidèles | Refusées (vides) | Signalées |
|---|---|---|---|---|
| BnF INTERMARC | 300 | 3 521 | 379 | 0 |
| DNB MARC21 | 300 | 3 600 | 300 | 0 |
| HAL DC | 300 | 3 300 | 600 | 0 |
| LoC MARC21 | 299 | 3 588 | 299 | 0 |
| museum-digital LIDO | 300 | 3 154 | 145 | 1 |
| Städel LIDO | 287 | 3 157 | 0 | 0 |
| YCBA LIDO | 297 | 3 258 | 9 | 0 |
| **Total** | **2 083** | **23 578** | **1 732** | **1** |

Aucune erreur d'import, d'invariant ni d'export.

La sortie signalée, telle que la campagne la décrit : museum-digital
1573121, vers Linked Art. L'audit y trouve une valeur inventée, écrite
comme une déclaration que la notice ne donne pas : « Titus Gracchus ».

Mutations : 15 267 altérations détectées, 2 manquées, 17 581 non
applicables.

| Notice | Cible | Mutation |
|---|---|---|
| LoC in00024314790 | DC | `contributor-to-creator` |
| YCBA oai:tms.ycba.yale.edu:39614 | Linked Art | `drop-one-type` |

Les deux types sont des résidus déjà déclarés : le DC écrit créateur par
la zone (ADR 0119) ; l'audit ne voit pas sous quelle relation une valeur
est écrite (ADR 0146).

Schéma Linked Art : 4 documents BnF INTERMARC sur 300 refusés, pour
`/part_of/*/type`, résidu déclaré (ADR 0133). Toutes les autres sources
sont valides à 100 %.

## Batterie d'oracles (`dev/oracle/battery.sh control target/campaign/v12c-oracle`)

Statut : code de sortie 0, aucune comparaison en échec.

| Source | Lecture : notices, en erreur | Sorties : notices, en erreur | Borne à 95 % (tout) |
|---|---|---|---|
| DNB | 301, 0 | 301, 0 | 0,997 % |
| LoC | 299, 1 | 299, 1 | aucune |
| BnF INTERMARC | 300, 1 | 300, 1 | aucune |
| BnF UNIMARC (mêmes notices, export UNIMARC de la BnF) | 299, 1 | 299, 1 | aucune |
| HAL | 300, 0 | — | 1,000 % |
| museum-digital | 300, 0 | — | 1,000 % |
| Städel | 287, 0 | — | 1,045 % |
| YCBA | 297, 0 | — | 1,010 % |

Les erreurs, telles que la batterie les décrit :

- BnF 47431902 : Palomar écrit « Trinel, François » créateur, la
  conversion Dublin Core de la BnF contributeur. La même notice est en
  erreur dans les comparaisons INTERMARC et UNIMARC, en lecture et en
  sortie.
- LoC 6226849 : Palomar écrit le sujet « Bible. Latin. Vulgate. 1454 »
  (LCSH), que la conversion MODS de la LoC ne donne pas.

La borne est la borne binomiale exacte à 95 % sans erreur, par source :
elle est donnée là où aucune notice n'est en erreur, et nulle part
ailleurs. Les représentations d'une même notice dans plusieurs formats ne
sont pas des observations indépendantes : la borne porte sur les notices.

## Lecture

Le lot V12 signale une sortie sur 25 311 et met deux notices en erreur
selon les oracles. Les deux mutations manquées sont de types déjà
déclarés. La sortie signalée est d'une nature que les lots V10 et V11
n'avaient pas montrée : non une valeur non comptée, mais une valeur que
l'audit tient pour inventée. Ce ne sont pas encore des erreurs avérées
de Palomar. Les instruire demande de lire ces notices.
