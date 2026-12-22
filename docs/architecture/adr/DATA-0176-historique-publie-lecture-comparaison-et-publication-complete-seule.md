---
id: DATA-0176
title: "Historique publié : lecture et comparaison, la baseline ne change que par publication complète et activation"
domain: data
rules: false
---

# Historique publié : lecture et comparaison, la baseline ne change que par publication complète et activation

- Statut : **Proposée**
- Date : 2026-12-17
- Remplace : ADR-0176, ADR-0176

## Context

ADR-0176 fixait la lecture de l'historique publié, la comparaison de snapshots et un retour arrière logique ; ADR-0176
séparait l'application, la promotion et l'activation d'un lot de `RequirementDelta`. Les trois services qui portaient
l'application, la promotion et le retour arrière (`RequirementDeltaApplicationService`,
`RequirementDeltaPromotionService`, `RequirementLogicalRollbackService`) n'étaient construits par aucun processus livré
(constat AUD-QUA-27) : aucune commande, route ou outil n'offre ces opérations, et la publication livrée est
`ProjectSnapshotImportService.publishFull` (ADR-0144), suivie de l'activation atomique de `SnapshotLifecycleService`
(ADR-0143). Les services ont été retirés avec leurs types ; la lecture et la comparaison, elles, sont livrées par
`PublishedSnapshotHistoryService`, `HistoricalRequirementQueryService` et `RequirementSnapshotComparisonService`.

Un retour arrière n'est donc pas une opération du produit : revenir à un état publié antérieur passe par une
nouvelle publication complète de ses sources. Les règles de ADR-0176 sur l'historique, la requête historique, la
comparaison et la rétention restent vraies et sont reprises ici ; celles d'ADR-0176 sur les trois opérations et les
identités d'un plan décrivaient des services qui n'existent plus.

## Decision

1. **Historique** : l'unique `ACTIVE` et ses prédécesseurs `RETIRED` par `predecessorId` ; jamais `BUILDING`,
   `VALIDATING`, `READY`, `FAILED`. Rejetés : predecessor absent, d'un autre projet ou non `RETIRED`, cycle, tête non
   `ACTIVE`.
2. **Requête historique** : sur un `KnowledgeSnapshotId` explicite `ACTIVE` ou `RETIRED`, elle ne rend que ses
   occurrences `TemporalState.CURRENT`, sans en muter aucune.
3. **Comparaison** : `ADDED`, `MODIFIED`, `REMOVED`, `UNCHANGED` par `DomainIdentity` sur le `Requirement` normalisé,
   hors `EntityVersionId`, `SpecificationVersionId`, `KnowledgeSnapshotId`, `TemporalState`, triée par
   `DomainIdentity` ; ni `MOVED` ni `RENAMED`.
4. **Baseline** : seule une publication complète construit un candidat, et seule l'activation (ADR-0143) change la
   baseline lue ; un `RETIRED` n'est jamais réactivé. Aucune application ni promotion de lot de delta, aucun retour
   arrière logique n'est livré ; `COMPLETED` n'en déclenche aucune.
5. **Rétention** : `PublishedHistoryRetentionPolicy.KEEP_ALL_PUBLISHED` ; ni TTL, ni limite, ni purge, ni compactage,
   ni suppression physique.
6. **Frontières** : aucune table propre ; `com.morpheus.application.history` ne dépend que du domaine, de
   `SpecificationKnowledgeStore` et `VersionedRequirementStore`.

## Do's and Don'ts

### Do

- Construire l'historique depuis l'unique `ACTIVE` en suivant `predecessorId` et rejeter une lignée incohérente.
- Adresser une requête historique à un snapshot explicite `ACTIVE` ou `RETIRED`, et n'en rendre que le `CURRENT`.
- Classer une comparaison par `DomainIdentity` et contenu du `Requirement`, en ordre de `DomainIdentity`.
- Revenir à un état antérieur par une nouvelle publication complète.
- Conserver tous les snapshots publiés (`KEEP_ALL_PUBLISHED`).

### Don't

- Ne pas exposer un snapshot `BUILDING`, `VALIDATING`, `READY` ou `FAILED` comme historique.
- Ne pas réactiver un snapshot `RETIRED`, ni activer depuis autre chose que `SnapshotLifecycleService`.
- Ne pas classer `MODIFIED` sur la seule différence d'identifiant d'occurrence, de version ou de snapshot.
- Ne pas réintroduire une application de delta ou un retour arrière sans la surface qui les construit.
- Ne pas purger, compacter ni supprimer physiquement un snapshot publié.

## Consequences

### Positives

- Tout état publié antérieur reste requêtable et comparable, de façon identique en mémoire et en SQLite.
- Une seule voie écrit la connaissance publiée : la publication complète, puis l'activation.

### Négatives

- La rétention intégrale fait croître la base sans borne.
- Revenir à un état antérieur exige de disposer de ses sources.

### Risques

- Une lignée corrompue (predecessor manquant, cycle) rend l'historique entier inconsultable : l'échec est explicite
  mais bloquant.

## Compliance and Enforcement

- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PublishedHistoryContractTest.java` :
  `memoryPublishesQueriesAndComparesPublishedHistory`,
  `sqliteKeepsPublishedHistoryQueryableAndComparableAfterReopen`,
  `historicalQueriesAndComparisonsRejectNonPublishedCandidates`.
- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UnreferencedPublicTypeArchitectureTest.java`
  (`everyPublicTypeOfAProductModuleHasAProductionCallerOrSaysWhy`) : un service d'écriture sans appelant est refusé.
- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LayerDependencyTest.java` : `domain` et
  `application` ne dépendent d'aucun adaptateur.

## References

- [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) — état courant et proposé.
- [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) — persistance versionnée des requirements.
- [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) — snapshots versionnés et activation atomique.
- [ADR-0144](DATA-0144-publication-complete-cli-et-http.md) — publication complète.
- [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) et
  [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) — décisions remplacées.
