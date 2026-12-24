# Tâches : prendre et rendre le verrou de préparation SQLite dans une seule méthode

## 1. La porte

- [x] 1.1 Écrire dans `SqliteInitializationGateTest` le cas d'un travail qui échoue, sous vérification puis sous préparation : l'échec se propage tel quel et un autre fil obtient ensuite un tour de préparation — vérification : ne compile pas avant 1.2
  - 24/12/2026 : la compilation des tests échoue avant 1.2 ; avec une porte qui ne rend pas le verrou après un échec, les deux cas échouent et les cinq autres passent.
- [x] 1.2 Faire exécuter le travail par `SqliteInitializationGate`, prise et libération du verrou dans la même méthode, retirer `Turn`, et adapter les cas existants sans changer un message ni une borne attendus (D1) — vérification : `SqliteInitializationGateTest` vert
  - 24/12/2026 : `SqliteInitializationGateTest`, 7 exécutions, 0 échec ; messages et bornes attendus inchangés.
- [x] 1.3 Adapter `SqliteDatabaseSecurity` et `SqliteStoreConnection`, la vérification étant toujours rendue avant la demande de préparation — vérification : `SqliteConcurrentFirstOpenTest` vert sans modification, et tous les tests de `morpheus-store-sqlite`
  - 24/12/2026 : `SqliteConcurrentFirstOpenTest` inchangé, 3 exécutions, 0 échec ; module entier sous Windows, 344 exécutions, 0 échec, 1 ignorée (`SqliteDatabaseLeaseTest`).

## 2. Documentation

- [x] 2.1 Relire `docs/developer/OPERABILITY.md` et corriger ce qui serait devenu inexact — vérification : `RepositoryDocumentationCoherenceTest` vert
  - 24/12/2026 : relu, rien d'inexact (la page décrit l'ordre et la durée), aucune modification ; `RepositoryDocumentationCoherenceTest`, 16 exécutions, 0 échec.

## 3. Vérification d'ensemble

- [x] 3.1 Lancer les tests d'architecture qui jugent le paquet `runtime` (`SqliteStorePackagesArchitectureTest`, `SqliteStoreAdapterHoldsNoMonitorArchitectureTest`) — vérification : verts, aucune liste modifiée
  - 24/12/2026 : 11 et 5 exécutions, 0 échec, aucune liste modifiée.
- [x] 3.2 Lancer `openspec validate hold-the-sqlite-preparation-lock-inside-one-method --strict` — vérification : aucun avertissement
  - 24/12/2026 : changement valide, aucun avertissement.

## Workflow follow-up

- Après la fusion, lire le verdict de « SonarQube Cloud Analysis » sur `main` : il ne tourne pas sur une pull request.
- Archiver le changement après la revue : l'accord sur la campagne FURY le couvre.
