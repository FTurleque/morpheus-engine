# Confiance accordée aux fichiers d'identifiants du serveur remote (`remote-credential-file-trust`)

Spec de référence : [`openspec/specs/remote-credential-file-trust/spec.md`](../../../openspec/specs/remote-credential-file-trust/spec.md)
(archive `2026-12-15-refuse-remote-credential-files-other-accounts-can-write`) · modèle de menace :
[ADR-0105](../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md), non modifié.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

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

`[EXISTANT VÉRIFIÉ]` Le cache relit le fichier quand son empreinte change (clé, taille, dates de modification et de
création) et au moins à chaque `DEFAULT_REVALIDATION_INTERVAL`. Un changement de droits seul ne change pas cette empreinte : il
est vu à la revalidation suivante, pas à la requête suivante. Pendant que le serveur tourne, un refus devient
`503 AUTH_STORE_UNAVAILABLE` avec un texte fixe : la raison tirée des droits n'est donnée qu'au démarrage, à l'opérateur.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | `flowchart` (activité, adaptation UML) | Où la vérification s'insère-t-elle dans la lecture du fichier d'identités ? | API HTTP locale et distante ; Ingestion et publication (`files`) | R1 | [ci-dessous](#où-la-vérification-sinsère-t-elle-dans-la-lecture-du-fichier-didentités-) |
| Composants | `flowchart` (composants, adaptation UML) | Quelles classes contrôlent les deux fichiers avant de les lire ? | API HTTP locale et distante ; Ingestion et publication (`files`) | R1, R2 | [ci-dessous](#quelles-classes-contrôlent-les-deux-fichiers-avant-de-les-lire-) |
| Séquence | `sequenceDiagram` (UML) | Que se passe-t-il au démarrage, puis quand le fichier devient inscriptible ? | API HTTP locale et distante | R1, R2 | [ci-dessous](#que-se-passe-t-il-au-démarrage-puis-quand-le-fichier-devient-inscriptible-) |

Non applicables : classes (la règle est une fonction de `morpheus-application`, aucun type du domaine) ; états (le fichier est jugé à chaque chargement, sans état retenu) ; persistance (aucune table) ; paquets (`morpheus-api` appelle `morpheus-application` dans le sens permis) ; cas d'utilisation (l'opérateur provisionne les fichiers hors du produit) ; déploiement (mode serveur d'équipe, [arc42 §7.4](../../architecture/arc42/07-vue-deploiement.md#74-mode-serveur-déquipe)) ; contexte (aucun système externe).

### Où la vérification s'insère-t-elle dans la lecture du fichier d'identités ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart TD
    A["secureExistingFile"] -->|"fichier ordinaire, sans lien"| B["requireWriteProtectedDirectory (parent)"]
    A -->|"lien ou répertoire"| Y["Refus nommé, rien n'est lu"]
    B --> C["requireWriteProtectedFile (fichier)"]
    C -->|"un autre compte peut écrire"| X["IllegalArgumentException<br/>permission et remède"]
    C -->|"protégé"| D["SafeWorkspaceFileResolver.readUtf8"]
```

La lecture est la dernière étape : une ligne ajoutée par un autre compte n'est jamais interprétée. Aucune étape ne modifie les
droits du fichier. Le keystore suit le même ordre dans `MorpheusRemoteHttpServerBootstrap`, avec une lecture bornée en octets.

### Quelles classes contrôlent les deux fichiers avant de les lire ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph api["API HTTP locale et distante"]
        S["MorpheusRemoteHttpServer.authenticate"]
        C["MorpheusRemoteIdentitySnapshotCache"]
        I["MorpheusRemoteIdentityFile.load"]
        R["RemoteIdentityFileStore.readLines"]
        B["MorpheusRemoteHttpServerBootstrap<br/>buildSslContext"]
    end
    subgraph fic["Ingestion et publication (files)"]
        H["LocalWritePermissionHardener"]
        W["SafeWorkspaceFileResolver"]
    end
    FI[("Fichier d'identités")]
    FK[("Keystore PKCS12")]
    S --> C --> I --> R
    R -->|"1. vérifie"| H
    R -->|"2. lit"| W
    B -->|"1. vérifie"| H
    B -->|"2. lit"| W
    W --> FI
    W --> FK
```

Une seule fonction juge les deux fichiers, `requireWriteProtectedFile`. Chaque appelant traduit son refus dans un message qui
nomme le fichier concerné et le remède.

### Que se passe-t-il au démarrage, puis quand le fichier devient inscriptible ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    actor O as Opérateur
    actor C as Client distant
    participant B as MorpheusRemoteHttpServerBootstrap
    participant S as MorpheusRemoteHttpServer
    participant K as MorpheusRemoteIdentitySnapshotCache
    participant F as RemoteIdentityFileStore
    O->>B: démarrage du serveur distant
    B->>F: lecture du fichier d'identités
    alt un autre compte peut écrire un des deux fichiers
        B-->>O: refus qui nomme le fichier et le remède, rien n'écoute
    else fichiers protégés
        B->>B: vérification puis lecture du keystore
        B->>S: serveur démarré
    end
    C->>S: requête avec un jeton
    S->>K: authenticate(jeton)
    alt empreinte inchangée et intervalle non écoulé
        K-->>S: identités déjà chargées
    else rechargement
        K->>F: readLines
        alt fichier devenu inscriptible par un autre compte
            F-->>K: refus nommé
            K-->>S: IllegalArgumentException
            S-->>C: 503 AUTH_STORE_UNAVAILABLE
        else fichier protégé
            F-->>K: lignes
            K-->>S: identités rechargées
        end
    end
```

Le rechargement refusé ne garde pas l'ancien instantané comme repli : aucune identité n'est authentifiée tant que les droits ne
sont pas rétablis. Le refus du keystore n'existe qu'au démarrage, parce qu'il n'est lu qu'une fois.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Les tests de refus par bit de groupe s'exécutent sous POSIX ; sous Windows, `ForeignWriteAccess`
  accorde l'écriture à un groupe large (SID connu) par ACL et vérifie le même refus. Le cas POSIX n'est pas exercé sur
  l'exécution Windows.
- `[EXISTANT VÉRIFIÉ]` Un fichier rendu inscriptible sans que son contenu change continue d'authentifier les identités déjà
  chargées jusqu'à la revalidation suivante, bornée par `DEFAULT_REVALIDATION_INTERVAL`. R1 demande la vérification « at every
  reload », ce que le code fait ; la spec ne nomme pas ce délai.
- `[DÉCISION]` Une rupture au démarrage pour un fichier ou un keystore inscriptible par le groupe : documentée dans les
  notes de version et le guide du serveur d'équipe.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | A group-writable identity file at start | activité, séquence | tâches 2.1, 2.2 | [`RemoteIdentityFileStoreTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteIdentityFileStoreTest.java)`#anIdentityFileAnotherAccountCanWriteIsRefusedUnchanged` |
| R1 | An identity file that becomes group-writable while the server runs | séquence ; D2 | tâche 2.1 | [`MorpheusRemoteIdentitySnapshotCacheTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteIdentitySnapshotCacheTest.java)`#aReloadOfAFileAnotherAccountCanWriteAuthenticatesNoIdentityUntilItsPermissionsAreRestored` |
| R1 | An identity file written by the identity commands | — | — | `MorpheusRemoteIdentityFileTest`, `MorpheusRemoteIdentityLifecycleTest` |
| R1 | An identity path that is a symbolic link | activité | scénario ajouté sur un refus déjà énoncé par R1 | `RemoteIdentityFileStoreTest#aSymbolicAuthFileIsRefusedForReadingAndForWriting`, ignoré là où un lien symbolique ne peut pas être créé |
| R1 | An ACL that grants write to an untrusted principal | activité | tâche 1.1 | [`LocalWritePermissionHardenerTest`](../../../morpheus-application/src/test/java/com/morpheus/application/files/LocalWritePermissionHardenerTest.java)`#refusesAFileWhoseAclGrantsAWriteRightToABroadPrincipal` (Windows) |
| R1, R2 | Un fichier POSIX inscriptible par le groupe | — | tâche 1.1 | même classe : `#refusesAFileWritableByTheGroupAndLeavesItsModeUnchanged` (Linux, macOS) |
| R2 | A group-writable keystore | composants, séquence ; D1 | tâches 3.1, 3.2 | [`MorpheusRemoteHttpServerBootstrapContractTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteHttpServerBootstrapContractTest.java)`#aKeystoreAnotherAccountCanWriteIsRefusedBeforeItIsReadAndLeftUnchanged` |

## Sources

- [ADR-0105](../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) : modèle de menace.
- `SECURITY.md`, section « Remote server security » ; guide du serveur d'équipe, section « Fichier d'identités et
  keystore ».
