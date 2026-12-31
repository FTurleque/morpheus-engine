# Conception : garder les données persistantes hors du répertoire du programme

**Profil :** complet — l'assistant, le moteur transactionnel et la désinstallation changent de comportement.

## Contexte

- [EXISTANT VÉRIFIÉ] `GetDataRoot` et `GetConfigRoot` (`MORPHEUS.iss`) rendent la valeur de la page Avancé sans la comparer à
  `WizardDirValue()`. Il n'existe aucun `NextButtonClick`.
- [EXISTANT VÉRIFIÉ] `Get-LiveEntries` (`update-installation.ps1`) rend toute entrée hors `$ReservedNames` ; elles passent
  dans `.install-rollback`, que `Complete-CommittedTransaction` supprime. Une mise de côté dont aucun journal ne parle est
  supprimée avant la transaction suivante.
- [EXISTANT VÉRIFIÉ] `[UninstallDelete]` porte `Type: filesandordirs; Name: "{app}"`, justifié par un commentaire : le
  répertoire ne contiendrait que des fichiers programme.
- [EXISTANT VÉRIFIÉ] La base par défaut est `morpheus.db` sous la racine de données (`CliLayout#resolve`) ; `MORPHEUS_DB`
  permet un autre nom. Le fichier d'identités distant est `remote-auth.txt` sous la configuration
  (`RemoteApiLaunchOptions`), le journal d'accès `morpheus-remote-access.jsonl` à côté (`RemoteAccessJournal`).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `installer-program-data-separation` | L'installeur refuse une racine persistante placée sous le répertoire du programme | D1 |
| `installer-program-data-separation` | La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS | D2, D3 |
| `installer-program-data-separation` | La désinstallation ne retire que les fichiers du programme | D4 |

## Composants et frontières

`MORPHEUS.iss` valide les choix et déclare ce que la désinstallation retire ; `update-installation.ps1` cherche l'état et
refuse. `build-installer.ps1` compare la charge utile à la liste. Aucun module Java de production. Les scripts restent en
ASCII et passent sous Windows PowerShell 5.1.

## Modèle de domaine et invariants

Sans objet pour le produit. Invariants de l'installeur : une racine persistante effective n'est jamais sous `{app}` ; rien
de ce que le moteur ou le désinstalleur supprime n'est un état MORPHEUS.

## Traitements et interactions

Voir les vues de séquence et d'activité. L'assistant contrôle deux fois : à la sortie de la page des répertoires, pour
répondre tout de suite, et dans `PrepareToInstall`, seul point commun aux modes interactif et silencieux.

## États et transitions

Les phases du journal ne changent pas. Une transaction interrompue `setting-aside`, `activating-payload` ou `restoring` est
d'abord rétablie, ce qui remet l'état à sa place, puis le refus tombe. Une transaction `committed`, ou une mise de côté sans
journal, n'est soldée que si la mise de côté ne porte aucun état.

## Contrats d'interface

Le moteur reçoit deux paramètres nouveaux, `-DataRoot` et `-ConfigRoot` : il refait la comparaison sur les chemins longs,
que Pascal Script ne sait pas développer. Un refus suit le chemin existant : `Write-Refusal`, rapport INI, `install.log`,
affichage par `DescribeRefusal`. La clé INI `Reason` porte l'emplacement ; aucune clé nouvelle.

## Persistance et intégrité

Aucun format ne change. La recherche lit au plus les seize premiers octets d'un fichier et n'ouvre jamais une base par
SQLite : ni verrou, ni journal créé.

## Transactions, concurrence et idempotence

La recherche précède toute écriture dans le répertoire. Un programme peut encore écrire un état entre elle et la mise de
côté : l'installeur refuse de configurer une telle racine, mais une version antérieure l'acceptait. Une seconde recherche, sur
la mise de côté, précède donc la phase `activating-payload` ; un état trouvé y fait rétablir la version précédente avec lui.
Un refus relancé donne le même refus.

## Sécurité et isolation

La recherche ne suit pas les points de réanalyse. Un lien trouvé sous le programme est nommé et refusé, comme
`Assert-NoReparsePoint` le fait pour la racine. Aucun contenu de fichier n'est journalisé, seulement un chemin.

## Gestion des erreurs et reprise

Un répertoire illisible refuse la mise à jour : ne pas savoir n'est pas « aucun état ». L'utilisateur déplace l'état, puis
relance l'installeur. Un état resté dans `.install-rollback` se reprend de la même façon, l'emplacement étant nommé.

## Observabilité

`install.log` porte le motif et l'emplacement. Le journal du désinstalleur (`/LOG`) porte les entrées retirées.

## Performance et stratégie de mesure

Aucun budget. La recherche parcourt un arbre de programme et lit seize octets par fichier ; sa durée est consignée par la
tâche 2.1.

## Compatibilité, migration et retour arrière

Une installation qui porte ses données sous le programme ne se met plus à jour avant que l'utilisateur les déplace. Le
désinstalleur de la version déjà installée reste l'ancien : tant que la mise à jour est refusée, une désinstallation efface
encore ces données. Tous les messages de refus et la page utilisateur le disent. Retour arrière : retirer les gardes, sans
donnée à convertir.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui empêche qu'un état soit supprimé ? | Distribution et CI | les trois | page durable |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il quand un état est sous le programme ? | Distribution et CI | La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS | page durable |
| Activité ou décision | flowchart (activité) | Quand une transaction interrompue peut-elle être soldée ? | Distribution et CI | La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du produit | | | |
| États | stateDiagram-v2 (UML) | Non applicable : les phases du journal ne changent pas | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun format ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module Java de production | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : mêmes acteurs, mêmes gestes | | | |
| Déploiement | flowchart (déploiement) | Où vivent le programme et l'état sur le poste ? | Distribution et CI | L'installeur refuse une racine persistante placée sous le répertoire du programme | page durable |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui empêche qu'un état soit supprimé ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `installer-program-data-separation`

```mermaid
flowchart LR
    build["build-installer.ps1"]
    iss["MORPHEUS.iss"]
    moteur["update-installation.ps1"]
    desinst["[UninstallDelete]"]
    log["install.log"]
    iss -->|"lance"| moteur
    iss -->|"déclare"| desinst
    moteur -->|"motif du refus"| log
    iss -.->|"racines effectives"| moteur
    build -.->|"compare la charge utile à la liste"| desinst
```

L'assistant refuse le mauvais choix, le moteur refuse l'état déjà là, et la liste déclarée limite la désinstallation. Le
pointillé marque ce que ce change ajoute.

### Que se passe-t-il quand un état est sous le programme ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant S as MORPHEUS.iss
    participant M as update-installation.ps1
    participant R as Répertoire du programme
    U->>S: lancer la mise à jour
    S->>M: remplacer, avec les racines effectives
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
```

Le refus précède d'ordinaire la première mise de côté : rien n'est à rétablir. Un état écrit entre-temps fait rétablir la
version précédente avec lui.

### Quand une transaction interrompue peut-elle être soldée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS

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

Remettre des fichiers à leur place ne perd aucun état ; toute suppression faite par une reprise est précédée d'une recherche.

### Où vivent le programme et l'état sur le poste ?

Type : flowchart (déploiement, adaptation UML) · Portée : existant et cible · Exigences : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme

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
    unins -.->|"retire seulement"| exe
    exe -->|"lit et écrit"| etat
```

Les deux ensembles sont disjoints : c'est l'invariant que l'installeur vérifie avant d'écrire.

## Décisions

### D1 : deux contrôles, dans l'assistant et avant le remplacement
- **Nature** : [PROPOSITION]
- **Exigences servies** : L'installeur refuse une racine persistante placée sous le répertoire du programme
- **Choix** : `NextButtonClick` pour répondre sur la page, `PrepareToInstall` pour tout mode, moteur pour les chemins longs.
- **Alternatives écartées** : la seule page (le mode silencieux et `/DIR` y échapperaient) ; déplacer la racine d'office
  (elle ne serait plus celle que l'utilisateur a choisie). Inno Setup n'offre aucun contrôle natif entre deux répertoires.
- **Compromis** : la même règle est écrite en Pascal et en PowerShell ; le moteur fait foi.
- **ADR** : GEN-0185 respecté.

### D2 : l'état se reconnaît à son contenu et à ses noms
- **Nature** : [PROPOSITION]
- **Exigences servies** : La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS
- **Choix** : est un état toute racine effective, racine du registre des clients ou racine nommée par `MORPHEUS_DATA_DIR` et
  `MORPHEUS_CONFIG_DIR` située sous le programme, le fichier que nomme `MORPHEUS_DB`, tout fichier dont l'en-tête est celui
  d'une base SQLite, tout fichier `*-journal`, `*-wal` ou `*-shm`, un répertoire `provider-plugins`, et les fichiers
  `remote-auth.txt`, `morpheus-remote-access*.jsonl` et `mcp-client-integrations.json`. Un scénario vérifie que la charge
  utile n'en contient aucun.
- **Alternatives écartées** : refuser toute entrée inconnue (le retrait des fichiers obsolètes, prouvé par le cycle de vie,
  deviendrait impossible) ; chercher le seul nom `morpheus.db` (`MORPHEUS_DB` permet un autre nom).
- **Compromis** : un fichier personnel que MORPHEUS n'a pas écrit reste traité comme un fichier obsolète. Il en va de même
  d'une configuration au nom inconnu quand la racine est le répertoire du programme lui-même : aucune liste des fichiers
  d'une version antérieure ne permet de la distinguer.
- **ADR** : GEN-0185 respecté.

### D3 : refuser, ne pas déplacer
- **Nature** : [PROPOSITION]
- **Exigences servies** : La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS
- **Choix** : refus nommé avant toute écriture.
- **Alternatives écartées** : épargner l'état et mettre à jour autour (l'installation resterait exposée à l'ancien
  désinstalleur) ; le déplacer (les clients et le terminal pointeraient sur l'ancien chemin).
- **Compromis** : une mise à jour silencieuse échoue chez ces utilisateurs jusqu'à leur action.
- **ADR** : non concerné.

### D4 : la désinstallation nomme ce qu'elle retire
- **Nature** : [PROPOSITION]
- **Exigences servies** : La désinstallation ne retire que les fichiers du programme
- **Choix** : une ligne `[UninstallDelete]` par entrée de premier niveau de la charge utile et par nom réservé du moteur,
  puis `dirifempty` sur `{app}`. La construction compare la liste à la charge utile.
- **Alternatives écartées** : une condition sur la ligne actuelle (Inno Setup enregistre ces entrées à l'installation, il ne
  les réévalue pas à la désinstallation) ; un effacement en Pascal précédé d'une recherche (une erreur de recherche
  effacerait tout).
- **Compromis** : un fichier étranger laisse le répertoire en place ; une entrée retirée d'une version future reste dans la
  liste tant qu'une version installable l'a posée.
- **ADR** : GEN-0185 respecté.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le commentaire dit que `{app}` ne contient que le programme | `MORPHEUS.iss`, `[UninstallDelete]` | page « Emplacements avancés », qui accepte tout répertoire | corrigé par la tâche 3.2 |
| Une installation Standard sous `%LOCALAPPDATA%\MORPHEUS` place aussi les données sous le programme ; l'audit ne cite que le mode Avancé | `MORPHEUS.iss`, `GetDataRoot` | AUD-DEP-44 | couvert par la première exigence |
| La suite d'architecture exige la ligne qui efface tout | `ProductReleaseContractTest#releaseScriptsEnforcePerUserInstallExactTagChecksumsAndVerifiedToolBootstrap` | GEN-0185, point 5 | assertion remplacée par une plus stricte, justifiée dans la PR |

## Stratégie de vérification

Les cibles sont des fichiers `.iss` et `.ps1`, qu'aucune règle de bytecode ne voit : assertions textuelles pour le contrat,
scénarios exécutés sous Windows pour le comportement.

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'installeur refuse une racine … | Installation silencieuse ; Répertoire du programme qui contient les racines par défaut ; Répertoire voisin au nom proche | `scripts/verify-windows-transactional-upgrade.ps1`, scénario 37 ; `scripts/verify-windows-setup-mcp-smoke.ps1`, Setup de fumée | écrits ; la fumée tourne en CI |
| L'installeur refuse une racine … | Racine choisie sous le programme dans l'assistant | présence du contrôle lue par `McpClientIntegrationArchitectureTest` | écrit ; clic et affichage non prouvés |
| La mise à jour refuse … | tous | `scripts/verify-windows-transactional-upgrade.ps1`, scénarios 33 à 39 et 41 à 45 | écrits |
| La désinstallation … | État persistant sous le programme | `scripts/verify-windows-setup-mcp-smoke.ps1` ; liste lue par `ProductReleaseContractTest` | écrits ; la fumée tourne en CI |
| La désinstallation … | Répertoire qui ne porte que le programme | `scripts/verify-windows-setup-mcp-smoke.ps1` et `scripts/verify-windows-setup-lifecycle.ps1`, assertions existantes, sans changement | tournent en CI |
| La désinstallation … | Entrée ajoutée à la charge utile sans être déclarée | contrôle de `distribution/build-installer.ps1`, violation plantée | écrit |

## Documentation durable et diagrammes à mettre à jour

Page durable à créer `docs/developer/specifications/installer-program-data-separation.md`, avec les quatre vues et sa ligne
d'index ; [`INSTALLATION.md`](../../../../docs/user/INSTALLATION.md) ; [`MCP.md`](../../../../docs/developer/MCP.md) ;
[`07-vue-deploiement.md`](../../../../docs/architecture/arc42/07-vue-deploiement.md).

## Questions ouvertes

Aucune.
