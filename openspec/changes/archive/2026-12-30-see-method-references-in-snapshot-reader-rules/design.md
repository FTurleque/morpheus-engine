# Conception : faire voir les références de méthode aux règles qui interdisent un appel

**Profil :** complet — le verdict de plusieurs gates change.

## Contexte

- [EXISTANT VÉRIFIÉ] ArchUnit 1.5.1, `ArchConditions` : `callMethod*` lit `GET_METHOD_CALLS_FROM_SELF`, `callConstructor*` lit
  `GET_CONSTRUCTOR_CALLS_FROM_SELF`, `accessTargetWhere` lit `GET_ACCESSES_FROM_SELF`, qui réunit appels, références et accès aux champs.
- [EXISTANT VÉRIFIÉ] `ArchivedChangesReaderArchitectureTest#onlyTheNamedReadersSeeTheArchivedChangesOfASnapshot`,
  `CurrentRequirementReaderArchitectureTest#everyCurrentOnlyReaderPushesTheTemporalPredicateDown` et
  `#onlyTheNamedReadersLoadEveryCurrentRequirementOfASnapshot` emploient `callMethodWhere` ;
  `#everyNamedReaderStillReadsTheWholeContent` et `#everyNamedWholeCurrentReaderStillReadsTheWholePopulation` lisent
  `getMethodCallsFromSelf`.
- [EXISTANT VÉRIFIÉ] `CliCommandDispatchIsExhaustiveTest` lit déjà les deux ensembles, références et appels.

### Revue des autres sites de la suite

| Site | Ce qu'il fait | Une référence le contourne | Traitement |
|---|---|---|---|
| `DatabaseWorkArchitectureTest`, trois interdits | maintenance SQLite, exécution d'un appel de base, pool de fils | oui | converti |
| `HttpRoutesFamilyArchitectureTest#noRouterWritesTheResponseItself` | en-têtes de réponse | bytecode oui ; le texte voisin la voit | converti, texte gardé |
| `HttpRoutesTransportBoundaryArchitectureTest#onlyARouterThatRegistersItsOwnContextAsksTheDecoderForThePath` | lecture du chemin | oui | interdit converti, obligation gardée |
| `LifecycleTransitionDecisionInTheDomainArchitectureTest`, deux interdits | décision et transition du domaine | oui | converti |
| `LocalApiTrustBoundaryArchitectureTest`, deux interdits | capacité locale et création de fichier | oui | converti |
| `LocalHttpServerBootstrapArchitectureTest`, `RemoteHttpServerBootstrapArchitectureTest` | démarrage d'un serveur | oui | converti |
| `McpPeerGatewayLifecycleArchitectureTest`, deux interdits | échéance, suppression, échec secondaire | oui | converti |
| `SyncDiagnosticsContractTest#noHttpAdapterClassRelaysTheLocalProjection` | projection locale relayée en HTTP | oui | converti |
| `TextDigestOwnershipArchitectureTest`, interdit et liste | obtention d'une empreinte | oui | converti |
| `TransportsReadAProjectThroughTheProviderPortTest`, interdit et câblage | construction d'un provider | oui | converti |
| `WorkspaceBoundaryRefusalArchitectureTest` | construction d'une `IOException` | oui | converti |
| `RemoteAccessJournalArchitectureTest`, `RemoteIdentityDecompositionContractTest`, `RemoteServerArchitectureTest` | jeton, empreinte, attente sans délai | oui | converti |
| `HttpFailureDisclosureArchitectureTest` | lecture du message d'un échec | oui (`Throwable::getMessage`) | converti |
| `ReflectionAndClassLoadingBoundaryArchitectureTest`, `TechnologyFamily` | `Class.forName`, horloge, environnement | oui (`Instant::now`) | converti |
| `SqliteStoreAdapterHoldsNoMonitorArchitectureTest` | collection synchronisée | oui | converti |
| `HttpFailureStatusMappingArchitectureTest`, trace d'un échec imprévu | interdit à toute autre classe que la table et les façades nommées | oui (`UnforeseenFailureTrace::record`) | converti |
| `SynchronizationHasOneUseCaseArchitectureTest#onlyTheCommandLineReplacesAComposition` | ensemble exact des classes qui remplacent une composition | oui | converti |
| `SqliteConnectionScopeUseArchitectureTest`, `ProviderIngestionLimitCatchArchitectureTest`, `ProviderProjectRootArchitectureTest`, `StateFileCreationArchitectureTest`, `SuppressedFailureFamilyEmitterArchitectureTest` | exigent la présence d'un appel, parfois à une ligne donnée ; compter une référence affaiblirait l'obligation | non : l'oubli refuse, il ne tait rien | exception nommée |
| `CliCommandDispatchIsExhaustiveTest`, `IdentityBatchArchitectureTest`, les constructions de `SqliteConnectionScopeUseArchitectureTest` | lisent appels et références | non | inchangé |
| `DatabaseWorkArchitectureTest` (`runToItsEnd`), `SyncDiagnosticsContractTest` (relais de la projection publique) | obligations d'appeler (`classes()`) | non : l'oubli refuse | inchangé |

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques |
|---|---|---|
| `requirement-page-reads` | A reader of every CURRENT requirement SHALL be named with its reason | §Traitements, D1 |
| `historical-change-reading` | Un lecteur du contenu archivé est nommé avec sa raison | §Traitements, D1 |
| `enforcement-mechanism-accounting` | Un interdit d'appel sur le bytecode refuse aussi la référence | §Traitements, D2, D3 |

## Composants et frontières

Tout vit dans `morpheus-architecture-tests`. Une aide de test partagée, `AccessRules`, porte les prédicats sur
`JavaAccess<?>` que plusieurs règles répètent : cible par propriétaire et nom, constructeur d'un type, signature exacte. Le
contrôle `CallBansSeeReferencesTest` lit les sources de la suite par `TestSourceText`, déjà employé par
`OperatingSystemConditionLeavesACiPlatformTest`.

## Modèle de domaine et invariants

Sans objet : aucun type du produit ne change.

## Traitements et interactions

- Interdit : `noClasses()…should().accessTargetWhere(prédicat)`. Le prédicat vérifie le propriétaire quand la règle le nommait, le
  nom, puis les types de paramètres quand la surcharge compte (`listCurrentRequirementVersions(KnowledgeSnapshotId)`).
- `accessTargetWhere` examine aussi les champs : un prédicat par nom seul ajoute le propriétaire ou exige une cible de type unité de code.
- Contrôle de liste : `getAccessesFromSelf()` filtré par le même prédicat que l'interdit, pour qu'ils ne divergent pas.
- Exécution d'un appel de base : l'exclusion des ponts du compilateur reste, l'origine étant lue sur l'accès.

## États et transitions

Sans objet : un contrôle est vert ou rouge.

## Contrats d'interface

Sans objet : aucune surface publique ne change.

## Persistance et intégrité

Sans objet : aucune donnée n'est écrite.

## Transactions, concurrence et idempotence

Sans objet : contrôles en lecture seule.

## Sécurité et isolation

Plusieurs règles converties tiennent un invariant de sécurité (jeton, capacité locale, message d'échec, réflexion). La conversion
n'autorise rien de plus : l'ensemble des accès contient celui des appels.

## Gestion des erreurs et reprise

Un accès existant révélé par la conversion se corrige dans le code ou s'ajoute à la liste de la règle avec sa raison. Il ne se
masque pas par un prédicat plus étroit.

## Observabilité

Le message d'ArchUnit nomme la classe, la méthode, la ligne et la cible, pour un appel comme pour une référence.

## Performance et stratégie de mesure

Sans objet : les classes sont déjà importées, seul l'ensemble parcouru change.

## Compatibilité, migration et retour arrière

Aucune migration. Le retour arrière est celui du commit.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quel ensemble d'accès chaque forme de règle examine-t-elle ? | Gates et preuves | les trois exigences | `docs/developer/specifications/enforcement-mechanism-accounting.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : la vue d'activité de la décision la remplace, comme pour tout gate, script ou workflow | | | |
| Activité ou décision | flowchart (activité) | Comment le contrôle juge-t-il une règle de la suite ? | Gates et preuves | `enforcement-mechanism-accounting` › Un interdit d'appel sur le bytecode refuse aussi la référence | `docs/developer/specifications/enforcement-mechanism-accounting.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production, port ni record ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie persisté ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma SQLite ni format persisté du produit ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance entre modules n'est ajoutée ni retirée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, aucun outil MCP ni aucune route ne change | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus, port réseau ni installeur du produit ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe nouveau | | | |

### Quel ensemble d'accès chaque forme de règle examine-t-elle ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (trait plein) et cible (pointillé) · Exigences : les trois exigences

```mermaid
flowchart LR
    subgraph suite["Gates et preuves : morpheus-architecture-tests"]
        archived["ArchivedChangesReaderArchitectureTest"]
        current["CurrentRequirementReaderArchitectureTest"]
        others["Autres interdits d'appel"]
        guard["CallBansSeeReferencesTest"]
    end
    subgraph archunit["ArchUnit 1.5.1"]
        calls["callMethodWhere : appels seuls"]
        accesses["accessTargetWhere : appels et références"]
    end
    production["Classes de production importées"]
    archived --> calls
    current --> calls
    others --> calls
    archived -.-> accesses
    current -.-> accesses
    others -.-> accesses
    guard -.->|"lit les sources de"| others
    calls --> production
    accesses --> production
```

Les flèches pleines vers `callMethodWhere` disparaissent pour les interdits. Le contrôle lit le texte des règles, pas le bytecode.

### Comment le contrôle juge-t-il une règle de la suite ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `enforcement-mechanism-accounting` › Un interdit d'appel sur le bytecode refuse aussi la référence

```mermaid
flowchart TD
    A["Source d'un test, commentaires et chaînes retirés"] --> O{"Restriction onlyCall…That ?"}
    O -- "oui" --> R
    O -- "non" --> B{"Énoncé noClasses ou autre no*, ou argument de never ou not ?"}
    B -- "oui" --> C{"callMethod, callConstructor ou callCodeUnit ?"}
    C -- "oui" --> R["Refus : fichier, ligne, condition à employer"]
    C -- "non" --> P["Accepté"]
    B -- "non" --> D{"Lecture directe des seuls appels ?"}
    D -- "non" --> P
    D -- "oui" --> E{"Références lues aussi, ou exception nommée ?"}
    E -- "oui" --> P
    E -- "non" --> R
```

Une obligation d'appeler commence par `classes()` : elle passe par la branche « non » et n'est pas refusée.

## Décisions

### D1 : Examiner les accès, avec le même prédicat pour l'interdit et sa liste

- **Nature :** [PROPOSITION], forme déjà employée par `QualityAndAnalysisHaveOneAssemblerArchitectureTest`
- **Exigences servies :** `requirement-page-reads` et `historical-change-reading`
- **Choix :** `accessTargetWhere` et `getAccessesFromSelf`, un seul prédicat `JavaAccess<?>` par règle.
- **Alternatives écartées :** doubler chaque règle par un interdit textuel du nom, qui refuserait aussi une Javadoc ; `dependOnClassesThat`,
  trop large, les lecteurs dépendant légitimement du port.
- **Compromis :** un prédicat doit écarter les champs homonymes.
- **ADR :** non concerné.

### D2 : Convertir tous les interdits de la suite, pas seulement les trois du constat

- **Nature :** [PROPOSITION]
- **Exigences servies :** `enforcement-mechanism-accounting` › Un interdit d'appel sur le bytecode refuse aussi la référence
- **Choix :** convertir les sites « oui » du tableau de revue dans le même changement.
- **Alternatives écartées :** convertir les trois règles et noter le reste, ce qui laisse le même défaut sur des règles de sécurité.
- **Compromis :** une revue d'une vingtaine de classes de test, mécanique et prouvée règle par règle.
- **ADR :** non concerné.

### D3 : Tenir la forme par une assertion textuelle

- **Nature :** [PROPOSITION]
- **Exigences servies :** la même
- **Choix :** intention : « aucun interdit de la suite n'est écrit avec une condition limitée aux appels ». La cible est l'écriture d'une
  règle dans une source de test : le texte est la bonne prise, et la forme ArchUnit n'apparaît pas comme telle dans le bytecode.
- **Alternatives écartées :** une phrase dans la règle de rédaction seule, sans contrôle.
- **Compromis :** une condition construite dans une variable puis passée à la règle n'est pas vue ; la Javadoc écrit cette limite.
- **ADR :** non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le constat vise trois règles ; le même angle mort touche des règles de sécurité et de technologie | AUD-TST-38 | tableau de revue ci-dessus | traité ici (D2) |
| L'interdit des lecteurs du contenu archivé est dans la suite et la page durable, sans exigence | `ArchivedChangesReaderArchitectureTest` | spec `historical-change-reading` | exigence ajoutée |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| A reader of every CURRENT requirement SHALL be named with its reason | tous | `CurrentRequirementReaderArchitectureTest`, violation plantée en référence | étendue |
| Un lecteur du contenu archivé est nommé avec sa raison | tous | `ArchivedChangesReaderArchitectureTest`, violation plantée en référence | étendue |
| Un interdit d'appel sur le bytecode refuse aussi la référence | tous | `CallBansSeeReferencesTest`, cas fabriqués et dépôt réel | écrite |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/` : `requirement-page-reads.md`, `historical-change-reading.md`, `enforcement-mechanism-accounting.md`.
- `.claude/rules/architecture-enforcement.md` : une ligne sur la condition à employer pour un interdit d'appel.

## Questions ouvertes

Aucune.
