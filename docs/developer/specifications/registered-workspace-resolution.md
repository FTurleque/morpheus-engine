# Répertoire d'un projet enregistré (`registered-workspace-resolution`)

Spec de référence : [`openspec/specs/registered-workspace-resolution/spec.md`](../../../openspec/specs/registered-workspace-resolution/spec.md) · Changement
`2026-12-30-resolve-the-registered-workspace-once-in-the-application` · Relevé du 2026-12-30.

## Objet et périmètre

Un projet est enregistré avec une racine. Cette capacité dit comment cette racine devient le répertoire que MORPHEUS lit, ce que
chaque surface répond quand elle ne le peut pas, et qui apprend le chemin.

- **Acteurs** : l'utilisateur de la CLI, propriétaire du poste ; un client HTTP, local ou distant ; un agent MCP ; le contributeur qui
  ajoute une opération qui lit les sources d'un projet.
- **Inclus** : `sync`, `analyze-change` et `composition sync` ; `POST /projects/{projectId}/sync` et
  `GET /projects/{projectId}/changes/{changeId}/analysis` ; `sync_project` et `analyze_change`.
- **Exclus** : le chemin que l'appelant fournit pour enregistrer un projet, dont le refus reste un refus d'appel ; le choix du projet
  depuis le répertoire courant ([`cli-project-resolution`](cli-project-resolution.md)) ; la capacité d'écriture sur un changement, qui
  rend « non autorisé » avec sa raison, sans le chemin, quand la racine n'est pas locale, n'est pas un chemin de cette plateforme ou
  n'est plus reconnue par son provider ; ce qu'un scan refuse une fois le répertoire trouvé
  ([`project-synchronization`](project-synchronization.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Un répertoire de projet indisponible est un refus d'état | 4, 409 ou erreur d'outil, avant tout scan et sans effet persisté ; le refus nomme le projet et le cas | `[EXIGENCE]` |
| R2 | Seule la CLI dit le chemin enregistré | HTTP et MCP nomment le projet, jamais le chemin | `[EXIGENCE]` |
| R3 | Le répertoire d'un projet enregistré est résolu par un seul point de l'application | `RegisteredWorkspace` ; un transport ne lit pas la racine, hors d'une liste nommée ; la politique distante s'applique avant toute lecture | `[EXIGENCE]` |

## Comportement détaillé

| Cas | Message de l'application | CLI | HTTP | MCP |
|---|---|---|---|---|
| la racine n'est pas locale | `project workspace is not a local directory: <id> is registered with the scheme <schéma>` | 4, suivi de la racine | 409 `STATE_CONFLICT` | `isError: true` |
| la racine n'est plus un répertoire | `project workspace is no longer a directory: <id>` | 4, suivi de la racine | 409 `STATE_CONFLICT` | `isError: true`, renvoi à `list_projects` |
| le répertoire est hors des racines autorisées, ou atteint par un lien, serveur distant seulement | — | — | 400 `BAD_REQUEST` | — |
| `projects add --workspace` nomme un répertoire absent | — | 2 | — | — |

- **Ordre** `[EXISTANT VÉRIFIÉ]` : provider et projet vérifiés, snapshot `ACTIVE` vérifié si l'opération le lit, puis répertoire. Un
  refus n'écrit rien : le plan de synchronisation n'est pas préparé.
- **Résolution** : le schéma doit être `file`. Le chemin est rendu absolu et normalisé lexicalement (ADR-0174) : aucun lien n'est suivi
  pour le former, aucune remontée n'est faite. Un chemin que la plateforme refuse, parce que la base vient d'une autre, est un
  répertoire disparu.
- **Le chemin est une donnée, pas le message (R2)** : `RegisteredWorkspaceUnavailableException` ne porte pas le chemin dans son message ;
  `registeredRoot()` le rend. Seule la CLI l'appelle, parce que son utilisateur restaure ou déplace ce répertoire.
- **Serveur distant (R3)** : `ApiProjectWorkspace` est la seule classe de l'adaptateur HTTP qui demande le répertoire d'un projet, et lui
  applique `AllowedWorkspaceRoots` deux fois. L'admission juge le chemin avant tout contrôle d'existence :
  un répertoire présent et un répertoire absent hors des racines reçoivent le même refus. Sous une racine, elle descend composant par
  composant, s'arrête au premier qui est absent et refuse au premier lien ou à la première jonction, même rompus, sans rien demander
  de ce qui est dessous. La cible d'un lien symbolique n'est pas ouverte ; celle d'une jonction l'est, pour la reconnaître, et le
  refus est le même qu'elle existe ou non. Il suffit qu'une des racines qui contiennent le chemin l'admette. La politique complète, avec le chemin réel, passe ensuite, avant toute
  lecture. Un répertoire disparu sous une racine est donc un 409, comme sans racines.
- **Composition** : `composition sync` résout le répertoire avant d'interroger un provider ; un répertoire disparu n'est plus attribué à
  l'absence de provider.
- **Fenêtre** : le répertoire peut disparaître entre le contrôle et le scan. Le scan échoue alors de lui-même ; le contrôle donne un
  meilleur message, il n'est pas une garantie.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui traduit la racine d'un projet en répertoire ? | CLI ; HTTP ; MCP ; Ingestion et publication | R3 | [ci-dessous](#qui-traduit-la-racine-dun-projet-en-répertoire-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il quand le répertoire a disparu ? | surface ; application ; système de fichiers | R1, R2, R3 | [ci-dessous](#que-se-passe-t-il-quand-le-répertoire-a-disparu-) |

Non applicables : activité (les refus successifs sont dans la séquence) ; classes (une classe sans état et une exception) ; états et
persistance (rien n'est écrit) ; paquets (`provider` dépend de `files`, montré par les composants) ; cas d'utilisation, déploiement et
contexte (aucun acteur, processus ni système externe propre).

### Qui traduit la racine d'un projet en répertoire ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R3.

```mermaid
flowchart LR
    subgraph transports["Transports"]
        cli["CLI :<br/>ProjectWorkspace"]
        api["HTTP :<br/>ApiProjectWorkspace"]
        mcp["MCP :<br/>McpProjectWorkspace"]
        roots["AllowedWorkspaceRoots"]
    end
    subgraph app["morpheus-application"]
        reg["provider.RegisteredWorkspace"]
        safe["files.SafeWorkspaceFileResolver"]
    end
    fs[("système de fichiers")]
    cli --> reg
    api --> reg
    mcp --> reg
    reg -->|"isExistingDirectory"| safe
    safe --> fs
    api -->|"admission, puis politique complète"| roots
    roots --> fs
```

- Aucun transport ne lit `ProjectStoreEntry#rootLocator` pour trouver un répertoire :
  `RegisteredWorkspaceHasOneResolverArchitectureTest` nomme ceux qui la lisent pour autre chose, avec leur raison. La même classe refuse qu'une autre classe HTTP qu'`ApiProjectWorkspace` demande ce répertoire.
- `ProjectWorkspace` garde un accès propre au système de fichiers, non dessiné : le chemin que `projects add` reçoit.

### Que se passe-t-il quand le répertoire a disparu ?

Type : sequenceDiagram · Existant vérifié · Exigences R1, R2, R3.

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Utilisateur, client ou agent
    participant Surface as ProjectWorkspace, ApiProjectWorkspace ou McpProjectWorkspace
    participant Racine as RegisteredWorkspace
    participant Fichiers as SafeWorkspaceFileResolver
    participant Sync as ProjectSynchronization
    Appelant->>Surface: synchroniser le projet P
    Surface->>Racine: directoryOf(P)
    alt racine d'un autre schéma que file
        Racine-->>Surface: RegisteredWorkspaceUnavailableException
        Surface-->>Appelant: 4, 409 ou erreur d'outil, schéma nommé
    else racine locale
        opt serveur distant
            Racine->>Surface: admission du chemin
            Note over Surface: hors des racines ou par un lien : 400, que le répertoire existe ou non
        end
        Racine->>Fichiers: isExistingDirectory(chemin normalisé)
        alt répertoire disparu
            Racine-->>Surface: RegisteredWorkspaceUnavailableException
            Surface-->>Appelant: 4 avec le chemin, 409 ou erreur d'outil sans chemin
        else répertoire présent
            Racine-->>Surface: répertoire
            Note over Surface: serveur distant : politique complète, chemin réel compris
            Surface->>Sync: synchronize
            Sync-->>Surface: reçu
            Surface-->>Appelant: reçu
        end
    end
```

Rien n'est écrit avant la dernière branche.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Une classe de la liste nommée pourrait résoudre la racine sans que la règle le voie : la revue le lit.
- `[EXISTANT VÉRIFIÉ]` Un projet enregistré sous une autre casse que celle du disque Windows est admis, mais la publication distante
  compare la racine enregistrée au chemin réel et refuse alors une identité de projet en conflit (409).

## Traçabilité

| Exigence | Scénario | Diagramme | Preuve |
|---|---|---|---|
| R1 | Répertoire disparu par la CLI | séquence | [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#aProjectWhoseDirectoryIsGoneIsAStateErrorThatNamesTheProjectAndItsPathAndChangesNothing` ; [`MorpheusCompositionCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/MorpheusCompositionCliTest.java)`#aProjectWhoseDirectoryIsGoneIsRefusedByNameAndKeepsItsComposition` |
| R1 | Répertoire disparu par HTTP, avec ou sans racines autorisées | séquence | [`MorpheusProjectSyncDisclosureTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusProjectSyncDisclosureTest.java)`#aProjectWhoseDirectoryIsGoneIsTheSameRefusalOfStateWithAndWithoutAllowedRoots` ; serveur distant réel : [`MorpheusRemoteHttpServerTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteHttpServerTest.java)`#remoteFacadeRequiresBearerEnforcesRolesAndBoundsConcurrency` |
| R1 | Racine non locale | séquence | les trois surfaces : [`SynchronizationRefusalOnEverySurfaceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/SynchronizationRefusalOnEverySurfaceTest.java)`#everyNamedRefusalOfASynchronizationIsARefusalOfStateOnTheThreeSurfaces` ; sans interroger de provider : `MorpheusCompositionCliTest#aProjectWhoseRootIsNotLocalIsRefusedByItsSchemeBeforeAnyProviderIsAsked` |
| R1 | Chemin fourni par l'appelant | — | `MorpheusCliTest#aRegistrationOfADirectoryThatDoesNotExistIsAUsageErrorAndRegistersNothing` |
| R2 | Refus relayé à un client distant | séquence | `MorpheusProjectSyncDisclosureTest`, `MorpheusRemoteHttpServerTest`, mêmes méthodes ; chemin exigé de la CLI et refusé ailleurs : `SynchronizationRefusalOnEverySurfaceTest` |
| R2 | Refus relayé à un agent | séquence | [`MorpheusProjectMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusProjectMcpToolsTest.java), [`QualityAndChangeAnalysisMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/QualityAndChangeAnalysisMcpToolsTest.java) |
| R3 | Un transport résout lui-même la racine | composants | [`RegisteredWorkspaceHasOneResolverArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RegisteredWorkspaceHasOneResolverArchitectureTest.java)`#aTransportThatIsNotNamedDoesNotReadTheRegisteredRootOfAProject`, `#everyNamedTransportStillReadsTheRegisteredRootOfAProject`, `#onlyTheClassThatAppliesTheAllowedRootsAsksForTheDirectoryInTheHttpAdapter` |
| R3 | Répertoire hors des racines autorisées | séquence | `MorpheusProjectSyncDisclosureTest#aDirectoryOutsideTheAllowedRootsIsRefusedAlikeWhetherItExistsOrNot`, `#aSymbolicLinkInsideAnAllowedRootIsRefusedAlikeWhateverItLeadsTo`, `#aJunctionInsideAnAllowedRootIsRefusedAlikeWhateverItLeadsTo`, `#theCompletePolicyStillDecidesOnAnExistingDirectoryTheAdmissionLetsThrough` ; admission seule : [`AllowedWorkspaceRootsTest`](../../../morpheus-api/src/test/java/com/morpheus/api/AllowedWorkspaceRootsTest.java) |

Le résolveur lui-même est prouvé par
[`RegisteredWorkspaceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/provider/RegisteredWorkspaceTest.java).

## Sources

- Décisions : ADR-0174 (la racine est le chemin fourni), ADR-0150 (accès fichier de l'application), ADR-0186 (codes de sortie),
  ADR-0162 (racines de composition).
- Pages liées : [`project-synchronization`](project-synchronization.md), [`mcp-project-bootstrap`](mcp-project-bootstrap.md),
  [`named-entity-resolution`](named-entity-resolution.md) ; [`CLI.md`](../../user/CLI.md#19-codes-de-sortie),
  [`REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md#autorité-filesystem-des-workspaces).
