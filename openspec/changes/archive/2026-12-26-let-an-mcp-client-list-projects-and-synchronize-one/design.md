# Conception : laisser un client MCP lister les projets et en synchroniser un

**Profil :** complet — deux outils MCP sont ajoutés à une surface publique.

## Contexte

- [EXISTANT VÉRIFIÉ] `MorpheusMcpServer#toolSpecifications` assemble les outils de onze classes de capacité ;
  `catalogueTools` refuse un outil défini sans classe, ou servi sans définition.
- [EXISTANT VÉRIFIÉ] `McpCatalogTool#answer` ouvre un `MorpheusMcpRuntime` par appel et traduit
  `IllegalArgumentException` et `KnowledgeStoreException` par `McpToolFailure#result`.
- [EXISTANT VÉRIFIÉ] `MorpheusProjectCli` liste par `runtime.snapshots().listProjects()` ; le runtime MCP expose le même
  port `snapshots()`.
- [EXISTANT VÉRIFIÉ] ADR-0162 : `mcp` construit son runtime à partir de `store-sqlite` par des racines de composition
  nommées ; les providers lui sont remis par le câblage (`PackagedProviders#catalog`, `morpheus-cli`).
- Motivation : voir `proposal.md`, section Why.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `mcp-project-bootstrap` | Le serveur MCP liste les projets enregistrés | §Composants, D1, D2 |
| `mcp-project-bootstrap` | Le serveur MCP synchronise un projet enregistré sur demande explicite | §Traitements, D3, D4 |
| `mcp-project-bootstrap` | Le serveur MCP n'enregistre aucun projet | §Sécurité, D5 |

## Composants et frontières

- **Cible** : `com.morpheus.mcp.MorpheusProjectMcpTools`, classe de capacité (ADR-0149) qui sert `list_projects` et
  `sync_project`. Elle reçoit le chemin de base, l'`OperationalRecorder` et le `PublishableProviderCatalog`.
- `MorpheusMcpServer#build` et `#run` reçoivent le catalogue des providers du lanceur (`MorpheusMain`).
- Frontières : `AdapterCompositionRootArchitectureTest` (la nouvelle classe passe par la racine existante du runtime MCP,
  elle n'en devient pas une) ; `project-ingestion-port` › No transport class SHALL construct a specification provider ;
  la règle du changement de synchronisation (aucun transport ne dépend du planificateur).

## Modèle de domaine et invariants

Sans objet : `ProjectStoreEntry` et `ProjectSynchronizationReceipt` sont lus tels quels.

## Traitements et interactions

Voir la séquence. `list_projects` ne construit aucun provider et n'ouvre aucun workspace.

## États et transitions

Sans objet : aucun cycle de vie nouveau.

## Contrats d'interface

- `list_projects` : aucun argument obligatoire ; `offset` et `limit` facultatifs aux bornes du catalogue
  (`MorpheusMcpToolCatalog.MAX_LIMIT`), page au vocabulaire commun (ADR-0151).
- `sync_project` : `projectId` obligatoire ; `revision` facultatif, comme `--revision`. Pas de `force` :
  la CLI garde seule la reconstruction forcée.
- Reçu : celui du cas d'usage, sérialisé en JSON canonique par `McpCatalogTool#json`.
- Manifeste : colonnes MCP de `project.list` et `project.sync` (skill `public-capability`).

## Persistance et intégrité

Sans objet : aucun schéma ne change.

## Transactions, concurrence et idempotence

Deux `sync_project` concurrents sur un même projet : le second rencontre `SyncStateConflictException`, traduite en échec
d'outil nommé. Aucune publication partielle (DATA-0143).

## Sécurité et isolation

- Le modèle ne fournit jamais de chemin : `sync_project` lit le `rootLocator` enregistré. L'enregistrement reste hors MCP.
- Le contenu du workspace reste non fiable (SEC-0157) ; les bornes d'ingestion existantes s'appliquent
  (`provider-ingestion-budget`).
- Les diagnostics rendus au client MCP sont ceux d'un appelant local (même poste, STDIO) : projection locale.

## Gestion des erreurs et reprise

Tout échec est un résultat d'outil (`mcp-tool-failure-contract`), la session reste ouverte, le snapshot `ACTIVE` reste en
place.

## Observabilité

Les deux outils comptent leurs lectures et écritures sur l'`OperationalRecorder` du processus, comme les autres.

## Performance et stratégie de mesure

Aucune borne propre : l'échéance commune des handlers s'applique. La durée d'une synchronisation de ce dépôt est consignée
par la tâche 4.7, sans seuil.

## Compatibilité, migration et retour arrière

Ajout pur : un client existant voit deux outils de plus. Retour arrière : retirer la classe et remettre les sentinelles.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Où la nouvelle classe se place-t-elle, et qui lui remet les providers ? | Serveur MCP, CLI et câblage, Ingestion et publication, Persistance | les trois exigences | page durable ; `docs/developer/MCP.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que fait `sync_project` de l'appel au reçu, et sur un refus ? | Serveur MCP, cas d'usage | Le serveur MCP synchronise un projet enregistré sur demande explicite | page durable |
| Activité ou décision | flowchart (activité) | Non applicable : aucune règle de décision au-delà de l'`alt` de la séquence | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type ni port nouveau | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : `morpheus-mcp` dépend déjà de `morpheus-application` ; aucune arête nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Que peut faire un assistant seul, et que lui refuse-t-on ? | Serveur MCP | les trois exigences | arc42 §6.3 |
| Déploiement | flowchart (déploiement) | Non applicable : même processus STDIO, même base | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe nouveau | | | |

### Où la nouvelle classe se place-t-elle, et qui lui remet les providers ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `mcp-project-bootstrap`

```mermaid
flowchart TB
    subgraph cablage["CLI et câblage"]
        main["morpheus-cli : MorpheusMain"]
        packaged["PackagedProviders"]
    end
    subgraph mcp["Serveur MCP"]
        server["MorpheusMcpServer"]
        tools["MorpheusProjectMcpTools (cible)"]
        runtime["MorpheusMcpRuntime"]
    end
    subgraph application["Application"]
        usecase["ProjectSynchronization"]
        snapshots{{"port SpecificationKnowledgeStore"}}
    end
    subgraph persistance["Persistance"]
        sqlite["morpheus-store-sqlite"]
    end
    main --> server
    main --> packaged
    main -.->|"remet le catalogue (cible)"| server
    server -.-> tools
    tools -.-> runtime
    tools -.->|"sync_project"| usecase
    tools -.->|"list_projects"| snapshots
    runtime --> sqlite
    sqlite -->|"implémente"| snapshots
```

La classe ne construit ni provider ni store : elle reçoit le premier du câblage et obtient le second par le runtime.

### Que fait `sync_project` de l'appel au reçu, et sur un refus ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `mcp-project-bootstrap` › Le serveur MCP synchronise un projet enregistré sur demande explicite

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client MCP
    participant Tools as MorpheusProjectMcpTools
    participant Frame as McpCatalogTool
    participant UC as ProjectSynchronization
    Client->>Tools: tools/call sync_project
    Tools->>Frame: answerOnceRead(arguments)
    alt argument refusé
        Frame-->>Client: échec d'outil, base non ouverte
    else projet inconnu
        Frame-->>Client: échec d'outil, projet introuvable
    else lecture refusée par le provider
        Tools->>UC: synchronize
        UC-->>Tools: refus avec diagnostics
        Tools-->>Client: échec d'outil, ACTIVE inchangé
    else nominal
        Tools->>UC: synchronize
        UC-->>Tools: reçu
        Tools-->>Client: reçu en JSON canonique
    end
```

Aucune branche ne ferme la session.

### Que peut faire un assistant seul, et que lui refuse-t-on ?

Type : flowchart (cas d'utilisation, adaptation UML) · Portée : cible · Exigences : les trois exigences de `mcp-project-bootstrap`

```mermaid
flowchart LR
    agent["Assistant de code"]
    humain["Utilisateur"]
    subgraph morpheus["MORPHEUS"]
        lister(["Lister les projets"])
        rafraichir(["Synchroniser un projet"])
        lire(["Lire exigences et changements"])
        enregistrer(["Enregistrer un workspace"])
    end
    agent -->|"MCP, READ"| lister
    agent -->|"MCP, WRITE"| rafraichir
    agent -->|"MCP, READ"| lire
    humain -->|"CLI ou HTTP"| enregistrer
    agent -. "refusé" .-x enregistrer
    lire -.->|"include"| lister
```

## Décisions

### D1 : une classe de capacité nouvelle
- **Nature** : [DÉCISION]
- **Exigences servies** : `mcp-project-bootstrap` › Le serveur MCP liste les projets enregistrés
- **Choix** : `MorpheusProjectMcpTools`, une famille du manifeste, une classe (ADR-0149).
- **Alternatives écartées** : loger les outils dans `MorpheusSyncStatusMcpTools` (mêlerait une écriture à une lecture).
- **Compromis** : une douzième classe assemblée par `toolSpecifications`.
- **ADR** : ADR-0149 couvre.

### D2 : la forme publique d'un projet a un seul propriétaire
- **Nature** : [DÉCISION]
- **Exigences servies** : `mcp-project-bootstrap` › Le serveur MCP liste les projets enregistrés ; `public-payload-convergence` › A domain type shown on more than one transport SHALL have one public shape
- **Choix** : projeter par `PublicPayloads`. [EXISTANT VÉRIFIÉ] il ne porte pas de projection de projet aujourd'hui :
  l'y ajouter et la faire utiliser par la CLI et l'API dans ce changement.
- **Alternatives écartées** : un record propre à MCP (troisième copie, refusée par la capacité citée).
- **Compromis** : touche deux adaptateurs existants.
- **ADR** : non concerné.

### D3 : `sync_project` appelle le cas d'usage, sans `force`
- **Nature** : [DÉCISION]
- **Exigences servies** : `mcp-project-bootstrap` › Le serveur MCP synchronise un projet enregistré sur demande explicite
- **Choix** : déclencheur non forcé ; un appel sans changement rend `published=false`.
- **Alternatives écartées** : forcer comme HTTP (coût payé à chaque appel d'un assistant qui vérifie par précaution).
- **Compromis** : une reconstruction forcée reste un geste CLI.
- **ADR** : ADR-0193, points 6 et 8.

### D4 : lever le sentinelle MCP de `project.sync` passe par un ADR consolidé
- **Nature** : [DÉCISION]
- **Exigences servies** : `mcp-project-bootstrap` › Le serveur MCP synchronise un projet enregistré sur demande explicite
- **Choix** : ADR-0193, qui remplace DATA-0144 (archivé) et décide l'écriture par MCP.
- **Alternatives écartées** : modifier le manifeste seul (l'ADR accepté deviendrait faux) ; amender l'ADR que
  ADR-0193 remplace (interdit par `.claude/rules/adr.md`).
- **Compromis** : un ADR accepté est un préalable de l'apply.
- **ADR** : ADR-0193.

### D5 : le refus d'enregistrer se tient par le manifeste
- **Nature** : [DÉCISION]
- **Exigences servies** : `mcp-project-bootstrap` › Le serveur MCP n'enregistre aucun projet
- **Choix** : assertion sur le manifeste (la colonne MCP de `project.register` est un sentinelle), dans le test qui juge
  déjà la couverture des outils servis ; intention : l'enregistrement n'est pas un geste du modèle.
- **Alternatives écartées** : règle ArchUnit sur `ProjectRegistration` (interdirait aussi un usage légitime futur côté
  serveur distant, hors sujet).
- **Compromis** : assertion textuelle, à apparier à une assertion positive sur la ligne.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le Javadoc de `MorpheusMcpToolCatalog` dit « Exact read-only MCP tool catalog » alors que le serveur sert des écritures | `MorpheusMcpToolCatalog` | `MorpheusControlledLifecycleMcpTools`, `MorpheusPolicyMcpManagementTools` | corriger le Javadoc dans ce changement |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Le serveur MCP liste les projets enregistrés | Base avec deux projets | test de `morpheus-mcp`, comparé à `projects list --json` dans `morpheus-architecture-tests` | à écrire |
| idem | Base sans projet ; Argument inconnu | test de `morpheus-mcp` | à écrire |
| Le serveur MCP synchronise un projet … | Synchronisation réussie ; Projet inconnu ; Lecture refusée | test de `morpheus-mcp` ; `SyncReceiptSaysWhatRanOnEverySurfaceTest` étendu à MCP | à écrire |
| Le serveur MCP n'enregistre aucun projet | les deux scénarios | `PublicSurfaceManifestCoversEveryServedToolTest` étendu | à écrire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/mcp-project-bootstrap.md` (nouvelle, indexée) ; `docs/developer/MCP.md` ; arc42 §6.3 ;
`docs/user/MCP_CLIENTS.md` (premier échange d'un assistant) ; `contracts/public-surfaces.tsv`.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Confirmation : aucune. La publication est atomique, n'écrit que dans la base de MORPHEUS et garde l'ancien snapshot
  consultable (ADR-0193).
- Durée : aucune borne propre. `BoundedStdioServerTransportProvider.DEFAULT_HANDLER_DEADLINE` borne déjà tout handler
  (ADR-0106).
- Pagination : `list_projects` rend une page (`offset`, `limit`), comme toute lecture d'une collection qui croît
  (ADR-0151).
