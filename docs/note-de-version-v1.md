# Palomar V1 — note de version (brouillon)

> **Suspendue le 27/12 : à ne pas publier en l'état.** La revue
> indépendante finale (`docs/eval/revue-independante-v1-finale-2026-12.md`)
> a reproduit des valeurs fausses dans des cibles garanties, que ni l'audit
> ni l'oracle ne voient : noms de personne réduits à leur élément d'entrée,
> sujets nom/titre typés personne ou collectivité, liens MODS vers une table
> des matières écrits comme objet numérique, identifiants MODS invalides,
> dates MODS qualifiées écrites fermes, formules « sans date » écrites comme
> intervalles. Elle montre aussi que plusieurs phrases ci-dessous promettent
> plus que ce qui est mesuré (lecture comparée et non sortie pour HAL et les
> musées, règle de trois et non borne exacte, audit confronté à la lecture
> de Palomar et non à la notice). La note sera réécrite après correction.

Brouillon, à publier avec la V1 si l'utilisateur la valide. Aucune version
n'est encore étiquetée. Les chiffres viennent de la campagne finale du
27/12/2026 (`docs/eval/v10-campagne-finale-2026-12.md`), faite sur `main`
à 82caaf9.

## Ce que la V1 promet

Palomar convertit des notices de bibliothèque et de musée d'un format à
l'autre en passant par un socle commun. Dans son périmètre, la V1 vise
deux choses. Elle n'écrit pas de valeur fausse : altérée, prise au mauvais
champ, attribuée à la mauvaise entité ou au mauvais rôle, inventée, ou
dans une sortie invalide. Ce qu'elle n'écrit pas, elle le déclare perdu
au lieu de le taire. Quand la source ne dit pas une chose (l'espèce d'un
agent, la nature d'une date, l'indicateur d'une zone), Palomar ne la
devine pas : il l'écrit de façon moins précise, la déclare perdue, ou
refuse la notice pour cette cible.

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
Deux notices différentes sous un même identifiant ne sont jamais
publiées, avec ou sans `--guard`.

## Sur quoi repose la promesse

Aucune personne n'a vérifié ces sorties à la main. Elles sont mesurées par
quatre instruments : un audit qui relit chaque sortie et la confronte à
la notice, des invariants de sortie (caractères, normalisation, schéma),
des altérations volontaires que l'audit doit signaler, et la comparaison
avec la conversion que l'institution publie elle-même de ses notices (la
DNB, la Library of Congress, la BnF, HAL, Yale, le Städel et
museum-digital). Les sorties de Palomar **concordent avec la conversion
de l'institution** dans la mesure qui suit, et dans celle-là seulement.

**Sur les corpus de mise au point** (16 308 notices, onze corpus, treize
cibles) : aucune erreur d'invariant ni d'export, aucune sortie jugée non
fidèle par l'audit, 20 551 altérations signalées sur 20 555. Une seule
notice est en désaccord avec la conversion de son institution : un
graveur que Palomar écrit créateur en Dublin Core et que la BnF écrit ici
contributeur (voir les limites).

**Sur un lot de contrôle** de 2 083 notices tirées au hasard dans sept
sources, sans recouvrement avec les données de mise au point, figées
avant mesure et mesurées sans avoir été lues : une sortie signalée sur
25 311, deux notices en désaccord avec l'institution, deux altérations
manquées. Lues ensuite, aucune n'est une valeur fausse de Palomar : un
faux positif de l'audit, une lecture incomplète de l'oracle, et le même
cas de créateur en Dublin Core.

Sans désaccord parmi *n* notices d'une source, la part des notices qui
porteraient une erreur visible des instruments est bornée, à 95 %, par la
borne binomiale exacte. Sur le lot de contrôle, elle est d'environ 1 %
par source (DNB, HAL, museum-digital, Städel, YCBA). Pour la LoC et la
BnF, qui ont chacune une notice en désaccord, aucune borne n'est donnée.
Sur les corpus de mise au point, qui ont servi à corriger Palomar, elle va
de 0,04 % (MARC21) à 1 % (YCBA) ; elle y dit qu'il ne reste pas d'erreur
connue, non ce que Palomar ferait de notices inconnues.

## Limites

- La comparaison dit concordance, non exactitude : une erreur que Palomar
  ferait comme l'institution lui échappe. Elle ne vaut que pour des
  notices semblables à celles qui ont été tirées : les catalogues SRU ne
  laissent atteindre qu'une partie de leurs notices (2 % à la DNB, 12 % à
  la BnF, 20 % à la LoC), et les notices sans date ou d'avant 1600 n'ont
  pas pu être tirées.
- Elle ne vaut que pour les champs qu'une institution publie. Ne sont pas
  comparés : les qualificatifs de sujet hors du schéma de la LoC ; les
  droits, sauf en IIIF ; les fonctions des agents à la BnF ; les objets
  numériques de la DNB, de la BnF en UNIMARC, du Städel et du YCBA ; les
  notes et titres uniformes de la DNB, le titre uniforme UNIMARC ; les
  agents et dates du YCBA ; les sujets de la DNB ; en IIIF, les langues,
  l'étiquette de la mention requise et l'identifiant du fournisseur ; les
  cibles de graphe et Linked Art. Ces champs restent sous l'audit, les
  altérations et les invariants, sans plus.
- En Dublin Core, un nom de zone principale est écrit `dc:creator` même
  quand sa fonction codée dit graveur ou illustrateur. La BnF fait de même
  dans 2 015 cas sur 2 039, mais pas toujours.
- Une Œuvre écrite sous `part_of` en Linked Art n'est pas admise par le
  schéma publié (11 sorties BnF INTERMARC sur 2 000).
- L'audit ne voit pas sous quelle relation Linked Art écrit une valeur :
  il peut manquer un énoncé retiré quand la valeur reste écrite ailleurs.
  Il peut aussi mettre en quarantaine une notice juste dont l'inscription
  répète le titre.
- Les notices d'autorité INTERMARC sont lues mais n'ont pas d'oracle ;
  aucune cible bibliographique ne les écrit.
- Les manifestes IIIF de Présentation 2 ne sont pas lus ; 39 manifestes
  seulement ont été mesurés, sans borne.
- Les tables de mots (rôles, types d'événement, vocabulaires,
  qualificatifs d'attribution) restent heuristiques. Un mot inconnu donne
  une proposition ou une perte signalée, jamais un fait.

## Ce qui reste perdu

La V1 perd encore beaucoup, et le déclare. Sur 300 notices par corpus, la
rétention descriptive va de 0,04 (LIDO vers DC) à 1,00 (DC vers DC). Elle
est de 0,29 à 0,68 pour les notices MARC vers leurs cibles.

- **La moitié des notices BnF INTERMARC n'ont pas de notice MARC21** :
  images fixes et musique notée. Le guide INTERMARC ne dit pas si l'image
  est projetable, ni si la musique est imprimée ou manuscrite, ce que
  MARC21 exige. Palomar n'écrit pas ces notices plutôt que de deviner.
- MODS, Dublin Core et IIIF ne donnent pas de notice MARC21, faute de type
  de notice.
- Un acteur de musée dont la source ne dit pas s'il est une personne ou
  une collectivité n'est pas écrit en Linked Art, qui demande l'un ou
  l'autre ; un nom MODS sans rôle n'y est pas écrit créateur.
- En RDF et Linked Art, l'auteur n'est écrit créateur de l'Œuvre que si la
  notice affirme l'Œuvre (un texte traduit ne fait que la proposer). Une
  source Dublin Core n'a pas de règle de création.
- Ne sont pas encore lus en MARC : la publication et la description
  matérielle, les types RDA, les classifications et les données codées.
  Ces lectures viendront après la V1, chacune sous les mêmes contrôles.
