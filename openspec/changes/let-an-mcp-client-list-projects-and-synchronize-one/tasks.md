# Tâches : laisser un client MCP lister les projets et en synchroniser un

## 1. Préalables

- [x] 1.1 Vérifier que `synchronize-a-project-through-one-application-use-case` est livré — preuve : `com.morpheus.application.sync.ProjectSynchronization` sur la branche
- [x] 1.2 Relire les réponses du mainteneur (confirmation, durée, pagination) — preuve : `design.md`, Questions ouvertes
- [x] 1.3 Vérifier qu'ADR-0193 est accepté et que rien ne cite plus DATA-0144 (archivé) comme en vigueur — preuve : hors de `docs/project/`, seuls ADR-0193, qui le remplace, et ce changement, qui le dit archivé, le citent ; `AdrIndexCoherenceTest`, `AdrSourceCitationTest` et `OpenSpecDecisionRecordCitationTest` verts (19 tests)

## 2. `list_projects`

- [x] 2.1 Écrire les tests de `list_projects` (deux projets, base vide, argument inconnu) — exigence : `mcp-project-bootstrap` › Le serveur MCP liste les projets enregistrés ; preuve : `MorpheusProjectMcpToolsTest` (17 tests avec `sync_project`), rouge puis vert ; `McpFailureContractTest`
- [x] 2.2 Donner à la forme publique d'un projet son propriétaire dans `PublicPayloads` et la faire utiliser par `MorpheusProjectCli` et l'API (D2) — preuve : `PublicPayloads.project` (CLI et MCP) et `projectWithoutLocation` (API) ; aucun `ProjectView` en production ; `CliCommandTranscriptTest` (72) et tests d'API verts sans modification
- [x] 2.3 Écrire `MorpheusProjectMcpTools` avec `list_projects`, l'assembler dans `MorpheusMcpServer#toolSpecifications`, renseigner la ligne `project.list` du manifeste — preuve : 2.1 vert ; `PublicSurfaceManifestCoversEveryServedToolTest` et `ServedToolsAreClaimedOnceTest` verts
- [x] 2.4 Comparer `list_projects` et `projects list --json` sur une même base — exigence : `mcp-project-bootstrap` › Le serveur MCP liste les projets enregistrés ; preuve : `RegisteredProjectsAreListedAlikeByTheCliAndMcpTest`

## 3. `sync_project`

- [x] 3.1 Écrire les tests de `sync_project` (réussite, projet inconnu, lecture refusée avec `ACTIVE` conservé) — exigence : `mcp-project-bootstrap` › Le serveur MCP synchronise un projet enregistré sur demande explicite ; preuve : `MorpheusProjectMcpToolsTest`, rouge puis vert
- [x] 3.2 Faire remettre le `PublishableProviderCatalog` au serveur MCP par `MorpheusMain` — preuve : `TransportsReadAProjectThroughTheProviderPortTest` et `AdapterCompositionRootArchitectureTest` verts
- [x] 3.3 Servir `sync_project` par le cas d'usage, renseigner la ligne `project.sync` du manifeste — preuve : 3.1 vert ; `SyncReceiptSaysWhatRanOnEverySurfaceTest` étendu à MCP
- [x] 3.4 Étendre le test du manifeste : la colonne MCP de `project.register` reste un sentinelle, assertion positive sur l'existence de la ligne comprise — exigence : `mcp-project-bootstrap` › Le serveur MCP n'enregistre aucun projet ; preuve : `PublicSurfaceManifestCoversEveryServedToolTest#noServedToolRegistersAProject`, vu en échec sur un outil `register_project` planté puis retiré
- [x] 3.5 Corriger le Javadoc « read-only » de `MorpheusMcpToolCatalog` (écart constaté) — preuve : relecture
- [x] 3.6 Créer la page durable `mcp-project-bootstrap.md`, y reporter les vues dessinées (celle des cas d'utilisation est dans arc42 §6.3) ; mettre à jour `docs/developer/MCP.md`, arc42 §6.3 et `docs/user/MCP_CLIENTS.md` — preuve : `RepositoryDocumentationCoherenceTest` et `UserDocumentationSpeaksOfTheInstalledProductTest` verts, diagrammes rendus par `mermaid-cli` et relus
- [x] 3.7 Nommer `list_projects` et `sync_project` dans `MorpheusMcpServer.INSTRUCTIONS`, à la place de la phrase qui renvoie à `morpheus projects list`, et `list_projects` dans la description du paramètre `projectId` (`SharedToolProperties`) ; ajouter les deux outils au relevé `transcripts/tool-schemas.txt` ; retirer l'écart correspondant de `mcp-catalogue-self-description.md` — preuve : `ServedCatalogueDescribesItselfTest`, `MorpheusMcpServerSelfDescriptionTest` et `ServedToolSchemasTest` verts

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate let-an-mcp-client-list-projects-and-synchronize-one --strict` — preuve : « is valid », aucun avertissement (2026-12-26)
- [x] 4.2 Compléter la matrice de traçabilité de la page durable — preuve : chaque exigence y a ses tests
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests — preuve : 2026-12-26, arbre propre sur `e06088f73`, lancé par le validateur M28 : 6230 tests sous Windows et 6230 sous Linux, 0 échec, 22 sautés sous Windows, 1344 d'architecture
- [x] 4.4 Lancer `archgate check` — preuve : clone LF de `3b8cd3357`, `pass: true`, 14 règles sur 14, aucun avertissement (2026-12-26)
- [x] 4.5 Lancer le validateur M28 sur Windows (`scripts/validate.cmd m28`) — vérification : relevé lu dans `validation-output/` — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, `installer=False`
- [x] 4.6 Lancer `bash scripts/validate-m28.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, clone LF dans WSL, retiré ensuite
- [x] 4.7 Rejouer par un script, sur une base jetable et les classes compilées de la branche, la séquence d'un client MCP STDIO contre ce dépôt : `list_projects`, `sync_project`, `find_requirements` — preuve : transcription et durées (première synchronisation : 19,8 s) dans la page durable ; le jar construit n'a pas été essayé

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
