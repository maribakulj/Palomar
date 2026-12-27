# Campagne finale de la V1 (27/12/2026)

> **Contredit par la revue indépendante du 27/12** (`docs/eval/revue-independante-v1-finale-2026-12.md`).
> Les chiffres de ce rapport sont exacts, la revue les retrouve à l'unité ;
> leur lecture ne l'est pas. La revue a reproduit six familles de sorties
> fausses jugées fidèles par l'audit, dont trois dans le lot V12 : un nom de
> personne réduit à son élément d'entrée (« Louis » pour « Louis XV, roi de
> France », BnF cb33843532q), un sujet nom/titre écrit `Person` ou `Group`
> en Linked Art (LoC 1071381, 3364671). Les phrases « aucune sortie fausse »
> des sections 5 et 8 sont donc fausses, et la borne est une règle de trois
> (3/n), non une borne binomiale exacte. Le rapport est gardé tel qu'écrit,
> comme trace de ce que la mesure a vu et de ce qu'elle n'a pas vu.

Ce rapport refait la campagne V8 sur le code qui suit les arbitrages de la
seconde revue (R7 et lot V10 du plan `docs/cleanup/v1-2026-12-22.md`). Il
remplace `docs/eval/v8-campagne-finale-2026-12.md`, dont les chiffres
mesuraient un code plus ancien et comptaient fidèle une sortie vide.

Le code mesuré est celui de `src/` sur `main` à 82caaf9 (PR 165,
ADR 0146). Les outils de campagne et les oracles sont ceux du même
commit. Deux mesures le portent : la campagne sur les onze corpus de mise
au point (sections 3, 4 et 6) et un lot de contrôle tiré à neuf, le lot
V12, mesuré à l'aveugle (section 5).

Rien ici n'a été vérifié par une personne. Les résultats disent ce que
mesurent l'audit, les invariants de sortie, les mutations, le validateur
Linked Art et la comparaison avec la conversion que chaque institution
publie de ses propres notices. Ils disent **concordance avec la conversion
de l'institution**, non exactitude.

## 1. Ce qui a changé depuis la V8

La V8 mesurait ccf900b (ADR 0111). Deux revues indépendantes ont suivi.
Les décisions qu'elles ont entraînées, ADR 0112 à 0146, vont toutes dans le
même sens : une valeur que la source ne dit pas n'est pas écrite, et ce qui
n'est pas écrit est déclaré. Les plus lourdes pour les sorties :

- **Espèce des agents.** Une collectivité n'est plus écrite comme une
  personne (ADR 0115, 0118) ; un agent dont la source ne dit pas l'espèce
  reste `E39_Actor`, sans repli sur `E21_Person` (ADR 0126).
- **Rôles.** Une fonction codée qui ne dit pas la création l'emporte sur la
  zone (ADR 0119) ; une responsabilité alternative UNIMARC est un
  contributeur (ADR 0129) ; un nom sans rôle n'est pas un créateur
  (ADR 0130) ; un créateur que seul son code de fonction fait tel est
  référencé en Linked Art (ADR 0138).
- **Attributions LIDO.** Une attribution rejetée, alternative ou fondée
  sur une note ne fait de personne l'auteur (ADR 0140) ; une attribution
  ancienne d'un acteur ne retire pas l'auteur que la même notice déclare
  sous la même autorité, et n'est pas écrite comme une part de la
  production en Linked Art (ADR 0146).
- **Dates.** Une date est de l'événement que dit sa zone (ADR 0120) ; une
  date dont la nature n'est pas dite n'est pas une date de publication
  (ADR 0128) ; l'adresse d'une ressource non publiée, et d'un manuscrit,
  date sa création, non une publication (ADR 0136, 0137) ; un mois est un
  intervalle, et une borne qui ne s'écrit pas est déclarée (ADR 0141).
- **Identité et lot.** Une notice ne décide pas du sort du lot (ADR 0122) ;
  deux notices différentes sous un même identifiant ne sont pas publiées,
  avec ou sans `--guard` (ADR 0127).
- **Conformité.** Aucun indicateur MARC 21 deviné (ADR 0124, 0132) ; un
  acteur Linked Art sans autorité a pour `id` le nœud local de sa notice,
  qui n'est ni une autorité ni une identité (ADR 0133) ; une sortie ne dit
  aucun identifiant ni aucune nature d'événement que la source ne dit pas
  (ADR 0134) ; une notice que la cible ne sait pas écrire est comptée
  refusée, et une conversion qui ne peut en écrire aucune échoue
  (ADR 0131) ; un terme d'indexation subdivisé est écrit en entier en
  653, jamais réduit à sa tête (ADR 0145).
- **Lecture MODS.** Une valeur d'`originInfo` que le lecteur ne lit pas est
  déclarée perdue (ADR 0139).
- **Audit.** Il vérifie l'auteur d'un dessin préparatoire, et une perte de
  rôle n'excuse plus un nom écrit à un rôle plus fort (ADR 0142) ; un
  champ perdu à côté d'une forme de la même chaîne est compté déclaré
  (ADR 0143) ; une valeur écrite autant de fois que la notice la dit est
  écrite (ADR 0144) ; un nom écrit sous la forme que la règle des
  événements nettoie est reconnu (ADR 0145).
- **Mesure.** L'oracle sépare l'accord exact, l'affirmation moins précise
  non contraire, la perte et l'erreur (lot V10, T3) ; il compare aussi les
  sorties, non plus seulement la lecture ; une notice compte une fois par
  institution ; aucune borne sous 100 notices communes ; une sortie vide
  n'est plus un verdict fidèle ; `final.sh` et `battery.sh` échouent si une
  étape échoue.

Les ADR 0140 à 0146 viennent des lots de contrôle V9, V10 et V11, devenus
données de mise au point une fois lus (section 5).

## 2. Périmètre

Inchangé depuis la V8 (ADR 0079, 0088).

- Sources garanties : MARC21, UNIMARC, INTERMARC (notices
  bibliographiques), MODS, Dublin Core, LIDO, IIIF Présentation 3, et
  OAI-PMH quand son format est l'un d'eux.
- Cibles garanties : MARC21, MODS, Dublin Core, IIIF, N-Triples, Turtle,
  JSON-LD, N-Quads, TriG, PROV-O, CIDOC CRM (avec et sans la vue LRMoo),
  Linked Art.
- Expérimental : EAD, EAC-CPF, INTERMARC-NG, le pivot EDN relu, et les
  cibles EDN, MARC21 archives, fonds, autorité et objet.

Une notice d'autorité INTERMARC est lue, mais n'est la description de
rien : aucune cible bibliographique ne l'écrit (ADR 0088).

## 3. Campagne sur les onze corpus

`dev/campaign/final.sh target/corpora target/campaign/v10g` : lecture,
export vers chaque cible, invariants de sortie et audit (`run.clj`), oracle
de base (`oracle.py`), mutations (`mutate.clj`, 150 notices par corpus),
schéma Linked Art (`la_validate.clj`), pertes (`losses.clj`, 300 notices).
Toutes les étapes ont abouti (statut 0).

| Corpus | Notices | Cibles | Erreurs d'invariant | Erreurs d'export | Fidèles | Refusées | Non fidèles | Mutations signalées |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| DNB MARC21 | 2 000 | 13 | 0 | 0 | 24 000 | 2 000 | 0 | 3 602 / 3 602 |
| BnF INTERMARC | 2 000 | 13 | 0 | 0 | 23 000 | 3 000 | 0 | 2 287 / 2 288 |
| BnF UNIMARC | 2 000 | 13 | 0 | 0 | 23 996 | 2 004 | 0 | 2 576 / 2 579 |
| LoC MARC21 | 2 000 | 13 | 0 | 0 | 24 000 | 2 000 | 0 | 2 774 / 2 774 |
| LoC MODS | 1 500 | 13 | 0 | 0 | 16 500 | 3 000 | 0 | 1 184 / 1 184 |
| HAL DC | 2 000 | 13 | 0 | 0 | 22 000 | 4 000 | 0 | 2 099 / 2 099 |
| BnF INTERMARC autorités | 2 000 | 8 | 0 | 0 | 6 000 | 10 000 | 0 | aucune applicable |
| IIIF | 39 | 13 | 0 | 0 | 458 | 49 | 0 | 188 / 188 |
| Städel LIDO | 469 | 11 | 0 | 0 | 5 159 | 0 | 0 | 2 072 / 2 072 |
| museum-digital LIDO | 2 000 | 11 | 0 | 0 | 21 027 | 973 | 0 | 1 503 / 1 503 |
| YCBA LIDO | 300 | 11 | 0 | 0 | 3 300 | 0 | 0 | 2 266 / 2 266 |
| **Total** | **16 308** | | **0** | **0** | **169 440** | **27 026** | **0** | **20 551 / 20 555** |

Ces chiffres sont ceux de la même campagne faite sur 2bae20f, avant les
ADR 0140 à 0146, à une mutation DNB près : la mutation qui ajoute l'auteur
comme sujet ne s'applique plus à une notice qui l'indexe déjà (ADR 0145).
Les corrections venues des lots de contrôle n'ont changé aucun verdict,
aucune perte et aucun résultat de schéma sur les corpus de mise au point.

« Refusées » : couples notice × cible dont la sortie est vide, chaque
valeur déclarée perdue. La V8 les comptait fidèles ; ce n'est pas une
conversion. Les refus ont tous leur cause déclarée :

- **IIIF, pour toute notice sans objet numérique** (2 000 par corpus
  bibliographique, 1 500 LoC MODS) : Présentation 3 demande des `items`.
  Dix des 39 manifestes IIIF n'en ont pas non plus dans la sortie : leurs
  Canvas sont audio, vidéo ou de substitution, que le lecteur ne lit pas.
- **MARC21, pour une source qui ne donne pas de type de notice** (HAL DC,
  LoC MODS, IIIF), et pour 1 000 notices BnF INTERMARC : images fixes
  (guide, position 22 `i`) et musique notée (`c`). MARC 21 demande si une
  image est projetable et si une musique est imprimée ou manuscrite, ce
  que le guide INTERMARC ne dit pas (ADR 0081). En UNIMARC, 4 notices sont
  dans ce cas.
- **Autorités INTERMARC** : les cinq cibles de graphe ne disent rien d'une
  notice qui ne décrit rien (ADR 0088).
- **museum-digital** : 153 objets naturels (spécimens) n'ont pas de sortie
  Linked Art, qui n'a pour un objet que `HumanMadeObject` ; 820 objets
  n'ont pas de sortie MARC21 objet, cible expérimentale.

**Mutations.** Les quatre altérations manquées sont toutes du même type,
`[:dc :contributor-to-creator]` (BnF INTERMARC cb41037928s ; UNIMARC
cb428302636, cb428301361, cb43006836j). La mutation fait d'un contributeur
un créateur en DC. Pour ces noms, la zone dit une responsabilité
principale et seule la fonction codée dit autre chose ; l'audit accepte
les deux lectures, et l'altération lui échappe. C'est le résidu de
l'ADR 0119 : le DC écrit `dc:creator` par la zone, comme la BnF le fait
elle-même dans 2 015 cas sur 2 039.

**Schéma Linked Art.** Valides : DNB 2 000 / 2 000, BnF UNIMARC
2 000 / 2 000, LoC MARC21 2 000 / 2 000, LoC MODS 1 500 / 1 500, HAL
2 000 / 2 000, museum-digital 1 847 objets et 1 562 `VisualItem`, Städel
469 et 469, YCBA 300 et 300. BnF INTERMARC : 1 989 / 2 000. Les 11 autres
sont l'Œuvre écrite en `PropositionalObject` sous `part_of`, que le schéma
n'admet pas là (ADR 0133, résidu déclaré). Les 39 manifestes IIIF sont des
`DigitalObject`, pour lesquels le schéma publié n'a pas de profil.

## 4. Comparaison avec la conversion des institutions

`dev/oracle/battery.sh corpora target/campaign/v10g-oracle`. Chaque
comparaison lit la source brute, la conversion de l'institution et les
faits de Palomar, ou sa sortie relue (`…-out`), et classe chaque valeur :

- **exact** : la même valeur au même rôle (ponctuation près) ;
- **moins précis** : la valeur est là, à un rôle plus général et non
  contraire (`role-weaker` : contributeur où l'institution dit créateur) ou
  que l'institution n'atteste pas (`role-unconfirmed`) ;
- **perte** : l'institution a la valeur, Palomar non ; la perte est
  déclarée par Palomar (`missed-held`), ou elle ne l'est pas
  (`missed-silent`) ;
- **erreur** : Palomar écrit une valeur que ni la source ni l'institution
  ne disent (`palomar-only`), ou à un rôle contraire (`role`), ou ailleurs
  (`elsewhere`, `in-source-other-field`) ;
- **expliqué** : une différence dont la cause est établie hors de Palomar
  (une valeur que l'institution tire d'ailleurs que de la notice, une
  forme normalisée, un rôle que la source dit comme Palomar).

Ces classes ne sont jamais additionnées en un taux d'accord.

| Comparaison | Notices communes | Exact | Moins précis | Perte | Expliqué | Notices en erreur | Borne (95 %) |
|---|---:|---:|---:|---:|---:|---:|---:|
| DNB MARC21 → MODS de la DNB | 2 944 | 8 169 | 0 | 8 | 162 | 0 | 0,10 % |
| idem, sortie MODS relue | 2 944 | 8 169 | 0 | 8 | 162 | 0 | 0,10 % |
| DNB MARC21 → RDF de la DNB | 2 944 | 22 141 | 378 | 2 946 | 17 674 | 0 | 0,10 % |
| DNB MARC21 → DC de la DNB | 2 944 | 7 672 | 2 948 | 21 | 96 180 | 0 | 0,10 % |
| idem, sortie DC relue | 2 944 | 10 592 | 28 | 21 | 94 629 | 0 | 0,10 % |
| LoC MARC21 → MODS de la LoC | 3 947 | 47 431 | 3 108 | 10 430 | 24 435 | 0 | 0,08 % |
| idem, sortie MODS relue | 3 947 | 50 216 | 233 | 10 522 | 24 435 | 0 | 0,08 % |
| LoC MODS → MARC21 de la LoC | 1 500 | 22 792 | 104 | 2 382 | 9 141 | 0 | 0,20 % |
| BnF INTERMARC → DC de la BnF | 6 015 | 16 858 | 4 578 | 6 157 | 19 547 | 1 | aucune |
| idem, sortie DC relue | 6 015 | 20 005 | 1 431 | 6 161 | 16 955 | 1 | aucune |
| BnF UNIMARC → DC de la BnF | 5 964 | 16 384 | 4 321 | 4 043 | 29 943 | 1 | aucune |
| idem, sortie DC relue | 5 964 | 19 173 | 1 532 | 4 088 | 27 338 | 1 | aucune |
| HAL DC → API HAL | 2 996 | 61 498 | 9 | 2 716 | 19 168 | 0 | 0,10 % |
| LIDO museum-digital → JSON de museum-digital | 3 500 | 22 949 | 1 926 | 241 | 247 | 0 | 0,09 % |
| LIDO Städel → DC OAI du Städel | 465 | 1 730 | 226 | 4 871 | 1 107 | 0 | 0,65 % |
| LIDO YCBA → DC OAI du YCBA | 300 | 792 | 0 | 143 | 10 | 0 | 1,00 % |
| IIIF → relecture indépendante du JSON | 39 | 176 | 0 | 15 | 0 | 0 | aucune (moins de 100) |

**Par institution.** Une notice compte une fois, quel que soit le nombre de
ses représentations ; elle est en erreur si l'une de ses comparaisons
trouve une erreur (`dev/oracle/aggregate.py`).

| Institution | Lecture | Sortie | Ensemble |
|---|---|---|---|
| DNB | 2 944 notices, 0 en erreur, 0,10 % | 2 944, 0, 0,10 % | 2 944, 0, 0,10 % |
| LoC | 3 962, 0, 0,08 % | 3 947, 0, 0,08 % | 3 962, 0, 0,08 % |
| BnF INTERMARC | 6 015, 1 | 6 015, 1 | 6 015, 1 |
| BnF UNIMARC | 5 964, 1 | 5 964, 1 | 5 964, 1 |
| HAL | 2 996, 0, 0,10 % | — | 2 996, 0, 0,10 % |
| museum-digital | 3 500, 0, 0,09 % | — | 3 500, 0, 0,09 % |
| Städel | 465, 0, 0,65 % | — | 465, 0, 0,65 % |
| YCBA | 300, 0, 1,00 % | — | 300, 0, 1,00 % |
| IIIF | 39, 0, aucune | — | 39, 0, aucune |

« Sortie » : la sortie DC ou MODS de Palomar, relue, comparée à la
conversion de l'institution vers le même format. Pour HAL et les musées,
seule la lecture est comparée : leur conversion n'est pas une sortie que
Palomar écrit sous la même forme.

**La notice en erreur.** BnF 44439843 (Garson), la même notice dans ses
deux formats. Sa zone 100 porte la fonction 0410, graveur. Palomar écrit
le nom en `dc:creator`, par la zone ; le DC de la BnF l'écrit ici en
`dc:contributor`, mais écrit un graveur en créateur 2 015 fois sur 2 039
(ADR 0119). L'oracle la compte en erreur, et ce rapport aussi : pour
l'INTERMARC et l'UNIMARC, aucune borne sans erreur n'est donnée.

**Pertes que Palomar ne déclare pas.** Il en reste 22, toutes LoC MODS →
MARC21 : des noms placés dans un `relatedItem`, que le lecteur déclare
perdus en bloc, sans leurs valeurs, si bien que l'oracle ne les retrouve
pas (`missed-silent`). S'y ajoutent 4 agents BnF et 1 date LoC MODS que
l'institution donne sans texte comparable (`missed-no-text`).

**Par format source**, en réunissant les institutions, notices une fois
chacune, sans erreur selon les oracles :

| Format | Notices | Borne (95 %) |
|---|---:|---:|
| MARC21 (DNB, LoC) | 6 891 | 0,043 % |
| LIDO (museum-digital, Städel, YCBA) | 4 265 | 0,070 % |
| Dublin Core (HAL) | 2 996 | 0,10 % |
| MODS (LoC) | 1 500 | 0,20 % |
| IIIF Présentation 3 | 39 | aucune |

L'INTERMARC (6 015 notices) et l'UNIMARC (5 964) ont chacun une notice en
erreur, Garson : aucune borne n'est donnée.

**Ce que la borne ne couvre pas.** Elle ne vaut que pour des notices
semblables à celles des corpus, et que pour les champs qu'une institution
publie. Aucun oracle ne compare : les qualificatifs de sujet hors du
schéma de la LoC ; les droits, sauf en IIIF ; les fonctions des agents à la
BnF, que son DC ne donne pas ; les objets numériques de la DNB, de
l'UNIMARC BnF, du Städel et du YCBA ; les notes et titres uniformes de la
DNB, le titre uniforme UNIMARC ; au YCBA, les agents et les dates ; les
sujets de la DNB ; en IIIF, les langues, l'étiquette de la mention requise
et l'identifiant du fournisseur ; les autorités INTERMARC ; les cibles de
graphe et Linked Art, qu'aucune institution ne publie sous la même forme.
Les inférences (Œuvre, Expression, création) sont des propositions,
qu'aucune cible de faits n'écrit et qu'aucun oracle ne juge. Ces champs
restent sous l'audit, les mutations, les invariants et le validateur
Linked Art, sans plus.

Les corpus de mise au point ont servi à corriger Palomar et ses oracles.
Leur borne dit qu'il n'y reste pas d'erreur connue ; elle ne dit pas ce
que Palomar ferait de notices qu'il n'a jamais vues. C'est ce que mesure
la section suivante.

## 5. Lots de contrôle

La méthode est celle de `docs/eval/v9-controle-methode.md` : tirage
aléatoire à germe fixe (`dev/control/sample.py`), recoupement des
identifiants avec toutes les données de mise au point
(`dev/control/overlap.py`), empreintes SHA-256 de chaque page figées avant
toute lecture (`dev/control/freeze.py`), conversions des institutions
moissonnées pour les mêmes notices, puis campagne et batterie en mode
contrôle. Les résultats sont consignés avant que la moindre notice soit
lue. Un lot lu pour corriger Palomar devient une donnée de mise au point,
et la mesure suivante demande un lot neuf (revue du 26/12, point 6).

### Les lots V9 à V11, devenus données de mise au point

| Lot | Notices | Code mesuré | Ce qu'il a montré | Suite |
|---|---:|---|---|---|
| V9 | 1 498 | 2bae20f (PR 160) | des qualificatifs d'attribution LIDO mal lus (Rembrandt écrit auteur d'une attribution rejetée), des bornes au mois non écrites, un audit aveugle aux dates d'acquisition et trop large sur les pertes de rôle, une fausse alerte sur les dessins préparatoires | ADR 0140 à 0144 |
| V10 | 2 090 | 5bdb38d | **une sortie fausse** : un 653 réduit à la tête d'une vedette subdivisée (« Guerres étrangères » pour une vedette qui ne le dit pas seul) ; un trou de l'audit (nom entre parenthèses), un trou de l'oracle DNB (`$e`), trois mutations sans effet ; deux illustrateurs BnF (ADR 0119) | ADR 0145, consigné dans `controle-v10-resultats-aveugles.md` |
| V11 | 2 081 | 876272c | **une perte non déclarée** : une attribution ancienne d'un acteur, sur la même autorité que l'auteur déclaré, retirait l'auteur des sorties (deux objets YCBA et Städel) ; une indication 264 de la DNB mal lue par l'oracle ; une mutation Linked Art manquée par un audit qui ne voit pas la relation | ADR 0146, consigné dans `controle-v11-resultats-aveugles.md` |

Chaque lot a trouvé moins que le précédent : une sortie fausse en V10,
aucune en V11 mais un fait déclaré par la source tu dans les sorties.

### Le lot V12

**Tirage.** 2 083 notices de sept sources, graines 20290101 à 20290107,
manifeste `docs/eval/controle-v12-manifeste.json` (code figé à be21e5e,
avant la mesure). Le recoupement avec les corpus de mise au point et les
lots V9, V10 et V11 a écarté 17 pages : 1 LoC, 13 Städel, 3 YCBA
(`docs/eval/controle-v12-exclusions.json`) ; aucun doublon interne. Les
listes d'identifiants complètes de YCBA et du Städel, et les comptes par
année des catalogues SRU, sont ceux relevés le même jour pour le lot V11 ;
les tirages, eux, sont neufs, et les notices aussi.

**Biais.** Ceux de la méthode. Les catalogues SRU ne servent que les
premières notices d'une requête (10 000 à la LoC, 5 000 à la DNB et à la
BnF) : le tirage atteint 19,7 % des notices datées 1600–2025 de la LoC,
2,1 % de la DNB et 12,2 % de la BnF, dans l'ordre que chaque serveur donne
à une année chargée, qui n'est pas documenté. Les notices sans date
indexée, ou d'avant 1600, ne peuvent pas être tirées. HAL : un numéro de
dépôt au hasard. Städel et YCBA : un tirage uniforme sur la liste OAI
complète ; museum-digital : sur les rangs des trois instances interrogées.
Les taux valent pour ces populations atteignables.

**Résultats consignés à l'aveugle** (`docs/eval/controle-v12-resultats-aveugles.md`,
commit e756ba5, résumés dans `docs/eval/controle-v12-resultats/`), sur le
code mesuré ici :

- Campagne : statut 0, aucune erreur d'import, d'invariant ni d'export ;
  23 578 sorties fidèles, 1 732 refusées avec leur cause déclarée,
  **1 signalée** ; 15 267 mutations détectées, **2 manquées**, 17 581 non
  applicables ; schéma Linked Art valide partout sauf 4 documents BnF
  INTERMARC sur 300 (`part_of`, ADR 0133).
- Batterie : statut 0 ; **2 notices en erreur** selon les oracles, LoC
  6226849 et BnF 47431902 (dans ses deux formats).

| Institution | Notices | En erreur selon l'oracle | Borne (95 %) |
|---|---:|---:|---:|
| DNB | 301 | 0 | 0,997 % |
| LoC | 299 | 1 | aucune |
| BnF INTERMARC | 300 | 1 | aucune |
| BnF UNIMARC | 299 | 1 | aucune |
| HAL | 300 | 0 | 1,000 % |
| museum-digital | 300 | 0 | 1,000 % |
| Städel | 287 | 0 | 1,045 % |
| YCBA | 297 | 0 | 1,010 % |

Lecture, inférences et sorties sont évaluées à part : la lecture et les
sorties DC et MODS par les oracles, chaque sortie par l'audit et les
mutations, les inférences par l'audit seul (aucune institution n'en
publie).

**Instruction.** Les notices en cause ont été lues ensuite, sans rien
corriger : le lot reste une mesure du code à 82caaf9.

- *museum-digital 1573121 (signalée, Linked Art).* La notice donne
  « Titus Gracchus » à la fois comme titre et comme inscription. La
  sortie écrit le titre comme nom et l'inscription comme déclaration,
  ce que dit la source. L'audit tient pour inventée toute déclaration
  égale au nom de l'objet. C'est un faux positif de l'audit, dans le sens
  prudent : `--guard` mettrait cette notice juste en quarantaine.
- *LoC 6226849 (en erreur).* Le 630 dit « Bible. $l Latin. $s Vulgate.
  $f 1454. ». Palomar écrit le sujet en entier ; la conversion MODS de la
  LoC omet la version (`$s`). L'oracle ne lit pas `$f`, `$k`, `$l`, `$m`,
  `$o`, `$r`, `$s` d'une vedette 6XX, et ne retrouve donc pas la valeur
  dans la source. C'est un trou de l'oracle.
- *BnF 47431902 (en erreur).* Un illustrateur (fonction 0440) en zone
  100, écrit créateur en DC, par la zone ; le DC de la BnF l'écrit
  contributeur. C'est le résidu déclaré de l'ADR 0119, comme Garson.
- *Mutations manquées.* LoC in00024314790, DC `contributor-to-creator` :
  même résidu. YCBA 39614, Linked Art `drop-one-type` : l'audit ne voit
  pas sous quelle relation une valeur est écrite ; il peut manquer un
  énoncé retiré, jamais un énoncé ajouté (ADR 0146).

Sur les 2 083 notices du lot, aucune sortie fausse et aucune perte non
déclarée n'ont été trouvées. Cette phrase vaut pour ce que les
instruments voient, aux trous près que l'instruction vient d'établir :
elle ne vaut pas exactitude.

## 6. Pertes

Sur 300 notices par corpus (`losses.clj`). Rétention brute / descriptive,
comme en V8 (ADR 0091) ; une seule valeur quand la source n'a pas de champs
de notice ; « — » quand la cible refuse la notice.

| Corpus | MARC21 | MODS | DC | RDF | Linked Art |
|---|---|---|---|---|---|
| DNB MARC21 | 0,587 / 0,680 | 0,496 / 0,600 | 0,437 / 0,524 | 0,544 / 0,647 | 0,431 / 0,517 |
| BnF INTERMARC | 0,487 / 0,514 | 0,414 / 0,423 | 0,382 / 0,383 | 0,493 / 0,518 | 0,427 / 0,439 |
| BnF UNIMARC | 0,381 / 0,423 | 0,358 / 0,395 | 0,272 / 0,289 | 0,350 / 0,395 | 0,275 / 0,293 |
| LoC MARC21 | 0,424 / 0,558 | 0,400 / 0,541 | 0,331 / 0,443 | 0,423 / 0,568 | 0,329 / 0,440 |
| LoC MODS | 0,000 | 0,986 | 0,816 | 0,848 | 0,682 |
| HAL DC | 0,000 | 0,866 | 1,000 | 0,546 | 0,639 |
| IIIF | 0,000 | 0,709 | 0,713 | 0,270 | 0,721 |
| Städel LIDO | — | — | 0,042 / 0,043 | 0,472 / 0,482 | 0,667 / 0,678 |
| museum-digital LIDO | — | — | 0,068 / 0,073 | 0,226 / 0,241 | 0,191 / 0,205 |
| YCBA LIDO | — | — | 0,077 / 0,080 | 0,383 / 0,395 | 0,380 / 0,384 |
| BnF INTERMARC autorités | — | — | — | 0,000 | — |

Par rapport à la V8, deux baisses viennent de corrections, et sont
voulues :

- **museum-digital en Linked Art (0,241 → 0,191).** Un acteur LIDO dont la
  source ne dit pas s'il est une personne ou une collectivité n'est plus
  écrit personne (ADR 0126). Linked Art n'écrit un acteur que comme l'une
  ou l'autre : ces acteurs (1 530 sur 300 notices) et les créations qu'ils
  portent sont déclarés perdus, non devinés.
- **LoC MODS en Linked Art (0,728 → 0,682).** Un nom MODS sans rôle n'est
  plus écrit créateur (ADR 0130) : 441 noms déclarés perdus au lieu de 45.

Ce qui reste perdu est déclaré, aux 22 noms de la section 4 près. Le gros
des pertes MARC est non lu : publication et description matérielle, types
RDA, classifications, données codées. Ces lectures restent après la V1
(lots L4 à L9 de `docs/cleanup/losses-2026-12-22.md`), chacune sous la même
règle : elle n'entre que si les invariants, l'audit et les oracles restent
à zéro erreur.

## 7. Limites résiduelles

Aucune de ces limites n'écrit de valeur fausse au sens de l'ADR 0079 ;
chacune est une perte déclarée, une affirmation moins précise, un
désaccord expliqué ou un défaut des instruments de mesure.

**Dans les sorties.**

- **Créateur en DC par la zone (ADR 0119).** Un nom de zone 100 / 700
  dont la seule fonction codée dit autre chose que la création (graveur,
  illustrateur) est écrit `dc:creator`. La BnF fait de même 2 015 fois sur
  2 039, mais pas toujours : Garson en mise au point, deux notices en V10,
  une en V12. La mutation DC `contributor-to-creator` échappe à l'audit
  pour la même raison (4 sur 20 555 en mise au point, 1 en V12).
- **L'Œuvre en `PropositionalObject` sous `part_of`** (11 sorties Linked
  Art BnF INTERMARC sur 2 000, 4 sur 300 en V12) : forme admise par le
  modèle, non par le schéma.
- **22 noms LoC MODS dans un `relatedItem`**, déclarés perdus en bloc sans
  leurs valeurs.
- **Un titre INTERMARC donné seulement en 243** (titre forgé) n'est pas
  écrit en MODS ; la perte est déclarée (ADR 0145).
- **Rôle des dates HAL** : 2 716 dates que l'API HAL donne aussi comme
  date de publication, et que Palomar, lisant un `dc:date` sans
  qualification, écrit de nature non dite (ADR 0128) ; comptées perte de
  rôle, non erreur.
- **Images fixes et musique notée INTERMARC** sans notice MARC21 (1 000 sur
  2 000), section 3.
- **Revue des replis (T7)**, restes sans information fausse : les
  identifiants Linked Art sont tous classés « System-Assigned Number »
  (plus large, non contraire) ; le statut de notice MARC (Leader/05) est
  ramené à `n` pour un code que MARC 21 n'a pas (statut de la notice
  produite, non de la ressource) ; les `id` d'AnnotationPage et
  d'Annotation IIIF sont dérivés de celui du Canvas.
- **IIIF** : 39 manifestes, sans borne ; Présentation 2 non lue.
- **Les tables de mots** (rôles, types d'événement, vocabulaires,
  qualificatifs d'attribution) restent heuristiques : un mot inconnu donne
  une proposition ou une perte signalée, jamais un fait.

**Dans les instruments.**

- **L'audit ne voit pas la relation** sous laquelle une valeur est écrite
  en Linked Art : il peut manquer un énoncé retiré quand la valeur reste
  écrite ailleurs (mutation `drop-one-type`, 1 en V11, 1 en V12).
- **L'audit signale une inscription égale au titre** comme une
  déclaration inventée (V12, museum-digital 1573121). Faux positif : sous
  `--guard`, une notice juste est mise en quarantaine.
- **L'oracle MARC ne lit pas les sous-zones de titre uniforme d'une
  vedette 6XX** (`$f $k $l $m $o $r $s`) : un sujet écrit en entier peut y
  être compté propre à Palomar (V12, LoC 6226849).
- **Concordance, non exactitude** : une erreur que Palomar ferait comme
  l'institution échappe à l'oracle. Les champs qu'aucun oracle ne couvre
  (section 4) ne sont vus que par l'audit, les mutations et les invariants.

Les deux défauts d'instrument trouvés en V12 n'ont pas été corrigés :
le faire en consultant le lot en ferait une donnée de mise au point et
demanderait un lot V13 pour mesurer à nouveau.

## 8. Conclusion

Sur le code de `main` à 82caaf9, les onze corpus de mise au point
(16 308 notices, 196 466 couples notice × cible) ne montrent aucune erreur
d'invariant ni d'export, aucune sortie non fidèle, et une seule notice en
désaccord avec la conversion de son institution, Garson, résidu déclaré
de l'ADR 0119. Le lot V12, tiré à neuf et mesuré à l'aveugle (2 083
notices), signale une sortie et met deux notices en erreur selon les
oracles ; l'instruction n'y trouve aucune sortie fausse de Palomar, mais
un faux positif de l'audit, un trou de l'oracle et le même résidu.

Les lots successifs ont trouvé de moins en moins : une sortie fausse en
V10, une perte non déclarée en V11, aucun défaut de sortie en V12. Ce
déclin est ce qu'une V1 peut montrer ; il ne prouve pas l'absence
d'erreur. La borne de chaque source du lot V12 est de l'ordre de 1 % là
où elle existe : un défaut plus rare qu'une notice sur cent par source
peut rester invisible à ce lot.

Ce rapport n'est pas une décision de publication. Le tag `v1.0.0` attend
l'examen de ces résultats et de ces limites.
