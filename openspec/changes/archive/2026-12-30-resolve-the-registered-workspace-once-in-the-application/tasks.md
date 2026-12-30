# Tâches : résoudre une seule fois le répertoire d'un projet enregistré

Exigences de `registered-workspace-resolution` citées par alias : **R-REFUS** = « Un répertoire de projet indisponible est un refus
d'état » ; **R-CHEMIN** = « Seule la CLI dit le chemin enregistré » ; **R-UNIQUE** = « Le répertoire d'un projet enregistré est résolu
par un seul point de l'application ». Constat servi : AUD-ARC-40.

## Précisions de réalisation

- `MorpheusProjectSyncApiServiceContractTest` (ligne 89) assère l'ancien type de refus : l'adapter en 2.3.
- `MorpheusCompositionCliTest` est dans le paquet `com.morpheus.cli.command`.
- L'admission du chemin par la politique distante passe avant le contrôle d'existence (D3) : sans elle, 409 ou 400 dirait à un client
  distant si un répertoire existe hors des racines autorisées.
- `ApiProjectWorkspace` porte l'admission, l'existence et la politique complète pour tout service HTTP qui lit un projet.
- Les notes de version sont `docs/user/UPGRADE_1_2_6.md`.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [x] 1.1 Écrire dans `MorpheusCliTest` (`morpheus-cli`) les tests à écrire « répertoire disparu » pour `sync` et `analyze-change`, et « chemin fourni inexistant » pour `projects add` — exigence : R-REFUS ; vérification : les deux premiers rouges (2 au lieu de 4), le troisième vert avant et après
- [x] 1.2 Écrire dans `MorpheusProjectSyncDisclosureTest` (`morpheus-api`) le test à écrire « répertoire disparu sous une racine autorisée » — exigence : R-REFUS ; vérification : rouge (400 au lieu de 409)
- [x] 1.3 Écrire dans `MorpheusCompositionCliTest` les tests à écrire « répertoire disparu » et « racine non locale » — exigence : R-REFUS ; vérification : rouges sur le message, code 4 inchangé

## 2. Le résolveur et ses appelants

- [x] 2.1 Créer `RegisteredWorkspace`, `RegisteredWorkspaceUnavailableException` et `SafeWorkspaceFileResolver#isExistingDirectory` (`morpheus-application`), avec `RegisteredWorkspaceTest` à écrire — exigence : R-REFUS, R-CHEMIN ; vérification : le message ne contient pas la racine, l'accesseur la rend ; `ApplicationTechnologyBoundaryArchitectureTest` vert sans édition
- [x] 2.2 Faire déléguer `ProjectWorkspace#of` et appeler celui-ci depuis `MorpheusCompositionCli#sync` ; garder `existingDirectory` pour `projects add` — exigence : R-REFUS ; vérification : 1.1 et 1.3 passent
- [x] 2.3 Faire déléguer `MorpheusProjectSyncApiService#projectWorkspace`, admission du chemin avant l'existence et politique complète des racines ensuite — exigence : R-REFUS, R-CHEMIN ; vérification : 1.2 passe ; test à écrire « hors des racines autorisées » : refus inchangé et aucune source lue
- [x] 2.4 Faire déléguer `McpProjectWorkspace#of` — exigence : R-CHEMIN ; vérification : `MorpheusProjectMcpToolsTest` et `QualityAndChangeAnalysisMcpToolsTest` verts sans édition de leurs messages

## 3. La règle

- [x] 3.1 Écrire `RegisteredWorkspaceHasOneResolverArchitectureTest` (`morpheus-architecture-tests`) avec sa liste nommée, sa violation plantée vue rouge puis retirée, l'assertion que l'ensemble examiné n'est pas vide et le refus d'une entrée devenue inutile — exigence : R-UNIQUE ; vérification : message d'échec qui nomme la classe et le remède

## 4. Documentation

- [x] 4.1 Créer et indexer `docs/developer/specifications/registered-workspace-resolution.md` avec les deux vues et la traçabilité — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus
- [x] 4.2 Mettre à jour `docs/user/CLI.md` et les notes de la version qui portera le changement (2 devient 4, 400 devient 409) — exigence : R-REFUS ; vérification : pages relues

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate resolve-the-registered-workspace-once-in-the-application --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a une preuve existante ou est marqué « preuve manquante »
- [x] 5.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris ; fait le 30/12/2026 sous Windows sur le contenu livré : `BUILD SUCCESS`, décomptes dans le compte rendu, `CoverageQualityGateTest` et `ProviderPluginPlatformContractTest` exclus

## Workflow follow-up

- Appliquer après `answer-an-absent-project-or-change-the-same-way-everywhere`, avant `serve-change-analysis-over-http`.
- Archiver sur demande explicite, puis relire la spec principale consolidée et la page durable.
