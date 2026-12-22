# Plan : Palomar, outil d'interopérabilité des descriptions iconographiques

- **Base** : [revue](./revue-scientifique.md) et [étude d'architecture](./etude-architecture.md) du 22 décembre 2026.
- **Branche** : `claude/trusting-brown-0w1lc6`, posée sur `claude/beautiful-cori-aephlp` à `25f6eac` (non fusionnée dans `main`).
- **Statut** : exécuté le 22 décembre 2026, sauf les lots 🚫 et ⬜, qui attendent des personnes ou des données.
- **Audit** : [audit du plan](./audit-du-plan.md). Les lots marqués † en viennent.

## Objectif

Une institution qui possède une table de correspondance relue peut dire ses descriptions dans le vocabulaire d'une autre, sans que Palomar affirme rien que personne n'ait décidé, et sait exactement ce qui ne passe pas. Une institution qui n'en a pas obtient la liste des concepts à relier, les plus employés d'abord, avec des candidats à relire.

## Décisions verrouillées

| # | Sujet | Choix | Raison |
|---|---|---|---|
| 1 | Place dans Palomar | Une couche sur les notices projetées, pas un nouveau format ni un nouveau pivot | Les exporteurs n'ont rien à apprendre ; la source reste intacte |
| 2 | Pivot terminologique | Aucun. Toute paire de vocabulaires se traduit directement | Biais d'Iconclass, coût du pivot mesuré par HILT |
| 3 | Format des tables | SSSOM/TSV en entrée et en sortie ; SKOS à l'import | Se relit dans un tableur, impose la justification |
| 4 | Lien sans relation déclarée | `:unspecified`, jamais mieux qu'une proposition | Toutes les tables de la fondation Iconclass |
| 5 | `exactMatch` publié sans auteur | Proposé, sauf si la personne qui importe le signe | Mandragore, Biblissima |
| 6 | Ce qui peut être affirmé | Exact, plus large, composé en « et », et seulement si une personne l'a décidé **et** que la source l'affirme | Ce sont les seuls cas où l'image montre forcément l'objet |
| 7 | Concept sans correspondance | On prend celle de l'ancêtre le plus proche, comme réponse plus large, distance dite | Ce qui montre un lion montre un animal |
| 8 | Lettre doublée d'Iconclass | Contrepartie, pas terme plus large | `25FF`, animaux fabuleux, n'est pas un cas de `25F`, animaux |
| 9 | Chaîne de deux tables | Toujours proposée | Dérive des `sameAs` |
| 10 | Candidats automatiques | Lexicaux, sans relation, avec une similarité et non une confiance | ADR 0060, 0062 |
| 11 | Modèles de langue | Aucun rôle dans l'outil | F1 et biais de complaisance mesurés ; feuille de route |
| 12 | Données tierces | Seul un extrait d'Iconclass (CC0) entre dans le dépôt | Licences absentes ou contradictoires |

## Lots

| Lot | Contenu | Critère de réussite | État |
|---|---|---|---|
| L1 | Vocabulaires : IRI canoniques, SKOS, grammaire et hiérarchie d'Iconclass (ADR 0090) | Les 40 716 notations de base se relisent et se réécrivent à l'identique ; les 1 346 423 publiées sont reconnues, sauf écarts listés | ✅ 52 inconnues |
| L2 | Tables SSSOM : lecture, écriture, contrôle, inversion, import SKOS (ADR 0091) | Aller-retour prouvé par propriété ; tout refus donne sa ligne | ✅ |
| L3 | Règle de passage et composition (ADR 0091) | Propriété : aucune réponse sans ligne de table, aucune réponse sûre sans décision humaine | ✅ |
| L4 | Traduction de notices LIDO et bibliographiques (ADR 0092) | Idempotente ; décision de curateur conservée ; pertes déclarées | ✅ |
| L5 | Inventaires tabulés et syntaxe de Joconde | L'export Joconde entier traduit en moins d'une minute | ✅ environ 30 s pour trois passages |
| L6 | Candidats lexicaux par fréquence d'emploi | Rang du bon concept mesuré sur les 118 liens du ministère | ✅ 40 au premier rang |
| L7 | Commandes `align` et `translate`, API | Fichiers lus déclarés, refus en code 2 | ✅ |
| L8 | Évaluation sur données réelles | Commandes et chiffres reproductibles | ✅ [rapport](../eval/iconography.md) |
| L9 † | La traduction est vue par l'audit de fidélité | Notices traduites auditées fidèles vers sept cibles | ✅ |
| L10 † | Un sujet accepté reste montré, non évoqué, dans Linked Art | Test nommé | ✅ |
| L11 † | `translate` dit les pertes de l'export, les propositions retenues et son statut hors périmètre V1 | Test nommé | ✅ |
| L12 † | Un mot n'est pas pris pour un identifiant | Joconde : libellés reconnus à 93,8 % | ✅ |
| L17 † | Corrections de la [relecture séparée](./audit-du-plan.md) du code (B1 à B12) | Un test nommé par défaut, suite complète verte | ✅ |
| L13 † | Filtre par type (personne, scène, objet, notion) sur les candidats | Gain de précision mesuré sur une référence relue | ⬜ demande une référence plus grande que 118 liens |
| L14 † | Lecture de JSKOS | Un partenaire qui en fournit | ⬜ pas de format sans corpus ni partenaire (feuille de route) |
| L15 | Relecture par des iconographes des 500 concepts les plus employés de Joconde (73 % des emplois) | Deux relecteurs, accord publié | 🚫 travail humain : environ 3 h par relecteur, à vingt secondes par jugement |
| L16 | Accord de la fondation Iconclass et du ministère sur les licences | Réponse écrite | 🚫 demande à faire par une personne |
