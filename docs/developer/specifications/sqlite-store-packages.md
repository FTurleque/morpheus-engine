# Paquets du store SQLite (`sqlite-store-packages`)

Spec de référence : [`openspec/specs/sqlite-store-packages/spec.md`](../../../openspec/specs/sqlite-store-packages/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` ; R7 et R8 ajoutées le 2026-12-18 par le changement
[`bound-the-runtime-to-adapter-edges-of-the-sqlite-store`](../../../openspec/changes/archive/2026-12-24-bound-the-runtime-to-adapter-edges-of-the-sqlite-store/proposal.md)
(AUD-ARC-28) · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

`morpheus-store-sqlite` se range en deux paquets, `com.morpheus.store.sqlite.adapter` (les implémentations des ports
de l'application) et `com.morpheus.store.sqlite.runtime` (connexion, portée, bail, schéma, transactions, maintenance
hors ligne). La spec fixe qui peut atteindre le runtime, ce que l'adaptateur peut contenir, les modules dont le store
ne dépend pas, l'absence de changement de comportement du déplacement, et les seules arêtes du runtime vers son
adaptateur.

- **Acteurs** : les classes de production des autres modules (api, cli, mcp), les tests d'architecture.
- **Inclus** : la répartition en deux paquets, les deux points d'entrée nommés du runtime, ses types publics, les
  arêtes du runtime vers l'adaptateur, les frontières avec les autres stores et les providers.
- **Exclus** : la politique de connexion ([`sqlite-connection-policy.md`](sqlite-connection-policy.md)), le contenu des
  migrations.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The SQLite store SHALL be split into an adapter package and a runtime package | toute classe principale dans `adapter` ou `runtime` ; une classe qui implémente une interface de l'application est dans `adapter` ; pas de classe sans port dans `adapter` hors deux collaborateurs nommés | `[EXIGENCE]` |
| R2 | Only the SQLite store SHALL reach its runtime package, except two named classes | hors du store, seules `SqliteOperationRuntime` et `SqliteServerMaintenance` (types imbriqués compris) ; aucune source principale ne nomme une autre classe du runtime | `[EXIGENCE]` |
| R3 | The named entry points of the runtime SHALL be a debt counter that only shrinks | `RUNTIME_ENTRY_POINTS` : chaque entrée reste atteinte de l'extérieur, taille égale à sa clé de ratchet | `[EXIGENCE]` |
| R4 | The public types of the runtime package SHALL only shrink | `RUNTIME_PUBLIC_TYPES` : exactement les types publics du runtime, imbriqués compris | `[EXIGENCE]` |
| R5 | The SQLite store SHALL NOT depend on another persistence module or on a provider | aucun autre `store..`, aucun `provider..` | `[EXIGENCE]` |
| R6 | The relocation SHALL NOT change the behaviour of the store | requêtes, version de schéma, migrations, messages et résultats inchangés ; visibilité élargie seulement où l'autre paquet l'emploie | `[EXIGENCE]` |
| R7 | Le runtime du store SQLite ne dépend de son adaptateur que par des arêtes nommées | une classe du runtime ne dépend d'une classe de l'adaptateur que si l'arête, par type de premier rang, est listée ; bytecode et texte des sources du runtime hors commentaires | `[EXIGENCE]` |
| R8 | Les arêtes du runtime vers l'adaptateur forment une liste exacte qui ne fait que rétrécir | `RUNTIME_TO_ADAPTER_EDGES` : chaque arête listée est encore mesurée, taille égale à sa clé de ratchet | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Les listes et leurs raisons sont dans `SqliteStorePackagesArchitectureTest` :

- `RUNTIME_ENTRY_POINTS` : `SqliteOperationRuntime`, `SqliteServerMaintenance` ;
- `RUNTIME_PUBLIC_TYPES` : `SqliteConnectionScope` (et `$NestedScopeException`), `SqliteContentionMetrics`,
  `SqliteFailureClassifier`, `SqliteOperationRuntime`, `SqliteServerMaintenance` (et `$BackupVerification`,
  `$ServerLease`), `SqliteStoreConnection` (et `$Preparation`), `SqliteTransactionRunner` (et `$SqlVoidWork`,
  `$SqlWork`) ;
- `RUNTIME_TO_ADAPTER_EDGES` : treize arêtes, `SqliteOperationRuntime` vers les douze stores qu'il construit
  (`SqliteChangeLifecycleMutationStore`, `SqliteCompositionStateStore`, `SqliteEntityIdentityStore`,
  `SqliteExternalReferenceStore`, `SqlitePolicyPackStore`, `SqlitePortfolioStore`, `SqliteSavedViewStore`,
  `SqliteSnapshotBusinessContentStore`, `SqliteSpecificationKnowledgeStore`, `SqliteSyncStateStore`,
  `SqliteTraceabilityStore`, `SqliteVersionedRequirementStore`) et `SqliteServerMaintenance` vers
  `SqliteSpecificationKnowledgeStore` ;
- `ADAPTER_COLLABORATORS` : `SqliteSnapshotBusinessContentReader`, `SqliteSnapshotBusinessContentWriter` (table de
  faits, non compteur de dette).

`[EXISTANT VÉRIFIÉ]` Les tailles des trois compteurs sont comparées aux clés
`SqliteStorePackagesArchitectureTest.RUNTIME_ENTRY_POINTS`, `SqliteStorePackagesArchitectureTest.RUNTIME_PUBLIC_TYPES`
et `SqliteStorePackagesArchitectureTest.RUNTIME_TO_ADAPTER_EDGES` de [`config/debt-counter-ratchets.properties`](../../../config/debt-counter-ratchets.properties) ; une clé ne fait que
baisser (`ProductionClassListsArchitectureTest`).

`[EXISTANT VÉRIFIÉ]` La frontière du runtime est tenue deux fois : par une règle sur le bytecode (aucune classe hors
de `com.morpheus.store.sqlite..` ne dépend d'une classe du runtime hors des deux points d'entrée) et par un scan du
texte des sources principales hors du store, qui voit aussi une constante de compilation inlinée par `javac`.

`[EXISTANT VÉRIFIÉ]` L'autre direction est tenue deux fois aussi : par une règle sur le bytecode (aucune classe du
runtime ne dépend d'une classe de l'adaptateur hors des arêtes listées) et par un scan du texte des sources du runtime,
hors commentaires, qui voit une constante inlinée ; la liste est comparée à l'union des deux mesures, dans les deux
sens. Les deux paquets restent un cycle : il est borné, pas résorbé.

`[DÉCISION]` Les types du runtime sont publics pour l'adaptateur, non pour les autres modules : la frontière n'est
plus tenue par le compilateur mais par ces règles (ARCH-0177), qui porte aussi les arêtes du runtime vers
l'adaptateur (`RUNTIME_TO_ADAPTER_EDGES`).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Paquets | flowchart | Qui peut dépendre de quel paquet du store ? | Persistance ; Socle applicatif ; les trois transports | R1, R2, R5, R7, R8 | ci-dessous |
| Activité | flowchart | Comment le build juge-t-il une dépendance vers ou depuis le runtime ? | Gates et preuves | R2, R3, R4, R7, R8 | ci-dessous |
| Composants | flowchart | Qui a le droit de construire un store, et sous quelle portée ? | Persistance | R2 | [`sqlite-connection-policy`](sqlite-connection-policy.md) |

Non applicables : séquence (la capacité est une structure de paquets et ses gates : aucun échange à l'exécution ne lui est propre, R6
interdit même d'en changer un) ; classes (les listes de types sont tenues par le test et reprises plus haut) ; états et
persistance (aucun cycle de vie ni table : le déplacement ne change pas le schéma) ; cas d'utilisation, contexte et
déploiement (aucun acteur externe ni nœud).

### Qui peut dépendre de quel paquet du store ?

Type : diagramme de paquets (flowchart) · Existant vérifié par les règles de `SqliteStorePackagesArchitectureTest` et de `AdapterSiblingArchitectureTest`.
Exigences R1, R2, R5, R7 et R8.

```mermaid
flowchart LR
    TR["api, cli, mcp (classes de production)"]
    subgraph store["morpheus-store-sqlite"]
        AD["paquet adapter : implémente les ports"]
        RT["paquet runtime : connexion, portée, schéma, maintenance"]
    end
    AP["morpheus-application : ports"]
    OTHER["autres stores, providers"]
    TR -->|"seulement SqliteOperationRuntime, SqliteServerMaintenance"| RT
    AD -->|"public pour l'adaptateur"| RT
    RT -->|"treize arêtes listées (SqliteOperationRuntime, SqliteServerMaintenance)"| AD
    AD -->|"implémente"| AP
    store -. "interdit" .-> OTHER
```

Une flèche pointillée est un interdit. L'adaptateur voit le runtime ; le runtime ne voit l'adaptateur que par les arêtes
listées ; les autres modules n'en voient que deux classes ; ni l'un ni l'autre ne dépend d'un autre store ou d'un provider.

### Comment le build juge-t-il une dépendance vers ou depuis le runtime ?

Type : diagramme d'activité (flowchart) · Existant vérifié dans `SqliteStorePackagesArchitectureTest` et
`ProductionClassListsArchitectureTest` · Exigences R2, R3, R4, R7, R8.

```mermaid
flowchart TD
    A["Dépendance mesurée, sur le bytecode et dans le texte des sources"] --> D{"Dans quel sens ?"}
    D -->|"un autre module vers le runtime"| E{"Cible nommée dans RUNTIME_ENTRY_POINTS ?"}
    D -->|"le runtime vers l'adaptateur"| F{"Arête nommée dans RUNTIME_TO_ADAPTER_EDGES ?"}
    D -->|"l'adaptateur vers le runtime"| G{"Type du runtime public ?"}
    E -->|"non"| X["Échec : la dépendance est nommée"]
    F -->|"non"| X
    G -->|"oui"| H{"Nommé dans RUNTIME_PUBLIC_TYPES ?"}
    G -->|"non"| Y["Refusé par le compilateur"]
    H -->|"non"| X
    E -->|"oui"| L{"Chaque entrée des trois listes encore mesurée ?"}
    F -->|"oui"| L
    H -->|"oui"| L
    L -->|"non"| W["Échec : entrée périmée, à retirer"]
    L -->|"oui"| K{"Taille de la liste égale à sa clé de ratchet ?"}
    K -->|"non"| Z["Échec : la clé suit la liste et ne fait que baisser"]
    K -->|"oui"| OK["Accepté"]
```

Les trois listes sont des compteurs de dette : une dépendance nouvelle échoue faute d'être nommée, et une entrée devenue
inutile échoue tant qu'elle n'est pas retirée avec sa clé. Le texte voit ce que `javac` inline, le bytecode ce que le texte
n'épelle pas.

## Écarts et questions ouvertes

- **R1, seconde phrase sans règle** : « A class that implements an interface of `com.morpheus.application..` MUST
  reside in the adapter package » n'a pas de règle propre. La règle présente va dans l'autre sens
  (`everyTopLevelClassOfTheAdapterPackageImplementsAnApplicationPortBesideTheTwoNamedCollaborators` : une classe de
  `adapter` implémente un port). Preuve manquante pour une classe de `runtime` qui implémenterait un port. À la date
  du relevé, aucune classe du runtime ne déclare `implements` d'une interface de l'application (relevé des sources).
- **R1, première phrase plus large que sa règle** : la spec impose `adapter` ou `runtime` ; la règle
  `noClassOfTheStoreResidesDirectlyInItsParentPackage` ne refuse que le paquet parent
  `com.morpheus.store.sqlite`. Une classe d'un troisième sous-paquet ne serait pas refusée par ce test.
- **R6 sans test dédié** : la preuve que le déplacement ne change rien est le résultat de `./mvnw clean verify`
  sur le module déplacé, non un test. Preuve manquante au sens d'un test nommé ; le scénario porte sur les comptes et
  la couverture de la base, qu'aucune assertion ne compare.
- **Nom de classe** : la spec donne `storesDoNotDependOnEachOther` et `storesDoNotDependOnProvidersTransportsOrIntegrations`
  pour R5 ; elles existent dans `AdapterSiblingArchitectureTest` et sélectionnent `com.morpheus.store..` (sous-paquets
  compris, via la constante `STORES` du test).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A helper class is added to the adapter package | organigramme ci-dessus | archive `2026-10-24-restructure-sqlite-store` | [`SqliteStorePackagesArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SqliteStorePackagesArchitectureTest.java)`#everyTopLevelClassOfTheAdapterPackageImplementsAnApplicationPortBesideTheTwoNamedCollaborators` |
| R1 | A class is left in the parent package | idem | idem | même classe, `#noClassOfTheStoreResidesDirectlyInItsParentPackage` |
| R2 | A transport adapter uses the transaction runner | idem | idem | même classe, `#onlyTheStoreDependsOnItsRuntimeBesideTheTwoNamedEntryPoints` |
| R2 | A transport adapter reads a constant of the runtime | idem | idem | même classe, `#noMainSourceOutsideTheStoreNamesARuntimeClassBesideTheTwoNamedEntryPoints` |
| R2 | The named exceptions keep working | idem | idem | mêmes tests (la règle passe) ; `#everyNamedEntryPointIsStillReachedFromOutsideTheStore` |
| R3 | An entry point is no longer used | activité du gate | idem | même classe, `#everyNamedEntryPointIsStillReachedFromOutsideTheStore` ; [`ProductionClassListsArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProductionClassListsArchitectureTest.java)`#everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows` |
| R3 | An entry point is added | idem | idem | `ProductionClassListsArchitectureTest#everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows`, `#everyListIsNamedByTheAcceptedDecisionRecordItDeclares` |
| R4 | A runtime type becomes public | activité du gate | idem | `SqliteStorePackagesArchitectureTest#theRuntimeDeclaresExactlyTheNamedPublicTypes` (ajout) |
| R4 | A runtime type is no longer public | idem | idem | même test (retrait), plus `ProductionClassListsArchitectureTest#everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows` |
| R5 | A store borrows from the memory store | diagramme de paquets | idem | [`AdapterSiblingArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AdapterSiblingArchitectureTest.java)`#storesDoNotDependOnEachOther` |
| R5 | The runtime borrows from a provider | idem | idem | `AdapterSiblingArchitectureTest#storesDoNotDependOnProvidersTransportsOrIntegrations` |
| R6 | The suites after the move | — | idem | **Preuve manquante** comme test : constat de `./mvnw clean verify` à la livraison |
| R7 | Une classe du runtime emploie un store | organigramme ci-dessus ; D2, D3 du changement | archive `2026-12-24-bound-the-runtime-to-adapter-edges-of-the-sqlite-store` | `SqliteStorePackagesArchitectureTest#theRuntimeDependsOnItsAdapterOnlyThroughTheListedEdges` ; `#theRuleRefusesAnEdgeOfTheRuntimeToTheAdapterThatTheListDoesNotName` |
| R7 | Une classe nommée emploie un store de plus | idem | idem | même méthode, violation plantée dans `SqliteServerMaintenance` (Javadoc) |
| R7 | Une arête qui ne laisse qu'une mention dans le texte | idem | idem | `#noSourceOfTheRuntimeNamesAClassOfTheAdapterBesideTheListedEdges` ; `#theTextScanOfTheRuntimeReadsNamesOutsideCommentsAndRefusesAWholePackage` |
| R7 | Le code en vigueur passe | idem | idem | `./mvnw test -pl morpheus-architecture-tests -Dtest=SqliteStorePackagesArchitectureTest` |
| R8 | Une arête disparue reste listée | idem | idem | `#theListedEdgesOfTheRuntimeToTheAdapterAreExactlyTheMeasuredOnes` |
| R8 | Une arête ajoutée sans relever la clé | idem | idem | `ProductionClassListsArchitectureTest#everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows` |
| R8 | La liste sans ADR qui la nomme | idem | idem | `ProductionClassListsArchitectureTest#everyListIsNamedByTheAcceptedDecisionRecordItDeclares` |

## Sources

- ADR : [ARCH-0177](../../architecture/adr/ARCH-0177-le-runtime-du-store-sqlite-ne-depend-de-son-adaptateur-que-par-des-aretes-listees.md),
  [ARCH-0162](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md).
- Archive OpenSpec : `openspec/changes/archive/2026-10-24-restructure-sqlite-store/`.
- Règles du dépôt : `.claude/rules/architecture-store.md`, section « store-sqlite : adapter et runtime ».
