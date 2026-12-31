# Gouvernance et preuves

Les documents de ce groupe servent à piloter et auditer le projet. Ils ne sont pas le parcours principal pour utiliser ou développer MORPHEUS au quotidien.

## Pilotage

- [`ROADMAP.md`](ROADMAP.md) — état courant, jalons livrés et priorité active ;
- [`DOCUMENTATION_STATUS.md`](DOCUMENTATION_STATUS.md) — autorité des documents actifs, ADR et preuves historiques ;
- [`../roadmap/README.md`](../roadmap/README.md) — index des plans d’exécution ;
- [`PLAN.md`](PLAN.md) — plan de cadrage C0/M0 historique ;
- [`../audits/README.md`](../audits/README.md) — audits datés du projet (cohérence C0, audit de `develop`).

La roadmap opérationnelle d’un jalon reste la source de vérité pendant son exécution. Pour l’état d’intégration courant des jalons déjà livrés, `ROADMAP.md` prévaut sur une instruction de merge conservée dans une preuve historique.

Baseline livrée : **C0 à M28, R1 à R3 et D0 à D2 validés et intégrés**. Aucun milestone n'est actuellement en cours : la baseline **1.2.6**, qui suit la release 1.2.5 publiée et qualifiée, est une passe corrective et de durcissement — voir `ROADMAP.md` pour le détail à jour.

## Architecture Decision Records

- [`../../architecture/adr/README.md`](../../architecture/adr/README.md) — index des ADR en vigueur ;
- [`../history/adr/README.md`](../history/adr/README.md) — ADR retirés et leur sort.

Une ADR dépendante d’une hypothèse technique ne doit être acceptée qu’après preuve reproductible. Une ADR acceptée reste normative pour la décision qu’elle porte jusqu’à son remplacement explicite par un ADR qui la consolide.

## Validations

Les preuves des jalons, des consolidations et des releases sont listées dans [`../validation/README.md`](../validation/README.md).

Elles enregistrent notamment :

- le SHA réellement testé ;
- les commandes exécutées ;
- le nombre exact de tests ;
- les preuves de packaging ;
- les décisions de sortie du jalon.

Ces fichiers sont des **preuves historiques**. Ils ne sont pas réécrits après merge pour modifier artificiellement le SHA ou le gate exécuté ; une information post-merge est ajoutée explicitement lorsque nécessaire, tandis que les roadmaps et index actifs enregistrent l’état d’intégration courant.

## Documentation active

Pour le contenu maintenu comme documentation courante :

- [utilisateur](../../user/README.md) ;
- [développeur](../../developer/README.md) ;
- [références machine](../../developer/reference/README.md) ;
- [roadmap courante](ROADMAP.md) ;
- [politique documentaire](DOCUMENTATION_STATUS.md).

Le dossier [`../product/`](../product/) conserve la baseline produit et les documents de cadrage C0 ; leur statut exact est expliqué par `DOCUMENTATION_STATUS.md`.
