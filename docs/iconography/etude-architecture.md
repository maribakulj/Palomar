# L'architecture de Palomar convient-elle à l'interopérabilité iconographique ?

État au 22 décembre 2026, sur la base du commit `25f6eac`. L'étude part des sept acquis de la [revue](./revue-scientifique.md#5-ce-qui-est-acquis) et demande, pour chacun, ce que Palomar fait déjà, ce qui lui manque et ce que l'ajout coûte au cœur.

## 1. Ce que la revue exige d'un outil

| # | Exigence | Origine |
|---|---|---|
| E1 | Séparer ce qui est établi de ce qui est proposé, et retenir le second par défaut | STITCH, OAEI, Biblissima |
| E2 | Traiter la correspondance comme un objet : relation, auteur, date, justification | CATCH, SSSOM |
| E3 | Typer la relation et ne jamais lire un lien non typé comme une équivalence | tables de la fondation Iconclass |
| E4 | Exprimer l'absence et la composition | KoMoHe, Déisis, ISO 25964-2 |
| E5 | Rendre compte de la perte, sujet par sujet | lacune constatée partout |
| E6 | Garder la description d'origine et distinguer ce qui est montré de ce qui est évoqué | Shatford, Linked Art |
| E7 | Lire la syntaxe des systèmes : clés d'Iconclass, parenthèses de Joconde | Brandhorst, annexe A |
| E8 | Montrer toutes les réponses divergentes | annexe C § 5.5 |
| E9 | Ne dépendre d'aucun service en ligne | fragilité du socle |

## 2. Ce que Palomar avait déjà

**L'assertion à statut est exactement l'objet dont E1 a besoin.** Tout énoncé de Palomar est `:asserted`, `:proposed`, `:accepted` ou `:rejected`, porte sa règle, sa dérivation et ses preuves (ADR 0005, 0025). Un export simple retient les propositions et dit combien (ADR 0042) ; un curateur les tranche, et sa décision survit à un réimport (ADR 0067). Les prototypes de la revue ont tous buté là : leurs liens non validés circulaient comme des faits.

**Le modèle de perte répond à E5.** Une perte a une notice, un champ, une valeur, un aspect et une cause (ADR 0068), et l'audit de fidélité vérifie qu'une valeur est écrite ou déclarée perdue (ADR 0065). Il suffit d'y ajouter une étape.

**Le sujet qualifié répond à E6.** Depuis l'ADR 0075, un sujet a une nature, une relation (`:depicts`, `:about`), un vocabulaire et un identifiant ; LIDO distingue `P62_depicts` de `P129_is_about` (ADR 0052, 0056).

**Le fonctionnement hors ligne et la reproductibilité répondent à E9.** Le moteur n'ouvre aucune connexion, et un test l'exige.

**Un principe adopté pour une autre raison s'applique tel quel.** L'ADR 0060 sépare la production de candidats de leur classement, l'ADR 0062 borne ce qu'un poids a le droit de dire. Un score lexical n'est donc pas une probabilité.

## 3. Ce qui manquait

1. **La notion de vocabulaire.** Un concept était une IRI et un libellé. Rien ne savait que `25F23(LION)` est sous `25F23`, ni que deux IRI de Wikidata désignent le même concept (E7).
2. **La table de correspondance** comme donnée lue, contrôlée et citée (E2, E3, E4).
3. **La règle de passage** : ce qu'une correspondance permet de dire d'une image. Les normes décrivent la relation entre deux concepts, non sa conséquence pour une description.
4. **La lecture d'un inventaire**, où l'indexation est une cellule de tableau et non une notice.

## 4. Ce qui résistait

**L'ajout de sujets à une notice déjà projetée.** Palomar projette une source vers le pivot par des règles ; une traduction, elle, écrit à côté d'énoncés existants. La solution est d'écrire la traduction comme la notice écrit ses propres sujets, avec le même prédicat de lien. Les exporteurs n'ont rien à apprendre, mais trois filtres du cœur ont dû être élargis (voir § 6).

**Les noms de personnes.** L'ADR 0061 interdit SKOS sur les agents. Une notation comme `11H(JEROME)` désigne pourtant une personne. La traduction reste au niveau des sujets et n'affirme rien sur l'identité d'un agent.

**Le passage à l'échelle.** Iconclass compte 1 346 423 notations développées. Elles ne sont pas énumérées : la base et les listes de clés sont lues, et la notation est vérifiée à la demande, comme ses mainteneurs le conseillent.

**La feuille de route.** Elle range les alignements de vocabulaires sous *Later*, comme une assistance « measured against the benchmarks », et exclut un éditeur graphique et un LLM qui écrirait des triplets. Le projet respecte les deux exclusions. Il avance en revanche un chantier que la feuille de route plaçait après la V1.

## 5. Décision

**Continuer**, avec une fonction délimitée.

| Palomar fait | Palomar ne fait pas |
|---|---|
| lire et contrôler des tables SSSOM, extraire celles d'un fichier SKOS | produire un alignement et le tenir pour vrai |
| traduire les sujets de notices et d'inventaires, statut et preuve compris | redistribuer les concordances d'Iconclass, dont la licence n'est pas énoncée |
| dire ce qui manque, ce qui s'élargit, ce qui se divise | trancher entre deux réponses divergentes |
| proposer des candidats lexicaux, sans relation, à relire | demander à un modèle de langue de décider |
| lire Iconclass, SKOS et la syntaxe de Joconde | faire d'Iconclass un pivot obligé |

Trois arguments ont pesé contre. La couverture des tables est très faible : l'outil rendra surtout des absences. La valeur dépend d'un travail humain que Palomar ne fournit pas. Et le chantier s'ajoute à une V1 inachevée. Ils n'emportent pas la décision, parce que les absences exactement comptées sont le résultat que personne ne publie, que le même outil dit par où commencer (100 concepts font 47 % des emplois de Joconde), et que l'essentiel de la machinerie existait. Ils fixent en revanche la limite : si aucune institution n'apporte de table relue, il n'y a pas lieu d'aller plus loin.

## 6. Coût pour le cœur

Huit espaces de noms nouveaux sous `palomar.iconography`, un fichier de données (douze vocabulaires et leurs formes d'IRI), deux commandes, quatre fonctions d'API, aucune dépendance. Dans l'existant :

- `diagnostics`, `loss-report` : l'étape `:translation` ;
- `inferences` : la règle déclarée, comme l'ADR 0055 l'exige ;
- `plugins.subjects`, `fidelity` : un sujet se reconnaît par une seule fonction, partagée ;
- `plugins.export-coverage` : une traduction n'est pas une copie de la source, l'audit doit donc la vérifier ;
- `plugins.lrmoo.linked-art`, `plugins.marc21.object` : ces deux exporteurs ne reconnaissaient qu'un sujet `:asserted` ou en vigueur. Une proposition **acceptée** par un curateur passait de `represents` à `about` dans Linked Art. Le défaut préexistait ; la traduction l'a rendu visible.
