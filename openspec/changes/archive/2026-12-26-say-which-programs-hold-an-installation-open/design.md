# Conception : dire quels programmes tiennent une installation ouverte

**Profil :** complet — l'installeur et son moteur changent de comportement.

## Contexte

- [EXISTANT VÉRIFIÉ] `PrepareToInstall` (`MORPHEUS.iss`) lance `update-installation.ps1` caché, attend sa fin, et n'en connaît
  que le code de sortie ; le motif est écrit dans `install.log` par le moteur (`-FailureLogPath`).
- [EXISTANT VÉRIFIÉ] `Move-EntriesWhenReleased` réessaie toutes les 250 ms pendant `$ReleaseWaitSeconds` (30), puis lève une
  erreur qui nomme le fichier ; le moteur rétablit alors la version précédente.
- [EXISTANT VÉRIFIÉ] `Get-LiveEntries` rend les entrées dans l'ordre du système de fichiers : `app` passe avant `morpheus.exe`.
- [EXISTANT VÉRIFIÉ] Le journal distingue `setting-aside`, `activating-payload`, `restoring` et `committed` ; un arrêt brutal
  à chaque phase a son scénario dans `scripts/verify-windows-transactional-upgrade.ps1`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `installer-held-program-recovery` | L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher | D1 |
| `installer-held-program-recovery` | L'installeur ne ferme un programme qu'après un choix explicite | D2 |
| `installer-held-program-recovery` | Un serveur relancé pendant le remplacement ne fait pas échouer la mise à jour | D3 |
| `installer-held-program-recovery` | Un refus nomme ce qui tient l'installation | D4 |

## Composants et frontières

`MORPHEUS.iss` porte le dialogue ; `update-installation.ps1` porte le relevé, la fermeture et le remplacement. Aucun module
Java. Les scripts restent en ASCII et passent sous Windows PowerShell 5.1.

## Modèle de domaine et invariants

Sans objet : aucun type du produit. Invariant du moteur : un processus fermé a son exécutable sous le répertoire
d'installation, comparaison faite sur le chemin complet suivi d'un séparateur.

## Traitements et interactions

Voir la séquence et la vue d'activité.

## États et transitions

Inchangés : les phases du journal restent les mêmes. Mettre le lanceur de côté en premier reste dans `setting-aside`.

## Contrats d'interface

Paramètres nouveaux du moteur : un mode qui relève sans rien toucher et écrit le résultat dans un fichier lu par
l'installeur, comme le fait la détection des clients IA (`morpheus-mcp-detect.ini`) ; un commutateur de fermeture, passé
seulement après le choix de l'utilisateur.

## Persistance et intégrité

Sans objet : ni données ni configuration ne sont touchées (GEN-0185, point 5).

## Transactions, concurrence et idempotence

Le client IA et l'installeur sont concurrents : le premier peut relancer un serveur entre la fermeture et le déplacement. Une
fois `morpheus.exe` déplacé, il ne le peut plus. Fermer un serveur MCP n'interrompt aucune écriture à moitié : une publication
est atomique dans SQLite (DATA-0143).

## Sécurité et isolation

Le relevé et le dialogue ne concernent que les répertoires qui portent une trace de MORPHEUS (marqueur, journal ou rollback).
La fermeture exige le marqueur, relu juste avant : un journal seul ne prouve pas à qui est le répertoire, et la reprise d'une
transaction interrompue passe avant le contrôle de propriété.

Seuls des processus de l'utilisateur courant sont fermés, sans élévation. Le nom du programme parent est affiché ; aucune
ligne de commande n'est lue dans un message ni dans un journal, elle peut porter un secret.

## Gestion des erreurs et reprise

Un relevé impossible (`Win32_Process` en échec, processus sans chemin lisible, parent disparu) n'empêche pas l'installation :
le nom inconnu est dit inconnu et l'attente bornée reste la garde. En mode silencieux, `Win32_Process` en échec est donc
l'exception au refus « avant tout déplacement » : le moteur ne sait pas qu'un programme est ouvert, commence le remplacement,
bute sur le fichier tenu et rétablit la version précédente ; rien n'est fermé, et `install.log` dit que la liste n'a pas pu
être lue. Refuser d'office bloquerait toute mise à jour sur un poste dont WMI est en panne.

Tout refus rétablit la version précédente, s'il y en a une ; une première installation refusée n'en annonce pas. Un fichier ou
un dossier n'est dit tenu qu'après une violation de partage ; sinon le motif de Windows est affiché. Un programme qui a un
dossier de l'installation pour répertoire courant tient ce dossier, et aucun fichier.

## Observabilité

`install.log` porte le fichier tenu et les programmes relevés.

## Performance et stratégie de mesure

Aucun budget. L'attente de 30 secondes par passe est inchangée ; elle ne commence qu'après la réponse de l'utilisateur.

## Compatibilité, migration et retour arrière

L'installeur 1.2.4 publié garde son comportement : la correction vaut pour les versions suivantes, qui remplacent toute
installation antérieure. Retour arrière : retirer le relevé et le dialogue ; le moteur garde son attente.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : la vue de déploiement montre les deux composants et tout ce avec quoi ils interagissent | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il de l'étape de remplacement au résultat ? | Distribution et CI | les quatre | page durable |
| Activité ou décision | flowchart (activité) | Quand l'installeur ferme-t-il un programme ? | Distribution et CI | L'installeur ne ferme un programme qu'après un choix explicite | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type | | | |
| États | stateDiagram-v2 (UML) | Non applicable : les phases du journal ne changent pas | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module Java | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : même acteur, même geste | | | |
| Déploiement | flowchart (déploiement) | Qui tient les fichiers pendant une mise à jour ? | Distribution et CI, Serveur MCP | L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher | page durable |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe nouveau | | | |

### Qui tient les fichiers pendant une mise à jour ?

Type : flowchart (déploiement, adaptation UML) · Portée : existant et cible · Exigences : `installer-held-program-recovery` › L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher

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

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : les quatre exigences de `installer-held-program-recovery`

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

### Quand l'installeur ferme-t-il un programme ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `installer-held-program-recovery` › L'installeur ne ferme un programme qu'après un choix explicite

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

## Décisions

### D1 : le relevé se fait sur le chemin de l'exécutable
- **Nature** : [DÉCISION]
- **Exigences servies** : L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher
- **Choix** : processus dont l'exécutable est sous le répertoire d'installation, parent lu par `Win32_Process`.
- **Alternatives écartées** : le gestionnaire de redémarrage de Windows, qu'Inno Setup sait appeler (il ne connaît que les
  fichiers de `[Files]`, et la charge utile n'en fait pas partie ; il proposerait de fermer le client IA) ; un nom de
  processus (un autre MORPHEUS serait nommé).
- **Compromis** : un programme étranger qui tient un fichier n'est pas nommé ; le fichier l'est.
- **ADR** : GEN-0185 respecté.

### D2 : trois choix, la fermeture n'est jamais implicite
- **Nature** : [DÉCISION]
- **Exigences servies** : L'installeur ne ferme un programme qu'après un choix explicite
- **Choix** : réessayer, fermer, annuler. En mode silencieux : refus nommé.
- **Alternatives écartées** : fermer d'office (une réponse en cours serait coupée sans accord) ; une option de fermeture en
  mode silencieux (aucun besoin constaté).
- **Compromis** : un dialogue de plus chez qui a un client IA ouvert.
- **ADR** : GEN-0096 respecté.

### D3 : le lanceur part le premier
- **Nature** : [DÉCISION]
- **Exigences servies** : Un serveur relancé pendant le remplacement ne fait pas échouer la mise à jour
- **Choix** : `morpheus.exe` est la première entrée mise de côté et la dernière activée ; après accord, chaque nouvel essai
  ferme d'abord ce qui a été relancé.
- **Alternatives écartées** : allonger l'attente (un client peut relancer sans fin) ; renommer le répertoire entier
  (Windows le refuse tant qu'un fichier y est tenu).
- **Compromis** : la reprise sans journal lisible se fonde sur la présence de `morpheus.exe` ; ses scénarios sont à rejouer
  avec ce nouvel ordre.
- **ADR** : GEN-0185 respecté.

### D4 : le motif du refus remonte dans la fenêtre
- **Nature** : [DÉCISION]
- **Exigences servies** : Un refus nomme ce qui tient l'installation
- **Choix** : le moteur écrit le motif dans un fichier que l'installeur relit et affiche, en plus de `install.log`.
- **Alternatives écartées** : renvoyer l'utilisateur au seul journal (c'est la situation constatée).
- **Compromis** : un fichier temporaire de plus.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le désinstalleur peut laisser des fichiers tenus par un serveur ouvert | `MORPHEUS.iss`, `[UninstallDelete]` | même situation | hors périmètre, à traiter à part |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'installeur nomme … | les cinq | `scripts/verify-windows-transactional-upgrade.ps1`, scénarios 21, 28, 30 et 32 | vert |
| L'installeur ne ferme … | les trois | scénarios 22, 23, 28 et 31 pour le moteur ; dialogue relu par `McpClientIntegrationArchitectureTest` ; aucun clic automatisé | vert |
| Un serveur relancé … | les deux | scénarios 24 et 25 ; arrêts brutaux du scénario 26 | vert |
| Un refus nomme … | les quatre | `scripts/verify-windows-setup-mcp-smoke.ps1` sur le Setup construit, en mode silencieux ; scénarios 22, 25, 27 et 29 | vert |

## Documentation durable et diagrammes à mettre à jour

Page durable `installer-held-program-recovery.md` ; `docs/developer/MCP.md` (section du setup) ; `docs/user/INSTALLATION.md`.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Trois choix, et fermeture des seuls programmes lancés depuis l'installation, après accord.
- Mode silencieux : refus nommé, rien n'est fermé.
