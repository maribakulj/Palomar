# V4 — Croisements systématiques (décembre 2026)

Le lot V4 du plan `docs/cleanup/v1-2026-12-22.md` demande deux croisements :
chaque valeur lue en INTERMARC comparée à l'UNIMARC de la même notice BnF,
et les sorties MODS et DC de Palomar comparées, notice par notice, à celles
des feuilles de style de la Library of Congress sur tout le corpus LoC.
Critère : aucun désaccord sans explication. Chaque désaccord est classé en
trois cas : une erreur de Palomar (corrigée, avec son ADR), une perte (une
valeur que l'un écrit et l'autre non, déclarée), ou une différence de la
source ou de la feuille de référence elle-même.

## 1. INTERMARC × UNIMARC (BnF)

Outil : `dev/campaign/crosscheck.clj`. Il apparie les notices des deux
corpus BnF par leur ARK et compare leurs faits canoniques `[champ rôle
valeur]`. Une même valeur sous deux rôles est comptée à part.

2 481 notices sont communes aux deux corpus. Avant correction, aucune ne
concordait entièrement ; après les ADR 0083 et 0084, 154 concordent. Le
reste est expliqué ainsi.

**Erreurs trouvées et corrigées.**

- Le nom UNIMARC était tronqué. Palomar lisait 700/701/702 `$a` seul, et
  « Verne » perdait « Jules » ; le `$b` est maintenant joint dans son propre
  champ (ADR 0083). Cela touchait 3 132 valeurs d'agent.
- Les numéros de la notice n'étaient pas lus en UNIMARC (001, 003), alors
  qu'ils l'étaient en INTERMARC (ADR 0083).
- Un terme d'indexation sans type déclaré recevait un type deviné
  (`:topic`). C'est le cas d'UNIMARC 610, d'INTERMARC 619 sans indicateur,
  de MARC21 653 à blanc et de `dc:subject`. Il est maintenant un `:term`
  (ADR 0084).

**Pertes asymétriques, déclarées (reprises en V7).** INTERMARC ne lit pas
encore certains champs que l'UNIMARC de la même notice donne :

| Champ INTERMARC non lu | Équivalent UNIMARC | Valeurs |
|---|---|---|
| 300 | note | 4 031 |
| 700–702 | agents | 1 573 |
| 700–702 | relateurs | 1 897 |
| 856 | objet numérique | 889 |
| 500 | titre uniforme | 377 |

UNIMARC 214 n'est pas lu (576 champs).

**Différences de l'export UNIMARC de la BnF.** Ce ne sont pas des erreurs
de Palomar, qui écrit ce que la source donne.

- La BnF perd le type d'un terme en le convertissant en 610 : 201 sujets
  `:topic`, 103 `:place` et 1 `:person` en INTERMARC deviennent des termes
  en UNIMARC.
- Ses sous-divisions sont défectueuses : `$z " -- "` donne
  « Voyages -- -- », `$3` est collé au texte (« 12215119Parties »), des
  sous-divisions manquent, et certains 610 sont recomposés
  (« Louis (1638-1715roi de France :XIV:+14+) »).
- Elle convertit les codes de fonction INTERMARC 0310 et 0221 en UNIMARC
  440 et 230. Palomar les garde bruts (`intermarc:0310`, 276 relateurs) tant
  que la table n'est pas établie (V7).
- Un nom de famille INTERMARC (100, second indicateur 5) n'a pas de 720
  dans l'export UNIMARC : 62 agents.
- La jonction du titre 200 `$a` diffère (144 et 22 cas).
- 108 notices n'ont pas de 210, donc pas de date, en UNIMARC.
- La source de sujet 619 `$2` est perdue en UNIMARC (137).
- La convention de jonction d'une vedette diffère : « (1679) » contre
  « , 1679 ».

**Point ouvert.** INTERMARC 605 `$t` « La |devineresse » (2 occurrences).
La barre est probablement une marque de non-tri. Palomar l'écrit telle
quelle ; c'est un candidat à la quarantaine de V6, à vérifier dans la
documentation BnF.

## 2. MARC21 → MODS et DC contre les feuilles de style LoC

Outil : `dev/campaign/loc_crosswalk.py`. Il applique MARC21slim2MODS3-7.xsl
(révision 1.141) et MARC21slim2OAIDC.xsl, téléchargées de la LoC. Les deux
dernières sont identiques aux copies versionnées dans
`test/fixtures/conformance/crosswalks/`. L'outil compare leurs feuilles,
chemin par chemin et valeur normalisée, à la sortie de Palomar sur les mêmes
notices (DUMP de la campagne V3, code 398fa8d). Un même texte sous un autre
élément est classé « ailleurs ».

Les deux comparaisons portent sur des nombres de notices différents :

- MODS : 1 800 notices comparées, 200 non appariées (les notices sans
  sortie MODS) ;
- DC : 1 900 notices comparées.

**Erreurs trouvées et corrigées.**

- Le copyright 264 #4 (« ©2021 ») était lu comme date de la ressource, à
  côté de la date de publication. La LoC en fait un `copyrightDate` (ADR
  0086).
- L'856 #2 renvoie à une ressource liée. Palomar en faisait l'objet
  numérique de la notice : 92 descriptions d'éditeur et 57 biographies à la
  LoC, et à la DNB 3 608 « Inhaltstext » et 176 « Inhaltsverzeichnis ». La
  LoC les écrit sous `relatedItem` (ADR 0086).
- Un 700 ou 710 avec `$t` et un second indicateur autre que 2 nomme l'auteur
  d'une œuvre liée, que Palomar lisait comme contributeur (83 champs à la
  LoC). L'auteur d'une œuvre contenue, au second indicateur 2, reste
  contributeur (ADR 0086).
- Une forme (655) était écrite `dc:subject`, c'est-à-dire comme sujet de la
  ressource. La LoC l'écrit `dc:type`, conformément à la définition DCMI.
  Le corpus LoC compte 2 549 champs 655 et celui de la DNB 1 627 (ADR 0087).
  L'audit ne le voyait pas, et c'est corrigé avec elle : une perte de la
  valeur n'excuse plus cette valeur relue sous un autre rôle.

**Accords.**

- MODS : 13 382 feuilles identiques.
- MODS « ailleurs » : 5 682 feuilles, surtout des identifiants typés chez
  la LoC (`@lccn`, `@isbn`) et sans type chez Palomar, et des noms écrits
  sous `name` sans l'attribut de type.
- DC : 6 137 valeurs identiques et 482 « ailleurs ».

**Pertes de Palomar, déclarées.** Ce sont des valeurs que la LoC écrit et
Palomar non, toutes déclarées pertes par l'export (V7) :

- la description physique (`physicalDescription`) ;
- le lieu (`placeTerm`), la langue, la classification et la fréquence ;
- l'`issuance` et `recordInfo` ;
- les notes typées (bibliographie, mention de responsabilité, interprètes) ;
- le `relatedItem` des 76x–78x ;
- les codes géographiques 043 ;
- les dates d'un nom (`@date`) ;
- `nonSort` : Palomar garde l'article dans le titre ;
- `subTitle` : Palomar écrit le 245 `$a` seul.

**Écarts de granularité.** Ce ne sont pas des erreurs.

- Palomar écrit « creator » pour une vedette 1XX sans `$e` (1 179 fois).
  La révision 1.141 de la feuille LoC n'écrit pas de rôle dans ce cas.
- Les sujets de nom : Palomar garde « Hussein, Saddam, 1937-2006 » entier,
  là où la LoC sépare les dates.
- Le titre uniforme : Palomar joint ses parties.
- Le genre : Palomar garde la vedette avec ses sous-divisions
  (« Woodcuts -- 1980-1990 »).

**Différences de la feuille DC de la LoC.** MARC21slim2OAIDC ignore les 264.
Les 224 dates et 239 éditeurs écrits par Palomar seul en viennent. La
feuille colle aussi au genre son `$2` et son `$0`
(« excerpts.lcgfthttps://id.loc.gov/… ») et joint lieu et éditeur dans
`dc:publisher` (« london : heinemann educational books »). Palomar écrit
l'éditeur seul, et la date de 264 #1.

**Reste à trancher.** Le 264 #0 date une production. Palomar l'écrit
`dateIssued`, la LoC `dateOther` (20 champs). La date canonique ne porte pas
d'événement ; la distinction est reportée au lot des pertes (V7), et
signalée ici.

## 3. Statut

Tous les désaccords mesurés sont classés. Les erreurs ont été corrigées
(ADR 0083, 0084, 0086, 0087). Les pertes sont déclarées et reprises en V7.
Les différences de la source ou de la feuille de référence sont décrites
ci-dessus. Les chiffres LoC viennent du code 398fa8d ; la campagne finale
(V8) les remesure sur le dernier commit.
