# V8 — campagne finale (24/12/2026)

> **Rouvert le 24/12.** Une revue indépendante (`docs/eval/revue-independante-v1-2026-12.md`)
> a trouvé des erreurs que cette campagne ne voit pas, dans les cibles graphe
> et l'export MARC21, et contredit plusieurs phrases de ce rapport. Les
> chiffres ci-dessous sont exacts ; ce qu'ils bornent est plus étroit qu'il
> n'est dit. Voir la note de plan « V8 rouvert » du plan V1.

Le lot V8 du plan `docs/cleanup/v1-2026-12-22.md` demande une campagne
finale sur les onze corpus et un rapport : le périmètre, la borne d'erreur
par format, les pertes brutes et descriptives. Ce rapport la donne. Le code
mesuré est ccf900b (ADR 0111, fin de V7) ; ce qui a été fusionné depuis
(ADR 0112, ce rapport, un outil de campagne) ne touche pas `src/`.

Rien ici n'a été vérifié par une personne. Les résultats disent ce que
mesurent l'audit, les invariants, la mutation et la comparaison avec la
conversion que chaque institution publie de ses propres notices
(ADR 0112).

## 1. Périmètre (ADR 0079, 0088)

La V1 garantit une conversion quand sa source et sa cible sont mesurées
toutes deux par la campagne sur un corpus réel :

- sources : MARC21, UNIMARC, INTERMARC (notices bibliographiques), MODS,
  Dublin Core, LIDO, IIIF Présentation 3, et une réponse OAI-PMH dont le
  format est l'un d'eux ;
- cibles : MARC21, MODS, Dublin Core, IIIF, N-Triples, Turtle, JSON-LD,
  N-Quads, TriG, PROV-O, CIDOC CRM (avec et sans la vue LRMoo), Linked Art.

Une notice d'autorité INTERMARC est lue, mais n'est la description de
rien : aucune cible bibliographique ne l'écrit, et les cibles de graphe ne
disent d'elle que ce qu'elles ne disent pas (ADR 0088). Seule sa trace
PROV-O est presque entière (rétention 0,9997). EAD, EAC-CPF, INTERMARC-NG, le pivot EDN relu et les
cibles EDN, MARC21 archives, fonds, autorité et objet restent
expérimentaux : testés sur fixtures, sans garantie au-delà des tests.

## 2. Campagne

Outils : `dev/campaign/run.clj` (lecture, export vers chaque cible,
invariants de sortie, audit), `oracle.py` (oracle de base, sans le code de
Palomar), `losses.clj` (pertes, 300 notices par corpus), `mutate.clj`
(mutations, 150 notices par corpus), sur une copie de travail figée à
ccf900b.

| Corpus | Notices | Cibles | Erreurs d'invariant | Erreurs d'export | Verdicts fidèles | Mutations signalées |
|---|---:|---:|---:|---:|---:|---:|
| DNB MARC21 | 2 000 | 13 | 0 | 0 | 26 000 / 26 000 | 3 234 / 3 234 |
| BnF INTERMARC | 2 000 | 13 | 0 | 0 | 26 000 / 26 000 | 1 971 / 1 971 |
| BnF UNIMARC | 2 000 | 13 | 0 | 0 | 26 000 / 26 000 | 2 632 / 2 632 |
| LoC MARC21 | 2 000 | 13 | 0 | 0 | 26 000 / 26 000 | 2 625 / 2 625 |
| LoC MODS | 1 500 | 13 | 0 | 0 | 19 500 / 19 500 | 1 715 / 1 715 |
| HAL DC | 2 000 | 13 | 0 | 0 | 26 000 / 26 000 | 2 249 / 2 249 |
| BnF INTERMARC autorités | 2 000 | 8 | 0 | 0 | 16 000 / 16 000 | aucune applicable |
| IIIF | 39 | 13 | 0 | 0 | 507 / 507 | 188 / 188 |
| Städel LIDO | 300 | 11 | 0 | 0 | 3 300 / 3 300 | 1 604 / 1 604 |
| museum-digital LIDO | 300 | 11 | 0 | 0 | 3 300 / 3 300 | 1 503 / 1 503 |
| YCBA LIDO | 300 | 11 | 0 | 0 | 3 300 / 3 300 | 1 800 / 1 800 |
| **Total** | **14 439** | | **0** | **0** | **175 907** | **19 521 / 19 521** |

Les invariants (ADR 0081) sont : aucun caractère de contrôle, texte en NFC,
sortie valide au schéma MARCXML ou MODS, contrôle maison pour DC, JSON
bien formé avec `@context`, `id` et `type` pour Linked Art et IIIF (pas le
schéma Linked Art), analysée sans erreur (RDF). Une sortie vide les
passe. Une mutation altère une sortie (nom échangé
entre entités, date inversée, rôle déplacé, relation retirée…) ; l'audit
doit la signaler. Il les signale toutes. Les autorités n'en ont aucune
d'applicable : aucune cible n'écrit leur description.

Le corpus IIIF compte 224 pages ; 39 manifestes de Présentation 3 sont lus.
Les 185 autres pages ne le sont pas, et sont comptées erreurs d'import :
176 manifestes de Présentation 2, que le lecteur refuse (limite déclarée,
`docs/eval/v5-oracle-2026-12.md`), et 9 pages d'erreur HTML du serveur
moissonné.

Un incident d'outil est corrigé en chemin : `losses.clj` s'arrêtait sur la
première de ces 9 pages au lieu de la sauter, comme le fait `run.clj`
(7bb159c).

## 3. Borne d'erreur par format (ADR 0112)

L'erreur au sens de l'ADR 0079 est un fait que Palomar écrit et que ni la
conversion de l'institution ni la source ne disent (*palomar-only*). La
batterie V5 a été rejouée entière sur ccf900b : douze comparaisons, 0 fait
*palomar-only*, 0 perte silencieuse. Sans fait *palomar-only* parmi *n*
notices comparées, la part des notices erronées est bornée à 3/*n* à 95 %
de confiance. Le compte est fait par notice, et non par fait, parce que
les faits d'une même notice ne sont pas indépendants.

| Source lue | Oracle | Notices comparées | Faits confirmés | *palomar-only* | Borne (95 %) |
|---|---|---:|---:|---:|---:|
| MARC21 DNB | MODS, RDF et DC de la DNB | 2 944 | 8 177 ; 22 519 (+ 7 579 par GND) ; 10 620 | 0 | 0,10 % |
| MARC21 LoC | MODS de la LoC | 3 947 | 46 093 | 0 | 0,076 % |
| MODS LoC | MARC21 de la LoC | 1 500 | 23 615 | 0 | 0,20 % |
| DC HAL | API HAL | 2 996 | 64 223 | 0 | 0,10 % |
| INTERMARC BnF | DC de la BnF | 6 015 | 20 038 | 0 | 0,050 % |
| UNIMARC BnF | DC de la BnF | 5 964 | 19 402 | 0 | 0,050 % |
| LIDO museum-digital | JSON de museum-digital | 3 500 | 24 875 | 0 | 0,086 % |
| LIDO Städel | DC OAI du Städel | 465 | 1 957 | 0 | 0,65 % |
| LIDO YCBA | DC OAI du YCBA | 300 | 792 | 0 | 1,0 % |
| IIIF Présentation 3 | relecture indépendante du JSON | 39 | 176 | 0 | 7,7 % (relecture plus faible) |
| INTERMARC autorités | aucun | — | — | — | aucune |

Par format, en réunissant les corpus : MARC21 6 891 notices, borne
0,044 % ; LIDO 4 265 notices, borne 0,070 %, mais le DC du YCBA ne donne ni
agent ni date, qui n'y sont donc pas bornés ; UNIMARC, INTERMARC, MODS, DC
et IIIF comme ci-dessus.

Cette borne dit concordance avec la conversion de l'institution. Une
erreur que Palomar ferait exactement comme l'institution lui échappe ;
trois oracles pour la DNB la resserrent sans la fermer. Elle ne vaut que
pour des notices semblables à celles des corpus, et que pour les champs
qu'un oracle compare.

**Champs hors borne.** Aucun oracle ne compare :

- les qualificatifs de sujet hors du schéma de la LoC (identifiant,
  subdivision, source, et le schéma hors LoC) ;
- les droits, sauf en IIIF ;
- les fonctions (relateurs) de la BnF ;
- les objets numériques de la DNB, de l'UNIMARC BnF, du Städel et du
  YCBA ; les notes et titres uniformes de la DNB ; le titre uniforme
  UNIMARC ;
- au YCBA, les agents et les dates ;
- les sujets de la DNB (son DC ne donne que la classe DDC) ;
- en IIIF, les langues, l'étiquette de la mention requise, l'identifiant
  du fournisseur ;
- les autorités INTERMARC.

Ces champs restent sous l'audit (mutations à 100 %) et sous les
invariants, sans plus.

## 4. Oracle de base

`oracle.py` lit la source brute et la sortie sans le code de Palomar, et
cherche quatre éléments : titre, créateur principal, date, sujets. Le
tableau donne la part des valeurs de la source écrites à leur place dans
la sortie (« en rôle »). Une valeur absente n'est pas une erreur : l'audit
la trouve déclarée perdue (verdicts fidèles ci-dessus). « Non alignées » :
valeurs d'une notice sans sortie.

| Corpus | Cible | Titre | Créateur | Date | Sujets | Non alignées |
|---|---|---:|---:|---:|---:|---:|
| DNB MARC21 | DC | 100,0 % | 100,0 % | 100,0 % | 99,8 % | 0 |
| DNB MARC21 | Linked Art | 100,0 % | 66,9 % | 100,0 % | 100,0 % | 0 |
| DNB MARC21 | MARC21 | 100,0 % | 99,9 % | 100,0 % | 100,0 % | 0 |
| DNB MARC21 | MODS | 100,0 % | 100,0 % | 100,0 % | 100,0 % | 0 |
| DNB MARC21 | RDF | 100,0 % | 66,9 % | 100,0 % | 100,0 % | 0 |
| BnF INTERMARC | DC | 98,4 % | 85,3 % | 99,7 % | 49,2 % | 60 |
| BnF INTERMARC | Linked Art | 98,2 % | 47,2 % | 99,7 % | 96,5 % | 60 |
| BnF INTERMARC | MARC21 | 49,8 % | 38,6 % | 58,0 % | 6,7 % | 3 508 |
| BnF INTERMARC | MODS | 98,4 % | 85,3 % | 99,7 % | 98,8 % | 60 |
| BnF INTERMARC | RDF | 98,2 % | 46,3 % | 99,7 % | 96,5 % | 60 |
| BnF UNIMARC | DC | 98,3 % | 97,9 % | 68,2 % | 46,0 % | 115 |
| BnF UNIMARC | Linked Art | 98,2 % | 30,4 % | 98,1 % | 99,0 % | 115 |
| BnF UNIMARC | MARC21 | 98,1 % | 97,9 % | 68,0 % | 98,5 % | 134 |
| BnF UNIMARC | MODS | 98,3 % | 97,9 % | 68,2 % | 99,0 % | 115 |
| BnF UNIMARC | RDF | 98,2 % | 30,4 % | 98,1 % | 99,0 % | 115 |
| LoC MARC21 | DC | 100,0 % | 96,9 % | 99,8 % | 92,5 % | 0 |
| LoC MARC21 | Linked Art | 100,0 % | 93,9 % | 99,5 % | 100,0 % | 0 |
| LoC MARC21 | MARC21 | 100,0 % | 96,9 % | 99,8 % | 100,0 % | 0 |
| LoC MARC21 | MODS | 100,0 % | 96,9 % | 99,8 % | 100,0 % | 0 |
| LoC MARC21 | RDF | 100,0 % | 96,6 % | 99,5 % | 100,0 % | 0 |
| HAL DC | DC | 100,0 % | 100,0 % | 100,0 % | 100,0 % | 0 |
| HAL DC | Linked Art | 100,0 % | 100,0 % | 0,0 % | 100,0 % | 0 |
| HAL DC | MARC21 | 0,0 % | 0,0 % | 0,0 % | 0,0 % | 10 514 |
| HAL DC | MODS | 100,0 % | 100,0 % | 100,0 % | 100,0 % | 0 |
| HAL DC | RDF | 100,0 % | 0,0 % | 0,0 % | 100,0 % | 0 |
| Städel LIDO | DC, Linked Art, RDF | 96,8 % | 91,3 % | 96,8 % | — | 30 |
| museum-digital LIDO | DC, Linked Art, RDF | 100,0 % | 100,0 % | 100,0 % | — | 0 |
| YCBA LIDO | DC | 100,0 % | 99,7 % | 88,3 % | — | 0 |
| YCBA LIDO | Linked Art, RDF | 100,0 % | 99,7 % | 100,0 % | — | 0 |

Les écarts ont leur cause :

- **INTERMARC vers MARC21 : la moitié du corpus n'a pas de notice
  MARC21.** 1 000 notices sur 2 000 sont des images fixes
  (guide, position 22 `i`, 868 notices) ou de la musique notée (`c`, 132).
  MARC21 demande de savoir si une image est projetable ou non (`g` ou `k`),
  et si une musique est imprimée ou manuscrite (`c` ou `d`). Le guide
  INTERMARC ne le dit pas ; 245 `$d` le dit souvent (« Image fixe » pour
  829 notices, « Musique manuscrite » 81, « Musique imprimée » 29), mais
  l'export ne le lit pas. Plutôt que de deviner, l'export n'écrit pas la
  notice et la déclare perdue entière (ADR 0081). C'est fidèle et sûr, et
  c'est la plus grande perte de la V1. En UNIMARC, 4 notices sur 2 000 sont
  dans ce cas.
- **MODS, DC et IIIF vers MARC21 : aucune notice.** Ces sources ne donnent
  pas de type de notice MARC (V7, même cause).
- **Créateur en RDF et Linked Art (DNB 66,9 %, BnF 30 à 47 %, HAL 0 %).**
  L'auteur est écrit acteur de la création de l'Œuvre seulement quand la
  notice affirme l'Œuvre. Un texte traduit ne fait que la proposer, et la
  proposition reste hors de la sortie par défaut (ADR 0069, 0070).
- **HAL en RDF et Linked Art : créateur et date à 0 %.** La règle de
  création ne vaut que pour la famille MARC (ADR 0069). Une source DC n'a
  donc pas d'événement où écrire son créateur ou sa date. Les pertes le
  déclarent : la date en RDF et en Linked Art pour 300 notices sur 300,
  `dc:creator` en RDF (1 087 valeurs).
- **Sujets en DC (BnF 46 à 49 %).** En INTERMARC, sur 1 499 valeurs
  cherchées dans `dc:subject`, 297 sont écrites ailleurs dans la sortie et
  456 n'y sont pas, déclarées perdues. Dans un échantillon, ce sont des
  termes de genre et de forme (« périodique », « opéras », « messes
  (musique) »). L'UNIMARC montre le même profil. Ce compte n'a pas été
  ventilé plus avant.
- **Date UNIMARC en DC, MODS et MARC21 (68 %).** Sur 1 686 dates, 345 ne
  sont pas dans la sortie et 169 y sont hors de leur place. La date codée
  (100 `$a`) n'est pas lue vers ces cibles (déclarée, 300 notices sur
  300). Que cela explique tout l'écart n'est pas vérifié.

## 5. Pertes

Sur 300 notices par corpus, `losses.clj`. La rétention brute est le
rapport des valeurs présentes aux valeurs vérifiées ; la descriptive le
même rapport sans les champs de notice (ADR 0091). Les pertes de la lecture
(`:ingest-lost`) ne sont pas comptées. L'historique depuis V7 est dans
`docs/eval/v7-pertes-2026-12.md`.

| Corpus | MARC21 | MODS | DC | RDF | Linked Art |
|---|---|---|---|---|---|
| DNB MARC21 | 0,586 / 0,679 | 0,496 / 0,600 | 0,437 / 0,524 | 0,544 / 0,647 | 0,431 / 0,517 |
| BnF INTERMARC | 0,487 / 0,514 | 0,414 / 0,423 | 0,382 / 0,383 | 0,494 / 0,519 | 0,434 / 0,448 |
| BnF UNIMARC | 0,382 / 0,424 | 0,358 / 0,395 | 0,272 / 0,289 | 0,354 / 0,400 | 0,279 / 0,298 |
| LoC MARC21 | 0,421 / 0,558 | 0,401 / 0,541 | 0,331 / 0,443 | 0,421 / 0,565 | 0,330 / 0,442 |
| LoC MODS | 0,000 | 0,987 | 0,822 | 0,823 | 0,728 |
| HAL DC | 0,000 | 0,866 | 1,000 | 0,546 | 0,639 |
| IIIF | 0,000 | 0,709 | 0,713 | 0,270 | 0,721 |
| Städel LIDO | — | — | 0,042 / 0,043 | 0,472 / 0,482 | 0,667 / 0,678 |
| museum-digital LIDO | — | — | 0,068 / 0,073 | 0,226 / 0,241 | 0,241 / 0,259 |
| YCBA LIDO | — | — | 0,077 / 0,080 | 0,383 / 0,395 | 0,382 / 0,386 |
| BnF INTERMARC autorités | — | — | — | 0,000 | — |

Brute / descriptive ; une seule valeur quand la source n'a pas de champs
de notice. « — » : la cible refuse la notice (un objet LIDO n'est pas une
notice MARC21 ou MODS ; une autorité n'est la description de rien). RDF :
N-Triples ; Turtle et JSON-LD ont la même rétention au résumé de campagne.

Ce qui reste perdu est déclaré. Comme en V7, le gros des pertes MARC est non lu :
publication et description matérielle, types RDA, classifications, données
codées. En LIDO, le DC ne peut dire presque rien d'un objet de musée ;
Linked Art en garde le plus. Ces lectures nouvelles vont après la V1
(lots L4 à L9 de `docs/cleanup/losses-2026-12-22.md`), chacune sous la
même règle : elle n'entre que si les invariants, le croisement V4 et les
oracles V5 restent à zéro erreur.

## 6. Conclusion

Sur 14 439 notices et 175 907 couples notice × cible : aucune erreur
d'invariant, aucune erreur d'export, tous les verdicts fidèles, toutes les
mutations signalées, et aucun fait *palomar-only* face aux conversions des
institutions. Dans le périmètre de l'ADR 0079 et sur les champs qu'un
oracle couvre, la V1 concorde avec la conversion de l'institution. Elle
perd encore beaucoup, mais ce qu'elle perd est déclaré.
