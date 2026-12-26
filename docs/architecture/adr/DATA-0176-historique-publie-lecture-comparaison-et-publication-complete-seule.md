---
id: DATA-0176
title: "Historique publié : lecture et comparaison, la baseline ne change que par publication complète et activation"
domain: data
rules: false
---

# Historique publié : lecture et comparaison, la baseline ne change que par publication complète et activation

## Context

Un état publié antérieur doit rester consultable et comparable à un autre, sans contourner le cycle de vie des
snapshots (ADR-0143). La lignée se lit dans les données existantes : un `ACTIVE` en tête, puis ses prédécesseurs
`RETIRED`. Une occurrence `CURRENT` d'un snapshot `RETIRED` reste `CURRENT` pour ce snapshot : la dimension historique
est portée par le snapshot demandé, pas par une modification des occurrences. `PublishedSnapshotHistoryService`,
`HistoricalRequirementQueryService` et `RequirementSnapshotComparisonService` rendent ce service.

Une autre voie d'écriture a été étudiée (ADR-0035, ADR-0036) : appliquer puis promouvoir un lot de `RequirementDelta`,
et revenir en arrière par des deltas calculés. Elle est écartée : aucune commande, route ou outil ne l'offre, et des
services d'écriture sans appelant sont du code mort (constat AUD-QUA-27). Revenir à un état antérieur passe par une
nouvelle publication complète de ses sources (`ProjectSnapshotImportService.publishFull`, ADR-0193).

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

L'historique publié se lit et se compare, mais seule une publication complète suivie d'une activation change la
baseline : une seule voie d'écriture reste à garantir.

1. **Historique** : l'unique `ACTIVE` et ses prédécesseurs `RETIRED` par `predecessorId` ; jamais `BUILDING`,
   `VALIDATING`, `READY`, `FAILED`. Rejetés : predecessor absent, d'un autre projet ou non `RETIRED`, cycle, tête non
   `ACTIVE`.
2. **Requête historique** : sur un `KnowledgeSnapshotId` explicite `ACTIVE` ou `RETIRED`, elle ne rend que ses
   occurrences `TemporalState.CURRENT`, sans en muter aucune.
3. **Comparaison** : `ADDED`, `MODIFIED`, `REMOVED`, `UNCHANGED` par `DomainIdentity` sur le `Requirement` normalisé,
   hors `EntityVersionId`, `SpecificationVersionId`, `KnowledgeSnapshotId`, `TemporalState`, triée par `DomainIdentity`
   ; ni `MOVED` ni `RENAMED`.
4. **Baseline** : seule une publication complète construit un candidat, et seule l'activation (ADR-0143) change la
   baseline lue ; un `RETIRED` n'est jamais réactivé. Aucune application ni promotion de lot de delta, aucun retour
   arrière logique n'est livré ; `COMPLETED` n'en déclenche aucune.
5. **Rétention** : `PublishedHistoryRetentionPolicy.KEEP_ALL_PUBLISHED` ; ni TTL, ni limite, ni purge, ni compactage, ni
   suppression physique.
6. **Frontières** : aucune table propre ; `com.morpheus.application.history` ne dépend que du domaine, de
   `SpecificationKnowledgeStore` et `VersionedRequirementStore`.

Périmètre : lecture de l'historique dans l'application. Hors périmètre : ordre d'une publication (ADR-0193).

## Do's and Don'ts

### Do

- Suivre `predecessorId` depuis l'unique `ACTIVE` et rejeter une lignée incohérente.
- Compter la provenance et la preuve d'un `Requirement` dans la comparaison.
- Revenir à un état antérieur par une nouvelle publication complète.

### Don't

- Ne pas activer un snapshot hors de `SnapshotLifecycleService`.
- Ne pas classer `MODIFIED` sur la seule différence d'identifiant d'occurrence, de version ou de snapshot.
- Ne pas réintroduire une application de delta ou un retour arrière sans la surface qui les construit.

## Consequences

### Positive

- Tout état publié antérieur reste requêtable et comparable, à l'identique en mémoire et en SQLite.
- Une seule voie écrit la connaissance publiée.

### Negative

- La rétention intégrale fait croître la base sans borne.
- Revenir à un état antérieur exige de disposer de ses sources.

### Risks

- Une lignée corrompue rend tout l'historique inconsultable : l'échec est explicite mais bloquant.
- Une politique de purge, ou un retour arrière livré, demande un ADR de remplacement : l'historique supprimé ne se
  reconstruit pas.

## Compliance and Enforcement

### Automated Enforcement

- `PublishedHistoryContractTest` (`morpheus-architecture-tests`) : lecture et comparaison sur les deux stores,
  réouverture, candidats non publiés refusés.
- `UnreferencedPublicTypeArchitectureTest` (`morpheus-architecture-tests`) : un service public sans appelant de
  production est refusé, sauf raison écrite.
- `LayerDependencyTest` (`morpheus-architecture-tests`) : `application` ne dépend d'aucun adaptateur.

### Manual Enforcement

- La revue vérifie qu'aucune purge de snapshot publié n'est introduite et que le paquet `history` garde ses deux ports.

## References

- Changement OpenSpec : `give-every-public-type-of-the-product-a-production-caller`.
- Vues arc42 : [section 8.4, données et snapshots](../arc42/08-concepts-transverses.md).
- Étude ou PR : [VALIDATION_M3](../../project/validation/VALIDATION_M3.md).
- Remplace : [ADR-0035](../../project/history/adr/BE-0035-explicit-requirement-delta-application-and-promotion.md),
  [ADR-0036](../../project/history/adr/DATA-0036-published-history-comparison-and-logical-rollback.md) · Remplacé par : —
- Voir aussi : [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (états temporels),
  [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) (occurrences persistées).
