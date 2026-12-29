# Répertoire de logs annoncé et journal écrit (`logs-directory-truth`)

Spec de référence : [`openspec/specs/logs-directory-truth/spec.md`](../../../openspec/specs/logs-directory-truth/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le produit annonce un répertoire de logs (disposition du processus, commande `paths`, `MORPHEUS_LOGS_DIR`, pages
utilisateur). Cette capacité exige qu'un mode du journal opérationnel écrive réellement là, ou que le répertoire ne
soit pas annoncé.

- **Acteurs** : opérateur d'un service ; lanceur `MorpheusMain`.
- **Inclus** : mode `file`, fichier JSON-lines, rotation, permissions privées, refus d'un répertoire inutilisable.
- **Exclus** : choix du mode ([`operational-log-mode.md`](operational-log-mode.md)) ; sortie d'erreur des utilisateurs
  de `System.Logger`, qui ne passent pas par le fichier (BE-0146, décision 9).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | An announced logs directory SHALL have a writer | le mode `file` écrit sous le répertoire que `paths` imprime ; borné, privé ; répertoire inutilisable = refus nommé | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`RotatingOperationalLogFile`, `OperationalRuntime`, `MorpheusMain`, ADR BE-0146) :

- **Destination** : `morpheus-operational.jsonl` (`FILE_NAME`) sous le répertoire de logs. Le lanceur le résout comme la
  commande `paths` pour les mêmes arguments (environnement, ou `logs` à côté d'un `--data-dir`) et le nomme une seule
  fois au runtime (`writeLogFileIn`, puits différé `DeferredOperationalEventSink`). Une seconde destination est refusée.
- **Borne** : `MAX_FILE_BYTES` par fichier ; l'événement qui franchirait la borne ouvre un nouveau fichier ; les
  générations précédentes sont `.1` (la plus récente) à `.<KEPT_GENERATIONS>` ; la plus ancienne est supprimée. Un
  événement plus grand que la borne est écrit seul. Les valeurs sont dans les constantes, pas recopiées ici.
- **Privé** : répertoire et fichiers passent par `LocalWritePermissionHardener`. Un fichier est créé vide et privé, à
  l'ouverture comme à chaque rotation, avant de recevoir un événement. À l'ouverture, le fichier courant et chaque
  génération déjà présents sont restreints au compte, et leurs événements sont gardés ; ils ne le sont pas de nouveau à
  chaque événement.
- **Refus** : répertoire non créable, répertoire ou fichier non privé, autre chose qu'un fichier au nom du journal ou d'une
  génération : `OperationalLogFileException` dont le message
  commence par `OPERATIONAL_LOG_FILE_UNUSABLE` (`REFUSAL`) et nomme `MORPHEUS_LOGS_DIR` ; le lanceur sort avec
  `CliExitCode.IO_ERROR` avant toute action, sans repli sur la sortie d'erreur.
- **Écriture perdue après ouverture** : comptée dans `operational.log.write.failed`, l'événement est abandonné.
- Rien n'est tenu ouvert : la taille est relue à chaque événement, plusieurs processus d'un même compte peuvent écrire.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (flowchart) | Qui résout le répertoire annoncé, et qui y écrit ? | CLI et câblage, Socle applicatif, Ingestion et publication | R1 | [ci-dessous](#qui-résout-le-répertoire-annoncé-et-qui-y-écrit-) |
| Activité | activité (flowchart) | Comment un événement arrive-t-il dans le fichier, et quand tourne-t-il ? | Socle applicatif | R1 | [ci-dessous](#comment-un-événement-arrive-t-il-dans-le-fichier-et-quand-tourne-t-il-) |
| Séquence | séquence (sequenceDiagram) | Que se passe-t-il au lancement en mode `file` ? | CLI et câblage, Socle applicatif | R1 | [ci-dessous](#que-se-passe-t-il-au-lancement-en-mode-file-) |
| États | états (stateDiagram-v2) | Quand le journal en mode `file` a-t-il une destination ? | CLI et câblage, Socle applicatif | R1 | [ci-dessous](#quand-le-journal-en-mode-file-a-t-il-une-destination-) |

Non applicables : classes (les types du journal sont dessinés dans [`operational-log-mode.md`](operational-log-mode.md#quel-puits-chaque-mode-choisit-il-)) ;
persistance (un fichier JSON-lines, aucune table) ; paquets (aucune frontière de module propre) ; cas d'utilisation (un
seul acteur, un seul réglage) ; déploiement (un seul processus, un fichier local) ; contexte (aucun système externe).

### Qui résout le répertoire annoncé, et qui y écrit ?

Type : composants · Existant vérifié (`MorpheusMain`, `MorpheusPathsCli`, `CliLayout`, `OperationalRuntime`) · Exigence R1.

```mermaid
flowchart LR
    subgraph CLI["CLI et câblage"]
        M["MorpheusMain"]
        PC["MorpheusPathsCli : commande paths"]
        L["CliLayout.logsDirectory()"]
    end
    subgraph SOC["Socle applicatif : operability"]
        RT["OperationalRuntime"]
        D["DeferredOperationalEventSink"]
        SK{{"port OperationalEventSink"}}
        F["RotatingOperationalLogFile"]
    end
    subgraph ING["Ingestion et publication : files"]
        H["LocalWritePermissionHardener"]
    end
    FS[("répertoire de logs<br/>morpheus-operational.jsonl")]
    M -->|"résout"| L
    PC -->|"imprime logs="| L
    M -->|"writeLogFileIn"| RT
    RT -->|"directTo"| D
    D -. "réalise" .-> SK
    F -. "réalise" .-> SK
    D -->|"délègue emit"| F
    F -->|"rend privé"| H
    F -->|"ajoute, tourne"| FS
```

`MorpheusMain` et la commande `paths` lisent le même `CliLayout` : le répertoire imprimé et le répertoire écrit ont une
seule source. Le socle applicatif ne connaît pas la disposition du processus ; il reçoit le chemin du lanceur.
`RotatingOperationalLogFile` porte la borne et la rotation, `LocalWritePermissionHardener` les permissions.

### Comment un événement arrive-t-il dans le fichier, et quand tourne-t-il ?

Type : activité · Existant vérifié (`RotatingOperationalLogFile.openFile`, `write`, `rotate`) · Exigence R1, scénarios « The file is
bounded », « The file is private » et « A log file found open to other accounts ».

```mermaid
flowchart TD
    O["ouverture du journal"] --> P["restreindre le fichier courant et les générations présents"]
    P --> T{"tous privés ?"}
    T -- non --> X["refus OPERATIONAL_LOG_FILE_UNUSABLE, lancement arrêté"]
    T -- oui --> E["événement émis par le puits file"]
    E --> C["créer le fichier, déjà privé, s'il manque"]
    C --> S{"taille actuelle > 0 et taille + ligne > borne ?"}
    S -- non --> A["ajouter la ligne"]
    S -- oui --> R["supprimer la plus ancienne génération"]
    R --> D["décaler N-1 vers N, ... 1 vers 2"]
    D --> M["fichier courant devient .1"]
    M --> N["créer un nouveau fichier, déjà privé"]
    N --> A
    A --> OK["fin"]
    C -. "IOException" .-> F["compteur operational.log.write.failed, événement perdu"]
    A -. "IOException" .-> F
```

La restriction n'a lieu qu'à l'ouverture : la refaire coûterait une écriture de droits par ligne. La taille est relue à
chaque événement : la borne tient sans fichier gardé ouvert. La génération la plus ancienne
disparaît avant le décalage des autres. Un échec d'écriture ne remonte pas à l'appelant, il est compté.

### Que se passe-t-il au lancement en mode `file` ?

Type : séquence · Existant vérifié (`MorpheusMain.main`, `refusedOperationalLogFile`) · Exigence R1, scénario « A directory that cannot be
written is refused by name ».

```mermaid
sequenceDiagram
    participant M as "MorpheusMain"
    participant L as "CliLayout"
    participant RT as "OperationalRuntime"
    participant F as "RotatingOperationalLogFile"
    M->>L: "resolve(--data-dir, environnement).logsDirectory()"
    M->>RT: "writeLogFileIn(logsDirectory)"
    RT->>F: "open(directory, metrics)"
    alt "répertoire utilisable"
        F-->>RT: "puits ouvert, destination nommée une fois"
        M->>M: "la commande s'exécute"
    else "répertoire inutilisable"
        F-->>M: "OperationalLogFileException OPERATIONAL_LOG_FILE_UNUSABLE"
        M-->>M: "une ligne MORPHEUS error [5], sortie 5"
    end
```

Le refus vient avant l'exécution de la commande. Le code de sortie est celui de `CliExitCode.IO_ERROR`, et la ligne nomme
le réglage à corriger.

### Quand le journal en mode `file` a-t-il une destination ?

Type : états · Existant vérifié (`DeferredOperationalEventSink.directTo`, `OperationalRuntime.writeLogFileIn`) · Exigence R1.

```mermaid
stateDiagram-v2
    state "Sans destination" as Sans
    state "Destination nommée" as Nommee
    state "Lancement refusé" as Refuse
    [*] --> Sans : mode file choisi
    Sans --> Sans : événement émis, non conservé
    Sans --> Nommee : writeLogFileIn, répertoire utilisable
    Sans --> Refuse : OperationalLogFileException, sortie IO_ERROR
    Nommee --> Nommee : écriture réussie, ou perdue et comptée
    Nommee --> Nommee : seconde destination refusée, IllegalStateException
    Refuse --> [*]
    Nommee --> [*] : fin du processus
```

La destination se nomme une fois, avant toute commande, et ne change plus. Un répertoire inutilisable arrête le
lancement : il n'y a pas de repli sur la sortie d'erreur. Une écriture perdue après l'ouverture avance le compteur
`operational.log.write.failed` et laisse la destination en place.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Un descripteur qu'un autre compte a ouvert avant la restriction d'un fichier trop ouvert lit ce fichier
  jusqu'à sa rotation. Le fichier suivant naît privé.
- `[EXISTANT VÉRIFIÉ]` La moitié négative de l'exigence (« otherwise the directory MUST NOT be resolved, printed or
  documented ») n'a pas de test propre : la commande `paths` imprime `logs=` dans tous les modes, et l'exigence est
  tenue parce qu'un mode, `file`, écrit là.
- `[EXISTANT VÉRIFIÉ]` En mode `file`, tout lancement crée le répertoire de logs, y compris une commande qui n'émet
  rien (conséquence négative écrite dans BE-0146).
- `[EXISTANT VÉRIFIÉ]` Comportement absent de la spec : une écriture qui échoue après l'ouverture est comptée et
  abandonnée, sans arrêt du processus (`RotatingOperationalLogFileTest#anEventThatCannotBeWrittenIsCountedAndTheNextOneIsStillTried`).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The file mode writes where the layout says | composants, séquence de lancement | archive `2026-10-16-leave-a-trace-when-a-failure-is-swallowed` | [`OperationalLogFileLaunchTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/OperationalLogFileLaunchTest.java)`#theDirectoryNamedIsTheOneThePathsCommandPrintsForTheSameArguments` ; `#aProcessAskedForAFileRunsAndLeavesItInTheLogsDirectory` |
| R1 | The file is bounded | organigramme de rotation | idem | [`RotatingOperationalLogFileTest`](../../../morpheus-application/src/test/java/com/morpheus/application/operability/RotatingOperationalLogFileTest.java)`#theEventThatWouldCrossTheBoundStartsANewFileAndOnlyTheKeptGenerationsRemain` ; `#anEventLargerThanTheBoundIsWrittenAloneRatherThanLost` |
| R1 | The file is private | idem | idem | création observée : [`LocalWritePermissionHardenerTest`](../../../morpheus-application/src/test/java/com/morpheus/application/files/LocalWritePermissionHardenerTest.java)`#createsAPrivateFileWithItsFinalPosixPermissionsInADirectoryOthersCanTraverse` (Linux, macOS) et `#createsAPrivateFileThatInheritsNoReadRightFromItsDirectory` (Windows) ; emploi par le journal : `StateFileCreationArchitectureTest` ; état final : `RotatingOperationalLogFileTest#theDirectoryAndTheFilesArePrivateToTheAccount` et `#aRotationInADirectoryOthersCanTraverseLeavesOnlyPrivateFiles` (Linux, macOS), `#theFilesThatInheritedAReadRightAreRestrictedAndTheNewOnesInheritNone` (Windows) |
| R1 | A log file found open to other accounts | organigramme de rotation | `2026-12-29-create-every-state-and-journal-file-private` | `RotatingOperationalLogFileTest#theFilesFoundReadableByOthersAreRestrictedAtTheOpeningAndKeepTheirEvents` (Linux, macOS) ; `#theFilesThatInheritedAReadRightAreRestrictedAndTheNewOnesInheritNone` (Windows) ; refus : `#somethingElseThanAFileAtTheNameOfTheLogOrOfAGenerationRefusesTheOpening` |
| R1 | A directory that cannot be written is refused by name | séquence de lancement, états | idem | `RotatingOperationalLogFileTest#aDirectoryThatCannotBeOneIsRefusedByNameWithWhatToDo` ; `OperationalLogFileLaunchTest#aProcessWhoseLogsDirectoryCannotBeOneStopsWithOneNamedLineBeforeAnythingRuns` |


## Sources

- ADR : [BE-0146](../../architecture/adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md).
- Pages : [`../OPERABILITY.md`](../OPERABILITY.md), [`../../user/INSTALLATION.md`](../../user/INSTALLATION.md) (section « Journal opérationnel »).
- Pages liées : [`operational-log-mode.md`](operational-log-mode.md), [`third-party-log-capture.md`](third-party-log-capture.md).
