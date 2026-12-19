# Plan de traitement — revue du 2026-12-17

- **Base** : [`audit-2026-12-17-analysis.md`](./audit-2026-12-17-analysis.md), l'analyse de pertinence de la revue du 17 décembre à la révision `41ca536`.
- **Branche** : `claude/beautiful-cori-aephlp`
- **Statut** : terminé (2026-12-19).
- **Langue** : ce plan est en français ; code, docstrings, ADR et messages de commit restent en anglais, selon la convention du dépôt.

## Objectif

Faire de l'audit de fidélité un instrument dont la fiabilité est **mesurée**, et non affirmée, sur des données réelles à grande échelle. À la fin du plan, trois choses sont établies par l'exécution :

1. **La rétention réelle** de chaque couple source → cible sur des milliers de notices de plusieurs institutions, et le comportement du moteur (erreurs, temps, mémoire) sur ces corpus.
2. **La sensibilité de l'audit** : un score de mutation par cible, où chaque mutation sémantique (rôle, champ, date, langue) doit être signalée, et l'accord entre l'audit et un oracle indépendant de Palomar.
3. **L'honnêteté des pertes** : une perte déclarée dit si la cible ne peut pas l'exprimer ou si Palomar ne l'implémente pas ; l'auteur d'une Œuvre n'est plus perdu dans les cibles RDF.

## Règles de travail (pour chaque itération de la boucle)

1. **Reprendre ici.** Lire ce fichier, prendre la **première ligne ⬜** du tableau, la passer en 🔄.
2. **Mesurer avant de corriger.** Une correction de la phase B, C ou D n'existe que si une mesure (banc de mutations, campagne, oracle) l'a reproduite. Le test qui la prouve arrive dans le même diff que le correctif et a été vu **rouge**.
3. **Porte de qualité, à chaque commit** : `clj-kondo --lint src test` à 0 erreur et 0 avertissement ; `cljfmt check src test` propre ; les namespaces de test touchés au vert.
4. **Porte de phase** : la suite complète `clojure -M:sandbox:test` verte.
5. **Un item = un commit** (parfois deux), poussé sur la branche ; le hachage est reporté dans le tableau.
6. **ADR** : jamais de modification silencieuse d'un ADR accepté ; un nouvel ADR (`Amends`/`Supersedes`) et l'index `docs/adr/README.md`.
7. **Garanties** : toute garantie nouvelle ou modifiée donne une ligne dans `docs/guarantees.md` reliée à ses tests, et une entrée dans `CHANGELOG.md`.
8. **Données** : les corpus moissonnés vont dans `target/corpora/` (non versionné), chacun avec son manifeste (URL, date, licence, nombre, SHA-256). Seuls de courts extraits sous licence ouverte compatible (Licence Ouverte, CC0, domaine public) deviennent des fixtures, avec leur provenance dans un README. Requêtes polies : une à la fois par hôte, une pause entre deux, un User-Agent générique.
9. **Plafond** : la phase D ouvre **au plus dix** corrections. Ce qui dépasse est consigné comme limite connue dans le rapport de campagne, pas corrigé.
10. **Ne pas faire** : ouvrir une PR ; forcer un push ; changer un moteur ou un modèle par défaut ; ajouter une dépendance au **moteur** (une dépendance de test ou un script `dev/` est permis) ; ajouter un format ou une fonctionnalité ; réécrire hors du périmètre de l'item.
11. **Item bloqué** (réseau, décision humaine, données inaccessibles) : 🚫 avec la raison, puis l'item suivant.
12. **Fin de la boucle** quand toutes les lignes sont ✅ ou 🚫 : suite complète, statut « terminé », rapport final en bas de ce fichier.

**Environnement.** Si `clojure` est absent : `curl -fsSL -o /tmp/li.sh https://github.com/clojure/brew-install/releases/latest/download/linux-install.sh && bash /tmp/li.sh --prefix /root/.local/clj`, puis `export PATH=/root/.local/clj/bin:$PATH`. Toujours `-M:sandbox:…`. `clj-kondo` et `cljfmt` sont dans `.claude/bin`. Python : `pip install rdflib pymarc` pour l'oracle.

## Décisions verrouillées

| # | Sujet | Choix | Raison |
|---|---|---|---|
| 1 | Oracle indépendant | **Python, `lxml` + `rdflib`**, lisant la **source brute** (et non l'IR de Palomar) et la sortie, sur un petit nombre d'éléments cœur : titre propre, créateur principal, date, identifiant, sujets. | Un oracle écrit avec le code qu'il juge hériterait de ses erreurs. Peu d'éléments, mais lus sans Palomar. |
| 2 | Rôle dans le contrôle par ré-import | Un fait canonique se compare comme **`[champ, rôle, valeur]`**, le rôle étant la coordonnée `:canon/role` de son fragment (ou son absence). `:invented` devient : un fait `[champ, rôle, valeur]` de la sortie que la notice n'énonce pas **sous ce champ et ce rôle**. | Les causes du §3.3 : le rôle ignoré, et l'invention mesurée par valeur seule. |
| 3 | Verdict | `:faithful` garde son sens (rien de perdu sans déclaration, rien d'inventé), mais le rapport donne la **rétention** (présentes / contrôlées) et sépare les pertes déclarées en **`:inexpressible`** (la cible ne peut pas le dire) et **`:unimplemented`** (Palomar ne l'écrit pas). Le texte n'écrit plus « faithful » seul quand un élément cœur est perdu. Nouvel ADR (amende 0065). | Ne pas casser les codes de sortie existants, mais ne plus laisser lire « préservé » là où l'auteur manque. |
| 4 | Auteur dans les cibles RDF | La vue LRMoo écrit la **création d'Œuvre** (`F27_Work_Creation`, `R16_created`, `P14_carried_out_by`) pour les créateurs, chaque agent nommé par `P1` → `E41` → `P190`, y compris l'agent à ISNI natif (ADR 0046 §1). Nouvel ADR. | L'éditeur suit déjà ce schéma (`F30`) ; LRMoo exprime la création de l'Œuvre. |
| 5 | Ce que l'audit juge | L'audit juge **la sortie publiée**, avec les options de `convert` (`--with-proposals`, `--base-iri`), et non une sortie voisine. | §3.4. |
| 6 | Langue et types des littéraux | **Hors périmètre** tant que la campagne ne montre pas une perte de langue cœur ; s'il le faut, déclarée `:unimplemented` plutôt que corrigée. | Éviter l'élargissement : c'est une fonctionnalité, pas un défaut reproduit. |

## Tableau d'avancement

Légende : ⬜ à faire · 🔄 en cours · ✅ fait · 🚫 bloqué

### Phase A — Mesurer (aucune modification de `src/`)

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| A0 | Suite complète à `41ca536`, analyse de pertinence, ce plan | Suite relancée, résultat consigné ; analyse et plan versionnés | ✅ | 1 446 tests, 33 777 assertions, 0 échec |
| A1 | **Moissonneur** `dev/campaign/harvest.py` | Corpus réels dans `target/corpora/`, avec manifeste : BnF SRU (INTERMARC biblio et autorités, UNIMARC), LoC SRU (MARC21, MODS), DNB SRU (MARC21), HAL OAI-PMH (DC), Städel, museum-digital et YCBA OAI-PMH (LIDO), manifestes IIIF (Bodleian, Wellcome, Stanford, Cookbook), EAD et EAC-CPF si une source ouverte répond. Cible : ≥ 20 000 notices au total | ✅ | `dev/campaign/harvest.py` ; ≈ 25 000 notices de 11 sources (BnF, LoC, DNB, HAL, Städel, museum-digital, YCBA, IIIF). EAD et EAC-CPF : aucune source ouverte joignable (Archives Hub, BnF Archives et manuscrits, Calames répondent 403 ou ne répondent pas) |
| A2 | **Campagne** `dev/campaign/run.clj` | Pour chaque corpus et chaque cible acceptée : conversion, audit, verdict, rétention, temps, exceptions, une ligne EDN par notice ; équivalence batch/stream pour MARC et LIDO | ✅ | `dev/campaign/run.clj` ; la base est rejouée depuis un worktree figé à `41ca536`, pour que les corrections ne contaminent pas l'« avant ». Équivalence batch/stream reportée à A5 |
| A3 | **Oracle indépendant** `dev/campaign/oracle.py` | Rétention des éléments cœur par couple source → cible, lue sans Palomar ; matrice de désaccord audit / oracle | ✅ | `dev/campaign/oracle.py` (lxml, rdflib) |
| A4 | **Banc de mutations systématique** | Les mutations de `mutations.clj` étendues en opérateurs par famille de cible (rôle, duplication, champ, date, langue, nœud), appliqués aux corpus réels ; score de mutation par cible | ✅ | `dev/campaign/mutate.clj` : 27 opérateurs sur 6 cibles |
| A5 | **Rapport de campagne** `docs/eval/campaign-2026-12.md` | Chiffres de A2–A4, défauts classés (plantage, perte silencieuse, faux positif, faux négatif, coût), liste des candidats de la phase D | ✅ | Trois corpus complets (6 000 notices × 13 cibles : 0 plantage) ; lot = flux sur MARC21 et LIDO (`dev/campaign/stream.clj`). Les huit autres corpus, relancés après un recyclage du conteneur (LIDO plafonné à 300), complètent le rapport à leur arrivée et entrent dans E1 |
| A✓ | Porte de phase A | Suite complète verte | ✅ | Verte au même code qu'en C✓ (1 449 tests) ; A5 n'ajoute que de l'outillage `dev/` et un rapport |

### Phase B — Rendre l'audit sensible

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| B1 | Ré-import DC, MODS, MARC : comparaison `[champ, rôle, valeur]` et invention par rôle (décision 2) | Les mutations DC, MARC21 et MODS du §3.3 rouges puis signalées ; test de mutation étendu | ✅ | `c8b0a41`, fait avant A5 car déjà reproduit par A4. A trouvé un vrai défaut : un co-créateur écrit en 700 MARC21 revient contributeur ; la perte est maintenant déclarée |
| B2 | Linked Art : intervalles de temps (début, fin) et distinction nom / note ; duplication dans un mauvais rôle | Les trois mutations Linked Art signalées | ✅ | `d17c01f` (avec B3) ; 150 notices Städel réelles restent *faithful* |
| B3 | IIIF : comparaison par champ (`label`, `summary`, paires `metadata`, `requiredStatement`) | Les deux mutations IIIF signalées | ✅ | `d17c01f` : la sortie IIIF est relue par le lecteur IIIF, comme DC |
| B4 | L'audit juge la sortie publiée (décision 5) | Un audit avec `--base-iri` et sans propositions juge ce que `convert` écrit ; test | ✅ | `fidelity-test/the-audit-judges-the-published-output` ; CLI `audit --with-proposals --base-iri` ; la bibliothèque garde `{:with-proposals? true}` par défaut |
| B5 | Rétention et classes de pertes déclarées (décision 3), ADR 0068 | Rapport d'audit avec rétention et `:inexpressible` / `:unimplemented` ; texte du verdict ; garanties | ✅ | `fidelity-test/the-audit-measures-retention-and-the-causes-of-loss`, ADR 0068. Bovary → Turtle : rétention 11,9 %, 1 286 pertes `:unimplemented`, « faithful as declared … but agent, date, title ». Restent 59 pertes non classées (LIDO → Linked Art) |
| B✓ | Porte de phase B | Score de mutation de A4 recalculé ; suite complète verte | ✅ | Suite : 1 448 tests, 0 échec après correction de la convention de docstrings. Mutations sur 150 notices réelles, base → après B : loc-marc21 DC 378→545/635, MARC21 364→679/680, MODS 413→548/696 ; HAL DC 450→749/899 ; Linked Art et N-Triples inchangés (39/408, 139/600 ; 391/407, 450/450). Total comparable 2 624→3 540/4 775 (55 %→74 %). Restent manqués : DC creator→contributor (une perte sans valeur l'excuse), Linked Art `maker-also-about`/`drop-one-type`, MODS `title-to-alternative` (le lecteur prend l'alternatif pour le titre propre) : candidats D |

### Phase C — Ne plus perdre l'auteur

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| C1 | Création d'Œuvre et agents nommés dans la vue LRMoo (décision 4), ADR 0069 | MARC21, UNIMARC et INTERMARC → RDF : le créateur nommé est dans le graphe ; la perte « not expressible » disparaît pour lui ; oracle de A3 recalculé | ✅ | `palomar.plugins.creation`, ADR 0069, `events-test/the-creator-carries-out-the-creation-of-what-the-record-carries`. Acteur : la Personne ISNI nommée, sinon l'agent local de l'occurrence (ADR 0063). Statut du lien WEMI prolongé : affirmé pour INTERMARC à Œuvre identifiée, proposé pour MARC21/UNIMARC. Fixtures → Turtle : Bovary 30→2 créateurs déclarés perdus (faits seuls) ; UNIMARC Verne 77→36 avec propositions (restent des contributeurs) |
| C✓ | Porte de phase C | Suite complète verte | ✅ | 1 449 tests, 33 850 assertions, 0 échec |

### Phase D — Défauts reproduits par la campagne (au plus dix)

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| D1 | HAL → MARC21 / MODS : relation de même valeur qu'un identifiant comptée « déplacée » | extrait HAL en fixture ; audit fidèle | ✅ | Faux positif de l'audit, pas perte silencieuse : la relation n'est pas écrite (déclaré), sa valeur est dans la sortie au titre de l'identifiant. `fidelity-test/a-value-written-for-another-field-is-not-misplaced` ; HAL réel → MARC21/MODS 500/500 fidèles (base : 2 000/2 000 signalées) ; score DC inchangé (749/899). Le 010 devient D10 |
| D2 | Linked Art : éditeur à ponctuation ISBD compté perdu | extrait loc en fixture ; audit fidèle | ✅ | Faux positif de l'audit : Linked Art écrit le nom sans la ponctuation finale. `fidelity-test/a-value-written-without-its-isbd-punctuation-is-present` ; 500 notices loc → Linked Art 500/500 fidèles (base 1 323/2 000) ; mutations Linked Art 39/408 → 43/600 (plus de notices mutables). Reste, hors liste : le `$b` d'un 264 de distribution perdu sans déclaration vers DC, MARC21, MODS (4/500) |
| D3 | Audit RDF : titre et date écrits comptés comme déclarés perdus (texte de B5 faux) | Bovary → Turtle : titres et dates présents | ✅ | `fidelity-test/an-rdf-view-writes-the-title-and-the-date-it-declares-nothing-of` ; Bovary → Turtle : perdus « cœur » 30 titres + 30 dates + 2 auteurs → 2 auteurs, rétention 11,9 % → 19,5 % ; mutations N-Triples loc inchangées (465/481) |
| D4 | Audit : une perte sans valeur sur `:canon/agent` excuse tout agent déplacé ou supprimé (DC, MARC21) | mutations créateur → contributeur (DC) et entrée secondaire supprimée (MARC21) signalées sur notices réelles | ✅ | DC : opérateur du harnais cassé (XML invalide → `:audit-error`), corrigé : 150/150 HAL, 90/90 loc. MARC21 : la perte de rôle d'un co-créateur (aspect `:qualifier`) excusait la 700 supprimée ; une perte d'aspect qualificatif, granularité ou provenance n'excuse plus l'absence de la valeur : 150/150 HAL, 74/74 loc |
| D5 | Lecteur MODS : `titleInfo type="alternative"` lu comme titre propre | mutation titre → alternatif signalée | ✅ | seul le `titleInfo` sans type est le titre propre ; alternative, abbreviated, translated (≈ 530 sur 2 000 notices loc-mods) gardés en natif `:mods/variant-title`. Mutation : 150/150 HAL, 148/148 loc (0/148 avant) |
| D6 | Audit Linked Art aveugle à un agent ajouté en sujet et à un type retiré | mutations `maker-also-about`, `drop-one-type` signalées | ✅ | sur notices bibliographiques, artefact du harnais (opérateur sans effet, JSON re-sérialisé compté « appliqué ») : corrigé. Sur LIDO, `drop-one-type` déjà vu ; `about`/`represents` lus aussi sur l'objet : `maker-also-about` 141/141 Städel (0/150), `name-to-statement` 150/150 (1/150). Hors D6, consignés : `dates-swapped` 58/149 (intervalle inversé dans une même année), N-Triples LIDO `appellations-swapped` 2/150 |
| D7 | DNB → DC : titre uniforme (240) écrit en `dc:title` sans déclaration | extrait DNB en fixture ; audit fidèle | ✅ | faux positif de l'audit, déjà levé par D1 : le 240 vaut le 245, DC écrit le titre et déclare le titre uniforme perdu. Les 66 signalements (64 notices) sont fidèles ; cas figé en test (rouge sur 55a3de0, vert après D1) |
| D8 | Linked Art bibliographique : date de publication jamais « en rôle » pour l'oracle | défaut d'exporteur corrigé, ou oracle corrigé et la raison écrite | ✅ | oracle en faute : Linked Art place la publication d'un texte dans `used_for` (activité classée Publishing, AAT 300054686), pas dans sa création ; l'oracle ne lisait que `produced_by`/`created_by`. Corrigé : date en rôle loc → Linked Art 0 % → 99,8 %. Consigné : le `timespan` de publication n'a que son libellé, sans bornes |
| D9 | L'auteur reste absent du RDF publié des notices réelles (Œuvre seulement proposée ; C1 en hérite le statut) | décision de l'utilisateur, puis test sur extrait BnF | ✅ | option B retenue par l'utilisateur (ADR 0070) : l'Expression qu'incarne la Manifestation est celle de la notice, R4 affirmé, et l'auteur porte sa création (F28) affirmée ; l'Œuvre, qui regroupe les éditions, reste proposée ; un traducteur nommé renvoie la création de l'auteur sur l'Œuvre ; INTERMARC sans 145 reçoit la même chaîne. Auteur en rôle dans le N-Triples publié (500 notices) : loc MARC21 0,0 % → 98,6 %, BnF INTERMARC 0,3 % → 86,4 % ; verdicts tous fidèles ; hors vitrine BnF, 217/220 notices ont leur Expression (0 avant). Suite complète verte (1 456 tests) |
| D10 | Export MARC21 : tout identifiant écrit en 010 (LCCN), une URL ou un DOI compris | identifiant écrit dans un champ qui ne lui attribue pas un type faux (024 8_), relu comme identifiant | ✅ | identifiant écrit en 024, premier indicateur 8 (type non précisé), seul indicateur que l'export pose ; 024 `$a` relu comme identifiant. Suite complète : 1 455 tests verts (compte de fixtures porté à 43 après D1-D2) |

### Phase E — Clore

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| E1 | Campagne rejouée sur l'état final | Rapport de campagne : colonnes « avant » et « après » | ✅ | `1d06d62` ; §8 du rapport : 11 corpus, 14 624 notices × 13 cibles, 0 erreur d'export ; notices signalées 4 878 → 132 ; mutations vues 58,5 % → 95,3 % ; créateur en rôle en N-Triples 0 % → 67,7–98,7 % (MARC21, INTERMARC, UNIMARC), toujours 0 % depuis DC. Restes consignés comme limites |
| E2 | `guarantees.md`, `CHANGELOG.md`, README (statut) | À jour, chaque garantie reliée à ses tests | ✅ | `f0c9944` ; garanties : état du 2026-12-19, compte des fixtures 44 ; CHANGELOG : la campagne (A1–A5, E1) ; README : paragraphe du troisième audit. `guarantees-test` vert |
| E✓ | Porte finale et rapport | Suite complète verte ; rapport final ci-dessous | ✅ | 1 456 tests, 33 935 assertions, 0 échec ; clj-kondo 0 erreur, 0 avertissement ; cljfmt propre |

## Rapport final

Les trois objectifs sont établis par l'exécution, le troisième en partie.

**La rétention réelle est mesurée.** Onze corpus ouverts (≈ 28 000 notices
moissonnées, 14 624 rejouées sur treize cibles chacune) passent avant et après
sans une erreur d'export. Les seules erreurs d'import, IIIF, sont des refus
explicites (Présentation 2) ou des pages 404 du moissonneur. La rétention
des cibles RDF reste basse mais elle est désormais dite : de 4–12 % à 8–16 %
selon la source, chaque valeur absente déclarée et classée `:inexpressible`
ou `:unimplemented` (ADR 0068).

**La sensibilité de l'audit est mesurée.** Sur 150 notices par corpus, les
mutations signalées passent de 58,5 % à 95,3 % (11 417/19 507 →
20 720/21 751), avec les mêmes opérateurs des deux côtés ; DC, MARC21 et
MODS atteignent 100 % sur les corpus MARC, à une mutation près (loc → MARC21,
679/680). Les notices signalées
passent de 4 878 à 132 : les 4 878 étaient presque toutes des faux positifs
de l'audit lui-même (D1, D2, D7), découverts par la campagne et non par la
suite de tests. Des 132 qui restent, 96 sont un vrai défaut que l'audit voit
désormais (UNIMARC → MARC21, un rôle générique écrit en `$e`).

**L'auteur n'est plus perdu dans le RDF de la famille MARC.** En rôle dans
le N-Triples publié : LoC 0 → 98,2 %, BnF UNIMARC 0 → 98,7 %, BnF INTERMARC
0 → 84,5 %, DNB 0 → 67,7 % (les traductions gardent l'auteur sur une Œuvre
proposée, choix de l'option B, ADR 0070). Depuis Dublin Core, MODS et IIIF il
reste à 0 % : la règle de création ne couvre que la famille MARC.

**Ce que le plan n'a pas fait**, par sa règle 9 (dix corrections au plus en
phase D, toutes prises) et sa règle 10 (aucune fonctionnalité nouvelle) :
la création pour DC, MODS et IIIF ; les sujets (aucun `:canon/subject`,
le plus gros manque mesuré) ; IIIF Présentation 2 ; le rôle générique
UNIMARC → MARC21 ; les angles morts restants de l'audit (créateur ↔
contributeur en loc-mods, dates d'une même année en Linked Art, acteurs P14
échangés quand leurs noms se recouvrent, plusieurs opérateurs sur YCBA), tous
listés au §8 du rapport de campagne avec leurs chiffres. Ce sont les
candidats d'un cycle suivant ; chacun demande d'abord une décision de
périmètre, pas un correctif.

**Méthode.** La base est rejouée depuis un worktree figé à `41ca536`,
l'oracle lit la source brute sans le code de Palomar, et chaque correctif de
D est arrivé avec un test vu rouge. Deux des dix « défauts » D ont été
tranchés contre l'outil de mesure (D6 côté bibliographique, D8), et quatre
contre l'audit (D1, D2, D4 côté DC, D7) : la campagne a corrigé ses propres
instruments autant que le moteur. Le conteneur a été recyclé plusieurs fois
pendant la campagne ; la version finale a tourné sur trois workers pendant
une session active.
