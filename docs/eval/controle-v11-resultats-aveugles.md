# Lot de contrôle V11 : résultats à l'aveugle

Date : 2026-12-27. Code mesuré : `main` à 876272c (ADR 0140–0145), sans
modification locale (la branche, à 504a054, n'ajoute à `main` que les
fichiers du lot). Lot : `docs/eval/controle-v11-manifeste.json`, 2 081
notices de sept sources (graines 20280101 à 20280107), tirées, recoupées
avec toutes les données de développement, dont les lots V9 et V10, et
figées avant toute lecture (`docs/eval/controle-v11-exclusions.json` :
19 pages de musée écartées, aucune en bibliothèque ni à HAL).

Ce document consigne ce que la campagne et la batterie d'oracles ont
mesuré sur ce lot, avant que la moindre notice en soit lue. Il est écrit
tel quel et n'est pas révisé ensuite. Si le lot est ensuite consulté pour
corriger le code, il devient une donnée de développement, et une mesure
nouvelle demande un lot neuf (arbitrage du 2026-12-26, point 6). La
mesure ci-dessous reste celle du code à 876272c.

## Campagne (`dev/campaign/final.sh target/control-v11 target/campaign/v11c 300`)

Statut final : `campaign done`, code de sortie 0, aucune étape en échec.

| Source | Notices | Sorties fidèles | Refusées (vides) | Signalées |
|---|---|---|---|---|
| BnF INTERMARC | 300 | 3 531 | 369 | 0 |
| DNB MARC21 | 300 | 3 600 | 300 | 0 |
| HAL DC | 300 | 3 300 | 600 | 0 |
| LoC MARC21 | 300 | 3 600 | 300 | 0 |
| museum-digital LIDO | 299 | 3 150 | 139 | 0 |
| Städel LIDO | 290 | 3 189 | 0 | 1 |
| YCBA LIDO | 292 | 3 206 | 5 | 1 |
| **Total** | **2 081** | **23 576** | **1 713** | **2** |

Aucune erreur d'import, d'invariant ni d'export.

Les deux sorties signalées, toutes deux vers Linked Art, telles que la
campagne les décrit : un nom d'agent du créateur (`lido-creator`) est
non compté.

- Städel oai:DE-MUS-048017:3751z : « Calvaert, Denis ».
- YCBA oai:tms.ycba.yale.edu:54430 : « Francis Harwood ».

Mutations : 15 448 altérations détectées, 1 manquée, 17 401 non
applicables.

| Notice | Cible | Mutation |
|---|---|---|
| YCBA oai:tms.ycba.yale.edu:15930 | Linked Art | `drop-one-type` |

La mutation DC `contributor-to-creator`, manquée sur les données de
développement et sur le lot V10 (ADR 0119), n'est manquée sur aucune
notice de ce lot.

Schéma Linked Art : 2 documents BnF INTERMARC sur 300 refusés, pour
`/part_of/*/type`, résidu déclaré (ADR 0133). Toutes les autres sources
sont valides à 100 %.

## Batterie d'oracles (`dev/oracle/battery.sh control target/campaign/v11c-oracle`)

Statut : code de sortie 0, aucune comparaison en échec.

| Source | Lecture : notices, en erreur | Sorties : notices, en erreur | Borne à 95 % (tout) |
|---|---|---|---|
| DNB | 301, 1 | 301, 0 | aucune |
| LoC | 300, 0 | 300, 0 | 1,000 % |
| BnF INTERMARC | 300, 0 | 300, 0 | 1,000 % |
| BnF UNIMARC (mêmes notices, export UNIMARC de la BnF) | 298, 0 | 298, 0 | 1,007 % |
| HAL | 300, 0 | — | 1,000 % |
| museum-digital | 299, 0 | — | 1,003 % |
| Städel | 290, 0 | — | 1,034 % |
| YCBA | 292, 0 | — | 1,027 % |

La DNB compte 301 notices comparées pour 300 tirées ; la batterie le
donne tel quel.

L'erreur, telle que la batterie la décrit : DNB 1107253233, la date
« 1845 » est une date de production pour Palomar, de publication pour
la conversion RDF de la DNB (`canon/date|role`).

La borne est la borne binomiale exacte à 95 % sans erreur, par source :
elle est donnée là où aucune notice n'est en erreur, et nulle part
ailleurs. Les notices d'un même enregistrement, lues et écrites dans
plusieurs formats, ne sont pas des observations indépendantes : la borne
porte sur les notices, non sur les sorties.

## Lecture

Le lot V11 trouve moins que le lot V10. Il signale deux sorties sur
25 291, toutes deux un nom de créateur en Linked Art, et une mutation
passée inaperçue, en Linked Art aussi. Il met une notice en erreur selon
les oracles, une date. Ce ne sont pas encore des erreurs avérées de
Palomar. Un signalement peut venir de l'audit, une erreur selon l'oracle
de l'oracle lui-même. Les instruire demande de lire ces notices.
