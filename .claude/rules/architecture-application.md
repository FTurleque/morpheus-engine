---
paths:
  - "morpheus-domain/**"
  - "morpheus-application/**"
---

# Règles — Domaine et application

Complète `architecture.md`.

## Sous-plateformes application — isolement renforcé

| Package | Interdits supplémentaires |
|---|---|
| `application.query.{dsl,saved,export}` | cli, mcp, api, store.memory, store.sqlite, provider.openspec, provider.markdown |
| `application.policy..` | idem **+ `sdk.provider`** |
| `application.reasoning..` | idem + **tout `provider..`** + **`application.lifecycle.mutation..`** |

## Les paquets du domaine sont sans cycle, à deux exceptions nommées
`ProviderProbeResult → SourceLocator` et `RequirementDelta → Scenario`, nommées par la paire de types exacte ; tout
autre cycle échoue (ADR-0162).
> `domainPackagesAreFreeOfCyclesBesideTheTwoNamedOnes`

## Les paquets de l'application sont sans cycle
`slices().matching("com.morpheus.application.(*)..").should().beFreeOfCycles()`, sans liste d'exceptions (ADR-0162).
Un type employé par deux paquets vit dans le plus bas des deux, ou dans le domaine s'il ne parle que du domaine ; un
port se déclare dans le paquet de la capacité dont il emploie les types (`PolicyPackStore` dans `policy`,
`SavedViewStore` dans `query.saved`, `SyncStateStore` dans `sync`). La règle tranche au premier niveau : `query.dsl` et
`query.saved` sont une seule tranche.

Sous `com.morpheus.application.query`, une seconde règle tranche au deuxième niveau, la racine `query` étant une tranche
à elle : aucun cycle, hors des arêtes de `query.dsl` vers `query.saved` que nomme
`ApplicationPackageCyclesArchitectureTest.QUERY_DSL_AND_SAVED_EDGES`. Cette liste tient **toutes** les arêtes de la
paire, dans les deux sens, par type de premier rang, mesurées sur le bytecode et sur le texte (une constante inlinée
n'existe que dans le texte) ; elle est exacte, et c'est un compteur de dette d'ADR-0162 dont la clé de
`config/debt-counter-ratchets.properties` ne fait que baisser. Une arête retirée fait baisser la clé dans le même
changement ; une arête ajoutée exige un ADR consolidé qui remplace ADR-0162. Le cycle est borné, pas résorbé : la
résorption reste possible sans changer de règle.
> `theApplicationPackagesAreFreeOfCycles`, `theCycleRuleSeesEveryFirstLevelPackageOfTheApplicationSources`, `theCycleRuleRefusesTwoPackagesThatDependOnEachOther`, `theQueryPlatformPackagesAreFreeOfCyclesBesideTheListedReturnEdges`, `theEdgesBetweenTheQueryDslAndTheSavedViewsAreExactlyTheListedOnes`, `theQueryCycleRuleSeesEverySecondLevelPackageOfTheQuerySources`

## Une décision sur une seule valeur du domaine est écrite sur son type
Le blocage d'une contrainte (`Constraint.evaluateFor`, `hasKnownBlocking`, `isViolatedExplicitBlockingPolicy`) est
décidé par le domaine ; aucune classe de l'application ne lit une constante de `ConstraintApplicability`,
`ConstraintBlockingMode` ou `ConstraintSatisfaction`, `switch` compris (ADR-0082).
La transition d'un cycle de vie est décidée par `ChangeLifecycleTransitionRequest.decide()`, dont le résultat est la
famille scellée `ChangeLifecycleTransitionDecision` (`Allowed`, `Blocked`) : aucune classe de l'application ne lit une
constante de `ChangeLifecycleBlocker`, et seul le domaine construit une décision. L'état de résolution d'une référence
externe est déplacé par `ExternalReference` (`resolvedAs`, `withoutResolver`, `notFound`) : aucune classe hors du
domaine n'appelle `ExternalReference.transition` (ADR-0162). Ces règles n'ont aucune exception.
> `ConstraintDecisionInTheDomainArchitectureTest#noApplicationClassReadsAConstantOfAConstraintsBlockingInputs`, `LifecycleTransitionDecisionInTheDomainArchitectureTest`

## Ce que l'application touche (ADR-0150)

`com.morpheus.application..` ne dépend **jamais** de SQL (`java.sql`), d'une bibliothèque JSON (Jackson), de
l'exécution de processus, du réseau sortant ni des fils d'exécution. L'accès fichier, l'environnement du processus,
les flux standard, l'horloge murale et la réflexion n'y sont atteints que par les classes que
`ApplicationTechnologyBoundaryArchitectureTest` nomme pour chaque famille — la liste est exacte, elle rétrécit, et un
nom ajouté exige un ADR consolidé qui remplace ADR-0150. Les types et appels de chaque famille sont déclarés une fois,
dans `TechnologyFamily` (tests d'architecture), que lisent le gate de l'application, celui de la CLI et celui de
`morpheus-api` : les lire là,
pas ici. `Path` est du vocabulaire, pas un accès. Aucun nom n'est marqué *sort* : la découverte
de mise à jour lit son manifeste par le port `product.UpdateManifestSource`, que `UpdateManifestFetcher`
(`morpheus-cli`) implémente, et garde dans `UpdateDiscoveryService` le refus de `http:`, les bornes et l'analyse.

> `ApplicationTechnologyBoundaryArchitectureTest` — `aFamilyTheApplicationDoesNotUseIsRefusedInEveryPackage`, `aConfinedFamilyIsReachedOnlyByTheClassesNamedForIt`, `everyNamedClassStillReachesItsFamily`

## Cœurs purs — interdits textuels (scannés dans les sources)

`application.reasoning..` ne doit contenir **aucune** occurrence de :
`java.net.http` · `tools.jackson` · `java.sql` · `ProcessBuilder` · `Runtime.getRuntime`
· `com.morpheus.application.store` · `com.morpheus.application.lifecycle.mutation`

`application.policy..` ne doit contenir **aucune** occurrence de :
`ScriptEngine` · `Class.forName` · `Runtime.getRuntime` · `ProcessBuilder` · `SELECT * FROM` · `executeQuery(`

> Le raisonnement et les policies sont des **noyaux déterministes** : pas de transport, pas de persistance, pas d'exécution.
