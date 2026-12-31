# Revue indépendante de Palomar V1 sur le lot V14 (31/12/2026)

Revue en lecture seule du dépôt, branche `claude/beautiful-cori-aephlp` à 8925a63, dont le code est celui de `main` à 5b29172 que mesure le lot V14. Rien n'a été modifié dans le dépôt hors ce rapport. Les sorties de la campagne (`target/campaign/v14c/*.summary.edn`, `*.mutations.edn`, `*.mutation-rows.edn` et `out/<source>/page-NNNN.<cible>.jsonl`), les résultats de l'oracle (`target/campaign/v14c-oracle/*.json`, `aggregate.log`), le lot figé (`target/control-v14/`) et les conversions des institutions (`target/control-v14-oracle/`) ont été lus comme des données, avec Python lancé en `-I`. Les conversions refaites l'ont été avec le code du dépôt (`clojure.main` sur `src:resources`, ou `palomar.cli convert`). Les scripts et les notices d'essai sont hors du dépôt, dans `/tmp/claude-0/s/614568334674/scratchpad/review-v14/` (`pick.clj` et son enveloppe `pk`, qui convertit une notice et imprime son plancher, ses pertes et le verdict de l'audit ; `mut1.clj` et `mut2.clj` pour la mutation ; `tab.clj` pour les totaux ; `in/` pour les notices synthétiques). Chaque constat est marqué **CONFIRMÉ** (reproduit par exécution ou lu dans les sorties brutes) ou **PLAUSIBLE** (lu dans le code, sans cas réel, ou à arbitrer).

## Verdict

**Pas publiable avec cette note en l'état. Publiable après la correction des deux familles de valeurs fausses de la section A (ou, à défaut de correction, leur déclaration explicite comme valeurs fausses connues, ce que la promesse de la note interdit), la réparation des trois angles morts de l'oracle et du harnais qui les ont laissées passer (C1 à C3), et la réécriture des phrases relevées en B.**

Les chiffres de la note sont exacts : je retrouve à l'unité les totaux de la campagne, le tableau de l'oracle, les deux bornes et les rétentions. Les sept éléments que la note laissait non instruits ne cachent pas de valeur fausse de Palomar. Les deux erreurs de l'oracle viennent toutes deux d'un même défaut de lecture de l'oracle, sur le champ de réunion MARC 21 X11. Les quatre signalements sont des signalements conservateurs déjà connus. L'altération manquée n'a jamais été appliquée, à cause d'une expression régulière du harnais qui rend la sortie illisible.

En cherchant au-delà des cas signalés, j'ai en revanche trouvé deux familles de valeurs fausses dans des cibles garanties. L'audit les juge fidèles, et l'oracle les compte exactes ou ne les compare pas :

- **A1**, présente dans le lot V14 lui-même. Les termes répétés d'un MARC 21 653 sont fusionnés en un seul sujet : 3 notices LoC et 12 DNB sur le lot, 31 dans les corpus.
- **A2**, présente dans le lot V13 et les corpus LoC. Une fonction abrégée selon AACR2 en zone principale (« ed. », « comp. », « tr. », « arr. ») fait de l'éditeur, du compilateur ou du traducteur un auteur, créateur de l'Œuvre dans toutes les cibles. La phrase de la note « Un mot inconnu y donne une proposition ou une perte déclarée, jamais un fait » est ainsi contredite par le code même qui l'applique.

Ni l'une ni l'autre n'est une erreur d'échantillonnage. A1 passe l'oracle parce que son égalité « exacte » efface la ponctuation, et A2 parce que l'oracle LoC tire le rôle créateur de `usage="primary"`, comme Palomar le tire de la zone 100. Ce sont les deux cas de règle partagée que la revue précédente (C2) demandait d'éliminer.

Les corrections sont petites (une table de termes, une lecture du 653, deux lectures de l'oracle, une expression régulière). Elles touchent toutefois le lot V14, que cette revue vient de lire : il n'est plus aveugle. Le propriétaire doit choisir entre deux voies. La première est de publier les chiffres V14 comme mesure du code à 5b29172, en disant que deux familles de valeurs fausses y ont été trouvées ensuite et corrigées sans nouvelle mesure aveugle. La seconde est de tirer un lot V15.

## A. Valeurs fausses confirmées

### A1. MARC 21 653 : les termes répétés d'un même champ sont fusionnés en un seul sujet (CONFIRMÉ, lot V14)

MARC 21 définit le `$a` du 653 comme répétable, et chaque `$a` y est un terme d'index distinct. `subjects/read-field` (`src/palomar/plugins/subjects.clj:107-125`) joint tous les sous-champs principaux d'un champ par le `:join` du format (une espace en MARC 21, `marc21.clj` ; « , » en UNIMARC). Le 653 n'y a pas de cas propre (`subjects.clj:87`). Deux termes deviennent ainsi une vedette qui n'existe pas.

Je l'ai reproduit sur la **LoC 19031896** (`target/control-v14/loc-marc21/page-0148.xml`, `653 $a Aleksa Šantić, Antun Branko Šimić, and Zuko Džumhur $a Bosnian and Serbian literature`). Palomar écrit le sujet unique « Aleksa Šantić, Antun Branko Šimić, and Zuko Džumhur Bosnian and Serbian literature » en `dc:subject`, en MODS `<topic>`, en MARC 21 `653 $a`, en Linked Art `about` et dans les cibles de graphe (sorties de campagne `target/campaign/v14c/out/loc-marc21/page-0148.*.jsonl`). Le MODS de la LoC de la même notice donne deux `topic`. Je l'ai reproduit aussi sur la **DNB 1045500968** (lot V14), où « (BVFreieSLW)Verband … (BVFreieSLW)Geschichte 1939 - 1949 » est écrit comme un seul sujet, et sur la **DNB 1423333543** (`target/corpora/dnb-marc21/page-0014`), où 18 mots-clés sont fusionnés en un seul `dc:subject`. Le même défaut se reproduit sur une notice synthétique (`in/fam.xml`, `653 $a Alpha $a Beta`) : DC `Alpha Beta`, MODS `<topic>Alpha Beta</topic>`, MARC 21 `653 $a Alpha Beta`, Linked Art `Type "Alpha Beta"`. L'audit rend partout `:faithful`.

Fréquence (`scan653.py`) : 3 notices sur 299 de la LoC V14 et 12 sur 298 de la DNB MARC 21 V14 ; 23 notices dans les corpus LoC et 8 dans les corpus DNB. Je n'ai trouvé aucun UNIMARC 610 ni INTERMARC 619 à `$a` répété, ni dans le lot ni dans les corpus BnF, mais le même code les fusionnerait.

L'audit ne le voit pas parce que la sortie répète la lecture. L'oracle LoC le compte **exact**. `mods_facts` joint les parties d'un sujet MODS par « -- » (« A--B »), et `bare()` (`dev/oracle/compare.py:78`) retire tout caractère qui n'est ni lettre ni chiffre : « A--B » et « A B » ont donc la même forme nue. La valeur est rangée `agree-but-punctuation` (`compare.py:1500`), qui est une classe exacte (`compare.py:1646`). Dans `target/campaign/v14c-oracle/loc-mods-of-marc.json`, les sujets 653 sont confirmés à 653 sur 653, dont 64 par `agree-but-punctuation`. Quant aux sujets DNB, l'oracle ne les compare jamais (note, l. 90 et 250).

Correctif : chaque `$a` d'un 653 (et d'un 610 UNIMARC ou d'un 619 INTERMARC) est son propre sujet. Dans l'oracle, `agree-but-punctuation` ne doit pas couvrir un séparateur de subdivision (« -- ») mis face à une espace.

### A2. Une fonction abrégée en zone principale fait d'un éditeur un auteur (CONFIRMÉ, lot V13 et corpus ; absent du lot V14)

`mentions/marc-relator-terms` (`src/palomar/mentions.clj:807-822`) ne connaît que les libellés anglais en toutes lettres de la liste de la LoC. « ed », « comp », « tr », « arr », « editor of compilation » ou « creator » n'y sont pas, et un terme absent « never conflicts ». Une zone 100 dont le seul `$e` est « ed. » n'atteste donc aucune fonction. `agents/author?` (`src/palomar/plugins/agents.clj:69-78`) la tient alors pour un auteur, parce que « it is a creator and attests none », et l'ADR 0153 la garde créateur parce qu'elle « ne code aucune fonction ». Or la source en code une : « ed. » est la forme AACR2 du terme, d'usage courant dans les notices de la LoC antérieures à RDA.

Je l'ai reproduit sur la **LoC 7829329** (`target/control-v13/loc-marc21/page-0028.xml`, `100 1_ $a Mitzschke, Gustav Adolf, $e ed.`). Palomar écrit `dc:creator`, MODS `<roleTerm type="text">creator</roleTerm>`, Linked Art `created_by` → `Person`, et en RDF une `F28_Expression_Creation` `P14_carried_out_by` `E21_Person`. La sortie MARC 21 retire le `$e`, dont la perte est déclarée (« :marc21/f100_e is not written by the Dublin Core export »), et laisse la vedette sans fonction : l'éditeur y est désormais lu comme auteur par quiconque relit la sortie. L'audit rend `:faithful`, et `:misattributed` reste vide parce que les relateurs « attestés » sont vides. La même notice perd en outre le `$k` de son `710 Prussia. $k Laws, statutes, etc.`, écrit « Prussia. ».

Fréquence (`scan1xxe.py`) : dans les corpus LoC, 68 zones 1XX à `$e` « ed. », 30 à « comp. », 3 à « tr. », 2 à « arr. » et 1 à « j. c. comp. and ed. ». Le lot V13 en compte 4 sur 299 (3 « ed. », 1 « comp. »), et le lot V12 au moins une (LoC 8683799). Le lot V14 n'en compte aucune : son seul terme hors table est « author-compiler », pour lequel le défaut est sans effet.

L'oracle ne le voit pas. `mods_facts` (`compare.py:752`) donne le rôle `creator` à tout nom MODS `usage="primary"`, et le MODS de la LoC de 7829329 écrit justement `<name type="personal" usage="primary"><namePart>Mitzschke, Gustav Adolf, </namePart><role><roleTerm type="text">ed</roleTerm></role></name>` (`target/control-v13-oracle/loc/mods/`). « ed » n'est pas non plus dans `dev/oracle/loc_relators.json` (305 libellés, dont « editor » mais pas « ed »). Le créateur de Palomar est donc compté **exact**. Le lot V13 a été instruit sans relever ces quatre notices.

Correctif : ajouter à la table les abréviations AACR2 de la liste de la LoC (« ed », « comp », « tr », « arr », « ill », « joint ed », etc.). Mieux, faire d'un `$e` non reconnu en zone 1XX une fonction inconnue qui retire la présomption d'auteur : contributeur en DC et en MODS, aucune création en RDF et en Linked Art, perte déclarée. La phrase de la note (l. 41-42) deviendrait alors vraie. Dans l'oracle, ne plus déduire `creator` de `usage="primary"` quand un `roleTerm` est présent.

## B. Valeurs probablement fausses, ou à arbitrer

**B1. MODS : tout éditeur d'un `originInfo` est un éditeur commercial, quel que soit son `eventType` (CONFIRMÉ sur notice synthétique, PLAUSIBLE sur données réelles).** `mods.clj:476-479` lit le `publisher` de chaque `originInfo` sans regarder `@eventType`. Sur `in/mods-ev.xml`, un imprimeur (`eventType="manufacture"`), un distributeur et un numériseur (`eventType="digitization"`) donnent chacun `:canon/role :publisher`, quatre `dc:publisher`, quatre `<publisher>` MODS et quatre énoncés de publication Linked Art. L'audit rend `:faithful` partout. Les dates, elles, sont bien rangées par événement (`manufacture`, `unspecified`), et le 264 MARC 21 de second indicateur 3 est correctement traité (`in/fam.xml` : « Druckerei Y » n'est pas éditeur). Sur le lot V14, les quatre `originInfo eventType="digitization"` de la DNB MODS portent le même éditeur que la publication (page-0262 : « Museum of Fine Arts » deux fois), si bien que le défaut n'y produit pas de valeur fausse visible. L'oracle (`compare.py:781`) lit lui aussi le `publisher` de tout `originInfo`. Même règle partagée, donc.

**B2. Le nom d'une réunion MARC 21 est écrit sans son numéro, sa date ni son lieu, mais avec le `$0` de la réunion particulière (PLAUSIBLE, mineur).** DNB 368845389 (`target/control-v14/dnb-marc21/page-0149.xml`, `111 $a International Congress on X-Ray Optics and Microanalysis $n 12 $d 1989 $c Krakau $j Verfasser $4 aut $0 …`). Palomar écrit le nom selon l'ADR 0164 (`$a $q $e`) et déclare les autres sous-champs perdus. La sortie MARC 21 est un `111 $a` seul suivi du `$0` du douzième congrès : la vedette désigne la série, l'identifiant la session. Ce n'est pas une valeur fausse au sens strict, puisque la perte est déclarée, mais le couple vedette-identifiant est incohérent.

**B3. Identifiants avec qualificatif et ponctuation ISBD typés ISBN (CONFIRMÉ, mineur).** Treize valeurs de la LoC V14, dont « 1856979253 (lib. bdg.) : » et « 9060775996 : », sont écrites en Linked Art comme `Identifier` classé `ISBN` (aat:300417443) avec ce contenu entier. La valeur est celle du `020 $a` AACR2, mais ce contenu n'est pas un ISBN. Il faudrait au moins retirer la ponctuation finale. La DNB DC donne de même des prix et « Broschur » typés `tel:ISBN` par la source elle-même.

**B4. INTERMARC 260 lu comme publication quel que soit son second indicateur (PLAUSIBLE, mineur).** `events.clj` traite tout 260 INTERMARC comme une publication. Je n'ai pas vérifié dans le guide INTERMARC si les indicateurs 1 et 2 y distinguent la diffusion ou la fabrication, comme en MARC 21 264.

**B5. Titre MODS réduit au titre propre de la partie (à arbitrer).** DNB MODS r941029808 : le titre écrit est « J - P », l'ensemble étant en `relatedItem type="host"` et le volume en `mods:part`. C'est la règle des ADR 0151 et 0162, fidèle à la source, mais un `dc:title` « J - P » seul est inutilisable. L'oracle en fait des valeurs à examiner (5 notices DNB MODS, 103 DNB DC). Ce n'est pas faux. La note devrait le dire comme convention, ce qu'elle fait en partie (l. 180).

## C. Angles morts des instruments que le lot V14 révèle

**C1. Les deux erreurs de l'oracle ont une seule cause, dans l'oracle (CONFIRMÉ).** `marc_facts` (`compare.py:638`) lit les noms 111 et 711 avec les formes `abcqd` et `abcq`, comme un nom de personne, alors qu'en X11 `$c` est le lieu et `$d` la date de la réunion. Pour la **LoC 19031896** (`111 $a Naučni skup "Slovo o …" $d (2014 : $c Mostar, Bosnia and Herzegovina) $j author.`), le relateur `aut` de Palomar, tiré à juste titre du `$j author.`, est rattaché par l'oracle à un nom « … (2014 : mostar …) » qui n'est pas celui de Palomar, d'où `canon/relator|palomar-only` (`target/campaign/v14c-oracle/loc-mods-of-marc.json`, exemples). Pour la **DNB 368845389**, l'explicateur de source ne retrouve pas le `$a` sous la forme jointe et laisse `palomar-only` l'agent que le DC de la DNB omet. Dans les deux cas, Palomar écrit une valeur juste. Le tableau de la note (« dont en erreur » : 1 et 1) mesure ainsi un défaut de l'oracle, et la ligne LoC n'a aucune erreur de Palomar.

**C2. L'égalité « exacte » de l'oracle efface la structure (CONFIRMÉ).** `bare()` (`compare.py:78`) réduit une valeur à ses lettres et chiffres. Une fusion de deux termes, la perte d'un séparateur de subdivision ou un ordre de parties identique sous une ponctuation différente comptent comme exacts. C'est par là que A1 passe. La note dit d'une valeur qu'elle est « exacte » (l. 108) sans dire que l'égalité est celle des mots, et non de la valeur.

**C3. L'altération manquée n'a jamais été appliquée (CONFIRMÉ).** HAL dumas-01081624, N-Triples, `:realisation-reversed`. L'expression de `dev/campaign/mutate.clj:112`, `(<[^>]+>) <…R3_is_realised_in> (<[^>]+>)`, n'est pas ancrée en début de ligne, et `[^>]` y traverse les fins de ligne. Elle part du « < 30 weeks » du titre littéral (« … gestational age < 30 weeks », `target/control-v14/hal-dc/page-0032.xml`) et capture plusieurs lignes. La sortie altérée n'est plus du N-Triples (« expected a predicate IRI », ligne 19), et l'exception de l'audit est le comportement attendu face à une entrée invalide. L'inversion d'une réalisation n'a donc pas été testée sur cette notice, et le 21 152 sur 21 153 surestime d'une unité ce qui a été jugé. Rejoué avec `mut1.clj` et `mut2.clj`. Correctif : ancrer l'expression sur une ligne (`^(<[^>\s]+>) … (<[^>\s]+>) \.$` en mode multiligne) et relancer cette mutation.

**C4. Rôle LoC et éditeur MODS : deux lectures de l'oracle calquées sur celles de Palomar (CONFIRMÉ).** Voir A2 (`usage="primary"` vaut créateur) et B1 (éditeur de tout `originInfo`). Sur ces deux champs, l'accord n'est pas une observation indépendante.

**C5. Les excuses de source ne vérifient pas le rôle (CONFIRMÉ à la lecture, sans cas faux trouvé).** `as-in-source` et `institution-part` expliquent un agent par sa présence dans un champ de la source, sans regarder le rôle sous lequel Palomar l'écrit. `role-as-in-source` excuse les 18 « X [Herausgeber] » de la DNB DC que Palomar écrit créateur en MODS, ce qui est la convention. Un agent juste écrit sous un rôle faux passe ces excuses.

## D. Phrases de la note trop fortes ou inexactes

**D1. l. 41-42 : « Un mot inconnu y donne une proposition ou une perte déclarée, jamais un fait. »** Fausse pour les fonctions MARC 21 en zone principale (A2). Un `$e` inconnu y donne un fait, l'auteur, écrit dans toutes les cibles. La note le dit d'ailleurs elle-même l. 210-211 (« quand elle n'en code aucune »), sans voir qu'un terme non reconnu est traité comme une absence de fonction.

**D2. l. 16-18 et 26-27 : « Elle n'écrit pas de valeur que la notice ne dit pas … Les écarts à ces règles que les revues et les lots ont trouvés sont corrigés. »** La phrase est exacte à la lettre, puisque A1 et A2 n'avaient pas été trouvés. Elle ne peut toutefois plus rester sans mention des deux familles trouvées par cette revue, dont A1 est sur le lot V14 et A2 sur le lot V13 déjà instruit.

**D3. l. 88-100 : le tableau « Ce qu'il compare ».** Il nomme des champs dont l'oracle ne confirme presque rien, d'après les champs `coverage` des fichiers JSON de l'oracle :

- DNB DC : agents confirmés 7 sur 484, l'essentiel étant `institution-part` (453), avec 6 512 valeurs expliquées en tout ; titres 14 sur 299 ; dates 12 sur 299.
- DNB MODS : objets numériques 0 sur 219, autorités d'agent 0 sur 48, dates 65 sur 251.
- museum-digital : dates 0 sur 146 (`role-unconfirmed`).
- Städel : identifiants 16 sur 279 (262 `as-in-source`), dates 1 sur 171.
- BnF : dates 15 sur 336 et 15 sur 287.
- HAL : dates 21 sur 300.

« Comparé » vaut donc pour ces cases « lu par l'oracle », non « confirmé ». Le tableau doit donner, champ par champ, le nombre de valeurs confirmées exactes, ou retirer les champs que l'oracle ne confirme pas.

**D4. l. 103-106 : « Aucune cible de graphe (RDF, CIDOC CRM, PROV-O) ni Linked Art n'est comparée. »** Incomplet, comme l'était déjà la note précédente (revue précédente C4). La sortie **MARC 21** n'est comparée à rien, pour aucune source, alors que c'est la cible où A1 et A2 sont les plus graves (vedette contrôlée, `$e` retiré). La sortie **IIIF** non plus, pas plus que les sorties DC et MODS de HAL, du IIIF et des musées. Seules sont comparées les sorties DC et MODS de la DNB MARC 21, la sortie MODS de la DNB MODS et de la LoC, et la sortie DC de la BnF (`dev/oracle/battery.sh:89-114`).

**D5. l. 114-122 : la liste des excuses.** Elle omet trois issues « expliquées » que `compare.py` produit sur le lot. Les comptes de V14 sont : `not-in-source` 15 836, `as-in-source` 8 031, `institution-part` 2 383, `named-by-id-in-oracle` 311, `packed-in-source` 76, `composed-in-oracle` 19, `role-as-in-source` 18, `as-in-source-but-punctuation` 11, `composed-from-one-field` 1. La note ne cite ni `packed-in-source`, ni `composed-in-oracle`, ni `part-title-in-source` (absente de V14 mais possible). Elle ne dit pas non plus que toute issue hors des cinq classes est « expliquée » par défaut (`outcome_class`), ni que l'égalité exacte efface la ponctuation (C2). La phrase « une valeur que l'institution écrit plus courte que ce champ » ne fait pas comprendre que 2 383 agents sont ainsi excusés sur la seule DNB DC.

**D6. l. 127 : la borne.** La formule est celle du code (`bound_95`, `compare.py:1349`), et je retrouve 1,017 % pour 293 et 0,994 % pour 300. Deux conditions manquent cependant. La borne n'est donnée que si au moins 100 valeurs sont partagées (`MIN_SHARED`, `compare.py:1641`). Et pour le IIIF, elle mesure l'accord de Palomar avec une seconde lecture du manifeste écrite par le même projet, sans conversion d'institution : c'est presque une tautologie, qui n'a pas sa place dans un tableau de bornes. Je recommande de retirer la borne IIIF du tableau (l. 173), ou de l'écrire hors du tableau, comme contrôle de cohérence.

**D7. l. 137-145 : « 40 675 sorties : 37 158 jugées fidèles … sept cibles de graphe ».** Les fidèles comptent 733 sorties de la cible expérimentale `marc21-object` : 173 museum-digital, 279 Städel et 281 YCBA, d'après `*.summary.edn`. Les sorties des cibles garanties sont donc 36 425 fidèles. Les cibles de graphe sont huit et non sept : la note elle-même range PROV-O parmi elles (l. 104), et PROV-O répète les mêmes énoncés avec leur provenance.

**D8. l. 147 : « 21 152 altérations sur 21 153 ont été signalées. »** La phrase ne dit pas que les altérations portent sur 150 notices par source, et non sur le lot (`dev/campaign/final.sh:29`). Elle attribue la manquée à une exception de l'audit, alors que c'est le harnais qui a produit une sortie invalide (C3). Il faut écrire « 21 152 sur 21 152 appliquées, une non appliquée par défaut du harnais », puis la relancer.

**D9. l. 154-158 et tableau l. 161-173 : les deux notices en erreur.** La description est exacte. Une fois instruites, ce sont toutefois deux faux positifs de l'oracle (C1), et la note doit le dire, ainsi que son préambule (l. 7-10), qui annonce un lot non instruit.

**D10. l. 167-168 : « BnF INTERMARC 450 », « BnF UNIMARC 449 ».** Ces lignes ne portent pas sur les deux lots BnF du tableau de campagne (298 notices chacun). En mode contrôle, l'oracle lit les notices BnF que sa propre moisson sert dans chaque format, pour les deux lots ensemble (`battery.sh:43-49`). Je trouve, par numéro FRBNF :

- La comparaison INTERMARC porte sur 250 notices du lot INTERMARC et 200 du lot UNIMARC, relues en INTERMARC ; 48 notices du lot INTERMARC ne sont comparées nulle part, faute de DC de la BnF.
- La comparaison UNIMARC porte sur 200 notices du lot UNIMARC et 249 de l'autre ; 98 notices du lot UNIMARC ne sont pas comparées.

Les deux lignes partagent donc la plupart de leurs notices et ne sont pas deux mesures indépendantes. Le rapport aveugle le dit (`controle-v14-resultats-aveugles.md:138-141`). La note ne le dit pas.

**D11. l. 256-259 : la rétention.** Les bornes données (0,25 à 0,58) sont exactes si l'on exclut PROV-O (1,00 pour toute source MARC) et les refus IIIF (0,00). Il faut le dire.

**D12. l. 277-278 : « Ne sont pas encore lus en MARC : la publication et la description matérielle ».** Inexact : l'éditeur, le lieu et la date du 260 et du 264 sont lus et écrits (`dc:publisher`, `originInfo`, `took_place_at`, `timespan` ; `in/fam.xml`). Il faut nommer ce qui ne l'est pas (mention d'édition 250, collection 490, description matérielle 300, sans doute).

**D13. l. 57-58 : « Deux notices différentes sous un même identifiant ne sont jamais publiées ».** Vérifié : aucune des deux n'est écrite, avec ou sans `--stream`, et la troisième notice l'est (`in/dup.xml`). La commande sort toutefois avec le code 0 malgré son message `error:`, si bien qu'une chaîne de traitement ne le voit pas. La phrase est exacte, et le comportement est à corriger.

## E. Défauts de méthode

**E1. Indépendance.** L'oracle est écrit par le projet et lit plusieurs champs selon les règles de Palomar : rôle principal, éditeur MODS (C4), égalité sans ponctuation (C2), réunion X11 lue comme une personne (C1). La note le reconnaît en général (l. 122) mais en donne une portée trop faible. Les deux familles de A passent par ces règles partagées, et non par un trou d'échantillonnage.

**E2. Biais du tirage.** La note le décrit honnêtement (l. 194-202). J'ajoute deux points. Les comparaisons BnF portent sur une autre population que la campagne (D10). Le tirage ne fait pas apparaître A2 en V14 alors que le défaut touche une centaine de zones des corpus LoC : un lot de 299 notices LoC récentes sous-représente les notices AACR2.

**E3. Excuses qui peuvent masquer des erreurs.** `as-in-source` et `institution-part` ne regardent pas le rôle (C5). `agree-but-punctuation` couvre la fusion de valeurs (C2). `not-in-source` (15 836 valeurs du côté de l'institution) est sain dans son principe, mais son volume dit que l'oracle porte surtout sur ce que les deux côtés disent déjà.

**E4. Cohérence entre audit, oracle et mutations.** Les mutations portent sur la sortie et sur 150 notices par source ; les mutations de lecture de l'ADR 0157 sont des tests unitaires, non des mutations de campagne. Aucune mutation n'imite une fusion de valeurs ou un rôle présumé : ce sont exactement les deux familles trouvées. Une mutation de lecture « deux sujets fusionnés » et une autre « fonction ôtée d'une zone principale » mesureraient les deux angles morts.

## F. Points A à D de la revue précédente

Rejoués sur des notices d'essai et sur le lot V14 :

- **A1 à A6 sont corrigés.** Je lis « Louis XIV, King of France » et `100 0_ $a $b $c` (A1). Le sujet nom/titre est un `PropositionalObject` et les sous-champs du 600 sont copiés (A2). Le `displayLabel` MODS ne donne plus de `Digital Image` (A3). L'identifiant `@invalid` reste natif (A4). La date qualifiée n'est pas écrite et le `namePart` vaut « Smith, John » (A5). « [n.d.] » ne donne plus d'intervalle de temps (A6), mais reste écrit `dc:date` tel quel.
- **B1 corrigé** (245 `$a $n $p`, ADR 0151). **B2 corrigé** (ISBN classé ISBN, ADR 0152). **B3 corrigé** (illustrateur, éditeur et traducteur sont contributeurs en DC ; le compilateur reste créateur, `com` étant une fonction d'auteur, ce qui est défendable). **B4** déclaré dans la note (l. 215-219) ; j'ai vérifié qu'aucune sortie HAL n'écrit `Person`, `Group`, `E21`, `E74` ni `E39`. **B5** corrigé pour l'indicateur (720 de son espèce, ADR 0159 ; il reste 5 610 et 2 600 UNIMARC à indicateur blanc, et aucun INTERMARC), mais pas pour `$0` : 253 numéros BnF nus, sans préfixe de source, dans les sorties MARC 21 UNIMARC du lot. **B6 corrigé** (aucune IRI data.bnf.fr dans les sorties V14). **B7** corrigé par l'ADR 0156.
- **C1** est en partie corrigé (ADR 0154 : une partie stricte est à examiner), mais les excuses restantes ne regardent pas le rôle (C5), et l'égalité nue masque une fusion (C2). **C2** n'est pas corrigé sur trois lectures (C1, C4). **C3** est corrigé en tests (ADR 0157), pas en campagne. **C4 n'est pas corrigé** : la note ne dit toujours pas que la sortie MARC 21 n'est comparée à rien (D4). **C5 est corrigé** : le lot V14 comprend la DNB MODS, le IIIF, l'UNIMARC en campagne et deux producteurs de DC.
- **D1, D3 et D4 sont corrigés.** **D2** est corrigé, sauf pour la borne IIIF (D6). **D5** l'est en partie, mais l. 38-42 réintroduit une affirmation trop forte (D1). **D6** est traité l. 77-79. **D7** est corrigé pour la DNB (l. 205-208), et le compte des cibles de graphe est faux d'une unité (D7 ci-dessus).

## G. Correctifs recommandés, par ordre

1. Un sujet par `$a` répété du 653 (et du 610 UNIMARC, du 619 INTERMARC), avec un test sur la LoC 19031896 et la DNB 1423333543 (A1).
2. Abréviations AACR2 dans `marc-relator-terms`, et un `$e` non reconnu en zone principale traité comme une fonction inconnue, non comme une absence de fonction (A2). Test sur la LoC 7829329.
3. MODS : `publisher` d'un `originInfo` dont l'`eventType` n'est pas une publication lu sous le rôle de l'événement ou déclaré, non comme éditeur (B1).
4. Oracle : réunion X11 lue `$a $q $e` côté source, comme l'ADR 0164 la définit, et `$n $d $c` à part (C1). Pas de rôle créateur tiré de `usage="primary"` quand un `roleTerm` existe (A2). `agree-but-punctuation` sans effet sur « -- » face à une espace (C2). Excuses de source qui vérifient le rôle (C5).
5. Harnais : expression de `:realisation-reversed` ancrée sur une ligne, et la mutation manquée relancée (C3). Ajout de deux mutations de lecture, fusion de sujets et fonction de zone principale ôtée (E4).
6. Note : réécrire l. 41-42 (D1) ; mentionner A1 et A2 (D2) ; donner les comptes confirmés du tableau (D3) ; nommer MARC 21 et IIIF parmi les sorties non comparées (D4) ; compléter la liste des excuses (D5) ; retirer la borne IIIF du tableau et dire `MIN_SHARED` (D6) ; écrire 36 425 fidèles garanties, huit cibles de graphe et 150 notices mutées par source (D7, D8) ; instruire les deux erreurs et les quatre signalements (D9) ; expliquer les lignes BnF (D10) ; rétention hors PROV (D11) ; nommer les champs MARC non lus (D12).
7. Un code de sortie non nul quand une collision d'identifiant retient des notices (D13).
8. Décider entre publier les chiffres V14 comme mesure du code à 5b29172, avec A1 et A2 déclarés corrigés après mesure, ou tirer un lot V15 aveugle après les points 1 à 5.

## H. Ce que j'ai vérifié et trouvé solide

**Chiffres.** Les totaux se recalculent depuis les résumés bruts (`tab.clj`) : 37 158 fidèles, 3 513 vides, 4 signalées, 40 675 sorties, aucune erreur d'invariant, d'export ni d'import, et 21 153 mutations tentées pour 21 152 signalées. Le tableau de l'oracle est identique à `aggregate.log` et au rapport aveugle, les bornes YCBA et IIIF sont exactes, et la rétention correspond à `*.summary.edn`. Les 82 notices INTERMARC sans MARC 21 sont exactes (216 écrites sur 298). Le schéma Linked Art rejette deux documents INTERMARC sur 298 (`*.la-schema.edn`), et le IIIF n'a pas de schéma.

**Instruction des éléments que la note laissait ouverts :**

- Les quatre signalements DNB MODS (r1002907268, r994085796, r948752262, r979912164) ont tous un `originInfo eventType="digitization"` qui répète la date de publication, lue comme date de nature non précisée et écrite deux fois en `dc:date`. C'est un signalement conservateur, sans valeur fausse.
- Les deux erreurs de l'oracle sont de faux positifs (C1).
- L'altération manquée relève du harnais (C3).
- Les valeurs « à examiner » échantillonnées sont des conventions d'institution déjà décrites : préfixe « (DE-101) », « [Verfasser] » dans les noms de la DNB DC, mention d'édition de la BnF, titre propre de partie.
- Les notices jugées fidèles et lues ne portent pas d'autre valeur fausse que A1.

**Affirmations de la note confirmées :**

- L'espèce d'un agent est bien celle que dit son champ, pour MARC 100/110/111, `@type` MODS et le 720 à indicateur 1 ou 2 (l. 38-39). Je n'ai trouvé aucun cas contraire.
- Les contributeurs HAL ne sont jamais écrits comme personnes (l. 218-219).
- Aucune IRI data.bnf.fr n'apparaît dans les sorties (l. 232-233).
- Le 264 de second indicateur 3 ne donne pas d'éditeur.
- Les formules « s. l. », « s. n. » et « [n.d.] » ne donnent aucune entité.
- Deux notices sous un même identifiant ne sont pas écrites (l. 57-58, réserve D13).

**Non vérifié :**

- `--guard` au-delà de la lecture du code.
- Les cibles expérimentales.
- La sémantique des indicateurs du 260 INTERMARC (B4).
- Le classement par l'oracle des notices A2 du lot V13 : je n'ai pas relancé l'oracle V13 ; la déduction repose sur `compare.py:752` et sur le MODS de la LoC de la notice.
- Les comptes de A1 et A2, établis par motifs textuels sur les sources : l'ordre de grandeur est sûr, l'unité moins.
