---
id: ARCH-0183
title: "Dériver, persister et parcourir la traçabilité par snapshot, sans inférence et sous budget"
domain: architecture
rules: true
files: ["morpheus-application/src/main/java/**/DeterministicTraceabilityDerivationService.java"]
---

# Dériver, persister et parcourir la traçabilité par snapshot, sans inférence et sous budget

## Context

Le modèle normalisé (ADR-0121) encode déjà certaines relations entre entités, et ADR-0118 fixe la forme d'un lien. Il
reste à produire les liens, à les garder et à les parcourir sans mélanger deux générations de connaissance, sans
affirmer une relation que la source ne porte pas et sans présenter un parcours partiel comme complet.

### Critères de décision

1. Un lien affirmé remonte à un fait de la source. Ce critère prime.
2. Mêmes entrées, mêmes liens et même parcours, sur les deux stores.
3. Deux snapshots ne se mélangent jamais.
4. Une réponse incomplète le dit.

### Alternatives

- **Rapprocher les entités par titre, texte, chemin, LLM ou embedding** — produit des liens sans fait source. Étudiée à
  l'époque (ADR-0039).
- **Tirer l'identité d'un lien d'un hachage de `(source, relation, target)`** — fusionne deux observations distinctes ;
  interdit par ADR-0118. Étudiée à l'époque (ADR-0039).
- **Étendre `SpecificationKnowledgeStore` ou `VersionedRequirementStore`** — les charge d'un rôle qui n'est pas le leur.
  Étudiée à l'époque (ADR-0038).
- **Stocker un lien en JSON générique** — ses extrémités ne s'indexent pas. Écartée à l'époque (ADR-0038) ; raison
  analysée le 2026-12-22.
- **Base graphe et arêtes inverses matérialisées** — ajoute un backend et une seconde arête que l'on prendrait pour une
  seconde preuve. Étudiée à l'époque (ADR-0040).

### Dérivation : fait source et identité

`DeterministicTraceabilityDerivationService` ne connaît ni OpenSpec, ni SQLite, ni MINOS, ni aucun format de fichier.
L'evidence d'un lien est celle de l'entité qui encode le fait :

| Relation | Fait source (`fact`) |
|---|---|
| `Requirement DERIVES_FROM Specification` | `REQUIREMENT` |
| `Scenario REFINES Requirement` | `SCENARIO` |
| `Constraint CONSTRAINS Change` | `CONSTRAINT` |
| `Change DECIDED_BY DesignDecision` | `DESIGN_DECISION` |
| `Change AFFECTS Requirement` | `REQUIREMENT_DELTA` |
| `Requirement VERIFIED_BY AcceptanceCriterion` | `ACCEPTANCE_CRITERION` |
| `Change VERIFIED_BY AcceptanceCriterion` | `ACCEPTANCE_CRITERION` |
| `AcceptanceCriterion VERIFIED_BY Evidence` | `EVIDENCE` (l'evidence de vérification elle-même) |

Un scénario, imbriqué ou non dans un `RequirementDelta`, ne produit `REFINES` que s'il porte l'identité de son exigence.
L'appelant fournit l'identité de chaque lien par `TraceabilityLinkIdentityResolver.resolve(TraceabilityDerivationKey)`,
qui rend un `Optional<TraceabilityLinkId>`. La clé réunit `fact`, `source`, `relationType` et `target` ; elle décrit le
fait et n'est pas une identité. Les faits sont rangés en ordre canonique avant résolution, donc l'ordre des listes en
entrée est sans effet.

### Persistance : définition et appartenance

Une définition de lien est immuable et peut appartenir à plusieurs snapshots ; l'appartenance est stockée à part :

```text
same snapshot + same TraceabilityLinkId + same definition -> idempotent
same TraceabilityLinkId + different definition            -> collision
```

| Table (`V005__snapshot_traceability_persistence.sql`) | Contenu | Clé |
|---|---|---|
| `traceability_links` | `source_kind`, `source_identity_id`, `relation_type`, `target_kind`, `target_identity_id`, `origin`, `resolution`, `confidence`, `observed_at` | `link_id` |
| `traceability_link_evidence` | preuves du lien | `(link_id, evidence_id)` |
| `snapshot_traceability_links` | appartenance, sans copie des extrémités ni index qui répète la clé | `(snapshot_id, link_id)` |

Deux index servent les deux directions, sur le type et l'identité de l'extrémité, la relation puis `link_id`.
`SqliteTraceabilityStore` joint l'appartenance à la définition à chaque lecture. `MemoryTraceabilityStore`, l'adaptateur
de référence, tient les mêmes définitions et appartenances, et vérifie le snapshot par `SpecificationKnowledgeStore`. Un
snapshot en cours de construction (`BUILDING`, `VALIDATING`, `READY`) reçoit des liens. Toutes les valeurs d'un lien
survivent à la réouverture du fichier SQLite.

### Traversée : budgets, ordre et chemins

`TraceabilityTraversalService` lit le store par `outgoing` et `incoming`, sans table propre. Il offre `direct(...)`,
`traverse(...)` et `traverseExplained(...)`, et rend `TraceabilitySubgraph`, `ExplainedTraversal`, `TraceabilityPath` et
`TraceabilityPathStep`. Le parcours est en largeur, départ à 0 : une arête n'est explorée que depuis une profondeur
`< maxDepth`, un cycle reste visible sans boucler. Les voisins se rangent par entité suivante, relation, puis
`TraceabilityLinkId` : le plus court chemin rendu est toujours le même.

`A -R1-> B -R2-> C` donne un chemin de longueur 2, jamais un lien `A -> C`. Une étape garde le lien persisté et le sens
de lecture (`from`, `into`) : parcourir une arête à rebours ne falsifie pas sa preuve.

La raison de troncature est `NODE_BUDGET_REACHED:<n>`, `LINK_BUDGET_REACHED:<n>`, ou `DEPTH_BUDGET_REACHED:<n>` si un
lien reste non observé au-delà de la frontière. Les vues compactes portent `truncationReason` (chaîne ou `null`) et
`truncated` (ADR-0123). La [page du portefeuille](../../developer/PORTFOLIO_INTELLIGENCE.md) décrit la traversée
voisine, qui a ses propres budgets.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Un lien naît d'un fait structurel, vit dans un snapshot et se parcourt sous budget : une trace reste prouvable et dit
ses limites.

**Dérivation** (`DeterministicTraceabilityDerivationService`)

1. Seuls `DERIVES_FROM`, `REFINES`, `CONSTRAINS`, `DECIDED_BY`, `AFFECTS` et `VERIFIED_BY` sont dérivés, d'une référence
   structurelle de `NormalizedProjectContent` ; sans elle, aucun lien.
2. Chaque identité vient du `TraceabilityLinkIdentityResolver` ; absente ou donnée à deux clés, la dérivation échoue.
3. Seule une même clé exacte est dédupliquée, ses evidences agrégées.
4. Un lien dérivé porte `origin = DERIVED`, `resolution = RESOLVED`, sans confiance ; `observedAt` vient de l'appelant.
5. Le service n'écrit aucun lien.

**Persistance** (`TraceabilityStore`)

6. `putLink`, `putLinks`, `findLink`, `outgoing`, `incoming`, même contrat en mémoire et en SQLite ; toute écriture
   exige un `KnowledgeSnapshotId` connu, pas forcément `ACTIVE`.
7. `putLinks` écrit tout ou rien ; un lien identique est idempotent ; une identité reprise avec une autre définition
   lève une `KnowledgeStoreException` qui la nomme.
8. `outgoing` et `incoming` filtrent par `TraceabilityRelationType` (ensemble vide = toutes) et trient par
   `TraceabilityLinkId`.

**Traversée** (`TraceabilityTraversalService`)

9. Une requête porte un seul snapshot, une direction (`OUTGOING`, `INCOMING`, `BIDIRECTIONAL`) et `maxDepth > 0`, borné
   par les transports ; filtre comme en 8, relation hors énumération refusée.
10. `MAX_NODES` et `MAX_LINKS` bornent le parcours, qui incomplet renseigne `truncated()` et `truncationReason()` ; un
    lien vers un nœud refusé est écarté.
11. `traverseExplained` rend le plus court chemin de chaque nœud atteint ; aucun autre n'est dit « sans chemin ».

Périmètre : `application.traceability`, stores. Hors périmètre : références externes (ADR-0142), invalidation
incrémentale.

## Do's and Don'ts

### Do

- Garder comme evidence celle de l'entité qui encode le fait.
- Garder deux faits distincts comme deux liens, même à extrémités et relation identiques.
- Exposer la raison de troncature sur toute surface qui rend un parcours.

### Don't

- N'appeler ni `TraceabilityLinkId.generate()` ni `Instant.now()` dans la dérivation, et ne pas hacher une clé pour en
  faire une identité.
- Ne pas rapprocher deux entités par titre, énoncé, nom, chemin, proximité textuelle, LLM ou embedding.
- Ne pas inventer de lien `Task -> Requirement`, `LINKS_TO_CODE` ou `LINKS_TO_TEST`, ni marquer un lien dérivé
  `HEURISTIC`.
- Ne pas matérialiser d'arête inverse ni de lien transitif.
- Ne pas stocker un lien en JSON générique, ni recopier ses extrémités dans l'appartenance.
- Ne pas ajouter de parcours à plusieurs niveaux au port de stockage, ni de base graphe.
- Ne pas laisser un type SQLite atteindre le domaine ou l'application.
- Ne pas fusionner les liens de deux snapshots, ni résoudre, dériver ou modifier un lien pendant un parcours.

## Consequences

### Positive

- Un lien dérivé est reproductible et rattaché à son fait source.
- Un lien identique est partagé entre snapshots sans copie de sa définition.
- La traçabilité est navigable sur les deux stores sans backend graphe.

### Negative

- Une relation que la source n'encode pas ne produit aucun lien, et l'appelant fournit une identité pour chaque relation
  dérivée.
- Chaque requête directe joint appartenance et définition ; une traversée large lit le store nœud par nœud, coût que les
  budgets bornent sans le supprimer.
- La fixture large de M19 se tronque sur `NODE_BUDGET_REACHED`, ce que son gate asserte.

### Risks

- Un appelant qui ignore `truncationReason` lit un sous-graphe partiel comme complet.
- Une sémantique de graphe glissée dans un adaptateur ferait diverger les deux stores : le port s'en tient aux requêtes
  directes, et la parité est testée.

### Réversibilité

Budgets et ordre de parcours se changent dans le code, au prix de réponses différentes. Changer le schéma ou la règle
d'identité demande une migration des liens de tous les snapshots conservés.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.rules.ts` :
  `derivation-is-deterministic` (ni `.generate()`, ni `Instant.now(`, ni `currentTimeMillis(`).
- `DeterministicTraceabilityDerivationServiceTest` (`morpheus-application`) : relations et evidence, aucun lien inventé,
  identité manquante ou réutilisée refusée, ordre d'entrée sans effet, agrégation d'une même clé.
- `TraceabilityPersistenceContractTest` (`morpheus-architecture-tests`) : snapshot inconnu, collision, lot en tout ou
  rien, réouverture, sur les deux stores.
- `SqliteSchemaMigrationTest` et `SqliteTraceabilityStorePersistenceTest` (`morpheus-store-sqlite`) : tables, index,
  absence de l'index redondant.
- `TraceabilityTraversalContractTest` (`morpheus-architecture-tests`) : direction conservée, cycles, profondeur, filtre,
  isolation des snapshots, plus court chemin, parité.
- `TraceabilityTruncationContractTest` et `TraceabilityRelationFilterParityTest` (même module) : troncature et filtre
  par relation.
- `M19TraceabilityPerformanceGate` (même module, lane nocturne) : troncature sur le budget de nœuds.
- `LayerDependencyTest` (même module) : l'application ne dépend d'aucun provider ni store.

### Manual Enforcement

- La revue vérifie, dans tout nouveau consommateur, l'absence de base graphe et de lien synthétique, et que la
  troncature est transmise.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M4](../../project/validation/VALIDATION_M4.md).
- Voir aussi : [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md) (critères et evidence),
  [ADR-0118](ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) (taxonomie),
  [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md) (modèle normalisé),
  [ADR-0123](ARCH-0123-vues-compactes-et-json-canonique.md) (vues),
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (dire le non-observé),
  [ADR-0142](DATA-0142-references-externes.md) (références externes),
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (snapshots), [analyse de
  changement](../../developer/CHANGE_ANALYSIS.md).
- Remplace : [ADR-0038](../../project/history/adr/DATA-0038-snapshot-scoped-traceability-persistence.md), [ADR-0039](../../project/history/adr/BE-0039-deterministic-traceability-derivation.md), [ADR-0040](../../project/history/adr/BE-0040-bounded-deterministic-traceability-traversal.md) · Remplacé par : —
