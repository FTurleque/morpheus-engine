# Données persistantes et répertoire du programme (`installer-program-data-separation`)

Spec de référence : [`openspec/specs/installer-program-data-separation/spec.md`](../../../openspec/specs/installer-program-data-separation/spec.md) · Changement
`2026-12-29-keep-persistent-data-out-of-the-program-directory` · Relevé du 2026-12-28 sur `a08fb9b93` et ce changement.

## Objet et périmètre

Une mise à jour Windows remplace le répertoire du programme et une désinstallation le retire. Un état persistant qui s'y
trouve n'a souvent pas d'autre copie : l'installeur refuse de l'y placer, la mise à jour refuse de le remplacer, et la
désinstallation le laisse.

- **Acteurs** : utilisateur de l'installeur ; déploiement silencieux ; mainteneur qui construit l'installeur.
- **Inclus** : `distribution/windows/MORPHEUS.iss`, `distribution/windows/update-installation.ps1` et
  `distribution/build-installer.ps1`.
- **Exclus** : déplacer un état à la place de l'utilisateur ; l'archive portable et Linux, où rien ne remplace le répertoire ;
  le désinstalleur d'une version déjà installée.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'installeur refuse une racine persistante placée sous le répertoire du programme | racine égale ou dessous, quels que soient la casse, le nom court et le séparateur final | `[EXIGENCE]` |
| R2 | La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS | refus avant tout déplacement, emplacement nommé, mise de côté comprise | `[EXIGENCE]` |
| R3 | La désinstallation ne retire que les fichiers du programme | liste déclarée ; le répertoire ne part que vide | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Dans l'assistant** (`NextButtonClick`) : le bouton Suivant de la page du répertoire (installation Standard) ou de la page
  « Emplacements avancés » compare les racines effectives au répertoire du programme. Une racine refusée laisse la page
  ouverte ; le message nomme les deux répertoires. Rien n'est affiché en mode silencieux, où personne ne fermerait le message.
  Lors d'une mise à jour, Inno Setup masque la page du répertoire (`DisableDirPage` vaut `auto` par défaut, et le répertoire
  précédent est connu) : une installation Standard est alors refusée par le contrôle suivant.
- **Avant le remplacement** (`PrepareToInstall`) : le même contrôle passe le premier, dans tous les modes. Son refus est
  écrit dans `install.log`, en heure UTC comme ceux du moteur, et donne un code de sortie non nul. Ce refus et celui du moteur
  disent de déplacer d'abord les données et de ne pas désinstaller la version en place.
- **Dans le moteur** (`Assert-RootsOutsideProgramDirectory`) : `-DataRoot` et `-ConfigRoot` sont comparés sur les chemins
  longs, que Pascal Script ne sait pas développer. Les préfixes `\\?\` et `\\.\` sont retirés, et une jonction ou un lien
  symbolique est remplacé par sa cible. Le refus précède la création du répertoire du programme.
- **Ce qu'est un état** (`Assert-NoPersistentState`) : un fichier qui commence par l'en-tête d'une base SQLite, quel que soit
  son nom ; un fichier `*-journal`, `*-wal` ou `*-shm`, même sans sa base ; `remote-auth.txt`,
  `morpheus-remote-access*.jsonl` et `mcp-client-integrations.json` ; un répertoire `provider-plugins` ; un répertoire que le
  registre des clients MCP (`-ClientRegistryPath`) donne pour racine de données ou de configuration ; ce que nomment
  `MORPHEUS_DATA_DIR`, `MORPHEUS_CONFIG_DIR` et `MORPHEUS_DB` dans l'environnement de l'installeur. La recherche lit au plus
  seize octets par fichier et n'ouvre jamais une base par SQLite. Sur l'image du 2026-12-28 (127 fichiers), elle prend entre
  0,1 et 0,5 seconde sous Windows PowerShell 5.1.
- **Journal d'une base** : MORPHEUS ouvre SQLite en `journal_mode = PERSIST`, donc `<base>-journal` reste toujours à côté de
  la base. Déplacer la base seule laisse derrière elle ce qui annule une transaction à moitié écrite : le refus dit de
  déplacer la base avec ses fichiers voisins, serveurs arrêtés, et la recherche reconnaît le journal resté.
- **Ce que la recherche ne sait pas lire refuse** : répertoire ou fichier illisible, registre des clients illisible. Un lien
  est nommé et n'est pas suivi. Un fichier tenu sans partage est attendu, au plus `-ReleaseWaitSeconds`, puis nommé.
- **Pendant la mise de côté** : une seconde recherche, sur `.install-rollback`, précède la phase `activating-payload`. Un état
  écrit après la première recherche fait rétablir la version précédente avec lui ; le refus nomme sa place d'origine.
- **Place reprise par un programme** : quand une entrée mise de côté ne peut pas revenir parce qu'un programme a écrit de
  nouveau à sa place, aucune des deux n'est supprimée. Chaque essai nomme les deux chemins et dit de déplacer la nouvelle ;
  l'essai suivant rétablit alors la version précédente.
- **Retour arrière** : quand l'activation échoue, les emplacements que la charge utile occupe sont fouillés avant la première
  suppression, dans l'exécution qui échoue comme dans la reprise. Un état écrit là par un programme arrête le retour : il
  reste en place, la version précédente reste dans `.install-rollback`, et le refus dit de le déplacer puis de relancer.
- **Valeur mal formée** : une racine, une variable `MORPHEUS_*` ou une entrée du registre qui n'est pas un chemin refuse, et
  le refus la nomme avec sa provenance.
- **Transaction interrompue** : ce que la reprise supprime, `.install-staging` compris, est fouillé avant la première
  suppression. Une reprise qui rétablit
  la version précédente remet l'état à sa place ; la recherche suivante l'y trouve et refuse.
- **Refus** : il suit le chemin des autres (`Write-Refusal`, `install.log`, rapport INI, message de l'installeur) et dit de
  déplacer l'emplacement nommé hors du programme. Un nouvel essai donne le même refus tant que l'état est là.
- **Désinstallation** (`[UninstallDelete]`) : une ligne par entrée de premier niveau du programme et par nom réservé du
  moteur, puis `dirifempty` sur le répertoire. `.install-rollback` n'est pas effacé entier : seules les entrées du programme en
  partent.
- **Construction** (`Assert-PayloadMatchesUninstaller`) : une entrée de la charge utile que cette liste ne nomme pas, ou un
  état dans la charge utile, fait échouer la construction, qui le nomme.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui empêche qu'un état soit supprimé ? | Distribution et CI | R1, R2, R3 | [ci-dessous](#qui-empêche-quun-état-soit-supprimé-) |
| Séquence | sequenceDiagram (UML) | Que se passe-t-il quand un état est sous le programme ? | Distribution et CI | R1, R2 | [ci-dessous](#que-se-passe-t-il-quand-un-état-est-sous-le-programme-) |
| Activité | flowchart (activité, adaptation UML) | Quand une transaction interrompue peut-elle être soldée ? | Distribution et CI | R2 | [ci-dessous](#quand-une-transaction-interrompue-peut-elle-être-soldée-) |
| Déploiement | flowchart (déploiement, adaptation UML) | Où vivent le programme et l'état sur le poste ? | Distribution et CI | R1, R3 | [ci-dessous](#où-vivent-le-programme-et-létat-sur-le-poste-) |

Non applicables : classes, persistance et paquets (aucun module Java, aucun format) ; états (les phases du journal sont dans
[`MCP.md`](../MCP.md), section 12) ; cas d'utilisation (mêmes acteurs, mêmes gestes) ; contexte (aucun système externe).

### Qui empêche qu'un état soit supprimé ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1 à R3.

```mermaid
flowchart LR
    build["build-installer.ps1"]
    iss["MORPHEUS.iss"]
    moteur["update-installation.ps1"]
    desinst["[UninstallDelete]"]
    log["install.log"]
    iss -->|"lance, avec les racines effectives"| moteur
    iss -->|"déclare"| desinst
    iss -->|"racine refusée"| log
    moteur -->|"motif du refus"| log
    build -->|"compare la charge utile à la liste"| desinst
    build -->|"cherche un état dans la charge utile"| moteur
```

L'assistant refuse le mauvais choix, le moteur refuse l'état déjà là, et la liste déclarée borne la désinstallation.

### Que se passe-t-il quand un état est sous le programme ?

Type : séquence (UML) · Existant vérifié · Exigences R1 et R2.

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant S as MORPHEUS.iss
    participant M as update-installation.ps1
    participant R as Répertoire du programme
    U->>S: lancer la mise à jour
    alt racine effective sous le programme
        S-->>U: refus, les deux répertoires nommés
    else racines séparées
        S->>M: remplacer, avec les racines effectives
        M->>M: comparer les chemins longs
        M->>R: solder une transaction interrompue, sans supprimer un état
        M->>R: chercher un état
        alt état trouvé ou répertoire illisible
            M-->>S: refus et emplacement
            S-->>U: déplacer cet emplacement hors du programme
        else aucun état
            M->>R: mettre de côté
            M->>R: chercher un état écrit entre-temps
            alt état trouvé
                M->>R: remettre la version précédente et l'état
                M-->>S: refus et emplacement
            else toujours aucun état
                M->>R: activer, valider
                M-->>S: version en place
            end
        end
    end
```

Le refus précède d'ordinaire la première mise de côté : rien n'est à rétablir. La seconde recherche porte sur la mise de côté,
que plus aucun client n'atteint par ses racines ; rien n'y est encore supprimé.

### Quand une transaction interrompue peut-elle être soldée ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigence R2.

```mermaid
flowchart TD
    d(["Installeur relancé"]) --> i{"État dans .install-staging ?"}
    i -->|"oui"| ref
    i -->|"non"| p{"Phase du journal ?"}
    p -->|"setting-aside, restoring"| r["Rétablir la version précédente"]
    p -->|"activating-payload, ou journal illisible"| a{"État dans ce que la reprise supprime ?"}
    p -->|"committed"| e{"État dans la mise de côté ?"}
    p -->|"aucun journal"| l{"État sous le programme, mise de côté comprise ?"}
    a -->|"non"| r
    a -->|"oui"| ref["Refus nommé, rien n'est supprimé"]
    e -->|"non"| s["Supprimer la mise de côté"]
    e -->|"oui"| ref
    r --> l
    s --> l
    l -->|"oui"| ref
    l -->|"non"| go["Remplacer"]
```

Seule une suppression demande une recherche préalable : remettre des fichiers à leur place ne perd aucun état. Toute reprise
supprime `.install-staging`, d'où la première question.

### Où vivent le programme et l'état sur le poste ?

Type : déploiement (organigramme, adaptation UML) · Existant vérifié · Exigences R1 et R3.

```mermaid
flowchart LR
    subgraph poste["Poste Windows de l'utilisateur"]
        subgraph app["Répertoire du programme"]
            exe["morpheus.exe, app, runtime, integration"]
            tx[".install-rollback"]
        end
        subgraph etat["Racines persistantes"]
            db["morpheus.db"]
            conf["configuration"]
        end
        setup["Installeur"]
        unins["unins000.exe"]
    end
    setup -->|"remplace"| exe
    setup -->|"met de côté"| tx
    unins -->|"retire seulement"| exe
    exe -->|"lit et écrit"| etat
```

Les deux ensembles sont disjoints : c'est l'invariant que l'installeur vérifie avant d'écrire.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le désinstalleur d'une version antérieure efface encore le répertoire du programme entier. Tant qu'une
  mise à jour est refusée, c'est lui qui est en place : le message de refus et [`INSTALLATION.md`](../../user/INSTALLATION.md)
  disent de déplacer l'état d'abord.
- `[EXISTANT VÉRIFIÉ]` Quand une racine est le répertoire du programme lui-même, les fichiers de configuration que MORPHEUS ne
  nomme pas ne sont pas reconnus : rien ne les distingue sûrement d'un fichier obsolète d'une version antérieure, dont
  l'installation ne garde aucune liste. Les bases, leurs journaux et les noms ci-dessus restent reconnus.
- `[EXISTANT VÉRIFIÉ]` Une variable posée dans le seul terminal ou dans la configuration d'un client n'est pas dans
  l'environnement de l'installeur : seul le contenu du répertoire est alors reconnu.
- `[EXISTANT VÉRIFIÉ]` Un partage ou un lecteur réseau, un lecteur substitué, et un lien dont Windows ne donne pas la cible
  comme un chemin de lecteur, ne sont pas suivis : une racine nommée par eux n'est pas comparée à sa cible. La recherche sous
  le programme reste.
- `[EXISTANT VÉRIFIÉ]` La désinstallation retire `app`, `runtime` et `integration` entiers : un état placé dans l'un d'eux
  part avec lui. La mise à jour, elle, le trouve et refuse.
- `[EXISTANT VÉRIFIÉ]` Un fichier personnel que MORPHEUS n'a pas écrit, à côté du programme, est un fichier obsolète pour une
  mise à jour, qui le retire. La désinstallation le laisse.
- **Preuve manquante** : le clic et l'affichage du message, sur la page « Emplacements avancés » comme sur celle du
  répertoire, ne sont pas prouvés à l'écran ; un test lit le contrôle et son texte.
- `[EXISTANT VÉRIFIÉ]` Le Setup de fumée lance les CLI des clients installés pour les détecter : `validate-m28.ps1` l'exécute
  en CI, sur une machine jetable. Sur un poste où MORPHEUS est installé, `-SkipInstaller` l'évite.
- **Preuve manquante** : le Setup de fumée nomme toujours ses racines par variables d'environnement. Les branches réelles de
  `GetDataRoot` et de `GetConfigRoot` (installation Standard, pages Avancées) ne sont lues que dans le code.
- **Preuve manquante** : la mise à jour réelle de 1.2.5 vers 1.2.6, suivie d'une désinstallation avec un état sous le
  programme, n'est pas prouvée par la CI. L'ancien effacement de `{app}` ne devrait pas revenir : il est enregistré dans
  l'ancien `unins000.dat`, que le moteur met de côté avec le reste avant qu'Inno Setup ne cherche un journal à compléter.
  Inno Setup en écrit donc un nouveau, avec la seule liste de 1.2.6.

## Traçabilité

Scénarios du moteur : `scripts/verify-windows-transactional-upgrade.ps1`, par numéro. Fumée :
`scripts/verify-windows-setup-mcp-smoke.ps1`. Changement : `2026-12-29-keep-persistent-data-out-of-the-program-directory`.

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Racine choisie sous le programme dans l'assistant | séquence | 3.1, 3.4 | clic et affichage non prouvés (manuel) ; `McpClientIntegrationArchitectureTest#theInstallerRefusesAPersistentRootUnderTheProgramDirectory` |
| R1 | Répertoire du programme qui contient les racines par défaut | déploiement | 2.3, 3.1 | scénario 37 (racine sous le programme, programme non créé) ; fumée, en CI (`validate-m28.ps1`), racines données par variables : les valeurs par défaut de `GetDataRoot` ne sont pas exécutées |
| R1 | Installation silencieuse | séquence | 2.3, 3.1 | scénario 37 (code non nul, motif dans `install.log`) ; fumée, en CI (`validate-m28.ps1`) |
| R1 | Répertoire voisin au nom proche | déploiement | 2.3 | scénario 37 ; fumée, en CI (`validate-m28.ps1`) |
| R2 | Base de données sous le programme | séquence | 2.1 | scénario 33 ; racines du registre : scénario 38 ; variables `MORPHEUS_*` et `provider-plugins` : scénario 42 ; base tenue sans partage : scénario 39 |
| R2 | Base déplacée seule, journal resté | séquence | 2.1 | scénario 41 |
| R2 | État écrit pendant la mise de côté | séquence | 2.2 | scénario 43 ; place reprise entre-temps par un programme : scénario 45 ; place de la charge utile, avant un retour arrière : scénario 46 |
| R2 | État dans la mise de côté d'une transaction interrompue | activité | 2.2 | scénario 34 (les six reprises, deux essais chacune) ; `.install-staging` : scénario 44 |
| R2 | Fichier obsolète du programme | activité | 2.1 | scénario 36 |
| R2 | Répertoire illisible | séquence | 2.1 | scénario 35, avec un lien non suivi |
| R3 | État persistant sous le programme | déploiement | 3.2 | `ProductReleaseContractTest#releaseScriptsEnforcePerUserInstallExactTagChecksumsAndVerifiedToolBootstrap` (liste déclarée) ; fumée, en CI (`validate-m28.ps1`) |
| R3 | Répertoire qui ne porte que le programme | déploiement | 3.2 | fumée et `scripts/verify-windows-setup-lifecycle.ps1`, en CI (`validate-m28.ps1`) |
| R3 | Entrée ajoutée à la charge utile sans être déclarée | composants | 3.3 | violation plantée le 2026-12-28 : `build-installer.ps1` échoue et nomme l'entrée ; état dans une charge utile : scénario 40 |

## Sources

- [ADR-0185](../../architecture/adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) (données séparées du
  programme) et [ADR-0096](../../architecture/adr/GEN-0096-conservative-native-mcp-client-integration.md) (registre des clients).
- [Programmes qui tiennent une installation ouverte](installer-held-program-recovery.md) ; [`MCP.md`](../MCP.md), section 12
  (moteur transactionnel) ; [`INSTALLATION.md`](../../user/INSTALLATION.md) (vue de l'utilisateur).
