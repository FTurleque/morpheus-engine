# Fichiers d'état privés (`local-state-file-privacy`)

Spec de référence : [`openspec/specs/local-state-file-privacy/spec.md`](../../../openspec/specs/local-state-file-privacy/spec.md) · Changement
`2026-12-29-create-every-state-and-journal-file-private` · Relevé du 2026-12-28 sur `a9cb06553`, changement compris.

## Objet et périmètre

Un autre compte de l'hôte ne peut lire à aucun moment la base MORPHEUS, ses copies, ni les répertoires que MORPHEUS crée
pour elles.

- **Acteurs** : opérateur qui ouvre une base, la sauvegarde ou la restaure ; lanceur du serveur distant ; autre compte de
  l'hôte, qui ne doit rien obtenir.
- **Inclus** : base neuve, copie avant migration, sauvegarde, copie de travail d'une restauration, fichier temporaire des
  identités, répertoires de données, de sauvegarde et d'identités absents.
- **Exclus** : les journaux ([`logs-directory-truth.md`](logs-directory-truth.md),
  [`remote-access-journal.md`](remote-access-journal.md)) ; les fichiers de verrou, qui sont vides ; le chiffrement ; la
  compromission du compte qui exécute MORPHEUS ou d'un administrateur
  ([SEC-0105](../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une base et ses copies sont privées dès leur création | le fichier existe vide et privé avant que SQLite y écrive ; sinon l'opération est refusée | `[EXIGENCE]` |
| R2 | Un répertoire d'état créé par MORPHEUS est privé | chaque répertoire absent naît réservé au compte ; un répertoire présent garde ses droits | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Les droits d'un fichier sont contrôlés à son ouverture : un descripteur obtenu avant une restriction
lit tout ce qui est écrit ensuite. MORPHEUS crée donc le fichier vide avec ses droits définitifs, puis y fait écrire SQLite.

- **Création** : `LocalWritePermissionHardener.createPrivateFile` crée le fichier (`rw-------`, ou une ACL qui n'accorde
  l'accès qu'au compte d'exécution), relit ses droits et refuse s'ils sont plus larges. Il supprime alors le fichier qu'il
  vient de créer, jamais un fichier déjà présent. `createPrivateFileIfAbsent` fait de même et garde un fichier présent, y
  compris celui qu'un autre processus crée au même instant ; après un refus, il ne supprime le fichier que s'il est encore
  vide.
- **Restriction d'un fichier présent** : `hardenFile` relit les droits après les avoir posés. Un système de fichiers qui
  accepte la restriction sans l'appliquer est refusé.
- **Titulaire de l'accès sous Windows** : le compte qui exécute MORPHEUS, pour un fichier créé, un fichier restreint et un
  répertoire créé. Il ne diffère du propriétaire que pour une entrée que possède un principal de confiance, comme le groupe
  Administrateurs pour un processus élevé ; ce propriétaire garde le droit Windows de reprendre le fichier. Un autre
  propriétaire est refusé avant toute restriction.
- **Compte mal résolu** : si la restriction ferme l'entrée au processus, l'ACL d'origine est remise et l'opération refusée ; une
  entrée que MORPHEUS vient de créer est supprimée. Un compte introuvable est refusé avant tout changement.
- **Base neuve** : `SqliteDatabaseSecurity` crée le fichier avant la première connexion. SQLite prend un fichier vide pour une
  base neuve.
- **`-journal`** : SQLite supprime un journal trouvé à côté d'une base sans page. `preparePrivateJournal` écrit donc d'abord les
  premières pages, sans donnée de projet, sous un journal temporaire que SQLite retire ; le fichier que `PERSIST` réemploie est
  ensuite créé vide et privé.
- **Copie avant migration et sauvegarde** : `VACUUM INTO` remplit une cible vide et garde ses droits. Une écriture ou une
  vérification qui échoue supprime la cible que l'essai a créée. Une cible déjà présente est refusée et reste intacte.
- **Restauration** : la copie de travail est créée privée puis remplie octet par octet : une copie qui remplacerait le fichier
  lui donnerait les droits de la sauvegarde.
- **Répertoires** : `hardenDirectory` crée chaque répertoire absent avec `rwx------` ou l'ACL équivalente, avant l'ouverture du
  verrou ou de la base. Un répertoire présent n'est pas modifié ; il est refusé si un autre compte peut y écrire.
- **Refus** : `PRE_MIGRATION_BACKUP_FAILED` pour la copie avant migration, `Cannot create SQLite server backup` pour la
  sauvegarde, `Cannot restore SQLite server backup` pour la copie de travail. Un motif fixe suit quand la cible ne peut pas être
  créée privée : l'emplacement ne garantit pas des droits réservés au compte, un fichier de ce nom existe, la création
  échoue, ou le compte est introuvable ou mal résolu. Aucun ne contient de chemin.
- **Répertoire où un autre compte peut écrire** : `hardenDirectory` le refuse avant la création du fichier, par un message
  `Sensitive path …` qui nomme l'emplacement et, sous Windows, le compte. L'opérateur le lit en local.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (flowchart) | Qui crée les fichiers d'état, et par où ? | Persistance, Socle applicatif, API distante, API locale | R1, R2 | [ci-dessous](#qui-crée-les-fichiers-détat-et-par-où-) |
| Séquence | séquence (sequenceDiagram) | Quand un autre compte peut-il ouvrir une copie de la base ? | Persistance, SQLite | R1 | [ci-dessous](#quand-un-autre-compte-peut-il-ouvrir-une-copie-de-la-base-) |

Non applicables : classes (un seul type nouveau, `PrivateFileRefusal`, qui choisit le motif d'un refus) ; états (un fichier est privé dès qu'il existe, il ne change pas d'état) ;
persistance (aucune table) ; activité (celle d'un journal est dans [`logs-directory-truth.md`](logs-directory-truth.md)) ;
paquets, cas d'utilisation, déploiement et contexte (aucune frontière, aucun acteur, aucun nœud ni système ajouté).

### Qui crée les fichiers d'état, et par où ?

Type : composants · Existant vérifié · Exigences R1 et R2.

```mermaid
flowchart LR
    subgraph persistance["Persistance : store.sqlite.runtime"]
        securite["SqliteDatabaseSecurity"]
        copie["SqlitePreMigrationCopy"]
        maintenance["SqliteServerMaintenance"]
        bail["SqliteDatabaseLease"]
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
    regle["StateFileCreationArchitectureTest"]
    acces --> journal
    capacite -->|"createPrivateFile"| durcisseur
    copie -->|"createPrivateFile"| durcisseur
    maintenance -->|"createPrivateFile, hardenDirectory"| durcisseur
    identites -->|"createPrivateFile, hardenDirectory"| durcisseur
    bail -->|"hardenDirectory"| durcisseur
    securite -->|"createPrivateFileIfAbsent"| durcisseur
    journal -->|"createPrivateFileIfAbsent"| durcisseur
    regle -.->|"refuse toute autre création"| persistance
    regle -.-> socle
    regle -.-> distante
    regle -.-> locale
```

La création passe par une seule classe. La règle d'architecture empêche qu'un prochain fichier d'état naisse avec les droits
de l'umask ou l'ACL du répertoire.

### Quand un autre compte peut-il ouvrir une copie de la base ?

Type : séquence · Existant vérifié · Exigence R1.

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
    alt cible déjà présente
        D-->>S: refus, fichier présent intact
        S-->>O: refus nommé
    else droits non appliqués
        D->>F: création vide, relecture des droits, suppression
        D-->>S: refus
        S-->>O: refus nommé, aucune copie laissée
    else droits appliqués
        D->>F: création vide, relecture des droits
        X--xF: ouverture refusée, dès cet instant
        S->>Q: VACUUM INTO cible
        Q->>F: contenu écrit, droits inchangés
        S->>F: integrity_check
        opt écriture ou contrôle en échec
            S->>F: suppression
            S-->>O: refus nommé
        end
        S-->>O: copie ou sauvegarde vérifiée
    end
```

L'autre compte n'a aucun instant où ouvrir la copie : elle est privée avant de contenir quoi que ce soit.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Sous Windows, le journal temporaire des premières pages a l'ACL héritée du répertoire. Il ne contient
  aucune donnée de projet et il a disparu quand le `-journal` durable est créé.
- `[EXISTANT VÉRIFIÉ]` Un descripteur pris par un autre compte sur une base ou un `-journal` trouvés ouverts, avant leur
  restriction, continue de lire tant qu'il est tenu.
- `[EXISTANT VÉRIFIÉ]` Aucun test ne lance une session Windows élevée : le compte d'exécution y est joué par un groupe dont le
  processus est membre, distinct du propriétaire du fichier.
- `[EXISTANT VÉRIFIÉ]` Entre la pose d'une ACL au nom d'un compte mal résolu et son retrait, un autre processus peut se voir
  refuser le fichier, et le compte nommé par erreur y a accès. Un arrêt brutal dans cet intervalle le laisse dans cet état ; son
  propriétaire peut en rétablir les droits.
- `[EXISTANT VÉRIFIÉ]` La remise de l'ACL d'origine peut échouer : fichier possédé par le groupe Administrateurs, processus sans
  élévation, compte mal résolu. Le fichier reste alors au nom de ce compte ; le message du durcisseur le dit
  (`its former permissions cannot be given back`), et un administrateur doit rétablir les droits.
- `[EXISTANT VÉRIFIÉ]` Entre deux processus, celui qui a vu une base sans page peut supprimer le `-journal` d'un autre qui vient d'y
  écrire. Sous Windows, SQLite le recrée avec l'ACL héritée ; l'ouverture suivante le restreint.
- `[EXISTANT VÉRIFIÉ]` Un répertoire présent garde ses droits : un autre compte peut y voir les noms des fichiers, pas leur
  contenu.
- `[EXISTANT VÉRIFIÉ]` Un processus tué entre la création et l'écriture laisse un fichier vide. `server backup verify` le refuse.
- `[EXISTANT VÉRIFIÉ]` La règle d'architecture réserve `StandardOpenOption.CREATE` aux classes qui ouvrent un verrou, vide, et la
  connexion SQLite à trois classes. Elle ne voit ni quel fichier une classe nommée ouvre, ni ceux que SQLite crée lui-même.
- `[EXISTANT VÉRIFIÉ]` Preuve en deux parties pour un emplacement qui accepte les droits sans les appliquer : le refus et la
  suppression se prouvent au niveau du durcisseur, le refus de la copie avant migration par un répertoire où un autre compte
  peut écrire. Aucun test ne monte un tel système de fichiers.

## Traçabilité

Changement de chaque ligne : `2026-12-29-create-every-state-and-journal-file-private`. Les cas POSIX s'exécutent sous Linux, les cas à ACL
sous Windows.

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | Copie avant migration dans un répertoire traversable | séquence | [`SqlitePreMigrationCopyTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqlitePreMigrationCopyTest.java)`#theCopyIsPrivateBeforeSqliteWritesIntoItAndStaysSo` |
| R1 | Sauvegarde dans un répertoire traversable | séquence | [`SqliteServerMaintenanceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteServerMaintenanceTest.java)`#theBackupIsPrivateBeforeSqliteWritesIntoItAndStaysSo` |
| R1 | Base neuve | composants | [`SqliteLocalSecurityContractTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteLocalSecurityContractTest.java)`#aNewDatabaseIsPrivateBeforeTheFirstConnection` ; `-journal` : `#theJournalIsPrivateBeforeSqliteWritesIntoItAndSqliteKeepsIt` |
| R1 | Deux processus ouvrent ensemble une base absente | composants | [`SqliteDatabaseLeaseCrossProcessTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteDatabaseLeaseCrossProcessTest.java)`#processesThatOpenANewDatabaseTogetherAllSucceedAndLeaveItPrivate` (quatre processus) ; fils d'un processus : [`SqliteConcurrentFirstOpenTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteConcurrentFirstOpenTest.java) ; course jouée : [`LocalWritePermissionHardenerTest`](../../../morpheus-application/src/test/java/com/morpheus/application/files/LocalWritePermissionHardenerTest.java)`#aFileAnotherProcessCreatesMeanwhileIsPreservedWhenItMayExistAndRefusedWhenItMayNot` ; second ouvreur sous Windows, propriétaire distinct du compte : `#aSecondOpenerThatRestrictsTheFileMeanwhileDoesNotMakeTheCreationFail` ; **preuve partielle** : aucune session élevée |
| R1 | Restauration d'une sauvegarde lisible par d'autres | composants | `SqliteServerMaintenanceTest#restoringABackupOthersCanReadDoesNotLetThemReadTheDatabase` ; `#theStagingCopyOfARestoreIsPrivateBeforeItIsFilled` |
| R1 | Répertoire Windows dont les droits hérités ouvrent la lecture | séquence | les tests des trois premières lignes, exécutés sous Windows |
| R1 | Copie avant migration impossible à créer privée | séquence | `SqlitePreMigrationCopyTest#aCopyThatCannotBeKeptPrivateIsRefusedWithoutAPathAndLeavesNoFile` ; `LocalWritePermissionHardenerTest#aCreationWhoseVerificationFailsLeavesNoFile` ; **preuve partielle** : aucun système de fichiers qui ignore les droits n'est monté |
| R1 | Échec pendant l'écriture d'une sauvegarde | séquence | `SqliteServerMaintenanceTest#aBackupWhoseWritingFailsIsRefusedAndLeavesNoFile` |
| R2 | Premier démarrage du serveur distant sans répertoire de données | composants | `SqliteServerMaintenanceTest#everyMissingDirectoryIsCreatedPrivateWhicheverOperationComesFirst` (bail du serveur, premier à écrire dans le répertoire) |
| R2 | Première sauvegarde sans répertoire de sauvegarde | composants | même test |
| R2 | Première identité distante sans répertoire | composants | [`RemoteIdentityFileStoreTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteIdentityFileStoreTest.java)`#everyMissingDirectoryOfTheFirstIdentityIsCreatedPrivate` |
| R2 | Répertoire existant inscriptible par un autre compte | — | `SqliteServerMaintenanceTest#aBackupDirectoryAnotherAccountCanWriteInIsRefusedAndLeftAsItIs` |
| R1, R2 | (titulaire de l'accès sous Windows) | — | `LocalWritePermissionHardenerTest#aFileAlreadyPrivateToTheRuntimeAccountIsNotGivenToItsOwner` ; `#theDirectoriesCreatedAreOpenToTheRuntimeAccountWhoeverOwnsThem` ; compte mal résolu : `#anExistingFileTheRestrictionWouldCloseToThisProcessKeepsItsPermissionsAndIsRefused`, `#whatIsCreatedClosedToThisProcessIsRefusedAndNotLeftBehind`, `#anAccountThatCannotBeResolvedRefusesTheRestrictionAndLeavesTheFileAsItIs` |
| R1, R2 | (un seul créateur) | composants | [`StateFileCreationArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/StateFileCreationArchitectureTest.java) |

## Sources

- ADR : [DATA-0184](../../architecture/adr/DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md),
  [SEC-0105](../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md).
- Politique : `SECURITY.md`, section « Files that hold the state ».
- Pages liées : [`sqlite-schema-history.md`](sqlite-schema-history.md), [`../OPERABILITY.md`](../OPERABILITY.md),
  [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md).
