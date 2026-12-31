# Tâches : ouvrir la version 1.2.6

## Précisions de réalisation

- Prendre pour modèle le commit `2a44a5fdd`, qui a ouvert la 1.2.5.
- Aucun `git worktree add` hors du dépôt : la CLI de `v1.2.5` se construit dans un clone temporaire sous WSL, supprimé ensuite.
- La base est écrite par la CLI du tag, jamais par celle de l'arbre.
- La suite complète, les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne.

## 1. La version

- [x] 1.1 Passer le réacteur, `ci.yml`, `scripts/validate-m21.*`, `scripts/validate-d2.*` et les tests qui nomment la version à 1.2.6 — vérification : `D2RepositoryHardeningArchitectureTest`, `ProductReleaseContractTest`, `ProviderPluginCompatibilityTest`
- [x] 1.2 Accorder les mentions de la version courante des pages de gouvernance — vérification : `GovernanceSurfaceCoherenceTest`, `RepositoryDocumentationCoherenceTest`
- [x] 1.3 Créer `docs/user/UPGRADE_1_2_6.md`, l'indexer et accorder les renvois des guides précédents — vérification : `UpgradeGuideCoherenceTest`

## 2. Le niveau publié

- [x] 2.1 Déclarer `1.2.5=29` dans `released-schema-levels.properties` — vérification : `ReleasedSchemaLevelsDeclarationTest`
- [x] 2.2 Produire `published-databases/level-29/` et sa `provenance.properties`, compléter la table et la date du README — vérification : `ReleasedSchemaUpgradeTest`

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate open-the-next-product-version --strict` — vérification : aucun avertissement
- [x] 3.2 Lancer les tests du store SQLite et du SDK provider, puis tous les modules et les règles d'architecture : `./mvnw test -pl morpheus-architecture-tests -am "-Dtest=!CoverageQualityGateTest,!ProviderPluginPlatformContractTest,!M19PerformanceGate" -Dsurefire.failIfNoSpecifiedTests=false`. Les deux premières classes lisent des rapports et un JAR que seul `verify` produit : la suite complète de la campagne les prouve. `M19PerformanceGate` exige un tas borné et se lance par `validate-m19` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
  - Preuve du 2026-12-28, sur l'arbre du change avant son commit (base `fb4892e66`) : store SQLite 350 tests dont 1 sauté, SDK provider 99 ; première exécution d'ensemble : 6 246 tests, 23 sautés, 3 échecs. Deux venaient des expressions de version de `dependency-check-suppressions.xml`, corrigées ; le troisième est `M19PerformanceGate`, lancé sans son tas borné. Paquet `com.morpheus.architecture` relancé après correction : 1 282 tests, 0 échec, 0 sauté, `BUILD SUCCESS`. Les autres modules n'ont pas été relancés

## Workflow follow-up

- Appliquer avant tout changement qui écrit une note de version ou une migration.
- Archiver le changement après la revue.
