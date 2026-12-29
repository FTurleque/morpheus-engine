# Historique des migrations du schéma SQLite (`sqlite-schema-history`)

Spec de référence : [`openspec/specs/sqlite-schema-history/spec.md`](../../../openspec/specs/sqlite-schema-history/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

La spec dit comment le store de connaissances SQLite identifie les migrations appliquées à une base, quels historiques
il accepte à l'ouverture et à la restauration, ce qu'il refuse, et la copie qu'il garde avant d'avancer le schéma.

- **Acteurs** : `SqliteSchemaManager` (migrations, acceptation du registre), `SqliteStoreConnection` (ouverture),
  `SqlitePreMigrationCopy` (copie), `SqliteServerMaintenance` (sauvegarde et restauration hors ligne).
- **Inclus** : le checksum indépendant de la plateforme, l'immuabilité du registre enregistré, l'épinglage des
  checksums, la vérification du registre à la restauration, un registre à une ligne par version, la dérivation de la
  version attendue dans les tests de store, la copie avant migration, le coût de la vérification d'une opération
  (une lecture du registre, aucune relecture des migrations) et son refus à chaque opération.
- **Exclus** : la preuve de mise à niveau depuis chaque niveau publié ([`released-schema-upgrade.md`](released-schema-upgrade.md)),
  le guide de mise à niveau utilisateur (`docs/user/UPGRADE_1_2_6.md`).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Migration identity is independent of the build platform | checksum calculé sur le texte aux fins de ligne normalisées ; une base d'un build Windows s'ouvre sous Linux et inversement | `[EXIGENCE]` |
| R2 | Recorded histories are never rewritten silently | un checksum CRLF ou LF enregistré est accepté, jamais réécrit | `[EXIGENCE]` |
| R3 | Released migrations are pinned | les checksums canoniques sont épinglés par le build | `[EXIGENCE]` |
| R4 | Offline restore verifies the ledger before replacing the database | le registre d'une sauvegarde est vérifié avant de déplacer la base vive, qui reste en place sinon | `[EXIGENCE]` |
| R5 | The ledger of a migrated database holds one entry per supported version | une ligne par version de 1 à la constante, checksum SHA-256 de 64 chiffres hexadécimaux, réouverture sans effet | `[EXIGENCE]` |
| R6 | Store tests derive the expected schema version from the declaring constant | un test de `morpheus-store-sqlite` lit la constante, jamais un littéral | `[EXIGENCE]` |
| R7 | The store SHALL keep a verified copy of an existing database before advancing its schema | copie contrôlée, nommée d'après la version d'origine, avant toute migration | `[EXIGENCE]` |
| R8 | The store SHALL refuse to advance the schema when the copy cannot be kept | `PRE_MIGRATION_BACKUP_FAILED`, deux versions nommées, aucun chemin, registre inchangé | `[EXIGENCE]` |
| R9 | A pre-migration copy MUST NOT replace a file nor be mistaken for another database's copy | un nom neuf par tentative, aucun fichier remplacé, copie écartée si elle ne porte pas la version d'origine | `[EXIGENCE]` |
| R10 | La vérification de schéma d'une opération lit le registre en une requête sans relire les migrations | une lecture du registre ; le texte canonique et les deux empreintes admises de chaque migration sont lus une fois par processus | `[EXIGENCE]` |
| R11 | La vérification de schéma refuse à chaque opération un registre que le programme ne reconnaît pas | le registre est relu et comparé à chaque opération : version future, nom inconnu ou empreinte inconnue sont refusés même après une opération qui avait accepté la base | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` **Acceptation d'un registre (R1, R2, R3).** `SqliteSchemaManager.accepts(version, name, checksum)`
connaît la migration de cette version, exige le **même nom** que le registre, et accepte le SHA-256 du texte
canonique (fins de ligne ramenées à `\n`) ou celui du même texte en `\r\n`, exactement ces deux empreintes. Tout autre
écart est refusé par `SQLite migration history mismatch for version <n>`. La valeur enregistrée n'est jamais
réécrite (DATA-0184).

`[EXISTANT VÉRIFIÉ]` **Refus d'une base plus récente.** `SqliteSchemaManager.migrate` lève
`SQLite schema version <n> is newer than supported <SUPPORTED_SCHEMA_VERSION>` avant d'appliquer une migration connue,
d'après la version la plus haute du registre qu'il vient de lire.

`[EXISTANT VÉRIFIÉ]` **Une lecture du registre, un catalogue par processus (R10, R11).** `migrate` crée le registre s'il
manque, le lit en une requête (`SqliteSchemaManager.LEDGER_READ`, la même que celle de la restauration), puis compare
chaque version du catalogue à ce qu'il a lu : une ligne présente est acceptée ou refusée par
`SQLite migration history mismatch for version <n>`, une ligne absente est appliquée et inscrite. Le catalogue
(`SqliteSchemaManager.Catalog`, type imbriqué non public) tient, pour chaque migration, son texte canonique et ses
deux empreintes admises ; il est calculé au premier besoin du processus et ne change plus. Aucun verdict n'est mémorisé :
seul le registre d'une base peut changer entre deux opérations (restauration hors ligne, autre programme), donc la
comparaison se refait à chaque opération. Un échec de lecture d'une ressource n'est pas mémorisé non plus : l'appel
suivant la relit. `accepts`, que la restauration appelle, lit le même catalogue.

`[EXISTANT VÉRIFIÉ]` **Restauration (R4).** `SqliteServerMaintenance.restoreOffline` exige la confirmation, vérifie la
sauvegarde, puis `rejectUnacceptedLedger` applique `accepts` à chaque ligne du registre de la sauvegarde ; un refus lève
`IllegalArgumentException("backup migration history is not accepted by this runtime for version <n>")` avant la mise de
côté de la base vive.

`[EXISTANT VÉRIFIÉ]` **Copie avant migration (R7 à R9).** À l'ouverture d'une connexion qui n'est pas déjà sous une
portée dont le schéma est prêt, et si la base n'est pas à la version supportée, `SqliteStoreConnection` prend le tour
exclusif de `SqliteInitializationGate` et appelle `SqlitePreMigrationCopy.keepIfTheSchemaWillAdvance`
avant `SqliteSchemaManager.migrate`. Si la version la plus haute enregistrée est comprise entre 1 et la constante
exclue, le fichier `<base>.pre-migration-v<NNN>-<horodatage>-<suffixe>.db` (NNN sur trois chiffres) est créé vide et
privé ([`local-state-file-privacy.md`](local-state-file-privacy.md)), puis `VACUUM INTO` le remplit. Son
`integrity_check` doit répondre `ok` et sa version la plus haute doit être celle d'origine, sinon il est supprimé. Tout échec lève `KnowledgeStoreException` dont le message commence par
`PRE_MIGRATION_BACKUP_FAILED: cannot keep a copy of the database at schema version <n> before migrating it to <m>`,
sans chemin. La création refuse un nom déjà pris : une copie ne remplace aucun fichier.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Qui vérifie, copie, migre et restaure une base ? | Persistance | R1, R4, R7, R10 | ci-dessous |
| Activité | flowchart | Que fait l'ouverture d'une base avant d'avancer son schéma ? | Persistance | R1, R2, R7, R8, R9 | ci-dessous |
| Séquence | sequenceDiagram | Que lit la vérification de schéma d'une opération, et que ne relit-elle plus ? | Persistance | R10, R11 | ci-dessous |
| Séquence | sequenceDiagram | Dans quel ordre une restauration hors ligne vérifie-t-elle le registre ? | Persistance | R4 | ci-dessous |
| Classes | classDiagram | Quels types portent l'identité d'une migration ? | Persistance | R1, R2, R3, R10 | ci-dessous |
| Persistance | erDiagram | Que garde le registre d'une base ? | Persistance | R2, R5 | ci-dessous |

Non applicables : états (une base n'a pas de cycle de vie déclaré : sa version enregistrée est un entier que l'activité compare) ;
paquets (voir [`sqlite-store-packages`](sqlite-store-packages.md)) ; cas d'utilisation (le parcours de l'opérateur est
décrit par [`schema-upgrade-guidance`](schema-upgrade-guidance.md)) ; contexte et déploiement (aucun système externe : la
base, sa copie et sa sauvegarde sont des fichiers locaux).

### Qui vérifie, copie, migre et restaure une base ?

Type : diagramme de composants (flowchart) · Existant vérifié dans `com.morpheus.store.sqlite.runtime` · Exigences R1, R4,
R7, R10.

```mermaid
flowchart LR
    stores["stores Sqlite…Store"]
    subgraph runtime["Persistance : paquet runtime"]
        opening["SqliteStoreConnection"]
        gate["SqliteInitializationGate"]
        copy["SqlitePreMigrationCopy"]
        manager["SqliteSchemaManager"]
        catalog["SqliteSchemaManager.Catalog"]
        maintenance["SqliteServerMaintenance"]
    end
    resources["ressources db/migration"]
    db[("base vive")]
    kept[("copie pre-migration")]
    backup[("sauvegarde")]
    stores --> opening
    opening -->|"tour de vérification ou de préparation"| gate
    opening --> copy
    opening --> manager
    copy -->|"VACUUM INTO"| kept
    manager -->|"une fois par processus"| catalog
    catalog --> resources
    manager -->|"registre et migrations"| db
    maintenance -->|"accepts, LEDGER_READ"| manager
    maintenance -->|"vérifie"| backup
    maintenance -->|"remplace"| db
```

L'ouverture et la restauration partagent la même règle d'acceptation, `SqliteSchemaManager.accepts`, et la même lecture du
registre. Le portillon ne sépare que les fils d'un même processus.

### Que fait l'ouverture d'une base avant d'avancer son schéma ?

Type : diagramme d'activité (flowchart) · Existant vérifié dans `SqliteStoreConnection.bringSchemaUpToDate`,
`SqliteInitializationGate`, `SqlitePreMigrationCopy` et `SqliteSchemaManager.migrate` · Exigences R1, R2, R7, R8, R9.

```mermaid
flowchart TD
    O["Ouverture d'une connexion de store"] --> P{"Portée active dont le schéma est prêt ?"}
    P -->|"oui"| Z["rien à vérifier"]
    P -->|"non"| V{"Tour partagé : version enregistrée égale à la version supportée ?"}
    V -->|"oui"| M["migrate"]
    V -->|"non"| G["Tour exclusif : préparer seul, version relue"]
    G --> K{"Version enregistrée entre 1 et la version supportée exclue ?"}
    K -->|"non : base neuve, déjà migrée ou plus récente"| M
    K -->|"oui"| C["Fichier créé vide et privé, VACUUM INTO, puis integrity_check et version de la copie"]
    C -->|"version différente de l'origine : copie supprimée"| M
    C -->|"échec d'écriture ou de contrôle"| R["Refus PRE_MIGRATION_BACKUP_FAILED, aucune migration"]
    C -->|"copie valide"| M
    M --> F{"Version enregistrée plus récente ?"}
    F -->|"oui"| N["Refus : is newer than supported"]
    F -->|"non"| A{"Chaque ligne acceptée par accepts ?"}
    A -->|"non"| H["Refus : migration history mismatch"]
    A -->|"oui"| E["Migrations manquantes appliquées en une transaction"]
```

Des connexions qui ouvrent ensemble une base à jour la vérifient côte à côte ; si elle est neuve ou en retard, une seule la
prépare et les autres attendent, puis relisent la version. Une attente trop longue ou interrompue est refusée comme une base
occupée. La copie est prise avant le contrôle d'historique : une base à l'historique divergent est copiée puis refusée comme
divergente, non comme échec de copie.

### Que lit la vérification de schéma d'une opération, et que ne relit-elle plus ?

Type : diagramme de séquence · Existant vérifié dans `SqliteSchemaManager.migrate` et `SqliteSchemaManager.Catalog`. Exigences R10 et R11.

```mermaid
sequenceDiagram
    participant Op as "Opération (portée)"
    participant SM as "SqliteSchemaManager"
    participant Cat as "Catalogue (une fois par processus)"
    participant DB as "SQLite"
    Op->>SM: "migrate(connexion)"
    SM->>DB: "CREATE TABLE IF NOT EXISTS schema_migrations"
    SM->>Cat: "migrations connues (texte canonique, empreintes LF et CRLF)"
    Note over Cat: "calculé au premier appel, immuable ensuite"
    SM->>DB: "SELECT version, name, checksum FROM schema_migrations ORDER BY version"
    alt "version supérieure à SUPPORTED_SCHEMA_VERSION"
        SM-->>Op: "refus : is newer than supported"
    else "nom ou empreinte inconnus pour une version"
        SM-->>Op: "refus : migration history mismatch for version N"
    else "versions manquantes"
        SM->>DB: "script canonique, INSERT au registre"
    end
    SM-->>Op: "schéma prêt (marqué sur la portée)"
```

Le catalogue évite de relire et de rehacher les ressources ; la comparaison au registre, elle, se refait à chaque
opération, parce que seul le registre peut changer entre deux d'entre elles.

### Dans quel ordre une restauration hors ligne vérifie-t-elle le registre ?

Type : diagramme de séquence · Existant vérifié dans `SqliteServerMaintenance.restoreOffline` · Exigence R4.

```mermaid
sequenceDiagram
    participant O as Opérateur
    participant M as SqliteServerMaintenance
    participant L as Base vive
    O->>M: restoreOffline(sauvegarde, base, confirmé)
    alt non confirmé
        M-->>O: refus, explicit confirmation
    else sauvegarde corrompue, plus récente ou registre non accepté
        M->>M: verify(sauvegarde), accepts sur chaque ligne du registre
        M-->>O: IllegalArgumentException, base vive intacte
    else sauvegarde acceptée
        M->>L: bail serveur et bail exclusif de la base
        M->>L: refuser un lien ou un fichier annexe inattendu
        M->>M: copie de travail, verify et même empreinte SHA-256
        M->>L: mise de côté, puis remplacement atomique
        opt remplacement en échec
            M->>L: remettre la base mise de côté
        end
        M->>L: durcir les droits, verify(base) sous le bail
        M-->>O: BackupVerification de la base restaurée
    end
```

La sauvegarde et son registre sont vérifiés **avant** tout bail et avant de toucher à la base vive ; la copie de travail et
la base remplacée le sont à nouveau.

### Quels types portent l'identité d'une migration ?

Type : diagramme de classes · Existant vérifié dans `SqliteSchemaManager` ; membres utiles seulement · Exigences R1, R2, R3,
R10.

```mermaid
classDiagram
    class SqliteSchemaManager {
        ~int SUPPORTED_SCHEMA_VERSION$
        ~String LEDGER_READ$
        ~migrate(Connection) void
        ~currentVersion(Connection) int
        ~accepts(int, String, String)$ boolean
    }
    class Catalog {
        ~ofProcess()$ Catalog
        ~migrations() List~Known~
        ~find(int) Known
    }
    class ScriptLoader {
        <<interface>>
        ~load(String) String
    }
    class Known {
        <<record>>
        int version
        String name
        String script
        String canonicalChecksum
        String crlfChecksum
        ~accepts(String, String) boolean
    }
    class AppliedMigration {
        <<record>>
        String name
        String checksum
    }
    SqliteSchemaManager --> Catalog : catalogue du processus
    Catalog ..> ScriptLoader : lit chaque ressource
    Catalog "1" *-- "*" Known
    SqliteSchemaManager ..> AppliedMigration : ligne lue au registre
    Known ..> AppliedMigration : comparée à
```

`Known` porte la règle d'acceptation : même nom et l'une des deux empreintes, celle du texte canonique ou celle du même
texte en CRLF. Aucun de ces types n'est public.

### Que garde le registre d'une base ?

Type : diagramme entité-association · Existant vérifié dans `SqliteSchemaManager.createMigrationLedger` · Exigences R2, R5.

```mermaid
erDiagram
    schema_migrations {
        integer version PK "une ligne par version supportée"
        text name "nom de la migration"
        text checksum "SHA-256, 64 chiffres hexadécimaux"
        text applied_at "instant d'application"
    }
```

Le registre n'est rattaché à aucune autre table. Une ligne acceptée n'est jamais réécrite, même quand son empreinte est
celle du texte en CRLF.

## Écarts et questions ouvertes

- **R6, scénario « A frozen historical baseline is excluded by name »** : la spec nomme `R2UpgradeCompatibilityTest`.
  Cette classe n'existe plus dans le dépôt, et `FROZEN_BASELINES` de
  [`SqliteStoreTestsDeriveTheSchemaVersionTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SqliteStoreTestsDeriveTheSchemaVersionTest.java)
  vaut `Map.of()`. Le mécanisme d'exclusion nommée (raison obligatoire, entrée périmée refusée) est en place mais
  aucune entrée réelle ne l'exerce : **preuve manquante** pour ce scénario tel qu'écrit.
- **R6, « An unrelated assertion is not looked at »** et **« Adding a migration needs no edit »** : ni l'un ni l'autre
  n'a de test dédié ; ils tiennent par la forme du motif (`currentVersion(` ou `getInt("count")`) et par l'emploi de la
  constante.
- **R1, preuve inter-plateformes** : les deux tests de portabilité ne lancent pas deux builds. Ils réécrivent le
  registre d'une base neuve comme le ferait l'autre convention de fins de ligne
  (`SqliteMigrationLineEndingCompatibilityTest#ledger`), puis rouvrent la base.
- **R3, périmètre** : `SqliteMigrationChecksumGoldenTest.CANONICAL_CHECKSUMS` épingle **toutes** les migrations, y
  compris celle de la version en cours, non seulement les migrations publiées ; `#everyMigrationIsPinned` compare
  le nombre d'entrées à `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`. La spec parle de « released migration ».
  « names the migration » est tenu par la différence de cartes d'`assertEquals`, non par un message écrit.
- **R7, « a database without a ledger »** : le scénario « A new database is not copied » nomme aussi une base sans
  registre. Seul le cas d'un chemin sans base est exercé (`#aNewDatabaseAndAnUpToDateDatabaseAreNotCopied`).
  Preuve manquante pour une base existante sans table `schema_migrations`.
- **R7, « opened read-only »** : la copie est ouverte par une connexion ordinaire dans `#anOutdatedDatabaseIsCopiedAsItWasThenMigrated`,
  non en lecture seule.
- **R8, preuve au niveau du composant** : `#aCopyThatCannotBeWrittenIsRefusedByNameWithoutAPathAndReplacesNothing`
  appelle `SqlitePreMigrationCopy.keepIfTheSchemaWillAdvance` directement, non l'ouverture d'un store. Les scénarios
  « The refusal is repeatable » et « Once the cause is removed the upgrade completes » n'ont pas de test dédié (la
  reprise après échec de **migration** est exercée par `#aRetryAfterAFailedMigrationWritesANewCopyAndLeavesTheFirstAlone`,
  pas après échec de **copie**). Le scénario « A refusal raised inside a remote request discloses nothing » n'a **aucun
  test** qui cite `PRE_MIGRATION_BACKUP_FAILED` hors de `SqlitePreMigrationCopyTest` : preuve manquante côté réponse
  distante.
- **R9, « no process ends on a history mismatch »** : `#twoConcurrentOpeningsLeaveOnlyTrueCopies` (deux fils) l'exige ;
  `#twoProcessesOpeningOneOutdatedDatabaseLeaveOnlyTrueCopies` (deux processus) accepte la sortie `REFUSED` sans en
  contrôler la cause.
- **R10, « en une seule requête »** : `SqliteSchemaManager.migrate` lit le registre une fois, mais
  `SqliteStoreConnection.bringSchemaUpToDate` lit d'abord sa version la plus haute
  (`SqlitePreMigrationCopy.recordedVersion`), une fois sur une base à jour et de nouveau avant une copie.
  `SqliteSchemaVerificationCostTest#aCurrentDatabaseIsVerifiedByOneReadOfTheLedger` ne compte que `migrate`. L'ouverture
  d'une base à jour lit donc le registre deux fois ; aucune ressource de migration n'est relue.
- **Ouvertures simultanées, absentes de la spec** : `SqliteInitializationGate` ordonne la préparation d'une base entre les
  connexions d'un même processus, avec une attente bornée refusée comme base occupée (`SqliteConcurrentFirstOpenTest`,
  `SqliteInitializationGateTest`). Entre deux processus, seul le délai d'occupation de SQLite les départage.
- **R8, contrôle d'intégrité** : le refus quand la copie échoue à son `integrity_check` n'a ni scénario ni test ; les tests
  exercent l'échec d'écriture. Scénario de refus non écrit, preuve manquante.
- **Comportement vérifié absent de la spec** : l'acceptation exige aussi l'égalité du **nom** de la migration ; une
  copie est écrite avant le refus d'un historique divergent (aucun test n'affirme son absence ni sa présence) ;
  `#aServerBackupOfAnOutdatedDatabaseIsAlreadyMigratedAndOnlyTheKeptCopyIsNot` fixe qu'une sauvegarde serveur d'une
  base ancienne est prise après sa migration.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A database created by a Windows build opens with a Linux build | organigramme d'ouverture | archive `2026-10-09-fix-sqlite-migration-checksum-portability` | [`SqliteMigrationLineEndingCompatibilityTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteMigrationLineEndingCompatibilityTest.java)`#aLedgerWrittenByACrlfCheckoutOpensAndIsLeftAsRecorded` |
| R1 | A database created by a Linux build opens with a Windows build | idem | idem | même classe, `#aLedgerWrittenByAnLfCheckoutOpensAndIsLeftAsRecorded` |
| R1 | A changed migration is still refused | idem | idem | même classe, `#aMigrationWhoseContentChangedIsStillRefused` ; [`SqliteSchemaMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteSchemaMigrationTest.java)`#modifiedMigrationHistoryIsRejected` |
| R2 | A legacy Windows ledger is accepted as recorded | idem | idem | `SqliteMigrationLineEndingCompatibilityTest#aLedgerWrittenByACrlfCheckoutOpensAndIsLeftAsRecorded` (registre inchangé après ouverture) |
| R3 | Editing a released migration fails the build | classes | idem | [`SqliteMigrationChecksumGoldenTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteMigrationChecksumGoldenTest.java)`#aNewDatabaseRecordsTheCanonicalChecksumOfEveryMigration`, `#everyMigrationIsPinned` |
| R4 | A backup with an incompatible ledger is refused | séquence de restauration | idem | [`SqliteRestoreLedgerVerificationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteRestoreLedgerVerificationTest.java)`#aBackupWhoseLedgerTheRuntimeRefusesIsNotRestoredAndTheLiveDatabaseSurvives` |
| R4 | A backup from the other platform is restored | idem | idem | même classe, `#aBackupWrittenByAnLfCheckoutIsRestoredAndOpens`, `#aBackupWrittenByACrlfCheckoutIsRestoredAndOpens` |
| R5 | A new database records every supported migration once | persistance | archive `2026-10-10-derive-schema-replay-expectations-from-the-constant` | `SqliteSchemaMigrationTest#migrationsCreateVersionedNormalizedFoundationWithoutGenericJsonPayload` (`currentVersion`), `#migrationReplayIsIdempotentAndLedgerContainsOneEntryPerSupportedMigration` (compte, 64 chiffres hexadécimaux) |
| R5 | Reopening is a no-op | persistance | idem | `SqliteSchemaMigrationTest#migrationReplayIsIdempotentAndLedgerContainsOneEntryPerSupportedMigration` |
| R6 | The replay test names the invariant and reads the constant | — | idem | même méthode (nom et constante) |
| R6 | A restated version is refused | — | idem | `SqliteStoreTestsDeriveTheSchemaVersionTest#noStoreTestComparesTheSchemaVersionOrTheLedgerCountWithALiteral`, `#theScannedShapeIsTheLiteralComparisonAndNotTheDerivedOne` |
| R6 | A frozen historical baseline is excluded by name | — | idem | **Preuve manquante** : `FROZEN_BASELINES` est vide, `R2UpgradeCompatibilityTest` n'existe plus |
| R6 | An unrelated assertion is not looked at | — | idem | **Preuve manquante** comme test nommé |
| R6 | Adding a migration needs no edit of the replay test | — | idem | **Preuve manquante** comme test nommé ; tenu par l'emploi de la constante |
| R7 | An outdated database is copied, then migrated | organigramme d'ouverture | archive `2026-10-16-back-up-before-a-schema-migration` | [`SqlitePreMigrationCopyTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqlitePreMigrationCopyTest.java)`#anOutdatedDatabaseIsCopiedAsItWasThenMigrated`, `#anOutdatedDatabaseOpenedInsideARequestScopeIsCopiedOnTheScopedConnection` |
| R7 | The copy holds the data as it was | idem | idem | `SqlitePreMigrationCopyTest#anOutdatedDatabaseIsCopiedAsItWasThenMigrated` (tables, lignes, aucune migration ultérieure) |
| R7 | A new database is not copied | idem | idem | `SqlitePreMigrationCopyTest#aNewDatabaseAndAnUpToDateDatabaseAreNotCopied` (cas sans base ; **preuve manquante** pour une base sans registre) |
| R7 | An up-to-date database is not copied | idem | idem | même test |
| R7 | A database ahead of the program is still refused first | idem | idem | `SqlitePreMigrationCopyTest#aDatabaseAheadOfTheProgramIsRefusedWithoutACopy` ; [`SqliteFutureSchemaCompatibilityTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteFutureSchemaCompatibilityTest.java)`#refusesDatabaseCreatedByNewerMorpheusVersionBeforeApplyingKnownMigrations` |
| R7 | A divergent history is still refused as a history mismatch | idem | idem | `SqlitePreMigrationCopyTest#aDivergentHistoryIsStillRefusedAsAHistoryMismatch` |
| R8 | A copy that cannot be written stops the migration | idem | idem | `SqlitePreMigrationCopyTest#aCopyThatCannotBeWrittenIsRefusedByNameWithoutAPathAndReplacesNothing` (composant) |
| R8 | The refusal is repeatable | idem | idem | **Preuve manquante** comme test dédié |
| R8 | Once the cause is removed the upgrade completes | idem | idem | preuve partielle : `SqlitePreMigrationCopyTest#aRetryAfterAFailedMigrationWritesANewCopyAndLeavesTheFirstAlone` (cause : échec de migration) |
| R8 | A refusal raised inside a remote request discloses nothing | idem | idem | **Preuve manquante** pour la réponse distante ; message sans chemin vérifié par le test du composant |
| R9 | A retry writes a new copy and leaves the first one alone | idem | idem | `SqlitePreMigrationCopyTest#aRetryAfterAFailedMigrationWritesANewCopyAndLeavesTheFirstAlone`, `#aMigrationThatKeepsFailingKeepsOneCopyPerAttempt` |
| R9 | A copy from an earlier upgrade is never presented as this one | idem | idem | `SqlitePreMigrationCopyTest#aDatabaseReplacedByAnotherOfTheSameOldVersionIsCopiedAsItIs` |
| R9 | A copy taken after someone else migrated is discarded | idem | idem | `SqlitePreMigrationCopyTest#aCopyTakenAfterSomeoneElseMigratedIsDiscarded` (composant), `#twoConcurrentOpeningsLeaveOnlyTrueCopies` |
| R9 | Two processes opening at once leave only true copies | idem | idem | `SqlitePreMigrationCopyTest#twoProcessesOpeningOneOutdatedDatabaseLeaveOnlyTrueCopies`, `#twoConcurrentOpeningsLeaveOnlyTrueCopies` |
| R10 | Deux opérations successives sur une base à jour | séquence de vérification, D1, D2 | `verify-the-sqlite-schema-without-rereading-its-migrations`, tâches 1.1 et 2.1 | [`SqliteSchemaVerificationCostTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteSchemaVerificationCostTest.java)`#aCurrentDatabaseIsVerifiedByOneReadOfTheLedger`, `#theMigrationsAreReadOncePerCatalogWhateverTheNumberOfOperations` |
| R10 | Une base neuve reçoit toutes ses migrations | idem | idem | `SqliteSchemaMigrationTest#migrationReplayIsIdempotentAndLedgerContainsOneEntryPerSupportedMigration` |
| R10 | Une base en retard reçoit seulement ses migrations manquantes | idem | idem | [`ReleasedSchemaUpgradeTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/ReleasedSchemaUpgradeTest.java) |
| R11 | Un registre altéré entre deux opérations d'un même processus | séquence de vérification, D1 | idem, tâches 1.2 et 2.2 | `SqliteMigrationLineEndingCompatibilityTest#aLedgerAlteredBetweenTwoOperationsOfTheSameProcessIsRefusedByTheSecond` |
| R11 | Une version future apparue entre deux opérations | idem | idem | `SqliteFutureSchemaCompatibilityTest#refusesAFutureVersionThatAppearsBetweenTwoOperationsOfTheSameProcess` |
| R11 | Un registre écrit par un checkout CRLF reste accepté | idem | idem, tâche 1.3 | `SqliteMigrationLineEndingCompatibilityTest#aLedgerWrittenByACrlfCheckoutOpensAndIsLeftAsRecorded` (deux ouvertures successives) |
| R11 | La restauration hors ligne garde sa règle d'acceptation | séquence de restauration, D3 | idem, tâches 1.3 et 2.3 | `SqliteRestoreLedgerVerificationTest#aBackupWhoseLedgerIsRefusedStaysRefusedAfterThisProcessOpenedOtherDatabases` |

## Sources

- ADR : [DATA-0184](../../architecture/adr/DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md).
- Changement OpenSpec : `openspec/changes/archive/2026-12-18-verify-the-sqlite-schema-without-rereading-its-migrations/` (R10, R11).
- Archives OpenSpec : `openspec/changes/archive/2026-10-09-fix-sqlite-migration-checksum-portability/`,
  `openspec/changes/archive/2026-10-10-derive-schema-replay-expectations-from-the-constant/`,
  `openspec/changes/archive/2026-10-16-back-up-before-a-schema-migration/`.
- Guide utilisateur de la mise à niveau : `docs/user/UPGRADE_1_2_6.md` ; cohérence code et guide :
  `UpgradeGuideCoherenceTest` (module `morpheus-architecture-tests`).
- Page liée : [`released-schema-upgrade.md`](released-schema-upgrade.md).
