---
paths:
  - "**/*.java"
  - "**/pom.xml"
  - "contracts/public-surfaces.tsv"
---

# Règles — Architecture (ports & adapters)

Source de vérité : `morpheus-architecture-tests/.../LayerDependencyTest.java`, `ApplicationTechnologyBoundaryArchitectureTest`
et les `*ArchitectureTest` par milestone. Ces règles sont **exécutables** : dans le doute, lancer le test.

Cette page porte les frontières communes à tous les modules. Les règles d'un module ou d'un mécanisme ont leur page :

| Page | Sections |
|---|---|
| `architecture-application.md` | sous-plateformes, cycles du domaine et de l'application, décisions du domaine, ce que l'application touche (ADR-0150), cœurs purs |
| `architecture-api.md` | groupes de routeurs, `morpheus-api` : un rôle, un paquet, familles technologiques de l'adaptateur HTTP |
| `architecture-cli-mcp.md` | capacités de `morpheus-cli` et `morpheus-mcp`, transport MCP partagé, familles technologiques de la CLI |
| `architecture-store.md` | propriétaire des contrôles de persistance, paquets de `store-sqlite` |
| `architecture-provider-sdk.md` | frontière du SDK, SPI et hôte de plugins, modules qui compilent contre le SDK |
| `architecture-enforcement.md` | règle ArchUnit ou assertion textuelle, plafonds, `@CoherenceCheck`, listes de classes de production |

## Le modèle réel : hexagonal, pas en couches empilées

`morpheus-application` **définit les ports** (interfaces) et ne connaît **aucun** adaptateur.
Les adaptateurs (provider, store, cli, mcp, api, integration) implémentent ces ports et dépendent vers l'intérieur.

Exemple de port : `com.morpheus.application.read.SpecificationContentReader`
— implémenté par `provider.openspec`, `provider.markdown`, `provider.synthetic`.

## TOUJOURS

- Ajouter toute nouvelle capacité comme **port dans `application`** + **implémentation dans un adaptateur**
- Vérifier qu'un consommateur de port reste provider-neutre : il doit fonctionner avec les 3 providers (openspec, markdown, synthetic) — cf. `ProviderAntiLockInTest`
- Garder les identités **scopées par provider** : deux providers avec la même clé externe produisent des `DomainIdentity` **différentes**
- Faire passer toute communication MINOS/NEXUS par **MCP STDIO uniquement**

## Module et paquet

Une règle choisit des classes **par paquet**, jamais par module. Un nouveau module déclare son paquet racine dans
`ModulePackageCorrespondenceTest`, qui lit les `<module>` du POM racine et refuse un module sans entrée, un paquet hors
de la racine de son module et une imbrication non déclarée ; une racine qui ne suit pas le nom du module y porte sa
raison (`morpheus-mcp-transport` livre `com.morpheus.transport.mcp`, `morpheus-provider-sdk` `com.morpheus.sdk.provider`).

## JAMAIS — interdits enforced par ArchUnit

### `com.morpheus.domain..` ne doit dépendre de rien de tout ça
```
provider..  store..  cli..  mcp..  api..  integration..  transport..
com.minos..  com.nexus..  com.jarvis..
```

### `com.morpheus.application..` — **exactement les mêmes interdits**
L'application ne dépend d'**aucun** adaptateur. Pas de `store`, pas de `provider`, pas de `sdk.provider`.
> `applicationMustNotDependOnAdapters` — *"application services define use cases and ports without depending on adapters"*

### `com.morpheus.api..` est un **frère** de cli/mcp, pas leur parent
Interdits depuis `api` : `cli..`, `mcp..`, `integration..`, `transport..`, `com.minos..`, `com.nexus..`, `com.jarvis..`
> L'adaptateur HTTP réutilise les contrats *application*, jamais un autre adaptateur.

### `integration.minos` / `integration.nexus`
Interdits : `cli..`, `mcp..`, `api..`, `store..`, **et l'implémentation `com.minos..` / `com.nexus..` elle-même**
> Les intégrations implémentent des ports application et parlent **MCP STDIO uniquement**.

### `com.morpheus..` ne dépend **jamais** de `com.jarvis..`
> M14 expose un contrat machine read-only ; JARVIS consomme MORPHEUS sans en devenir une dépendance.

### `domain` et `application` ignorent le SDK plugin — **jusque dans les POMs**
`morpheus-domain/pom.xml` et `morpheus-application/pom.xml` ne doivent contenir
ni `morpheus-provider-sdk` ni `morpheus-provider-reference`.
> `ProviderPluginPlatformContractTest#domainAndApplicationDoNotDependOnSdkOrReferencePlugin`

### `com.morpheus.mcp..` n'atteint ni une intégration ni le SDK ; `api` n'atteint le SDK que par des classes nommées
Le serveur MCP ne dépend d'aucune classe de `com.morpheus.integration..` (un outil qui sollicite MINOS ou NEXUS passe par
un port de l'application) ni de `com.morpheus.sdk..` : aucun outil model-facing n'atteint l'hôte de plugins qui lance des
processus (ADR-0173). Chaque règle a son jumeau textuel, ces deux familles déclarant des constantes que `javac` inline.
L'adaptateur HTTP n'atteint le SDK que par les classes de `AdapterSiblingArchitectureTest.API_CLASSES_REACHING_THE_SDK`,
table de faits exacte dans les deux sens, avec la raison de chaque entrée.
> `AdapterSiblingArchitectureTest#mcpAdapterDoesNotDependOnTheHttpAdapterTheCliTheIntegrationsOrTheProviderSdk`, `#noMcpSourceNamesAnIntegrationOrSdkPackage`, `#aClassOfTheHttpAdapterNotNamedDoesNotDependOnTheProviderSdk`, `#everyNamedClassOfTheHttpAdapterStillDependsOnTheProviderSdk`, `#noHttpAdapterSourceNamesTheProviderSdkOutsideTheNamedClasses`

### `api` / `mcp` → stores et providers concrets : seulement par les racines nommées (ADR-0162)
Les serveurs HTTP et MCP construisent le runtime de chaque requête à partir de `store-sqlite` ; aucune classe de `api`, `cli` ou `mcp`
ne construit un provider hors de `PackagedProviders` (`TransportsReadAProjectThroughTheProviderPortTest`). Seules les classes de `AdapterCompositionRootArchitectureTest.COMPOSITION_ROOTS` y ont
droit ; la liste est exactement l'ensemble mesuré et ne fait que rétrécir. En ajouter une exige de remplacer ADR-0162 par un ADR consolidé qui la nomme.
> `onlyTheNamedCompositionRootsReachAConcreteStoreOrProvider`, `everyNamedCompositionRootStillReachesAConcreteStoreOrProvider`

Les stores d'une opération sont construits par **une seule classe**, `SqliteOperationRuntime`, qui ouvre la
`SqliteConnectionScope` avant tout store : une connexion physique et une vérification de schéma, sur tous les
transports. Chaque transport a **un** type de runtime qui l'enveloppe (`ApiRuntime`, `CliRuntime`, `MorpheusMcpRuntime`)
et ne rend que des ports de l'application — c'est ce qui garde les services hors de `COMPOSITION_ROOTS`. Une autre
classe qui construit un store est refusée, sauf si elle est **nommée** dans `SqliteConnectionScopeUseArchitectureTest`
avec son opération à store unique ; le texte (sans commentaires, ouverture avant la première construction) et le
bytecode (appel de `SqliteConnectionScope.open`, pas une simple dépendance) le tiennent (ADR-0162).

### Pas de framework, pas de magie
Aucune classe du produit ne dépend d'un framework d'injection (Spring, Quarkus, Micronaut, Guice, CDI) ni d'une
annotation d'injection (`jakarta.inject`, `javax.inject`) : cette règle n'a aucune exception. La réflexion
(`java.lang.reflect`, `java.lang.invoke`) et le chargement de services ou de classes (`ServiceLoader`, un
`ClassLoader`, `Class.forName`) n'existent que dans les classes nommées pour eux, chacune avec sa raison et, pour un
chargement, l'ADR qui le décide ; jamais pour câbler le produit ni pour construire un objet depuis une configuration.
Les listes sont exactes : les lire dans `ReflectionAndClassLoadingBoundaryArchitectureTest` (hors `application`, des
tables de faits) et dans `ApplicationTechnologyBoundaryArchitectureTest` (dans `application`, des compteurs de dette
d'ADR-0150 qui ne font que rétrécir), pas ici.
Dans les deux, la règle sur le bytecode est doublée d'un scan du texte des sources : un type qui ne fait que typer une
lambda reste dans le descripteur `invokedynamic`, où le bytecode ne le voit pas. Un accesseur de
`java.lang.Class` (`getName`, `getSimpleName`, `getClassLoader`) n'est pas de la réflexion au sens de ces règles.
Le câblage est explicite : dans `MorpheusMain` pour le processus, dans les racines de composition nommées d'ADR-0162
pour le runtime de chaque requête HTTP ou appel MCP.
> `reflectionIsReachedOnlyByTheClassesNamedForIt`, `serviceAndClassLoadingAreReachedOnlyByTheClassesNamedForThem`, `everyNamedClassStillReachesItsFamily`, `noProductClassDependsOnAnInjectionFramework`
