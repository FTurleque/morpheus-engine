# Tâches : paginer les références d'un portfolio dans le store

Prérequis : le changement `budget-orchestration-quality-policy-and-portfolio-reads` (`AUD-PRF-30`) a déclaré et mesuré
le budget de la page de références d'un portfolio sur le code non corrigé ; le sprint 5 de l'audit du 17/11/2026
(`AUD-PRF-21` à `AUD-PRF-26`) est appliqué, il modifie les mêmes fichiers de `morpheus-store-sqlite`.

## 1. Décision du mainteneur

- [x] 1.1 Trancher D1 de design.md (ordre d'identité partout, recommandé ; ordre sémantique avec clé persistée ; ordre
  propre à chaque portée) — vérification : décision consignée dans design.md ; si l'ordre retenu n'est pas l'ordre
  d'identité, la spec delta (`portfolio-reference-reads` › Une page de références suit un ordre déclaré et total) et
  les tâches 3.x sont révisées avant toute autre tâche
  - Preuve (18/12/2026) : décision du mainteneur : ordre d'identité partout, consignée dans design.md (D1).

## 2. Reproduction

- [x] 2.1 Écrire dans `PortfolioQueryServiceTest` les tests de coût : un double de store qui refuse `listReferences`,
  pour la page de portfolio, la page de projet et la vue d'ensemble (tests à écrire) — exigences :
  `portfolio-reference-reads` › Une page de références d'un portfolio est découpée par le store ;
  `portfolio-reference-reads` › Le compte et les conflits d'un portfolio sont calculés par le store ; vérification :
  ne compilent pas, ou échouent, avant 3.2
  - Preuve (18/12/2026) : quatre tests de coût ajoutés à `PortfolioQueryServiceTest` ; rouges avant 3.2 (le module de test ne compilait pas : `countReferences` du double absent du port), verts ensuite.
- [x] 2.2 Compléter `PortfolioRegistryServiceTest` (observation identique avec un double qui refuse `listReferences` ;
  observation d'une autre preuve) — exigence : `portfolio-reference-reads` › Un ajout de référence se dédoublonne par
  une recherche ciblée ; vérification : rouge avant 3.3
  - Preuve (18/12/2026) : deux tests ajoutés à `PortfolioRegistryServiceTest` ; rouges avant 3.3 (même cause), verts ensuite.
- [x] 2.3 Compléter `QuerySourceBudgetTest` d'un cas qui relève la limite demandée au store pour les références —
  exigence : `portfolio-reference-reads` › La requête de portée portfolio sur les références lit au plus son budget plus
  une ligne ; vérification : rouge avant 3.4
  - Preuve (18/12/2026) : `QuerySourceBudgetTest#portfolioReferencesAreReadForNoMoreThanTheBudgetPlusOneRow` ; le double ne relevait aucune limite avant 3.4, vert ensuite.
- [x] 2.4 Écrire le test de parité des deux stores (types d'entité et relations préfixes les uns des autres, un conflit,
  dernière page partielle, pages bout à bout, décalage au-delà du total), à côté de `PortfolioPersistenceParityTest`
  (test à écrire) — exigences : `portfolio-reference-reads` › Chaque store livré répond identiquement aux lectures de
  références ; `portfolio-reference-reads` › Une page de références suit un ordre déclaré et total ; vérification : ne
  compile pas avant 3.1
  - Preuve (18/12/2026) : `PortfolioReferenceReadParityTest` (sept méthodes, sous `m23`) ; ne compilait pas avant 3.1, vert ensuite. Les lectures sont aussi testées dans leur propre module (`MemoryPortfolioStoreTest`, `SqlitePortfolioStorePersistenceTest`) pour ne pas augmenter le crédit emprunté.

## 3. Correctif

- [x] 3.1 Ajouter les lectures au port `PortfolioStore` et les implémenter dans `MemoryPortfolioStore` et
  `SqlitePortfolioStore` (requêtes en constantes nommées), compléter les doubles de test de `morpheus-application` (D2,
  D3, D4, D5) — exigence : `portfolio-reference-reads` › Chaque store livré répond identiquement aux lectures de
  références ; vérification : 2.4 vert
  - Preuve (18/12/2026) : cinq lectures au port, deux stores, quatre doubles de `morpheus-application` ; `PortfolioReferenceReadParityTest` vert.
- [x] 3.2 Faire passer `PortfolioQueryService` (page, page de projet, vue d'ensemble, conflits) par ces lectures —
  exigences : page découpée par le store ; compte et conflits ; vérification : 2.1 vert, `PortfolioIntelligenceContractTest`
  et les tests des routes de portfolio de `morpheus-api` verts
  - Preuve (18/12/2026) : `PortfolioQueryService` ne lit plus `listReferences` ; 2.1 vert, `PortfolioIntelligenceContractTest`, `MorpheusPortfolioApiContractTest`, `MorpheusPortfolioCliTest` et `MorpheusPortfolioMcpToolsTest` verts.
- [x] 3.3 Faire dédoublonner `PortfolioRegistryService.addReference` par la recherche ciblée (D4) — exigence :
  `portfolio-reference-reads` › Un ajout de référence se dédoublonne par une recherche ciblée ; vérification : 2.2 vert
  - Preuve (18/12/2026) : `PortfolioRegistryService.addReference` appelle `findObservation` ; 2.2 vert.
- [x] 3.4 Faire lire à `QueryExecutionService` la page de portfolio limitée à `QueryBudgets.MAX_SOURCE_ROWS + 1` (D6) —
  exigence : `portfolio-reference-reads` › La requête de portée portfolio sur les références lit au plus son budget plus
  une ligne ; vérification : 2.3 vert, `QueryExecutionContractTest` vert
  - Preuve (18/12/2026) : `QueryExecutionService` lit `referencePage(…, 0, MAX_SOURCE_ROWS + 1)` ; 2.3 et `QueryExecutionContractTest` verts.

## 4. Schéma et garde de plan

- [x] 4.1 Ajouter la migration de l'index `(portfolio_id, id)` au numéro suivant la dernière migration présente, son
  entrée dans `SqliteSchemaManager.MIGRATIONS`, l'avancée de `SUPPORTED_SCHEMA_VERSION`, et épingler son empreinte dans
  `SqliteMigrationChecksumGoldenTest` — exigence : `portfolio-reference-reads` › Une page de références d'un portfolio
  est découpée par le store ; vérification : `SqliteSchemaMigrationTest`, `SqliteIndexRedundancyTest`,
  `ReleasedSchemaUpgradeTest` verts
  - Preuve (18/12/2026) : V026 `idx_portfolio_reference_order`, `SUPPORTED_SCHEMA_VERSION` à 26, empreinte épinglée ; suites complètes de `morpheus-store-sqlite` vertes (dont `SqliteSchemaMigrationTest`, `SqliteIndexRedundancyTest`, `ReleasedSchemaUpgradeTest`).
- [x] 4.2 Ajouter à `SqliteQueryPlanGuardTest.GUARDED` la page de portfolio et le compte (servis), la page de projet
  (tri excusé avec sa raison), les conflits et la recherche de dédoublonnage — exigence : même exigence, scénario « Le
  plan de la page SQLite » ; vérification : garde verte, et échec nommé quand l'index ajouté est retiré d'une base de
  test (violation plantée consignée dans la PR, puis retirée)
  - Preuve (18/12/2026) : cinq entrées `portfolio-references.*` dans `GUARDED` (page et compte servis par l'index ; page de projet, conflits et recherche avec leur excuse) ; violation plantée (colonnes de l'index d'ordre changées) : échec nommé « portfolio-references.page: USE TEMP B-TREE FOR ORDER BY », puis retirée.

## 5. Contrats et documentation durable

- [x] 5.1 Ajouter à l'opération `listPortfolioReferences` de `docs/developer/reference/openapi/morpheus-v1-portfolio-m23.yaml`
  la description de l'ordre retenu (justification de gouvernance dans la PR) — exigence :
  `portfolio-reference-reads` › Une page de références suit un ordre déclaré et total ; vérification :
  `PublicHttpRouteConvergenceTest` vert, aucun paramètre ni borne modifiés
  - Preuve (18/12/2026) : description ajoutée à `listPortfolioReferences` (ordre des identités, même en portée projet) ; `PublicHttpRouteConvergenceTest` vert, aucun paramètre ni borne modifiés. L'OpenAPI remote ne décrit pas le `GET`.
- [x] 5.2 Ajouter la migration et le schéma atteint au guide de mise à niveau le plus récent de `docs/user/` —
  exigence : `schema-upgrade-guidance` › The latest upgrade guide SHALL state the schema version the code supports ;
  vérification : `UpgradeGuideCoherenceTest`, `UserDocumentationSpeaksOfTheInstalledProductTest`
  - Preuve (18/12/2026) : `UPGRADE_1_2_2.md` (V026, schéma atteint, changement d'ordre), `docs/user/README.md`, notes de version 1.2.2 et `PORTFOLIOS.md` ; `UpgradeGuideCoherenceTest` et `UserDocumentationSpeaksOfTheInstalledProductTest` verts.
- [x] 5.3 Créer `docs/developer/specifications/portfolio-reference-reads.md` selon le gabarit de
  `docs/developer/specifications/README.md` (exigences, diagrammes de design.md, écarts, traçabilité) et l'indexer dans
  la section « Persistance SQLite et stores » du README — vérification : `RepositoryDocumentationCoherenceTest`
  - Preuve (18/12/2026) : page créée et indexée ; `RepositoryDocumentationCoherenceTest` vert ; diagrammes repris de design.md, non rendus sur ce poste.

## 6. Vérification d'ensemble

- [x] 6.1 Lancer `openspec validate page-portfolio-references-in-the-store --strict` — vérification : aucun
  avertissement
  - Preuve (18/12/2026) : `openspec validate page-portfolio-references-in-the-store --strict` : valide.
- [x] 6.2 Compléter la matrice de traçabilité de la page durable (exigence → scénario → D1 à D6 → tâche → test) —
  vérification : chaque scénario a sa preuve
  - Preuve (18/12/2026) : matrice de la page durable, une preuve par scénario.
- [x] 6.3 Lancer `./mvnw clean verify` puis `scripts\validate.cmd m19` (budget de la page de références déclaré par `AUD-PRF-30`) — vérification : vert ; budget M19 tenu sur les deux plateformes ; comptes d'exécution non inférieurs aux clés de `config/m21-quality-ratchets.properties`
  Preuve : `scripts/validate-m21.ps1 -Version 1.2.2` à `c568de95`, soit un `clean verify` de tout le réacteur, vert (Windows) : 3988 exécutions déclarées pour 3801, 1882 générées pour 1872, 1240 d'architecture pour 1141, couverture agrégée 0,934785 en lignes et 0,820421 en branches ; couverture du diff 95,24 % en lignes et 86,36 % en branches. `scripts\validate.cmd m19` : 9 gates de performance sur 10 verts ; le dixième, `M19PortfolioPerformanceGate`, affirmait l'ancien ordre sémantique de la page et passe depuis qu'il affirme l'ordre d'identité décidé : page de 25 000 références à p95 2 ms pour un budget de 1 000 ms. Jambe Linux : celle de la CI.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire `openspec/specs/portfolio-reference-reads/spec.md` et sa page durable ; annoncer le
  changement d'ordre des deux portées dans les notes de la version qui le porte.
