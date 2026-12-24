# Palomar V1 — note de version (brouillon)

> **Suspendue le 24/12 : à ne pas publier en l'état.** Une revue
> indépendante (`docs/eval/revue-independante-v1-2026-12.md`) a trouvé des
> valeurs fausses dans les cibles graphe (collectivités écrites comme
> personnes, « S. l. » écrit comme un lieu) et montre que la borne ci-dessous
> mesure la lecture, pas les sorties, et ne voit ni les rôles ni les champs
> déplacés. La section « Sur quoi repose la promesse » sera réécrite.

Brouillon, à publier avec la V1. Aucune version n'est encore étiquetée.
Les chiffres viennent de la campagne finale du 24/12/2026
(`docs/eval/v8-campagne-finale-2026-12.md`).

## Ce que la V1 promet

Palomar convertit des notices de bibliothèque et de musée d'un format à
l'autre en passant par un socle commun. La V1 promet deux choses dans son
périmètre. Elle n'écrit pas de valeur fausse : altérée, prise au mauvais
champ, attribuée à la mauvaise entité, inventée, ou dans une sortie
invalide. Et ce qu'elle n'écrit pas, elle le déclare perdu, au lieu de le
taire.

**Sources garanties** : MARC21, UNIMARC, INTERMARC (notices
bibliographiques), MODS, Dublin Core, LIDO, IIIF Présentation 3, et
OAI-PMH quand son format est l'un d'eux.

**Cibles garanties** : MARC21, MODS, Dublin Core, IIIF, N-Triples, Turtle,
JSON-LD, N-Quads, TriG, PROV-O, CIDOC CRM (avec et sans la vue LRMoo),
Linked Art.

Le reste est expérimental (EAD, EAC-CPF, INTERMARC-NG, cibles archives,
autorité, objet, EDN) : testé sur fixtures, sans garantie. `palomar
formats` donne les listes ; une conversion hors périmètre l'annonce, et
le manifeste l'inscrit. `convert --guard` audite chaque notice et met en
quarantaine, avec ses raisons, toute notice signalée ou hors périmètre.

## Sur quoi repose la promesse

Les sorties de Palomar **concordent avec la conversion de
l'institution** : la DNB, la Library of Congress, la BnF, HAL, Yale (YCBA),
le Städel et museum-digital publient elles-mêmes leurs notices sous
d'autres formes. Chaque notice lue par Palomar a été comparée, fait par
fait, à cette conversion. Sur toutes les comparaisons, aucun fait de
Palomar n'est absent à la fois de la conversion de l'institution et de la
source. Aucune personne n'a vérifié ces sorties à la main.

Sans désaccord parmi *n* notices comparées, la part des notices qui
porteraient une erreur est bornée à 3/*n*, à 95 % de confiance :

| Format source | Notices comparées | Borne |
|---|---:|---:|
| MARC21 (DNB, LoC) | 6 891 | 0,044 % |
| INTERMARC (BnF) | 6 015 | 0,050 % |
| UNIMARC (BnF) | 5 964 | 0,050 % |
| LIDO (museum-digital, Städel, YCBA) | 4 265 | 0,070 % |
| Dublin Core (HAL) | 2 996 | 0,10 % |
| MODS (LoC) | 1 500 | 0,20 % |
| IIIF Présentation 3 | 39 | 7,7 %, relecture du JSON seulement |

S'y ajoutent, sur 14 439 notices et leurs treize cibles, aucune erreur
d'invariant (caractère de contrôle, texte hors NFC, sortie invalide au
schéma) et aucun verdict d'audit infidèle. Les 19 521 altérations
volontaires de sorties ont toutes été signalées par l'audit.

## Limites

- La borne dit concordance, pas exactitude : une erreur que Palomar
  ferait comme l'institution lui échappe. Elle ne vaut que pour des
  notices semblables à celles des corpus.
- Elle ne vaut que pour les champs qu'une institution publie. Ne sont pas
  bornés : les qualificatifs de sujet hors du schéma de la LoC
  (identifiant, subdivision, source) ; les droits, sauf en IIIF ; les
  fonctions des agents à la BnF ; les objets numériques de la DNB, de la
  BnF en UNIMARC, du Städel et du YCBA ; les notes et titres uniformes de
  la DNB, le titre uniforme UNIMARC ; les agents et dates du YCBA ; les
  sujets de la DNB ; en IIIF, les langues, l'étiquette de la mention
  requise et l'identifiant du fournisseur. Ces champs restent sous l'audit
  et les invariants, sans plus.
- Les notices d'autorité INTERMARC sont lues mais n'ont pas d'oracle. Aucune
  cible bibliographique ne les écrit.
- Les manifestes IIIF de Présentation 2 ne sont pas lus.
- Les tables de mots (rôles, types d'événement, vocabulaires) restent
  heuristiques. Un mot inconnu donne une proposition ou une perte signalée,
  jamais un fait.

## Ce qui reste perdu

La V1 perd encore beaucoup, et le déclare. Sur 300 notices par corpus, la
rétention descriptive va de 0,04 (LIDO vers DC) à 1,00 (DC vers DC). Elle
est de 0,29 à 0,68 pour les notices MARC vers leurs cibles. Les pertes les
plus grandes sont les suivantes.

- **La moitié des notices BnF INTERMARC n'ont pas de notice MARC21** :
  images fixes et musique notée. Le guide INTERMARC ne dit pas si l'image
  est projetable, ni si la musique est imprimée ou manuscrite, ce que
  MARC21 exige. Palomar n'écrit pas ces notices plutôt
  que de deviner.
- MODS, Dublin Core et IIIF ne donnent pas de notice MARC21, faute de type
  de notice.
- En RDF et Linked Art, l'auteur n'est écrit créateur de l'Œuvre que si la
  notice affirme l'Œuvre (un texte traduit ne fait que la proposer). Une
  source Dublin Core n'a pas de règle de création.
- Ne sont pas encore lus en MARC : la publication et la description
  matérielle, les types RDA, les classifications et les données codées.
  Ces lectures viendront après la V1, chacune sous les mêmes contrôles.
