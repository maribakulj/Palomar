# Interopérabilité des descriptions iconographiques

Dossier ouvert le 22 décembre 2026. Il répond à trois questions : que sait-on faire pour mettre en relation les systèmes de description iconographique, l'architecture de Palomar s'y prête-t-elle, et que faut-il y construire ?

**Verdict : oui, pour une fonction étroite.** Palomar peut appliquer des tables de correspondance typées, datées et signées aux descriptions d'une notice, et rendre un compte exact de ce qui ne passe pas. Il ne peut pas rendre alignés des vocabulaires qui ne le sont pas : les tables publiques vers Iconclass couvrent de 1 à 10 % de leur vocabulaire, et une seule de celles que nous avons trouvées dit la nature de ses liens.

| Document | Contenu |
|---|---|
| [Revue scientifique](./revue-scientifique.md) | De Panofsky et STITCH aux travaux de 2026 ; ce qui est acquis, ce qui ne l'est pas |
| [Étude d'architecture](./etude-architecture.md) | Ce que Palomar avait déjà, ce qui manquait, la décision |
| [Plan](./plan.md) | Décisions verrouillées, lots, état d'avancement |
| [Audit du plan](./audit-du-plan.md) | Contre-expertise du plan et de son exécution, ce qui a changé, ce qui reste ouvert |
| [Évaluation mesurée](../eval/iconography.md) (en anglais) | Joconde, Städel, tables publiées, candidats lexicaux |
| Annexes [A](./annexe-a-systemes.md), [B](./annexe-b-alignements.md), [C](./annexe-c-travaux-recents.md) | Le détail par système et par étude, les bibliographies et l'état de lecture de chaque référence |

Les décisions de conception sont dans les ADR [0090](../adr/0090-iconographic-vocabularies-as-concept-schemes.md), [0091](../adr/0091-mapping-sets-and-what-they-let-one-say.md) et [0092](../adr/0092-an-iconographic-description-in-another-vocabulary.md).

## Mode d'emploi

Le vocabulaire Iconclass se clone depuis `github.com/iconclass/data` (CC0). Les autres vocabulaires se donnent en SKOS, RDF/XML ou N-Triples.

Contrôler une table de correspondance :

```bash
clojure -M:run align check table.sssom.tsv --source-scheme iconclass-data
```

Proposer des candidats pour les seuls concepts qu'un inventaire emploie, les plus fréquents d'abord :

```bash
clojure -M:run align candidates --source-scheme th285.rdf --target-scheme iconclass-data --lang fr --set https://exemple.org/set/1 --table inventaire.tsv --id-column REF --subject-column SUJET --grammar joconde
```

Le résultat est un tableau SSSOM. Une personne le relit dans un tableur : elle remplace `skos:mappingRelation` par la relation juste (`skos:exactMatch`, `skos:broadMatch`…), met `semapv:ManualMappingCuration` comme justification et signe dans une colonne `author_id` qu'elle ajoute, ou écrit `sssom:NoTermFound` quand rien ne convient, et supprime les lignes écartées, qui resteraient sinon des propositions. Traduire ensuite des notices :

```bash
clojure -M:run translate notices.xml --from lido --mappings table.sssom.tsv --from-vocabulary iconclass --to-vocabulary aat --source-scheme iconclass-data --to linked-art
```

Une ligne non relue ne donne jamais qu'une proposition, retenue par défaut à l'export.
