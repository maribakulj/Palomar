# V5 — Corpus de référence : protocole et fiches

> **Remplacé le 23/12** par l'oracle institutionnel exhaustif : voir « Note de plan : V5 réécrit » dans `docs/cleanup/v1-2026-12-22.md`. Personne ne vérifiera ces 25 227 faits à la main. Les fiches restent disponibles pour un contrôle ponctuel facultatif.


Ce document décrit le lot V5 du plan `docs/cleanup/v1-2026-12-22.md`. La
borne d'erreur de la V1 repose sur une vérification humaine : une personne
du métier contrôle, champ par champ, 300 notices par format source garanti,
tirées au hasard. Palomar prépare les fiches ; il ne remplit pas le verdict.
Tant qu'une personne n'a pas rempli les fiches, ce lot n'est pas fait, et
aucune borne d'erreur n'est publiée.

## Ce que l'on vérifie

On vérifie les **faits** que Palomar énonce de chaque notice, sur son
plancher canonique : titres, agents et leur rôle, dates, identifiants,
sujets et leur type, notes, droits. On ne vérifie pas chaque sortie une à
une. L'audit de fidélité garantit déjà que chaque cible écrit ces faits dans
leur rôle, ou les déclare perdus, et les campagnes V2–V4 l'ont mesuré sur
toutes les notices. Un fait juste ici est donc juste sur les treize cibles.

Les pertes ne sont pas à juger : une valeur absente des fiches n'est pas une
erreur. Le verdict porte sur ce que Palomar affirme.

## Les fiches

Elles sont produites par une commande :

```bash
clojure -J-Xmx4g -M:sandbox:dev dev/reference/sheets.clj target/reference/v5
```

La commande écrit un fichier TSV par format source (`marc21`, `unimarc`,
`intermarc`, `mods`, `dc`, `lido`, `iiif`), lisible dans un tableur. Le
fichier `draw.edn` liste les notices tirées.

Le tirage est fait avec une graine fixe (20261223) parmi les notices des
corpus de la campagne : il est reproductible. Les formats sont tirés des
corpus suivants :

- MARC21 : LoC et DNB ensemble ;
- LIDO : Städel, museum-digital et YCBA ensemble ;
- IIIF : les 39 manifestes lisibles, tous pris, faute d'en avoir 300.

Les notices d'autorité MARC sont exclues : aucune cible ne les écrit (ADR
0088).

Chaque ligne d'une fiche est un fait, avec ces colonnes :

| Colonne | Contenu |
|---|---|
| `corpus`, `notice` | le corpus, puis l'identifiant de la notice (001, ou identifiant OAI) |
| `champ source` | là où le fait a été lu : pour MARC et MODS, le champ tel que la source l'écrit (étiquette, indicateurs et sous-champs) ; pour DC, LIDO et IIIF, la règle qui l'a lu, qui nomme l'élément (`dc-title`, `lido-inventory`) |
| `fait` | le champ canonique (`title`, `agent`, `date`, `subject`…) |
| `qualificatifs` | le rôle de l'agent, le type et la relation du sujet, le vocabulaire, la langue… |
| `valeur` | la valeur que Palomar énonce |
| `verdict` | à remplir : `ok`, ou `erreur` |
| `classe` | à remplir pour une erreur : E1 à E4 (ADR 0079) |
| `remarque` | à remplir au besoin |

Les quatre classes d'erreur de l'ADR 0079 :

- **E1** : valeur altérée (caractère parasite, troncature, forme que la
  source ne donne pas) ;
- **E2** : valeur mal lue (bon texte, mauvais champ ou mauvais type) ;
- **E3** : valeur mal attribuée (mauvaise entité, mauvais rôle) ;
- **E4** : valeur inventée.

## Seuil et suite

Le seuil est **zéro erreur** des classes E1 à E4 sur les 300 notices d'un
format. Chaque erreur relevée est corrigée à la source, avec un test qui la
reproduit, et le format est retiré au hasard sur une nouvelle graine.

Avec 300 notices sans erreur, la borne publiée est la suivante : au plus
1 % de notices erronées pour des notices semblables, à 95 % de confiance.
C'est la règle de trois, 3/300.

## Statut

Les fiches ont été produites le 2026-12-23 avec la graine 20261223 :

| Format | Notices tirées | Sur | Faits à vérifier |
|---|---:|---:|---:|
| MARC21 | 300 | 6 901 | 6 021 |
| UNIMARC | 300 | 2 531 | 3 098 |
| INTERMARC | 300 | 6 013 | 1 703 |
| MODS | 300 | 1 500 | 4 583 |
| DC | 300 | 3 000 | 7 407 |
| LIDO | 300 | 2 806 | 2 233 |
| IIIF | 39 | 39 | 182 |

Elles ne sont pas versées au dépôt : la commande les refait à partir des
corpus, avec le même tirage (graine fixe, notices listées dans `draw.edn`). Aucune n'a encore été vérifiée par une personne. La
borne d'erreur de la V1 n'est donc pas établie.
