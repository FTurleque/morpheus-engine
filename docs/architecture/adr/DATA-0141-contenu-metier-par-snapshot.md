---
id: DATA-0141
title: "Contenu métier persisté par snapshot en tables typées"
domain: data
rules: false
---

# Contenu métier persisté par snapshot en tables typées

## Context

Le contenu métier publié doit être durable et requêtable, et chaque occurrence persistée doit dire quelle identité
logique elle décrit, dans quelle `SpecificationVersion`, quel `KnowledgeSnapshot` et quel `TemporalState` (ADR-0136,
ADR-0143). Ces dimensions ne se confondent pas :

```text
DomainIdentity       != EntityVersionId
SpecificationVersion != KnowledgeSnapshot
TemporalState        != KnowledgeSnapshotState
```

Deux familles de contenu ont des besoins différents. `Requirement` a des états `CURRENT` et `PROPOSED` : il exige une
persistance par occurrence. Les autres (`Specification`, `Scenario`, `ChangeProposal`, `Constraint`, `DesignDecision`,
`ImplementationTask`, `AcceptanceCriterion`, `Evidence`) ont une identité et une provenance, mais aucune temporalité
propre : leur en donner une serait l'inventer.

### Persistance de `Requirement`

`RequirementVersionRecord` associe un `KnowledgeSnapshotId` à une `EntityVersion<Requirement>`. La migration
`V004__versioned_requirement_persistence.sql` crée `specification_versions`, indépendante des snapshots,
`snapshot_specification_versions` pour le binding (`SnapshotSpecificationVersionBinding`), et `requirement_versions`,
qui reconstruit exactement l'occurrence, provenance comprise. Un lecteur obtient le snapshot actif par
`SpecificationKnowledgeStore.activeSnapshot`, puis l'occurrence par `VersionedRequirementStore.currentRequirement` ; un
`PROPOSED` du snapshot actif n'y apparaît jamais.

### Persistance des autres familles

La migration `V007__snapshot_business_content_projection.sql`, complétée pour chaque famille ajoutée, porte une table
par famille et des tables enfants pour les listes. `Scenario.requirementId` reste une référence typée vers
`Requirement`, persisté à part. La reconstruction garde exactement la provenance (`providerId`, `providerVersion`,
`SourceLocator`, `externalId`, `sourceRevision`, `evidenceId`) et, pour une `Evidence`, son `SourceLocator`, sa
`SourceRange` et son `excerptHash`. Les deux stores exposent `putSnapshotContent` et `findSnapshotContent`.

### Critères de décision

1. Une occurrence lue est exacte et rattachée sans ambiguïté à son snapshot. Ce critère prime.
2. Aucune temporalité ni identité n'est inventée.
3. `store-memory` et `store-sqlite` ont le même comportement observable.

### Alternatives

- **Un payload JSON métier générique** — perd les contraintes et les requêtes typées. Écartée pour tout le
  schéma (ADR-0184).
- **Versionner toutes les familles comme `Requirement`** — donne un `TemporalState` et un `EntityVersionId` artificiels
  à des entités qui n'en ont pas. Écartée à l'époque (ADR-0044).

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

`Requirement` est persisté par occurrence versionnée, les autres familles en une projection immuable par snapshot,
dans des tables typées : chaque lecture est exacte sans temporalité inventée.

1. **Version et snapshot** : une `SpecificationVersion` peut avoir plusieurs `KnowledgeSnapshot`, par une relation
   stockée à part ; un snapshot n'est jamais une identité métier.
2. **`Requirement`** : dans `VersionedRequirementStore`. L'identité de l'occurrence est celle de l'exigence
   (`RequirementVersionRecord`), sa version celle liée au snapshot.
3. **Unicité** : au plus une occurrence `CURRENT` par identité et snapshot ; plusieurs `PROPOSED` permis. Un lecteur
   résout le snapshot actif, puis l'occurrence par `currentRequirement`.
4. **Idempotence** : `putSpecificationVersion`, `bindSnapshotVersion`, `putRequirementVersion` et `putSnapshotContent`
   sont idempotents à définition égale, sinon lèvent `KnowledgeStoreException` ; un binding incompatible est rejeté.
5. **Projection** : `SnapshotBusinessContentStore` persiste les autres familles en un `SnapshotBusinessContent` complet
   et immuable, au plus un par `KnowledgeSnapshotId`, sans `Requirement` ni `DomainIdentity`, `EntityVersion` ou
   `TemporalState` inventés.
6. **Ownership** : avant écriture, le snapshot existe et est lié à la version du contenu ; `Specification` et
   `ChangeProposal` sont de son projet.
7. **Intégrité** : collections ordonnées, identités uniques par famille ; un changement nommé et l'`EvidenceId` d'une
   `Provenance` sont dans la projection. SQLite reconstruit tout à l'identique après réouverture.
8. **Tables typées** : une par famille, listes ordonnées par `ordinal` ; ni payload JSON métier, ni ORM, ni FTS.
   `store-memory` et `store-sqlite` appliquent les mêmes règles.

Périmètre : ports de l'application et deux stores. Hors périmètre : migrations (ADR-0184), activation (ADR-0143).

## Do's and Don'ts

### Do

- Résoudre la vue `CURRENT` par le snapshot actif, puis par l'identité.
- Ordonner les collections par identité et persister l'ordre des listes par un `ordinal`.
- Vérifier le snapshot et sa `SpecificationVersion` avant toute écriture.
- Donner ses tables typées à toute famille ajoutée.

### Don't

- Ne pas choisir une occurrence parmi toutes celles du projet.
- Ne pas remplacer en silence une définition ou une projection par une autre.
- Ne pas accepter une contrainte, une décision, une tâche ou un critère dont le changement nommé est absent.
- Ne pas fabriquer de lien de remplacement pour `Scenario.requirementId`.
- Ne pas exposer SQLite au domaine.

## Consequences

### Positive

- Chaque occurrence dit à quelle identité, version et snapshot elle appartient.
- Plusieurs snapshots techniques représentent une même version sans dupliquer l'identité métier.
- Toutes les familles sont requêtables par snapshot publié, avec leur provenance.

### Negative

- Une famille ajoutée exige ses propres tables.
- Une projection est réécrite en entier pour chaque snapshot.

### Risks

- Une divergence de règles entre les deux stores fausserait les tests qui reposent sur la mémoire : la suite commune la
  détecte.

### Réversibilité

Les données sont reconstructibles depuis les sources, mais pas l'historique publié. Changer de modèle demande une
migration forward-only (ADR-0184) et la réécriture des deux stores.

## Compliance and Enforcement

### Automated Enforcement

- `VersionedRequirementPersistenceTest` (`morpheus-architecture-tests`) : aller-retour, `PROPOSED` concurrents,
  rattachements invalides et vue `CURRENT`, sur les deux stores.
- `SnapshotBusinessContentPersistenceTest` (`morpheus-architecture-tests`) : projection, ownership, intégrité,
  idempotence et réouverture, sur les deux stores.
- `SqliteSnapshotBusinessContentProjectionTest` (`morpheus-store-sqlite`) : projection SQLite.
- Constructeurs de `RequirementVersionRecord` et de `SnapshotBusinessContent` : identité, ordre, preuve et changement
  inconnus refusés.
- Index `uq_requirement_versions_current_snapshot_identity` : unicité `CURRENT` en SQLite.

### Manual Enforcement

- La revue vérifie l'absence de payload JSON métier dans les migrations.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 8.4, données et snapshots](../arc42/08-concepts-transverses.md),
  [section 5.5, stores](../arc42/05-vue-blocs.md).
- Étude ou PR : [VALIDATION_M3](../../project/validation/VALIDATION_M3.md),
  [VALIDATION_M5](../../project/validation/VALIDATION_M5.md).
- Remplace : [ADR-0034](../../project/history/adr/0034-versioned-requirement-persistence.md),
  [ADR-0044](../../project/history/adr/0044-snapshot-business-content-projection.md) · Remplacé par : —
- Voir aussi : [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (occurrences versionnées),
  [ADR-0192](ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) (lectures),
  [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md) (critères d'acceptation).
