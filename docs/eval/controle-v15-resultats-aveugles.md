# Lot de contrôle V15 : résultats à l'aveugle

Date : 2026-12-31. Code mesuré : la branche à b762bd6, dont le code est
celui de `main` à 20c9024 (PR 171 : ADR 0165 à 0167, les corrections de
la revue indépendante de la note V14,
`docs/eval/revue-independante-v1-v14-2026-12.md`), sans modification
locale. Lot : `docs/eval/controle-v15-manifeste.json`, figé le 2026-12-31
à 17:58:03 UTC.

Ce document consigne ce que la campagne et la batterie d'oracles ont
mesuré sur ce lot, avant que la moindre notice en soit lue. Il est écrit
tel quel et n'est pas révisé ensuite. Le lot V14 ayant été consulté pour
corriger le code, il est devenu une donnée de développement (arbitrage du
2026-12-26, point 6) ; le lot V15 a été tiré après, pour mesurer le code
corrigé sur des notices que personne n'a lues.

## Le lot

Onze sources, 300 tirages chacune (graines 20300301 à 20300311), les
mêmes que pour les lots V13 et V14 : LoC MARC21, DNB MARC21, BnF
INTERMARC, BnF UNIMARC, DNB MODS, DNB Dublin Core, HAL DC, IIIF
Presentation 3 de la Wellcome Collection, Städel LIDO, museum-digital
LIDO, YCBA LIDO. Les méthodes de tirage sont celles du lot V14, et ses
biais aussi (voir `docs/eval/controle-v14-resultats-aveugles.md`) ; les
comptes par année et les listes d'identifiants sont ceux du lot V14.

Un redémarrage du conteneur a interrompu quatre tirages (BnF INTERMARC,
BnF UNIMARC, DNB DC, YCBA). Leurs pages partielles ont été supprimées sans
être lues et les quatre tirages refaits en entier avec les mêmes graines.
La BnF n'a cette fois refusé aucune requête ; le IIIF a sauté deux
tirages, remplacés par un nouveau tirage au hasard.

Recoupement avec toutes les données de développement : corpus, oracles,
lots V9 à V14 et leurs vérifications, `test/fixtures`, soit 81 905
identifiants dans 24 ensembles. 57 pages ont été écartées
(`docs/eval/controle-v15-exclusions.json`) : 4 BnF UNIMARC, 1 DNB DC,
4 DNB MARC21, 6 DNB MODS, 1 IIIF, 30 Städel et 11 YCBA. Le lot compte
3 243 notices.

Les conversions des institutions ont été moissonnées avant toute lecture
(`target/control-v15-oracle`), toutes avec un code de sortie 0 : BnF 596
identifiants (les deux lots), DNB 889, LoC et HAL 300 chacun,
museum-digital 300, Städel 270, YCBA 289. La moisson de la BnF a dû
reprendre 4 requêtes.

## Campagne (`dev/campaign/final.sh target/control-v15 target/campaign/v15c 300`)

La campagne a atteint la limite de deux heures d'une tâche de fond pendant
l'exécution sur le YCBA, la dernière source ; la sortie partielle de cette
exécution a été supprimée et la campagne relancée, qui a repris les étapes
non faites. Statut final : `campaign done`, code de sortie 0, aucune étape
en échec.

| Source | Notices | Sorties fidèles | Refusées (vides) | Signalées |
|---|---|---|---|---|
| BnF INTERMARC | 300 | 3 517 | 383 | 0 |
| BnF UNIMARC | 296 | 3 552 | 296 | 0 |
| DNB DC | 299 | 3 289 | 598 | 0 |
| DNB MARC21 | 296 | 3 552 | 296 | 0 |
| DNB MODS | 294 | 3 233 | 588 | 1 |
| HAL DC | 300 | 3 300 | 600 | 0 |
| IIIF Wellcome | 299 | 3 582 | 305 | 0 |
| LoC MARC21 | 300 | 3 600 | 300 | 0 |
| museum-digital LIDO | 300 | 3 156 | 144 | 0 |
| Städel LIDO | 270 | 2 970 | 0 | 0 |
| YCBA LIDO | 289 | 3 179 | 0 | 0 |
| **Total** | **3 243** | **36 930** | **3 510** | **1** |

Aucune erreur d'import, d'invariant ni d'export.

La sortie signalée, telle que la campagne la décrit, est la sortie Dublin
Core de la DNB MODS r017724244 : le rôle de la date « 1922 » n'est ni
écrit ni déclaré perdu. C'est la nature des quatre signalements du lot V14.

Mutations : 21 640 altérations appliquées, 21 613 détectées, 27 manquées,
toutes jugées fidèles par l'audit :

- 26 `main-function-dropped` en MARC21 (18 BnF UNIMARC sur 19 appliquées,
  2 DNB sur 2, 6 LoC sur 6). C'est la mutation ajoutée par la PR 171 :
  elle ôte de la sortie MARC21 un `$4` de 100 ou 110 qui n'est ni `aut`
  ni `cre`. L'audit de la sortie MARC21 ne voit pas cette perte.
- 1 `drop-one-type` en Linked Art (YCBA, TMS-17409, 148 détectées sur
  149).

Schéma Linked Art : 1 document BnF INTERMARC sur 300 est refusé, pour
`/part_of/*/type` (cb32125854k), le résidu déclaré de l'ADR 0133. Les 299
documents IIIF sont des `DigitalObject`, pour lesquels le validateur n'a
pas de schéma. Toutes les autres sources sont valides à 100 %.

## Batterie d'oracles (`CONTROL=target/control-v15 CONTROL_ORACLE=target/control-v15-oracle dev/oracle/battery.sh control target/campaign/v15c-oracle`)

Statut : code de sortie 0, aucune comparaison en échec. Les classes et la
borne sont celles du lot V14.

| Source | Notices comparées | En désaccord | dont en erreur | Borne à 95 % |
|---|---|---|---|---|
| DNB MARC21 (MODS, RDF et DC de la DNB) | 296 | 296 | 266 | aucune |
| DNB MODS (MARC21 de la DNB) | 294 | 9 | 0 | aucune |
| DNB DC (MARC21 de la DNB) | 299 | 90 | 0 | aucune |
| LoC | 300 | 114 | 9 | aucune |
| BnF INTERMARC (DC de la BnF) | 596 | 36 | 1 | aucune |
| BnF UNIMARC (DC de la BnF) | 595 | 32 | 1 | aucune |
| HAL | 300 | 1 | 0 | aucune |
| museum-digital | 300 | 0 | 0 | 0,994 % |
| Städel | 270 | 6 | 0 | aucune |
| YCBA | 289 | 0 | 0 | 1,031 % |
| IIIF Wellcome | 299 | 0 | 0 | 0,997 % |

Par comparaison :

| Comparaison | Notices | En erreur | À examiner seulement | Issues des notices en désaccord |
|---|---|---|---|---|
| `dnb-rdf` | 296 | 254 | 42 | palomar-only 254, role-not-in-source 1, sub-part 294, super-part 1 |
| `dnb-mods` (lecture et sortie) | 296 | 220 ; 0 | 0 ; 5 | palomar-only 220, sub-part 5 ; sub-part 5 |
| `dnb-dc` (lecture et sortie) | 296 | 13 | 71 | palomar-only 13, sub-part 71 |
| `dnb-marc-of-mods` (lecture et sortie) | 294 | 0 | 9 | sub-part 9 |
| `dnb-marc-of-dc` | 299 | 0 | 90 | sub-part 90 |
| `loc-mods-of-marc` (lecture ; sortie) | 300 | 7 ; 1 | 26 | palomar-only 7 ; 1, sub-part 26 |
| `loc-marc-of-mods` | 300 | 2 | 87 | palomar-only 2, sub-part 88 |
| `bnf-dc-intermarc` (lecture et sortie) | 596 | 1 | 35 | role 1, sub-part 33, sub-part-of-source 1, super-part 1 |
| `bnf-dc-unimarc` (lecture et sortie) | 595 | 1 | 31 | role 1, sub-part 29, sub-part-of-source 2 |
| `hal` | 300 | 0 | 1 | sub-part 1 |
| `md` | 300 | 0 | 0 | — |
| `staedel-dc` | 270 | 0 | 6 | sub-part 6 |
| `ycba-dc` | 289 | 0 | 0 | — |
| `iiif` | 299 | 0 | 0 | — |

Les erreurs, par nature, telles que la batterie les décrit :

- **Fonction « marc21:<terme> » écrite pour un terme `$e` que Palomar ne
  lit pas** (DNB MARC21 et LoC). Palomar écrit pour l'agent, en plus de
  son code `$4`, une fonction `marc21:verfasser`, `marc21:mitwirkender`
  (DNB) ou `marc21:cast`, `marc21:direction`, `marc21:production`,
  `marc21:issuing body` (LoC), que ni le MODS ni le RDF de l'institution
  ne donnent : 970 valeurs dans 254 notices contre le RDF de la DNB, 220
  contre son MODS ; 16 valeurs dans 6 notices contre le MODS de la LoC
  (lecture). C'est la forme que l'ADR 0166 donne à un terme de fonction
  qui n'est pas dans la table ; aucune de ces erreurs n'apparaît sur le
  lot V14, mesuré avant cet ADR.
- **Genre écrit comme sujet** (DNB MARC21 contre son DC, 13 notices,
  26 valeurs) : « (genre)audio play », « (genre)children's », que le DC de
  la DNB ne donne pas.
- **Rôle** : DNB 911091084, « Solothurner Literaturtage » écrit créateur
  et éditeur, la DNB ne le donne que créateur (RDF) ; BnF 40765373,
  « Manufacture française des pneumatiques Michelin » écrite créatrice, la
  BnF la donne contributrice (DC, les deux lots).
- **Titre en écriture originale seul** (LoC 12387222, 19236467, MARC de la
  LoC contre son MODS) : « 中華大典. 文學典. 宋遼金元文學分典 », que le
  MODS de la LoC ne donne pas sous cette forme.
- **Sujet** (LoC 4069225, lecture et sortie MODS) : « Bible. Pentateuch.
  English--Versions--Tyndale », avec le schéma `lcsh`, que le MODS de la
  LoC ne donne pas sous cette forme.

Les valeurs à examiner sont de la nature de celles du lot V14 : l'identifiant
sans le préfixe de l'institution (RDF de la DNB, 294 ; MARC de la LoC
contre son MODS, 71 ; DC de la DNB, 30 ; MODS de la LoC, 15), le nom sans
la fonction que l'institution y joint (DC de la DNB, 96), le titre sans la
mention de responsabilité ou d'édition (DC de la BnF, 27 et 26 ; DC de la
DNB contre son MARC, 90), le sujet réduit à une subdivision ou plus court
(MARC de la LoC contre son MODS, 19 ; MODS de la LoC, 27), la note plus
courte (LoC, 16).

## Lecture

Le lot V15 met 266 notices DNB MARC21 sur 296 en erreur selon les
oracles, contre une sur le lot V14. Presque toutes tiennent à une seule
cause, la fonction `marc21:<terme>` que l'ADR 0166 introduit pour un terme
`$e` hors de la table, alors que la notice donne déjà le code `$4` de la
même fonction. La correction X2 a donc introduit une régression que ni la
suite de tests ni le rejeu de l'oracle sur les lots V13 et V14 n'ont vue :
ce rejeu portait sur les sorties produites avant la correction. La
mutation ajoutée par la PR 171 montre de son côté un angle mort de l'audit
de la sortie MARC21, la perte d'une fonction de vedette principale.

Ces chiffres ne sont pas encore une erreur avérée de Palomar notice par
notice ; ils se jugent en lisant les notices. Mais la cause de la
première famille est établie par le code seul, sans lecture du lot. Toute
lecture ou correction qui en sortirait fait du lot V15 une donnée de
développement, et un nouveau lot doit être tiré pour mesurer le code
corrigé.

## Rectificatif (2026-12-31, après lecture du lot)

Le texte ci-dessus reste tel qu'il a été écrit à l'aveugle. Sa section
« Lecture » conclut à tort à une régression de Palomar. Après lecture de
notices, les deux familles qui font l'essentiel des 266 notices DNB MARC21
en erreur viennent de l'oracle (`dev/oracle/compare.py`) :

- les fonctions `marc21:<terme>` (« Verfasser », « Mitwirkender ») sont
  écrites dans la notice : Palomar garde le terme tel quel quand il n'est pas
  dans la table (ADR 0166). L'oracle ne lit que les termes de la liste de la
  Library of Congress, et compte les autres comme inventés ;
- l'oracle joint encore les mots-clés répétés d'un 653, que Palomar sépare
  depuis l'ADR 0165.

Les autres erreurs n'ont pas été instruites. L'oracle n'est pas encore
corrigé. Le lot V15 a été lu : il est une donnée de développement, et le code
final devra être mesuré sur un nouveau lot.

L'angle mort de l'audit sur la fonction d'une vedette principale (26
altérations manquées) est traité par l'ADR 0168.
