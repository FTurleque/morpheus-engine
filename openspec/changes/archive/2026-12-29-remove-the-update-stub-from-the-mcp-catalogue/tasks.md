# Tâches : retirer du catalogue MCP l'outil de mise à jour qui ne fait que refuser

## Précisions de réalisation

- Garder `assertNoneDeclared()`.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Test qui échoue d'abord

- [x] 1.1 Écrire `McpDeclaresNoUpdateDiscoveryToolTest` dans `morpheus-architecture-tests` (paquet de test `com.morpheus.mcp`), sur le
  parcours de `ProviderPluginToolDeclarations` rendu paramétrable — exigence : Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour ; vérification : le test échoue sur le code actuel
  en nommant `MorpheusProductMcpTools`
- [x] 1.2 Ajouter la violation plantée et le parcours vide refusé — exigence : la même ; vérification : les deux cas passent, et
  `McpDeclaresNoProviderPluginToolTest` garde ses assertions
- [x] 1.3 Ajouter à `MorpheusMcpToolProfileStdioIntegrationTest` l'appel de l'ancien nom, suivi d'un appel servi — exigence : la même ;
  vérification : échoue avant le retrait, passe après

## 2. Retrait

- [x] 2.1 Retirer `check_product_update` de `MorpheusProductMcpTools`, sans alias — exigence : la même ; vérification : 1.1 et 1.3 passent
- [x] 2.2 Mettre `EXPLICITLY_NOT_EXPOSED` et sa raison en colonne `mcp` de `product.update-discovery` — exigence : la même ;
  vérification : `PublicSurfaceManifestCoversEveryServedToolTest`
- [x] 2.3 Adapter `ProductionIntegrityContractTest#publicSurfaceManifestIsCompleteExplicitAndBackedByAdapters`,
  `GrowingCollectionToolsArePageableTest`, `MorpheusProductMcpToolsTest`, `catalogue.txt` et `tool-schemas.txt` — exigence : la même ;
  vérification : l'assertion du manifeste porte la sentinelle, aucune assertion n'est supprimée sans son équivalent négatif

## 3. Documentation

- [x] 3.1 Mettre à jour `PUBLIC_SURFACES.md` et `PRODUCT_INTEGRITY.md` — exigence : la même ; vérification : aucune page courante ne
  propose l'outil (`git grep check_product_update`, relevés datés exceptés)
- [x] 3.2 Mettre à jour `mcp-tool-profile.md` et `record-construction.md` — exigence : la même ; vérification : même recherche
- [x] 3.3 Retirer l'exemple de `.claude/rules/code-style.md` en gardant la règle — exigence : la même ; vérification :
  `AiConfigurationLoadingTest`
- [x] 3.4 Retirer l'amélioration de `ROADMAP.md` et annoncer la rupture dans les notes de la version qui le portera — exigence : la
  même ; vérification : relecture
- [x] 3.5 Reporter l'exigence, sa matrice et les deux vues dans `public-surface-convergence.md` — exigence : la même ; vérification :
  diagrammes rendus

## 4. Vérification finale

- [x] 4.1 `openspec validate remove-the-update-stub-from-the-mcp-catalogue --strict`
- [x] 4.4 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris ; relevé du 2026-12-29 sous Windows, sur l'arbre commité propre, sans `CoverageQualityGateTest` ni `ProviderPluginPlatformContractTest` que seul `verify` peut prouver : `BUILD SUCCESS`, 6 502 tests, 0 échec, 29 sautés

## Workflow follow-up

- Archiver avant `say-what-the-core-tool-profile-leaves-out`
