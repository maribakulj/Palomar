# Proposition — un modèle canonique des sujets et des assertions d'indexation

- Statut : **arbitrée le 2026-12-22** : les huit réponses recommandées ont
  été retenues ; la décision est l'ADR 0075, le plan
  `docs/cleanup/subjects-2026-12-22.md`
- Date : 2026-12-20
- Origine : revue indépendante du 2026-12-20, § 4 (« préparer ensuite une
  proposition distincte de modèle canonique des sujets et des assertions
  d'indexation, qui devra faire l'objet d'un arbitrage avant
  implémentation »)
- Périmètre : ce document décrit l'état, les options et les questions à
  trancher. Il ne modifie ni le code ni un ADR ; la décision prise fera
  l'objet d'un ADR.

## 1. État actuel

Palomar ne porte aucun sujet sur son socle canonique. Le constat se lit
format par format.

- **MARC21, UNIMARC, INTERMARC** : les champs 6XX (600, 610, 650, 651 ;
  UNIMARC 600, 606, 607 ; INTERMARC 600, 606, 607, 610) sont lus comme
  natifs (`:marc21/f650_a`…), sans règle vers le socle. Un aller-retour dans
  le même format les réécrit tels quels. Tout autre export les déclare perdus
  (`:dropped`, cause `:unimplemented`).
- **Dublin Core et MODS** : `dc:subject` et `mods:subject` sont aussi des
  natifs. Ils sont déclarés perdus hors aller-retour.
- **LIDO** est le seul format modélisé (ADR 0052, `lido_rules`). Chaque
  sujet est une valeur structurée (`:lido/subject-concept`,
  `:lido/subject-person`, `:lido/subject-place`). Les règles le classent :
  - ce que l'objet **montre** (ofness) : `P62_depicts`, et en Linked Art
    `represents` ;
  - ce dont l'objet **traite** (aboutness) : `P65` → `E36` →
    `P129_is_about`, et en Linked Art `about`.
  Le classement se fait par le type du sujet, son vocabulaire (Iconclass)
  ou le type de son identifiant. Un sujet de personne ou de lieu doté d'une
  URI d'autorité est ce nœud ; sans URI, il est un nœud local à la notice.
- **La vue RDF bibliographique** (LRMoo/CRM) n'écrit aucun sujet.
  L'oracle de la campagne compte donc les sujets d'un N-Triples comme
  « trouvés » seulement (D4), jamais « en rôle ».
- **L'audit** : un sujet natif absent de la sortie est compté « déclaré
  perdu ». La rétention le compte contre la conversion (ADR 0068). Les
  chiffres par corpus figurent dans le rapport de campagne
  (`docs/eval/campaign-2026-12.md`, §§ 4, 6 et 7).

Conséquence : toute conversion d'une notice bibliographique vers un format
autre que le sien perd tous ses sujets. C'est la première cause de perte
déclarée sur les corpus BnF, LoC et DNB.

## 2. Ce qu'est un sujet

Un sujet n'est pas une propriété de la ressource comme un titre. C'est une
**assertion d'indexation** : un indexeur, à une date, selon un vocabulaire,
dit que la ressource traite de quelque chose ou en montre quelque chose. Elle
a cinq composantes, que les formats portent inégalement :

| Composante | Exemples | MARC21 | UNIMARC / INTERMARC | DC | MODS | LIDO |
|---|---|---|---|---|---|---|
| Objet : un concept, une personne, une collectivité, un lieu, une œuvre, une période | « Révolution française », Hugo, Paris | par le champ (600 personne, 610 collectivité, 650 concept, 651 lieu) | par le champ (600, 601, 606, 607) | non | par l'élément (`topic`, `name`, `geographic`, `temporal`) | par le type d'ensemble |
| Vocabulaire | LCSH, RAMEAU, GND, Iconclass, AAT | 2e indicateur, `$2` | `$2` | `xsi:type` parfois | `@authority` | `conceptID@source` |
| Identifiant d'autorité | URI id.loc.gov, ARK BnF | `$0`, `$1` | `$3` (notice d'autorité BnF) | non | `@valueURI` | `conceptID` |
| Forme : vedette précoordonnée ou facettes | « France -- Histoire -- 1789-1799 » | `$a $x $y $z $v` | `$a $x $y $z $j` | chaîne | éléments enfants ordonnés | termes séparés |
| Relation : traite de, montre, a pour forme/genre | aboutness, ofness, genre | 6XX vs 655 | 606 vs 608 | non | `genre` à part | ofness / aboutness |

Deux composantes manquent partout ou presque :

- **Qui** a indexé, et **quand**. MARC21 l'indique en partie par `$5` et
  par l'agence de catalogage du 040.
- **La portée**, c'est-à-dire l'entité dont il s'agit : l'œuvre (ce dont
  traite le texte) ou l'exemplaire (une reliure armoriée, un ex-libris). En
  LRMoo, le sujet d'un texte est celui de l'œuvre ou de l'expression, pas de
  la manifestation.

## 3. Options

### Option A — un champ canonique qualifié, comme les agents

`:canon/subject` est une valeur documentaire (chaîne) sur un fragment qui
porte des coordonnées, comme `:canon/agent` avec `:canon/role` et
`:canon/relator` :

- `:canon/subject-kind` : `:topic`, `:person`, `:corporate`, `:place`,
  `:work`, `:period`, `:genre` ;
- `:canon/subject-scheme` : `lcsh`, `rameau`, `gnd`, `iconclass`, ou
  l'absence de schéma ;
- `:canon/subject-id` : l'URI d'autorité ;
- `:canon/subject-relation` : `:about`, `:depicts`, `:form`.

Une vedette précoordonnée reste **une** chaîne (« France -- Histoire --
1789-1799 »), ses subdivisions en coordonnées ordonnées.

- **Pour** : c'est le patron déjà éprouvé des agents ; aller-retour
  MARC21 ↔ MODS ↔ DC direct (DC perd le type et le schéma, déclarés) ; la
  campagne et l'oracle peuvent mesurer « en rôle » dans chaque format ; le
  coût est faible.
- **Contre** : l'assertion d'indexation n'a ni auteur ni date propres ; une
  vedette à facettes n'est pas décomposée pour le RDF.
- **RDF** : `P129_is_about` (ou `P62_depicts`) de l'œuvre (F1), ou de
  l'expression faute d'œuvre affirmée, vers un nœud. Ce nœud est l'URI
  d'autorité quand la source en donne une ; sinon un nœud local à la notice
  (`E55_Type`, `E21_Person`, `E53_Place`…), étiqueté `P190`. Une étiquette
  commune ne fait pas une identité (ADR 0041).

### Option B — l'indexation comme événement (attribution)

Chaque sujet devient un `E13_Attribute_Assignment` : `P140_assigned_attribute_to`
pointe vers l'œuvre, `P141_assigned` vers le sujet, `P177_assigned_property_of_type`
vers `P129`, et `P14` vers l'indexeur quand il est connu. Le socle porte une
valeur structurée qui garde toutes les composantes.

- **Pour** : fidèle à la nature d'assertion ; donne une place à l'indexeur
  et à la date ; s'accorde avec le statut des assertions de Palomar
  (proposée ou affirmée, ADR 0023).
- **Contre** : lourd ; la plupart des sources ne disent ni qui ni quand,
  si bien que l'événement serait le plus souvent vide ; Linked Art et les
  formats plats n'en ont pas l'équivalent ; double le nombre de nœuds.

### Option C — une valeur structurée native relevée telle quelle

Comme les sujets LIDO aujourd'hui : chaque format garde une valeur
structurée native (`{:label :scheme :id :kind :parts}`), et chaque export
la lit directement, sans champ canonique.

- **Pour** : aucune perte de structure ; peu de travail par format.
- **Contre** : n formats × m cibles de correspondances au lieu de n + m ;
  c'est exactement ce que le socle canonique évite (ADR 0003) ; l'audit
  par ré-import ne peut pas comparer des sujets de deux formats.

### Recommandation

L'option A, avec deux réserves tirées de B :

1. le **statut** de l'assertion distingue l'indexation transcrite
   (affirmée) d'un sujet que Palomar inférerait (proposé), comme pour les
   agents ;
2. un indexeur attesté (MARC21 `$5`, agence du 040) devient une
   coordonnée optionnelle, `:canon/subject-source`, sans événement.

L'événement d'attribution (B) reste ouvert pour une source qui dirait qui
indexe et quand ; aucune des onze sources de la campagne ne le fait.

## 4. Questions à arbitrer

1. **Option** : A (recommandée), B ou C ?
2. **Portée** : le sujet d'une notice bibliographique est-il celui de
   l'œuvre (F1), proposé comme elle, ou celui de l'expression de la notice
   (F2), affirmé ? La première lecture est la plus juste. La seconde est
   publiable par défaut (ADR 0070 : seule l'expression de la notice est
   affirmée).
3. **Vedettes précoordonnées** : une chaîne avec ses subdivisions en
   coordonnées (A), ou une facette par subdivision (« France », « Histoire »,
   « 1789-1799 ») ? La décomposition perd l'ordre qui fait le sens de la
   vedette ; la chaîne seule n'est pas interrogeable par facette en RDF.
4. **Identité des nœuds de sujet** : un nœud local par notice sans URI
   (comme les agents, ADR 0063), ou un nœud partagé par vocabulaire et
   libellé, au titre d'une proposition de réconciliation ?
5. **Forme et genre** (MARC21 655, UNIMARC 608, MODS `genre`) : sujet de
   relation `:form`, ou champ canonique distinct (`:canon/genre`), comme le
   type d'objet LIDO ?
6. **LIDO** : son modèle actuel (ofness/aboutness) migre-t-il vers le champ
   canonique, ou reste-t-il propre aux objets de musée, le champ canonique
   ne servant qu'aux notices bibliographiques ?
7. **Mesure** : l'oracle lira les sujets en rôle dans chaque cible
   (MARC21 6XX par type, MODS `subject`, DC `subject`, RDF `P129`,
   Linked Art `about`). Accepte-t-on qu'une cible qui ne peut dire le type
   (DC) compte le sujet en rôle et déclare le type perdu ?
8. **Ordre** : les sujets viennent-ils avant ou après le modèle
   « responsabilité attestée / interprétation » des agents (ADR 0071) pour
   les rôles qu'ils partagent (une personne sujet n'est pas un agent de la
   notice) ?

## 5. Ce que l'option A coûterait

Estimation, en lots comparables à ceux du cycle de consolidation :

- socle et règles d'import : MARC21, UNIMARC, INTERMARC, MODS, DC (5
  spokes) ;
- exports : MARC21 6XX par type, MODS `subject`, DC `subject`, vue LRMoo
  (`P129`), Linked Art (`about`) ;
- audit : comparaison par ré-import (sujet + type + schéma), contrôle RDF
  et Linked Art en rôle ; mutations (sujet déplacé, type changé) ;
- campagne : sujets mesurés en rôle partout ;
- ADR et migration : aucun id existant ne change ; de nouveaux nœuds
  apparaissent.

Rien de ceci ne sera commencé avant l'arbitrage.
