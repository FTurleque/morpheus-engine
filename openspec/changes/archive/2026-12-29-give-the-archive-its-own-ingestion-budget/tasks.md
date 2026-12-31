# Tâches : donner à l'archive OpenSpec son propre budget de lecture

Constats traités : AUD-PRF-33, AUD-DOC-13.

## Précisions de réalisation

- La version produit est déjà ouverte par `open-the-next-product-version`. La migration est V030.
- `RecordSingleConstructorArchitectureTest` refuse un second constructeur de record.
- `INGESTION_BUDGET_HALF_USED` n'est pas ajouté à une archive dont une borne cumulative a arrêté la lecture.
- `RepositorySpecificationCorpusFitsTheDefaultBudgetTest` vérifie aussi `archivedChangesLeftOut == 0` sur ce dépôt.
- Les lectures supplémentaires de store restent après `resolve-new-identities-in-one-transaction` : ne pas écrire qu'elles disparaissent.
- Horizon mesuré le 2026-12-27 : 185 archives, 48 145 lignes lues ; environ 61 320 après la campagne, 76 600 avec les deltas d'historique, sous la borne de 100 000. L'avertissement de mi-borne devient permanent sur ce dépôt.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [x] 1.1 Écrire dans `morpheus-provider-openspec` le test « archive plus grande que son budget » sur un workspace généré — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : `OpenSpecArchiveBudgetTest` (à écrire) rouge, toutes les catégories `FAILED`
- [x] 1.2 Écrire le test « courant et archive tiennent chacun, pas ensemble » — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : rouge avant 2.1

## 2. La lecture de l'archive (`morpheus-provider-openspec`)

- [x] 2.1 Ouvrir une seconde session pour l'archive et lire chaque changement archivé dans un tampon à lui — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : 1.1 et 1.2 verts ; `OpenSpecArchivedChangesTest` vert sans édition
- [x] 2.2 Choisir les répertoires archivés du plus récent au plus ancien, sans dépendre de l'ordre du système de fichiers, parcours borné — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : test « plus de répertoires que la borne de fichiers », deux ordres d'énumération, même résultat
- [x] 2.3 Séparer la borne par document (saut) de la borne cumulative (arrêt) et rendre `ARCHIVES` en `PARTIAL` sans `INVALID_SOURCE` — exigence : `provider-ingestion-budget` › The archive is read under a budget of its own ; vérification : scénarios « ne tient pas » et « document trop grand », avec l'assertion positive que les archives voisines sont lues
- [x] 2.4 Tenir qu'une archive mal formée dans la fenêtre refuse toujours — exigence : `historical-change-reading` › Un changement archivé est publié comme historique ; vérification : `OpenSpecArchivedChangesTest#anArchivedChangeThatCannotBeReadRefusesThePublicationAndNamesItsFile` vert sans édition
- [x] 2.5 Compléter `OpenSpecEvidenceBudgetQualificationTest` : le corpus au-delà de la borne l'est par son contenu courant — exigence : `provider-ingestion-budget` › The default evidence budget is qualified on measured corpora ; vérification : le test, et `RepositorySpecificationCorpusFitsTheDefaultBudgetTest`

## 3. L'avertissement à mi-borne

- [x] 3.1 Faire dire à `ProviderIngestionBudget.Session` les bornes consommées à plus de moitié et émettre `INGESTION_BUDGET_HALF_USED` dans les providers OpenSpec, Structured Markdown et synthétique — exigence : `provider-ingestion-budget` › A budget session past half of a bound SHALL be announced before it is exhausted ; vérification : `ProviderIngestionBudgetTest` complété (moitié exacte : rien ; une unité de plus : un avertissement)
- [x] 3.2 Ajouter le code à l'énumération de `docs/developer/reference/openapi/morpheus-v1.yaml` — vérification : suite `morpheus-architecture-tests`

## 4. Le décompte, du contenu au store

- [x] 4.1 Ajouter `archivedChangesLeftOut` à `NormalizedProjectContent` et `SnapshotBusinessContent`, sans second constructeur, chaque appelant passant sa valeur ; vérifier les constructeurs dans `morpheus-application`, `morpheus-provider-*`, `morpheus-store-sqlite`, `morpheus-store-memory`, `morpheus-mcp` et `morpheus-architecture-tests` — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : un test par copie interne (`ProjectContentIngestion`, `MultiProviderCompositionService`, `withoutArchivedChanges`)
- [x] 4.2 Écrire la migration suivante, la lecture et l'écriture dans les deux stores — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : `SnapshotBusinessContentPersistenceTest` complété, mémoire et SQLite, base rouverte

## 5. Les surfaces

- [x] 5.1 Porter le décompte dans `ProjectSynchronizationReceipt`, publié ou non, et dans ses vues CLI, MCP et HTTP ; vérifier ses constructeurs dans `morpheus-application` — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : `ProjectSynchronizationTest` (une lecture de store de plus, à justifier dans la PR) et `SyncReceiptSaysWhatRanOnEverySurfaceTest`
- [x] 5.2 Rendre le décompte dans la liste filtrée par `archived` et dans le refus d'un changement introuvable — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : `TruncatedHistoryIsSaidOnEverySurfaceTest` (à écrire), CLI, MCP et HTTP, et l'absence du champ sans filtre
- [x] 5.3 Mettre à jour ensemble `SyncResult` et la route des changements dans l'OpenAPI, les notes `project.sync` et `change.list` du manifeste, les transcriptions CLI et MCP — vérification : `PublicPayloadConvergenceTest`, `CliCommandTranscriptTest`, `McpToolTranscriptTest`

## 6. Identité et documentation

- [x] 6.1 Écrire le test « sortie puis retour dans la fenêtre » sur une base SQLite réelle — exigence : `historical-change-reading` › Un changement archivé garde son identité hors de la fenêtre lue ; vérification : même identifiant de changement, premier snapshot inchangé
- [x] 6.2 Corriger `docs/user/CLI.md` §6 : l'archive a son budget, archiver ne réduit pas ce qui est lu d'une archive déjà grande, un remède qui réduit le contenu courant (AUD-DOC-13) — vérification : relecture contre 2.1
- [x] 6.3 Mettre à jour les deux pages durables et leurs diagrammes, `docs/developer/OPENSPEC_PROVIDER.md` et le guide de mise à niveau (rupture du schéma fermé comprise) — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus
- [x] 6.4 Passer `ProviderSdk.API_VERSION` à 2, accorder le plugin de référence, le résumé des validateurs M22, `docs/developer/PROVIDER_SDK.md` et le guide de mise à niveau — vérification : `ProviderPluginDiscoveryTest#aPluginBuiltForTheFirstSdkApiIsRefusedByNameBeforeAnyOfItIsLoaded`
- [x] 6.5 Rendre le décompte par `composition sync` et l'état de composition, et refuser `constraints evaluate` sur un changement qu'un historique tronqué n'a pas — exigence : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit ; vérification : `TruncatedHistoryIsSaidOnEverySurfaceTest`

## 7. Vérification d'ensemble

- [x] 7.1 Lancer `openspec validate give-the-archive-its-own-ingestion-budget --strict` — vérification : aucun avertissement
- [x] 7.2 Compléter la matrice de traçabilité des deux pages durables — vérification : chaque scénario a une preuve ou « preuve manquante »
- [x] 7.3 Vérifier que chaque vue a sa destination durable — vérification : relecture de la table des vues
- [x] 7.4 Synchroniser ce dépôt avec le binaire construit, dans une base temporaire — vérification : `published=true`, décompte et avertissements relevés
- [x] 7.10 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite, avant les autres changements qui étendent le reçu de synchronisation.
- Après l'archivage, relire les deux specs principales et leurs pages durables.
