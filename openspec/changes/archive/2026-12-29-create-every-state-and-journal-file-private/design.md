# Conception : créer privés tous les fichiers d'état et de journal

**Profil :** complet — l'ordre création, droits, écriture change dans la persistance et les journaux, et une règle d'architecture est
ajoutée.

## Contexte

- [EXISTANT VÉRIFIÉ] `LocalWritePermissionHardener#createPrivateFile` donne au fichier ses droits définitifs dans l'appel qui le crée,
  les relit et refuse un fichier plus ouvert ou déjà présent. Son seul appelant est `LocalApiCapabilityFile`.
- [EXISTANT VÉRIFIÉ] `hardenDirectory` crée un répertoire absent en `rwx------`, et laisse un répertoire présent tel quel après avoir
  refusé l'écriture par autrui. `Files.createDirectories` appelé juste avant lui rend donc ce durcissement sans effet :
  `SqliteServerMaintenance#acquireServerLease`, `#createBackup`, `#restoreOffline`, `SqliteDatabaseLease#openLockChannel`,
  `RemoteIdentityFileStore#withMutationLock`, `#writeAtomically`.
- [EXISTANT VÉRIFIÉ] Mesures du 2026-12-27, umask 022, sqlite-jdbc à la version du POM racine :

| Opération | Linux | Windows |
|---|---|---|
| `VACUUM INTO` vers une cible absente | `rw-r--r--` | droits hérités du répertoire |
| `VACUUM INTO` vers une cible vide et privée | acceptée, reste `rw-------` | acceptée |
| `VACUUM INTO` vers une cible non vide | refusée, `output file already exists` | refusée, même message |
| première connexion sur une base vide et privée | base et `-journal` en `rw-------` | base acceptée |
| `Files.copy` avec `REPLACE_EXISTING` sur un fichier de `createTempFile` | reprend les droits de la source | — |

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `local-state-file-privacy` | Une base et ses copies sont privées dès leur création | §Traitements, D1, D2 |
| `local-state-file-privacy` | Un répertoire d'état créé par MORPHEUS est privé | §Traitements, D3 |
| `remote-access-journal` | The journal SHALL be bounded, private and separate from the identity file | §Traitements, D4 |
| `logs-directory-truth` | An announced logs directory SHALL have a writer | §Traitements, D4 |

## Composants et frontières

- **Ingestion et publication**, paquet `com.morpheus.application.files` : `LocalWritePermissionHardener` reste le seul propriétaire des
  droits. Il gagne `createPrivateFileIfAbsent(Path)` : création privée, ou `PREEXISTING_PRESERVED` si le fichier existe déjà.
- **Persistance**, paquet `com.morpheus.store.sqlite.runtime` : `SqliteDatabaseSecurity`, `SqlitePreMigrationCopy`,
  `SqliteServerMaintenance`, `SqliteDatabaseLease`.
- **Socle applicatif**, paquet `com.morpheus.application.operability` : `RotatingOperationalLogFile`, employé par `RemoteAccessJournal`
  et par le mode `file`.
- **API distante**, paquet `com.morpheus.api.remote` : `RemoteIdentityFileStore`.
- Frontières : `ApplicationTechnologyBoundaryArchitectureTest` nomme déjà les deux classes de l'application qui accèdent aux fichiers ;
  aucune classe n'est ajoutée à sa liste.

## Modèle de domaine et invariants

Sans objet : aucun type du domaine ne change. Invariant tenu par le durcisseur : un fichier créé par lui n'est jamais observable avec
un accès pour un autre compte que celui qui exécute MORPHEUS.

## Traitements et interactions

- **Base neuve** : `SqliteDatabaseSecurity#openPhysical` appelle `createPrivateFileIfAbsent` après la prise du bail et avant
  `DriverManager.getConnection`. SQLite tient un fichier vide pour une base neuve. Le `hardenFile` qui suit reste, pour les bases
  existantes.
- **Copie avant migration** et **sauvegarde** : `createPrivateFile(cible)`, puis `VACUUM INTO` sur la cible vide. Une cible déjà
  présente, même vide, est refusée par la création, ce qui garde la règle « une copie ne remplace aucun fichier ». Un échec après la
  création supprime la cible ; un échec de la création ne supprime rien.
- **Restauration** : la copie de travail est créée par `createPrivateFile` sous un nom unique, puis remplie par un flux ouvert sur ce
  fichier, sans `REPLACE_EXISTING`, qui le recréerait.
- **Fichier d'identités** : même création pour le fichier temporaire de `writeAtomically`. Sous POSIX, `createTempFile` le crée déjà privé ;
  sous Windows, il hérite de l'ACL du répertoire.
- **Journaux** : `createPrivateFileIfAbsent` à l'ouverture et après chaque rotation ; à l'ouverture seulement, `hardenFile` sur le
  fichier courant et sur chaque génération présente.
- **Répertoires** : les appels à `Files.createDirectories` qui précèdent `hardenDirectory` sont retirés, et `hardenDirectory` passe avant
  l'ouverture du fichier de verrou.

## États et transitions

Sans objet : la table de l'activité montre la seule décision ; aucun état n'est persisté.

## Contrats d'interface

Aucune ligne de `contracts/public-surfaces.tsv` ni d'OpenAPI ne change. Refus conservés : `PRE_MIGRATION_BACKUP_FAILED`,
`Cannot create SQLite server backup`, `ACCESS_JOURNAL_UNAVAILABLE`, `OPERATIONAL_LOG_FILE_UNUSABLE`.

## Persistance et intégrité

Aucun schéma ne change. La copie et la sauvegarde gardent leur `integrity_check` et leur contrôle de version.

## Transactions, concurrence et idempotence

Deux premières ouvertures concurrentes : un seul processus crée le fichier, l'autre reçoit « déjà présent » et continue ; les deux
fichiers possibles sont le même, privé dès sa naissance. Deux processus qui font tourner le même journal suivent la même règle, là où
`createFile` perdait l'événement du second.

## Sécurité et isolation

Modèle de menace d'ADR-0105 : les autres comptes de l'hôte, ni l'administrateur ni le compte lui-même. Limites à écrire dans
`SECURITY.md` :

- un descripteur ouvert sur un journal avant que MORPHEUS le restreigne continue de lire ce fichier jusqu'à la rotation suivante ;
- sous Windows, SQLite écrit les premières pages d'une base neuve sous un journal temporaire qui a les droits hérités du répertoire ;
  il ne porte aucune donnée d'un projet et il a disparu avant que MORPHEUS crée, privé, le `-journal` durable ;
- sous Windows, un principal de confiance qui possède un fichier garde le droit d'en changer les droits ;
- un répertoire déjà présent garde ses droits : un autre compte peut voir les noms des fichiers sans les ouvrir.

Aucun chemin n'entre dans un refus rendu à un client distant.

## Gestion des erreurs et reprise

| Échec | Rendu | État laissé |
|---|---|---|
| création privée impossible, copie avant migration | `PRE_MIGRATION_BACKUP_FAILED` | schéma inchangé, aucune copie |
| création ou écriture impossible, sauvegarde | `Cannot create SQLite server backup`, cause conservée | cible supprimée si cette opération l'a créée |
| création impossible, base neuve | `Cannot create a private local file` | aucune base |
| journal impossible à restreindre | refus existant du journal | processus non démarré |

## Observabilité

Sans objet : aucun compteur ajouté. `operational.log.write.failed` et `remote.access.journal.lost` gardent leur sens.

## Performance et stratégie de mesure

Une création de fichier et une relecture de droits par base, copie ou rotation. Aucun budget M19 ne les mesure ; aucun seuil n'est posé.

## Compatibilité, migration et retour arrière

Aucune donnée ne change. Une base ou une sauvegarde existante garde ses droits, déjà restreints par les versions publiées ; un journal
trop ouvert est restreint au premier démarrage. Rupture limitée : un emplacement qui accepte les droits sans les appliquer, déjà
refusé quand il s'affiche inscriptible par tous, l'est maintenant aussi quand il s'affiche seulement lisible. Retour arrière : revenir au
code précédent, sans perte.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui crée un fichier d'état, et par qui passe-t-il ? | Persistance ; Socle applicatif ; API distante ; Ingestion et publication ; Gates | les quatre exigences | `docs/developer/specifications/local-state-file-privacy.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Quand un autre compte peut-il ouvrir une copie de la base ? | CLI ; Persistance ; `files` | `local-state-file-privacy` › Une base et ses copies sont privées dès leur création | `docs/developer/specifications/local-state-file-privacy.md` |
| Activité ou décision | flowchart (activité) | Que devient un fichier de journal à son ouverture ? | Socle applicatif | `remote-access-journal` › The journal SHALL be bounded, private and separate from the identity file ; `logs-directory-truth` › An announced logs directory SHALL have a writer | `docs/developer/specifications/logs-directory-truth.md`, citée par `remote-access-journal.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : une méthode ajoutée à une classe existante, ni port ni record | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie persisté | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : `store.sqlite`, `api` et `operability` dépendent déjà de `application.files` | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande ajoutée | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ni emplacement ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui crée un fichier d'état, et par qui passe-t-il ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les quatre exigences couvertes

```mermaid
flowchart LR
    subgraph persistance["Persistance : store.sqlite.runtime"]
        securite["SqliteDatabaseSecurity"]
        copie["SqlitePreMigrationCopy"]
        maintenance["SqliteServerMaintenance"]
    end
    subgraph socle["Socle applicatif : operability"]
        journal["RotatingOperationalLogFile"]
    end
    subgraph distante["API distante"]
        acces["RemoteAccessJournal"]
        identites["RemoteIdentityFileStore"]
    end
    subgraph locale["API locale"]
        capacite["LocalApiCapabilityFile"]
    end
    durcisseur["LocalWritePermissionHardener"]
    regle["Règle ArchUnit (cible)"]
    acces --> journal
    capacite -->|"createPrivateFile"| durcisseur
    copie -.->|"createPrivateFile"| durcisseur
    maintenance -.->|"createPrivateFile"| durcisseur
    identites -.->|"createPrivateFile"| durcisseur
    securite -.->|"createPrivateFileIfAbsent"| durcisseur
    journal -.->|"createPrivateFileIfAbsent"| durcisseur
    regle -.->|"refuse createFile, createTempFile, createDirectories"| persistance
    regle -.-> socle
    regle -.-> distante
```

La création passe par une seule classe. La règle empêche qu'un prochain fichier d'état naisse avec les droits de l'umask.

### Quand un autre compte peut-il ouvrir une copie de la base ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `local-state-file-privacy` › Une base et ses copies sont privées dès leur création

```mermaid
sequenceDiagram
    autonumber
    actor O as Opérateur (CLI)
    participant S as SqlitePreMigrationCopy ou SqliteServerMaintenance
    participant D as LocalWritePermissionHardener
    participant F as Fichier cible
    participant Q as SQLite
    actor X as Autre compte
    O->>S: ouverture d'une base ancienne, ou server backup create
    S->>D: createPrivateFile(cible)
    D->>F: création vide, accès au seul compte d'exécution
    D->>F: relecture des droits
    alt droits appliqués
        X--xF: ouverture refusée, dès cet instant
        S->>Q: VACUUM INTO cible
        Q->>F: contenu écrit, droits inchangés
        S->>F: integrity_check
        S-->>O: copie ou sauvegarde vérifiée
    else droits non appliqués, ou cible déjà présente
        D-->>S: refus
        S-->>O: refus nommé, aucune copie laissée par cette opération
    else VACUUM INTO échoue
        S->>F: suppression
        S-->>O: refus nommé
    end
```

Aujourd'hui les étapes 2 à 4 n'existent pas : SQLite crée la cible, et la restriction vient après la dernière page écrite.

### Que devient un fichier de journal à son ouverture ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `remote-access-journal` › The journal SHALL be bounded, private and separate from the identity file

```mermaid
flowchart TD
    debut(["Ouverture du journal"]) --> repertoire["hardenDirectory(répertoire)"]
    repertoire --> existe{"Fichier présent ?"}
    existe -->|"non"| creer["createPrivateFileIfAbsent"]
    existe -->|"oui"| durcir["hardenFile : courant et générations"]
    durcir --> tenu{"Restreint ?"}
    creer --> tenu
    tenu -->|"non"| refus(["Refus nommé, processus non démarré"])
    tenu -->|"oui"| ecrire["Ajout d'un événement"]
    ecrire --> borne{"Borne franchie ?"}
    borne -->|"non"| ecrire
    borne -->|"oui"| tourner["Rotation, puis createPrivateFileIfAbsent"]
    tourner --> ecrire
```

La restriction des fichiers présents n'a lieu qu'à l'ouverture : la refaire à chaque événement coûterait une écriture de droits par ligne.

## Décisions

### D1 : créer vide et privé, puis faire écrire SQLite dessus
- **Nature** : [PROPOSITION]
- **Exigences servies** : `local-state-file-privacy` › Une base et ses copies sont privées dès leur création
- **Choix** : `createPrivateFile`, puis `VACUUM INTO` ou la première connexion.
- **Alternatives écartées** : changer l'umask du processus (Java 21 n'en donne pas l'accès, et Windows n'en a pas) ; écrire dans un
  répertoire temporaire privé puis déplacer (un déplacement entre volumes recopie, et l'espace double) ; l'API de sauvegarde en ligne de
  sqlite-jdbc (même création du fichier cible par SQLite, et ADR-0184 comme les règles du dépôt nomment `VACUUM INTO`).
- **Compromis** : un fichier vide peut rester si le processus meurt entre la création et l'écriture ; `verify` refuse une sauvegarde vide.
- **ADR** : ADR-0184, inchangé.

### D2 : refuser quand les droits ne tiennent pas
- **Nature** : [PROPOSITION]
- **Exigences servies** : `local-state-file-privacy` › Une base et ses copies sont privées dès leur création
- **Choix** : le comportement déjà retenu pour la capacité locale.
- **Alternatives écartées** : avertir et continuer (`SECURITY.md` resterait faux sans que l'opérateur le lise).
- **Compromis** : un emplacement qui ignore les droits n'accueille plus de base neuve.
- **ADR** : non concerné.

### D3 : laisser le durcisseur créer les répertoires
- **Nature** : [PROPOSITION]
- **Exigences servies** : `local-state-file-privacy` › Un répertoire d'état créé par MORPHEUS est privé
- **Choix** : retirer les six `createDirectories` qui le précèdent.
- **Alternatives écartées** : durcir aussi un répertoire présent (il peut être partagé à dessein ; décision en vigueur).
- **Compromis** : aucun.
- **ADR** : non concerné.

### D4 : restreindre un journal existant à l'ouverture
- **Nature** : [PROPOSITION], choix par défaut de l'audit
- **Exigences servies** : `remote-access-journal` et `logs-directory-truth`, exigences citées plus haut
- **Choix** : restreindre, et refuser si c'est impossible.
- **Alternatives écartées** : refuser d'office (un journal restauré en `rw-r--r--` empêcherait le serveur de démarrer sans gain) ; le traiter
  comme le fichier d'identités, vérifié et jamais réparé (ce fichier accorde des rôles, le journal n'accorde rien).
- **Compromis** : une ligne écrite auparavant par un autre compte reste dans le journal.
- **ADR** : ADR-0188, inchangé.

### D5 : une règle ArchUnit sur les appels de création
- **Nature** : [PROPOSITION]
- **Exigences servies** : les deux exigences de `local-state-file-privacy`
- **Choix** : aucune classe de `com.morpheus.store.sqlite..`, `com.morpheus.application.operability..`, `com.morpheus.api.remote..` ni
  `com.morpheus.api.local..` n'appelle, ni ne passe en référence, une création de `java.nio.file.Files` (copies et flux d'écriture
  compris), de `java.io` ou d'`AsynchronousFileChannel`. `StandardOpenOption.CREATE` et la connexion à une base SQLite sont réservés à
  deux listes exactes de classes nommées, chacune avec sa raison. `Files.writeString` est permis à la seule API locale. Intention : un
  fichier d'état a un seul créateur.
- **Alternatives écartées** : une assertion textuelle par fichier (elle ne voit pas la classe suivante) ; interdire `FileChannel.open`
  (les verrous l'emploient, et le remplissage d'un fichier créé privé aussi).
- **Compromis** : dans une classe nommée, la règle ne dit pas quel fichier est ouvert ; elle ne voit pas un fichier que SQLite crée
  lui-même. Les tests du store observent ces cas.
- **ADR** : non concerné.

### D6 : donner l'accès au compte d'exécution sous Windows
- **Nature** : décision du pilote de la campagne, 2026-12-28
- **Exigences servies** : les quatre exigences
- **Choix** : `hardenFile` et `hardenDirectory` donnent l'accès au compte qui exécute MORPHEUS, comme `createPrivateFile`. Le contrôle
  du propriétaire reste. Une restriction qui ferme le fichier ou le répertoire au processus est défaite et refusée.
- **Alternatives écartées** : le propriétaire (pour un processus élevé, c'est le groupe Administrateurs : la base se ferme au même
  compte sans élévation, et le créateur ne reconnaît plus l'ACL qu'un second processus vient de poser).
- **Compromis** : un propriétaire de confiance autre que le compte garde le droit Windows de changer l'ACL.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La base restaurée prend les droits de la sauvegarde pendant toute la copie ; absent d'AUD-SEC-27 | `SqliteServerMaintenance#restoreOffline` | `SECURITY.md`, « Local API » | D1 |
| Le répertoire de données naît ouvert à la lecture au premier démarrage du serveur distant ; AUD-SEC-27 ne citait que l'ouverture directe, correcte | `SqliteServerMaintenance#acquireServerLease` | `SqliteDatabaseSecurity#openPhysical` | D3 |
| Le fichier temporaire des identités hérite de l'ACL sous Windows pendant son écriture | `RemoteIdentityFileStore#writeAtomically` | Javadoc de la même méthode : « never briefly readable » | D1 |
| « `VACUUM INTO` refuses an existing target » : une cible vide est acceptée | Javadoc de `SqlitePreMigrationCopy` | mesure du 2026-12-27 | Javadoc corrigée ; le refus vient de la création |
| La copie vérifiée d'un JAR de plugin est recréée avec les droits de l'umask avant d'être durcie | `ExternalJarIntegrity#stageVerifiedCopy` | Javadoc : « owner-hardened private staging file » | hors périmètre : un JAR n'est pas un état du produit et sa lecture ne révèle rien ; le risque d'écriture par un compte du même groupe est à examiner à part |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une base et ses copies sont privées dès leur création | Copie avant migration dans un répertoire traversable | `SqlitePreMigrationCopyTest`, connexion enveloppée qui lit les droits de la cible avant et après `VACUUM INTO`, Linux | à écrire |
| idem | Sauvegarde dans un répertoire traversable ; Échec pendant l'écriture d'une sauvegarde | `SqliteServerMaintenanceTest`, même observation | à écrire |
| idem | Base neuve ; Deux processus ouvrent ensemble une base absente | `SqliteLocalSecurityContractTest` ; `SqliteConcurrentFirstOpenTest` | à écrire ; existant à garder vert |
| idem | Restauration d'une sauvegarde lisible par d'autres | `SqliteServerMaintenanceTest`, opération de remplacement injectée qui lit les droits | à écrire |
| idem | Répertoire Windows dont les droits hérités ouvrent la lecture | `SqlitePreMigrationCopyTest`, Windows | à écrire |
| idem | Copie avant migration impossible à créer privée | `LocalWritePermissionHardenerTest` pour le refus des droits ignorés ; `SqlitePreMigrationCopyTest#aCopyThatCannotBeWrittenIsRefusedByNameWithoutAPathAndReplacesNothing` pour le refus nommé | existant, à compléter |
| Un répertoire d'état créé par MORPHEUS est privé | ses quatre scénarios | `SqliteServerMaintenanceTest`, `RemoteIdentityFileStoreTest` | à écrire |
| The journal SHALL be bounded, private and separate from the identity file | rotation, restauration, refus | `RotatingOperationalLogFileTest`, `RemoteAccessJournalTest` | à écrire |
| An announced logs directory SHALL have a writer | The file is private ; A log file found open to other accounts | `RotatingOperationalLogFileTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/local-state-file-privacy.md` : page à créer et à indexer.
- `docs/developer/specifications/remote-access-journal.md`, `docs/developer/specifications/logs-directory-truth.md`.
- `SECURITY.md` : paragraphe de la copie avant migration, « Local API », limites de la rubrique Sécurité.
- `.claude/rules/security.md` et `.claude/rules/architecture-store.md` : la création passe par le durcisseur.

## Questions ouvertes

Aucune.
