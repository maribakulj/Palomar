# Plan de consolidation — revue du 2026-12-20

- **Base** : revue indépendante de Palomar au commit `0300f8d` (fin du plan
  [`remediation-2026-12-17.md`](./remediation-2026-12-17.md)). 139 tests et
  1 676 assertions rejoués par la revue sans échec ; la correction de
  l'invention d'un rôle par réutilisation d'une valeur a été vérifiée.
- **Branche** : `claude/beautiful-cori-aephlp`
- **Statut** : terminé (2026-12-20) ; trois points attendent un arbitrage (rapport final).
- **Langue** : plan en français ; code, docstrings, ADR et messages de commit
  en anglais.

## Objectif

Consolider avant fusion. Ce qui a été fait depuis le 17 décembre est gardé :
la campagne sur corpus réels, la classification des pertes, le contrôle des
rôles, la distinction entre l'identité de l'Expression d'une notice et le
regroupement hypothétique des Œuvres. Ce plan corrige, dans cet ordre :

1. **le noyau et ses garanties** (identité des notices, entrée vide, langue
   des littéraux, ré-import, coût, provenance) ;
2. **la responsabilité attestée par la source**, séparée de son
   interprétation ontologique (conséquences de l'ADR 0070) ;
3. **les instruments de mesure** de la campagne ;

puis seulement relance la campagne complète. Aucun chantier d'extension de
format n'est ouvert. La proposition d'un modèle canonique des sujets est
préparée à part et attend un arbitrage avant toute implémentation.

## Reproduction (avant tout correctif)

Chaque défaut a été reproduit à `0300f8d`, par exécution
(`clojure -M:sandbox:dev`, scripts hors dépôt) ou par lecture quand le code
le montre sans ambiguïté :

| # | Défaut | Reproduction |
|---|---|---|
| R1 | Deux notices MARC21 de même 001 et de 003 différents fusionnent | collection de deux notices, 001 `4610784`, 003 `DLC` et `OCoLC` : ids `[:marc/r4610784 :marc/r4610784]` ; l'id ne lit que le 001 (`marc21/record-id`) |
| R2 | `<not-a-marc-record/>` passe pour une conversion réussie | `pivot` : 0 notice ; `audit` → DC : `{:records 0 :retention 1.0}`, verdict `:faithful` ; `validate` : `:failed? false`, 0 diagnostic |
| R3 | La langue et le type d'un littéral RDF ne comptent pas | `fidelity/term` compare le littéral « sa langue et son type mis à part » : une appellation écrite `@de` au lieu de `@fr` est attendue |
| R4 | `carry-records` perd sans le dire les décisions d'une notice absente du ré-import | 1 notice curée (3 décisions), ré-import vide : 0 notice, rapport vide |
| R5 | Le SHA-256 de la source entière est recalculé pour chaque notice d'un lot | `convert/to-wemi` : `(mapv #(… (with-source-digest % source)) …)`, une empreinte de tout le document par notice |
| R6 | `--require-provenance` contrôle N-Triples mais pas N-Quads ni TriG | `unsourced-facts` saute toute cible `:history?` ; or le graphe `facts` de N-Quads et TriG énonce des faits |
| R7 | `run.clj` audite une autre sortie que celle qu'il écrit | export `{}` (faits seuls), mais `(fid/audit-record to rec ingest)` prend l'arité `{:with-proposals? true}` |
| R8 | La rétention agrégée de la campagne oublie les pertes à l'import | `summarise` : présents / contrôlés ; l'audit, lui, divise par contrôlés + pertes d'import. Les pertes d'import de toute la page sont passées à chaque notice |
| R9 | L'oracle n'aligne ni les notices ni les entités | une permutation des auteurs de deux notices obtient 100 % (vérifié par la revue) : l'oracle cherche la chaîne dans tout le document |
| R10 | `rdf_out` de l'oracle mesure des chaînes, pas des rôles | sujets « en rôle » = tout littéral ; date « en rôle » = une année présente dans un littéral |
| R11 | Résultats de campagne non publiés, populations avant/après non appariées | sorties dans `target/` seulement ; une ligne `0/0 → 150/150` entre dans le total « après » sans contrepartie « avant » |
| R12 | Un agent principal MARC21 `$4 trl` est proposé créateur de l'Œuvre | 100 `$4 trl` → `F27_Work_Creation —P14→` lui, proposée ; audit N-Triples `:faithful` |
| R13 | Un agent principal `$4 edt` reçoit la création d'un auteur | 100 `$4 edt` → `F28_Expression_Creation —P14→` lui, affirmée ; audit `:faithful` |
| R14 | Un traducteur explicite en 700 ne reçoit aucune création | 100 `aut` + 700 `$4 trl` : seule la création de l'Œuvre par l'auteur, proposée ; rien pour le traducteur |
| R15 | Le changement de clé d'Expression (ADR 0070) n'a pas de migration | une ancienne Expression partagée devient une Expression par notice ; `ids-map` (ADR 0066) traduit un id en un id, pas en plusieurs |

Cause commune de R12–R14 : au socle, l'entrée principale vaut `:canon/role
:creator` quel que soit son relateur, et la règle de création (ADR 0069,
0070) lit cette valeur comme « auteur ». Le relateur attesté (`f100_4`
`edt`) n'existe qu'en natif.

## Règles de travail

1. **Reprendre ici** : première ligne ⬜, passée en 🔄.
2. **Test rouge d'abord.** Chaque correctif arrive avec le test qui reproduit
   son défaut, vu rouge sur l'état d'avant, dans le même commit.
3. **Porte de qualité à chaque commit** : `clj-kondo --lint src test` à 0/0,
   `cljfmt check src test` propre, namespaces de test touchés au vert.
4. **Porte de phase** : suite complète `clojure -M:sandbox:test` verte.
5. **Un item = un commit** (parfois deux), poussé ; hachage reporté ici.
6. **ADR** : un ADR accepté n'est jamais modifié en silence : nouvel ADR
   (`Amends`), index `docs/adr/README.md` annoté.
7. **Garanties** : toute garantie nouvelle ou modifiée a sa ligne dans
   `docs/guarantees.md`, reliée à ses tests, et une entrée `CHANGELOG.md`.
8. **Instruments avant campagne** : la campagne exhaustive n'est relancée
   qu'après les phases B à D.
9. **Ne pas faire** : PR, push forcé, nouveau format ou extension de format,
   nouvelle dépendance du moteur, implémentation d'un modèle des sujets.
10. **Item bloqué** : 🚫 avec la raison, puis l'item suivant.

## Décisions verrouillées

| # | Sujet | Choix | Raison |
|---|---|---|---|
| 1 | Identité d'une notice MARC21 | Le 001 **et** le 003 quand il existe : `:marc/r<001>` sans 003, `:marc/r<001>-o<003>` avec (slug et empreinte comme aujourd'hui). Les ids des notices à 003 changent : la migration est documentée avec celle des Expressions (C4). | Le 001 n'est unique que dans l'organisme que nomme le 003. |
| 2 | Entrée sans notice | Un document que le lecteur ne reconnaît pas (racine hors du format) est refusé (erreur, code de sortie 2). Un document reconnu mais vide donne 0 notice ; `validate` échoue (diagnostic d'erreur `:source/no-record`), l'audit ne rend pas `:faithful` (verdict `:unchecked`, rétention absente). | « Rien contrôlé » ne peut se lire « rien perdu ». |
| 3 | Identité d'un terme RDF contrôlé | Littéral = forme normalisée + langue (minuscules) + type de donnée (`xsd:string` équivaut à l'absence de type). La langue attendue d'une appellation est celle que la notice donne à ce titre. | Une langue changée est une valeur changée. |
| 4 | Graphes de faits et graphes historiques | `--require-provenance` contrôle tout graphe qui **énonce** des faits : N-Triples, Turtle, JSON-LD, et le graphe `facts` de N-Quads et TriG. PROV-O et EDN, qui consignent des assertions sans les énoncer, restent hors contrôle. | ADR 0029 : seul le graphe `facts` énonce. |
| 5 | Responsabilité attestée / interprétation | Le socle garde le relateur attesté de chaque occurrence d'agent (`:canon/relator`, code MARC normalisé : `aut`, `trl`, `edt`…), affirmé, quel que soit le sort de l'interprétation. La création n'est interprétée que d'un relateur qui la dit : auteur (aucun relateur, `aut`, `cre` et équivalents INTERMARC/UNIMARC) → création de l'Œuvre ou de l'Expression (ADR 0069/0070) ; traducteur (`trl`) → création de l'Expression de la notice (F28), affirmée ; tout autre relateur (`edt`…) → aucune création, la responsabilité restant attestée au socle et déclarée perdue là où la cible ne l'écrit pas. Nouvel ADR 0071 (amende 0069 et 0070). | Ne pas faire dire à l'ontologie plus que la source ; ne pas perdre ce que la source dit. |
| 6 | Contrôle de l'interprétation | L'audit RDF vérifie que l'acteur d'une création porte un relateur attesté compatible ; sinon la création est signalée (`:misattributed`). | Les cas R12–R14 passaient « fidèles ». |
| 7 | Migration des ids d'Expression | Documentée dans l'ADR 0071 et outillée : une table *ancien id → nouveaux ids* (1 → n) tirée d'un IR ancien et de son ré-import, avec la notice de chaque nouvel id ; `ids-map` reste l'outil du changement de schéma (1 → 1). | Une Expression partagée se scinde ; un renommage 1 → 1 ne le dit pas. |
| 8 | Campagne : populations appariées | Avant/après se compare sur les mêmes notices et les mêmes opérateurs appliqués des deux côtés ; ce qui n'existe que d'un côté est compté à part. | R11. |
| 9 | Résultats publiés | Manifestes des corpus (sans les données), résumés, oracle et mutations agrégés versionnés sous `docs/eval/campaign-2026-12/`, avec la commande qui les reproduit. | Reproductibilité. |

## Tableau d'avancement

Légende : ⬜ à faire · 🔄 en cours · ✅ fait · 🚫 bloqué

### Phase B — Noyau et garanties

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| B1 | Identité MARC21 par 001 + 003 (décision 1) | Deux notices de même 001 et de 003 différents : deux ids de notice, deux Manifestations | ✅ | `from-qualified-identifier` : `:marc/o<003>-<001>-h…` ; l'export MARC21 réécrit le 003 (aller-retour stable). `record-id-test/one-control-number-from-two-organisations-is-two-records`, vu rouge |
| B2 | Entrée sans notice (décision 2) | `<not-a-marc-record/>` refusé ; collection vide : `validate` échoue, audit `:unchecked` sans rétention | ✅ | Racine non MARC21 refusée (`:container?` de `marcxml/parse-records`) ; `validate` : erreur `:source/no-record` ; audit `:unchecked` (sortie 3), rétention nil. Le flux (`stream-records`) ne contrôle pas la racine : 0 notice, sans refus |
| B3 | Langue et type des littéraux RDF dans l'audit (décision 3) | Mutation `@fr` → `@de` signalée sur N-Triples, Turtle, JSON-LD, N-Quads, TriG | ✅ | `fidelity/term` : forme, langue, type ; langue attendue = celle que la notice donne au titre. Défaut d'exporteur révélé et corrigé : le titre perdait sa langue dans les graphes propositions et historique de N-Quads/TriG. `fidelity-mutation-test/the-audit-sees-a-literal-s-language-and-datatype`, vu rouge (8 mutations) |
| B4 | `carry-records` : notice absente du ré-import | Ses décisions sont rapportées (`:outcome :record-absent`), le CLI sort en 1 | ✅ | `:orphaned` / `:reason :record-absent` (motif plutôt qu'un nouvel `:outcome`, pour que le résumé et la sortie 1 du CLI le comptent) ; `reimport-test/a-record-absent-from-the-re-import-reports-its-decisions`, vu rouge |
| B5 | Empreinte de la source calculée une fois par lot | Test : l'empreinte est calculée une fois quel que soit le nombre de notices ; mesure avant/après sur 2 000 notices | ✅ | Empreinte prise une fois dans `pivot-imported`. 2 079 notices MARC21 (3,1 Mo) : import 19,5 s → 1,3 s. `convert-test/a-batch-digests-its-source-once`, vu rouge (231 empreintes pour 231 notices) |
| B6 | `--require-provenance` sur les graphes de faits (décision 4) | N-Quads et TriG refusés comme N-Triples ; PROV-O accepté | ✅ | `:facts-graph?` des exporteurs N-Quads/TriG ; `stated-facts` : faits en vigueur du graphe facts. `convert-test/a-dataset-s-facts-graph-needs-provenance-as-n-triples-does`, vu rouge |
| B✓ | Porte de phase B | Suite complète verte | ✅ | 1 463 tests, 33 999 assertions, 0 échec |

### Phase C — Responsabilité attestée et interprétation (ADR 0071)

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| C1 | Relateur attesté au socle (`:canon/relator`), MARC21, UNIMARC, INTERMARC | 100 `$4 edt`, 700 `$4 trl` : relateur affirmé dans l'IR ; MARC21 et MODS l'écrivent, DC le déclare perdu ; l'audit par ré-import le compare | ✅ | `palomar.plugins.relators` : un `:canon/relator` affirmé par code sur le fragment d'agent (MARC21 `$4`/`$e` ; UNIMARC/INTERMARC : auteur → `aut`, traducteur → `trl`, tout autre code dans son schéma, `unimarc:340`). MARC21 l'écrit en `$4` ; DC, MODS et RDF le déclarent perdu (MODS : écrire `roleTerm` sans le relire serait une écriture non contrôlée, le lire une extension de format, hors cycle). Ré-import : relateur lié à son agent. `relators-test`, vu rouge (11 échecs) |
| C2 | Interprétation de la création par relateur (décision 5) | R12 : pas de création d'Œuvre pour `trl` principal, création de l'Expression par lui ; R13 : aucune création pour `edt` ; R14 : F28 du traducteur affirmée | ✅ | Auteur : relateur auteur, ou entrée principale sans relateur, quel que soit le champ ; traducteur → F28 affirmée, les auteurs créent alors l'Œuvre ; autre relateur → aucune création. `created_by` Linked Art suit la même lecture. Limite : la clé de l'Œuvre lit toujours l'entrée principale (ADR 0071). `creation-test`, R12–R14 vus rouges (6 échecs) |
| C3 | Audit de l'interprétation (décision 6) | Une création dont l'acteur n'a pas le relateur qui la justifie est signalée | ✅ | `:misattributed` sur sortie RDF (F27/F28 ; en CRM pur, E65 seul) et Linked Art ; le verdict signale. Mutations vues rouges : relateur du socle contredisant la création, `created_by` Linked Art forgé |
| C4 | Migration des ids d'Expression et de notice (décision 7) | ADR 0071 § migration ; table 1 → n produite et testée | ✅ | ADR 0071 (§ Migration) ; `ids-map --by-record` (`ids/record-map`) : notices alignées par id, sinon 001 + 003 ; une Expression partagée → une ligne par notice. `entity-ids-test/an-old-shared-expression-maps-onto-each-record-s-own` (outil nouveau, pas d'état rouge antérieur). Suite complète C1–C4 : 1 476 tests, 34 081 assertions, 0 échec |
| C5 | Valeur native qu'une condition de règle ne relève pas (trouvée par la campagne d'essai, hors revue) | 264 `$b` d'indicateur 2 : ni écrit ni déclaré, notice signalée en DC, MARC21, MODS → perte par valeur | ✅ | `export-coverage/unlifted` : une perte `:dropped` par valeur d'un natif qu'une règle ne relève que sous condition (`:mapping/where`) et qu'aucun champ canonique ne porte. Trouvé par l'essai de campagne (loc-marc21, notice 20474316 signalée en DC, MARC21, MODS, déjà signalée dans la campagne précédente). `export-coverage-test/a-native-a-mapping-lifts-only-under-a-condition-is-reported-when-it-did-not`, vu rouge (6 échecs) |
| C✓ | Porte de phase C | Suite complète verte | ✅ | Suite complète : 1 477 tests, 34 091 assertions, 0 échec ; lint 0/0 |

### Phase D — Instruments de mesure

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| D1 | `run.clj` audite la sortie qu'il écrit, pertes d'import par notice | `audit-record` avec `{:with-proposals? false}` ; les pertes d'import passées à une notice sont les siennes | ✅ | `run.clj` exporte et audite avec les mêmes options (faits ; `PROPOSALS=1` pour les deux avec propositions, seule mesure que la base connaît) ; chaque ligne porte `:ingest-lost`, les pertes d'import de sa notice ; `<corpus>.pages.edn` celles d'aucune notice |
| D2 | Rétention agrégée avec les pertes d'import | `summarise` = présents / (contrôlés + pertes d'import) ; test sur un petit corpus | ✅ | Rétention = présents / (contrôlés + pertes d'import). Contrôle croisé sur la page 1 de HAL (100 notices, 326 pertes d'import) : `run.clj` et `fidelity/audit` donnent la même rétention sur DC (0,931, contre 1,000 par l'ancien calcul), MARC21 (0,709), N-Triples (0,041), Linked Art (0,553) |
| D3 | Oracle aligné par notice et par entité | Permutation des auteurs de deux notices : 0 % en rôle ; test de l'oracle sur fixtures | ✅ | Alignement notice par notice sur une clé lue dans la source brute (en-tête OAI, 001, lidoRecID), écrite par `run.clj` à côté de chaque sortie ; notice sans sortie : non alignée. `test_oracle.py` : permutation des auteurs de deux notices → 0 % trouvé, 0 % en rôle (l'ancien oracle, par page, donnait 100 %) |
| D4 | `rdf_out` : rôle réel ou « trouvé » seulement | Sujets et dates mesurés sur leurs prédicats, sinon rapportés comme « trouvés » et pas « en rôle » | ✅ | Sujets RDF : trouvés seulement (la vue n'en écrit pas, pas de score en rôle) ; dates RDF : en rôle sur un E52 seulement (ses littéraux, ses appellations) |
| D5 | Publication reproductible, populations appariées (décisions 8, 9) | `docs/eval/campaign-2026-12/` : manifestes, agrégats, commande ; comparaison appariée | ✅ | Publié dans `docs/eval/campaign-2026-12/` (`publish.py`) : manifestes des onze corpus, résumés, pages, erreurs, oracle et mutations par état (base, après, après avec propositions), `compare.md` ; README avec populations et commandes. Aucune donnée moissonnée ni ligne par notice. `run.clj` écrit désormais `:seconds` en secondes |
| D✓ | Porte de phase D | Suite complète verte ; tests des outils | ✅ | Suite complète : 1 481 tests, 34 123 assertions, 0 échec ; `test_oracle.py` 4 tests OK ; lint 0/0 |

### Phase E — Campagne et rapport

| # | Item | Critère de fin | Statut | Commit / note |
|---|---|---|---|---|
| E1 | Campagne exhaustive relancée avec les instruments corrigés | Rapport mis à jour ; limites restantes par corpus (Städel → N-Triples, YCBA → Linked Art…) | ✅ | Base 41ca536 et état final, 55 jobs, 14 439 notices × 13 cibles ; rapport §9 (remplace les chiffres du §8). Appariés : 4 878 → 18 notices signalées ; mutations 58,5 % → 94,7 %. Limites par corpus consignées (Städel → N-Triples 3/152, YCBA → Linked Art 469/750, loc-mods, BnF, DNB, HAL, IIIF, sujets) |
| E1a | Défauts trouvés par la campagne, corrigés avant sa reprise | Reproduits, test rouge puis vert ; jobs « après » relancés sur le code corrigé | ✅ | Ajout au périmètre. `00ce1f4` : l'export MARC21 écrivait `$e contributor` sur une 700 répétant la vedette (96 UNIMARC, 9 LoC signalées). `1781783` (ADR 0072) : C2 ne faisait auteur que `aut`/`cre` — un compositeur, un artiste en vedette ne créait rien, ni une vedette BnF au code non lu (créateur UNIMARC en rôle en N-Triples 98,7 % → 0,3 %) ; un tel code fait désormais un auteur présumé, création proposée ; l'audit C3 lisait le socle seul et signalait 203 notices INTERMARC dont le traducteur en 700 crée à juste titre l'Expression. `3e14a00` : l'oracle lisait la date de vie d'un acteur LIDO comme date de l'objet |
| E2 | Proposition d'un modèle canonique des sujets et des assertions d'indexation | Document de proposition, options et questions d'arbitrage ; **aucune implémentation** | ✅ | `docs/proposals/subject-indexing-model.md` : état par format, cinq composantes d'une assertion d'indexation, options A (champ qualifié, recommandée), B (E13), C (valeur native) ; huit questions d'arbitrage ; rien d'implémenté |
| E3 | Garanties, CHANGELOG, README | À jour | ✅ | Garanties et CHANGELOG à chaque lot (B, C, E1a) ; ADR 0071, 0072 et index ; README : revue du 2026-12-20, `ids-map --by-record` ; `dev/campaign/README.md` : publication |
| E✓ | Porte finale et rapport | Suite complète verte ; rapport final ci-dessous | ✅ | Suite complète verte (1 481 tests, 34 123 assertions) ; lint et format 0/0 ; rapport final ci-dessous |

## Rapport final

**Ce qui est fait.** Les quinze défauts reproduits à `0300f8d` sont corrigés,
chacun avec un test vu rouge avant la correction, une ligne de
`docs/guarantees.md` et une entrée du CHANGELOG.

- *Noyau (B1–B6)* : identité MARC21 par 001 + 003 ; une entrée sans notice
  est refusée, `validate` échoue, l'audit dit `:unchecked` ; la langue et le
  type d'un littéral RDF font partie de son identité dans l'audit (ce qui a
  révélé un titre sans langue dans les graphes propositions et historique) ;
  `carry-records` rapporte les décisions d'une notice absente ; l'empreinte
  de la source est prise une fois par lot (19,5 s → 1,3 s sur 2 079 notices) ;
  `--require-provenance` contrôle le graphe des faits de N-Quads et TriG.
- *Responsabilité (C1–C5, E1a)* : le relateur attesté est gardé au socle
  (`:canon/relator`), séparé de son interprétation (ADR 0071) ; un traducteur
  ou un éditeur en vedette ne crée plus l'Œuvre, un traducteur en 700 crée
  l'Expression ; l'audit signale une création que les relateurs ne justifient
  pas ; `ids-map --by-record` migre une Expression scindée. La campagne a
  montré que la lecture de C2 était trop étroite : un compositeur ou un
  artiste ne créait rien, une vedette BnF au code non lu non plus. ADR 0072 :
  les relateurs de créateur RDA font un auteur, un code non lu un auteur
  présumé dont la création est proposée.
- *Instruments (D1–D5)* : l'audit de la campagne juge la sortie publiée ; la
  rétention compte les pertes d'import ; l'oracle aligne chaque notice sur sa
  sortie (une permutation d'auteurs : 0 %) et ne compte plus en rôle les
  sujets et dates RDF qu'il ne voit pas à leur place ; résultats publiés,
  populations appariées.
- *Campagne (E1)* : refaite sur les onze corpus. Appariés : 4 878 → 18
  notices signalées, mutations 58,5 % → 94,7 %. Rapport, §9.
- *Sujets (E2)* : proposition à arbitrer, rien d'implémenté.

**Écarts au plan.** Ajouts au périmètre, chacun trouvé par une mesure : C5
(une valeur qu'une condition de correspondance écarte n'était pas déclarée),
et les quatre défauts de E1a, dont un de conception (ADR 0072). MODS déclare
le relateur perdu au lieu de l'écrire (C1) : il ne lit pas `roleTerm`, et
écrire ce qu'il ne peut relire passerait l'audit sans contrôle.

**Limites consignées** (rapport §9) : Städel → N-Triples (3 mutations sur 152
signalées : l'audit RDF ne voit pas deux appellations ou deux acteurs
échangés entre entités) ; YCBA → Linked Art (469 / 750 : nom déplacé en
déclaration, dates de même année inversées) ; loc-mods → DC et MARC21 (rôles
MODS non lus) ; BnF (codes de fonction non lus, prénom UNIMARC et 7XX
INTERMARC absents du socle) ; DNB (l'auteur d'une traduction absent de Linked
Art) ; création limitée à la famille MARC ; IIIF Présentation 2 ; sujets.

**À arbitrer.** (1) Une table des codes de fonction BnF vérifiée sur la liste
de la BnF, sans laquelle les estampes et partitions BnF n'ont pas de créateur
publié. (2) Le modèle des sujets (`docs/proposals/subject-indexing-model.md`,
option A recommandée). (3) L'auteur d'un texte traduit en Linked Art.
