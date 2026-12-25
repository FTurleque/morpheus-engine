# Tâches : laisser un client MCP lister les projets et en synchroniser un

## 1. Préalables

- [ ] 1.1 Vérifier que `synchronize-a-project-through-one-application-use-case` est livré — vérification : `ProjectSynchronization` existe sur la branche de base
- [ ] 1.2 Trancher avec le mainteneur les deux questions ouvertes de la proposition (confirmation, borne de durée) — vérification : décisions écrites dans `design.md` avant le groupe 3
- [ ] 1.3 Proposer l'ADR consolidé qui remplace DATA-0144 (D4), sans le déclarer accepté — vérification : fichier d'ADR au gabarit, `AdrSourceCitationTest` vert ; acceptation par le mainteneur

## 2. `list_projects`

- [ ] 2.1 Écrire les tests de `list_projects` (deux projets, base vide, argument inconnu) — exigence : `mcp-project-bootstrap` › Le serveur MCP liste les projets enregistrés ; vérification : tests à écrire dans `morpheus-mcp`, rouges avant 2.3 (même nature que `MorpheusMcpToolCatalogTest`)
- [ ] 2.2 Donner à la forme publique d'un projet son propriétaire dans `PublicPayloads` et la faire utiliser par `MorpheusProjectCli` et l'API (D2) — vérification : recherche sur les constructeurs de `ProjectView` ; transcriptions CLI et tests d'API inchangés
- [ ] 2.3 Écrire `MorpheusProjectMcpTools` avec `list_projects`, l'assembler dans `MorpheusMcpServer#toolSpecifications`, renseigner la ligne `project.list` du manifeste — vérification : 2.1 passe ; `PublicSurfaceManifestCoversEveryServedToolTest` et `ServedToolsAreClaimedOnceTest` verts
- [ ] 2.4 Comparer `list_projects` et `projects list --json` sur une même base — exigence : `mcp-project-bootstrap` › Le serveur MCP liste les projets enregistrés ; vérification : test à écrire dans `morpheus-architecture-tests`

## 3. `sync_project`

- [ ] 3.1 Écrire les tests de `sync_project` (réussite, projet inconnu, lecture refusée avec `ACTIVE` conservé) — exigence : `mcp-project-bootstrap` › Le serveur MCP synchronise un projet enregistré sur demande explicite ; vérification : tests à écrire dans `morpheus-mcp`, rouges avant 3.3
- [ ] 3.2 Faire remettre le `PublishableProviderCatalog` au serveur MCP par `MorpheusMain` — vérification : `project-ingestion-port` › No transport class SHALL construct a specification provider reste vert
- [ ] 3.3 Servir `sync_project` par le cas d'usage, renseigner la ligne `project.sync` du manifeste — vérification : 3.1 passe ; `SyncReceiptSaysWhatRanOnEverySurfaceTest` étendu à MCP
- [ ] 3.4 Étendre le test du manifeste : la colonne MCP de `project.register` reste un sentinelle, assertion positive sur l'existence de la ligne comprise — exigence : `mcp-project-bootstrap` › Le serveur MCP n'enregistre aucun projet ; vérification : outil planté vu en échec puis retiré
- [ ] 3.5 Corriger le Javadoc « read-only » de `MorpheusMcpToolCatalog` (écart constaté) — vérification : relecture
- [ ] 3.6 Créer la page durable `mcp-project-bootstrap.md`, y reporter les trois vues dessinées ; mettre à jour `docs/developer/MCP.md`, arc42 §6.3 et `docs/user/MCP_CLIENTS.md` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate let-an-mcp-client-list-projects-and-synchronize-one --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque exigence a sa preuve
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 4.5 Lancer le validateur M28 sur Windows (`scripts/validate.cmd m28`) — vérification : relevé lu dans `validation-output/`
- [ ] 4.6 Lancer le validateur M28 sur Linux (`bash scripts/validate-m28.sh`) — vérification : relevé lu dans `validation-output/`
- [ ] 4.7 Rejouer à la main, sur le dépôt MORPHEUS, la séquence d'un client : `list_projects`, `sync_project`, `find_requirements` — vérification : transcription consignée par le mainteneur

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
