# Lot de contrôle V13 : instruction des résultats

Date : 2026-12-31. Ce document instruit, notice par notice, ce que
`controle-v13-resultats-aveugles.md` a mesuré à l'aveugle. Ce document-là
n'est pas révisé : celui-ci classe chaque cas en convention (Palomar
écrit ce que sa source dit, ou suit une règle déclarée), limite de
l'oracle (la lecture que l'oracle fait de l'institution est fausse ou
incomplète) ou erreur de Palomar, et dit ce qui a été corrigé.

Le lot V13 a été lu pour corriger le code et l'oracle. Il est désormais
une donnée de développement (arbitrage du 2026-12-26, point 6) : ses
chiffres ne mesurent plus le code corrigé, et ne bornent rien. Un
nouveau lot de contrôle indépendant (V14), tiré après ces corrections et
sans recouvrement avec les lots V1 à V13, est nécessaire avant la V1.

## Erreurs de Palomar, corrigées

| Cas | Constat | Correction |
|---|---|---|
| BnF 47394722 (INTERMARC 245 `$a $i $h $i`), DNB 1121115896 (MARC 21 245 `$a $n $p $n`) | Le titre d'une partie joignait ses sous-champs dans l'ordre de la règle (`$a $h $i`, `$a $n $p`), non dans celui du champ : « Schleithal. Tome 1. Les naissances. De 1792-1820 » pour « Schleithal. Les naissances. Tome 1. De 1792-1820 » | ADR 0160 : les parties du titre dans l'ordre du champ (MARC 21, INTERMARC, UNIMARC). Corpus de développement : aucun titre concerné ; lot V13 : 1 sur 20 en INTERMARC, 1 sur 12 en UNIMARC, 1 sur 8 à la DNB |
| LoC 11624669 et 7 autres (MODS de la LoC lu, contre son MARC) | Le titre d'un `titleInfo` qui nomme une partie (`partNumber`, `partName`) était son `title` seul, le titre de la collection : « Abbott & Costello cartoons » pour « Abbott & Costello cartoons. Two on the isle » | ADR 0162 : le titre propre MODS porte la partie, dans l'ordre du document, comme l'ADR 0151 le fait pour le MARC ; 58 des 1 500 notices MODS de développement |
| DNB MODS r455359288, vers Linked Art (schéma) | Un éditeur de même nom que l'auteur collectivité était écrit `Group` du fait de l'auteur, sans `id` : document refusé par le schéma | ADR 0161 : un éditeur n'est typé que par ses propres mentions, avec leur nœud, sinon il est un énoncé de l'activité |
| Mutation `contributor-to-creator` manquée (16 notices : 14 BnF UNIMARC, 1 INTERMARC, 1 LoC) | L'audit acceptait un Dublin Core ou un MODS qui écrit créateur une vedette principale dont les fonctions codées ne font pas un auteur (illustrateur, graveur, éditeur commercial : « J.F. Jarvis, Publishers », `110 $4 pbl`) ; un test unitaire tenait ce choix | ADR 0163 : une telle sortie est signalée |
| LoC 6846032 (MARC 21 `111 1# $a Paris. $q Peace Conference, $d 1919. $e American Commission to Negotiate Peace.`) | La réunion nommée après une juridiction était lue par son `$a` seul : « Paris », la ville, écrite créatrice | ADR 0164 : le nom d'une réunion est son `$a`, son `$q` et ses `$e`, dans l'ordre du champ ; 2 des 4 000 notices MARC 21 de la LoC en développement |

## Limites de l'oracle, corrigées

| Cas | Constat | Correction de `compare.py` |
|---|---|---|
| LoC 18504748, 19397639, 19408074, 20600392, 21289547, 22332531, 24010240 | Le MODS de la LoC donne la fonction en texte (`roleTerm type="text"` « author ») et le nom avec sa forme développée ; l'oracle ne lisait que le code, et ne rapprochait pas le nom sans sa forme développée | Un terme de fonction en texte qui est un libellé du vocabulaire MARC donne son code ; une fonction d'un nom sans son qualificatif est « moins précise » |
| BnF 39266668, 48566081 | Le Dublin Core de la BnF écrit le créateur « Nom (Nord). Auteur du texte » et l'éditeur « Nom (Lille) » : deux formes du nom, deux rôles ; l'oracle rapprochait le nom nu de la seule forme éditrice | Les rôles des valeurs de l'oracle dont le nom sans qualificatif est celui de Palomar sont comptés ; un contributeur pour un créateur est « plus faible », non contraire |
| DNB DC 1082320773, 1143546040, 1210822555, 1219160032 | Le Dublin Core de la DNB dit `dc:creator` ce que son MARC dit 710 `$4 isb` ; Palomar lit le Dublin Core et suit sa source | Le rôle que la source Dublin Core énonce est « comme dans la source » |
| `creator-role-dropped` du MODS (DNB MODS r1425069703) | L'opérateur de mutation ne retirait que le terme `creator`, non le code `cre` | Le code est retiré aussi ; la mutation est prise (1 sur 1) |

## Conventions, maintenues

- LoC 20588733 (`111 $a … $n (1st : $d 2017 : $c Vancouver, B.C.)`) et
  la DNB (« Kongress der jungen Aktivisten » pour « …, 2, 1949,
  Erfurt ») : le numéro, la date et le lieu d'une réunion restent natifs
  et sont déclarés perdus là où ils ne sont pas écrits (ADR 0101). L'oracle
  compte LoC 20588733 en erreur ; c'est la seule erreur qui reste après
  correction, et elle est de convention.
- La subdivision ou le lieu d'une collectivité (« Sozialdemokratische
  Partei Deutschlands. Ortsverein », dont la 110 donne `$g Dürkheim`) :
  le `$g` reste natif, déclaré perdu par chaque cible ; l'identifiant GND
  de la collectivité est écrit (ADR 0101).
- Le DC de la DNB qui ne donne que la partie (« 2024, Nr. 24 ») : Palomar
  lit ce Dublin Core et écrit ce qu'il dit.
- « Biography » (MODS de la LoC) : un `<genre authority="marcgt">` que
  le MODS donne lui-même, sujet de forme, en plus de la vedette entière.
- HAL hal-01722434 : le Dublin Core de HAL donne deux `dc:title`, le
  second étant le complément du premier ; Palomar écrit les deux, comme sa
  source.
- Städel 6511z, 14596z : un titre alternatif que le LIDO donne lui-même
  (`pref="alternative"`).
- museum-digital « Tariana » : la première forme du nom que le LIDO donne
  à l'acteur (« Tariana », « Tariana people », « Tarianas »).
- BnF UNIMARC Cramoisy, Delâtre, Houry, Thiery : une 702 (imprimeur,
  libraire) que le Dublin Core de la BnF n'écrit pas et ne nomme que dans
  le texte de l'adresse ; Palomar l'écrit contributeur.
- DNB RDF (Biebelried, epubli) : deux formes d'un même nom entre le MARC
  et le RDF de la DNB.
- Les identifiants sans le préfixe de l'institution (« (DE-101) »,
  « (OCoLC) », « ISBN », « DLC ») : la valeur est celle du sous-champ.

## Signalements résiduels de l'audit

Les deux sorties signalées par la campagne sont des refus prudents de
l'audit, non des sorties fausses :

- BnF UNIMARC cb43638217r, vers MARC 21 : deux fédérations du Parti
  communiste français (710 `$c Ardèche`, créatrice ; 711 `$c Drôme`,
  contributrice, ADR 0129) partagent le nom canonique « Parti communiste
  français. Fédération », leur `$c` restant natif. Toutes deux sont écrites
  720 `$4 aut` (ADR 0159, forme non énoncée). Leurs fonctions étant
  identiques, l'audit ne peut dire laquelle porte le rôle créateur et ne
  le compte pas.
- DNB MODS r911237615, vers Dublin Core : la notice date de 1991 sa
  publication et sa numérisation (date d'événement non dit). Le Dublin
  Core écrit deux `dc:date 1991` et déclare perdu l'événement de
  publication ; sa relecture ne garde qu'un fragment, et l'audit ne peut
  compter les deux occurrences.

## Résidus déclarés, inchangés

- Schéma Linked Art : 5 documents BnF INTERMARC refusés pour
  `/part_of/*/type` (ADR 0133).
- IIIF : les 300 documents sont des `DigitalObject`, que le validateur
  n'a pas de schéma pour vérifier.
