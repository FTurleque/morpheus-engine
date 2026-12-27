---
id: ARCH-0162
title: "Les transports sont des racines de composition nommées, les paquets sont sans cycle hors une paire bornée, et une décision sur une valeur du domaine est écrite sur son type"
domain: architecture
rules: false
---

# Les transports sont des racines de composition nommées, les paquets sont sans cycle hors une paire bornée, et une décision sur une valeur du domaine est écrite sur son type

## Context

Les règles du dépôt disent que les adaptateurs sont frères et que le câblage est explicite. Or les serveurs HTTP et MCP
construisent le runtime de chaque requête ou appel d'outil à partir du chemin de la base qu'on leur passe :
`morpheus-api` et `morpheus-mcp` dépendent à la compilation de `morpheus-store-sqlite`. Une règle non dite sur ces
dépendances laisse le modèle documenté et le code diverger sans que rien le signale.

Chaque store SQLite ouvert seul est une connexion physique et une vérification de schéma. Un transport qui assemble
lui-même ses stores paie autant de connexions que de stores pour une seule opération, et chaque transport finit par
avoir son propre câblage des mêmes services.

Deux autres dérives brouillent les frontières internes : des paquets qui dépendent l'un de l'autre, et des décisions sur
une seule valeur du domaine écrites, voire recopiées, dans l'application.

L'ADR tient donc trois sujets par une même discipline, écrire l'écart et l'empêcher de grandir : qui construit les
stores d'une opération, quels paquets peuvent former un cycle, et où s'écrit une décision sur une valeur du domaine.

### Critères de décision

1. Tout écart au modèle hexagonal est écrit, borné, et ne peut que diminuer. Ce critère prime.
2. Une opération coûte une connexion et une vérification de schéma, quel que soit le transport.
3. Un déplacement de code répond à un défaut observé.

### Alternatives

- **Tout le câblage dans `morpheus-cli`** — le modèle le plus pur, mais il déplace des classes, les POM et les
  bootstraps des serveurs sans défaut observé ; la liste nommée des racines en est le compteur. Étudiée à l'époque
  (ADR-0162).
- **Résorber le cycle `query.dsl` / `query.saved`** — déplace des types publics sans défaut observé ; une liste qui ne
  fait que rétrécir le permet plus tard sans changer de règle. Écartée par le mainteneur le 2026-11-06.
- **Continuer d'ignorer ce cycle** — il échappe à la règle du premier niveau et peut grandir sans que rien le signale.
  Écartée par le mainteneur le 2026-11-06.

### Cycles de paquets

Le domaine a deux cycles, chacun fermé par une paire de types : `ProviderProbeResult → SourceLocator` (un résultat de
sonde porte le localisateur de la source sondée) et `RequirementDelta → Scenario` (un delta porte ses scénarios, un
scénario nomme son exigence).

L'application est tranchée au premier niveau (`com.morpheus.application.(*)..`). Mesures du graphe des tranches,
calculé sur le bytecode (constat AUD-ARC-03 de l'audit du 09/10/2026) :

| Date, révision | Tranches | Dépendances sur un cycle | Composantes cycliques |
|---|---|---|---|
| 29/10/2026, `6b3f6304` | 31 | 52 | une de 16 tranches |
| 30/10/2026, `11bb1ccf` | 28 | 21 | `{context, ingestion, operability, query, read, reference, security, snapshot, traceability}`, `{lifecycle, orchestration, quality}` |
| 30/10/2026, après les déplacements ci-dessous | 28 | 0 | aucune |

Chacune des 21 dépendances venait d'un type rangé plus haut que ceux qui l'employaient. Quatre déplacements les ont
levées : `NormalizedProjectContent` (hors d'`ingestion`), que lisent `read` et `traceability` ;
`IntegrationStatusDisclosure` (hors de `security`), qui projette des types de `context` et de `reference` ;
`LocalWritePermissionHardener` (hors de `security`), qu'emploie `operability` ; la machine d'état du cycle de vie (hors
de `lifecycle`), qui ne décide que sur des valeurs du domaine. Aucun format persisté ni aucune surface publique ne
nomme ces paquets.

### La paire `query.dsl` / `query.saved`

Au premier niveau, les deux paquets sont une seule tranche : leur cycle échappe à la règle de l'application (constat
AUD-ARC-19 de l'audit du 09/10/2026). Une vue enregistrée garde et exécute une définition de requête (`saved → dsl`, le
sens naturel), et `QueryPublicViews` projette des vues enregistrées (`dsl → saved`, l'arête de retour). Mesure du
06/11/2026 sur `8c038add`, par type de premier rang :

| Lecture | Arêtes `dsl → saved` | Arêtes `saved → dsl` | Origines |
|---|---|---|---|
| bytecode (ArchUnit, dépendances directes) | 5 | 8 | 5 |
| texte (imports et noms qualifiés, hors commentaires) | 3 | 10 | 5 |
| union | 5 | 10 | 5 |

Les deux lectures sont nécessaires : le bytecode voit les types atteints par appel chaîné (`SavedViewId`,
`SavedViewStatus`), le texte les constantes que `javac` inline (`QueryBudgets.MAX_SAVED_VIEW_NAME`,
`MAX_SAVED_VIEWS_PER_SCOPE`).

### Décisions sur une valeur du domaine

ADR-0082 tient le blocage d'une contrainte dans `Constraint`. La transition d'un cycle de vie et l'état de résolution
d'une référence externe sont de même nature : elles ne lisent qu'une valeur du domaine. Le résultat d'une transition a
exactement deux variantes, ce qu'un record à drapeau n'exprime qu'en refusant deux combinaisons sur quatre dans son
constructeur, et qu'une famille scellée dit par sa forme.

## Decision

**Statut : acceptée (2026-11-06).** Responsable : mainteneur du dépôt.

Chaque écart au modèle hexagonal est nommé et ne peut que diminuer, plutôt que résorbé sans défaut observé.

### Transports et stores

1. **Racines de composition.** Les classes de `com.morpheus.api` et `com.morpheus.mcp` qui dépendent d'un store ou d'un
   provider concret sont exactement `AdapterCompositionRootArchitectureTest.COMPOSITION_ROOTS`. En ajouter une exige un
   ADR consolidé qui remplace celui-ci.
2. **Une classe construit les stores d'une opération** : `SqliteOperationRuntime`, qui ouvre la `SqliteConnectionScope`
   avant tout store. Chaque transport l'enveloppe dans un runtime qui ne rend que des ports. Hors portée, seules les
   classes de `SqliteConnectionScopeUseArchitectureTest.ONE_STORE_PER_OPERATION`.
3. **`com.morpheus.transport.mcp` ne dépend d'aucun autre paquet MORPHEUS.**

### Cycles de paquets

4. **Domaine** : aucun cycle entre tranches, sauf les deux nommés par leur paire de types.
5. **Application** :
   - Au premier niveau, aucun cycle entre tranches, sans exception. Un type employé par deux paquets vit dans le plus bas,
     un port dans le paquet de la capacité dont il parle le vocabulaire.
   - Sous `application.query`, les paquets de deuxième niveau et la racine sont sans cycle, hors des arêtes de
     `ApplicationPackageCyclesArchitectureTest.QUERY_DSL_AND_SAVED_EDGES` : liste exacte des arêtes de la paire dans les
     deux sens, compteur de dette.

### Décisions du domaine

6. **Une décision sur une seule valeur du domaine est écrite sur son type**, et l'application la demande sans la
   refaire : blocage d'une contrainte (ADR-0082), transition d'un cycle de vie
   (`ChangeLifecycleTransitionRequest.decide()`), état de résolution d'une référence externe (`ExternalReference`).
   Une règle sans exception le tient.

Périmètre : domaine, application, `api`, `mcp`, `store-sqlite`. Hors : paquets de `morpheus-api` (ADR-0155), intérieur du
store (ADR-0177).

## Do's and Don'ts

### Do

- Faire passer une nouvelle classe de `api` ou `mcp` qui a besoin d'un store par une racine nommée existante.
- Lire les stores d'une opération par le runtime de son transport.
- Ranger dans le domaine un type partagé qui ne parle que du domaine.
- Rendre le résultat d'une transition par la famille scellée `ChangeLifecycleTransitionDecision` : `Allowed` ou
  `Blocked`. Modéliser toute famille fermée du domaine par une interface scellée dont chaque variante est un record.
- Demander l'état d'une référence à `ExternalReference.resolvedAs`, `withoutResolver` ou `notFound`, et la résolution
  d'un lien à `ExternalReferenceResolutionState.traceabilityResolution`.

### Don't

- Ne pas construire plusieurs stores SQLite hors de `SqliteOperationRuntime`, ni imbriquer deux portées de connexion.
- Ne pas introduire de cycle entre paquets du domaine ou de l'application, ni de liste d'exceptions pour en tolérer un,
  hors des arêtes listées de la paire `query.dsl` / `query.saved`.
- Ne pas ajouter d'arête à `QUERY_DSL_AND_SAVED_EDGES` sans un ADR consolidé qui remplace celui-ci.
- Ne pas lire dans l'application une constante de `ChangeLifecycleBlocker`.
- Ne pas construire une `ChangeLifecycleTransitionDecision` ni appeler `ExternalReference.transition` hors du domaine.

## Consequences

### Positive

- La dépendance des transports aux stores concrets est écrite, bornée et ne peut que diminuer.
- Une opération coûte une connexion physique et une vérification de schéma, sur tous les transports.
- Tout paquet de l'application peut être extrait sans traverser une composante cyclique.
- Les règles du cycle de vie et de la résolution d'une référence se testent dans `morpheus-domain`, sans store.

### Negative

- Le modèle n'est pas purement hexagonal : des classes nommées de `api` et `mcp` dépendent de `store-sqlite`.
- Le cycle entre `query.dsl` et `query.saved` est borné, pas résorbé.
- Sous les autres paquets de premier niveau de l'application, aucune règle ne tranche au deuxième niveau.
- Les autres familles du domaine (évaluation tri-état d'une contrainte, delta d'exigence) restent des records à enum :
  leur forme est persistée et sérialisée en JSON canonique.

### Risks

- Une classe nommée pour son opération à store unique ouvre une connexion hors portée.
- La règle de cycle du premier niveau lit le bytecode : une constante que `javac` inline n'y crée aucune dépendance.

### Réversibilité

Résorber un écart se fait sans changer de décision : une racine ou une arête retirée baisse sa clé dans le même
changement. Dans l'autre sens, ajouter une racine, une arête ou une exception exige un ADR consolidé.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-architecture-tests` :

- `AdapterCompositionRootArchitectureTest` : `onlyTheNamedCompositionRootsReachAConcreteStoreOrProvider`,
  `everyNamedCompositionRootStillReachesAConcreteStoreOrProvider` (décision 1),
  `theMcpTransportDependsOnNoOtherMorpheusPackage` (décision 3),
  `domainPackagesAreFreeOfCyclesBesideTheTwoNamedOnes` (décision 4).
- `SqliteConnectionScopeUseArchitectureTest` et `MultiResourceOwnershipContractTest` : décision 2.
- `ApplicationPackageCyclesArchitectureTest` (décision 5), premier niveau : `theApplicationPackagesAreFreeOfCycles`
  (`slices().matching("com.morpheus.application.(*)..").should().beFreeOfCycles()`),
  `theCycleRuleSeesEveryFirstLevelPackageOfTheApplicationSources`,
  `theCycleRuleRefusesTwoPackagesThatDependOnEachOther`. Sous `application.query` :
  `theQueryPlatformPackagesAreFreeOfCyclesBesideTheListedReturnEdges`,
  `theEdgesBetweenTheQueryDslAndTheSavedViewsAreExactlyTheListedOnes` (bytecode et texte),
  `theQueryCycleRuleSeesEverySecondLevelPackageOfTheQuerySources`, et les règles prouvées sur les paquets de test
  `com.morpheus.architecture.cycles.query`.
- `LifecycleTransitionDecisionInTheDomainArchitectureTest` et `ConstraintDecisionInTheDomainArchitectureTest` :
  décision 6, sans exception nommée.
- `ProductionClassListsArchitectureTest` : les racines de composition et les arêtes de la paire sont des compteurs de
  dette déclarés sous cet ADR, dont la taille égale leur clé de `config/debt-counter-ratchets.properties`.
- `LayerDependencyTest` et `ModulePackageCorrespondenceTest` : couches et paquet du transport MCP.

### Manual Enforcement

- La revue vérifie qu'une décision nouvelle sur une seule valeur du domaine n'est pas écrite dans l'application.

## References

- Changement OpenSpec : `2026-10-30-free-the-application-packages-of-cycles` et
  `2026-11-06-bound-the-cycle-between-the-query-dsl-and-saved-views` (archivés) ; spécifications
  `openspec/specs/application-package-cycles/spec.md` et `openspec/specs/domain-value-decisions/spec.md`.
- Vues arc42 : [section 5, vue en blocs](../arc42/05-vue-blocs.md).
- Étude ou PR : audit du 09/10/2026, constats AUD-ARC-03 et AUD-ARC-19 (`docs/project/audits/2026-10-09/findings.md`).
- [ADR-0182](DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) — persistance derrière des ports.
- [ADR-0082](DATA-0082-explicit-constraint-semantics-and-blocking-policy.md) — sémantique des contraintes.
- [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) — cycle de vie et transition tri-état.
- [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) — ce que le cœur applicatif peut toucher.
- Remplace : [ADR-0156](../../project/history/adr/0156-racines-de-composition-nommees-paquets-sans-cycle-et-decisions-dans-le-domaine.md) · Remplacé par : —
