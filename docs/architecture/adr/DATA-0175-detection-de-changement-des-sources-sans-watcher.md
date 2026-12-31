---
id: DATA-0175
title: "Détecter les changements de source par inventaire SHA-256, reconstruire en entier en cas de doute"
domain: data
rules: true
files: ["morpheus-application/src/main/java/com/morpheus/application/sync/SyncFreshness*.java", "morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteSyncStateStore.java"]
---

# Détecter les changements de source par inventaire SHA-256, reconstruire en entier en cas de doute

## Context

Une synchronisation doit savoir ce qui a changé dans les sources locales depuis la dernière baseline publiée, sans
présenter comme incrémental un état qu'elle ne sait pas démontrer. Trois questions se posent : comment observer les
sources, comment garder ce qui a été observé, et quel rôle donner à la surveillance du système de fichiers.

L'état de synchronisation fait autorité : il porte la reconstruction en attente, qui force la synchronisation suivante
hors du chemin incrémental. Deux synchronisations concurrentes, même depuis deux processus, ne doivent pas s'effacer.

### Inventaire et diff

Un `SourceInventory` porte le projet, l'instant de capture et une `sourceRevision` facultative. Les classes du diff sont
`ADDED`, `MODIFIED`, `DELETED`, `MOVED` et `UNCHANGED`. Les raisons de reconstruction, dont l'absence de baseline, un
scan incomplet, un déplacement ambigu ou une révision incohérente ou perdue, sont l'énumération `FullRebuildReason`.

### État persisté

Un `ProjectSyncState` porte la dernière tentative, le dernier succès et son mode, le dernier changement observé, la
`sourceRevision`, la raison en attente, le nombre de sources et la révision, qui vaut 0 avant la première écriture puis
augmente de un. En SQLite, la création est un `INSERT … ON CONFLICT DO NOTHING` et la mise à jour un
`UPDATE … WHERE project_id = ? AND revision = ?` dont le nombre de lignes est vérifié, dans la même transaction que
l'inventaire et les archives (`sync_state`, `sync_inventory_entries`, `sync_source_archives`).

### Critères de décision

1. Un incrémental n'est annoncé que s'il est démontré. Ce critère prime.
2. Deux synchronisations concurrentes ne s'effacent pas.
3. Le verdict de fraîcheur se reproduit.

### Alternatives

Étudiées à l'époque (ADR-0125) :

- **Empreinte par date de modification ou taille seule** — manque une réécriture de même taille et voit des changements
  qui n'existent pas.
- **Rapprochement flou des renommages** — devine.
- **Verrou par projet dans l'application** — ne couvre pas deux processus, CLI et API, sur la même base.
- **Horodatage comme jeton, ou upsert dont le résultat n'est pas lu** — deux tentatives partagent un instant, ou rien
  n'est gardé.
- **`java.nio.file.WatchService` comme preuve** — perd des événements (`OVERFLOW`) et n'observe que
  son processus.
- **Un watcher facultatif (`LocalSourceWatcher`) qu'aucune surface ne construit** — code sans appelant, quand seul le
  scan prouve l'état ; proposé par ADR-0125, écarté par le changement cité en références.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Les changements se détectent par empreinte SHA-256 de chaque source, seule preuve reproductible, et tout doute mène à
une reconstruction complète.

1. **Inventaire** : `SourceInventory`, entrées triées par `SourcePath`, chacune avec sa taille et son
   `SourceFingerprint`, SHA-256 des octets.
2. **Révision opaque** : deux `sourceRevision` ne se comparent que par égalité.
3. **Diff** : `SourceInventoryDiffer` classe chaque source (`SourceInventoryDiff.ChangeKind`), par chemin. `MOVED` exige
   un unique ajout de même empreinte et taille qu'une suppression ; plusieurs candidats : reconstruction complète.
4. **Doute** : toute sûreté incrémentale non démontrée planifie `SyncPlan.SyncMode.FULL_REBUILD` avec sa
   `SyncPlan.FullRebuildReason`.
5. **État** : `SyncStateStore` garde par projet un `ProjectSyncState`, l'inventaire et des `SourceArchiveRecord`
   immuables et ordonnés des sources supprimées ou déplacées, à l'identique en mémoire et en SQLite. Les invalidations
   du plan ne suppriment ni historique publié ni snapshot.
6. **Révision attendue** : `recordAttempt` et `commitSuccessfulSync` prennent la `ProjectSyncState.revision` lue et
   rendent la suivante ; un écart lève `SyncStateConflictException`, distinct d'une panne.
7. **Plan** : `IncrementalSyncService.complete` et `fail` écrivent contre `SyncPlan.stateRevision`. Sur conflit,
   `complete` ne réessaie pas et ne pose pas `BASELINE_INCONSISTENT` ; une panne est réessayée une fois.
8. **Fraîcheur** : `SyncFreshnessService.assess` reçoit `now` et l'âge maximal ; `REBUILD_REQUIRED` si une raison
   attend, sinon `UNKNOWN` sans succès, `FRESH` jusqu'à l'âge maximal, `STALE` au-delà.
9. **Signaux** : aucun watcher n'est livré. Un `SourceWatchSignal` fourni par un appelant déclenche ou borne un scan ;
   seul le scan prouve l'état.

Périmètre : application et stores. Hors périmètre : publication et reçu (ADR-0194).

## Do's and Don'ts

### Do

- Trier inventaire, diff, invalidations et archives par chemin canonique.
- Écrire révision et inventaire ensemble : transaction SQLite, moniteur en mémoire.
- Laisser `SyncStateConflictException` remonter.
- Décider un scan manuel comme un signal suivi d'un scan.

### Don't

- Ne pas deviner entre plusieurs candidats de même contenu.
- Ne pas écrire l'état par upsert aveugle (`ON CONFLICT DO UPDATE`), ni en JSON générique.
- Ne pas lire `Instant.now()` dans le calcul de fraîcheur.
- Ne pas traiter un signal (`CREATE`, `MODIFY`, `DELETE`, `OVERFLOW`) comme la preuve d'un changement.

## Consequences

### Positive

- Un reçu n'annonce pas un incrémental que le diff ne démontre pas.
- De deux synchronisations concurrentes, l'une échoue explicitement (HTTP `409`, `STATE_CONFLICT`).
- Une baseline récente n'est pas dite saine quand une reconstruction est requise.

### Negative

- Aucun appelant de production ne fournit de `SourceWatchSignal` : seuls des tests exercent la règle des signaux.
- Chaque scan lit toutes les sources en entier.
- Déplacer plusieurs fichiers de contenu identique coûte une reconstruction complète.

### Risks

- `fail` sur un plan dépassé lève le conflit à la place de la panne d'origine : un appelant qui l'avale perd la cause.
- Un watcher ajouté plus tard entre avec la surface qui le construit, et garde le scan comme preuve.

### Réversibilité

L'état et l'inventaire sont dérivés : les perdre impose une reconstruction complète, sans perte de connaissance publiée.
Changer d'empreinte produit le même effet une fois.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `DATA-0175-detection-de-changement-des-sources-sans-watcher.rules.ts` :
  `sync-freshness-reads-no-clock`, `sync-state-has-no-blind-upsert`.
- `SourceSynchronizationCoreTest` et `SyncReliabilityFallbackTest` (`morpheus-application`) : empreinte, diff, raisons
  de reconstruction, fraîcheur, signaux, réessai unique.
- `SyncStateRevisionContractTest` et `IncrementalSyncPersistenceContractTest` (`morpheus-architecture-tests`) : révision
  attendue et parité des deux stores.
- `SqliteSyncStateRevisionMigrationTest` (`morpheus-store-sqlite`) : une base existante reçoit la révision.

### Manual Enforcement

- La revue vérifie l'absence de colonne JSON générique et le rôle de simple déclencheur d'une surveillance ajoutée.

## References

- Changement OpenSpec : `give-every-public-type-of-the-product-a-production-caller` (retrait du watcher).
- Vues arc42 : [section 6.1, synchronisation d'un projet](../arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M7](../../project/validation/VALIDATION_M7.md).
- Remplace : [ADR-0125](../../project/history/adr/DATA-0125-detection-de-changement-des-sources.md) · Remplacé par : —
- Voir aussi : [ADR-0194](DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) (publication et reçu),
  [ADR-0182](DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) (ports et SQLite).
