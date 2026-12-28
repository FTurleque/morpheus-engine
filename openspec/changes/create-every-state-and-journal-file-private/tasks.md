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

- [ ] 1.1 Écrire dans `RotatingOperationalLogFileTest` les tests à écrire : fichier préexistant et génération préexistante en `rw-r--r--` dans un répertoire en `rwxr-xr-x` (Linux), contenu conservé ; ACL héritée ouverte (Windows) — exigences : R-JOURNAL, R-LOGS ; vérification : rouges avant 1.3
- [ ] 1.2 Ajouter `LocalWritePermissionHardener#createPrivateFileIfAbsent` (`morpheus-application`) avec ses tests à écrire dans `LocalWritePermissionHardenerTest` : absent, présent, course gagnée par un autre créateur — vérification : les trois cas passent, `createPrivateFile` refuse toujours un fichier présent
- [ ] 1.3 Créer et restreindre par le durcisseur dans `RotatingOperationalLogFile` — exigences : R-JOURNAL, R-LOGS ; vérification : 1.1 passe ; `theDirectoryAndTheFilesArePrivateToTheAccount` vert sans édition
- [ ] 1.4 Écrire dans `RemoteAccessJournalTest` (`morpheus-api`) les tests à écrire : fichiers restreints à l'ouverture ; un répertoire ou un lien au nom du journal, refus `ACCESS_JOURNAL_UNAVAILABLE` sans chemin — exigence : R-JOURNAL ; vérification : assertion sur le message
- [ ] 1.5 Mettre à jour `docs/developer/specifications/logs-directory-truth.md` (vue d'activité) et `docs/developer/specifications/remote-access-journal.md` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagramme rendu

## 2. La base et ses copies (AUD-SEC-27)

- [ ] 2.1 Écrire dans `SqlitePreMigrationCopyTest` le test à écrire qui passe à `keepUnlessMigratedMeanwhile` une connexion enveloppée et lit les droits de la cible avant et après `VACUUM INTO`, répertoire en `rwxr-xr-x` — exigence : R-FICHIER ; vérification : rouge avant 2.2, sous Linux
- [ ] 2.2 Créer la cible par `createPrivateFile` dans `SqlitePreMigrationCopy`, supprimer sur échec la seule cible que l'essai a créée, corriger la Javadoc — exigence : R-FICHIER ; vérification : 2.1 passe ; `SqlitePreMigrationCopyTest` entier vert sous Windows et Linux
- [ ] 2.3 Écrire les tests à écrire de la sauvegarde (droits avant l'écriture, échec pendant l'écriture) puis corriger `SqliteServerMaintenance#createBackup` — exigence : R-FICHIER ; vérification : rouges avant, verts après, dans `SqliteServerMaintenanceTest`
- [ ] 2.4 Écrire le test à écrire de la restauration d'une sauvegarde en `rw-r--r--`, avec l'opération de remplacement injectée qui lit les droits, puis corriger `restoreOffline` — exigence : R-FICHIER ; vérification : rouge avant, vert après ; `SqliteRestoreQuarantineOrderingTest` vert sans édition
- [ ] 2.5 Écrire le test à écrire de la base neuve sur la méthode qui la crée, puis appeler `createPrivateFileIfAbsent` avant la connexion dans `SqliteDatabaseSecurity#openPhysical` — exigence : R-FICHIER ; vérification : `SqliteLocalSecurityContractTest` et `SqliteConcurrentFirstOpenTest` verts
- [ ] 2.6 Écrire le cas Windows : répertoire à ACL héritée lisible par un autre principal, pour la copie avant migration — exigence : R-FICHIER ; vérification : exécuté sous Windows, sauté sous Linux avec sa raison

## 3. Les répertoires et les identités

- [ ] 3.1 Écrire les tests à écrire : bail du serveur, sauvegarde, restauration et identité sur un répertoire absent, umask 022 (Linux) ; répertoire de sauvegarde inscriptible par autrui refusé — exigence : R-REPERTOIRE ; vérification : les premiers rouges avant 3.2
- [ ] 3.2 Retirer les `Files.createDirectories` de `SqliteServerMaintenance`, `SqliteDatabaseLease` et `RemoteIdentityFileStore`, et durcir le répertoire avant d'ouvrir le verrou — exigence : R-REPERTOIRE ; vérification : 3.1 passe ; `SqliteDatabaseLeaseTest`, `SqliteDatabaseLeaseCrossProcessTest`, `RemoteIdentityFileStoreTest` verts
- [ ] 3.3 Créer le fichier temporaire de `RemoteIdentityFileStore#writeAtomically` par `createPrivateFile` — exigence : R-REPERTOIRE ; vérification : `RemoteIdentityDecompositionContractTest` vert sans édition ; test à écrire sous Windows sur l'ACL du fichier temporaire

## 4. La règle et la documentation

- [ ] 4.1 Ajouter la règle ArchUnit à écrire `StateFileCreationArchitectureTest` (D5), avec sa violation plantée vue rouge puis retirée et l'assertion que les paquets examinés contiennent des classes qui appellent le durcisseur — exigences : R-FICHIER, R-REPERTOIRE ; vérification : la règle nomme la classe plantée
- [ ] 4.2 Créer `docs/developer/specifications/local-state-file-privacy.md`, l'indexer, y reporter les vues « Composants » et « Séquence » — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus
- [ ] 4.3 Mettre à jour `SECURITY.md` (garantie et limites), `.claude/rules/security.md`, `.claude/rules/architecture-store.md` et les notes de la version qui portera le changement (emplacement qui ignore les droits) — vérification : pages relues, tests qui assertent `SECURITY.md` verts

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate create-every-state-and-journal-file-private --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité des trois pages durables — vérification : chaque scénario a une preuve ou est marqué « preuve manquante »
- [ ] 5.3 Lancer les tests des modules touchés sous Linux, où s'exécutent les cas POSIX — vérification : décomptes, sautés compris
- [ ] 5.4 Lancer les mêmes tests sous Windows, où s'exécutent les cas à ACL — vérification : décomptes, sautés compris
- [ ] 5.9 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire les trois specs principales et leurs pages durables.
