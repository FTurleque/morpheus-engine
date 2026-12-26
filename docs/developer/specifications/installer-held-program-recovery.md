# Programmes qui tiennent une installation ouverte (`installer-held-program-recovery`)

Spec de référence : [`openspec/specs/installer-held-program-recovery/spec.md`](../../../openspec/specs/installer-held-program-recovery/spec.md)
· Changement archivé `2026-12-26-say-which-programs-hold-an-installation-open`
· Relevé du 2026-12-25 sur `2e0ca72a8`.

## Objet et périmètre

Un client IA garde ouvert le serveur MCP qu'il a lancé, et Windows refuse de remplacer les fichiers d'un programme ouvert.
L'installeur Windows nomme ces programmes, propose de les fermer, et sa mise à jour aboutit entière ou laisse la version
précédente.

- **Acteurs** : utilisateur de l'installeur ; déploiement silencieux ; client IA qui lance `morpheus.exe`.
- **Inclus** : `distribution/windows/MORPHEUS.iss` (dialogue, message de refus) et
  `distribution/windows/update-installation.ps1` (relevé, fermeture, ordre du remplacement).
- **Exclus** : fermer le client IA ou un programme situé hors du répertoire d'installation ; la désinstallation ;
  l'archive portable.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher | nom, nombre et programme qui les a lancés, avant tout déplacement | `[EXIGENCE]` |
| R2 | L'installeur ne ferme un programme qu'après un choix explicite | réessayer, fermer ces seuls programmes, annuler | `[EXIGENCE]` |
| R3 | Un serveur relancé pendant le remplacement ne fait pas échouer la mise à jour | le lanceur part le premier et revient le dernier | `[EXIGENCE]` |
| R4 | Un refus nomme ce qui tient l'installation | fichier ou dossier tenu, sinon motif de Windows ; programmes ; version précédente conservée s'il y en a une | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]`, dans `update-installation.ps1` sauf mention contraire :

- **Relevé** (`-SurveyPrograms`, `Get-InstallationPrograms`) : les processus dont l'exécutable est sous le répertoire
  d'installation, chemin complet suivi d'un séparateur. Un chemin court (`PROGRA~1`) est développé, même quand son
  fichier a déjà été déplacé. Le programme lanceur est le premier ancêtre situé hors de l'installation, car le lanceur
  empaqueté se relance lui-même ; un ancêtre plus jeune que son enfant est un identifiant réutilisé, et le lanceur est
  alors dit inconnu. La ligne de commande n'est pas demandée à Windows. Un répertoire sans marqueur, journal ni rollback n'a
  pas de programme de MORPHEUS : le relevé est vide et c'est le refus de propriété qui parle.
- **Dialogue** (`ResolveOpenPrograms`, `MORPHEUS.iss`) : trois réponses. « Réessayer », réponse par défaut, refait le
  relevé ; « Fermer ces programmes » passe `-CloseHeldPrograms` au moteur ; « Annuler » ne ferme ni ne déplace rien.
- **Relevé impossible** (`Win32_Process` en échec) : l'installation continue, même en mode silencieux. Le moteur ne sait pas
  qu'un programme est ouvert, commence donc le remplacement, bute sur le fichier tenu au bout de l'attente et rétablit la
  version précédente. Rien n'est fermé et `install.log` dit que la liste n'a pas pu être lue.
- **Sans `-CloseHeldPrograms`**, donc toujours en mode silencieux : le moteur attend, au plus `-ReleaseWaitSeconds`, que
  les programmes ouverts se terminent d'eux-mêmes, puis refuse sans avoir déplacé un fichier, reprise d'une transaction
  interrompue comprise.
- **Avec `-CloseHeldPrograms`** : `morpheus.exe` est mis de côté, les programmes de l'installation sont fermés, puis le
  reste est mis de côté. Windows déplace l'exécutable d'un programme qui tourne : après ce premier déplacement, un client
  ne peut plus relancer de serveur. Chaque nouvel essai sur un fichier tenu ferme d'abord ce qui reste. L'identité d'un
  processus (heure de démarrage) est revérifiée avant sa fermeture. Une fois la transaction `committed`, plus rien n'est
  fermé : un serveur lancé à ce moment est celui de la nouvelle version. Dans un répertoire sans marqueur, rien n'est fermé,
  même avec ce commutateur : la reprise d'un journal passe avant le contrôle de propriété.
- **Ordre** : `morpheus.exe` est la première entrée mise de côté ou retirée, la dernière activée ou remise. Sa présence
  dit donc que la version en place est entière, ce que lit la reprise quand le journal est perdu ou illisible.
- **Refus** (`Write-Refusal`) : `install.log` porte le motif, le fichier tenu, les programmes relevés au moment du refus
  (ou qu'aucun ne tourne, ou que la liste n'a pas pu être lue) et, s'il y en a une, que la version précédente est
  conservée. « Tenu » n'est écrit qu'après une violation de partage ; sinon (droits, disque plein, chemin trop long) le motif
  de Windows est affiché. Un programme qui a un dossier de l'installation pour répertoire courant tient ce dossier sans tenir
  de fichier : le dossier est nommé. S'il s'agit d'un sous-dossier, Windows ne répond que « accès refusé », et le motif
  évoque les deux causes possibles. Le même relevé est écrit dans `{tmp}\morpheus-install-report.ini`, en UTF-16, que l'installeur affiche.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Déploiement | flowchart (déploiement, adaptation UML) | Qui tient les fichiers pendant une mise à jour ? | Distribution et CI, Serveur MCP | R1 | [ci-dessous](#qui-tient-les-fichiers-pendant-une-mise-à-jour-) |
| Séquence | sequenceDiagram (UML) | Que se passe-t-il de l'étape de remplacement au résultat ? | Distribution et CI | R1, R2, R3, R4 | [ci-dessous](#que-se-passe-t-il-de-létape-de-remplacement-au-résultat-) |
| Activité | flowchart (activité, adaptation UML) | Quand l'installeur ferme-t-il un programme ? | Distribution et CI | R2 | [ci-dessous](#quand-linstalleur-ferme-t-il-un-programme-) |

Non applicables : composants (le déploiement montre les deux) ; classes, persistance et paquets (aucun module Java) ;
états (les phases du journal sont dans [`MCP.md`](../MCP.md), section 12) ; cas d'utilisation (un seul acteur, un seul
geste) ; contexte (aucun système externe).

### Qui tient les fichiers pendant une mise à jour ?

Type : déploiement (organigramme, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart LR
    subgraph poste["Poste Windows de l'utilisateur"]
        client["Client IA"]
        serveur["morpheus.exe mcp --stdio"]
        subgraph racine["Répertoire d'installation"]
            exe["morpheus.exe"]
            app["app et runtime"]
        end
        setup["MORPHEUS.iss"]
        moteur["update-installation.ps1"]
        journal["install.log"]
    end
    client -->|"lance"| serveur
    serveur -->|"tient ouverts"| app
    setup -->|"exécute"| moteur
    moteur -->|"remplace"| racine
    moteur -.->|"relève et, après accord, ferme"| serveur
    moteur --> journal
```

Le client IA n'est jamais fermé : seul ce qui s'exécute depuis le répertoire remplacé l'est.

### Que se passe-t-il de l'étape de remplacement au résultat ?

Type : séquence (UML) · Existant vérifié · Exigences R1 à R4.

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant S as MORPHEUS.iss
    participant M as update-installation.ps1
    participant P as Programmes de l'installation
    S->>M: relever, sans rien toucher
    M->>P: exécutables sous le répertoire
    M-->>S: programmes et lanceurs
    alt aucun programme
        S->>M: remplacer
    else programmes nommés, fermeture acceptée
        U->>S: fermer ces programmes
        S->>M: remplacer, fermeture permise
        M->>M: mettre morpheus.exe de côté
        M->>P: fermer
        M->>M: mettre le reste de côté, activer, morpheus.exe en dernier
    else annulation ou mode silencieux
        S-->>U: refus nommé, rien n'a bougé
    end
    alt fichier encore tenu
        M->>M: rétablir la version précédente
        M-->>S: refus, fichier et programmes
    else remplacement fini
        M-->>S: version en place
    end
```

En mode silencieux, l'installeur ne demande rien et lance directement le remplacement : c'est le moteur qui relève, attend
et refuse.

### Quand l'installeur ferme-t-il un programme ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigence R2.

```mermaid
flowchart TD
    r(["Relevé"]) --> q{"Programme lancé depuis l'installation ?"}
    q -->|"non"| go["Remplacer"]
    q -->|"oui"| sil{"Mode silencieux ?"}
    sil -->|"oui"| refus["Refus nommé, rien n'est fermé"]
    sil -->|"non"| choix{"Choix de l'utilisateur"}
    choix -->|"réessayer"| r
    choix -->|"annuler"| refus
    choix -->|"fermer"| ferme["Fermer ces seuls processus"]
    ferme --> go
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Un programme dont Windows ne rend pas le chemin (lancé avec élévation, ou par un autre compte) n'est
  pas nommé : le refus porte alors le fichier tenu et dit qu'aucun programme de l'installation n'a été trouvé.
- `[EXISTANT VÉRIFIÉ]` Quand le journal est perdu ou illisible, la reprise rend une version entière, mais un fichier que
  seule l'autre version possède peut rester à côté : rien ne dit à qui il appartient. La mise à jour suivante le retire.
- `[QUESTION]` La désinstallation rencontre la même situation ; son moteur est celui d'Inno Setup et elle est à traiter à
  part.

- `[EXISTANT VÉRIFIÉ]` Le scénario 26 arrête le moteur entre deux opérations sur les fichiers, jamais au milieu d'une seule :
  suppression récursive d'un dossier, extraction de la charge utile, écriture du brouillon du journal ou du marqueur. La
  reprise y est interrompue une seule fois, et seulement si le journal est lisible, par copie des fichiers et non par arrêt
  d'un processus ; l'égalité des deux est vérifiée à chaque point de la première interruption.

## Traçabilité

Scénarios du moteur : `scripts/verify-windows-transactional-upgrade.ps1`, par numéro. Setup construit :
`scripts/verify-windows-setup-mcp-smoke.ps1`. Dialogue : `McpClientIntegrationArchitectureTest`.

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Serveurs MCP ouverts par un client IA | déploiement, séquence | `2026-12-26-say-which-programs-hold-an-installation-open`, 2.1 | scénario 21 |
| R1 | Aucun programme ouvert | séquence | 2.1 | scénarios 21 (relevé vide) et 3 |
| R1 | Répertoire voisin au nom proche | séquence | 2.1 | scénario 21 ; programme illisible d'un autre répertoire : scénario 30 |
| R1 | Répertoire que MORPHEUS n'a pas créé | activité | 2.1 | scénario 28 |
| R1 | Relevé impossible | séquence | 2.1 | scénario 32 |
| R2 | Fermeture acceptée | activité | 2.2, 3.1 | scénario 23 ; sans accord, programme ouvert avant ou pendant le remplacement : scénarios 22 et 31 ; `#theInstallerClosesProgramsOnlyAfterTheUserChoseIt` |
| R2 | Annulation | activité | 3.1 | scénario 21 (le relevé ne touche à rien) ; `#theInstallerClosesProgramsOnlyAfterTheUserChoseIt` ; annulation constatée à l'écran le 2026-12-25 sur le Setup de fumée (serveur encore ouvert, installation inchangée) ; **preuve manquante** en automatique |
| R2 | Fermeture manuelle puis nouvel essai | activité | 3.1 | fumée (serveur fermé, puis mise à jour) ; **preuve manquante** pour le clic lui-même |
| R3 | Client qui relance son serveur | séquence | 2.2, 2.3 | scénario 24 (le client redémarre ensuite sur la nouvelle version) ; arrêts brutaux du scénario 26 |
| R3 | Fichier encore tenu | séquence | 2.2 | scénario 25 |
| R4 | Installation silencieuse | séquence | 2.4, 3.2 | scénario 22 ; fumée (`open-server-refusal`) |
| R4 | Aucun programme de l'installation en cause | séquence | 2.4 | scénario 25 |
| R4 | Refus sans fichier tenu | séquence | 2.4 | scénario 27 ; erreur des premières lignes du moteur : scénario 29 ; fumée (`foreign-directory`) |
| R4 | Première installation refusée | séquence | 2.4 | scénario 27 ; fumée (`foreign-directory`) |

## Sources

- [ADR-0185](../../architecture/adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) (mise à jour en
  place, sans élévation, données séparées) et
  [ADR-0096](../../architecture/adr/GEN-0096-conservative-native-mcp-client-integration.md) (aucun client modifié sans
  sélection).
- [`MCP.md`](../MCP.md), section 12 (moteur transactionnel, journal, mode de fumée) ;
  [`INSTALLATION.md`](../../user/INSTALLATION.md) (mise à jour vue par l'utilisateur).
