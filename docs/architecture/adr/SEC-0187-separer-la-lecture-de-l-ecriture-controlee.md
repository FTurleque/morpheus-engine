---
id: SEC-0187
title: "Séparer la lecture de l'écriture, et n'écrire que par une mutation contrôlée et auditée"
domain: security
rules: false
---

# Séparer la lecture de l'écriture, et n'écrire que par une mutation contrôlée et auditée

## Context

MORPHEUS sert d'abord à comprendre des spécifications existantes. Certains providers savent aussi les modifier, et
MORPHEUS lui-même évalue des transitions de cycle de vie qu'un client veut ensuite appliquer. Lire et écrire n'ont pas
les mêmes risques : une écriture engage l'intégrité, la concurrence, les invariants du format, les permissions et la
sécurité d'un agent autonome. Une lecture peut être accordée largement ; une mutation demande une intention.

Les snapshots publiés sont immuables (ADR-0143) : un état de cycle de vie qui change vit ailleurs.

### Critères de décision

1. Aucune source ni aucun état ne change par effet de bord d'une lecture ou d'une évaluation. Ce critère prime.
2. Une source en lecture seule suffit à tous les cas d'usage de compréhension.
3. Une écriture concurrente ou rejouée donne un résultat explicite.

### Alternatives

Étudiées à l'époque (ADR-0008) :

- **Provider CRUD universel obligatoire** — exclut les sources en lecture seule et mélange comprendre et modifier.
- **MORPHEUS en lecture seule pour toujours** — trop restrictif pour des workflows orchestrés.

Étudiées à l'époque (ADR-0083) :

- **Muter depuis `transition-check`** — confond décision et effet.
- **Stocker le lifecycle mutable dans le snapshot** — casse l'immuabilité des snapshots publiés.
- **Last-write-wins** — écrasement concurrent implicite.
- **Déduire la capacité d'écriture de la lecture** — accorde un droit que le provider n'a pas déclaré.
- **Réessayer sans idempotency** — double mutation et double audit.

### Capacités

Toutes sont des valeurs de `com.morpheus.domain.provider.ProviderCapability` ; leur déclaration relève d'ADR-0191.

- Socle de lecture : `DISCOVER_PROJECT`, `READ_CURRENT_SPECIFICATIONS`, `READ_CHANGES`, `READ_REQUIREMENTS`,
  `READ_CONSTRAINTS`, `READ_SCENARIOS`, `READ_DESIGN_DECISIONS`, `READ_ACCEPTANCE_CRITERIA`,
  `READ_IMPLEMENTATION_TASKS`, `READ_HISTORY`, `READ_ARCHIVES`.
- Mutation : `WRITE_CHANGE`, `WRITE_TASK_STATE`, `ARCHIVE_CHANGE`.

`READ_CHANGES` n'implique jamais `WRITE_CHANGE`, `READ_IMPLEMENTATION_TASKS` jamais `WRITE_TASK_STATE`,
`READ_ARCHIVES` jamais `ARCHIVE_CHANGE`. OpenSpec reste en lecture seule tant que son adaptateur ne déclare pas
`WRITE_CHANGE` ; le provider synthétique est la preuve positive contrôlée. La forme d'une API d'écriture générale
n'est pas fixée ici.

### Forme d'une mutation de cycle de vie

- `ChangeLifecycleOperationalState` : projet, changement, `ChangeLifecycle`, révision, `updatedAt`, `lastMutationId`.
  La révision 0 est l'état initial virtuel, sans métadonnée de mutation ; elle vaut au moins 1 une fois persistée.
- `ChangeLifecycleMutationCommand` : `mutationId`, `idempotencyKey`, `projectId`, `changeId`, `expectedRevision`,
  `targetState`, `targetAbandonmentReason` optionnelle, confirmation, `actor`, `requestedAt`.
- `ChangeLifecycleMutationAuditRecord` : `mutationId`, `idempotencyKey`, projet, changement, `fromState`,
  `targetState`, `fromRevision`, `toRevision`, `actor`, `providerId`, `reason`, `appliedAt`.

### Écritures d'un autre ordre

Un outil ou une route `WRITE` ne mute pas forcément une source ou un cycle de vie. `sync_project` publie un snapshot
dans la base de MORPHEUS, sans confirmation ni révision attendue (ADR-0194). Les portefeuilles, les vues enregistrées
et les packs de règles sont une configuration de MORPHEUS : ce qu'une de leurs écritures exige en propre est noté sur sa
ligne de `contracts/public-surfaces.tsv`.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Écrire est une capacité à part : rien ne change par effet de bord.

1. **Lecture** : elle ne modifie jamais la source et n'implique aucune capacité ni autorisation d'écrire. Aucun
   service de lecture ne dépend d'une écriture ; un provider read-only est valide.
2. **Écrire dans ce périmètre** exige une intention explicite, des permissions et une capacité provider déclarée.
   Garde-fous : précondition de version, détection de conflit, validation préalable, atomicité si possible, preview
   observable, rollback si disponible, journal sans secret, resynchronisation, succès confirmé
   par l'état observé.
3. **Activation** : toute écriture activée a son ADR ; dans une source de provider, seul le cycle de vie se mute.
4. **Évaluer n'est pas appliquer** : `ALLOWED != applied` ; une `ChangeLifecycleMutationCommand`, dont MORPHEUS
   n'invente aucune valeur, est nécessaire.
5. **État** : `ChangeLifecycleOperationalState`, hors du snapshot, porte une révision monotone de compare-and-set.
6. **Concurrence** : `expectedRevision` périmée = `CONFLICT` ; aucun last-write-wins.
7. **Idempotency** : même `idempotencyKey` et même empreinte = `ALREADY_APPLIED` et résultat original, sans audit ni
   révision ; autre commande = `CONFLICT`.
8. **Refus** : `WRITE_CHANGE` non observée pour le provider du projet = `NOT_AUTHORIZED` ; confirmation exigée par
   `ChangeLifecycleMutationPolicy` et absente = `REQUIRES_CONFIRMATION`, sans écriture ni audit ; évaluation
   `BLOCKED`, `UNKNOWN` ou `REQUIRES_INPUT` = `REJECTED`.
9. **Audit** append-only : un enregistrement par mutation appliquée, durable. `ABANDONED`, et lui seul, exige une
   `ChangeAbandonmentReason`, dans la tentative et l'audit.
10. **Surfaces** : une évaluation reste read-only ; une écriture est déclarée `WRITE` dans
    `contracts/public-surfaces.tsv`.

Périmètre : providers, mutations du cycle de vie. Hors : transitions (ADR-0119), publier (ADR-0194).

## Do's and Don'ts

### Do

- Déclarer séparément les capacités de lecture et de mutation d'un provider.
- Réévaluer la transition, contraintes comprises, juste avant d'écrire.
- Isoler une écriture expérimentale.

### Don't

- Ne pas admettre de `ChangeAbandonmentReason` pour une cible autre qu'`ABANDONED`.
- Ne pas modifier une source pendant une lecture ou une ingestion.
- Ne pas muter depuis une évaluation ou un `transition-check`.
- Ne pas convertir `UNKNOWN` ou `REQUIRES_INPUT` en mutation éligible.
- Ne pas réutiliser une `idempotencyKey` pour une commande différente.
- Ne pas ajouter d'écriture à une surface déclarée `READ`.

## Consequences

### Positive

- Un provider en lecture seule sert tous les cas de compréhension, et l'ingestion n'a pas d'effet de bord.
- Écritures concurrentes et rejeux sont sûrs ; chaque mutation laisse une trace unique et durable.

### Negative

- Le client construit une commande plus lourde (révision, clé, confirmation).
- Un état opérationnel et un audit sont à persister, avec parité mémoire/SQLite.
- Une écriture dans une source impose une resynchronisation.

### Risks

- Un provider qui déclarerait `WRITE_CHANGE` à tort ouvrirait l'écriture : la capacité est observée, pas supposée.
- Un provider partiellement transactionnel peut laisser un état intermédiaire : précondition de version, preview,
  diagnostics et récupération propre au provider réduisent ce risque.
- Une source et son snapshot divergent après une écriture : relire la source, ou confirmer par le provider, avant de
  publier.

### Réversibilité

Retirer la mutation du cycle de vie laisse les lectures intactes, puisqu'elles n'en dépendent pas ; la surface
`lifecycle.apply` et l'audit déjà écrit seraient à traiter comme une rupture de contrat. Fusionner lecture et écriture
demanderait de revoir les droits de chaque provider et de chaque agent.

## Compliance and Enforcement

### Automated Enforcement

- `OpenSpecSpecificationProviderTest` (`morpheus-provider-openspec`) : OpenSpec ne déclare ni `WRITE_CHANGE`, ni
  `WRITE_TASK_STATE`, ni `ARCHIVE_CHANGE`.
- `ControlledLifecycleMutationContractTest` (`morpheus-architecture-tests`) : une évaluation `ALLOWED` seule ne mute
  pas ; idempotency, capacité, confirmation, révision périmée, clé réutilisée ; état et audit persistés entre
  connexions SQLite ; refus d'OpenSpec.
- `ControlledLifecycleMutationRejectionContractTest` : transition bloquée rejetée sans état ni audit, parité
  mémoire/SQLite sur un projet non enregistré.
- `contracts/public-surfaces.tsv` (ligne `lifecycle.apply`, intention `WRITE`) et les gates de convergence des
  surfaces.

### Manual Enforcement

- La revue vérifie qu'aucun service de lecture ne dépend d'une capacité ou d'une méthode d'écriture.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [§2, contraintes CB-3 et CB-4](../arc42/02-contraintes.md),
  [§6.5, mutation lifecycle contrôlée](../arc42/06-vue-execution.md).
- Étude ou PR : [validation M0](../../project/validation/VALIDATION_M0.md),
  [validation M17](../../project/validation/VALIDATION_M17.md).
- Décisions liées : [ADR-0191](BE-0191-declarer-les-capacites-d-un-provider-a-la-sonde.md) (capacités déclarées à la sonde),
  [ADR-0082](DATA-0082-explicit-constraint-semantics-and-blocking-policy.md) (contraintes),
  [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) (transitions),
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (snapshots immuables).
- Remplace : [ADR-0008](../../project/history/adr/SEC-0008-read-first-write-capability.md),
  [ADR-0083](../../project/history/adr/BE-0083-controlled-lifecycle-write-operations.md) · Remplacé par : —
