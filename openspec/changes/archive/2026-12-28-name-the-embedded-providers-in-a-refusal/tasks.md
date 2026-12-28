# Tâches : nommer les providers embarqués quand celui du projet ne l'est pas

## Précisions de réalisation

- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Tests qui échouent d'abord

- [x] 1.1 Compléter `PublishableProviderCatalogTest` : liste ordonnée, puis `none` pour un catalogue vide — exigence : A refusal of a provider the launcher does not package SHALL name the packaged providers ;
  vérification : les deux cas échouent sur le message actuel
- [x] 1.2 Adapter `RegisteredProjectWriteCapabilityResolverTest` au texte attendu — exigence : la même ; vérification : échoue
- [x] 1.3 Ajouter à `MorpheusProjectSyncDisclosureTest` et aux tests de l'outil `sync_project` un projet au provider non embarqué —
  exigence : la même ; vérification : liste présente, racine du projet absente du message, statut `409` inchangé

## 2. Implémentation

- [x] 2.1 Déplacer la mise en texte de `ProjectRegistration` vers `PublishableProviderCatalog` et l'utiliser aux trois endroits —
  exigence : la même ; vérification : 1.1 à 1.3 passent, le message d'enregistrement est identique (`ProjectRegistrationTest`, complété pour le comparer en entier)

## 3. Documentation

- [x] 3.1 Reporter exigence, matrice et vues dans `project-provider-binding.md` ; relire `mcp-project-bootstrap.md` et
  `mcp-quality-and-analysis.md` — exigence : la même ; vérification : diagrammes rendus, pages conformes au message

## 4. Vérification finale

- [x] 4.1 `openspec validate name-the-embedded-providers-in-a-refusal --strict`
- [x] 4.4 Lancer les tests des modules touchés, puis ceux de tous les modules et les règles d'architecture — vérification :
  décomptes de tests, sautés compris. Relevé du 2026-12-28, sur `fb4892e66` et ce changement :
  - tests ciblés des quatre modules touchés : `BUILD SUCCESS`, 99 tests, 1 sauté ;
  - `./mvnw test -pl morpheus-architecture-tests -am "-Dtest=!CoverageQualityGateTest,!ProviderPluginPlatformContractTest"`,
    première exécution : `BUILD FAILURE` dans `morpheus-api`, sur `SchedulerAvailabilityUnderSqliteWaitTest` et
    `MorpheusRemoteProxyResponseBudgetTest`, deux tests de délai que ce changement ne touche pas ; les modules suivants
    n'ont pas tourné ;
  - la même commande avec `-Dmaven.test.failure.ignore=true`, qui rend toujours `BUILD SUCCESS` : 6 247 tests, 23 sautés,
    un échec, `M19PerformanceGate`, mesure de performance lancée sans le tas borné de son validateur ;
  - non lancés : `CoverageQualityGateTest` et `ProviderPluginPlatformContractTest`, qui lisent des sorties de `verify`. La
    suite complète de la campagne les prouve, et rejoue l'ensemble.

## Workflow follow-up

- Aucun ordre imposé envers un autre change
