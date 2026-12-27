---
id: ARCH-0115
title: "Le runtime opérationnel est une valeur que le lanceur remet ; le parallélisme JUnit en dépend"
domain: architecture
rules: false
---

# Le runtime opérationnel est une valeur que le lanceur remet ; le parallélisme JUnit en dépend

## Context

Les compteurs, le sink et le recorder opérationnels d'un processus sont de l'état observable. Atteints par un accès
statique, ils ne montrent à un test que ce que toute la JVM a écrit : le test compare un avant et un après, ce qui ne
tient que si rien d'autre ne s'exécute, et toute exécution parallèle rend l'assertion non déterministe.

Le store SQLite pose la même question à un endroit sans instance : l'exécuteur de transactions est statique et reçoit
une `Connection` nue, depuis de nombreux stores construits en de nombreux endroits. ADR-0162 fait ouvrir une portée de
connexion (`SqliteConnectionScope`) avant les stores d'une opération : la connexion a un propriétaire, qui peut porter
le recorder.

### Critères de décision

1. Un test observe ses propres compteurs, quoi que fasse le reste de la JVM. Ce critère prime.
2. Un processus n'a qu'un jeu de compteurs.
3. Aucun constructeur de store ni aucune racine de composition ne s'élargit.

### Alternatives

- **Un paramètre sur chaque constructeur de store** — touche tous les stores et tous leurs sites de construction,
  racines nommées comprises, alors que la portée porte la même information en un seul endroit. Étudiée à l'époque
  (ADR-0115).
- **Un runtime construit par le lanceur à côté du défaut** — deux jeux de compteurs dans un processus tant qu'une
  classe reste sur le défaut. Étudiée à l'époque (ADR-0115).
- **Une remise à zéro du runtime statique entre tests** — garde l'état partagé, ajoute un ordre d'exécution à
  respecter et ne survit pas au parallélisme. Étudiée à l'époque (ADR-0115).
- **Le parallélisme JUnit partout** — refusé par les états de JVM que des tests partagent encore. Étudiée à l'époque
  (ADR-0115).

### Le câblage que la décision suppose

- **Troncs.** Le recorder descend du point d'entrée aux services, outils et commandes, puis aux routeurs
  (`UnforeseenFailureTrace.record(recorder, échec)` n'a pas d'état), au journal d'accès remote, à la readiness, au
  raisonnement, à la synchronisation, à la récupération des instantanés, au contexte augmenté, à la résolution des
  références externes et aux intégrations MINOS et NEXUS.
- **Store.** Les deux enveloppes de connexion, celle du bail et celle de la portée, portent le recorder, et
  l'exécuteur de transactions le demande à la connexion. Un store est ainsi observé par qui a ouvert la portée, et une
  connexion remplacée après un échec de nettoyage garde le recorder de sa portée. La portée compte par le même porteur
  que les compteurs de contention (`SqliteContentionMetrics`).
- **Défaut statique.** Il sert ce qui n'a pas d'ouvreur ou que personne ne construit : la connexion hors portée
  (`SqliteContentionMetrics`) ; le bail par base (`SqliteDatabaseLease`), dont la libération n'appartient à aucun
  ouvreur ; `ExternalJarIntegrity`, employé aussi par l'activateur de plugins dans la JVM du worker de sonde et par le
  service de plugins, sans runtime à lui remettre ; `OperationalSlf4jServiceProvider`, instancié par le
  `ServiceLoader` (ADR-0146). Le test qui tient la liste motive chacun.

### Le runtime et les tests

La décision porte sur le runtime : une valeur remise, pas un état du processus. Le parallélisme JUnit (point 8) en est la
conséquence pour les tests : il n'est sûr que là où plus aucun test ne lit un état partagé de la JVM. Sa configuration,
module par module, est décrite dans [BUILD_AND_TEST](../../developer/BUILD_AND_TEST.md#parallélisme-junit) ; il se coupe
sans toucher au runtime.

## Decision

**Statut : acceptée (2026-10-13).** Responsable : mainteneur du dépôt.

Le runtime opérationnel est une valeur remise par constructeur : un test n'observe que ce qu'il a construit.

1. **Valeur** : `OperationalRuntime` porte compteurs, sink, recorder et journal en fichier ; deux runtimes ne
   partagent rien.
2. **Remise** : seuls `MorpheusMain` et `MorpheusCli.main` prennent `LocalOperationalRuntime.process()`, y nomment le
   journal (ADR-0146) et le remettent aux serveurs et commandes, sans conteneur ni second runtime.
3. **Troncs** : `ApiRuntime`, `CliRuntime`, `MorpheusMcpRuntime` prennent le recorder et le descendent ; nul
   constructeur ne lit le défaut (un test passe le sien ou `OperationalRecorder.noop()`).
4. **Store** : le recorder voyage avec la connexion ; `SqliteConnectionScope.open(chemin, recorder)` et
   `SqliteOperationRuntime.open(chemin, recorder)` sont les seules ouvertures ; aucun store n'en prend.
5. **Portée** : elle compte `sqlite.scope.connection.opened`, `sqlite.scope.connection.closed` et
   `sqlite.scope.schema.checked` sur ce recorder, sans compteur statique.
6. **Défaut** : y écrivent connexion hors portée, bail, intégrité des JAR externes et binding SLF4J.
   `MorpheusHttpServer.start` sans runtime en construit un, servi par `metrics` ; un serveur MCP sans recorder ne
   compte rien.
7. **Utilisateurs** : les classes de production qui mentionnent `LocalOperationalRuntime` sont exactement
   `StaticOperationalRuntimeUsersArchitectureTest.MAIN_USERS`, qui ne fait que rétrécir ; aucun test ne le mentionne.
8. **Parallélisme JUnit** : dans `morpheus-store-sqlite`, `morpheus-api`, `morpheus-mcp` et `morpheus-cli` seulement,
   par un `junit-platform.properties` versionné. Un test qui change un état de la JVM est `@Isolated`, partout.
   Activer un autre module est un changement à part, après des exécutions parallèles propres répétées.

Périmètre : production et tests de tous les modules. Hors périmètre : le format du journal (ADR-0146).

## Do's and Don'ts

### Do

- Remettre le runtime, ou son recorder, par constructeur depuis le point d'entrée.
- Ouvrir une portée SQLite avec le recorder de l'appelant, et la fermer dans un `finally`.
- Dans un test qui asserte sur des compteurs, construire son propre runtime ou recorder et y lire des valeurs absolues.
- Retirer de `MAIN_USERS` une classe qui ne mentionne plus `LocalOperationalRuntime`.
- Marquer `@Isolated` un test qui change un état lu par toute la JVM (locale, propriété système, flux standard, pilote
  JDBC), sature une ressource exprès ou mesure une ressource de toute la JVM.

### Don't

- N'ajouter aucune classe de production à `MAIN_USERS`.
- Ne lire `LocalOperationalRuntime` dans aucun test.
- Ne déclarer dans `SqliteConnectionScope` aucun champ statique hors constantes `String`, le `ThreadLocal` de la
  portée et `serialVersionUID`.
- N'activer le parallélisme JUnit dans un autre module que lorsque plus aucun de ses tests ne partage un état de la
  JVM.

## Consequences

### Positive

- Un test observe ses propres compteurs, indépendamment des autres tests de la JVM.
- Le chemin du store est observable sans élargir un constructeur de store ni une racine de composition.
- Un test qui laisse une portée ouverte est désigné par son nom.

### Negative

- Une connexion ouverte hors portée n'est pas comptée à l'exécution : `SqliteConnectionScopeUseArchitectureTest` la
  refuse là où elle s'écrit, sur le texte et le bytecode. Un chemin qui ouvrirait une connexion sans construire de
  store (`SqliteDatabaseSecurity.open`) n'est vu par aucune des deux lectures.
- Le défaut statique demeure pour ses quatre utilisateurs sans ouvreur.

### Risks

- La règle textuelle ne voit qu'une mention : un test qui lirait l'état du processus à travers le produit lui échappe.
- Des exécutions parallèles propres ne prouvent pas l'absence d'un autre défaut ; un test qui lit un statique du
  processus, ou partage entre ses méthodes un état qu'il modifie, casse un module parallèle.

### Réversibilité

Le parallélisme se coupe module par module en retirant son `junit-platform.properties`. Revenir à un runtime statique
reprendrait les constructeurs des trois transports et rendrait de nouveau les assertions de compteurs dépendantes de
l'ordre des tests.

## Compliance and Enforcement

### Automated Enforcement

- `StaticOperationalRuntimeUsersArchitectureTest` (`morpheus-architecture-tests`) :
  `noMainClassStartsToReadTheStaticRuntime` (liste `MAIN_USERS`), `noTestReadsTheStaticRuntime`,
  `onlyAnEntryPointTakesTheRuntimeOfTheProcessAsAValue`, `noTestReadsProcessWideCountersOfTheConnectionScope`,
  `theConnectionScopeKeepsNoCounterOfTheProcess`.
- `ProductionClassListsArchitectureTest` : `MAIN_USERS` est un compteur de dette, dont la taille égale sa clé de
  `config/debt-counter-ratchets.properties`.
- `SqliteConnectionScopeUseArchitectureTest` : un store n'est construit que dans `SqliteOperationRuntime` ou une classe
  nommée, portée ouverte d'abord.
- `JvmMutatingTestsAreIsolatedArchitectureTest` : un test qui change la locale, le fuseau, une propriété système, un
  flux standard ou un pilote de `DriverManager` est `@Isolated`, dans tout module.
- `SqliteContentionObservabilityTest` (`morpheus-store-sqlite`),
  `twoStoresOpenedWithTwoRecordersMoveTwoSetsOfCounters` : valeurs absolues sur ses propres compteurs.
- `MorpheusRootHttpRoutesContractTest` (`theServedMetricsCarryTheTransactionsOfTheStoresTheServerOpens`) et
  `UnforeseenFailureTraceTest` (`morpheus-api`) : les métriques d'un serveur sont celles de son propre runtime.
- `HttpRequestConnectionCountTest` (`morpheus-api`), `CliCommandConnectionCountTest` (`morpheus-cli`),
  `McpToolCallConnectionCountTest` (`morpheus-mcp`) : une connexion de portée et une vérification de schéma par
  opération, sur le recorder du test.
- `NoSqliteScopeLeftBehindExtension` et `SqliteConnectionScopeThreadConfinementTest` (`morpheus-store-sqlite`) : portée
  laissée sur un fil.

### Manual Enforcement

- La revue vérifie qu'aucun autre module n'active le parallélisme par un `junit-platform.properties`.

## References

- Changement OpenSpec : `2026-10-16-inject-the-operational-runtime` (archivé).
- Vues arc42 : [section 8, concepts transverses](../arc42/08-concepts-transverses.md).
- Étude ou PR : aucun.
- [BUILD_AND_TEST](../../developer/BUILD_AND_TEST.md#parallélisme-junit) — configuration du parallélisme et états de JVM partagés.
- [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) — racines nommées, une portée de connexion par opération.
- [ADR-0146](BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) — journal opérationnel borné, un seul binding.
- [ADR-0173](SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) — plugins providers hors processus.
- Remplace : — · Remplacé par : —
