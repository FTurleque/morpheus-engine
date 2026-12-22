# Tâches : créer le fichier de capacité locale privé dès sa création

Exigence servie par toutes les tâches : `local-api-trust-boundary` › The capability file is never open to another account, not even while it is created.

## 1. Reproduction

- [x] 1.1 Déplacer la création du fichier dans une méthode de `LocalWritePermissionHardener`, à comportement égal, avec un observateur interne au paquet appelé juste après la création — vérification : `MorpheusLocalApiCapabilityIntegrationTest` et `LocalWritePermissionHardenerTest` verts
- [x] 1.2 Écrire dans `LocalWritePermissionHardenerTest` le cas POSIX : répertoire `rwxr-xr-x`, droits lus par l'observateur — vérification : rouge avant 2.1 sous Linux avec un umask de `022`, umask consigné avec le résultat
- [x] 1.3 Écrire dans la même classe le cas Windows : répertoire dont une entrée héritable donne la lecture à un autre compte, ACL lue par l'observateur — vérification : rouge avant 2.1 sous Windows

## 2. Correctif

- [x] 2.1 Passer les droits définitifs à la création (D1), les relire, et refuser un fichier qui ne naît pas privé — vérification : 1.2 vert sous Linux, 1.3 vert sous Windows
- [x] 2.2 Faire créer le fichier par le hardener dans `LocalApiCapabilityFile.publish` et réécrire sa Javadoc ; écrire `#aServerRefusedForItsDataDirectoryLeavesNoCapabilityFileBehind` : message du refus et absence de fichier restant — vérification : `MorpheusLocalApiCapabilityIntegrationTest` vert
- [x] 2.3 Ajouter à `LocalApiTrustBoundaryArchitectureTest` la règle qui refuse un appel de `Files.createFile` par `LocalApiCapabilityFile` — vérification : rouge avec l'appel replanté, verte sans lui, violation citée dans la Javadoc

## 3. Documentation

- [x] 3.1 Clarifier le point 3 de SEC-0171 et la section « Local API » de `SECURITY.md` (D3) — vérification : `AdrBriefingBudgetTest`, `AdrIndexCoherenceTest`, `RepositoryDocumentationCoherenceTest`
- [x] 3.2 Mettre à jour `docs/developer/specifications/local-api-trust-boundary.md` : exigence, comportement, traçabilité, statut de l'ADR et du changement d'origine — vérification : `RepositoryDocumentationCoherenceTest`, page relue

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate create-the-local-capability-file-private-from-its-creation --strict` — vérification : aucun avertissement
- [x] 4.2 Lancer `./mvnw clean verify` puis `archgate check` — vérification : verts, aucun ratchet baissé
- [x] 4.3 Obtenir le test 1.2 exécuté et vert sous Linux, le test 1.3 exécuté et vert sous Windows — vérification : rapports Surefire des deux systèmes, aucun des deux compté comme ignoré sur le sien

## Workflow follow-up

- Après la fusion, relire la CI Linux et Windows du commit fusionné.
- Archiver le changement après la revue, sur demande explicite.
- Après la livraison, faire constater la fermeture d'AUD-SEC-26 et d'AUD-SEC-22 dans l'audit : ses fichiers appartiennent au mainteneur.
