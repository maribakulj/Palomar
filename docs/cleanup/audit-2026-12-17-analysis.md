# Pertinence de la « Revue architecturale, technique et scientifique de Palomar » (17 décembre 2026)

**Révision examinée :** `41ca536`, la même que celle de la revue · **date :** 17 décembre 2026 · **reproductions :** `dev/audit-2026-12-17/`

## 0. Ce que cette analyse a pu lire, et ce qu'elle a fait

La revue m'est parvenue tronquée : environ 1 066 lignes centrales n'ont pas été transmises, et avec elles le détail des « sept défauts ou limites reproduits » que son auteur annonce. Je n'ai donc pas pu contre-expertiser ces sept points un par un. J'ai lu les parties visibles (les chiffres d'ouverture, la grille de notes, la proposition de recherche, le verdict), j'ai vérifié tout ce qui était vérifiable, et j'ai cherché moi-même, par l'exécution, les défauts que la revue désigne en termes généraux : un audit de fidélité qui « nécessite encore un renforcement avant de pouvoir servir de dispositif de certification documentaire », et un écart entre la puissance des concepts et le niveau de preuve. Ce qui suit distingue toujours ce qui est vérifié, ce qui est reproduit, et ce qui reste un jugement.

## 1. Les chiffres de la revue sont exacts

Tous les nombres d'ouverture se vérifient sur `41ca536` : 26 317 lignes dans 83 fichiers de `src/`, 31 606 lignes dans 144 fichiers de `test/`, 750 fichiers versionnés, 67 ADR, 12 formats d'entrée et 18 de sortie (`palomar formats`), licence Apache 2.0, commit daté du 17 décembre 2026. Le bilan de 1 446 tests est celui que le dépôt documente ; la suite complète a été relancée ici (résultat en §6). La revue dit honnêtement n'avoir exécuté que 214 tests et aucun banc externe massif ; c'est précisément ce que cette analyse ajoute.

## 2. Le diagnostic central est juste, la grille de notes est trop généreuse

Le verdict de la revue, « montrable à des institutions, pas encore confiable sans supervision », et son principal grief, l'écart entre concepts et preuve, sont justes, et ils rejoignent ceux de l'audit du 14 décembre (`audit-2026-12-14.md`). Ses recommandations (identité documentaire, vérification sémantique, évaluation indépendante, expérimentation institutionnelle) sont celles que la feuille de route 2026-2027 nomme déjà comme portes de la V1 : la revue confirme la direction, elle n'en propose pas de nouvelle.

La grille de notes, en revanche, ne résiste pas à l'exécution. « Stratégie de test 9/10 » et « Qualité de l'ingénierie 8,5/10 » sont contredites par le banc de mutations du §3.3 : sur une suite de 1 446 tests verte, onze sabotages délibérés d'exportateurs sur quatorze passent l'audit de fidélité avec le verdict *faithful*. « Interopérabilité effective 7,5/10 » est contredite par le §3.1 : un graphe LRMoo issu d'une notice MARC21 ou INTERMARC ordinaire ne contient pas l'auteur de l'Œuvre. L'audit du 14 décembre, qui avait exécuté, notait 7,5 pour les tests et 6 pour l'interopérabilité ; les faits nouveaux plaident pour ces notes-là, pas pour celles de la revue. Ces notes restent des jugements ; ce qui compte, c'est que les deux points les plus hauts de la grille sont ceux que les mesures démentent.

## 3. Constats reproduits ici

### 3.1 « Faithful » ne veut pas dire « préservé » : l'auteur disparaît des sorties RDF

Les 30 notices INTERMARC *Madame Bovary* de la BnF (fixture du dépôt) converties en Turtle : 1 460 valeurs contrôlées, 174 présentes, 1 286 « reported », 0 inexpliquée, verdict `faithful`. Le nom « Flaubert » n'apparaît dans aucune des sorties RDF (N-Triples, Turtle, JSON-LD, CRM), alors que 29 nœuds `E21_Person` portent l'ISNI de Flaubert, sans aucun nom. Une notice MARC21 minimale (`100 Hugo, Victor`, `245`, `264`, `600`, `700`) donne en N-Triples une Œuvre, une Expression, une Manifestation et l'éditeur, mais ni Hugo ni l'illustrateur : 6 valeurs présentes sur 29, verdict `faithful`.

Le verdict est exact au sens que lui donne l'ADR 0065 (« rien de perdu sans être déclaré »), mais un lecteur institutionnel lira *faithful* comme « préservé ». Une conversion qui perd l'auteur d'une Œuvre n'est pas fidèle, même déclarée.

### 3.2 Une perte déclarée n'est pas une perte justifiée

La perte de l'auteur est déclarée avec le message « `:canon/agent not expressible in the LRMoo RDF export` ». C'est faux : LRMoo l'exprime (création d'Œuvre `F27`, `R16`, `P14_carried_out_by`), et le graphe le fait déjà pour l'éditeur (`F30` → `P14` → `E39` nommé par `P1`/`E41`). Pour l'agent à ISNI natif, l'ADR 0046 §1 décide qu'il « nomme le premier créateur de la notice » ; `agents/identified` le fait, mais la vue RDF n'écrit jamais ce nom. L'audit compte toute perte déclarée comme justifiée : il ne distingue pas ce que la cible ne peut pas dire de ce que Palomar n'a pas implémenté. Le premier cas est une limite de format, le second un défaut, et le rapport les confond.

### 3.3 Le banc de mutations : onze angles morts sur quatorze

`dev/audit-2026-12-17/mutations.clj` enveloppe le rendu d'un exportateur d'une réécriture volontairement fausse, puis relance l'audit. Le test existant (`fidelity-mutation-test`) couvre la suppression d'une valeur, le déplacement complet auteur → sujet et l'invention d'une valeur nouvelle ; ces cas sont bien attrapés. Le banc vise ce qu'il ne couvre pas :

| Cible | Mutation | Verdict après mutation |
|---|---|---|
| DC | auteur **aussi** écrit en sujet | faithful |
| DC | auteur rétrogradé en contributeur | faithful |
| DC | date déplacée en `dc:coverage` | flagged |
| MARC21 | vedette principale 100 → 700 | faithful |
| MARC21 | illustrateur 700 promu en 100, auteur en 700 | faithful |
| MARC21 | auteur dupliqué en 600 (sujet) | faithful |
| MARC21 | titre propre 245 → 246 | flagged |
| MODS | auteur dupliqué en `<subject><name>` | faithful |
| MODS | titre propre typé `alternative` | faithful |
| N-Triples | une appellation dupliquée sur une autre Œuvre | flagged |
| IIIF | `label` et `summary` permutés | faithful |
| Linked Art | le créateur aussi écrit comme ce que l'image représente | faithful |
| Linked Art | dates de production permutées (début ↔ fin) | faithful |
| Linked Art | titre écrit comme note (`identified_by` → `referred_to_by`) | faithful |

Les causes se lisent dans `fidelity.clj`. Le contrôle de « rôles » par ré-import compare des couples `[champ canonique, valeur]` : or l'auteur, le contributeur et l'illustrateur sont tous `:canon/agent`, leur rôle étant porté par une coordonnée `:canon/role` que la comparaison ignore. La classe `:invented` ne retient qu'une valeur que la notice n'énonce *nulle part* : une valeur dupliquée dans un mauvais rôle n'est donc jamais inventée. Linked Art ne contrôle ni les intervalles de temps ni la distinction nom/note ; IIIF ne compare que des ensembles de chaînes. Quatre mutations n'ont rien changé, et ce sont aussi des constats : la sortie DC n'écrit aucun sujet (le 600 est perdu, déclaré), MODS n'écrit aucun `roleTerm`, et les sorties RDF n'ont **aucune** étiquette de langue ni aucun type de données, si bien que l'audit, qui ignore langue et type par construction (`term`), ne pourrait pas les voir.

### 3.4 L'audit ne juge pas la sortie que `convert` écrit

`audit-record` observe l'export avec `:with-proposals? true` et sans `--base-iri` ; `convert` écrit par défaut sans les propositions, et avec la base IRI de l'institution quand elle est donnée. Un défaut propre au chemin publié (nommage sous base IRI, filtrage des propositions) échappe donc à l'audit. Ce n'est pas un défaut observé, c'est un trou dans ce que le verdict couvre.

### 3.5 Aucune mesure de l'audit sur données réelles à grande échelle

Tous les tests de fidélité tournent sur des fixtures de quelques notices. Aucun document ne mesure, sur des milliers de notices réelles et pour chaque couple source → cible, le taux de rétention, le taux de verdicts *faithful*, ni le désaccord entre l'audit et un oracle indépendant de Palomar. C'est la condition pour que l'audit devienne un dispositif de certification, et c'est ce que le plan met en premier.

## 4. Sur la méthode

L'audit du 14 décembre recommandait de « ne pas convertir chaque audit en une nouvelle série de lots », mais en un petit nombre d'invariants globaux. Son plan de remédiation a été exécuté en un jour, et il a laissé intacts les angles morts du §3.3, parce qu'il testait les mutations qu'il avait imaginées. La revue du 17 décembre, transformée telle quelle en lots, reproduirait ce cycle. Le plan qui suit fait l'inverse : il commence par mesurer (corpus réels, oracle indépendant, mutations systématiques), il ne corrige que ce que la mesure reproduit, et il plafonne le nombre de corrections ouvertes. Aucun nouveau format, aucune nouvelle fonctionnalité.

## 5. Verdict sur la pertinence

La revue est **pertinente dans son diagnostic et dans sa direction**, **exacte dans ses chiffres**, **trop généreuse dans sa notation** des tests, de l'ingénierie et de l'interopérabilité, et, pour ce qui a été transmis, **sans proposition d'action que la feuille de route n'ait déjà**. Son affirmation la plus importante, que l'audit de fidélité n'est pas encore un dispositif de certification, est confirmée ici plus fortement qu'elle ne la formule : l'audit déclare *faithful* des conversions qui perdent l'auteur, et laisse passer onze sabotages sur quatorze. Le plan de traitement est dans [`remediation-2026-12-17.md`](./remediation-2026-12-17.md).

## 6. Exécution de la suite de tests

`clojure -M:sandbox:test`, Java 21, à `41ca536` : **1 446 tests, 33 777 assertions, 0 échec, 0 erreur**. Le chiffre de la revue (33 776) diffère d'une assertion, sans portée. La suite est verte, et c'est le point : aucun des constats du §3 n'y est visible.
