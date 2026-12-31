# Tâches : créer privés tous les fichiers d'état et de journal

Alias : **R-FICHIER** = `local-state-file-privacy` › Une base et ses copies sont privées dès leur création ; **R-REPERTOIRE** =
`local-state-file-privacy` › Un répertoire d'état créé par MORPHEUS est privé ; **R-JOURNAL** = `remote-access-journal` › The journal
SHALL be bounded, private and separate from the identity file ; **R-LOGS** = `logs-directory-truth` › An announced logs directory SHALL
have a writer.

## Précisions de réalisation

- `createPrivateFile` supprime le fichier qu'il vient de créer quand le contrôle des droits échoue, jamais sur `FileAlreadyExistsException` ; écrire le test.
- Relire les droits après `hardenFile`, ou écrire la limite dans `SECURITY.md`.
- 2.3 et 2.5 : extraire une méthode de visibilité paquet qui reçoit la connexion.
- La règle de 4.1 compte aussi `Files.copy`, `Files.newOutputStream` et `Files.write`.
- Intercepter `LocalWritePermissionException` là où le refus doit rester sans chemin.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Le durcisseur et les journaux (AUD-SEC-28)

- [x] 1.1 Écrire dans `RotatingOperationalLogFileTest` les tests à écrire : fichier préexistant et génération préexistante en `rw-r--r--` dans un répertoire en `rwxr-xr-x` (Linux), contenu conservé ; ACL héritée ouverte (Windows) — exigences : R-JOURNAL, R-LOGS ; vérification : rouges avant 1.3
- [x] 1.2 Ajouter `LocalWritePermissionHardener#createPrivateFileIfAbsent` (`morpheus-application`) avec ses tests à écrire dans `LocalWritePermissionHardenerTest` : absent, présent, course gagnée par un autre créateur — vérification : les trois cas passent, `createPrivateFile` refuse toujours un fichier présent
- [x] 1.3 Créer et restreindre par le durcisseur dans `RotatingOperationalLogFile` — exigences : R-JOURNAL, R-LOGS ; vérification : 1.1 passe ; `theDirectoryAndTheFilesArePrivateToTheAccount` vert sans édition
- [x] 1.4 Écrire dans `RemoteAccessJournalTest` (`morpheus-api`) les tests à écrire : fichiers restreints à l'ouverture ; un répertoire ou un lien au nom du journal, refus `ACCESS_JOURNAL_UNAVAILABLE` sans chemin — exigence : R-JOURNAL ; vérification : assertion sur le message
- [x] 1.5 Mettre à jour `docs/developer/specifications/logs-directory-truth.md` (vue d'activité) et `docs/developer/specifications/remote-access-journal.md` — vérification : `RepositoryDocumentationCoherenceTest` vert ; rendu : tâche 1.6
- [x] 1.6 Rendre la vue d'activité de `logs-directory-truth.md`, et les vues de `remote-access-journal.md` et `sqlite-schema-history.md` dont un libellé change — vérification : diagrammes rendus sans erreur. Fait le 2026-12-28 par le pilote, sur Mermaid Chart

## 2. La base et ses copies (AUD-SEC-27)

- [x] 2.1 Écrire dans `SqlitePreMigrationCopyTest` le test à écrire qui passe à `keepUnlessMigratedMeanwhile` une connexion enveloppée et lit les droits de la cible avant et après `VACUUM INTO`, répertoire en `rwxr-xr-x` — exigence : R-FICHIER ; vérification : rouge avant 2.2, sous Linux
- [x] 2.2 Créer la cible par `createPrivateFile` dans `SqlitePreMigrationCopy`, supprimer sur échec la seule cible que l'essai a créée, corriger la Javadoc — exigence : R-FICHIER ; vérification : 2.1 passe ; `SqlitePreMigrationCopyTest` entier vert sous Windows et Linux
- [x] 2.3 Écrire les tests à écrire de la sauvegarde (droits avant l'écriture, échec pendant l'écriture) puis corriger `SqliteServerMaintenance#createBackup` — exigence : R-FICHIER ; vérification : rouges avant, verts après, dans `SqliteServerMaintenanceTest`
- [x] 2.4 Écrire le test à écrire de la restauration d'une sauvegarde en `rw-r--r--`, avec l'opération de remplacement injectée qui lit les droits, puis corriger `restoreOffline` — exigence : R-FICHIER ; vérification : rouge avant, vert après ; `SqliteRestoreQuarantineOrderingTest` vert sans édition
- [x] 2.5 Écrire le test à écrire de la base neuve sur la méthode qui la crée, puis appeler `createPrivateFileIfAbsent` avant la connexion dans `SqliteDatabaseSecurity#openPhysical` — exigence : R-FICHIER ; vérification : `SqliteLocalSecurityContractTest` et `SqliteConcurrentFirstOpenTest` verts
- [x] 2.6 Écrire le cas Windows : répertoire à ACL héritée lisible par un autre principal, pour la copie avant migration — exigence : R-FICHIER ; vérification : exécuté sous Windows, sauté sous Linux avec sa raison

## 3. Les répertoires et les identités

- [x] 3.1 Écrire les tests à écrire : bail du serveur, sauvegarde, restauration et identité sur un répertoire absent, umask 022 (Linux) ; répertoire de sauvegarde inscriptible par autrui refusé — exigence : R-REPERTOIRE ; vérification : les premiers rouges avant 3.2
- [x] 3.2 Retirer les `Files.createDirectories` de `SqliteServerMaintenance`, `SqliteDatabaseLease` et `RemoteIdentityFileStore`, et durcir le répertoire avant d'ouvrir le verrou — exigence : R-REPERTOIRE ; vérification : 3.1 passe ; `SqliteDatabaseLeaseTest`, `SqliteDatabaseLeaseCrossProcessTest`, `RemoteIdentityFileStoreTest` verts
- [x] 3.3 Créer le fichier temporaire de `RemoteIdentityFileStore#writeAtomically` par `createPrivateFile` — exigence : R-REPERTOIRE ; vérification : `RemoteIdentityDecompositionContractTest` vert sans édition ; test à écrire sous Windows sur l'ACL du fichier temporaire

## 4. La règle et la documentation

- [x] 4.1 Ajouter la règle ArchUnit à écrire `StateFileCreationArchitectureTest` (D5), avec sa violation plantée vue rouge puis retirée et l'assertion que les paquets examinés contiennent des classes qui appellent le durcisseur — exigences : R-FICHIER, R-REPERTOIRE ; vérification : la règle nomme la classe plantée
- [x] 4.2 Créer `docs/developer/specifications/local-state-file-privacy.md`, l'indexer, y reporter les vues « Composants » et « Séquence » — vérification : `RepositoryDocumentationCoherenceTest` vert ; rendu : tâche 4.4
- [x] 4.3 Mettre à jour `SECURITY.md` (garantie et limites), `.claude/rules/security.md`, `.claude/rules/architecture-store.md` et les notes de la version qui portera le changement (emplacement qui ignore les droits) — vérification : pages relues, tests qui assertent `SECURITY.md` verts
- [x] 4.4 Rendre les deux vues de `local-state-file-privacy.md` — vérification : diagrammes rendus sans erreur. Fait le 2026-12-28 par le pilote, sur Mermaid Chart

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate create-every-state-and-journal-file-private --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité des trois pages durables — vérification : chaque scénario a une preuve ou est marqué « preuve manquante »
- [x] 5.3 Lancer les tests des modules touchés sous Linux, où s'exécutent les cas POSIX — vérification : décomptes, sautés compris. Fait le 2026-12-28 sur `cf406c45b` : application 960 (7 sautés), store-sqlite 360 (0), api 491 (1), aucun échec ; après la section 6, sur `f66f88151` : application 962 (7), store-sqlite 363 (0), api 491 (1), aucun échec ; store-sqlite de nouveau sur `1c4ed9340` : 363 (0) ; après 6.6, le 2026-12-29 sur `f0c375b81` : application 967 (12), store-sqlite 363 (0), api 491 (1), aucun échec
- [x] 5.4 Lancer les mêmes tests sous Windows, où s'exécutent les cas à ACL — vérification : décomptes, sautés compris. Fait le 2026-12-28 sur `cf406c45b` : application 960 (17 sautés), store-sqlite 360 (2), api 491 (3), aucun échec ; après la section 6 : application 962 (17) et api 491 (3) sur `f66f88151`, store-sqlite 363 (2) sur `1c4ed9340`, aucun échec ; après 6.6, le 2026-12-29 sur `f0c375b81` : application 967 (17), store-sqlite 363 (2), api 491 (3), aucun échec
- [x] 5.9 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris. Fait le 2026-12-28 sur `cf406c45b`, arbre propre, sous Windows, avec la commande de la fiche (`CoverageQualityGateTest` et `ProviderPluginPlatformContractTest` exclus) : `BUILD SUCCESS`, architecture 1337, aucun sauté. Après la section 6, sur `f66f88151` : 1339 tests d'architecture, un échec (`FailureTextOwnershipArchitectureTest`), corrigé dans `1c4ed9340` ; sur ce commit, store-sqlite et le paquet `com.morpheus.architecture` : `BUILD SUCCESS`, architecture 1283, aucun sauté. Commande entière rejouée après 6.6, le 2026-12-29 sur `f0c375b81`, arbre propre : `BUILD SUCCESS`, architecture 1339, aucun sauté

## 6. Corrections de la relecture

- [x] 6.1 Créer le `-journal` privé avant que SQLite y écrive (`SqliteDatabaseSecurity#preparePrivateJournal`) — exigence : R-FICHIER ; vérification : `SqliteLocalSecurityContractTest#theJournalIsPrivateBeforeSqliteWritesIntoItAndSqliteKeepsIt` rouge avant, vert après ; quatre processus dans `SqliteDatabaseLeaseCrossProcessTest`
- [x] 6.2 Ne supprimer, après un refus de `createPrivateFileIfAbsent`, qu'un fichier encore vide — exigence : R-FICHIER ; vérification : `LocalWritePermissionHardenerTest#aRefusedCreationKeepsASharedFileThatAnotherProcessAlreadyFilled` rouge avant, vert après
- [x] 6.3 Donner un motif fixe et sans chemin au refus d'une sauvegarde, d'une copie avant migration et d'une restauration — exigence : R-FICHIER ; vérification : `SqliteServerMaintenanceTest#aLocationThatDoesNotKeepACopyPrivateIsRefusedWithItsReasonAndWithoutAPath` rouge avant, vert après
- [x] 6.4 Réessayer une fois la restriction d'un journal qu'un autre processus déplace, puis refuser par son nom — exigences : R-JOURNAL, R-LOGS ; vérification : `RotatingOperationalLogFileTest#aFileThatMovesDuringItsRestrictionIsTriedAgainThenRefusedByName` rouge avant, vert après
- [x] 6.5 Étendre la règle aux créations de `java.io`, à `AsynchronousFileChannel.open`, à `StandardOpenOption.CREATE` et aux connexions SQLite — exigences : R-FICHIER, R-REPERTOIRE ; vérification : `StateFileCreationArchitectureTest#theRuleSeesEveryFormThatCreatesAFile`
- [x] 6.6 Donner l'accès au compte d'exécution dans `hardenFile` et `hardenDirectory` sous Windows (D6), défaire et refuser une restriction qui ferme l'entrée au processus, retirer `hardenFileUnlessPrivate` devenue inutile — exigences : les quatre ; vérification : dans `LocalWritePermissionHardenerTest`, fichier, répertoire, second ouvreur, compte mal résolu et compte introuvable rouges avant, verts après
- [x] 6.7 Changer les assertions qui attendaient le propriétaire — `aFileAlreadyPrivateToTheRuntimeAccountIsNotGivenToItsOwner` (assertion finale), `hardensDirectoryAndFileToOwnerOnlyWhereFilesystemSupportsIt` et `SqliteLocalSecurityContractTest` ; justification : le comportement asserté était le défaut corrigé par D6 ; chaque assertion reste exacte, un seul principal admis, le compte d'exécution au lieu du propriétaire
- [x] 6.8 Nommer le compte introuvable ou mal résolu dans le refus d'une copie, et l'ACL d'origine qui ne peut pas être remise — exigence : R-FICHIER ; vérification : `PrivateFileRefusalTest` rouge avant, vert après ; `LocalWritePermissionHardenerTest#permissionsThatCannotBeGivenBackAreNamedInTheRefusal`

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire les trois specs principales et leurs pages durables.
