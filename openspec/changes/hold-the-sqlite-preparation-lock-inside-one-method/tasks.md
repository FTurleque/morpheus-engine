# Tâches : prendre et rendre le verrou de préparation SQLite dans une seule méthode

## 1. La porte

- [ ] 1.1 Écrire dans `SqliteInitializationGateTest` le cas d'un travail qui échoue, sous vérification puis sous préparation : l'échec se propage tel quel et un autre fil obtient ensuite un tour de préparation — vérification : ne compile pas avant 1.2
- [ ] 1.2 Faire exécuter le travail par `SqliteInitializationGate`, prise et libération du verrou dans la même méthode, retirer `Turn`, et adapter les cas existants sans changer un message ni une borne attendus (D1) — vérification : `SqliteInitializationGateTest` vert
- [ ] 1.3 Adapter `SqliteDatabaseSecurity` et `SqliteStoreConnection`, la vérification étant toujours rendue avant la demande de préparation — vérification : `SqliteConcurrentFirstOpenTest` vert sans modification, et tous les tests de `morpheus-store-sqlite`

## 2. Documentation

- [ ] 2.1 Relire `docs/developer/OPERABILITY.md` et corriger ce qui serait devenu inexact — vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer les tests d'architecture qui jugent le paquet `runtime` (`SqliteStorePackagesArchitectureTest`, `SqliteStoreAdapterHoldsNoMonitorArchitectureTest`) — vérification : verts, aucune liste modifiée
- [ ] 3.2 Lancer `openspec validate hold-the-sqlite-preparation-lock-inside-one-method --strict` — vérification : aucun avertissement

## Workflow follow-up

- Après la fusion, lire le verdict de « SonarQube Cloud Analysis » sur `main` : il ne tourne pas sur une pull request.
- Archiver le changement après la revue : l'accord sur la campagne FURY le couvre.
