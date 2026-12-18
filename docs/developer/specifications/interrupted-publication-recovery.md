# Reprise des publications interrompues (`interrupted-publication-recovery`)

Spec de référence : changement `read-only-unfinished-snapshots-to-recover-publications` (spec principale à l'archivage ;
[`openspec/changes/read-only-unfinished-snapshots-to-recover-publications/specs/interrupted-publication-recovery/spec.md`](../../../openspec/changes/read-only-unfinished-snapshots-to-recover-publications/specs/interrupted-publication-recovery/spec.md))
· Relevé du 2026-12-18 sur `d9ea81f1`.

## Objet et périmètre

Avant de servir, chaque commande CLI qui travaille sur des snapshots publiés, le serveur MCP et le serveur HTTP local
reprennent les publications qu'un processus précédent a laissées en cours : un snapshot `BUILDING` ou `VALIDATING`
créé avant un seuil passe à `FAILED`. La reprise ne lit que ces snapshots inachevés, jamais l'historique publié, retiré
ou échoué du projet, dont aucun snapshot n'est supprimé (`PublishedHistoryRetentionPolicy.KEEP_ALL_PUBLISHED`).

- **Acteurs** : `RuntimeSnapshotRecovery` (liste les projets, dans l'ordre des identités), `SnapshotRecoveryService`
  (un projet : candidats, seuil, transitions, compte rendu) ; les stores `MemorySpecificationKnowledgeStore` et
  `SqliteSpecificationKnowledgeStore` ; les trois sites qui lancent la reprise (`CliRuntime.recovering`,
  `MorpheusMcpRuntime.recoverInterruptedPublications`, `MorpheusLocalHttpServerBootstrap`).
- **Inclus** : la lecture `listUnfinishedSnapshots` du port `SpecificationKnowledgeStore`, son implémentation dans les
  deux stores livrés, la garde de plan de requête, la parité des deux stores.
- **Exclus** : la fréquence de la reprise (une fois par commande, une fois au démarrage des serveurs) ; une requête unique
  tous projets confondus (aucun index ne commence par l'état) ; le filtre de date en SQL (voir D3) ; `listSnapshots`, qui
  garde son sens et son ordre.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | La reprise ne lit que les snapshots inachevés de chaque projet | le port offre la lecture des `BUILDING` et `VALIDATING` d'un projet, la reprise la consomme, l'index de l'état la sert | `[EXIGENCE]` |
| R2 | La reprise fait échouer les seuls snapshots inachevés créés au plus tard au seuil | seuil gardé par le service ; une course est signalée, jamais écrasée | `[EXIGENCE]` |
| R3 | Chaque store livré fournit lui-même la lecture des snapshots inachevés | les deux stores redéfinissent la lecture et rendent la même suite | `[EXIGENCE]` |

## Comportement détaillé

- `[EXISTANT VÉRIFIÉ]` `SpecificationKnowledgeStore.listUnfinishedSnapshots(projectId)` rend les snapshots du projet aux
  états `BUILDING` ou `VALIDATING`, triés par instant de création puis identité. Son implémentation par défaut filtre
  `listSnapshots` : repli correct pour un store tiers ou un double de test, comme la méthode par défaut de
  `VersionedRequirementStore`. Les deux stores livrés la redéfinissent, et un test le refuse à celui qui l'oublierait.
- `[EXISTANT VÉRIFIÉ]` `SnapshotRecoveryService.recoverStaleCandidates` lit ses candidats par cette méthode et ne garde
  que ceux dont `createdAt` n'est pas postérieur au seuil. Chacun passe à `FAILED` par un CAS sur l'état lu
  (`transitionSnapshotState`) ; un `SnapshotConflictException` compte une course (`snapshot.recovery.race`) et laisse le
  snapshot tel que l'autre écrivain l'a posé. Les événements `RECOVERY_STARTED`, `RECOVERY_COMPLETED`,
  `RECOVERY_FAILED` et les métriques sont inchangés, un jeu par projet.
- **Requête SQLite** : `WHERE project_id = ? AND state IN ('BUILDING', 'VALIDATING')`, servie par
  `idx_knowledge_snapshots_project_state (project_id, state)` ; aucune migration. Le nombre de requêtes reste
  1 + P pour P projets, chacune bornée par les candidats du projet.
- **Ordre** : la requête ne trie pas ; le store trie les candidats par `createdAt` (`Instant`) puis identité, comme le
  store mémoire. `created_at` est le texte d'`Instant.toString()`, dont l'ordre textuel diffère de l'ordre du temps quand la
  fraction de seconde varie en longueur (raison de `policy_audit.at_key`, `V021`).
- **Aucune surface ne change** : ni commande, ni outil MCP, ni route, ni réponse.

## Diagrammes

### Quelles lectures la reprise fait-elle pour un projet, avant et après ?

Exigences R1, R2.

```mermaid
sequenceDiagram
    participant R as SnapshotRecoveryService
    participant S as SpecificationKnowledgeStore
    participant DB as SQLite
    Note over R,DB: Avant
    R->>S: listSnapshots(projectId)
    S->>DB: WHERE project_id = ? ORDER BY created_at, id
    DB-->>S: tout l'historique du projet
    S-->>R: tous les snapshots
    R->>R: filtre état et date
    Note over R,DB: Après
    R->>S: listUnfinishedSnapshots(projectId)
    S->>DB: WHERE project_id = ? AND state IN ('BUILDING','VALIDATING')
    DB-->>S: candidats seulement (idx_knowledge_snapshots_project_state)
    S->>S: tri par createdAt (Instant) puis id
    S-->>R: candidats
    R->>R: filtre date (seuil de la politique)
    loop chaque candidat ancien
        R->>S: transitionSnapshotState(id, état lu, FAILED)
        alt état changé entre-temps
            S-->>R: SnapshotConflictException
            R->>R: course comptée, snapshot laissé
        end
    end
```

## Écarts et questions ouvertes

- Écart avec l'audit : l'action de `AUD-PRF-29` propose `created_at <= ?` en SQL. Elle est écartée (D3) : l'ordre textuel
  de `created_at` n'est pas celui du temps, la comparaison ferait reprendre ou épargner à tort un snapshot proche du seuil.
  Les inachevés récents sont lus puis écartés par le service ; ils sont rares (une publication en cours par projet).
- `[EXISTANT VÉRIFIÉ]` `listSnapshots` ne trie pas de la même façon dans les deux stores : par `Instant` en mémoire, par
  le texte de l'instant en SQLite. Hors périmètre ; `SqliteEveryReadStatementPlanGuardTest.EXCUSED` garde cette lecture
  comme lacune reconnue. La lecture ajoutée est alignée sur le store mémoire.
- Question ouverte : cet écart d'ordre de `listSnapshots` mérite-t-il son propre changement ? Il n'affecte ni les
  exigences ni les tâches de celui-ci.
- Preuve manquante : aucun budget M19 ne fixe le coût de la reprise (`docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md`) ;
  la preuve est structurelle (garde de plan, double de store qui refuse l'historique).

## Traçabilité

Tests d'architecture sous `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/`.

| Exigence | Scénario | Conception ou diagramme | Tâche | Preuve |
|---|---|---|---|---|
| R1 | Un long historique publié ne s'ajoute pas au coût de la reprise | D1, D2, schéma 1 | 1.1, 2.2 | [`SnapshotRecoveryServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/snapshot/SnapshotRecoveryServiceTest.java)`#aLongPublishedHistoryIsNeverReadByTheRecovery` |
| R1 | Le plan de la lecture SQLite cherche l'index de l'état | D2 | 2.4 | [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (entrée `knowledge-snapshots.unfinished-of-a-project`) |
| R1 | Un projet sans snapshot inachevé | schéma 1 | 1.3 | [`RuntimeSnapshotRecoveryContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/RuntimeSnapshotRecoveryContractTest.java)`#aProjectWithoutAnUnfinishedSnapshotIsReportedAsRecoveringNothing` |
| R2 | Un candidat ancien et un candidat récent | D3, schéma 1 | existant | `SnapshotRecoveryServiceTest#onlyTechnicalCandidatesAtOrBeforeTheCutoffAreFailed` ; [`SnapshotRecoveryContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/SnapshotRecoveryContractTest.java) |
| R2 | Un candidat publié pendant la reprise | schéma 1 | existant | `SnapshotRecoveryServiceTest#aCandidateThatMovedUnderTheRecoveryIsReportedAsARaceAndLeftAsItIs` |
| R2 | L'ordre des projets et des candidats est inchangé | D4 | existant | `RuntimeSnapshotRecoveryContractTest#recoversStaleTechnicalCandidatesAcrossProjectsInDeterministicProjectOrder` |
| R3 | Parité des deux stores | D1, D4 | 1.2, 2.3 | [`UnfinishedSnapshotReadParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/UnfinishedSnapshotReadParityTest.java)`#bothStoresRenderTheSameUnfinishedSnapshotsInTheSameOrder`, `#aProjectWithoutAnUnfinishedSnapshotGetsAnEmptyListFromBothStores` |
| R3 | Un store livré qui hérite de la lecture par défaut | D1 | 1.2 | `UnfinishedSnapshotReadParityTest#everyShippedStoreDeclaresTheReadItself` |

## Sources

- Changement OpenSpec : `read-only-unfinished-snapshots-to-recover-publications` (constat `AUD-PRF-29` de l'audit du 17/11/2026).
- Index et garde de plan : [`sqlite-index-coverage.md`](sqlite-index-coverage.md).
- Précédent d'une lecture par défaut correcte sur un port : `VersionedRequirementStore.listCurrentRequirementVersions`.
