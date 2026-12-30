---
id: ARCH-0195
title: "Lire dans l'archive les écritures déclarées d'une exigence, sans en déduire d'effet"
domain: architecture
rules: false
---

# Lire dans l'archive les écritures déclarées d'une exigence, sans en déduire d'effet

## Context

Un changement OpenSpec archivé garde les fichiers de delta qui disent quelles exigences il a ajoutées, modifiées,
retirées ou renommées. MORPHEUS publie les changements archivés sans ces écritures : la question « quel changement a
écrit cette exigence ? » reste sans réponse, alors que la source la porte.

Trois modèles existants sont proches, et aucun ne convient. Un `RequirementDelta` (ADR-0121) veut dire « proposé » et
porte un énoncé. Un lien `AFFECTS` désigne les exigences qu'un changement affecte (ADR-0192) et entre dans la trace. Une
occurrence `HISTORICAL` (ADR-0136) porte un contenu daté, que l'archive ne donne pas toujours.

Relevé du 2026-12-27, par clé exacte : 500 des 516 exigences courantes de ce dépôt sont nommées par au moins un
changement archivé, 684 sur 684 et 304 sur 304 dans deux autres dépôts OpenSpec. Trois renommages sont déclarés au total.
Une archive close sans appliquer ses deltas ne se distingue pas des autres dans la source.

### Critères de décision

1. MORPHEUS ne donne pour vrai que ce que la source prouve. Ce critère prime.
2. Un changement clos ne modifie ni la trace, ni la qualité, ni l'analyse du travail en cours.
3. Une lecture part du snapshot publié, pas du workspace.

### Alternatives

Analyse du 2026-12-27.

- **Publier les deltas archivés comme `RequirementDelta`** — ils deviendraient des propositions, avec les énoncés et les
  scénarios de toute l'archive.
- **Dériver un lien `AFFECTS`** — un changement clos fausserait la trace et le contexte des changements en cours.
- **Relire l'archive à la demande** — la réponse dépendrait du workspace et non du snapshot, contre ADR-0192.
- **Rapprocher des titres proches ou des énoncés** — une inférence, qu'écartent ADR-0121 et ADR-0183.
- **Prendre l'écriture la plus ancienne pour origine** — fausse pour une exigence née hors de l'archive lue.
- **Une couverture par snapshot** — le provider le moins bien lu dégraderait un snapshot composé.

### Clé exacte et ressemblance

La clé externe d'une exigence vient de sa capacité et de son titre (ADR-0121). Un changement archivé qui écrit la même
capacité et le même titre désigne donc la même identité : c'est une égalité de clé, la même que celle qui résout le delta
d'un changement en cours. Rapprocher deux titres différents serait une supposition.

## Decision

**Statut : acceptée (2026-12-28).** Responsable : mainteneur du dépôt.

Un snapshot publie ce que chaque changement archivé **déclare avoir écrit**, et rien de ce qu'on pourrait en déduire :
c'est tout ce que la source prouve.

1. **Écriture** : une valeur du changement archivé, sans identité propre, énoncé ni scénario. Elle porte une nature
   (ajout, modification, retrait, renommage), l'identité de l'exigence, son titre et sa source ; un renommage porte
   aussi l'identité et le titre d'avant.
2. **Sans effet** : une écriture n'est ni un `RequirementDelta`, ni un lien `AFFECTS`, ni un `TemporalState`. Trace,
   qualité, analyse et contexte d'un changement l'ignorent. Une exigence connue par une seule écriture n'est pas
   courante.
3. **Rattachement** : par la clé exacte de l'exigence, ou par un renommage que la source déclare. Jamais par
   ressemblance de titre ou d'énoncé.
4. **Couverture** : par provider, complète ou partielle ; un provider sans couverture n'a pas lu d'historique. Un
   élément non attribué ou un changement laissé de côté la rend partielle, sans refuser la publication.
5. **Origine** : le changement de l'unique ajout, s'il est la première écriture d'un historique lu en entier et ordonné
   avec certitude. Sinon `UNKNOWN`, avec sa raison.
6. **Ordre** : date d'archivage, au jour près. Deux changements du même jour ou un changement sans date ont une position
   `UNKNOWN`.
7. **Lecture** : sur le snapshot publié, bornée et paginée, avec la même réponse en CLI, MCP et HTTP.

Périmètre : domaine, ingestion, stores et lecture de l'historique d'une exigence. Hors périmètre : deltas des
changements en cours (ADR-0121), application d'un delta, non livrée (ADR-0176).

## Do's and Don'ts

### Do

- Dire « déclare avoir écrit », jamais « a appliqué ».
- Rendre `UNKNOWN` et sa raison dès qu'une étape de la preuve manque.
- Distinguer « aucune écriture trouvée » de « historique non lu ».
- Compter la lecture des écritures dans le budget de l'archive.

### Don't

- Ne pas nourrir la trace, la qualité ni l'analyse avec une écriture archivée.
- Ne pas joindre deux titres différents sans renommage déclaré.
- Ne pas présenter la plus ancienne écriture connue comme l'origine.
- Ne pas déduire une couverture d'une liste vide.
- Ne pas refuser une publication pour un delta archivé dont la structure est incomplète.

## Consequences

### Positive

- Une exigence dit quels changements l'ont écrite, depuis le snapshot seul.
- Un snapshot sans historique lu reste exact : il le dit.

### Negative

- Un titre réécrit sans renommage déclaré coupe l'historique.
- Une origine probable reste `UNKNOWN` quand l'archive est lue en partie.
- Un projet dont les sources n'ont pas changé garde un snapshot sans historique jusqu'à une publication forcée.
- Les fichiers de delta ont deux lecteurs, sur des motifs communs.

### Risks

- Un lecteur peut prendre une déclaration pour une application : le vocabulaire des trois surfaces et leurs
  descriptions le préviennent.
- L'archive grandit et consomme son budget : la couverture devient partielle et l'origine `UNKNOWN`. L'avertissement de
  mi-borne le dit avant.

### Réversibilité

Les écritures ont leurs propres tables : cesser de les lire ne touche aucune autre donnée. Retirer la lecture publique
romprait les clients qui l'appellent.

## Compliance and Enforcement

### Automated Enforcement

- `ArchivedChangesReaderArchitectureTest` (`morpheus-architecture-tests`) : seuls des lecteurs nommés reçoivent les
  changements archivés d'un snapshot.
- `ProviderAntiLockInTest` (même module) : neutralité du domaine et des consommateurs ; aucun provider sans archive ne
  déclare d'historique lu.
- `OpenSpecArchivedRequirementReaderTest` (`morpheus-provider-openspec`) : natures, identités, déclarations laissées de côté,
  couverture et budget.
- `RequirementHistoryQueryServiceTest` (`morpheus-architecture-tests`, deux stores) : renommages, borne, ordre, positions,
  pages et chaque raison d'origine inconnue.
- `RequirementHistoryIsAnsweredAlikeTest` (même module) : même réponse et mêmes refus sur la CLI, MCP et HTTP, base non
  écrite par la lecture.
- `SqliteRequirementHistoryPersistenceTest` (`morpheus-store-sqlite`) : relecture après réouverture, index et contraintes.

### Manual Enforcement

- La revue vérifie qu'aucun service de trace, de qualité ou d'analyse ne lit une écriture archivée.

## References

- Changement OpenSpec : `2026-12-30-link-a-requirement-to-the-changes-that-wrote-it`.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : aucune.
- Voir aussi : [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md) (deltas et clés),
  [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (temporalité),
  [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) (historique publié),
  [ADR-0183](ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) (traçabilité),
  [ADR-0192](ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) (lectures).
- Remplace : — · Remplacé par : —
