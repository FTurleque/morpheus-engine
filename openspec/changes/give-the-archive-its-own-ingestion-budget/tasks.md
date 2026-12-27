# Tâches : donner à l'archive OpenSpec son propre budget de lecture

Constats traités : AUD-PRF-33, AUD-DOC-13.

## 1. Reproduire

- [ ] 1.1 Écrire dans `morpheus-provider-openspec` le test « archive plus grande que son budget » sur un workspace généré — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : `OpenSpecArchiveBudgetTest` (à écrire) rouge, toutes les catégories `FAILED`
- [ ] 1.2 Écrire le test « courant et archive tiennent chacun, pas ensemble » — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : rouge avant 2.1

## 2. La lecture de l'archive (`morpheus-provider-openspec`)

- [ ] 2.1 Ouvrir une seconde session pour l'archive et lire chaque changement archivé dans un tampon à lui — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : 1.1 et 1.2 verts ; `OpenSpecArchivedChangesTest` vert sans édition
- [ ] 2.2 Choisir les répertoires archivés du plus récent au plus ancien, sans dépendre de l'ordre du système de fichiers, parcours borné — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : test « plus de répertoires que la borne de fichiers », deux ordres d'énumération, même résultat
- [ ] 2.3 Séparer la borne par document (saut) de la borne cumulative (arrêt) et rendre `ARCHIVES` en `PARTIAL` sans `INVALID_SOURCE` — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : scénarios « ne tient pas » et « document trop grand », avec l'assertion positive que les archives voisines sont lues
- [ ] 2.4 Tenir qu'une archive mal formée dans la fenêtre refuse toujours — exigence : `historical-change-reading` › Un changement archivé est publié comme historique ; vérification : `OpenSpecArchivedChangesTest#anArchivedChangeThatCannotBeReadRefusesThePublicationAndNamesItsFile` vert sans édition
- [ ] 2.5 Compléter `OpenSpecEvidenceBudgetQualificationTest` : le corpus au-delà de la borne l'est par son contenu courant — exigence : `provider-ingestion-budget` › The default evidence budget is qualified on measured corpora ; vérification : le test, et `RepositorySpecificationCorpusFitsTheDefaultBudgetTest`

## 3. L'avertissement à mi-borne

- [ ] 3.1 Faire dire à `ProviderIngestionBudget.Session` les bornes consommées à plus de moitié et émettre `INGESTION_BUDGET_HALF_USED` dans les providers OpenSpec, Structured Markdown et synthétique — exigence : `provider-ingestion-budget` › A budget session past half of a bound SHALL be announced before it is exhausted ; vérification : `ProviderIngestionBudgetTest` complété (moitié exacte : rien ; une unité de plus : un avertissement)
- [ ] 3.2 Ajouter le code à l'énumération de `docs/developer/reference/openapi/morpheus-v1.yaml` — vérification : suite `morpheus-architecture-tests`

## 4. Le décompte, du contenu au store

- [ ] 4.1 Ajouter `archivedChangesLeftOut` à `NormalizedProjectContent` et `SnapshotBusinessContent`, avec un constructeur secondaire à zéro ; vérifier les constructeurs dans `morpheus-application`, `morpheus-provider-*`, `morpheus-store-sqlite`, `morpheus-store-memory`, `morpheus-mcp` et `morpheus-architecture-tests` — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : un test par copie interne (`ProjectContentIngestion`, `MultiProviderCompositionService`, `withoutArchivedChanges`)
- [ ] 4.2 Écrire la migration suivante, la lecture et l'écriture dans les deux stores — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : `SnapshotBusinessContentPersistenceTest` complété, mémoire et SQLite, base rouverte
- [ ] 4.3 Déclarer le niveau de schéma de la dernière version publiée et ouvrir la version suivante selon `.claude/rules/governance.md` — vérification : `ReleasedSchemaLevelsDeclarationTest`, `ReleasedSchemaUpgradeTest` avec un décompte lu à zéro, `UpgradeGuideCoherenceTest`

## 5. Les surfaces

- [ ] 5.1 Porter le décompte dans `ProjectSynchronizationReceipt`, publié ou non, et dans ses vues CLI, MCP et HTTP ; vérifier ses constructeurs dans `morpheus-application` — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : `ProjectSynchronizationTest` (une lecture de store de plus, à justifier dans la PR) et `SyncReceiptSaysWhatRanOnEverySurfaceTest`
- [ ] 5.2 Rendre le décompte dans la liste filtrée par `archived` et dans le refus d'un changement introuvable — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : `TruncatedHistoryIsSaidOnEverySurfaceTest` (à écrire), CLI, MCP et HTTP, et l'absence du champ sans filtre
- [ ] 5.3 Mettre à jour ensemble `SyncResult` et la route des changements dans l'OpenAPI, les notes `project.sync` et `change.list` du manifeste, les transcriptions CLI et MCP — vérification : `PublicPayloadConvergenceTest`, `CliCommandTranscriptTest`, `McpToolTranscriptTest`

## 6. Identité et documentation

- [ ] 6.1 Écrire le test « sortie puis retour dans la fenêtre » sur une base SQLite réelle — exigence : `historical-change-reading` › Un changement archivé garde son identité hors de la fenêtre lue ; vérification : même identifiant de changement, premier snapshot inchangé
- [ ] 6.2 Corriger `docs/user/CLI.md` §6 : l'archive a son budget, archiver ne réduit pas ce qui est lu d'une archive déjà grande, un remède qui réduit le contenu courant (AUD-DOC-13) — vérification : relecture contre 2.1
- [ ] 6.3 Mettre à jour les deux pages durables et leurs diagrammes, `docs/developer/OPENSPEC_PROVIDER.md` et le guide de mise à niveau (rupture du schéma fermé comprise) — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus

## 7. Vérification d'ensemble

- [ ] 7.1 Lancer `openspec validate give-the-archive-its-own-ingestion-budget --strict` — vérification : aucun avertissement
- [ ] 7.2 Compléter la matrice de traçabilité des deux pages durables — vérification : chaque scénario a une preuve ou « preuve manquante »
- [ ] 7.3 Vérifier que chaque vue a sa destination durable — vérification : relecture de la table des vues
- [ ] 7.4 Synchroniser ce dépôt avec le binaire construit — vérification : `published=true`, décompte et avertissements relevés
- [ ] 7.5 Lancer `./mvnw clean verify` sous Windows — vérification : arbre, date, décomptes de tests, sautés compris
- [ ] 7.6 Lancer `./mvnw clean verify` sous Linux — vérification : idem
- [ ] 7.7 Lancer `archgate check` dans un clone LF — vérification : nombre de règles et résultat
- [ ] 7.8 Lancer `scripts/validate-m19.ps1` — vérification : `validation-summary.txt`
- [ ] 7.9 Lancer `scripts/validate-m19.sh` — vérification : `validation-summary.txt`

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite, avant les autres changements qui étendent le reçu de synchronisation.
- Après l'archivage, relire les deux specs principales et leurs pages durables.
