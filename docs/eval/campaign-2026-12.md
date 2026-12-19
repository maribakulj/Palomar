# Campagne d'évaluation à grande échelle — décembre 2026

Rapport de l'item A5 du plan `docs/cleanup/remediation-2026-12-17.md`. Il
donne les chiffres de l'état d'avant (commit `41ca536`, rejoué depuis un
worktree figé pour que les corrections ne contaminent pas la mesure), ceux
déjà disponibles après les phases B et C, et la liste des défauts qui forme
la phase D. Les outils sont dans `dev/campaign/` (README) ; les données
moissonnées et les sorties restent dans `target/` (non versionné), chaque
corpus avec son `manifest.json` (licence, URL, empreintes).

**État du rapport.** Trois corpus sont mesurés en entier (loc-marc21,
dnb-marc21, hal-dc, 2 000 notices chacun). La campagne de base des huit autres
a été interrompue par un recyclage du conteneur le 17 décembre et relancée le
18, plafonnée à 300 notices pour LIDO (environ 6 s par notice pour les treize
cibles et l'audit). Les sections marquées *en cours* seront complétées à leur
arrivée ; la liste D peut gagner un défaut LIDO ou IIIF, dans la limite de dix.

## 1. Corpus

| Corpus | Format | Notices moissonnées | Source | Licence |
|---|---|---:|---|---|
| loc-marc21 | MARC21 | 4 000 | SRU Library of Congress | domaine public |
| loc-mods | MODS | 1 500 | SRU Library of Congress | domaine public |
| dnb-marc21 | MARC21 | 3 000 | SRU Deutsche Nationalbibliothek | CC0 |
| bnf-intermarc-bib | INTERMARC | 6 013 | SRU BnF | Licence Ouverte 2.0 |
| bnf-intermarc-aut | INTERMARC autorités | 2 500 | SRU BnF | Licence Ouverte 2.0 |
| bnf-unimarc-bib | UNIMARC | 2 532 | SRU BnF | Licence Ouverte 2.0 |
| hal-dc | Dublin Core (OAI) | 3 000 | OAI-PMH HAL | Licence Ouverte |
| staedel-lido | LIDO (OAI) | 1 500 | OAI-PMH Städel | CC0 |
| museum-digital-lido | LIDO (OAI) | 3 500 | OAI-PMH museum-digital | CC0 par notice |
| ycba-lido | LIDO (OAI) | 300 | OAI-PMH Yale Center for British Art | conditions YCBA |
| iiif-manifests | IIIF Presentation | 224 | Cookbook IIIF, Bodleian | par institution |

Soit environ 28 000 notices. EAD et EAC-CPF n'ont pas de source ouverte
joignable depuis l'environnement : ils restent couverts par les seules
fixtures.

## 2. Robustesse et coût (base)

Sur 6 000 notices et treize cibles (78 000 conversions auditées) : **aucune
erreur d'import, aucune erreur d'export**. Les temps par notice et par cible
(export plus audit) sont bas pour les cibles directes — 0,3 à 0,9 ms pour DC,
MARC21, MODS, N-Triples, Turtle, JSON-LD, Linked Art — et plus élevés pour les
cibles qui écrivent un jeu de graphes ou l'historique : N-Quads 13,9 ms, PROV
12,8 ms, TriG 17,9 ms (loc-marc21). La relecture LIDO coûte plus : environ
6 s par notice pour l'ensemble des cibles, dominées par l'audit Linked Art.

**Lot et flux** (`dev/campaign/stream.clj`, état après C) : les sorties de
`convert` et de `convert-stream` sont identiques, ligne à ligne, sur 10 pages
loc-marc21 × 5 cibles (DC, MARC21, MODS, N-Triples, Linked Art) et sur 251
notices Städel × 3 cibles (DC, N-Triples, Linked Art). Seule différence, de
forme : un document en flux redéclare l'espace de noms par défaut sur son
`<record>`, qu'un lot hérite de la collection.

## 3. Verdicts et rétention (base)

| Corpus → cible | Verdicts | Rétention |
|---|---|---:|
| loc-marc21 → DC / MARC21 / MODS | 1 994 fidèles, 6 signalées | 0,23 / 0,24 / 0,24 |
| loc-marc21 → Linked Art | 1 323 fidèles, **677 signalées** | 0,20 |
| loc-marc21 → RDF (N-Triples, Turtle, CRM…) | 2 000 fidèles | **0,07** |
| loc-marc21 → IIIF | 2 000 fidèles | 0,00 |
| dnb-marc21 → DC | 1 934 fidèles, 66 signalées | 0,15 |
| dnb-marc21 → RDF | 2 000 fidèles | **0,04** |
| hal-dc → MARC21 / MODS | **2 000 signalées** | 0,78 |
| hal-dc → DC | 2 000 fidèles | 1,00 (sujets perdus à l'import non comptés) |
| hal-dc → RDF | 2 000 fidèles | **0,07** |

La lecture qui résume l'audit de départ : une cible RDF reçoit « fidèle » sur
toutes les notices en n'écrivant que 4 à 7 % des valeurs. Le verdict disait
vrai — tout le reste était déclaré — mais ne disait pas que presque rien
n'était gardé. B5 (ADR 0068) ajoute la rétention et les causes au rapport ; la
rétention de hal-dc → DC compte désormais les sujets perdus à l'import.

## 4. Oracle indépendant (base)

`dev/campaign/oracle.py` lit la source brute (lxml) et la sortie (rdflib pour
le RDF) sans le code de Palomar, et cherche quatre éléments cœur : titre,
créateur principal, date, sujets. « Trouvé » : la chaîne est dans la sortie ;
« en rôle » : elle y est au bon endroit.

| Cible | Créateur trouvé / en rôle | Date en rôle | Titre en rôle | Sujets en rôle |
|---|---|---|---|---|
| DC, MARC21, MODS (loc, dnb, hal) | 100 % / 100 % | 100 % | 100 % | 0 % |
| Linked Art (loc, dnb) | 100 % / 100 % | 0 % | 100 % | 0 % |
| N-Triples loc-marc21 | **0,8 % / 0 %** | 99,8 % | 100 % | 18 % |
| N-Triples dnb-marc21 | **0,1 % / 0 %** | 100 % | 100 % | 1,4 % |
| N-Triples hal-dc | **0 % / 0 %** | 7,9 % | 100 % | 0 % |

Après C1, sur 500 notices bnf-intermarc-bib (sortie par défaut, faits seuls) :
créateur en rôle **0,3 %** en N-Triples, 83,7 % en MARC21 et MODS. La règle
de création (ADR 0069) écrit l'auteur comme acteur de la création de l'Œuvre,
au statut des liens WEMI qu'elle prolonge ; or sur ces notices réelles
l'Œuvre et l'Expression ne sont que proposées (1 notice sur 500 en porte
comme faits). C1 corrige la fixture Bovary, pas le corpus : voir D1.

## 5. Mutations (sensibilité de l'audit)

`dev/campaign/mutate.clj` altère la sortie honnête d'une notice fidèle
(rôle changé, valeur dupliquée dans un autre rôle, dates inversées…) et
compte les altérations que l'audit signale. 150 notices par corpus.

| Corpus → cible | Base | Après B |
|---|---:|---:|
| loc-marc21 → DC | 378/635 | 545/635 |
| loc-marc21 → MARC21 | 364/680 | 679/680 |
| loc-marc21 → MODS | 413/696 | 548/696 |
| loc-marc21 → Linked Art | 39/408 | 39/408 |
| loc-marc21 → N-Triples | 391/407 | 391/407 |
| hal-dc → DC | 450/899 | 749/899 |
| hal-dc → Linked Art | 139/600 | 139/600 |
| hal-dc → N-Triples | 450/450 | 450/450 |
| **Total comparable** | **2 624/4 775 (55 %)** | **3 540/4 775 (74 %)** |

Restent manqués après B : DC créateur → contributeur (0/90 sur loc, 0/150 sur
HAL), MODS titre → titre alternatif (0/148), Linked Art agent ajouté en sujet
(`maker-also-about`, 0 partout) et type retiré (`drop-one-type`, 0 sur les
notices bibliographiques), N-Triples acteurs de P14 échangés (1/17). Sur
Städel (après B seulement) : Linked Art dates inversées 58/149, N-Triples
appellations échangées 2/150.

## 6. Défauts classés

Classes : *plantage* ; *perte silencieuse* (une valeur disparaît sans
déclaration) ; *faux négatif* (l'audit ne voit pas un défaut) ; *faux
positif* (l'audit signale ce qui est juste, ou déclare perdu ce qui est
écrit) ; *coût*.

- **Plantage** : aucun sur 6 000 notices et treize cibles.
- **Perte silencieuse** : la relation qui a la même valeur qu'un identifiant
  (HAL → MARC21 et MODS, toutes les notices) ; les éditeurs dont le nom porte
  la ponctuation ISBD en Linked Art (677/2 000 loc) ; le titre uniforme DNB
  écrit comme titre en DC (66/2 000). L'audit les voit tous.
- **Perte déclarée mais évitable** : l'auteur en RDF (§4) ; les sujets
  partout, faute de `:canon/subject`.
- **Faux négatifs** : les mutations manquées du §5.
- **Faux positif** : en RDF, le titre et la date écrits sur la Manifestation
  et sa publication sont comptés comme déclarés perdus (vérifié sur les
  fixtures pendant B5 : Bovary → Turtle donne 30 titres et 30 dates
  « perdus » alors que la sortie les porte) ; le texte du verdict de B5 les
  nomme donc à tort.
- **Coût** : la relecture LIDO (≈ 6 s par notice, toutes cibles).

## 7. Candidats de la phase D (au plus dix, le plus grave d'abord)

1. **L'auteur reste absent du RDF publié des notices réelles** : l'Œuvre et
   l'Expression n'y sont que proposées, et la création de C1 en hérite le
   statut. Correction de conception (affirmer la création, ou revoir la
   politique WEMI du socle) : **décision à prendre avec l'utilisateur.**
   *Tranché en D9 (option B, ADR 0070) : en INTERMARC, sans 145 aucune
   Expression n'existait ; l'Expression de la notice est désormais affirmée
   et l'auteur porte sa création. Auteur en rôle dans le N-Triples publié :
   loc 0,0 % → 98,6 %, BnF 0,3 % → 86,4 %.*
2. **HAL → MARC21 / MODS : une relation de même valeur qu'un identifiant est
   perdue sans déclaration**, et l'identifiant URL est écrit en MARC 010
   (LCCN). *Vérifié en D1 : la relation est déclarée perdue ; l'audit la
   croyait déplacée (faux positif). Le 010 reste (D10).*
3. **Linked Art : un éditeur à ponctuation ISBD est écrit nettoyé ou pas du
   tout, sans déclaration** (677/2 000 notices loc signalées). *Vérifié en
   D2 : écrit nettoyé ; faux positif de l'audit.*
4. **Audit RDF : titre et date écrits comptés comme perdus** ; le verdict de
   B5 les annonce à tort.
5. **Audit DC : une perte sans valeur (« rôle non exprimable ») excuse tout
   agent déplacé** ; la mutation créateur → contributeur passe (règle 3 de
   l'ADR 0065). *Vérifié en D4 : côté DC, l'opérateur du harnais rendait
   un XML invalide (faux positif) ; côté MARC21, la perte du rôle
   co-créateur excusait la 700 supprimée — corrigé dans l'audit.*
6. **Lecteur MODS : `titleInfo type="alternative"` lu comme titre propre** ;
   la mutation titre → alternatif passe. *Corrigé en D5.*
7. **Audit Linked Art aveugle à un agent ajouté en sujet et à un type
   retiré.** *Vérifié en D6 : sur notices bibliographiques, artefact du
   harnais ; sur LIDO, l'agent en sujet de l'objet est désormais vu, le type
   retiré l'était déjà.*
8. **DNB → DC : titre uniforme (240) écrit en `dc:title` sans déclaration**
   (66/2 000). *Vérifié en D7 : le 240 vaut le 245 ; faux positif de
   l'audit, levé par D1.*
9. **Linked Art bibliographique : date de publication jamais « en rôle »
   pour l'oracle** — défaut de l'exporteur ou de l'oracle, à trancher par la
   fixture. *Tranché en D8 : l'oracle ne lisait pas `used_for`
   (activité de publication), où le modèle Linked Art place la date ;
   corrigé, 99,8 % en rôle. Le `timespan` n'a que son libellé, sans
   bornes `begin_of_the_begin`/`end_of_the_end`.*

Observé après D1–D2, hors liste faute de place : le `$b` d'un 264 de
distribution (deuxième indicateur 2), que la lecture ne relève pas comme
éditeur, disparaît de DC, MARC21 et MODS sans déclaration (4 notices sur 500
loc-marc21).

Hors périmètre de ce plan (une fonctionnalité, pas un défaut, et la règle du
plan exclut d'en ajouter) : **les sujets**. Aucun `:canon/subject` n'existe ;
ils sont perdus, déclarés, vers toutes les cibles (0 % en rôle partout, sauf
18 % en N-Triples depuis MARC21). C'est le plus gros manque d'interopérabilité
mesuré ; il demande une décision séparée.
