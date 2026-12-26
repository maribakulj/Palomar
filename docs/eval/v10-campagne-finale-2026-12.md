# V10 — campagne finale (26/12/2026)

Ce rapport refait la campagne V8 sur le code qui suit les arbitrages de la
seconde revue (lot V10 du plan `docs/cleanup/v1-2026-12-22.md`). Il
remplace `docs/eval/v8-campagne-finale-2026-12.md`, dont les chiffres
mesuraient un code plus ancien et comptaient fidèle une sortie vide.

Le code mesuré est celui de `src/` à 2bae20f (PR 160, ADR 0137 à 0139). La
fusion fa09a15 dans main ne change pas `src/`. Les outils de campagne sont
ceux de la même branche ; ce qui leur a été ajouté depuis (943af66) ne
sert qu'au tirage du lot de contrôle V10.

Rien ici n'a été vérifié par une personne. Les résultats disent ce que
mesurent l'audit, les invariants de sortie, les mutations, le validateur
Linked Art et la comparaison avec la conversion que chaque institution
publie de ses propres notices. Ils disent **concordance avec la conversion
de l'institution**, non exactitude.

## 1. Ce qui a changé depuis la V8

La V8 mesurait ccf900b (ADR 0111). Deux revues indépendantes ont suivi.
Les décisions qu'elles ont entraînées, ADR 0112 à 0139, vont toutes dans le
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
- **Dates.** Une date est de l'événement que dit sa zone (ADR 0120) ; une
  date dont la nature n'est pas dite n'est pas une date de publication
  (ADR 0128) ; l'adresse d'une ressource non publiée, et d'un manuscrit,
  date sa création, non une publication (ADR 0136, 0137).
- **Identité et lot.** Une notice ne décide pas du sort du lot (ADR 0122) ;
  deux notices différentes sous un même identifiant ne sont pas publiées,
  avec ou sans `--guard` (ADR 0127).
- **Conformité.** Aucun indicateur MARC 21 deviné (ADR 0124, 0132) ; un
  acteur Linked Art sans autorité a pour `id` le nœud local de sa notice,
  qui n'est ni une autorité ni une identité (ADR 0133) ; une sortie ne dit
  aucun identifiant ni aucune nature d'événement que la source ne dit pas
  (ADR 0134) ; une notice que la cible ne sait pas écrire est comptée
  refusée, et une conversion qui ne peut en écrire aucune échoue
  (ADR 0131).
- **Lecture MODS.** Une valeur d'`originInfo` que le lecteur ne lit pas est
  déclarée perdue (ADR 0139).
- **Mesure.** L'oracle sépare l'accord exact, l'affirmation moins précise
  non contraire, la perte et l'erreur (lot V10, T3) ; il compare aussi les
  sorties, non plus seulement la lecture ; une notice compte une fois par
  institution ; aucune borne sous 100 notices communes ; une sortie vide
  n'est plus un verdict fidèle ; `final.sh` et `battery.sh` échouent si une
  étape échoue.

Trois de ces décisions viennent de la présente campagne, faite une
première fois sur le code de la PR 159 : 72 notices de manuscrits ou de
ressources non publiées dont la date était écrite date de publication
(ADR 0137), 8 sorties Linked Art LoC MODS dont un créateur n'avait pas
d'`id` (ADR 0138), et 836 agents et 53 dates de MODS 3.8 que le lecteur
taisait (ADR 0139). Ils ont été trouvés sur les corpus de mise au point.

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

`dev/campaign/final.sh target/corpora target/campaign/v10 2000` : lecture,
export vers chaque cible, invariants de sortie et audit (`run.clj`), oracle
de base (`oracle.py`), mutations (`mutate.clj`, 150 notices par corpus),
schéma Linked Art (`la_validate.clj`), pertes (`losses.clj`, 300 notices).
Toutes les étapes ont abouti (statut 0).

| Corpus | Notices | Cibles | Erreurs d'invariant | Erreurs d'export | Fidèles | Refusées | Non fidèles | Mutations signalées |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| DNB MARC21 | 2 000 | 13 | 0 | 0 | 24 000 | 2 000 | 0 | 3 603 / 3 603 |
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
| **Total** | **16 308** | | **0** | **0** | **169 440** | **27 026** | **0** | **20 552 / 20 556** |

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
2 000 / 2 000, LoC MARC21 2 000 / 2 000, LoC MODS 1 500 / 1 500 (8 erreurs
avant l'ADR 0138), HAL 2 000 / 2 000, museum-digital 1 847 objets et
1 562 `VisualItem`, Städel 469 et 469, YCBA 300 et 300. BnF INTERMARC :
1 989 / 2 000. Les 11 autres sont l'Œuvre écrite en `PropositionalObject`
sous `part_of`, que le schéma n'admet pas là (ADR 0133, résidu déclaré).
Les 39 manifestes IIIF sont des `DigitalObject`, pour lesquels le schéma
publié n'a pas de profil.

## 4. Comparaison avec la conversion des institutions

`dev/oracle/battery.sh corpora target/campaign/v10-oracle`. Chaque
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
  forme normalisée).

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
| LIDO Städel → DC OAI du Städel | 465 | 1 731 | 226 | 4 869 | 1 106 | 0 | 0,65 % |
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
l'INTERMARC et l'UNIMARC, aucune borne sans erreur n'est donnée. Avec une
erreur, la borne binomiale exacte à 95 % est de 0,079 % (INTERMARC,
6 015 notices) et 0,080 % (UNIMARC, 5 964).

**Pertes que Palomar ne déclare pas.** Il en reste 22, toutes LoC MODS →
MARC21 : des noms placés dans un `relatedItem`, que le lecteur déclare
perdus en bloc, sans leurs valeurs, si bien que l'oracle ne les retrouve
pas (`missed-silent`). S'y ajoutent 4 agents BnF et 1 date LoC MODS que
l'institution donne sans texte comparable (`missed-no-text`). Avant
l'ADR 0139, les agents tus étaient 836.

**Par format source**, en réunissant les institutions, notices une fois
chacune :

| Format | Notices | En erreur | Borne (95 %) |
|---|---:|---:|---:|
| MARC21 (DNB, LoC) | 6 891 | 0 | 0,044 % |
| INTERMARC (BnF) | 6 015 | 1 | 0,079 % |
| UNIMARC (BnF) | 5 964 | 1 | 0,080 % |
| LIDO (museum-digital, Städel, YCBA) | 4 265 | 0 | 0,070 % |
| Dublin Core (HAL) | 2 996 | 0 | 0,10 % |
| MODS (LoC) | 1 500 | 0 | 0,20 % |
| IIIF Présentation 3 | 39 | 0 | aucune |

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

## 5. Lots de contrôle

LOTS_DE_CONTROLE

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

Ce qui reste perdu est déclaré, aux 22 noms près de la section 4. Le gros
des pertes MARC est non lu : publication et description matérielle, types
RDA, classifications, données codées. Ces lectures restent après la V1
(lots L4 à L9 de `docs/cleanup/losses-2026-12-22.md`), chacune sous la même
règle : elle n'entre que si les invariants, l'audit et les oracles restent
à zéro erreur.

## 7. Limites résiduelles

Aucune de ces limites n'écrit de valeur fausse au sens de l'ADR 0079 ;
chacune est une perte déclarée, une affirmation moins précise ou un
désaccord expliqué.

- **Garson (BnF 44439843)**, section 4 : le DC écrit créateur, par la zone,
  un graveur que la BnF écrit ici contributeur.
- **Mutation `contributor-to-creator` en DC** (4 sur 20 556), section 3 :
  même cause.
- **L'Œuvre en `PropositionalObject` sous `part_of`** (11 sorties Linked
  Art BnF INTERMARC) : forme admise par le modèle, non par le schéma.
- **22 noms LoC MODS dans un `relatedItem`**, déclarés perdus en bloc sans
  leurs valeurs.
- **Rôle des dates HAL** : 2 716 dates que l'API HAL donne aussi comme
  date de publication, et que Palomar, lisant un `dc:date` sans
  qualification, écrit de nature non dite (ADR 0128) ; comptées perte de
  rôle (`role-missed`), non erreur.
- **Images fixes et musique notée INTERMARC** sans notice MARC21 (1 000 sur
  2 000), section 3.
- **Revue des replis (T7)**, restes sans information fausse : les
  identifiants Linked Art sont tous classés « System-Assigned Number »
  (plus large, non contraire) ; le statut de notice MARC (Leader/05) est
  ramené à `n` pour un code que MARC 21 n'a pas (statut de la notice
  produite, non de la ressource) ; les `id` d'AnnotationPage et
  d'Annotation IIIF sont dérivés de celui du Canvas.
- **IIIF** : 39 manifestes, sans borne ; Présentation 2 non lue.
- **Les tables de mots** (rôles, types d'événement, vocabulaires) restent
  heuristiques : un mot inconnu donne une proposition ou une perte
  signalée, jamais un fait.

## 8. Conclusion

CONCLUSION
