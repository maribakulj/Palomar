# V9 — lot de contrôle : méthode, biais et portée (26/12/2026)

Cette note répond au point 6 de la revue du 26/12/2026. Elle fixe ce que
le lot de contrôle mesure avant que la campagne finale le lise, et ce
qu'il ne mesure pas.

## 1. Le lot

Le lot a été tiré par `dev/control/sample.py` avant toute correction de
la V9. Il est gelé dans `target/control/` (notices) et
`target/control-oracle/` (conversions des institutions). Les empreintes
SHA-256 de chaque page sont dans `manifest.json` et dans
`docs/eval/controle-v9-manifeste.json`. Ni les notices ni les sorties de
Palomar sur ces notices n'ont été lues pendant les corrections : seules
des empreintes et des comptes ont été calculés.

| Corpus | Notices | Tirage |
|---|---|---|
| loc-marc21 | 300 | année pondérée par son effectif, puis une position au hasard |
| dnb-marc21 | 300 | idem |
| bnf-intermarc-bib | 300 | idem |
| hal-dc | 300 | un numéro de dépôt au hasard |
| museum-digital-lido | 100 | un rang au hasard dans les listes des trois instances |
| staedel-lido | 99 | des identifiants au hasard dans la liste complète |
| ycba-lido | 100 | idem |

## 2. Recouvrement avec la mise au point

Les identifiants du lot ont été comparés à ceux de toutes les
représentations des corpus de mise au point (`target/corpora` et
`target/oracle`), sans lire les notices. Les identifiants comparés sont
le MARC 001, le MODS `recordIdentifier`, le LIDO `lidoRecID`, les
identifiants OAI, les URI de la DNB et de la BnF et les numéros HAL.

Une seule notice Städel figurait aussi dans la mise au point. Elle est
écartée de l'évaluation, avec son empreinte
(`docs/eval/controle-v9-exclusions.json`). Après exclusion, aucune
notice du lot ne figure dans la mise au point.

## 3. Biais du tirage

- **Catalogues SRU (LoC, DNB, BnF).** Le serveur ne sert que les
  premières notices d'une requête : 10 000 à la LoC, 5 000 à la DNB et à
  la BnF. Le tirage pondère chaque année de 1600 à 2025 par son
  effectif, puis prend une position au hasard parmi les premières
  notices de cette année, dans l'ordre du serveur. Les comptes par année
  donnent la part des notices que ce tirage peut atteindre :

  | Catalogue | Notices datées 1600–2025 | Années au-delà de la limite | Part atteignable |
  |---|---|---|---|
  | LoC | 9 771 583 | 155 sur 426 | 19,7 % |
  | DNB | 40 771 524 | 131 sur 426 | 2,1 % |
  | BnF | 15 784 602 | 288 sur 426 | 12,2 % |

  La répartition des années est donc celle du catalogue. À l'intérieur
  d'une année chargée, en revanche, le lot ne contient que les notices
  que le serveur place en tête. Cet ordre n'est pas documenté et peut
  favoriser les notices les plus anciennement saisies. Les notices sans
  date indexée, et celles d'avant 1600, ne peuvent pas être tirées.
- **HAL.** Un numéro au hasard sous 6 000 000, et un nouveau tirage pour un
  numéro sans dépôt. Ce tirage est uniforme sur les dépôts existants, dans
  la version que l'API sert.
- **Musées.** Städel et YCBA : un tirage uniforme sur la liste OAI
  complète. museum-digital : un tirage uniforme sur les rangs des trois
  instances interrogées, et non sur toutes les instances.
- Le même germe redonne les mêmes tirages, mais pas les mêmes notices :
  un catalogue change.

Les taux mesurés valent pour ces populations atteignables, non pour les
catalogues entiers.

## 4. Ce qui compte comme une observation

- Une observation est une notice d'une institution. Les représentations
  d'une même notice ne sont pas des observations indépendantes : la DNB
  en MODS, en RDF et en Dublin Core, la LoC en MARC et en MODS.
  `dev/oracle/aggregate.py` compte chaque notice une fois par
  institution. Elle est en erreur si l'une de ses comparaisons trouve
  une erreur.
- La borne (règle de trois, 95 %) n'est donnée que si aucune notice n'est
  en erreur et si au moins 100 notices ont été comparées
  (`MIN_SHARED`). En dessous, aucune borne n'est donnée : le lot IIIF de
  mise au point (39 manifestes) n'en a pas.
- Les classes de `compare.py` restent séparées. L'accord exact, le
  « moins précis, non contraire » (`role-weaker`, `role-unconfirmed`),
  la perte et l'erreur ne sont jamais additionnés en un taux d'accord.

## 5. Trois niveaux évalués à part

1. **Lecture canonique.** Les faits que Palomar lit de la notice,
   comparés à la conversion de l'institution (`facts.clj` sans cible).
2. **Inférences.** Les entités WEMI et les créations que Palomar infère
   sont des propositions (`:proposed`). L'oracle ne les juge pas, car aucune
   institution ne les publie. L'audit de fidélité les compte à part, et
   aucune cible qui n'énonce que des faits ne les écrit comme faits.
3. **Sorties réelles.**
   - L'audit de fidélité relit chaque sortie écrite.
   - La comparaison de sortie (`facts.clj <cible>`, comparaisons
     `…-out`) relit la sortie DC ou MODS de Palomar et la compare à la
     conversion de l'institution vers le même format. C'est une
     comparaison indépendante au niveau de la sortie : DNB en MODS et en
     DC, LoC en MODS, BnF en DC.
   - Une notice que la cible ne sait pas écrire est comptée « refusée »,
     non comparée.

## 6. Règle d'usage

Si le lot de contrôle est consulté pour corriger Palomar, il devient une
donnée de mise au point. Il faut alors tirer un nouveau lot
indépendant avant de mesurer à nouveau.
