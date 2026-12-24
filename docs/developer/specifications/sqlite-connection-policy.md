# Politique de connexion SQLite d'une opération (`sqlite-connection-policy`)

Spec de référence : [`openspec/specs/sqlite-connection-policy/spec.md`](../../../openspec/specs/sqlite-connection-policy/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Une opération (une commande CLI, un appel d'outil MCP, une requête HTTP) ouvre une seule connexion physique SQLite et
ne vérifie le schéma qu'une fois, quel que soit le transport qui la porte. Un store n'est construit que sous une
portée de connexion ouverte, sauf pour une liste fermée de sites nommés.

- **Acteurs** : les trois transports (`morpheus-cli`, `morpheus-mcp`, `morpheus-api`), le runtime d'opération
  `SqliteOperationRuntime`, la portée `SqliteConnectionScope` de `morpheus-store-sqlite`.
- **Inclus** : le nombre de connexions physiques et de vérifications de schéma par opération, la règle de
  construction des stores sous une portée, le refus d'imbrication des portées, la séquence de deux runtimes sur un
  même fil.
- **Exclus** : la politique de reprise sur contention (bail, minuteries), la pré-copie avant migration
  ([`sqlite-schema-history`](sqlite-schema-history.md)), le contenu des stores.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | An operation SHALL open one physical connection whichever transport carries it | une connexion physique et un contrôle de schéma par opération, sur CLI, MCP et HTTP | `[EXIGENCE]` |
| R2 | An adapter SHALL build a SQLite store only inside a connection scope | tout `new Sqlite…Store(` d'un adaptateur est sous une portée, sauf sites nommés avec leur raison | `[EXIGENCE]` |
| R3 | Scopes SHALL NOT nest, and sequential runtimes SHALL work | portée ouverte dans une portée : refus nommé ; deux runtimes successifs fonctionnent | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` **Un seul constructeur de stores par opération.** `SqliteOperationRuntime.open(chemin, recorder)`
ouvre la portée avant tout store, puis construit chaque store à la demande, une seule fois, sur la connexion logique
de la portée. Chaque transport enveloppe ce runtime dans son propre type (`ApiRuntime`, `CliRuntime`,
`MorpheusMcpRuntime`) : voir `.claude/rules/architecture-store.md` et ADR-0162.

`[EXISTANT VÉRIFIÉ]` **Refus d'imbrication.** `SqliteConnectionScope.NESTED_REFUSAL` vaut `SQLITE_CONNECTION_SCOPE_NESTED` ;
`SqliteConnectionScope.NestedScopeException` (sous-type d'`IllegalStateException`) porte le message
`SQLITE_CONNECTION_SCOPE_NESTED: a SQLite connection scope is already open on this thread, and scopes do not nest`.
Un runtime ouvert pendant qu'un autre l'est sur le même fil est refusé par ce message, et le premier reste utilisable.

`[EXISTANT VÉRIFIÉ]` **Sites hors portée, nommés.** `SqliteConnectionScopeUseArchitectureTest` tient deux listes
fermées : `SCOPE_OWNERS` (les classes qui ouvrent la portée elles-mêmes : `SqliteOperationRuntime`) et
`ONE_STORE_PER_OPERATION` (les classes qui construisent un seul store hors portée, avec le nombre de constructions et
l'opération servie : `CliProjectWriteCapabilityResolver`, `SqliteServerMaintenance`). Trois contrôles s'y ajoutent :
la portée s'ouvre avant la première construction (texte, commentaires retirés), une classe nommée n'ouvre jamais deux
stores ensemble dans un même `try`, et une règle sur le bytecode exige l'appel de `SqliteConnectionScope.open`.

`[EXISTANT VÉRIFIÉ]` **Ce que les tests de transport comptent.** Le compte est celui de la portée, lu sur le
`recorder` que le test passe (`SqliteConnectionScope.CONNECTIONS_OPENED`) : une connexion ouverte hors portée n'y
figure pas, et c'est la règle d'architecture ci-dessus qui la refuse là où elle s'écrit (javadoc de
`HttpRequestConnectionCountTest`, `AUD-QUA-17`).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Qui a le droit de construire un store, et sous quelle portée ? | CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Persistance ; Socle applicatif | R1, R2 | ci-dessous |
| Séquence | sequenceDiagram | Qui ouvre la connexion d'une opération, et où se compte-t-elle ? | Persistance ; les trois transports | R1, R3 | ci-dessous |
| États | stateDiagram-v2 | Par quels états passe la portée d'un fil ? | Persistance | R1, R3 | ci-dessous |
| Activité | flowchart | Comment le build juge-t-il une classe qui construit un store ? | Gates et preuves | R2 | ci-dessous |

Non applicables : classes (aucun type du domaine ni port ne porte la règle : la portée et le runtime sont des classes techniques,
montrées par les composants) ; persistance (aucune table n'est propre à cette capacité) ; paquets (la frontière
`adapter` / `runtime` est celle de [`sqlite-store-packages`](sqlite-store-packages.md)) ; cas d'utilisation, contexte et
déploiement (aucun acteur externe ni nœud : tout se passe dans un processus MORPHEUS).

### Qui a le droit de construire un store, et sous quelle portée ?

Type : diagramme de composants (flowchart) · Existant vérifié dans `SqliteOperationRuntime`, `SqliteStoreConnection` et
`SqliteConnectionScopeUseArchitectureTest` · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph transports["Transports"]
        cli["CliRuntime"]
        mcp["MorpheusMcpRuntime"]
        api["ApiRuntime"]
        resolver["CliProjectWriteCapabilityResolver"]
    end
    subgraph persistance["Persistance : morpheus-store-sqlite"]
        runtime["SqliteOperationRuntime"]
        scope["SqliteConnectionScope"]
        stores["stores Sqlite…Store"]
        opening["SqliteStoreConnection"]
        maintenance["SqliteServerMaintenance"]
    end
    ports{{"ports de l'application"}}
    db[("fichier SQLite")]
    cli --> runtime
    mcp --> runtime
    api --> runtime
    runtime -->|"ouvre avant tout store"| scope
    runtime -->|"construit à la demande"| stores
    stores -->|"implémentent"| ports
    stores --> opening
    opening -->|"emprunte si une portée est active"| scope
    scope -->|"une connexion physique"| db
    resolver -->|"un seul store, site nommé"| stores
    maintenance -->|"un seul store, site nommé"| stores
```

Les trois runtimes de transport enveloppent le même `SqliteOperationRuntime` et ne rendent que des ports. Les deux
sites nommés construisent un store unique sans ouvrir de portée : `SqliteStoreConnection` leur ouvre une connexion
propre, sauf si une portée est déjà active sur le fil.

### Qui ouvre la connexion d'une opération, et où se compte-t-elle ?

Type : diagramme de séquence · Existant vérifié dans `SqliteOperationRuntime`, `SqliteConnectionScope`,
`SqliteStoreConnection` et les trois `*ConnectionCountTest` · Exigences R1, R3.

```mermaid
sequenceDiagram
    participant T as Transport (CLI, MCP, HTTP)
    participant R as SqliteOperationRuntime
    participant S as SqliteConnectionScope
    participant X as Stores de l'opération
    participant DB as Fichier SQLite
    T->>R: open(chemin, recorder)
    R->>S: open(chemin, recorder)
    alt une portée est déjà ouverte sur ce fil
        S-->>T: NestedScopeException, SQLITE_CONNECTION_SCOPE_NESTED
        Note over S,DB: refusé avant d'ouvrir une connexion
    else aucune portée sur ce fil
        S->>DB: ouvrir la connexion physique (comptée)
        S-->>R: portée liée au fil
        T->>R: demander un premier port
        R->>X: construire le store
        X->>S: emprunter une connexion logique
        X->>DB: vérifier le schéma (compté une fois par portée)
        T->>R: demander un autre port
        R->>X: construire le store
        X->>S: emprunter, schéma déjà prêt
        T->>R: close()
        R->>X: fermer les stores, du dernier au premier
        R->>S: close()
        S->>DB: fermer la connexion physique
    end
```

Tous les stores d'une opération partagent la connexion de la portée. Le schéma n'est pas vérifié à l'ouverture de la
portée mais à la construction du **premier** store, qui marque la portée prête ; les suivants ne le revérifient pas.
Un store construit hors portée ouvrirait une connexion physique de plus, que ni la portée ni les tests de transport ne
comptent : la règle d'architecture (R2) est ce qui l'interdit.

### Par quels états passe la portée d'un fil ?

Type : machine à états · Existant vérifié dans `SqliteConnectionScope`, par `SqliteConnectionScopeTest`,
`SqliteConnectionScopeCloseFailureTest` et `SqliteOperationRuntimeConnectionTest` · Exigences R1, R3.

```mermaid
stateDiagram-v2
    [*] --> SansPortee
    SansPortee --> Ouverte: open
    Ouverte --> Ouverte: second open refusé par SQLITE_CONNECTION_SCOPE_NESTED
    Ouverte --> Ouverte: nettoyage en échec après commit, connexion physique remplacée
    Ouverte --> Quarantaine: remplacement impossible ou fermeture physique en échec
    Quarantaine --> Quarantaine: emprunt d'une connexion refusé
    Quarantaine --> SansPortee: close réessayé avec succès
    Ouverte --> SansPortee: close
    SansPortee --> [*]
```

Un refus d'imbrication laisse la première portée utilisable. Une fermeture en échec ne libère pas le fil : la portée
reste attachée, refuse tout nouvel emprunt et sa fermeture peut être réessayée. La fermeture ramène le fil à l'état sans
portée : un second runtime ouvert ensuite fonctionne, sur sa propre connexion.

### Comment le build juge-t-il une classe qui construit un store ?

Type : diagramme d'activité (flowchart) · Existant vérifié dans `SqliteConnectionScopeUseArchitectureTest` · Exigence R2.

```mermaid
flowchart TD
    A["Classe de production qui construit un store SQLite"] --> B{"Nommée dans ONE_STORE_PER_OPERATION ?"}
    B -->|"oui"| C{"Nombre de constructions égal au nombre déclaré, jamais deux stores ouverts ensemble ?"}
    C -->|"oui"| OK["Accepté"]
    C -->|"non"| E1["Échec : entrée périmée ou site qui a grandi"]
    B -->|"non"| D{"Ouvre une portée avant la première construction ?"}
    D -->|"non"| E2["Échec : la classe est nommée"]
    D -->|"oui"| F{"Le bytecode appelle SqliteConnectionScope.open ?"}
    F -->|"non"| E2
    F -->|"oui"| G{"Nommée dans SCOPE_OWNERS ?"}
    G -->|"oui"| OK
    G -->|"non"| E1
```

Le texte des sources, commentaires retirés, donne l'ordre des appels ; le bytecode donne l'appel réel. Les deux listes
sont comparées en égalité à ce qui est mesuré : une entrée qui ne sert plus échoue comme une entrée manquante.

## Écarts et questions ouvertes

- **Écart de vocabulaire** : R2 parle d'une liste fermée de « maintenance sites ». La liste du code,
  `ONE_STORE_PER_OPERATION` (`SqliteConnectionScopeUseArchitectureTest`), contient `SqliteServerMaintenance`, qui
  en est un, et `CliProjectWriteCapabilityResolver`, qui n'en est pas : sa raison écrite est une lecture de store
  faite depuis l'opération de son appelant, à l'intérieur de laquelle un runtime serait refusé comme portée imbriquée.
  Le code et la spec ne disent pas la même chose du second ; la spec n'est pas modifiée ici.
- **Preuve de R1 par transport** : le compte porte sur deux opérations par transport (liste des vues enregistrées,
  liste des paquets de politiques) et sur la portée, non sur le pilote JDBC. Aucun test ne compte les connexions
  d'un outil MCP, d'une commande ou d'une route autres que ces deux-là.
- **Comportement vérifié absent de la spec** : la portée doit s'ouvrir avant la première construction de store ; un
  site nommé n'ouvre jamais deux stores ensemble ; une base illisible reste l'échec `KnowledgeStoreException`
  (`SqliteOperationRuntimeConnectionTest#aDatabaseThatCannotBeOpenedIsStillTheKnowledgeStoreFailure`) et le runtime
  fermé refuse de construire un store (`IllegalStateException`, « the SQLite operation runtime is closed »).
- **Quarantaine absente de la spec** : une portée dont la connexion physique ne se ferme pas, ou ne peut être remplacée
  après un nettoyage en échec, refuse tout nouvel emprunt et reste refermable
  (`SqliteConnectionScopeCloseFailureTest#aFailedCloseKeepsTheScopeOpenRefusesFurtherWorkAndStaysRetryable`). Une
  connexion remplacée après un commit est une seconde connexion physique de la même opération, que le compteur voit :
  R1 dit « exactly one » sans nommer ce cas
  (`SqliteConnectionScopeTest#replacesPhysicalConnectionAfterCommittedCleanupFailureWithoutInvalidatingLogicalProxies`).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | An MCP tool call opens one connection | séquence ci-dessus | archive `2026-10-30-own-the-sqlite-connection-policy-in-one-place` | [`McpToolCallConnectionCountTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolCallConnectionCountTest.java)`#listingSavedViewsOpensOnePhysicalConnection`, `#listingPolicyPacksOpensOnePhysicalConnection` ; [`MorpheusMcpRuntimeConnectionTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusMcpRuntimeConnectionTest.java)`#oneRuntimeOpensOnePhysicalConnectionAndGivesItBack` |
| R1 | The transports agree | idem | idem | [`HttpRequestConnectionCountTest`](../../../morpheus-api/src/test/java/com/morpheus/api/HttpRequestConnectionCountTest.java)`#listingSavedViewsOpensOnePhysicalConnection` ; [`CliCommandConnectionCountTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandConnectionCountTest.java)`#listingSavedViewsOpensOnePhysicalConnection` ; [`SqliteOperationRuntimeConnectionTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteOperationRuntimeConnectionTest.java)`#everyStoreOfTheRuntimeSharesTheSameConnection` |
| R2 | A store built outside a scope fails the build | activité du gate, composants | idem | [`SqliteConnectionScopeUseArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SqliteConnectionScopeUseArchitectureTest.java)`#anAdapterClassThatBuildsStoresOpensAScopeOrIsNamedForItsSingleStore`, `#aClassThatBuildsAStoreCallsTheScopeOpeningOrIsNamedForItsSingleStore` |
| R2 | A stale exception fails the build | idem | idem | même classe, `#anAdapterClassThatBuildsStoresOpensAScopeOrIsNamedForItsSingleStore` (égalité exacte des sites nommés), `#theBytecodeRuleReachesTheOperationRuntimeAndEveryStoreItBuilds` |
| R3 | A nested scope is refused by name | machine à états, séquence | idem | [`SqliteConnectionScopeTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteConnectionScopeTest.java)`#rejectsNestedOrDifferentDatabaseScopeBorrow` ; `SqliteOperationRuntimeConnectionTest#aRuntimeOpenedWhileAnotherIsOpenIsRefusedByNameAndTheFirstStillWorks` |
| R3 | Two runtimes in sequence | idem | idem | [`MorpheusMcpRuntimeConnectionTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusMcpRuntimeConnectionTest.java)`#twoRuntimesBuiltOneAfterTheOtherOnOneThreadBothWork` ; `SqliteOperationRuntimeConnectionTest#aRuntimeOpenedWhileAnotherIsOpenIsRefusedByNameAndTheFirstStillWorks` (second runtime après fermeture du premier) |

## Sources

- ADR : [ARCH-0162](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md)
  (racines de composition nommées).
- Archive OpenSpec : `openspec/changes/archive/2026-10-30-own-the-sqlite-connection-policy-in-one-place/`.
- Règles du dépôt : `.claude/rules/architecture.md`, section « api / mcp → stores et providers concrets », et
  `.claude/rules/architecture-store.md`, section « store-sqlite ».
- Pages liées : [`sqlite-store-packages.md`](sqlite-store-packages.md), [`store-closed-refusal.md`](store-closed-refusal.md).
