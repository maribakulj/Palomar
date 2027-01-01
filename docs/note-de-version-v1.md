# Palomar V1 — note de version (brouillon)

Brouillon, à publier avec la V1 si l'utilisateur la valide. Aucune version
n'est étiquetée. Les chiffres viennent du lot de contrôle V14, mesuré à
l'aveugle le 31/12/2026 sur le code de `main` à 5b29172
(`docs/eval/controle-v14-resultats-aveugles.md`). Ce lot n'a pas encore
été instruit : deux notices que l'oracle met en erreur, quatre sorties
signalées et une altération manquée n'ont pas été lues. Cette note ne dit
donc ni qu'elles sont fausses, ni qu'elles ne le sont pas. Une revue
indépendante est demandée sur cette version de la note.

## Ce que la V1 vise

Palomar convertit des notices de bibliothèque et de musée d'un format à
l'autre en passant par un socle commun. Dans son périmètre, la V1 suit
deux règles. Elle n'écrit pas de valeur que la notice ne dit pas : altérée,
prise au mauvais champ, attribuée à la mauvaise entité ou au mauvais rôle,
inventée. Ce qu'elle n'écrit pas, elle le déclare perdu au lieu de le
taire. Quand la source ne dit pas une chose, comme l'espèce d'un agent, la
nature d'une date ou la forme d'un nom, la règle est de ne pas la deviner :
Palomar l'écrit de façon moins précise, la déclare perdue, ou refuse la
notice pour cette cible. Ce sont des règles de conception, mesurées par les
instruments décrits plus bas, et non une garantie que chaque sortie les
respecte.

Les écarts à ces règles que les revues et les lots ont trouvés sont
corrigés. Le lot V13 mesurait le code d'avant ses corrections et y a
trouvé cinq natures de valeurs fausses : parties d'un titre écrites dans
le désordre (ADR 0160), éditeur Linked Art typé ou nommé sous un nom qui
désigne aussi un autre agent (0161), titre MODS sans sa partie (0162),
rôle créateur écrit en DC et MODS pour une zone principale dont aucune
fonction n'est d'auteur (0163), nom de réunion MARC 21 réduit à son `$a`
(0164). Avant lui, la revue finale du 30/12 en avait trouvé d'autres,
corrigées par les ADR 0147 à 0159. Ce qu'une version antérieure devinait
ne l'est plus : l'espèce d'un sujet nom/titre (0148), la nature image d'un
lien MODS et la certitude d'une date qualifiée (0149), le type d'un
identifiant, dont « System-Assigned Number » pour un ISBN (0152). L'espèce
d'un agent est celle que dit son champ (MARC 100 ou 110, MODS `@type`,
LIDO `actor/@type`), et aucune autre. Restent heuristiques les tables de
mots : rôles, types d'événement, vocabulaires, qualificatifs
d'attribution. Un mot inconnu y donne une proposition ou une perte
déclarée, jamais un fait.

**Sources garanties** : MARC21, UNIMARC, INTERMARC (notices
bibliographiques), MODS, Dublin Core, LIDO, IIIF Présentation 3, et
OAI-PMH quand son format est l'un d'eux.

**Cibles garanties** : MARC21, MODS, Dublin Core, IIIF, N-Triples, Turtle,
JSON-LD, N-Quads, TriG, PROV-O, CIDOC CRM (avec et sans la vue LRMoo),
Linked Art.

L'écriture d'un manifeste IIIF n'est garantie que depuis un manifeste IIIF.
Le reste est expérimental (EAD, EAC-CPF, INTERMARC-NG, cibles archives,
autorité, objet, EDN) : testé sur fixtures, sans garantie. `palomar
formats` donne les listes ; une conversion hors périmètre l'annonce, et le
manifeste l'inscrit. `convert --guard` audite chaque notice et met en
quarantaine, avec ses raisons, toute notice signalée ou hors périmètre.
Deux notices différentes sous un même identifiant ne sont jamais
publiées, avec ou sans `--guard`.

## Comment c'est mesuré

Aucune personne n'a vérifié ces sorties à la main. Quatre instruments les
mesurent, chacun avec ses limites.

**L'audit** relit chaque sortie et la confronte à la lecture que Palomar
fait de la notice, pas à la notice elle-même. Une erreur de lecture que
toutes les sorties répètent lui échappe donc par construction. Les
altérations de lecture le montrent (ADR 0157) : l'audit voit un nom de
personne réduit à son élément d'entrée, mais pas un sujet lu d'une autre
espèce, un qualificatif de date retiré ni un lien de partie lu comme
l'objet. Seul l'oracle peut voir ceux-là.

**Les invariants de sortie** vérifient la syntaxe, non le sens : caractères
de contrôle, normalisation NFC, MARCXML contre le schéma MARC 21 slim, MODS
contre MODS 3.7, Dublin Core limité aux quinze éléments, RDF analysé par
Jena, IIIF et Linked Art comme documents JSON munis de leur contexte, d'un
`id` et d'un `type`. Une sortie valide pour son schéma peut rester
invalide au sens du format, comme un indicateur MARC 21 blanc là où MARC 21
demande une valeur. Le schéma Linked Art publié est vérifié à part.

**Les altérations volontaires** (mutations) faussent une sortie de façon
connue, et l'audit doit la signaler.

**L'oracle** compare la lecture de Palomar, et pour certaines sources ses
sorties, à la conversion que l'institution publie de la même notice. Ce
qu'il compare dépend de la source :

| Source | Comparé | À quoi | Champs |
|---|---|---|---|
| DNB MARC21 | lecture ; sorties DC et MODS | MODS, RDF et DC de la DNB | agents, fonctions, dates, identifiants, titres ; sujets jamais confirmés |
| DNB MODS | lecture ; sortie MODS | MARC21 de la DNB | agents, fonctions, dates, identifiants, titres, objets numériques |
| DNB DC | lecture | MARC21 de la DNB | agents, dates, identifiants, titres, notes ; sujets jamais confirmés |
| LoC MARC21 | lecture ; sortie MODS | MODS de la LoC | agents, fonctions, dates, identifiants, notes, sujets et leur vocabulaire, titres, titres uniformes |
| LoC MODS | lecture | MARC de la LoC | les mêmes |
| BnF INTERMARC, UNIMARC | lecture ; sortie DC | DC de la BnF | agents et leur rôle, dates, identifiants, sujets, titres (UNIMARC : notes) |
| HAL | lecture | API de HAL | agents, dates, identifiants, langues, notes, relations, sujets, titres |
| museum-digital | lecture | API de museum-digital | agents, dates, objets numériques, identifiants, notes, titres |
| Städel | lecture | DC OAI du Städel | agents, dates, identifiants, titres |
| YCBA | lecture | DC OAI du YCBA | identifiants et titres seulement |
| IIIF Wellcome | lecture | seconde lecture du manifeste par l'oracle, faute de conversion de l'institution | agents, objets numériques, identifiants, notes, droits, titres |

Pour HAL, museum-digital, le Städel, le YCBA et le IIIF, c'est donc la
lecture qui est comparée, non une sortie. Aucune cible de graphe (RDF,
CIDOC CRM, PROV-O) ni Linked Art n'est comparée à une conversion
d'institution : ces cibles restent sous l'audit, les invariants et les
altérations, sans plus.

L'oracle range chaque valeur en cinq classes. Une valeur est exacte ; ou
moins précise, sans rien de contraire (contributeur pour créateur, rôle que
l'institution ne dit pas, nom sans les dates ou la forme développée que
l'institution y joint) ; ou perdue (ce que l'institution dit et Palomar
non) ; ou en erreur (Palomar seul, rôle autre, champ autre) ; ou à
examiner, quand l'une des deux valeurs est une partie stricte de l'autre.
Certaines différences sont expliquées par une relecture de la source que
l'oracle fait selon le standard, et ne comptent pas comme désaccords : une
valeur telle que le champ de la source la donne entière ; une valeur que
l'institution écrit plus courte que ce champ ; un agent que la DNB ne
nomme que par son identifiant GND ; le rôle que la source code quand
l'institution en écrit un autre ; une composition d'un champ unique sans
oracle (ADR 0078). Du côté de l'institution, une valeur que la source ne
contient pas ne compte pas comme perte de Palomar. Ces excuses sont écrites
dans `dev/oracle/compare.py` par le même projet que Palomar.

Une notice est en désaccord quand elle a au moins une valeur en erreur ou à
examiner. Pour une source sans aucune notice en désaccord parmi *n*, la
part des notices que l'oracle classerait en désaccord, après ces excuses,
est bornée à 95 % par 1 − 0,05^(1/*n*) (borne binomiale exacte unilatérale).
Elle ne dit rien des champs que l'oracle ne compare pas, ni de ce que les
autres instruments voient.

## Ce que le lot V14 a mesuré

3 263 notices de onze sources, tirées au hasard, recoupées avec toutes les
données de mise au point (37 pages écartées), figées et mesurées sans
avoir été lues, avec le code corrigé.

La campagne a écrit 40 675 sorties : 37 158 jugées fidèles par l'audit,
3 513 refusées (vides), 4 signalées. Aucune erreur d'import, d'invariant
ni d'export. Les quatre signalements sont de même nature, déjà vue sur le
lot V13 et laissée comme signalement conservateur : une sortie Dublin Core
de la DNB MODS dont l'audit ne trouve le rôle d'une date ni écrit ni
déclaré perdu. Les sorties fidèles ne sont pas 37 158 vérifications
indépendantes : sept cibles de graphe (CIDOC CRM avec et sans LRMoo,
N-Triples, Turtle, JSON-LD, N-Quads, TriG) écrivent pour l'essentiel les
mêmes énoncés dans des syntaxes différentes.

21 152 altérations sur 21 153 ont été signalées. La manquée (HAL, N-Triples,
inversion d'une réalisation) ne l'est pas par un jugement : l'audit a levé
une exception sur la sortie altérée. Le schéma Linked Art refuse deux
documents BnF INTERMARC sur 298, pour une Œuvre écrite sous `part_of`
(résidu déclaré, ADR 0133). Les 300 documents IIIF n'ont pas de schéma
publié qui permette de les vérifier.

L'oracle met deux notices en erreur. Pour la DNB 368845389, Palomar écrit
en Dublin Core l'agent « International Congress on X-Ray Optics and
Microanalysis », que le Dublin Core de la DNB ne donne pas. Pour la LoC
19031896, Palomar écrit en MODS le code de fonction `aut` pour une
réunion, que le MODS de la LoC ne donne pas. Il met de plus des centaines
de notices à examiner :

| Source | Notices comparées | En désaccord | dont en erreur | Borne à 95 % |
|---|---|---|---|---|
| DNB MARC21 | 298 | 296 | 1 | aucune |
| DNB MODS | 298 | 5 | 0 | aucune |
| DNB DC | 299 | 104 | 0 | aucune |
| LoC | 299 | 96 | 1 | aucune |
| BnF INTERMARC | 450 | 40 | 0 | aucune |
| BnF UNIMARC | 449 | 37 | 0 | aucune |
| HAL | 300 | 3 | 0 | aucune |
| museum-digital | 300 | 1 | 0 | aucune |
| Städel | 279 | 7 | 0 | aucune |
| YCBA | 293 | 0 | 0 | 1,017 % (identifiants et titres lus) |
| IIIF Wellcome | 300 | 0 | 0 | 0,994 % (lecture, contre une seconde lecture) |

La plupart des valeurs à examiner ressemblent aux conventions
d'institution relevées en lisant le lot V13 : identifiant sans le préfixe
de l'institution (« (DE-101) » dans 294 notices RDF de la DNB, « (OCoLC) »
à la LoC) ; nom sans la fonction que l'institution y joint (« [Verfasser »
au DC de la DNB) ; titre sans la mention d'édition (DC de la BnF) ou
réduit au titre propre de sa partie (DC de la DNB). Tant qu'elles ne sont
pas lues, ce ne sont ni des erreurs ni des absences d'erreur, et elles
empêchent toute borne pour neuf sources sur onze.

Les lots V9 à V14 ont été mesurés par des instruments modifiés d'un lot à
l'autre, sur du code corrigé entre deux lots. On n'en tire aucune
tendance.

## Limites

**Concordance, non exactitude.** La comparaison dit si Palomar concorde
avec la conversion de l'institution. Une erreur que Palomar ferait comme
l'institution lui échappe.

**Population atteignable.** Les taux ne valent que pour des notices
semblables à celles qu'on peut tirer. Les catalogues SRU ne servent que les
premières notices d'une requête : le tirage atteint 19,7 % des notices
datées de 1600 à 2025 de la LoC, 2,1 % de la DNB et 12,2 % de la BnF, dans
un ordre que le serveur ne documente pas. Les notices sans date indexée ou
d'avant 1600 ne sont jamais tirées, ni les œuvres sans date de la Wellcome.
La DNB DC est tirée par jour sans pondération, dans la première page du
jour. La BnF a limité le débit : plus d'un tirage BnF sur deux a été
refait.

**Notices de la DNB.** Les lots DNB MARC21, MODS et DC sont trois tirages
distincts, et non trois représentations d'une même notice. Le compte de
301 notices DNB du lot V12 venait d'une recherche SRU par numéro qui rend
aussi la notice portant ce numéro comme ancien numéro. La conversion de
contrôle est depuis lue par le numéro de la notice tirée.

**Rôle en Dublin Core.** Une zone principale est écrite `dc:creator` quand
une de ses fonctions est d'auteur ou quand elle n'en code aucune, et
`dc:contributor` autrement (ADR 0119, 0153). La BnF écrit tantôt créateur,
tantôt contributeur un graveur ou un illustrateur de zone principale.

**Contributeurs HAL.** HAL met dans `dc:contributor` des structures
d'affiliation, des financements et des personnes, sans les distinguer
(mesuré sur le lot V12 : 83 structures, 21 financements, 74 personnes sur
832). Palomar les écrit comme HAL les dit, contributeurs sans espèce, jamais
comme personnes.

**Indicateurs MARC 21.** La forme d'un nom de personne est écrite quand la
source permet de l'établir. Sinon, le nom va en 720 de son espèce, déclarée
(ADR 0159). Restent blancs et déclarés le premier indicateur des 600 et 610
dont la forme ne s'établit pas (quelques-uns sur 300 notices UNIMARC et 300
INTERMARC), et celui de la vedette d'autorité EAC-CPF, hors périmètre.

**Années avant l'ère.** museum-digital numérote les années historiquement.
Linked Art n'écrit pour elles aucune borne, déclarée perdue, et garde la
date affichée (ADR 0156).

**Identifiant d'une notice de la BnF.** L'ARK de la notice reste un
identifiant de l'entité. Aucun énoncé de Palomar n'est publié sous l'IRI de
data.bnf.fr, qui désigne un concept et non la ressource (ADR 0158).

**Linked Art.** Une Œuvre écrite sous `part_of` n'est pas admise par le
schéma publié (2 documents BnF INTERMARC sur 298). L'audit ne voit pas sous
quelle relation Linked Art écrit une valeur : il peut manquer un énoncé
retiré quand la valeur reste écrite ailleurs.

**Signalements conservateurs.** L'audit signale des sorties qui, sur le lot
V13, se sont révélées justes : le rôle créateur d'une subdivision de
collectivité UNIMARC (« Parti communiste français. Fédération ») et le
rôle d'une date MODS en Dublin Core. Avec `--guard`, ces notices sont mises
en quarantaine à tort.

**Autorités et IIIF 2.** Les notices d'autorité INTERMARC sont lues mais
n'ont pas d'oracle ; aucune cible bibliographique ne les écrit. Les
manifestes IIIF de Présentation 2 ne sont pas lus.

**Champs non comparés.** Ceux que le tableau de l'oracle ne nomme pas, et
les sujets de la DNB, que l'oracle ne confirme jamais. Ils restent sous
l'audit, les altérations et les invariants.

## Ce qui reste perdu

La V1 perd encore beaucoup, et le déclare. Sur le lot V14, la rétention
descriptive va de 0,25 (BnF UNIMARC vers DC) à 0,58 (LoC vers N-Quads et
TriG) pour les notices MARC vers leurs cibles. Elle est de 0,06 à 0,09 de
LIDO vers DC, de 0,91 à 0,95 de DC vers DC, et de 0,93 de IIIF vers IIIF.

82 notices BnF INTERMARC sur 298 n'ont pas de notice MARC21 : images fixes
et musique notée. Le guide INTERMARC ne dit pas si l'image est projetable,
ni si la musique est imprimée ou manuscrite, ce que MARC21 exige. Palomar
n'écrit pas ces notices plutôt que de deviner. MODS, Dublin Core et IIIF ne
donnent pas de notice MARC21, faute de type de notice.

Un acteur de musée dont la source ne dit pas s'il est une personne ou une
collectivité n'est pas écrit en Linked Art, qui demande l'un ou l'autre.
Un nom MODS sans rôle n'y est pas écrit créateur. Un éditeur n'y est typé
que si son nom ne désigne aucun autre agent de la notice (ADR 0161) ;
sinon, il est écrit comme énoncé.

En RDF et Linked Art, l'auteur n'est écrit créateur de l'Œuvre que si la
notice affirme l'Œuvre ; un texte traduit ne fait que la proposer. Une
source Dublin Core n'a pas de règle de création.

Ne sont pas encore lus en MARC : la publication et la description
matérielle, les types RDA, les classifications et les données codées. Ces
lectures viendront après la V1, chacune sous les mêmes contrôles.
