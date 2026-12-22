# Audit du plan et de son exécution

22 décembre 2026. L'audit a été mené par la même session que le plan : il n'est pas indépendant. Il s'est appuyé sur des mesures plutôt que sur une relecture, en appliquant l'outil à l'export entier de Joconde, à 470 notices du Städel et à onze tables publiées. Chaque constat dit ce qui l'a révélé.

## 1. Constats qui ont changé le plan

**A1. Presque tout Joconde était déclaré « concept inconnu ».** Le premier passage sur 2 656 137 termes en rejetait 2 647 501. Un mot comme *homme* était pris pour un identifiant de Joconde, parce que les identifiants ARK n'ont pas de forme reconnaissable. Les tests, écrits sur Iconclass dont les notations se reconnaissent, ne pouvaient pas le voir. *Lot L12 : un terme est un identifiant si le vocabulaire le contient, un libellé sinon.*

**A2. L'audit de fidélité ne voyait pas les traductions.** Il écarte les valeurs dérivées, qui copient d'ordinaire une valeur de la source ; une traduction n'en copie aucune. Un exporteur aurait pu la perdre en silence, ce que Palomar promet d'empêcher. *Lot L9.* Corriger ce point a aussitôt révélé le suivant.

**A3. Une proposition acceptée changeait de sens dans Linked Art.** Elle passait de `represents` (l'image montre) à `about` (l'image évoque). L'exporteur ne reconnaissait que le statut `:asserted`. Le défaut existait avant ce chantier, pour tout sujet proposé puis accepté. *Lot L10.*

**A4. `translate --to` taisait les pertes de l'export** et le nombre de propositions retenues. *Lot L11.* La commande annonce aussi qu'elle est hors du périmètre garanti de la V1 (ADR 0079).

**A5. La composition de tables ne rendait presque rien** : cinq lignes au lieu de 2 516 pour Iconclass → Wikidata → GND, parce que deux liens sans type ne donnaient aucun lien. Ils donnent maintenant un lien sans type, donc une proposition.

## 2. Constats qui n'ont pas changé le plan, et qu'il faut connaître

**A6. Une réponse plus large peut être vraie et presque inutile.** Si les 118 liens du ministère étaient tenus pour relus, 34 % des notices de Joconde recevraient une réponse sûre. Mais 102 263 des 137 000 réponses plus larges environ sont *animaux* (`25F`), et plus de la moitié des réponses plus larges viennent d'un ancêtre situé à six degrés ou plus. Limitée aux correspondances directes, la part tombe à 19 %. C'est ce second chiffre qui décrit l'état du monde. L'option `--max-steps` borne la remontée et le rapport donne la distance ; aucune valeur par défaut n'a été fixée, faute d'usage observé.

**A7. En l'état des données publiées, l'outil n'affirme rien.** Aucune des tables examinées ne nomme d'auteur ligne à ligne : les 234 463 réponses pour Joconde sont toutes des propositions. C'est le comportement voulu. Cela signifie aussi que la fonction n'a été exercée comme prévu, avec une table relue, que sur des exemples de test.

**A8. Les candidats lexicaux sont faibles.** Le bon concept est au premier rang dans 40 cas sur 118, dans les dix premiers dans 77. Une égalité avec un libellé entier est juste 21 fois sur 29, les autres formes d'égalité 19 fois sur 75. Ils font gagner du temps à un relecteur ; ils ne le remplacent pas. La référence elle-même est petite et n'a pas été contrôlée.

**A9. L'accord du Städel n'est pas une précision.** 61,5 % des mots GND proposés figurent parmi ceux du musée, contre 7,5 % au hasard. Mais le musée a pu lier ses deux indexations par la même voie, et une proposition absente de sa notice n'est pas fausse pour autant.

**A10. Un nœud orphelin dans le RDF simple.** Un concept seulement proposé laisse un triplet `<iri> a E55_Type` sans rien qui le relie à l'œuvre. Le cœur garde toute entité dotée d'une IRI, et le changer toucherait tous les exports. Consigné dans l'ADR 0092.

**A11. Aucun iconographe n'a validé quoi que ce soit.** Ni la règle de passage, ni la lecture d'Iconclass, ni les candidats. C'est la première limite du travail.

**A12. Le chantier dépasse la feuille de route.** Elle plaçait les alignements après la V1. Le code est isolé sous `palomar.iconography`, marqué expérimental, et peut être retenu ou retiré sans toucher au reste, sauf L9 et L10, qui corrigent le cœur et devraient être repris dans tous les cas.

## 3. Ce qui ferait changer d'avis

- Une institution fournit une table relue de quelques centaines de lignes : mener L13 et L15 sur ce corpus, puis demander l'entrée dans le périmètre garanti.
- Aucune ne le fait d'ici la première version publiée : geler la couche, ne garder que le contrôle des tables et le compte des pertes.
- La fondation Iconclass ajoute une relation à ses concordances : la couverture utile change d'un coup, sans une ligne de code.
