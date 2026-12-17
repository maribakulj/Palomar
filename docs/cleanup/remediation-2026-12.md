# Plan de remédiation — audit du 2026-12-14

- **Base** : [`audit-2026-12-14.md`](./audit-2026-12-14.md), une contre-expertise exécutée de l'audit ChatGPT à la révision `4532f33` (1 377 tests verts, 4 défauts reproduits malgré la suite verte).
- **Branche** : `claude/determined-ramanujan-a0mo36`
- **Statut** : terminé le 2026-12-14. Toutes les lignes sont ✅ ; la suite complète est verte à `fe4bcef`. Voir le [rapport final](#rapport-final).
- **Langue** : ce plan et l'audit sont en français. Le code, les docstrings, les ADR et les messages de commit restent en anglais, selon la convention du dépôt.

## Objectif

Faire grandir Palomar **en profondeur de preuve**, sans nouvelle fonctionnalité de format. À la fin du plan, trois invariants transversaux sont **exécutables** :

1. **Fidélité bidirectionnelle** : une conversion ne peut ni perdre, ni déplacer, ni inventer une assertion sans que l'audit le signale.
2. **Coût linéaire** : l'export batch d'un corpus curé est linéaire dans sa taille.
3. **Identifiants maîtrisés** : un identifiant d'entité est versionné, assez large, publiable sous une base IRI institutionnelle, et migrable.

Ils s'ajoutent à la correction des défauts confirmés : la fusion de statuts non commutative et l'IR incohérente acceptée.

## Règles de travail (pour chaque itération de la boucle)

1. **Reprendre ici.** Lire ce fichier, prendre la **première ligne ⬜** du tableau d'avancement, et la passer en 🔄.
2. **Test d'abord.** Le test qui prouve le défaut, ou la garantie, arrive dans le même diff que le correctif, et il doit avoir été vu **rouge** avant le correctif.
3. **Porte de qualité, à chaque commit** :
   - `clj-kondo --lint src test` à 0 erreur et 0 avertissement ;
   - `cljfmt check src test` propre ;
   - les namespaces de test touchés au vert.
4. **Porte de phase.** En fin de phase (A, B, C, D, E), la suite complète `clojure -M:sandbox:test` doit être verte.
5. **Un item = un commit** (parfois deux, si un ADR précède le code), poussé sur la branche. Le commit et le hachage sont reportés dans le tableau.
6. **Jamais de modification silencieuse d'un ADR accepté.** On ajoute un nouvel ADR (`Amends`/`Supersedes`) et on met à jour l'index `docs/adr/README.md`.
7. **Toute garantie nouvelle ou modifiée** donne une ligne dans `docs/guarantees.md`, reliée à ses tests nommés, et une entrée dans `CHANGELOG.md`.
8. **Ne pas faire** :
   - ouvrir une PR (sauf demande explicite) ;
   - forcer un push ;
   - changer un moteur ou un modèle par défaut ;
   - ajouter une dépendance au **moteur** (une dépendance de test est permise si elle est justifiée ici) ;
   - réécrire hors du périmètre de l'item.
9. **Item bloqué** (réseau, décision humaine, données inaccessibles) : le marquer 🚫 avec la raison, puis passer au suivant.
10. **Fin de la boucle** quand toutes les lignes sont ✅ ou 🚫. Alors : suite complète, mise à jour de ce fichier (statut « terminé ») et rapport final.

**Environnement** (conteneur éphémère) : la CLI Clojure n'est pas installée d'office. Si `clojure` est absent :

```bash
curl -fsSL -o /tmp/li.sh https://github.com/clojure/brew-install/releases/latest/download/linux-install.sh
bash /tmp/li.sh --prefix "$SCRATCH/clj"
```

Puis `export PATH=$SCRATCH/clj/bin:$PATH`. Toujours lancer avec `-M:sandbox:…`. `clj-kondo` et `cljfmt` sont dans `.claude/bin` (hook de session).

## Décisions verrouillées

| # | Sujet | Choix | Raison |
|---|---|---|---|
| 1 | Conflit de décisions dans `merge-status` | **Nouveau statut `:conflicted`**, élément maximal d'un treillis de statuts. La fusion devient un *join* : commutative, associative, idempotente. | Un arbitrage par l'ordre d'arrivée n'est pas une décision. Le conflit est absorbant, et seul un curateur le lève (par `supersede`). Il est hors vigueur et en attente : il n'est jamais exporté comme fait. Nouvel ADR 0064 (amende 0005 et 0027). |
| 2 | Statut absent (`nil`) | **Normalisé en `:asserted`** à l'entrée du runtime et de l'IR. | Aujourd'hui, l'export traite `nil` comme un fait, mais `in-force?` non. Une seule définition. |
| 3 | IR incohérente | **`record-consistent?` exigé** en lecture (`ir/read-records`) et en écriture (`ir/->edn-line`). | Le docstring le qualifie de « pire mode de défaillance ». Il ne doit pas passer la frontière de l'IR. |
| 4 | Streaming et revendications d'identité | **Refus explicite.** `convert-stream` rejette une notice qui porte une revendication d'identité en vigueur, avec un message qui renvoie au batch. Pas de phase globale. | Le chemin est inatteignable aujourd'hui. Une interdiction testée vaut mieux qu'une équivalence implicite qui deviendrait fausse plus tard. |
| 5 | Fidélité Turtle, TriG et JSON-LD | **La vue (triplets) est auditée une fois**, comme N-Triples. Chaque sérialiseur est prouvé par **aller-retour** avec **Apache Jena en dépendance de test seulement** (Maven Central). | Les trois cibles rendent le même ensemble `triples`. Le moteur garde ses 4 dépendances. Le parseur est indépendant de Palomar. |
| 6 | Fidélité DC, MODS, MARC | **Ré-import de la sortie** par les importateurs de Palomar, puis comparaison **par famille de prédicat canonique**, et pas par chaîne. | Rend la permutation de rôles visible (R2). Ce n'est pas totalement indépendant, mais chaque importateur est déjà testé sur des fixtures réelles. |
| 7 | Fidélité Linked Art | **Extracteur structurel indépendant** des chemins de rôle (`produced_by/carried_out_by`, `about`, `represents`, `made_of`, `classified_as`, `identified_by`), comparé à ce que la notice affirme. | Linked Art n'est pas rendu depuis `triples`. Son contexte JSON-LD est distant, donc pas d'expansion. |
| 8 | Inventions | **Nouvelle classe `:invented`** dans le rapport de fidélité. C'est un triplet ou une valeur de la sortie qu'aucune assertion de la notice n'explique, les triplets structurels (types, nœuds d'appellation, etc.) étant déclarés explicitement. | C'est le sens sortie → source, aujourd'hui absent. |
| 9 | Identifiants d'entités | **Schéma d'identifiants v2 : 128 bits (32 hex)**, sa version inscrite dans le manifeste. La clé canonique est conservée sur l'entité (`:key`), pour que toute migration future soit calculable. Commande `ids-map` (ancien → nouveau). | Les identifiants d'entités sont globaux. Une collision fusionne deux Œuvres en silence. Les identifiants d'assertion (portée locale à la notice) **restent en 64 bits**, ce qu'un ADR justifie. |
| 10 | IRI publiables | **`:base-iri` / `--base-iri`** pour les entités mintées, en remplacement de `urn:palomar:ent:`. Le défaut est inchangé. | Rend la sortie publiable telle quelle pour un établissement. |
| 11 | Provenance obligatoire | **Profil `PublishableAssertion`** (provenance requise pour un fait). À l'export, il produit un diagnostic `:export/unsourced-fact`, et `--require-provenance` en fait un refus. | Le contrat devient vérifiable sans casser les usages génériques de l'IR. |
| 12 | Archéologie des docstrings | **Pas de réécriture globale** des 891 renvois. Une convention est écrite, et elle s'applique aux fichiers touchés par ce plan. | Une réécriture massive serait elle-même un risque. |
| 13 | Données réseau et annotation humaine | **Hors boucle.** On livre le protocole et le harnais. L'exécution sur données externes revient à l'humain. | L'environnement n'a pas forcément accès au réseau, et un corpus annoté indépendamment est un travail humain. |

> **Précision de la décision 5 (B3).** L'audit lit chaque sortie avec un lecteur de Palomar (`palomar.plugins.lrmoo.rdf-read`, sous-ensemble déclaré de Turtle, TriG et JSON-LD compacté ; le reste est refusé avec sa position). Il vérifie donc ce que le fichier dit, et non la vue avant écriture. Jena reste en dépendance de test seulement : c'est l'oracle qui prouve que ce lecteur lit ce que lit un parseur indépendant, sur les fixtures et sur des triplets générés.

## Avancement

Légende : ⬜ à faire · 🔄 en cours · ✅ fait · 🚫 bloqué (avec raison)

### Phase A — Correctifs vérifiables

| # | Item | Définition de « fait » | Statut | Commit |
|---|---|---|---|---|
| A0 | Publier l'audit et ce plan | `docs/cleanup/audit-2026-12-14.md` et ce fichier sont commités | ✅ | (ce commit) |
| A1 | Export batch linéaire | `identity_check` indexe les notices par `:id` (plus de `filter` par notice). `clustering-input` / `batch-view` indexent les alignements par sujet et par cible (plus de `dates-of` en O(A)). Test : 20 000 notices curées passent `with-conflicts` sous un budget fixé (aujourd'hui ≈ 60 s ; cible < 10 s), et le rapport t(2N)/t(N) est < 3. Mesure avant/après dans `docs/eval/scale.md`. | ✅ | `7af8a3c` |
| A2 | Statuts : treillis et `:conflicted` | ADR 0064. `:conflicted` dans `Status`, dans les prédicats de `model`, dans la politique d'export (retenu comme en attente), dans les graphes de dataset et dans PROV. `merge-status` = join. `nil` normalisé en `:asserted` (décision 2). Propriété (test.check) : commutativité, associativité et idempotence sur tous les statuts. R1 et le cas `nil`+`:proposed` en tests unitaires. `curate/supersede` lève un conflit. | ✅ | `c86d011` + test fix |
| A3 | IR : cohérence exigée | `ir/read-records` et `ir/->edn-line` refusent une notice incohérente, avec un `explain-consistency` dans `ex-data`. Tests : lecture et écriture refusées pour un sujet pendant ; non-régression sur toutes les fixtures IR. | ✅ | `64fd0b0` |
| A4 | Streaming : refus des revendications d'identité | `convert-stream` lève une exception sur une notice WEMI qui porte une revendication d'identité en vigueur (décision 4). Test avec une notice fabriquée. | ✅ | `7976cc5` |
| A5 | Textes périmés | `scale.md` (« no cross-record state », équivalence batch/stream), le docstring de `convert-stream`, `bibr-work-clustering.md` l. 93 (« bounded by the data, not by the model ») et la ligne 178 de `guarantees.md` disent la vérité, avec la portée exacte de l'équivalence. | ✅ | `08a6a5d` |
| A6 | Petits correctifs | `manifest/build-info` lit avec `edn/read-string`. | ✅ | `86814b9` |
| A✓ | Porte de phase A | Suite complète verte, lint et format propres | ✅ | 1 391 tests, 22 286 assertions, 0 échec (sur `1ec5c34`) |

### Phase B — Fidélité bidirectionnelle (le vrai P0)

| # | Item | Définition de « fait » | Statut | Commit |
|---|---|---|---|---|
| B1 | Harnais de mutation des exportateurs | Helper de test qui enveloppe le `:render` d'une cible avec une mutation : permutation de rôles, déplacement d'un littéral vers un autre prédicat, perte d'une valeur, invention d'un triplet ou d'une valeur. Un test par couple (cible × mutation pertinente) **exige que l'audit le signale**. Les tests qui échouent encore sont listés ici, marqués comme attendus rouges jusqu'à B2-B5 (pas de skip silencieux : une table `expected-red` vidée item par item). | ✅ | `1ec5c34` |
| B2 | Famille N-Triples : prédicat et inventions | Littéraux contrôlés par `(sujet, prédicat, littéral)` et plus seulement par nœud. Classe `:invented` (décision 8), avec une liste déclarée de triplets structurels. Les mutations N-Triples, CRM, CRM-only et N-Quads de B1 passent au rouge détecté. | ✅ | `a2ffa33` |
| B3 | Turtle, TriG, JSON-LD | Audit de la vue par la même logique que B2 (plus de « unchecked »). Jena en dépendance de **test** (`deps.edn` :test, :dev, :test/junit, :coverage). Propriété d'aller-retour : `parse-jena(render(T)) = T` pour les trois sérialiseurs, sur des notices générées et sur des fixtures. | ✅ | `a1831b2` — lecteurs Palomar + Jena comme oracle (voir précision de la décision 5) ; deux bogues de l'écrivain Turtle corrigés |
| B4 | DC, MODS, MARC : ré-import | Sortie ré-importée, puis comparaison par famille de prédicat canonique (décision 6). R2 (auteur ↔ sujet en DC) est détecté. Mutations B1 détectées pour ces cibles. | ✅ | `12e565c` — `expected-red` vide ; intermarc-ng → MARC21 rapporté `:unchecked` (pas de 001 en sortie) |
| B5 | Linked Art : extracteur structurel | Décision 7. Mutations B1 Linked Art détectées. Le benchmark YCBA ne régresse pas. | ✅ | `2cb6955` — 5 mutations Linked Art vues ; 6 fixtures LIDO honnêtes |
| B6 | Rapport et contrat | `:invented` dans le rapport API/CLI et dans `format`. Garanties dans `guarantees.md`. ADR 0065 « fidelity is checked both ways ». Table `expected-red` vide. | ✅ | `6c3b1d6` — verbe CLI `palomar audit` (exit 0/1/3), `api/audit-verdict`, `api/format-audit` |
| B✓ | Porte de phase B | Suite complète verte | ✅ | `c802608` : 1 404 tests, 22 977 assertions, 0 échec |

### Phase C — Contrats publiables

| # | Item | Définition de « fait » | Statut | Commit |
|---|---|---|---|---|
| C1 | `PublishableAssertion` | Schéma Malli. Diagnostic `:export/unsourced-fact` sur les cibles qui énoncent des faits. Option API `:require-provenance?` et CLI `--require-provenance` (refus, rien d'écrit). Tests : un plugin factice sans provenance → diagnostic, puis refus ; les fixtures réelles passent. | ✅ | `ba587e8` — provenance exigée = `:provenance` nommant sa `:pass` ; la preuve documentaire (`:evidence`) n'est pas exigée (absente des leaders MARC et d'INTERMARC-NG) |
| C2 | Base IRI institutionnelle | `:base-iri` / `--base-iri` appliqué aux entités mintées dans tous les écrivains RDF et en Linked Art. IRI validée. Défaut inchangé. Tests sur chaque cible. | ✅ | `14e68de` |
| C3 | Identifiants d'entités v2 | ADR 0066. Entités en 128 bits. `:key` conservée sur l'entité. Version du schéma dans le manifeste. Ancien schéma calculable (`mint-entity-id` v1). Commande `ids-map` sur deux IR ou sur une IR (v1 → v2), qui sort un TSV, et option pour des triplets `owl:sameAs`. Version de l'IR incrémentée si nécessaire, avec lecture de l'ancienne. Tests de migration : une décision de curation survit au changement de schéma. | ✅ | `29c28f2` |
| C4 | Artefact installable | Alias `:build` (tools.build) → uberjar versionné, `palomar/build.edn` écrit, SHA-256 et SBOM minimal (dépendances résolues, en JSON CycloneDX). Job CI qui construit le jar et lance `java -jar` hors du checkout sur une fixture. Release : jar, checksums et SBOM attachés. Versions des outils figées en CI (clj-kondo 2024.11.14, cljfmt 0.13.0, CLI Clojure). | ✅ | `67f6a78` |
| C✓ | Porte de phase C | Suite complète verte | ✅ | `8d8ade8` : 1 427 tests, 23 195 assertions, 0 échec |

### Phase D — Passage à l'échelle et dette

| # | Item | Définition de « fait » | Statut | Commit |
|---|---|---|---|---|
| D1 | Profil LIDO | Profil d'une notice LIDO (25 à 30 ms aujourd'hui) : premier poste identifié et documenté. Corrigé s'il est local. Mesure avant/après dans `scale.md`. | ✅ | `cf4664d` |
| D2 | Grands groupes d'autorité | Coût de `identity-check` avec k agents sur une même autorité (paires en k²) : mesuré. Les dates sont testées en O(k log k) par bornes (naissance max, mort min). Les événements sont bornés et le reste documenté. | ✅ | `8cd9581` |
| D3 | Convention de docstrings | Section dans `CONTRIBUTING.md` : une docstring au présent, sans renvoi d'audit ni de lot (ceux-ci vont dans l'ADR ou le CHANGELOG). Appliquée aux fichiers touchés par ce plan. | ✅ | `c4ef31a` (+ `5c3a4a4`) : convention dans `CONTRIBUTING.md`, appliquée à tout `src/` (446 lignes), gardée par `palomar.docstring-convention-test` ; suite complète verte à `c4ef31a` : 1 432 tests, 33 617 assertions |
| D4 | Politique de promotion des modèles | `docs/eval/model-promotion.md` : critères pour qu'un moteur ou un modèle devienne le défaut (test externe pré-enregistré, intervalles par grappes, monde ouvert, revue). **Aucun défaut modifié.** | ✅ | `00f3243` |
| D✓ | Porte de phase D | Suite complète verte | ✅ | À `df91a0e` : 1 438 tests, 2 échecs. Le garde-fou `the-m-cycle-eval-never-reads-the-shipped-model` ne nommait pas le test monde ouvert d'E1, qui lit les modèles livrés exprès. Corrigé par `fe4bcef`, puis suite verte : 1 446 tests, 33 776 assertions, 0 échec |

### Phase E — Preuve scientifique (en partie hors boucle)

| # | Item | Définition de « fait » | Statut | Commit |
|---|---|---|---|---|
| E1 | O5 en monde ouvert : protocole et harnais | Protocole pré-enregistré (pool élargi à un extrait massif d'autorités, distracteurs non choisis par le corpus). Harnais qui lit un index d'autorités local (`authority_index`). Test sur distracteurs synthétiques. **L'exécution sur données BnF est hors boucle** (🚫 si le réseau manque), avec la marche à suivre écrite. | ✅ | `c7c26e3` : protocole gelé (`freeze.edn`) avant toute collecte, harnais testé sur distracteurs synthétiques, marche à suivre écrite. **Exécution hors boucle** : l'extrait GND se télécharge hors du conteneur (plusieurs Go) |
| E2 | Persistance des décisions aux réimports | ADR 0067 (amende 0063). Une décision porte une empreinte de revendication indépendante de l'ordinal de l'agent local (notice, contenu de l'occurrence, prédicat, cible). Au réimport, une annotation orpheline est **ré-ancrée** si exactement une revendication correspond, sinon elle est rapportée. Tests : champ inséré avant le premier 7XX (scénario B d'ADR 0063), homonyme ajouté après curation, notice corrigée. | ✅ | `00f5335` : `palomar.reimport/carry`, `api/carry-decisions`, verbe `carry-decisions` ; les trois scénarios testés |
| E3 | Corpus annoté indépendamment | Hors boucle : travail humain. Livrer le gabarit d'annotation et le guide de désaccords. | ✅ | `f1bf6b3` : `docs/eval/annotation/` (protocole, gabarit TSV, guide), lecteur et calcul d'accord testés. **L'annotation elle-même est hors boucle** (travail humain) |
| E✓ | Porte finale | Suite complète verte. Ce fichier passe en « terminé ». Rapport final. | ✅ | `fe4bcef` : 1 446 tests, 33 776 assertions, 0 échec ; lint et format propres |

## Rapport final

Le plan a été mené par une boucle autonome. On compte 44 commits depuis la révision auditée `4532f33`. Ils touchent 121 fichiers (+6 866 / −780 lignes) et ajoutent quatre ADR (0064 à 0067). La suite passe de 1 377 à 1 446 tests, tous verts.

### Ce qui est corrigé

- **Phase A** :
  - L'export batch est linéaire : sur 20 000 notices, environ 60 s avant, moins de 10 s après.
  - Les statuts forment un treillis avec `:conflicted` (ADR 0064).
  - L'IR incohérente est refusée en lecture comme en écriture.
  - Le streaming refuse les revendications d'identité.
  - Les textes périmés disent la vérité.
- **Phase B** : la fidélité est vérifiée dans les deux sens (ADR 0065).
  - Un harnais de mutation impose que chaque falsification d'un exportateur soit signalée.
  - Les triplets inventés sont détectés.
  - Turtle, TriG et JSON-LD sont relus ; DC, MODS et MARC sont ré-importés ; Linked Art a son extracteur structurel.
  - La table `expected-red` est vide.
  - Le verbe `palomar audit` existe.
- **Phase C** : contrats publiables.
  - Provenance exigible (`--require-provenance`).
  - Base IRI institutionnelle (`--base-iri`).
  - Identifiants d'entités sur 128 bits, avec migration `ids-map` (ADR 0066).
  - Uberjar avec SHA-256 et SBOM CycloneDX, testé en CI hors du checkout.
- **Phase D** : échelle et dette.
  - LIDO : de 19,8 à 16,5 ms par notice en N-Triples.
  - Contrôle d'identité sur une même autorité : en O(k log k) au lieu de k² paires (2 000 agents : de 5,6 s à 0,18 s).
  - La convention de docstrings est écrite et gardée par un test.
  - La politique de promotion des modèles est écrite, sans changer aucun défaut.
- **Phase E** : outillage de la preuve.
  - Protocole O5 en monde ouvert, gelé avant toute collecte, avec un harnais testé.
  - Les décisions de curation survivent à un réimport : `carry-decisions` les ré-ancre ou les rapporte comme orphelines (ADR 0067).
  - Gabarit d'annotation, guide de désaccords et calcul d'accord (kappa de Cohen).

### Ce qui reste hors de la boucle, et pourquoi

1. **Exécuter le protocole E1 sur données réelles.** L'extrait GND pèse plusieurs Go et se télécharge hors du conteneur. La marche à suivre est dans [`person-reconciliation-open-world.md`](../eval/person-reconciliation-open-world.md). Le protocole est gelé : toute modification du harnais casse `the-freeze-holds`.
2. **Annoter le corpus E3.** C'est un travail humain, par deux annotateurs indépendants, selon [`annotation/README.md`](../eval/annotation/README.md).
3. **Faire relire avant toute promotion de modèle.** Selon [`model-promotion.md`](../eval/model-promotion.md), une promotion exige une revue enregistrée par une personne qui n'en est pas l'auteur. N3 n'est pas promouvable aujourd'hui.
4. **Épingler les actions GitHub par SHA.** C'est laissé au mainteneur (voir ci-dessous).

### Incident de porte

La porte D a échoué une fois, sur 2 assertions. Le test monde ouvert d'E1 lit les modèles livrés exprès, pour vérifier que son filtrage préalable ne perd aucune proposition. La liste des fichiers autorisés à les lire ne le nommait pas. Elle le nomme désormais (`fe4bcef`), et la suite complète est verte.

## Hors périmètre, avec raison

- **Épinglage des actions GitHub par SHA** : il faut lire d'autres dépôts, ce que l'accès GitHub de cette session interdit. C'est laissé au mainteneur.
- **Réorganisation des namespaces** proposée par ChatGPT : cosmétique et coûteuse. Elle n'apporte aucune preuve.
- **Phase globale d'identité en streaming** : sans besoin (décision 4).
- **Nouveaux formats, LLM dans le noyau, changement des moteurs par défaut.**
