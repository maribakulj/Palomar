# Lot de contrôle V10 : résultats à l'aveugle

Date : 2026-12-27. Code mesuré : `main` à 5bdb38d (ADR 0140–0144), sans
modification locale. Lot : `docs/eval/controle-v10-manifeste.json`, 2 090
notices de sept sources, tirées, recoupées avec les données de
développement et figées avant toute correction
(`docs/eval/controle-v10-exclusions.json`).

Ce document consigne ce que la campagne et la batterie d'oracles ont
mesuré sur ce lot, avant que la moindre notice en soit lue. Il est écrit
tel quel et n'est pas révisé ensuite. Ce qui suit sa rédaction, la lecture
des notices et leur correction fait du lot V10 une donnée de
développement (arbitrage du 2026-12-26, point 6). Une mesure finale
demande alors un lot neuf.

## Campagne (`dev/campaign/final.sh target/control-v10 target/campaign/v10c 300`)

Statut final : `campaign done`, code de sortie 0, aucune étape en échec.

| Source | Notices | Sorties fidèles | Refusées (vides) | Signalées |
|---|---|---|---|---|
| BnF INTERMARC | 299 | 3 503 | 382 | 2 |
| DNB MARC21 | 300 | 3 600 | 300 | 0 |
| HAL DC | 300 | 3 300 | 600 | 0 |
| LoC MARC21 | 300 | 3 599 | 300 | 1 |
| museum-digital LIDO | 299 | 3 129 | 160 | 0 |
| Städel LIDO | 294 | 3 234 | 0 | 0 |
| YCBA LIDO | 298 | 3 268 | 10 | 0 |
| **Total** | **2 090** | **23 633** | **1 752** | **3** |

Aucune erreur d'import, d'invariant ni d'export.

Les trois sorties signalées, telles que la campagne les décrit :

- BnF cb33839651h, vers MARC21. Deux subdivisions de vedette (619 $x)
  sont non comptées ; deux sujets sont écrits sans que la notice les donne
  comme tels (« Gand (Belgique) », « Guerres étrangères »).
- BnF cb338390092, vers MARC21. Même figure : une subdivision 619 $x non
  comptée, un sujet « Grenadiers » non donné par la notice.
- LoC 6176786, vers Linked Art. Le nom d'éditeur entre parenthèses
  « (Gesellschaft Deutscher Metallhütten und Bergleute) » (260 $b) est non
  compté.

Mutations : 15 315 altérations détectées, 4 manquées, 17 531 non
applicables.

| Notice | Cible | Mutation |
|---|---|---|
| BnF cb443327922 | MODS | `title-to-alternative` |
| BnF cb395132437 | DC | `contributor-to-creator` |
| LoC 4892889 | MARC21 | `author-also-subject` |
| LoC 16291768 | MARC21 | `author-also-subject` |

La mutation `contributor-to-creator` en DC était déjà manquée sur les
données de développement (4 notices BnF). Les trois autres sont nouvelles.

Schéma Linked Art : 4 documents BnF INTERMARC sur 299 refusés, tous pour
`/part_of/*/type`, résidu déclaré (ADR 0133). Toutes les autres sources
sont valides à 100 %.

## Batterie d'oracles (`dev/oracle/battery.sh control target/campaign/v10c-oracle`)

Statut : code de sortie 0.

| Source | Lecture : notices, en erreur | Sorties : notices, en erreur |
|---|---|---|
| DNB | 300, 1 | 300, 0 |
| LoC | 300, 0 | 300, 0 |
| BnF INTERMARC | 299, 2 | 299, 2 |
| BnF UNIMARC (mêmes notices, export UNIMARC de la BnF) | 298, 2 | 298, 2 |
| HAL | 298, 0 | — |
| museum-digital | 299, 0 | — |
| Städel | 294, 0 | — |
| YCBA | 298, 0 | — |

Les erreurs, telles que la batterie les décrit :

- BnF 43573363 (Possentini) et 45170567 (Pef) : Palomar écrit l'agent
  comme créateur, la conversion Dublin Core de la BnF comme contributeur.
  Les deux mêmes notices sont en erreur dans les comparaisons INTERMARC et
  UNIMARC, en lecture et en sortie.
- DNB 1301752525 : Palomar écrit la fonction `ivr` (intervieweur) de
  Garwarska-Kowalik, que la conversion RDF de la DNB ne donne pas.

Avec une ou deux notices en erreur, aucune borne n'est donnée pour ces
sources. Pour les autres, la borne binomiale exacte à 95 % sans erreur
est de 1,0 % environ, à 300 notices par source.

## Lecture

Le lot V10 trouve ce que les données de développement ne montraient
plus : trois sorties signalées par l'audit, trois notices en erreur selon
les oracles, et trois mutations d'un type nouveau passées inaperçues. Ce
ne sont pas encore des erreurs avérées de Palomar : un signalement peut
venir de l'audit, une erreur selon l'oracle de l'oracle lui-même. Les
instruire demande de lire les notices. Le lot V10 devient donc une
donnée de développement, et la mesure finale se fera sur un lot V11.
