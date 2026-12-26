---
id: DATA-0143
title: "Snapshots versionnés, activation atomique, récupération et concurrence bornées"
domain: data
rules: false
---

# Snapshots versionnés, activation atomique, récupération et concurrence bornées

## Context

Une réingestion peut ajouter, modifier ou retirer des centaines d'entités. Publiées au fil de l'eau, ces modifications
montreraient à un lecteur une exigence nouvelle à côté d'un ancien critère et d'une traçabilité périmée. Il faut aussi
garder un historique, comparer deux états, rejouer une ingestion et conserver l'état courant quand une publication
échoue, est interrompue ou entre en concurrence avec une autre, sans imposer une mécanique interne à tous les stores.

```text
BUILDING -> VALIDATING -> READY -> ACTIVE -> RETIRED
                      \-> FAILED

Publication réussie                       Publication échouée
Vn   ACTIVE -> RETIRED                    Vn   ACTIVE (inchangé)
Vn+1 READY (predecessor = Vn) -> ACTIVE   Vn+1 BUILDING -> VALIDATING -> FAILED
```

### Ce qu'est un snapshot logique

Deux snapshots peuvent représenter la même version métier : mise à jour du provider, correction d'un mapping,
reconstruction du store. Un snapshot peut mêler `CURRENT`, `PROPOSED` et références historiques ; il est cohérent si
ces dimensions sont bien étiquetées. MVCC, copy-on-write, tables de préparation ou vue matérialisée sont des mécanismes
admis. `KnowledgeSnapshotMetadata` porte l'identité, le projet, le prédécesseur et la révision source optionnels, l'état
et la date de création. En SQLite, l'ancien `ACTIVE` est retiré et le nouveau activé dans la même transaction.

`SnapshotLifecycleService` ne contient aucune logique propre à un backend. Une exception du validateur fait passer le
candidat à `FAILED`, puis remonte comme `SnapshotValidationException`. Le délai de récupération empêche une commande
de tuer le candidat récent d'une autre.

### Critères de décision

1. Un lecteur ne voit jamais un état partiel. Ce critère prime.
2. Un échec ou une interruption laisse l'état publié en place et se récupère.
3. Le contrat reste indépendant du backend.

### Alternatives

Étudiées à l'époque (ADR-0120) :

- **Modifier l'état courant pendant l'ingestion** — expose des états intermédiaires incohérents.
- **Une transaction SQL globale comme contrat public** — couple le domaine à une famille de backend.
- **Un event sourcing complet** — complexité disproportionnée sans besoin démontré.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

La connaissance est publiée par snapshots logiques à activation atomique : un lecteur voit l'ancien état complet ou le
nouveau, jamais un mélange.

1. `KnowledgeSnapshot` est l'état technique ingéré, distinct de `SpecificationVersion` ; `KnowledgeSnapshotState` n'est
   ni `TemporalState` ni `ChangeLifecycleState`. Une révision de source est une provenance, jamais une identité.
2. Le mécanisme interne est libre ; seul un `ACTIVE` complet est observable comme état publié.
3. États : `BUILDING`, `VALIDATING`, `READY`, `ACTIVE`, `FAILED`, `RETIRED`. Seul `ACTIVE` est courant
   (`activeSnapshot`) ; `listSnapshots` est déterministe.
4. `SpecificationKnowledgeStore` est l'unique port. `transitionSnapshotState(id, expected, target)` est un
   compare-and-set (`SnapshotConflictException`) qui ne produit ni `ACTIVE` ni `RETIRED`. Un candidat invalide, ou dont
   le `SnapshotValidator` échoue, passe à `FAILED` et n'est jamais publié ; un avertissement ne bloque pas.
5. Seul `activateSnapshot(id, expectedActive)` produit `ACTIVE` et `RETIRED`, atomiquement : cible `READY`,
   prédécesseur et actif courant égaux à l'attendu, sinon `SnapshotConflictException` sans effet. Au plus un `ACTIVE`
   par projet, un seul successeur gagnant ; un échec avant activation laisse l'actif en place. Un `RETIRED` n'est jamais
   réactivé.
6. Un `BUILDING` ou `VALIDATING` interrompu passe à `FAILED` au-delà d'un délai explicite (dix minutes par défaut,
   `SnapshotRecoveryPolicy`) ; aucun autre état n'est touché.
7. L'attente d'un verrou SQLite est bornée (5 000 ms en production) ; le verrou libéré, le même store reprend.
8. Le store se reconstruit depuis les sources ; une donnée locale absente de la source a sa persistance séparée avant
   que son écriture soit activée.

Périmètre : application et stores. Hors périmètre : comparaison et rétention (ADR-0176), ordre d'une publication
(ADR-0193).

## Do's and Don'ts

### Do

- Faire démarrer tout candidat en `BUILDING` et passer l'état source attendu à chaque transition.
- Valider au moins les identités, les références (`UNRESOLVED`), la version, la provenance, le mélange
  `CURRENT`/`PROPOSED` et l'intégrité du store.
- Faire échouer explicitement la commande perdante d'une activation concurrente.
- Tenir le même contrat dans `store-memory` et `store-sqlite`.

### Don't

- Ne pas écrire directement un snapshot en `ACTIVE` ou `RETIRED`.
- Ne pas exposer `BUILDING`, `VALIDATING`, `READY` ou `FAILED` comme état courant.
- Ne pas publier deux successeurs d'un même prédécesseur.
- Ne pas récupérer un candidat plus récent que le délai.
- Ne pas attendre un verrou sans borne.

## Consequences

### Positive

- L'état publié survit à un échec, à une interruption et à une publication concurrente.
- L'historique est structuré et le même invariant se teste en mémoire et en SQLite.

### Negative

- La publication est plus complexe et garde des candidats `FAILED`.
- Chaque snapshot occupe de la place ; un stockage différentiel reste permis.
- Un candidat réellement abandonné n'est récupéré qu'après le délai.

### Risks

- Le verrou entre processus dépend de SQLite et du système de fichiers de la plateforme.
- La borne d'attente n'a pas de source unique : deux constantes `DEFAULT_BUSY_TIMEOUT_MILLIS = 5_000`
  (`SqliteDatabaseSecurity`, `SqliteSpecificationKnowledgeStore`) et des littéraux `PRAGMA busy_timeout = 5000` dans
  plusieurs stores. Changer le défaut demande de les reprendre tous ; aucun test ne les compare.

### Réversibilité

Le mécanisme interne se remplace sans changer le contrat. Abandonner l'activation atomique toucherait tous les
lecteurs, l'historique publié et le schéma : le coût est celui d'une refonte de la persistance.

## Compliance and Enforcement

### Automated Enforcement

- `SnapshotLifecycleServiceTest` et `SpecificationKnowledgeStoreContractTest` (`morpheus-architecture-tests`) :
  transitions, activation, prédécesseur périmé, même contrat sur les deux stores.
- `SnapshotRecoveryContractTest`, `RuntimeSnapshotRecoveryContractTest` et `FailedPublishRecoveryContractTest`
  (`morpheus-architecture-tests`, paquet `m19`) : récupération au-delà du délai, candidat invalide jamais `ACTIVE`.
- `SqliteSnapshotLifecyclePersistenceTest` (`morpheus-store-sqlite`) : réouverture.
- `SqliteConcurrencyHardeningTest` et `SqliteConcurrentReaderContractTest` (`morpheus-store-sqlite`) : verrou borné,
  gagnant unique, lecteurs sans état partiel.
- `V001__foundation.sql` : contrainte `CHECK` sur les six états, index `uq_knowledge_snapshots_active_project`.

### Manual Enforcement

- La revue vérifie qu'aucune autre opération que `activateSnapshot` ne produit `ACTIVE`.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 8.4, données et snapshots](../arc42/08-concepts-transverses.md),
  [section 6.1, synchronisation d'un projet](../arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M0](../../project/validation/VALIDATION_M0.md),
  [VALIDATION_M3](../../project/validation/VALIDATION_M3.md),
  [VALIDATION_M19](../../project/validation/VALIDATION_M19.md).
- Remplace : [ADR-0120](../../project/history/adr/0120-snapshots-versionnes-et-activation-atomique.md),
  [ADR-0086](../../project/history/adr/0086-failure-atomic-snapshot-recovery-and-bounded-sqlite-concurrency.md) · Remplacé par : —
- Voir aussi : [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (version métier),
  [ADR-0182](DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) (ports et SQLite),
  [ADR-0159](BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md) (travail en base).
