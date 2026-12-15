# Confiance accordée aux fichiers d'identifiants du serveur remote (`remote-credential-file-trust`)

Spec de référence : [`openspec/changes/refuse-remote-credential-files-other-accounts-can-write/specs/remote-credential-file-trust/spec.md`](../../../openspec/changes/refuse-remote-credential-files-other-accounts-can-write/specs/remote-credential-file-trust/spec.md)
(changement non archivé) · modèle de menace : [ADR-0105](../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md), non modifié.

## Objet et périmètre

ADR-0105 borne la protection des secrets aux autres comptes de l'hôte. Cette capacité dit ce que le serveur exige du
fichier d'identités et du keystore TLS avant de les lire : qu'aucun autre compte ne puisse les écrire. Sans cela, un
compte local qui écrit une ligne dans le fichier d'identités s'attribue le rôle ADMIN.

- **Acteurs** : opérateur qui provisionne les fichiers ; autre compte de l'hôte, non fiable.
- **Inclus** : la vérification en lecture seule, au démarrage et à chaque rechargement du fichier d'identités, le refus
  nommé, le remède écrit.
- **Exclus** : le durcissement des fichiers que MORPHEUS écrit (`LocalWritePermissionHardener.hardenFile`, inchangé) ;
  la protection du répertoire parent (`requireWriteProtectedDirectory`, déjà appliquée) ; un compte administrateur,
  qui reste de confiance.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The identity file is read only when no other account can write it | vérifié au démarrage et au rechargement, refus nommé sans lecture ni modification des droits | `[EXIGENCE]` |
| R2 | The TLS keystore is read only when no other account can write it | même vérification, avant la lecture du keystore | `[EXIGENCE]` |

## Comportement détaillé

`LocalWritePermissionHardener.requireWriteProtectedFile(Path)`
([source](../../../morpheus-application/src/main/java/com/morpheus/application/files/LocalWritePermissionHardener.java))
`[DÉCISION]` : fichier ordinaire et non lien, propriétaire de confiance (le compte courant ou un administrateur), puis

- sur un système de fichiers POSIX : ni `GROUP_WRITE` ni `OTHERS_WRITE` ;
- sur un système de fichiers à ACL : aucune entrée `ALLOW` non héritée-seule qui accorde à un principal non fiable un
  droit d'écriture (données, ajout, attributs, suppression, ACL, propriétaire) ;
- aucun autre système de fichiers : refus, les droits ne se vérifient pas.

Elle ne modifie aucune permission : appeler `hardenFile` à la lecture effacerait la trace d'une écriture étrangère et
accepterait la ligne déjà ajoutée.

`RemoteIdentityFileStore.readLines` l'appelle entre `requireWriteProtectedDirectory(parent)` et la lecture, donc à
chaque chargement du cache de snapshot (`MorpheusRemoteIdentitySnapshotCache`), et traduit son refus en
`remote auth file must be owned by the account running MORPHEUS and writable by no other account: restore owner-only
permissions (rw-------)`. `MorpheusRemoteHttpServerBootstrap` l'appelle avant la lecture du keystore, avec
`remote TLS keystore must be …`. Aucun message ne porte de chemin.

## Diagrammes

### Où la vérification s'insère-t-elle dans la lecture du fichier d'identités ?

```mermaid
flowchart TD
    A[secureExistingFile] --> B[requireWriteProtectedDirectory parent]
    B --> C["requireWriteProtectedFile fichier"]
    C -->|refus nommé| X[IllegalArgumentException : permission et remède]
    C --> D[SafeWorkspaceFileResolver.readUtf8]
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Les tests de refus par bit de groupe s'exécutent sous POSIX ; sous Windows, `ForeignWriteAccess`
  accorde l'écriture à un groupe large (SID connu) par ACL et vérifie le même refus. Le cas POSIX n'est pas exercé sur
  l'exécution Windows.
- `[DÉCISION]` Une rupture au démarrage pour un fichier ou un keystore inscriptible par le groupe : documentée dans les
  notes de version et le guide du serveur d'équipe.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | A group-writable identity file at start | flux ci-dessus | tâches 2.1, 2.2 | [`RemoteIdentityFileStoreTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteIdentityFileStoreTest.java)`#anIdentityFileAnotherAccountCanWriteIsRefusedUnchanged` |
| R1 | An identity file that becomes group-writable while the server runs | D2 | tâche 2.1 | [`MorpheusRemoteIdentitySnapshotCacheTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteIdentitySnapshotCacheTest.java)`#aReloadOfAFileAnotherAccountCanWriteAuthenticatesNoIdentityUntilItsPermissionsAreRestored` |
| R1 | An identity file written by the identity commands | — | — | `MorpheusRemoteIdentityFileTest`, `MorpheusRemoteIdentityLifecycleTest` |
| R1 | An ACL that grants write to an untrusted principal | flux ci-dessus | tâche 1.1 | [`LocalWritePermissionHardenerTest`](../../../morpheus-application/src/test/java/com/morpheus/application/files/LocalWritePermissionHardenerTest.java)`#refusesAFileWhoseAclGrantsAWriteRightToABroadPrincipal` (Windows) |
| R1, R2 | Un fichier POSIX inscriptible par le groupe | — | tâche 1.1 | même classe : `#refusesAFileWritableByTheGroupAndLeavesItsModeUnchanged` (Linux, macOS) |
| R2 | A group-writable keystore | D1 | tâches 3.1, 3.2 | [`MorpheusRemoteHttpServerBootstrapContractTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteHttpServerBootstrapContractTest.java)`#aKeystoreAnotherAccountCanWriteIsRefusedBeforeItIsReadAndLeftUnchanged` |

## Sources

- [ADR-0105](../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) : modèle de menace.
- `SECURITY.md`, section « Remote server security » ; guide du serveur d'équipe, section « Fichier d'identités et
  keystore ».
