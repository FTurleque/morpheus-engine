# Conception : résoudre une seule fois le répertoire d'un projet enregistré

**Profil :** complet — un code de sortie et un statut HTTP changent, et une règle répartie dans trois adaptateurs passe dans
l'application.

## Contexte

| Copie | Racine non `file` | Répertoire disparu | Dit le chemin |
|---|---|---|---|
| `ProjectWorkspace#of` (CLI) | 4 | 2 | oui |
| `MorpheusProjectSyncApiService#projectWorkspace` (HTTP) | 409 | 409, ou 400 sous racines autorisées | non |
| `McpProjectWorkspace#of` (MCP) | refus nommé | refus nommé | non, renvoie à `list_projects` |
| `MorpheusCompositionCli#sync` | non contrôlé | non contrôlé : « no supported real provider detected » | oui |

- [EXISTANT VÉRIFIÉ] `ProjectWorkspace#existingDirectory` sert aussi `projects add --workspace`, où 2 est la bonne réponse.
- [EXISTANT VÉRIFIÉ] `ApplicationTechnologyBoundaryArchitectureTest` réserve `java.nio.file.Files` à une liste de classes nommées
  qui ne fait que rétrécir ; `SafeWorkspaceFileResolver` en fait partie. `Path` est du vocabulaire (ADR-0150).
- [EXISTANT VÉRIFIÉ] `AllowedWorkspaceRoots#requireAllowedDirectory` refuse déjà un répertoire inexistant ou lié avant de tester
  l'appartenance à une racine : son message distingue un répertoire absent d'un répertoire présent hors des racines, tous deux en 400.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `registered-workspace-resolution` | Un répertoire de projet indisponible est un refus d'état | §Gestion des erreurs, D1, D3 |
| `registered-workspace-resolution` | Seule la CLI dit le chemin enregistré | §Sécurité, D2 |
| `registered-workspace-resolution` | Le répertoire d'un projet enregistré est résolu par un seul point de l'application | §Composants, D1, D4 |

## Composants et frontières

- **Application**, paquet `com.morpheus.application.provider` (celui de `ProjectRegistration`, qui enregistre la racine) :
  `RegisteredWorkspace` (à créer), méthode `directoryOf(ProjectStoreEntry)`, avec une surcharge qui reçoit l'admission de la surface
  (`Consumer<Path>`), appelée avant tout contrôle d'existence, et `RegisteredWorkspaceUnavailableException` (à créer).
- `SafeWorkspaceFileResolver` gagne une méthode statique `isExistingDirectory(Path)` : l'accès fichier reste dans une classe déjà
  nommée, la liste d'ADR-0150 ne change pas.
- **CLI** : `ProjectWorkspace#of` délègue et ajoute le chemin au message ; `MorpheusCompositionCli#sync` l'appelle.
- **HTTP** : `ApiProjectWorkspace#of` (à créer, `com.morpheus.api`), seule classe de l'adaptateur à demander le répertoire d'un projet,
  délègue en donnant pour admission `AllowedWorkspaceRoots#requireInsideRoots` (à créer), puis applique
  `requireAllowedDirectory` au répertoire résolu. `requireAllowedDirectory` commence par la même admission : l'enregistrement et le
  probe de plugin refusent aussi un chemin hors des racines par son texte, sans accès au disque. L'admission refuse de même, avant
  de le résoudre, un chemin Windows qui a une racine sans être absolu (`Q:x`) : le résoudre lève une `IOError` quand le lecteur
  n'est pas monté. Sans racines autorisées, `MorpheusProjectRegistryApiService#existingDirectory` et
  `ProjectWorkspace#existingDirectory` acceptent un tel chemin quand il mène à un répertoire, et refusent un lecteur absent comme un
  répertoire inexistant.
- **MCP** : `McpProjectWorkspace#of` délègue et ajoute le renvoi à `list_projects`.

Cherché avant de créer : le JDK (`Path`, `Files`) ne porte pas le refus ; `ProjectRegistration` reçoit un chemin déjà vérifié ;
`LocalSourceInventoryScanner` rend un scan incomplet pour une racine absente, trop tard et sans la distinguer d'une source
illisible ; `CliProjectSelection` localise le répertoire courant, pas celui du projet.

## Modèle de domaine et invariants

`RegisteredWorkspaceUnavailableException` étend `IllegalStateException`, que les trois transports classent déjà comme état. Son
message nomme le projet et le cas, jamais le chemin ; l'accesseur `registeredRoot()` rend la racine à la CLI, et
`directoryGone()` dit au MCP quand son renvoi à `list_projects` a un sens. Une racine écrite sur une autre plateforme, que `Path`
refuse, est un répertoire disparu ; l'exception du JDK n'est pas gardée comme cause, son message est le chemin.

- `project workspace is not a local directory: <id> is registered with the scheme <schéma>` ;
- `project workspace is no longer a directory: <id>`.

## Traitements et interactions

Projet trouvé, provider enregistré trouvé, racine traduite, admission de la surface, existence, politique HTTP complète, puis scan.
`composition sync` n'a pas de provider enregistré à trouver : il interroge les providers une fois le répertoire résolu. La normalisation reste lexicale
(ADR-0174) : aucune remontée, aucun `toRealPath`.

## États et transitions

Sans objet : rien n'est écrit.

## Contrats d'interface

Codes de `CliExitCode` et formes de réponse inchangés. OpenAPI : 409 est déclaré pour `POST /projects/{projectId}/sync`.

## Persistance et intégrité

Sans objet : la racine enregistrée est lue, jamais réécrite.

## Transactions, concurrence et idempotence

Le répertoire peut disparaître entre le contrôle et le scan : le scan rend alors un échec de lecture, comme aujourd'hui. Le contrôle
donne un meilleur message, il n'est pas une garantie.

## Sécurité et isolation

Un client distant n'apprend pas quels répertoires le serveur possède hors de ses racines autorisées. L'admission décide avant tout
contrôle d'existence, sur le chemin : hors des racines, le même 400 « workspace is outside the server-configured allowed roots »
répond à un répertoire présent et à un répertoire absent ; sous une racine, l'admission descend composant par composant,
s'arrête au premier qui est absent et refuse au premier lien ou à la première jonction, même rompus, sans rien demander de ce qui est
dessous. La cible d'un lien symbolique n'est pas ouverte ; celle d'une jonction l'est, pour la reconnaître, et le refus est le même
qu'elle existe ou non. Une racine configurée dont l'orthographe ne mène plus au répertoire du démarrage est refusée, et il suffit
qu'une des racines qui contiennent le chemin l'admette. Un composant illisible n'est pas un lien : « cannot canonicalize requested
workspace ». Sans elle, l'ordre « existence puis politique » rendrait 409 pour un répertoire
absent et 400 pour un répertoire présent. La politique complète passe ensuite, avant toute lecture. Le message ne porte aucun chemin, donc
`BoundaryFailureMessage` n'a rien à masquer. L'appartenance aux racines, le rejet des liens et le contrôle de substitution restent à
`AllowedWorkspaceRoots`.

## Gestion des erreurs et reprise

`IllegalStateException` : 4 par `CliCommandRun#refuse`, 409 par `MorpheusHttpFailureResponses`, refus d'outil par les
gestionnaires de `sync_project` et `analyze_change`. L'utilisateur restaure le répertoire, puis relance ; la base n'a pas
changé.

## Observabilité

Sans objet : un refus prévu n'est pas compté comme erreur interne.

## Performance et stratégie de mesure

Sans objet : un test d'existence, déjà fait par chaque copie.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer. Un script qui lisait 2 pour un répertoire disparu lit 4. Retour arrière : revenir au code précédent.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui traduit la racine d'un projet en répertoire ? | CLI, HTTP, MCP, Ingestion et publication | `registered-workspace-resolution` › Le répertoire d'un projet enregistré est résolu par un seul point de l'application | `docs/developer/specifications/registered-workspace-resolution.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il quand le répertoire a disparu ? | Surface, Application, Système de fichiers | `registered-workspace-resolution` › les trois exigences | `docs/developer/specifications/registered-workspace-resolution.md` |
| Activité ou décision | flowchart (activité) | Non applicable : les deux refus successifs sont portés par l'`alt` de la séquence | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : une classe sans état et une exception, sans port ni relation nouvelle | | | |
| États | stateDiagram-v2 (UML) | Non applicable : rien n'est écrit | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : `provider` gagne une arête vers `files`, dessinée dans la vue des composants ; aucun module n'en gagne | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun acteur ni commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui traduit la racine d'un projet en répertoire ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (traits pleins) et cible (pointillés) · Exigences : `registered-workspace-resolution` › Le répertoire d'un projet enregistré est résolu par un seul point de l'application

```mermaid
flowchart LR
    cli["ProjectWorkspace"]
    comp["MorpheusCompositionCli"]
    api["MorpheusProjectSyncApiService,<br/>puis ApiProjectWorkspace (à créer)"]
    mcp["McpProjectWorkspace"]
    roots["AllowedWorkspaceRoots"]
    fs[("système de fichiers")]
    subgraph app["morpheus-application"]
        reg["provider.RegisteredWorkspace (à créer)"]
        safe["files.SafeWorkspaceFileResolver"]
    end
    cli --> fs
    api --> fs
    mcp --> fs
    comp -->|"sans contrôle"| fs
    api -->|"admission, puis politique complète"| roots
    cli -.-> reg
    comp -.-> cli
    api -.-> reg
    mcp -.-> reg
    reg -.->|"isExistingDirectory"| safe
    safe --> fs
```

Les quatre flèches pleines des transports vers le système de fichiers disparaissent (la CLI garde l'accès de
`ProjectWorkspace#existingDirectory`, pour le chemin que l'appelant fournit). `AllowedWorkspaceRoots` garde la sienne, non dessinée.

### Que se passe-t-il quand le répertoire a disparu ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : les trois exigences de `registered-workspace-resolution`

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Utilisateur, client ou agent
    participant Surface as MorpheusProjectCli, MorpheusProjectSyncApiService ou MorpheusProjectMcpTools
    participant Racine as RegisteredWorkspace
    participant Fichiers as SafeWorkspaceFileResolver
    participant Sync as ProjectSynchronization
    participant Store as SyncStateStore
    Appelant->>Surface: synchroniser le projet P
    Surface->>Racine: directoryOf(P)
    alt racine d'un autre schéma que file
        Racine-->>Surface: RegisteredWorkspaceUnavailableException
        Surface-->>Appelant: 4, 409 ou erreur d'outil, schéma nommé
    else racine locale
        opt HTTP distant
            Racine->>Surface: admission(racine normalisée)
            Note over Surface: hors des racines autorisées ou par un lien : 400, que le répertoire existe ou non
        end
        Racine->>Fichiers: isExistingDirectory(racine normalisée)
        alt répertoire disparu
            Racine-->>Surface: RegisteredWorkspaceUnavailableException
            Surface-->>Appelant: 4 avec le chemin, 409 ou erreur d'outil sans chemin
        else répertoire présent
            Racine-->>Surface: répertoire
            Note over Surface: HTTP distant applique ici toute la politique d'AllowedWorkspaceRoots
            Surface->>Sync: synchronize
            Sync->>Store: plan préparé puis clos
            Sync-->>Surface: reçu
            Surface-->>Appelant: reçu
        end
    end
```

Le store de synchronisation n'est atteint que par la dernière branche : un refus n'écrit rien.

## Décisions

### D1 : un résolveur dans l'application, l'accès fichier dans une classe déjà nommée
- **Nature** : [PROPOSITION]
- **Exigences servies** : `registered-workspace-resolution` › Le répertoire d'un projet enregistré est résolu par un seul point de l'application
- **Choix** : `RegisteredWorkspace` dans `provider`, qui demande l'existence à `SafeWorkspaceFileResolver`.
- **Alternatives écartées** : ajouter `RegisteredWorkspace` à la liste d'ADR-0150 (exige un ADR consolidé, pour un seul appel) ; un
  port de système de fichiers (une implémentation, aucun remplacement probable) ; une classe partagée dans un adaptateur (les
  transports sont frères).
- **Compromis** : `SafeWorkspaceFileResolver` gagne une méthode qui ne passe pas par une instance confinée.
- **ADR** : ADR-0150 et ADR-0174, appliqués.

### D2 : le chemin est une donnée de l'exception, pas de son message
- **Nature** : [PROPOSITION]
- **Exigences servies** : `registered-workspace-resolution` › Seule la CLI dit le chemin enregistré
- **Choix** : message sans chemin, accesseur lu par la seule CLI.
- **Alternatives écartées** : message complet masqué par le filtre de frontière (le renvoi MCP « voir `list_projects` » vaut mieux
  qu'un chemin caviardé).
- **Compromis** : un journal qui n'imprime que le message n'a pas le chemin.
- **ADR** : non concerné.

### D3 : admission du chemin, existence, politique complète
- **Nature** : [PROPOSITION]
- **Exigences servies** : `registered-workspace-resolution` › Un répertoire de projet indisponible est un refus d'état
- **Choix** : HTTP donne au résolveur l'admission d'`AllowedWorkspaceRoots`, qui juge le chemin sans dire si un répertoire s'y trouve ;
  le résolveur contrôle ensuite l'existence ; HTTP applique enfin la politique complète au répertoire.
- **Alternatives écartées** : politique complète d'abord, comme avant (un répertoire disparu rend 400, une erreur d'appel, pour un
  état du serveur) ; existence d'abord, politique ensuite (409 ou 400 dirait à un client distant si un répertoire existe hors des
  racines autorisées).
- **Compromis** : la politique distante parcourt le chemin deux fois.
- **ADR** : non concerné.

### D4 : règle ArchUnit à liste nommée
- **Nature** : [PROPOSITION]
- **Exigences servies** : `registered-workspace-resolution` › Le répertoire d'un projet enregistré est résolu par un seul point de l'application
- **Choix** : aucune classe de transport n'appelle `ProjectStoreEntry#rootLocator`, sauf `CliProjectSelection` (compare au
  répertoire courant), `MorpheusProjectCli`, `MorpheusProjectMcpTools` et `MorpheusProjectRegistryApiService` (affichent la racine
  ou son nom). Dans `morpheus-api`, seule `ApiProjectWorkspace` appelle `RegisteredWorkspace#directoryOf` : une autre classe lirait
  hors des racines autorisées.
- **Alternatives écartées** : interdire `Files` aux transports (ils en ont d'autres usages légitimes) ; assertion textuelle (la
  propriété est un appel compilé).
- **Compromis** : une classe de la liste pourrait résoudre la racine sans être vue ; la revue le lit.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Répertoire disparu : 400 en HTTP sous racines autorisées, ce que l'audit ne relève pas | `AllowedWorkspaceRoots#requireAllowedDirectory` | `MorpheusProjectSyncApiService#projectWorkspace` | D3 |
| `composition sync` attribue un répertoire disparu à l'absence de provider | `MorpheusCompositionCli#sync` | `ProjectWorkspace#of` | groupe 2 des tâches |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un répertoire de projet indisponible est un refus d'état | Répertoire disparu par la CLI | `MorpheusCliTest`, `MorpheusCompositionCliTest` | à écrire |
| idem | Répertoire disparu par HTTP, avec ou sans racines autorisées | `MorpheusProjectSyncDisclosureTest` | à écrire (cas avec racines) |
| idem | Racine non locale | `RegisteredWorkspaceTest`, `SynchronizationRefusalOnEverySurfaceTest` ; `MorpheusProjectMcpToolsTest` | à écrire ; existant pour MCP |
| idem | Chemin fourni par l'appelant | `MorpheusCliTest` | à écrire |
| Seule la CLI dit le chemin enregistré | Refus relayé à un client distant ; Refus relayé à un agent | `MorpheusProjectSyncDisclosureTest` ; `MorpheusProjectMcpToolsTest`, `QualityAndChangeAnalysisMcpToolsTest` | existant |
| Le répertoire d'un projet enregistré est résolu par un seul point de l'application | Un transport résout lui-même la racine | `RegisteredWorkspaceHasOneResolverArchitectureTest`, violation plantée | à écrire |
| idem | Répertoire hors des racines autorisées | `MorpheusProjectSyncDisclosureTest`, `AllowedWorkspaceRootsTest`, `MorpheusRemoteHttpServerTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/registered-workspace-resolution.md` (à créer, à indexer) ; `docs/user/CLI.md` (dépannage de `sync` et
§19) ; notes de la version en préparation (`docs/user/UPGRADE_1_2_6.md`).

## Questions ouvertes

Aucune.
