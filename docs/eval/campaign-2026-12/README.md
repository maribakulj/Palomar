# Campagne de décembre 2026 — résultats agrégés publiés

Résultats de l'item E1 de `docs/cleanup/remediation-2026-12-20.md`, lus dans
la section 9 de [`../campaign-2026-12.md`](../campaign-2026-12.md). On y trouve
les agrégats seulement : aucune notice moissonnée, aucune sortie par notice.
Les lignes par notice citent les sources ; les commandes ci-dessous les
reconstruisent.

## Contenu

| Dossier | Ce qu'il contient |
|---|---|
| `manifests/` | Le manifeste de chaque corpus : source, licence, date de moisson, URL et SHA-256 de chaque page |
| `base/` | L'état d'avant, commit `41ca536`, rejoué depuis un worktree figé ; audit avec propositions (le seul que cet état connaît) |
| `after/` | L'état final, sortie publiée (faits seuls) : ce que reçoit un utilisateur de `convert` |
| `after-proposals/` | L'état final avec propositions, pour apparier l'audit et les mutations à la base ; `compare.edn` |
| `compare.md` | La comparaison appariée base → état final (`compare.clj`) |

Par corpus et par état :

- `<corpus>.summary.edn` : verdicts, rétention et temps par cible ;
- `<corpus>.pages.edn` : notices et pertes d'import par page ;
- `<corpus>.errors.edn` : erreurs d'import ou d'export ;
- `<corpus>.oracle.json` : l'oracle indépendant, par cible et par élément ;
- `<corpus>.mutations.edn` : les mutations signalées et appliquées, par
  cible et par opérateur.

`:seconds` est la durée du passage, en secondes ; `run.clj` l'écrivait en
millisecondes sous ce nom pendant la campagne, et `publish.py
--ms-as-seconds` l'a converti.

## Populations comparées

- **Audit et mutations** : `base/` contre `after-proposals/`, notice par
  notice (sa clé source et son rang dans la page) et cible par cible. Les
  deux côtés exportent et auditent avec les propositions. Ce qui n'existe que
  d'un côté est compté à part.
- **Oracle** : les sorties de `base/` (avec propositions) contre celles de
  `after/` (faits seuls), valeur par valeur. Un gain y est un minorant :
  l'état final est mesuré sur moins d'assertions que la base.
- L'oracle n'a pas de lecteur MODS ni IIIF : loc-mods et iiif-manifests
  n'ont pas de chiffres d'oracle.

## Reproduire

Les API changent : une nouvelle moisson ne redonne pas les mêmes octets. Les
SHA-256 des manifestes disent si une page est celle de décembre 2026.

```bash
python3 -I dev/campaign/harvest.py all
```

```bash
git worktree add ../palomar-base 41ca536
```

Pour chaque corpus `<c>`, avec `<n>` = 2 000 notices (300 pour les trois
corpus LIDO, 1 500 pour loc-mods, tout le corpus IIIF) :

```bash
(cd ../palomar-base && PROPOSALS=1 DUMP=1 clojure -J-Xmx3g -M:sandbox:dev "$PWD/../Palomar/dev/campaign/run.clj" "$PWD/../Palomar/target/corpora/<c>" <n> "$PWD/../Palomar/target/campaign/base")
```

```bash
DUMP=1 clojure -J-Xmx3g -M:sandbox:dev dev/campaign/run.clj target/corpora/<c> <n> target/campaign/after
```

```bash
PROPOSALS=1 clojure -J-Xmx3g -M:sandbox:dev dev/campaign/run.clj target/corpora/<c> <n> target/campaign/after-proposals
```

```bash
python3 -I dev/campaign/oracle.py target/corpora/<c> target/campaign/base
```

```bash
python3 -I dev/campaign/oracle.py target/corpora/<c> target/campaign/after
```

```bash
(cd ../palomar-base && clojure -J-Xmx3g -M:sandbox:dev "$PWD/../Palomar/dev/campaign/mutate.clj" "$PWD/../Palomar/target/corpora/<c>" 150 "$PWD/../Palomar/target/campaign/base")
```

```bash
clojure -J-Xmx3g -M:sandbox:dev dev/campaign/mutate.clj target/corpora/<c> 150 target/campaign/after-proposals
```

Puis, une fois les onze corpus passés :

```bash
cp target/campaign/after/*.oracle-rows.jsonl target/campaign/after-proposals/
```

```bash
clojure -M:sandbox:dev dev/campaign/compare.clj target/campaign/base target/campaign/after-proposals > compare.md
```

```bash
python3 -I dev/campaign/publish.py target/corpora docs/eval/campaign-2026-12 base=target/campaign/base after=target/campaign/after after-proposals=target/campaign/after-proposals
```

L'outil de la base est celui du commit courant (`dev/campaign/`), lancé
depuis le worktree figé : les mesures sont les mêmes des deux côtés, seul le
code mesuré change.
