---
id: ARCH-0136
title: "L'état temporel est une donnée normalisée, portée par des occurrences versionnées"
domain: architecture
rules: false
---

# L'état temporel est une donnée normalisée, portée par des occurrences versionnées

## Context

Confondre ce que le système doit faire aujourd'hui avec ce qu'un changement propose pour demain conduit un agent à coder
contre une version non approuvée, à tenir pour existante une fonctionnalité seulement proposée, ou à mélanger des
changements concurrents. OpenSpec sépare specs courantes et deltas, mais MORPHEUS doit tenir cette distinction pour tout
provider, alors que le contenu normalisé (ADR-0121) n'en dit rien.

Le cas de référence est une exigence portée à trois valeurs à la fois, sans fusion ni choix arbitraire :

```text
same DomainIdentity : auth-session/session-expiration
├── CURRENT              30 minutes   <- la vue courante
├── PROPOSED (change A)  60 minutes
└── PROPOSED (change B)  15 minutes
```

### Critères de décision

1. Un contenu proposé n'apparaît jamais dans la vue courante. Ce critère prime.
2. L'identité d'une exigence survit à l'évolution de son contenu.
3. La temporalité ne dépend pas des conventions d'un provider.

### Alternatives

Toutes ont été étudiées à l'époque (ADR-0136).

- **Fusionner les changements dans une vue unique** — détruit la distinction à préserver.
- **Publier le chemin du provider comme état** — un provider peut lire ses chemins, mais le domaine garde la sémantique
  normalisée.
- **Ajouter `TemporalState` aux records normalisés** — couple structure et temporalité, impose aux providers une
  information qu'ils n'ont pas toujours et répète les mêmes champs sur chaque entité.

### Dimensions séparées

| Dimension | Type | Valeurs |
|---|---|---|
| Position par rapport à l'état courant | `com.morpheus.domain.temporal.TemporalState` | `CURRENT`, `PROPOSED`, `HISTORICAL` |
| Cycle de vie d'un changement | `com.morpheus.domain.change.lifecycle.ChangeLifecycleState` | celles d'ADR-0119 |
| Résolution de l'information | `com.morpheus.domain.traceability.TraceabilityResolutionState` | celles d'ADR-0118 |

### Version métier et snapshot

Une réingestion peut créer un nouvel `EntityVersionId` en gardant la même version métier. La publication complète, elle,
choisit de créer une version par tentative ; c'est une politique applicative, pas une égalité entre `KnowledgeSnapshot`
et `SpecificationVersion`.

```text
reingestion A -> EntityVersionId A -> SpecificationVersionId V1
reingestion B -> EntityVersionId B -> SpecificationVersionId V1

full publish attempt -> new SpecificationVersionId + unique project-local sequence
FAILED candidate     -> keeps its version and its sequence
successful retry     -> takes the next sequence
```

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

La temporalité est portée par une occurrence qui enveloppe le contenu : une proposition ne peut ainsi pas polluer l'état
courant.

1. **Séparation** : courant, proposé, historique sont normalisés à part, jamais déduits d'un chemin, d'un dossier
   `archive`, d'une checkbox ou d'un lifecycle.
2. **Orthogonalité** : `TemporalState` (`CURRENT`, `PROPOSED`, `HISTORICAL` seuls) reste distinct de
   `ChangeLifecycleState`, `KnowledgeSnapshotState`, `TraceabilityResolutionState` et de la vérification. Le statut
   externe du provider reste en provenance ; sans équivalence sûre : `UNKNOWN` ou diagnostic.
3. **Occurrence** : `EntityVersion<T>` enveloppe le contenu sans le modifier, avec `EntityVersionId`
   (`!= DomainIdentity`), `SpecificationVersionId` et `TemporalState`. Une identité admet plusieurs occurrences.
4. **Version métier** : `SpecificationVersion` (`ProjectSpecificationId`, `sequence` optionnelle > 0, `providerVersion`,
   `sourceRevision`, `createdAt`, `predecessor` optionnel, jamais elle-même) n'est pas un `KnowledgeSnapshot` ; la créer
   ou la réutiliser relève d'une politique explicite. `ProjectSnapshotImportService.publishFull()` (ADR-0194) en crée
   une par tentative, à séquence locale unique gardée même `FAILED`, de prédécesseur la version `ACTIVE`.
5. **Vue courante** : `VersionedRequirementStore.listCurrentRequirementVersions` et `currentRequirement` filtrent sur
   `CURRENT` seul ; deux `CURRENT` d'une identité sont rejetés. `get_current_specification` n'incorpore aucun delta
   actif ; une vue qui applique un changement se déclare simulation.
6. **Concurrence** : des changements actifs ne sont ni supposés compatibles ni fusionnés ; chacun garde identité, base,
   spécifications affectées, dépendances, conflits. Archives et éléments supersédés restent interrogeables.

Périmètre : domaine, stores, publication. Hors périmètre : application des deltas, non livrée (ADR-0176).

## Do's and Don'ts

### Do

- Conserver séparément les propositions concurrentes d'une même identité.
- Nommer explicitement le prédécesseur d'une `SpecificationVersion`.
- Marquer comme simulation toute vue qui applique un changement à l'état courant.

### Don't

- Ne pas ajouter `TemporalState` à un record normalisé.
- Ne pas inclure `PROPOSED`, `HISTORICAL` ou un delta actif dans une vue courante.
- Ne pas promouvoir une occurrence en `CURRENT` sur une autre propriété que son état temporel.
- Ne pas réunir position temporelle, cycle de vie et résolution dans une seule enum.
- Ne pas inventer d'équivalence entre un statut de provider et un état MORPHEUS.

## Consequences

### Positive

- Un agent sait si un contenu est en vigueur ou seulement proposé.
- Les versions se comparent et les conflits se détectent, à identité stable.

### Negative

- Une indirection sépare l'identité logique de son contenu.
- Une exigence peut être portée à la fois par l'état courant et par des deltas.
- Chaque orchestration choisit sa politique de création de version.

### Risks

- Un changement peut être archivé alors que l'état courant n'a pas reçu ses deltas : la lecture des archives rapporte
  ce qui est lu ou rejeté, mais ne compare pas un changement archivé aux exigences courantes.
- Prendre la politique de la publication complète pour une propriété du modèle ferait confondre snapshot et version
  métier.

### Réversibilité

Les occurrences et leur état sont persistés. Revenir à un contenu sans occurrence demande une migration du schéma et
perd les propositions concurrentes et l'historique.

## Compliance and Enforcement

### Automated Enforcement

- `TemporalVersioningTest` (`morpheus-domain`) : trois états seulement, `EntityVersionId` distinct de la
  `DomainIdentity`, plusieurs occurrences par identité, séquence positive, prédécesseur différent de la version.
- `VersionedRequirementPersistenceTest` (`morpheus-architecture-tests`) : la requête courante ne lit que le snapshot
  actif et l'état `CURRENT`, en mémoire et en SQLite, réouverture comprise.

### Manual Enforcement

- La revue vérifie la séparation des dimensions, l'absence de fusion silencieuse de changements concurrents et la
  conservation du statut du provider dans la provenance.

### Écarts constatés

- 2026-12-22 : aucune surface ni aucune classe de production ne sert de vue qui applique un changement à l'état courant,
  telle que `preview_specification_after(changeId)` ; la règle vaut pour la première vue de ce type.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 2, contraintes](../arc42/02-contraintes.md) (CB-2), [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M0](../../project/validation/VALIDATION_M0.md), [VALIDATION_M3](../../project/validation/VALIDATION_M3.md).
- Voir aussi : [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) (cycle de vie),
  [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md) (modèle normalisé),
  [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) (persistance),
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (snapshots),
  [ADR-0194](DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) (publication),
  [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) (identité),
  [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) (historique publié ; aucune
  application de delta).
- Remplace : [ADR-0006](../../project/history/adr/0006-current-vs-proposed-state.md), [ADR-0031](../../project/history/adr/0031-explicit-temporal-projection-and-entity-version.md) · Remplacé par : —
