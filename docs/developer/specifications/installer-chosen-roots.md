# Racines retenues par l'installeur (`installer-chosen-roots`)

Spec de référence : [`openspec/specs/installer-chosen-roots/spec.md`](../../../openspec/specs/installer-chosen-roots/spec.md) · Changement
`2026-12-29-remember-the-chosen-roots-across-installer-updates` · Relevé du 2026-12-29 sur `920bffa88` et ce changement.

## Objet et périmètre

Les répertoires de données et de configuration choisis à l'installation restent les mêmes d'une version à l'autre, pour les
clients IA comme pour le terminal. Un changement de racine change de base : l'installeur l'annonce, et ne l'applique à un
client IA que si son utilisateur le demande.

- **Acteurs** : utilisateur de l'installeur ; déploiement silencieux ; désinstalleur.
- **Inclus** : `distribution/windows/MORPHEUS.iss` et `integration/configure-mcp-clients.ps1`.
- **Exclus** : déplacer les données d'une racine à l'autre ; l'archive portable et Linux ; les variables de la machine.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'installeur reprend les racines de l'installation précédente | cinq sources ordonnées ; rien ne change après un refus | `[EXIGENCE]` |
| R2 | Une installation silencieuse accepte des racines nommées | deux paramètres, refus nommé avant tout remplacement | `[EXIGENCE]` |
| R3 | Une installation silencieuse ne touche que les clients nommés | liste exhaustive ; les autres sont nommés dans `install.log` | `[EXIGENCE]` |
| R4 | Un changement de racine est annoncé avant d'atteindre un client | case décochée, deux répertoires nommés ; inactive si l'entrée ne peut pas être mise à jour | `[EXIGENCE]` |
| R5 | Les racines personnalisées valent aussi pour le terminal | deux variables utilisateur ; une valeur étrangère est gardée | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Sources** (`ProposeRoots`), lues avant la première page, racine par racine : paramètre `/MORPHEUSDATADIR` ou
  `/MORPHEUSCONFIGDIR` ; racine mémorisée ; variable de l'utilisateur, développée si elle en contient une autre ; registre des
  clients IA (`-Action Roots`, qui ne lance aucun client) ; valeur par défaut. `MORPHEUS_DATA_DIR` seule propose aussi
  `<données>\config`, que la commande `morpheus` emploie alors. Le type Avancé est présélectionné quand une racine diffère de la
  valeur par défaut.
- **Contrôles** (`DescribeRefusedRoot`) : les mêmes pour toutes les sources, sur la page et dans `PrepareToInstall`. Une racine
  vide, non absolue, sur un lecteur ou un partage introuvable, ou sous le répertoire du programme est refusée avant tout
  remplacement ; le motif dit d'où elle vient. Jonctions et noms courts sont résolus par le moteur
  ([données et programme](installer-program-data-separation.md)) ; `install.log` ajoute alors la source de chaque racine.
- **Forme** (`NormalizeRoot`) : séparateurs `\`, `..` résolus, sans séparateur final ni préfixe `\\?\` de lecteur. Clients,
  terminal et mémoire reçoivent ce même texte.
- **Mémoire** (`RegisterPreviousData`) : dans la clé de désinstallation, `DataRoot` et `ConfigRoot` (racines effectives),
  `WrittenDataDir` et `WrittenConfigDir` (valeurs écrites dans l'environnement), `DataRootFromClients` et
  `ConfigRootFromClients` (racine que seuls les clients portaient). Inno Setup appelle cette procédure une fois le programme
  en place, jamais après un refus. Elle part avec la désinstallation.
- **Clients** : `-Action Detect` écrit par client `RepairCause` (`command`, `roots` ou `command,roots`), `CurrentDataRoot` et
  `CurrentConfigRoot`, et `RepairSupported` : le gestionnaire sait-il mettre cette entrée à jour ? Une réparation de cause
  `command` est cochée ; celle qui change une racine est décochée, et la page comme le résumé nomment l'ancien et le nouveau
  répertoire. Les rapports sont en UTF-16 : en UTF-8, les fonctions INI de Windows ne lisent ni la première section ni un
  accent.
- **Client que le gestionnaire ne sait pas réparer** (`RepairSupported=0` : Codex ;
  [réparation des clients en ligne de commande](installer-mcp-client-repair.md)) : il garde son entrée. La page rend sa case inactive et décochée ; elle, le résumé et `install.log` disent qu'il garde son entrée et sur
  quelles racines. Appelé directement, le gestionnaire l'écrit dans son journal (`outdated-entry-not-updated`) et avertit ;
  `-Strict` en fait un échec.
- **Silencieux** (`ApplyCommandLineClientSelection`) : toutes les cases sont décochées, puis celles que nomme
  `/MORPHEUSMCPCLIENTS` sont cochées si la détection le permet. `install.log` nomme chaque client laissé à réparer, ce qui a
  changé et ses racines.
- **Environnement** (`PlanVariable`) : quand une racine est personnalisée, `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR` sont
  écrites toutes les deux, sauf celle d'une racine que seuls les clients portent. La décision se prend variable par variable.
  Une valeur qui n'est pas exactement celle mémorisée comme écrite, majuscules comprises, appartient à l'utilisateur : elle
  est gardée et nommée.
- **Valeur étrangère** : les clients IA portent les racines choisies dans leur entrée et ne lisent pas la variable de
  l'utilisateur ; le terminal suit la variable. Le résumé calcule la base du terminal sur l'état qui suivra l'installation, et
  avertit quand elle n'est pas celle des clients. Il nomme aussi `MORPHEUS_DB`, qui passe avant le répertoire de données.
- **Racine du seul registre, en silencieux** : personne ne l'a choisie pour le terminal, donc sa variable n'est pas écrite,
  même si l'autre racine a été choisie. `install.log` la nomme. Les mises à jour silencieuses suivantes font de même ; un
  choix dans l'assistant ou un paramètre y met fin.
- **Désinstallation** (`UninstallParameters`) : le gestionnaire reçoit les racines effectives de la dernière installation. Le
  registre qu'il laisse, quand une entrée modifiée reste en place, garde ces racines.
- **Échec d'écriture d'une variable** : l'installation continue ; la page de fin et `install.log` le disent.
- **`install.log`** : source de chaque racine, racines du terminal, variables écrites, gardées ou retirées, clients laissés à
  réparer. Il reste sur le poste et ne porte ni jeton ni autre variable.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence | sequenceDiagram (UML) | Que devient une racine choisie, d'une version à l'autre ? | Distribution et CI | R1, R2, R4 | [ci-dessous](#que-devient-une-racine-choisie-dune-version-à-lautre-) |
| Activité | flowchart (activité, adaptation UML) | Quand une variable utilisateur est-elle écrite, gardée ou retirée ? | Distribution et CI, CLI et câblage | R5 | [ci-dessous](#quand-une-variable-utilisateur-est-elle-écrite-gardée-ou-retirée-) |
| Persistance | erDiagram (entité-relation) | Que retient l'installeur, et où ? | Distribution et CI | R1, R5 | [ci-dessous](#que-retient-linstalleur-et-où-) |
| Déploiement | flowchart (déploiement, adaptation UML) | Qui lit quelle racine sur le poste ? | Distribution et CI, CLI et câblage, Serveur MCP | R5 | [ci-dessous](#qui-lit-quelle-racine-sur-le-poste-) |

Non applicables : composants (la vue de déploiement montre l'installeur et ce qu'il écrit) ; classes et paquets (aucun type ni
module du produit) ; états (aucun cycle de vie) ; cas d'utilisation (mêmes acteurs, mêmes gestes) ; contexte (aucun système
nouveau).

### Que devient une racine choisie, d'une version à l'autre ?

Type : séquence (UML) · Existant vérifié · Exigences R1, R2 et R4.

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant S as MORPHEUS.iss
    participant G as configure-mcp-clients.ps1
    participant M as update-installation.ps1
    participant P as Profil utilisateur
    S->>S: lire /MORPHEUSDATADIR et /MORPHEUSCONFIGDIR
    S->>P: lire racines mémorisées et variables
    opt une racine reste sans source
        S->>G: -Action Roots
        G-->>S: racines du registre des clients
    end
    S-->>U: type et racines proposés
    U->>S: garder ou changer
    S->>G: -Action Detect, avec ces racines
    G-->>S: RepairCause, CurrentDataRoot, CurrentConfigRoot
    S-->>U: résumé, anciennes et nouvelles racines, base du terminal
    alt racine inutilisable
        S-->>U: motif et source, rien n'est écrit
    else racines acceptées
        S->>M: remplacer le programme
        alt refus
            M-->>S: motif, rien n'est écrit
        else version en place
            S->>P: écrire les variables, mémoriser les racines
            S->>G: configurer les clients choisis
        end
    end
```

La mémoire et les variables ne changent qu'après le remplacement réussi. En silencieux, personne ne répond : les racines
proposées sont les racines effectives.

### Quand une variable utilisateur est-elle écrite, gardée ou retirée ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigence R5.

```mermaid
flowchart TD
    d(["Installation réussie ou désinstallation"]) --> a{"Variable présente ?"}
    a -->|"oui"| m{"Égale à la valeur mémorisée comme écrite ?"}
    m -->|"non"| garde["Garder et la nommer"]
    m -->|"oui"| q{"Désinstallation ou retour aux valeurs par défaut ?"}
    q -->|"oui"| ret["Retirer"]
    q -->|"non"| ecr["Écrire et mémoriser"]
    a -->|"non"| c{"Installation avec une racine personnalisée ?"}
    c -->|"non"| rien["Ne rien faire"]
    c -->|"oui"| s{"En silencieux, portée par les seuls clients IA ?"}
    s -->|"oui"| rien
    s -->|"non"| ecr
```

Chaque variable suit ce chemin seule : l'une peut être gardée et l'autre écrite.

### Que retient l'installeur, et où ?

Type : entité-relation · Existant vérifié · Exigences R1 et R5.

```mermaid
erDiagram
    CLE_DE_DESINSTALLATION ||--o| RACINES_MEMORISEES : "porte"
    RACINES_MEMORISEES ||--o{ VARIABLE_UTILISATEUR : "a écrit"
    REGISTRE_DES_CLIENTS ||--o{ CLIENT_GERE : "contient"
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

Type : déploiement (organigramme, adaptation UML) · Existant vérifié · Exigence R5.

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
    setup -->|"écrit si le client est choisi"| conf
    setup -->|"écrit si la valeur est la sienne"| env
    conf -->|"racines"| client
    client -->|"lance"| mcp
    env -->|"racines"| term
    term -->|"lance"| cli
    mcp -->|"ouvre"| base
    cli -->|"ouvre"| base
```

Deux chemins mènent à la même base. Un client laissé décoché ou une variable étrangère en garde un sur une autre.

## Écarts et questions ouvertes

- **Preuve manquante** : le rendu à l'écran (type présélectionné, texte des lignes de la page des clients, résumé, page de fin)
  n'est pas prouvé. Des tests lisent les textes et les conditions dans le `.iss`.
- **Preuve manquante** : le refus par Windows d'écrire une variable n'est provoqué par aucun test.
- `[EXISTANT VÉRIFIÉ]` Les variables de la machine ne sont pas lues. Une valeur de l'utilisateur passe avant elles ; sans
  valeur de l'utilisateur, le terminal suit celle de la machine, que le résumé ne nomme pas.
- `[EXISTANT VÉRIFIÉ]` Une variable de l'utilisateur vaut pour tout MORPHEUS qu'il lance, archive portable comprise.
- `[EXISTANT VÉRIFIÉ]` Codex garde une entrée périmée. La retirer par la commande du client, puis relancer l'installeur et
  cocher le client, la recrée.
- `[EXISTANT VÉRIFIÉ]` Un client en ligne de commande qui met plus de 5 s à répondre est classé disponible à la détection, même si
  son entrée est périmée. Choisi ou nommé, il a 20 s pour répondre à l'installation, qui répare alors son entrée. S'il ne répond
  toujours pas, le gestionnaire la laisse et l'écrit dans `mcp-clients.log` ; `install.log` le nomme parmi les clients qui ne portent
  pas les valeurs demandées.
- `[EXISTANT VÉRIFIÉ]` Variables orphelines : une coupure entre l'écriture des variables et celle de la mémoire, ou un retour
  à 1.2.5, dont l'installeur efface la mémoire, laisse des variables que l'installeur ne reconnaît plus. Il les garde comme
  des valeurs de l'utilisateur ; les retirer à la main dans les variables d'environnement de Windows.
- `[EXISTANT VÉRIFIÉ]` Données nommées par `/MORPHEUSDATADIR` et configuration portée par les seuls clients, en silencieux :
  seule `MORPHEUS_DATA_DIR` est écrite, et le terminal emploie `<données>\config`. `install.log` nomme cette racine ; nommer
  aussi `/MORPHEUSCONFIGDIR` réunit clients et terminal.
- `[EXISTANT VÉRIFIÉ]` La mémoire part avec la désinstallation : une réinstallation repart des variables gardées, du registre des
  clients s'il en reste, sinon des valeurs par défaut.
- `[EXISTANT VÉRIFIÉ]` Une racine retenue sur un lecteur absent fait échouer une mise à jour silencieuse : elle n'est jamais
  remplacée par la valeur par défaut.
- `[EXISTANT VÉRIFIÉ]` Le texte d'une ligne de la page des clients tient sur trois lignes ; des chemins longs y sont coupés. Le
  résumé les montre en entier.

## Traçabilité

Fumée : `scripts/verify-windows-setup-mcp-smoke.ps1`, exécutée par `validate-m28.ps1` en CI ; le nom entre crochets est celui de
l'étape. Elle lit aussi les racines que la désinstallation laisse au registre des clients. Gestionnaire :
`scripts/verify-m28-mcp-client-integration.ps1`, par numéro. Contrat : `McpClientIntegrationArchitectureTest`,
lecture du `.iss`. Changement :
`2026-12-29-remember-the-chosen-roots-across-installer-updates`.

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Mise à jour d'une installation Avancée | séquence | 2.1 | fumée `[update]` en silencieux ; contrat `#theInstallerRemembersTheRootsAndNamesTheSourceOfEach` ; présélection affichée : manuel |
| R1 | Mise à jour silencieuse | séquence | 2.1 | fumée `[update]` |
| R1 | Version antérieure qui ne mémorisait rien | séquence, persistance | 2.2 | gestionnaire 16 (`-Action Roots`) ; fumée `[registry-source]` ; affichage : manuel |
| R1 | Installation refusée | séquence | 2.1 | fumée `[engine-refusal]`, `[remembered-absent-drive]`, `[remembered-under-program]` |
| R2 | Racine nommée | séquence | 2.3 | fumée `[named]` |
| R2 | Chemin relatif | séquence | 2.3 | fumée `[relative]`, avec `[empty]`, `[absent-drive]`, `[under-program]`, préfixe et jonction |
| R3 | Client à réparer non nommé | séquence | 1.1, 3.4 | fumée `[other-roots]` ; contrat `#aClientChangesRootsOnlyWhenItsUserChoseIt` |
| R3 | Client à réparer nommé | séquence | 3.4 | fumée `[named-client]` |
| R4 | Racine changée par l'utilisateur | séquence | 3.1, 3.2, 3.3 | gestionnaire 15 (cause et racines) ; contrat `#aClientChangesRootsOnlyWhenItsUserChoseIt` ; affichage : manuel |
| R4 | Entrée que le gestionnaire ne sait pas mettre à jour | séquence | 3.2 | gestionnaire 15 (`RepairSupported`) et 17 (entrée intacte, journal, avertissement) ; contrat `#theInstallerPromisesOnlyTheRepairsTheManagerMakes` ; affichage : manuel |
| R4 | Programme déplacé seulement | séquence | 3.1, 3.3 | gestionnaire 15 ; même contrat ; affichage : manuel |
| R5 | Racines personnalisées | activité, déploiement | 1.3, 4.1, 4.3 | fumée `[named]` (`morpheus paths`) ; `CliLayoutTest#theDataAndConfigurationVariablesDecideWhatATerminalOpens` ; contrat `#theInstallerRemovesOnlyTheVariablesItWrote` (texte du résumé) |
| R5 | Installation Standard | activité | 4.1 | fumée `[standard]` ; retour aux valeurs par défaut : `[back-to-default]` |
| R5 | Valeur écrite par l'utilisateur | activité, déploiement | 4.1 | fumée `[foreign-variable]`, `[variable-source]` ; résumé : contrat |
| R5 | Désinstallation | activité | 4.2 | fumée `[uninstall-foreign]` ; contrat `#theInstallerRemovesOnlyTheVariablesItWrote` |
| R5 | Racine reprise du seul registre des clients | activité | 4.1 | fumée `[registry-source]`, `[registry-source-again]` ; une seule variable posée : `[one-variable]`, `[one-variable-again]` |

## Sources

- [ADR-0096](../../architecture/adr/GEN-0096-conservative-native-mcp-client-integration.md) (aucun client tiers modifié sans choix
  explicite) et [ADR-0185](../../architecture/adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) (données
  séparées du programme).
- [Données persistantes et répertoire du programme](installer-program-data-separation.md) ; [`MCP.md`](../MCP.md), section 12 ;
  [`INSTALLATION.md`](../../user/INSTALLATION.md) et [`MCP_CLIENTS.md`](../../user/MCP_CLIENTS.md) (vue de l'utilisateur).
