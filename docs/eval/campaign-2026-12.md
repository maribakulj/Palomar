# Campagne d'évaluation à grande échelle — décembre 2026

Rapport de l'item A5 du plan `docs/cleanup/remediation-2026-12-17.md`. Il
donne les chiffres de l'état d'avant (commit `41ca536`, rejoué depuis un
worktree figé pour que les corrections ne contaminent pas la mesure), ceux
déjà disponibles après les phases B et C, et la liste des défauts qui forme
la phase D. Les outils sont dans `dev/campaign/` (README) ; les données
moissonnées et les sorties restent dans `target/` (non versionné), chaque
corpus avec son `manifest.json` (licence, URL, empreintes).

**État du rapport.** Complet. Les sections 2 à 7 donnent l'état d'avant et
les constats qui ont formé la phase D ; la section 8 (item E1) rejoue toute la
campagne sur l'état final, sur les onze corpus (2 000 notices, 300 pour LIDO,
1 500 pour loc-mods, 224 manifestes IIIF), et met chaque chiffre en regard de
celui d'avant, mesuré avec les mêmes outils. **La section 9 remplace les
chiffres de la section 8** : la revue du 2026-12-20 a corrigé les instruments
(audit de la sortie publiée, rétention, oracle aligné par notice, rôles RDF),
et la campagne a été refaite avec eux.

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

## 8. Avant / après (E1)

La campagne est rejouée sur l'état final (`cee76e7`, D1–D10 faits) et
comparée à la base `41ca536`. Pour que les deux colonnes mesurent la même
chose, l'oracle actuel (corrigé en D8) est repassé sur les sorties d'avant, et
les mutations d'avant sont rejouées avec les opérateurs corrigés en D4 et D6
dans le worktree figé : un opérateur qui ne s'applique pas ne compte plus,
ce qui retire les 102 à 150 « mutations » Linked Art d'avant sur les notices
bibliographiques, qui ne changeaient rien à la sortie.

**Robustesse et coût.** 14 624 notices, treize cibles chacune : aucune
erreur d'export, avant comme après. Les seules erreurs d'import sont IIIF
(185 sur 224, inchangées) : 176 manifestes Bodleian en Présentation 2
(`@id`), que le lecteur, qui ne lit que la Présentation 3, refuse par un
message explicite, et 9 pages 404 en HTML que le moissonneur a enregistrées
comme manifestes. Le coût ne bouge pas : environ 5,5 s par notice LIDO pour
toutes les cibles, 2 ms d'audit par notice MARC21 en Linked Art.

**Verdicts.** Notices signalées, toutes cibles d'un corpus confondues :

| Corpus | Avant | Après | Ce qui a changé |
|---|---:|---:|---|
| loc-marc21 | 695 | 18 | Linked Art 677 → 0 (éditeur ISBD, faux positif, D2) ; restent 6 par cible DC, MARC21, MODS |
| dnb-marc21 | 66 | 0 | titre uniforme égal au titre, faux positif (D1, D7) |
| hal-dc | 4 000 | 0 | relation de même valeur qu'un identifiant, faux positif (D1) |
| bnf-unimarc-bib | 96 | 96 | DC 96 → 0 (titre uniforme, D1) ; MARC21 0 → 96, voir plus bas |
| bnf-intermarc-bib, bnf-intermarc-aut | 12 | 12 | inchangé (4 autorités par cible DC, MARC21, MODS) |
| loc-mods | 2 | 0 | |
| iiif-manifests | 7 | 6 | DC 6 → 1 ; MARC21 0 → 4, voir plus bas |
| LIDO (3 corpus) | 0 | 0 | |
| **Total** | **4 878** | **132** | |

**Rétention des cibles RDF** (N-Triples ; Turtle, JSON-LD, TriG, N-Quads et
CRM suivent) : loc-marc21 0,071 → 0,122 ; dnb-marc21 0,043 → 0,078 ; hal-dc
0,066 → 0,089 ; bnf-intermarc-bib 0,072 → 0,149 ; bnf-unimarc-bib 0,063 →
0,105 ; loc-mods 0,119 → 0,162 ; LIDO + 0,004 à 0,008. Les cibles de
re-import bougent peu (DC, MARC21 et MODS à ± 0,002), sauf loc-mods → DC,
MARC21 et MODS (0,973 → 0,956, 0,992 → 0,975) : D5 lit désormais un
`titleInfo` typé comme titre variant, que ces exports déclarent perdu au lieu
de l'écrire comme titre propre.

**Oracle indépendant**, part en rôle, avant → après (les cellules non citées
ne bougent pas) :

| Corpus → cible | Créateur | Date | Sujets |
|---|---|---|---|
| loc-marc21 → N-Triples | **0,0 % → 98,2 %** | 99,8 % | 18,0 % → 20,5 % |
| dnb-marc21 → N-Triples | **0,0 % → 67,7 %** | 100 % | 1,4 % |
| bnf-intermarc-bib → N-Triples | **0,0 % → 84,5 %** | 100 % | 8,6 % |
| bnf-unimarc-bib → N-Triples | **0,0 % → 98,7 %** | 100 % | 4,5 % |
| hal-dc → N-Triples | 0,0 % → 0,0 % | 7,9 % | 0 % |
| Städel → DC / Linked Art / N-Triples | 94,7 % → 95,2 % | + 3,4 à 4,6 points | — |
| loc-marc21, dnb-marc21 → Linked Art | 100 % | 99,8 %, 100 % (D8 : la date était déjà là, l'oracle ne la lisait pas) | 0 % |

Les deux écarts au-dessous de 98 % ont leur cause établie. À la DNB, près
de la moitié des notices à auteur nomment un traducteur codé (`$4 trl`, 978
sur 2 000) : leur auteur a créé l'Œuvre, que la notice ne fait que proposer,
et sa création reste donc proposée, hors de la sortie par défaut (ADR 0070).
En INTERMARC, 84,5 % dépasse les 81,6 % des cibles de re-import, où l'oracle
ne retrouve pas le créateur de 18 % des notices ; l'écart n'est pas analysé
plus avant. HAL reste à 0 % : la règle de création ne s'applique qu'à
la famille MARC (ADR 0069, `convert/to-pivots`), et DC, MODS et IIIF n'en ont
pas.

**Mutations** (sensibilité de l'audit, 150 notices par corpus) : altérations
signalées sur altérations appliquées.

| Corpus | DC | MARC21 | MODS | Linked Art | N-Triples |
|---|---|---|---|---|---|
| loc-marc21 | 378/635 → **635/635** | 364/680 → **679/680** | 413/696 → **696/696** | — | 391/407 → 465/481 |
| dnb-marc21 | 412/804 → **876/876** | 416/877 → **877/877** | 450/750 → **750/750** | — | 453/453 → 598/598 |
| hal-dc | 450/899 → **899/899** | 0/0 → 900/900 | 0/0 → 750/750 | — | 450/450 |
| bnf-intermarc-bib | 355/473 → **473/473** | 296/473 → **473/473** | 244/473 → **473/473** | — | 147/147 → 408/408 |
| bnf-unimarc-bib | 352/649 → **649/649** | 277/660 → **660/660** | 343/626 → **626/626** | — | 425/428 → 461/469 |
| bnf-intermarc-aut | 131/393 → **393/393** | 0/393 → **393/393** | 262/393 → **393/393** | — | — |
| loc-mods | 433/707 → 567/707 | 348/759 → 485/759 | 420/707 → **707/707** | — | 437/437 |
| staedel-lido | 440/722 → **722/722** | — | — | 296/740 → 645/740 | 3/152 |
| museum-digital-lido | 302/602 → **602/602** | — | — | 300/602 → 601/602 | 299/299 |
| ycba-lido | 450/750 → **750/750** | — | — | 288/750 → 469/750 | 234/300 |
| iiif-manifests | 33/33 → 38/38 | 39/39 → 35/35 | 0/39 → 39/39 | — | 78/78 |
| **Total** | | | | | **11 417/19 507 (58,5 %) → 20 720/21 751 (95,3 %)** |

Une ligne passe de 0/0 à n/n quand l'audit d'avant signalait déjà la sortie
honnête (HAL → MARC21 et MODS, faux positif D1) : aucune mutation n'avait
de notice fidèle où s'appliquer.

**Ce qui reste manqué ou signalé, consigné comme limite connue** (la phase D
a ses dix corrections ; règle 9 du plan) :

- *loc-mods → DC et MARC21* : créateur → contributeur (0/137), entrée
  principale ↔ secondaire (0/137 chaque sens), et 3 suppressions d'un créateur DC sur 137 ; cause
  non analysée.
- *Linked Art (LIDO)* : dates inversées (Städel 58/149, YCBA 33/150) quand
  le début et la fin tombent la même année ; `name-to-statement` sur YCBA
  (0/150) ; agent changé en influence (Städel 146/150, YCBA 139/150).
  Causes YCBA non analysées.
- *N-Triples* : acteurs de deux P14 échangés (loc 75/91, UNIMARC 36/44) ;
  appellations
  échangées sur LIDO (Städel 2/150, YCBA 89/150).
- *bnf-unimarc-bib → MARC21* : 96 notices signalées après, aucune avant. Un
  même agent est principal (700 `$4` 350) et secondaire (702 `$4` 440) ;
  l'exporteur écrit sa 700 avec `$e contributor`, rôle générique que la
  source ne donne pas, et l'audit de B, qui compare désormais les rôles, le
  relit comme inventé. La sortie est la même avant et après : c'est l'audit
  qui voit maintenant ce terme, que la source ne donne pas (elle dit
  illustrateur).
- *iiif-manifests → MARC21* : 4 manifestes sur 39, un `540 $3` « digital
  reproduction » relu comme inventé ; cause non analysée.
- *Hors D* : la création n'est écrite que pour la famille MARC (DC, MODS,
  IIIF : créateur à 0 % en RDF) ; IIIF Présentation 2 n'est pas lu ; les
  sujets restent hors périmètre (§7).

## 9. Campagne refaite avec les instruments corrigés (revue du 2026-12-20)

La revue du 2026-12-20 a montré que les instruments des sections 3 à 8
mesuraient en partie autre chose que ce qu'ils annonçaient : `run.clj`
auditait avec les propositions une sortie exportée sans elles (D1), la
rétention agrégée ignorait les pertes d'import (D2), l'oracle comparait une
page entière à une page entière, si bien que deux notices aux auteurs
échangés obtenaient 100 % (D3), et `rdf_out` comptait « en rôle » tout sujet
et toute année présents parmi les littéraux (D4). Les chiffres de la section
8 restent comme trace ; **ceux de cette section les remplacent.** Les
agrégats, les manifestes et les commandes sont publiés dans
[`campaign-2026-12/`](./campaign-2026-12/README.md).

**Dispositif.** Base : `41ca536`, rejouée depuis un worktree figé, avec les
outils actuels. État final : le code de cette branche après les corrections
du cycle (B, C) et de E1a ci-dessous. Onze corpus, 14 439 notices importées
(et 185 pages IIIF refusées), treize cibles chacune. Trois passages : la base (avec propositions, le seul audit
qu'elle connaisse), l'état final tel qu'il est publié (faits seuls) et
l'état final avec propositions, qui seul s'apparie à la base pour l'audit et
les mutations. Une valeur n'est comparée que si les deux côtés l'ont mesurée
sur la même notice, la même cible et le même opérateur (`compare.clj`) ;
l'oracle compare la sortie de la base, propositions comprises, à la sortie
publiée finale, qui en porte moins : ses gains sont des minorants. L'oracle
n'a pas de lecteur MODS ni IIIF.

**Défauts trouvés par la campagne et corrigés avant sa reprise (E1a).** La
première passe sur l'état final a montré quatre défauts, chacun reproduit,
testé rouge puis corrigé ; tous les jobs de l'état final ont ensuite été
relancés.

- *L'export MARC21 écrivait `$e contributor`* sur une 700 qui répète le nom
  de la vedette, terme que le réimport lit comme un relateur attesté : 96
  notices UNIMARC (déjà notées au §8) et 9 LoC signalées. Corrigé : la 700
  ne porte que ce que la source atteste.
- *C2 ne faisait auteur que `aut` et `cre`* (ADR 0071). Un compositeur, un
  artiste, un cartographe en vedette ne créait rien, ni une vedette BnF dont
  le code de fonction reste dans son schéma : le corpus UNIMARC est fait
  d'estampes et de partitions (1 323 des 1 327 vedettes alignées portent un
  tel code), l'INTERMARC à moitié (543 sur 1 152). ADR 0072 : les relateurs
  de créateur que nomme RDA font un auteur ; un code non lu fait un **auteur
  présumé**, dont la création est proposée, absente de la sortie publiée,
  présente avec les propositions, déclarée perdue en Linked Art.
- *L'audit de création (C3) lisait le socle seul* ; le socle INTERMARC ne
  relève que la 100, et 203 notices dont le traducteur en 700 crée à juste
  titre l'Expression étaient signalées dans toutes les cibles RDF. L'audit
  lit désormais un tel agent sur la mention source, comme la création.
- *L'oracle lisait la date de vie d'un acteur LIDO comme date de l'objet* :
  museum-digital 0 % → 100 % en rôle, sans changement de Palomar.

**Verdicts, appariés** (propositions des deux côtés, 185 907 couples notice ×
cible) : **4 878 notices signalées avant, 18 après.** HAL 4 000 → 0 (relation
de même valeur qu'un identifiant, faux positif), loc-marc21 695 → 0 (dont
Linked Art 677, éditeur ISBD, faux positif, et les 6 + 9 relateurs ci-dessus),
UNIMARC 96 → 0, DNB 66 → 0, loc-mods 2 → 0, IIIF 7 → 6, autorités INTERMARC
12 → 12. La sortie publiée (faits seuls) en compte autant, 12 autorités et 6
manifestes.

**Rétention**, appariée, avant → après. Les cibles RDF gagnent ce qu'écrit la
création et l'Expression affirmée : N-Triples loc-marc21 0,071 → 0,123,
dnb-marc21 0,043 → 0,084, INTERMARC 0,072 → 0,147, UNIMARC 0,063 → 0,103,
loc-mods 0,095 → 0,129, HAL 0,062 → 0,083, IIIF 0,121 → 0,181 ; LIDO + 0,003
à 0,008. MARC21 dnb-marc21 0,201 → 0,269 (les relateurs écrits en `$4`). Les
reculs : loc-mods → DC, MARC21, MODS − 0,016 (D5 du 17 : un titre typé lu
comme variant, déclaré perdu), Linked Art BnF − 0,015 et − 0,017 (les auteurs
présumés, déclarés perdus). Sortie publiée (faits seuls), N-Triples :
loc-marc21 0,104, dnb-marc21 0,068, INTERMARC 0,125, UNIMARC 0,063, HAL
0,043 ; le reste n'existe qu'avec les propositions.

**Oracle**, part en rôle sur les notices alignées, base → sortie publiée
finale (cellules inchangées omises) :

| Corpus → cible | Créateur | Ce qui l'explique |
|---|---|---|
| loc-marc21 → N-Triples | 0,0 % → **96,6 %** | Expression affirmée et création (ADR 0069, 0070) |
| loc-marc21 → Linked Art | 100 % → 96,9 % | un éditeur ou un illustrateur en vedette n'est plus créateur du texte (ADR 0071) |
| dnb-marc21 → N-Triples | 0,0 % → **66,9 %** | les textes traduits : l'auteur crée l'Œuvre, seulement proposée |
| dnb-marc21 → Linked Art | 100 % → 66,9 % | un texte traduit est celui du traducteur ; l'auteur est déclaré perdu |
| INTERMARC → N-Triples | 0,0 % → **38,5 %** | les vedettes au code BnF non lu : création proposée (ADR 0072) |
| INTERMARC → Linked Art | 81,9 % → 36,5 % | mêmes vedettes, déclarées perdues |
| UNIMARC → N-Triples | 0,0 % → 0,3 % | presque toutes les vedettes au code non lu |
| UNIMARC → Linked Art | 5,0 % → 0,0 % | idem ; 5 % partout ailleurs : le socle ne garde que le nom (`$a`), sans prénom |
| HAL → N-Triples | 0 % → 0 % | la création n'existe que pour la famille MARC |

Titres : 99,8 à 100 % en rôle partout. Dates : 100 % en RDF depuis MARC21 et
LIDO ; HAL 0 % en RDF et en Linked Art (une `dc:date` ne dit pas quel
événement elle date : déclarée perdue) ; UNIMARC → DC, MARC21, MODS 69,5 %,
inchangé. Sujets : trouvés à 0,1–8 %, en rôle nulle part (section 7, et la
proposition `docs/proposals/subject-indexing-model.md`).

**Mutations**, appariées : **11 413 / 19 503 signalées avant (58,5 %),
18 477 / 19 503 après (94,7 %)** ; 621 mutations ne s'appliquent qu'à l'état
final (la base signalait déjà la sortie honnête). Toutes cibles confondues,
l'état final signale 20 741 des 21 774 mutations qu'il permet (95,3 %).

### Limites restantes, par corpus

- **Städel → N-Triples** : 3 mutations sur 152 signalées, avant comme après.
  `appellations-swapped` (148 / 150 manquées) échange les appellations de
  deux entités ; l'audit RDF compare des faits par valeur et rôle, pas
  l'entité qui porte un nom. `p14-targets-swapped` (acteurs de deux P14
  échangés) a la même cause : loc 17 / 88, UNIMARC 9 / 45, YCBA 5 / 150
  manquées.
- **YCBA → Linked Art** : 469 / 750. Manquées : `name-to-statement` (150 /
  150, un nom déplacé en déclaration), `dates-swapped` (117 / 150, le début
  et la fin d'une même année), `maker-to-influence` (11), `maker-also-about`
  (2), `drop-one-type` (1). Städel → Linked Art : 645 / 740, `dates-swapped`
  91 / 149. YCBA → N-Triples : `appellations-swapped` 61 / 150.
- **loc-mods → DC et MARC21** : créateur → contributeur (137 / 137
  manquées en DC), vedette principale ↔ secondaire (137 / 137 chaque sens en
  MARC21), 3 créateurs DC supprimés sur 137. Cause non analysée : MODS ne lit
  pas `roleTerm` (ADR 0071), piste la plus probable.
- **BnF** : les codes de fonction UNIMARC et INTERMARC autres qu'auteur et
  traducteur ne sont pas lus ; leurs vedettes sont des auteurs présumés, hors
  de la sortie publiée et de Linked Art. Le socle UNIMARC ne garde que le nom
  de la vedette (le prénom est déclaré perdu). Le socle INTERMARC ne relève
  pas les 7XX. 12 autorités INTERMARC répètent une forme de nom en 100 que le
  socle ne relève pas : perte silencieuse que l'audit signale.
- **DNB** : l'auteur d'un texte traduit est absent de Linked Art (déclaré
  perdu) et seulement proposé en RDF.
- **HAL, loc-mods, IIIF** : pas de création (famille MARC seulement), pas de
  date en RDF ni en Linked Art pour une `dc:date`.
- **IIIF** : 6 manifestes signalés — un `540 $3` « digital reproduction »
  relu comme inventé (4), une déclaration requise en HTML (1), une langue
  rapportée au fournisseur (1) ; 185 pages refusées à l'import (Présentation 2,
  pages HTML), comme au §8.
- **Sujets** : hors périmètre ; aucune cible ne les écrit en rôle.

### Ce qui reste à arbitrer

- Une table des codes de fonction BnF (UNIMARC, INTERMARC), prise dans la
  liste publiée par la BnF et vérifiée code par code, ferait de la plupart
  des auteurs présumés des auteurs ou des contributeurs (ADR 0072). Sans
  elle, les estampes et partitions BnF n'ont pas de créateur publié.
- Linked Art pourrait écrire l'auteur d'un texte traduit dans une partie
  distincte de la Création ; il est aujourd'hui déclaré perdu.
- Le modèle des sujets (proposition séparée).

## 10. Codes de fonction BnF lus (ADR 0073, 2026-12-22)

Ce paragraphe remplace, pour la BnF, la première limite et le premier point à
arbitrer du §9. La table `resources/palomar/vocab/bnf/function-codes.edn`
compose trois listes publiées :

- la table 2 de la LoC (UNIMARC → MARC21, 2001) ;
- l'annexe C UNIMARC traduite par la BnF (2011) ;
- le référentiel INTERMARC « Fonctions » de la BnF (2015), qui ne donne
  que des libellés.

Chaque code INTERMARC est contrôlé sur la conversion que la BnF fait
elle-même des 2 481 notices servies dans les deux formats. La table lit
101 codes UNIMARC et 37 codes INTERMARC ; les codes écartés figurent dans
la table avec leur motif. Les deux corpus bibliographiques ont été repassés
(2 000 notices chacun, treize cibles, oracle) au commit `dcaf8b2`.

| | UNIMARC | INTERMARC |
|---|---|---|
| notices dont une vedette est un auteur établi | 5 → 444 | 1 118 → 1 824 |
| auteurs présumés | 1 726 → 74 | 2 033 → 261 |
| aucune création (graveur, illustrateur…) | 0 → 1 213 | 0 → 1 066 |
| créateur en rôle, N-Triples publié (oracle) | 0,3 % → 30,4 % | 38,3 % → 46,3 % |
| créateur en rôle, Linked Art (oracle) | 0,0 % → 1,6 % | 36,6 % → 45,5 % |
| verdicts, 13 cibles | 26 000 fidèles | 26 000 fidèles |

La rétention monte de 1 à 2 points sur les cibles RDF, Linked Art et
MARC21 (le `$4` est maintenant écrit). Elle baisse en N-Quads et TriG
(UNIMARC 0,103 → 0,096, INTERMARC 0,147 → 0,140) : ces sorties portent
les propositions, et les créations présumées des graveurs n'existent plus.

**Point à arbitrer.** Les estampes ont perdu leur création proposée. Leur
vedette porte un code de graveur (UNIMARC 350, INTERMARC 0410), soit `egr`,
que RDA ne compte pas parmi les créateurs de l'Œuvre. Or la zone INTERMARC
100 est la « vedette principale auteur ». Si un graveur en vedette est le
créateur de l'estampe, il faut une règle qui fasse primer la zone sur le
code pour ce cas, ce que l'ADR 0071 refuse pour l'éditeur scientifique.
