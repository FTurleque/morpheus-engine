# Tâches : lire le travail en cours sans charger l'archive

Constats traités : AUD-PRF-34, AUD-PRF-35.

## 1. Reproduire

- [ ] 1.1 Compléter `SqliteSnapshotBusinessContentReadCostTest` par le compte des lignes d'une lecture courante, une archive puis cent — exigence : `snapshot-content-read-cost` › A read of the current content SHALL NOT read the archived changes ; vérification : rouge, les deux comptes diffèrent
- [ ] 1.2 Écrire le test « archive mal formée » de l'analyse — exigence : `current-workspace-read` › L'analyse d'un changement ne lit pas l'archive du workspace ; vérification : `WorkspaceChangeAnalysisTest` rouge, lecture refusée
- [ ] 1.3 Mesurer `analyze-change` sur ce dépôt avant correction — vérification : commande, machine et valeurs consignées dans la PR

## 2. Le store (`morpheus-store-sqlite`, `morpheus-store-memory`)

- [ ] 2.1 Redéfinir `findUnarchivedContent` avec le filtre dans les requêtes — exigence : `snapshot-content-read-cost` › A read of the current content SHALL NOT read the archived changes ; vérification : 1.1 vert ; égalité avec `withoutArchivedChanges` dans `SnapshotBusinessContentPersistenceTest` sur un contenu qui exerce chaque table fille et chaque branche de la règle des preuves
- [ ] 2.2 Vérifier les plans des requêtes filtrées — vérification : `SqliteQueryPlanGuardTest`
- [ ] 2.3 Ajouter `findEvidence` au port et aux deux stores, doublures de test de `morpheus-application` comprises — exigence : `snapshot-content-read-cost` › A compact view SHALL read only the evidence its answer cites ; vérification : parité mémoire et SQLite, ensemble vide, identifiant absent, plus d'identifiants qu'un lot

## 3. Les vues compactes (`morpheus-application`)

- [ ] 3.1 Faire lire à `CompactQueryViewService` les seules preuves citées — exigence : `snapshot-content-read-cost` › A compact view SHALL read only the evidence its answer cites ; vérification : `CompactQueryViewContractTest`, assertions existantes non éditées, compte de lignes ajouté
- [ ] 3.2 Retirer `CompactQueryViewService` de la liste des lecteurs du contenu complet — vérification : `ArchivedChangesReaderArchitectureTest` vert, liste plus courte

## 4. La lecture du workspace

- [ ] 4.1 Ajouter l'option à `ProviderReadRequest` en gardant le constructeur actuel ; vérifier les constructions dans `morpheus-application`, `morpheus-cli`, `morpheus-provider-testkit` et les tests — exigence : `current-workspace-read` › Une lecture sans archive est une demande explicite ; vérification : `ProviderReadRequestTest` (à écrire), demande contradictoire refusée
- [ ] 4.2 Ne pas énumérer l'archive dans `OpenSpecSpecificationContentReader` quand elle est exclue — exigence : `current-workspace-read` › L'analyse d'un changement ne lit pas l'archive du workspace ; vérification : `OpenSpecArchivedChangesTest` complété : aucun fichier de l'archive ouvert, et la lecture par défaut les ouvre
- [ ] 4.3 Employer la lecture sans archive dans `WorkspaceChangeAnalysis` — exigence : `current-workspace-read` › L'analyse d'un changement ne lit pas l'archive du workspace ; vérification : 1.2 vert ; aucune clé d'archive cherchée ; provider qui ignore la demande
- [ ] 4.4 Remesurer `analyze-change` comme en 1.3 — vérification : les deux relevés côte à côte dans la PR

## 5. Documentation

- [ ] 5.1 Créer et indexer la page durable `current-workspace-read` (composants, séquence) ; reporter activité et ports dans `snapshot-content-read-cost.md` ; mettre à jour `mcp-quality-and-analysis.md`, `docs/developer/OPENSPEC_PROVIDER.md` et `docs/developer/PROVIDER_SDK.md` — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus

## 6. Vérification d'ensemble

- [ ] 6.1 Lancer `openspec validate read-current-work-without-loading-the-archive --strict` — vérification : aucun avertissement
- [ ] 6.2 Compléter la matrice de traçabilité des deux pages durables et vérifier la destination de chaque vue — vérification : relecture
- [ ] 6.3 Lancer `./mvnw clean verify` sous Windows — vérification : arbre, date, décomptes de tests, sautés compris
- [ ] 6.4 Lancer `./mvnw clean verify` sous Linux — vérification : idem
- [ ] 6.5 Lancer `scripts/validate-m19.ps1` — vérification : budgets existants tenus
- [ ] 6.6 Lancer `scripts/validate-m19.sh` — vérification : idem
- [ ] 6.7 Lancer `scripts/validate-m22.ps1` (contrat des plugins) — vérification : `validation-summary.txt`
- [ ] 6.8 Lancer `scripts/validate-m22.sh` — vérification : `validation-summary.txt`
- [ ] 6.9 Lancer `archgate check` dans un clone LF — vérification : nombre de règles et résultat

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite, après `give-the-archive-its-own-ingestion-budget`.
- Après l'archivage, relire les deux specs principales et leurs pages durables.
