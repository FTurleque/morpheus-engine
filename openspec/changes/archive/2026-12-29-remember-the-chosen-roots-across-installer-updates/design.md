# Conception : retenir les racines choisies d'une version de l'installeur à l'autre

**Profil :** complet — l'installeur persiste un réglage, change l'environnement utilisateur et ses paramètres publics.

## Contexte

- [EXISTANT VÉRIFIÉ] `InitializeWizard` (`MORPHEUS.iss`) présélectionne Standard et remplit la page Avancé avec les valeurs
  par défaut. `UsePreviousAppDir` et `UsePreviousTasks` ne retiennent que le répertoire et les tâches.
- [EXISTANT VÉRIFIÉ] La page « Emplacements avancés » promet que ces emplacements « sont conservés lors des mises à jour ».
- [EXISTANT VÉRIFIÉ] `Get-CliClientState` et `Get-JsonClientState` rendent `NeedsRepair` si la commande ou une racine
  diffère, sans dire laquelle ; `RefreshClientsPage` coche alors la case.
- [EXISTANT VÉRIFIÉ] `ApplyCommandLineClientSelection` coche les clients nommés et ne décoche rien.
- [EXISTANT VÉRIFIÉ] `ConfigureNativeMcpClients` transmet les racines aux clients ; rien ne les écrit pour le terminal.
  `AddUserPath` et `RemoveUserPath` sont les seules écritures dans `HKCU\Environment`, avec `ChangesEnvironment=yes`.
- [EXISTANT VÉRIFIÉ] `CliLayout#resolve` place journaux et sauvegardes sous `MORPHEUS_DATA_DIR` quand elle est définie.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `installer-chosen-roots` | L'installeur reprend les racines de l'installation précédente | D1, D2 |
| `installer-chosen-roots` | Une installation silencieuse accepte des racines nommées | D3 |
| `installer-chosen-roots` | Une installation silencieuse ne touche que les clients nommés | D4 |
| `installer-chosen-roots` | Un changement de racine est annoncé avant d'atteindre un client | D4 |
| `installer-chosen-roots` | Les racines personnalisées valent aussi pour le terminal | D5, D6 |

## Composants et frontières

`MORPHEUS.iss` mémorise, choisit, annonce et écrit l'environnement. `configure-mcp-clients.ps1` dit pourquoi un client est à
réparer et rend les racines du registre. Aucun code Java ne change : la CLI lit déjà les deux variables.

## Modèle de domaine et invariants

Sans objet pour le produit. Invariants : une exécution n'a qu'une valeur par racine, celle que voient détection, résumé,
clients et environnement ; l'installeur ne retire que ce qu'il a écrit.

## Traitements et interactions

Voir les vues de séquence et d'activité. Les racines sont résolues dans `InitializeWizard`, avant la première page. Les
écritures ont lieu dans `RegisterPreviousData`, qu'Inno Setup appelle après le succès du moteur et avant `ssPostInstall` : ce
qui est mémorisé comme écrit est ainsi ce qui l'a été.

## États et transitions

Sans objet : aucun cycle de vie nouveau.

## Contrats d'interface

- Paramètres : `/MORPHEUSDATADIR="<absolu>"`, `/MORPHEUSCONFIGDIR="<absolu>"`. Donner la valeur par défaut y ramène.
- Le rapport INI de `-Action Detect` gagne, par client, `RepairCause` (`command`, `roots`), `CurrentDataRoot` et
  `CurrentConfigRoot`. Une action `Roots`, nouvelle, écrit les racines du registre sans sonder un client.
- `/MORPHEUSMCPCLIENTS` garde sa forme ; en silencieux, sa liste devient exhaustive.

## Persistance et intégrité

Les racines sont des données de désinstallation d'Inno Setup, dans la clé de l'`AppId` : le Setup de fumée, dont l'`AppId`
diffère, a les siennes. Les valeurs écrites dans l'environnement y sont mémorisées à part, pour savoir ce qui est à retirer.

## Transactions, concurrence et idempotence

Un moteur qui refuse arrête l'installeur avant toute écriture. Relancer la même installation réécrit les mêmes valeurs.
L'échec d'une écriture d'environnement n'annule pas l'installation : la page de fin et `install.log` le disent.

## Sécurité et isolation

Seul l'environnement de l'utilisateur est écrit, sans élévation. Une racine relue du registre des clients ou des données
mémorisées repasse les contrôles d'une racine saisie. Le Setup de fumée écrit sous une clé d'essai, constante
compilée avec `SmokeMode` ; le Setup de production ne contient pas cette branche.

## Gestion des erreurs et reprise

Une racine mémorisée devenue invalide (lecteur absent) est affichée telle quelle en interactif, où l'utilisateur la
corrige ; en silencieux, elle fait échouer l'installation. Elle n'est jamais remplacée par la valeur par défaut sans le dire.

## Observabilité

`install.log` porte la source de chaque racine, les variables écrites, gardées ou retirées, et les clients laissés à
réparer.

## Performance et stratégie de mesure

Aucun budget. L'action `Roots` lit un fichier et ne lance aucun client.

## Compatibilité, migration et retour arrière

- Installation antérieure Avancée : ses racines viennent du registre des clients s'il existe, sinon l'utilisateur les saisit
  une dernière fois. Le registre peut déjà porter les racines par défaut si une mise à jour l'a réécrit : la page les montre.
- Terminal : après une installation Avancée, il change de base. Le résumé l'annonce ; l'ancienne base reste sur le disque.
- Déploiement silencieux qui comptait sur la réparation d'office : nommer les clients.
- Retour arrière : un installeur antérieur efface les données mémorisées ; les variables restent et continuent de valoir. L'installeur
  suivant les tient pour des valeurs de l'utilisateur : il les garde, et elles se retirent à la main.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : la vue de déploiement montre l'installeur, le gestionnaire et tout ce qu'ils écrivent | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Que devient une racine choisie, d'une version à l'autre ? | Distribution et CI | L'installeur reprend les racines de l'installation précédente | page durable |
| Activité ou décision | flowchart (activité) | Quand une variable utilisateur est-elle écrite, gardée ou retirée ? | Distribution et CI, CLI et câblage | Les racines personnalisées valent aussi pour le terminal | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du produit | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | | | |
| Persistance | erDiagram (entité-relation) | Que retient l'installeur, et où ? | Distribution et CI | L'installeur reprend les racines de l'installation précédente ; Les racines personnalisées valent aussi pour le terminal | page durable |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module Java | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : mêmes acteurs, mêmes gestes | | | |
| Déploiement | flowchart (déploiement) | Qui lit quelle racine sur le poste ? | Distribution et CI, CLI et câblage, Serveur MCP | Les racines personnalisées valent aussi pour le terminal | page durable |
| Contexte externe | C4Context (C4) | Non applicable : les clients IA sont déjà raccordés, aucun système nouveau | | | |

### Que devient une racine choisie, d'une version à l'autre ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `installer-chosen-roots` › L'installeur reprend les racines de l'installation précédente

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant S as MORPHEUS.iss
    participant G as configure-mcp-clients.ps1
    participant M as update-installation.ps1
    participant P as Profil utilisateur
    S->>P: lire racines mémorisées et variables
    opt aucune racine mémorisée ni variable
        S->>G: racines du registre des clients
    end
    S-->>U: type et racines proposés
    U->>S: garder ou changer
    S->>G: détecter avec ces racines
    G-->>S: cause de réparation, anciennes racines
    S-->>U: résumé, anciennes et nouvelles racines
    S->>M: remplacer le programme
    alt refus
        M-->>S: motif, rien n'est écrit
    else version en place
        S->>P: mémoriser les racines, écrire les variables
        S->>G: configurer les clients choisis
    end
```

La mémoire et les variables ne changent qu'après le remplacement réussi.

### Quand une variable utilisateur est-elle écrite, gardée ou retirée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal

```mermaid
flowchart TD
    d(["Installation réussie ou désinstallation"]) --> a{"Variable présente ?"}
    a -->|"oui"| m{"Égale à la valeur mémorisée comme écrite ?"}
    m -->|"non"| garde["Garder et la nommer"]
    m -->|"oui"| q{"Désinstallation ou retour aux valeurs par défaut ?"}
    a -->|"non"| c{"Racine personnalisée, choisie ou mémorisée ?"}
    q -->|"oui"| ret["Retirer"]
    q -->|"non"| ecr["Écrire et mémoriser"]
    c -->|"oui"| ecr
    c -->|"non"| rien["Ne rien faire"]
```

Une désinstallation n'a pas de racine choisie : elle ne peut que retirer ou garder.

### Que retient l'installeur, et où ?

Type : erDiagram (entité-relation) · Portée : existant et cible · Exigences : `installer-chosen-roots` › L'installeur reprend les racines de l'installation précédente ; Les racines personnalisées valent aussi pour le terminal

```mermaid
erDiagram
    CLE_DE_DESINSTALLATION ||--o| RACINES_MEMORISEES : "porte, cible"
    RACINES_MEMORISEES ||--o{ VARIABLE_UTILISATEUR : "a écrit, cible"
    REGISTRE_DES_CLIENTS ||--o{ CLIENT_GERE : "existant"
    CLE_DE_DESINSTALLATION {
        string AppId PK
    }
    RACINES_MEMORISEES {
        string DataRoot
        string ConfigRoot
        string WrittenDataDir
        string WrittenConfigDir
        string DataRootFromClients
        string ConfigRootFromClients
    }
    VARIABLE_UTILISATEUR {
        string nom PK
        string valeur
    }
    REGISTRE_DES_CLIENTS {
        int formatVersion
        string dataRoot
        string configRoot
    }
    CLIENT_GERE {
        string id PK
        string dataRoot
        string configRoot
    }
```

Le registre des clients disparaît avec le dernier client géré : il sert de repli, pas de mémoire.

### Qui lit quelle racine sur le poste ?

Type : flowchart (déploiement, adaptation UML) · Portée : existant et cible · Exigences : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal

```mermaid
flowchart LR
    subgraph poste["Poste Windows de l'utilisateur"]
        setup["Installeur"]
        env["HKCU Environment"]
        conf["Configurations des clients IA"]
        client["Client IA"]
        term["Terminal"]
        mcp["morpheus.exe mcp --stdio"]
        cli["morpheus.exe"]
        base["Racines choisies"]
    end
    setup -->|"écrit"| conf
    setup -.->|"écrit"| env
    conf -->|"racines"| client
    client -->|"lance"| mcp
    env -.->|"racines"| term
    term -->|"lance"| cli
    mcp -->|"ouvre"| base
    cli -.->|"ouvre"| base
```

Le pointillé est ce qui manque : le terminal rejoint la base des clients.

## Décisions

### D1 : la mémoire est celle d'Inno Setup
- **Nature** : [PROPOSITION]
- **Exigences servies** : L'installeur reprend les racines de l'installation précédente
- **Choix** : `RegisterPreviousData`, `SetPreviousData`, `GetPreviousData`. Le type se déduit des racines, il n'est pas
  mémorisé : deux sources pourraient se contredire.
- **Alternatives écartées** : le registre des clients (il disparaît quand aucun client n'est géré) ; un fichier propre (un
  format de plus à versionner, quand Inno Setup en fournit un).
- **Compromis** : la mémoire part avec la désinstallation ; une réinstallation repart des valeurs par défaut.
- **ADR** : non concerné.

### D2 : ordre des sources
- **Nature** : [PROPOSITION]
- **Exigences servies** : L'installeur reprend les racines de l'installation précédente
- **Choix** : ligne de commande, mémoire, variable utilisateur, registre des clients, valeur par défaut.
- **Alternatives écartées** : ignorer la variable utilisateur (l'installeur proposerait une base que le terminal n'emploie
  pas) ; ignorer le registre (les installations existantes perdraient leurs racines une fois de plus).
- **Compromis** : cinq sources ; `install.log` nomme celle qui a servi.
- **ADR** : non concerné.

### D3 : deux paramètres, pas de paramètre de type
- **Nature** : [PROPOSITION]
- **Exigences servies** : Une installation silencieuse accepte des racines nommées
- **Choix** : `/MORPHEUSDATADIR` et `/MORPHEUSCONFIGDIR`, au modèle de `/MORPHEUSMCPCLIENTS`, lus par `{param:…}`.
- **Alternatives écartées** : `/LOADINF` d'Inno Setup (il ne couvre pas les pages écrites en Pascal).
- **Compromis** : deux noms publics à maintenir.
- **ADR** : GEN-0096 respecté.

### D4 : la cause de réparation décide de la case
- **Nature** : [PROPOSITION]
- **Exigences servies** : Une installation silencieuse ne touche que les clients nommés ; Un changement de racine est annoncé avant d'atteindre un client
- **Choix** : cause `command` cochée, cause `roots` décochée et expliquée ; en silencieux, tout est décoché avant
  d'appliquer la liste. Le gestionnaire dit dans son relevé (`RepairSupported`) s'il sait réparer l'entrée ; sinon la case est
  inactive, et le client est annoncé comme gardant son entrée.
- **Alternatives écartées** : garder la case cochée avec un texte (l'effet, une autre base, passerait inaperçu) ; ne plus
  proposer la réparation (deux bases coexisteraient).
- **Compromis** : après un changement voulu de racine, l'utilisateur coche ses clients.
- **ADR** : GEN-0096, « rien ne change dans un client tiers sans choix explicite », respecté.

### D5 : l'installeur écrit les variables utilisateur
- **Nature** : [DÉCISION] mainteneur, 2026-12-27
- **Exigences servies** : Les racines personnalisées valent aussi pour le terminal
- **Choix** : `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR`, écrites ensemble quand une racine est personnalisée, sauf le
  cas de D6.
- **Alternatives écartées** : le dire seulement (deux bases resteraient) ; un fichier de réglages lu par la CLI (un contrat
  nouveau pour les trois plateformes).
- **Compromis** : tout MORPHEUS lancé par l'utilisateur les lit, archive portable comprise.
- **ADR** : GEN-0185 respecté.

### D6 : une valeur étrangère n'est jamais remplacée
- **Nature** : [PROPOSITION]
- **Exigences servies** : Les racines personnalisées valent aussi pour le terminal
- **Choix** : comparer à la valeur écrite mémorisée ; en cas d'écart, garder et nommer. Une racine issue du seul registre
  des clients, en silencieux, n'écrit pas sa variable, même si l'autre racine a été choisie : personne ne l'a choisie pour le
  terminal.
- **Alternatives écartées** : remplacer après accord (la désinstallation ne saurait pas rétablir l'ancienne valeur).
- **Compromis** : clients et terminal peuvent rester sur deux bases ; c'est écrit.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La page promet des emplacements conservés | `MORPHEUS.iss`, page « Emplacements avancés » | `InitializeWizard` | rendu vrai par ce change |
| Un commentaire dit que rien ne coche une case en silencieux | `MORPHEUS.iss`, `ApplyCommandLineClientSelection` | `RefreshClientsPage` | commentaire corrigé |
| Deux pages disent qu'une installation silencieuse ne sélectionne aucun client sans paramètre | `docs/user/MCP_CLIENTS.md`, `docs/developer/MCP.md` | même code | rendu vrai par ce change |
| La page utilisateur explique un terminal sur une autre base sans dire que l'installeur le cause | `docs/user/MCP_CLIENTS.md` | `ConfigureNativeMcpClients` | page corrigée |

## Stratégie de vérification

Cibles `.iss` et `.ps1` : assertions textuelles pour le contrat, scénarios exécutés sous Windows pour le comportement.

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'installeur reprend … | les quatre, en silencieux | `scripts/verify-windows-setup-mcp-smoke.ps1`, deux Setup de fumée successifs | à écrire |
| L'installeur reprend … | présélection affichée | relecture de l'assistant | manuel |
| … accepte des racines nommées | les deux | même script | à écrire |
| … que les clients nommés | les deux | même script | à écrire |
| Un changement de racine est annoncé … | les trois | cause : `scripts/verify-m28-mcp-client-integration.ps1` ; case : `McpClientIntegrationArchitectureTest` et relecture | à écrire et manuel |
| … aussi pour le terminal | les cinq | même script de fumée, clé d'environnement d'essai | à écrire |
| … aussi pour le terminal | `morpheus` ouvre la base nommée par la variable | `CliLayout#resolve`, test existant à identifier par la tâche 1.3 | à vérifier |

## Documentation durable et diagrammes à mettre à jour

Page durable à créer `docs/developer/specifications/installer-chosen-roots.md`, avec les quatre vues et sa ligne d'index ;
[`INSTALLATION.md`](../../../../docs/user/INSTALLATION.md) ; [`MCP_CLIENTS.md`](../../../../docs/user/MCP_CLIENTS.md) ;
[`MCP.md`](../../../../docs/developer/MCP.md) ; [`distribution/README.md`](../../../../distribution/README.md).

## Questions ouvertes

Aucune.
