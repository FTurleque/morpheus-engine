# Tâches : retirer l'outil MCP de plugins provider que rien ne sert

## 1. Décision du mainteneur

- [x] 1.1 Trancher D4 de design.md : clarification de `BE-0102` §3 et de `SEC-0129` (archivé) (proposée) ou ADR consolidé qui
  remplace `BE-0102` — vérification : décision consignée dans la PR ; aucun ADR déclaré accepté par l'agent
  Décision du mainteneur : `BE-0102` clarifié (§3 retiré) ; la phrase de contexte et la ligne de conformité de
  `SEC-0129` (archivé) sont reprises dans l'ADR consolidé qui la remplace (AUD-ARC-26 et AUD-ARC-30), sans double édition.

## 2. Contrôle d'abord, puis retrait

- [x] 2.1 Écrire le contrôle textuel de D2 (sources principales de `morpheus-mcp`, littéraux `discover_provider_plugins`
  et `probe_provider_plugin`, au moins une source lue) — exigence : `public-surface-convergence` › Le module MCP NE DOIT
  déclarer aucun outil de plugin provider ; vérification : le test est rouge sur l'arbre courant (la classe déclare
  `discover_provider_plugins`) et nomme `MorpheusProviderPluginMcpTools.java` ; justification de PR (test
  d'architecture ajouté)
  Fait : `McpDeclaresNoProviderPluginToolTest` rouge sur l'arbre courant (source `MorpheusProviderPluginMcpTools.java`
  nommée pour les deux noms d'outil), vert après le retrait.
- [x] 2.2 Retirer `MorpheusProviderPluginMcpTools`, son appel dans `MorpheusMcpServer`, la dépendance
  `morpheus-provider-sdk` de `morpheus-mcp/pom.xml`, `MorpheusProviderPluginMcpToolsTest` et
  `MorpheusProviderPluginMcpExposureTest`, la ligne `ProviderPlugin` de `McpStoreFailureInjectionTest` et les
  mentions des Javadoc de `GrowingCollectionToolsArePageableTest` et `McpToolFailure` — vérification : le test de 2.1
  passe ; `./mvnw -pl morpheus-mcp -am verify` vert ; `./mvnw dependency:analyze` sans avertissement
  Preuve (`313be060`) : `scripts/validate-m21.ps1 -Version 1.2.2` (un `clean verify` de tout le réacteur, build portable et smokes compris) puis `scripts/validate-m22.ps1 -Version 1.2.2`, verts ; 3863 exécutions déclarées, 1882 générées, 1187 d'architecture ; couverture du diff 83,33 % en lignes et 75 % en branches.
- [x] 2.3 Remplacer dans `ProviderPluginPlatformContractTest` et `ProviderPluginTrustBoundaryContractTest` les
  assertions qui lisaient la classe par l'appel au contrôle de 2.1 ; retirer de `AuditRemediationContractTest` et de
  `SilentCatchArchitectureTest` les volets dont la classe était le sujet ; réécrire la Javadoc de
  `PublicSurfaceManifestCoversEveryServedToolTest` — exigence : idem ; vérification :
  `./mvnw test -pl morpheus-architecture-tests` vert ; comptes de `testsMinimum` et `architectureTestsMinimum`
  (`config/m21-quality-ratchets.properties`) non baissés, une méthode retirée étant compensée ; justification de PR
  (tests d'architecture modifiés)
  Preuve (`313be060`) : `scripts/validate-m21.ps1 -Version 1.2.2` (un `clean verify` de tout le réacteur, build portable et smokes compris) puis `scripts/validate-m22.ps1 -Version 1.2.2`, verts ; 3863 exécutions déclarées, 1882 générées, 1187 d'architecture ; couverture du diff 83,33 % en lignes et 75 % en branches.
- [x] 2.4 Retirer `com/morpheus/mcp/MorpheusProviderPluginMcpTools.class` des entrées exigées de
  `distribution/build-portable.ps1` et `distribution/build-portable.sh` — vérification : `GateReachabilityArchitectureTest`
  vert ; build portable rejoué sur une plateforme, liste des classes vérifiée
  Preuve (`313be060`) : `scripts/validate-m21.ps1 -Version 1.2.2` (un `clean verify` de tout le réacteur, build portable et smokes compris) puis `scripts/validate-m22.ps1 -Version 1.2.2`, verts ; 3863 exécutions déclarées, 1882 générées, 1187 d'architecture ; couverture du diff 83,33 % en lignes et 75 % en branches.

## 3. Manifeste et documentation durable

- [x] 3.1 Réécrire la note de `provider.plugins.discover` dans `contracts/public-surfaces.tsv` (D3), colonnes
  inchangées — exigence : idem ; vérification : `ProviderPluginPlatformContractTest`,
  `PublicSurfaceManifestCoversEveryServedToolTest` verts ; justification de PR (manifeste)
- [x] 3.2 Réécrire la section MCP de `docs/user/PROVIDER_PLUGINS.md`, la phrase MCP de `docs/developer/PROVIDER_SDK.md`
  et retirer la ligne de `docs/developer/MCP.md` — vérification : `RepositoryDocumentationCoherenceTest`,
  `UserDocumentationSpeaksOfTheInstalledProductTest` verts
- [ ] 3.3 Appliquer la décision de 1.1 à `BE-0102` et `SEC-0129` (archivé) — vérification : `AdrIndexCoherenceTest`,
  `AdrBriefingBudgetTest` verts
  Non coché : `BE-0102` fait et les deux tests verts ; `SEC-0129` (archivé) reste intact, son texte étant repris dans l'ADR
  consolidé de AUD-ARC-26 / AUD-ARC-30.
- [x] 3.4 Ajouter l'exigence et sa ligne de matrice à `docs/developer/specifications/public-surface-convergence.md` —
  vérification : page relue, lien vers le test résolu

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate remove-the-unserved-provider-plugin-mcp-tool --strict` — vérification : aucun
  avertissement
- [x] 4.2 Compléter la matrice exigence → scénario → D2 → tâche 2.1 → test — vérification : chaque scénario a sa preuve
- [x] 4.3 Lancer `./mvnw clean verify` puis `./mvnw test -pl morpheus-architecture-tests -Dtest=*M22*,PublicSurfaceManifestCoversEveryServedToolTest`
  — vérification : verts ; `morpheus-architecture-tests/target/enforcement-verdict.txt` sans violation
  Preuve (`313be060`) : `scripts/validate-m21.ps1 -Version 1.2.2` (un `clean verify` de tout le réacteur, build portable et smokes compris) puis `scripts/validate-m22.ps1 -Version 1.2.2`, verts ; 3863 exécutions déclarées, 1882 générées, 1187 d'architecture ; couverture du diff 83,33 % en lignes et 75 % en branches.

## Workflow follow-up

- Appliquer ensuite `forbid-the-mcp-server-from-reaching-an-integration-or-the-plugin-host` (`AUD-ARC-29`).
- Archiver le changement après la revue, sur demande explicite.
