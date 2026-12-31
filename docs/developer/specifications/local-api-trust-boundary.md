# Frontière de confiance de l'API locale (`local-api-trust-boundary`)

Spec de référence : [`openspec/specs/local-api-trust-boundary/spec.md`](../../../openspec/specs/local-api-trust-boundary/spec.md)
· décision : [ADR-0171](../../architecture/adr/SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md) (acceptée) ;
modèle de menace : [ADR-0065](../../architecture/adr/ARCH-0065-jdk-httpserver-local-api.md) et
[ADR-0105](../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md), non modifiés
· Archives : `2026-12-15-decide-who-the-local-api-trusts`,
`2026-12-23-create-the-local-capability-file-private-from-its-creation`.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

La base de données est durcie contre les autres comptes de l'hôte ; l'API locale écoutait pourtant tout processus qui
atteint la boucle locale. Cette capacité dit qui l'API locale sert, comment elle le distingue des autres comptes, et ce
que l'opérateur en lit.

- **Acteurs** : le compte qui exécute `morpheus api` ; ses clients locaux ; un autre compte de l'hôte, non fiable.
- **Inclus** : la capacité par processus, son fichier, le refus nommé, les sondes ouvertes, l'écrit.
- **Exclus** : le serveur remote et son saut loopback privé (`MorpheusInternalCapability` à son propre usage, en-tête
  `X-Morpheus-Internal-Capability`, refus `INTERNAL_AUTH_REQUIRED`) ; un processus du même compte ; un administrateur.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The trust boundary of the local API is stated to the operator | `SECURITY.md` et le guide de `morpheus api` disent quels comptes l'API sert et le lien avec la protection de la base | `[EXIGENCE]` |
| R2 | The local API refuses a request that does not carry the local capability | refus nommé avant tout routage, base inchangée ; capacité écrite dans un fichier du répertoire de données lisible par le seul compte, renouvelée à chaque démarrage | `[EXIGENCE]` |
| R3 | The capability file is never open to another account, not even while it is created | accès réservé au propriétaire dès que le fichier existe ; démarrage refusé si c'est impossible | `[EXIGENCE]` |

## Comportement détaillé

- `[DÉCISION]` `MorpheusHttpServer.startForLocalClients` est le seul point d'entrée de `morpheus api` ; les surcharges
  `start` sans fichier de capacité servent tout processus et appartiennent à un intégrateur ou à un test.
- `[DÉCISION]` `MorpheusLocalHttpServerBootstrap` tire une `MorpheusInternalCapability` « clients locaux » (32 octets,
  en-tête `X-Morpheus-Local-Capability`, refus `401 LOCAL_CAPABILITY_REQUIRED`), publie son fichier par
  `LocalApiCapabilityFile` (répertoire vérifié, fichier créé vide et privé, vérifié par `requireWriteProtectedFile`,
  puis rempli) et enveloppe le serveur par `CapabilityProtectedHttpServer`, sous `LoopbackRequestProtectedHttpServer`. Le
  fichier est retiré à l'arrêt et si le démarrage échoue après sa publication (`StartupOwnership`), seulement s'il porte
  encore le jeton de ce serveur.
- `[DÉCISION]` Deux serveurs peuvent partager un répertoire de données (le bail de la base est partagé) : le dernier
  démarré remplace le fichier, et l'arrêt de l'autre ne le retire pas. Les clients du premier n'ont alors plus de fichier
  à lire ; un répertoire de données par serveur l'évite.
- `[DÉCISION]` `LocalWritePermissionHardener.createPrivateFile` donne au fichier ses droits définitifs dans l'appel qui
  le crée : `rw-------` sous POSIX, une ACL qui ne nomme que le compte d'exécution sous Windows. Il relit ces droits et
  refuse le fichier s'ils sont plus larges : un système de fichiers peut les accepter sans les appliquer. Ils se contrôlent
  à l'ouverture : un fichier restreint après sa création laisserait lire le jeton par un descripteur ouvert avant.
- `[DÉCISION]` Sous Windows, l'accès reste au compte d'exécution même quand un autre principal de confiance possède le
  fichier : un processus élevé crée des fichiers que possède le groupe Administrators, inactif pour les clients non
  élevés du même compte. `hardenFile` et `hardenDirectory`, qui servent aussi à la base, donnent
  l'accès au même compte.
- `[DÉCISION]` Le compte d'exécution est cherché sous Windows par son nom qualifié (`USERDOMAIN\user.name`), puis par son
  nom seul si aucun compte ne répond : un nom seul désigne d'abord un compte local homonyme. Le même compte décide de la
  confiance envers le propriétaire de la base. `ProcessHandle`, qui rend aussi le nom qualifié, est refusé à
  l'application (ADR-0150). Un compte résolu par erreur n'obtient pas le jeton : le serveur ne peut plus écrire dans son
  propre fichier, et ne démarre pas.
- `[DÉCISION]` Un répertoire de données que d'autres comptes peuvent parcourir est accepté, s'ils ne peuvent pas y
  écrire : ils voient que le fichier existe, sans pouvoir l'ouvrir.
- `[DÉCISION]` `GET health` et `GET readiness` seuls répondent sans capacité : le chemin brut est lu par
  `MorpheusHttpPathParser.api()`, jamais par `getRequestURI().getPath()`, donc un chemin encodé ou remonté ne devient pas
  une sonde. `metrics`, `version` et la racine demandent la capacité.
- `[DÉCISION]` Un serveur qui ne peut écrire ou durcir le fichier ne démarre pas (`IllegalStateException`, message
  `LocalApiCapabilityFile.REFUSAL`) : un serveur ouvert faute de fichier serait un repli silencieux.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence (requête) | `sequenceDiagram` (UML) | Où le refus intervient-il, par rapport aux défenses existantes ? | API HTTP locale et distante | R2 | [ci-dessous](#où-le-refus-intervient-il-par-rapport-aux-défenses-existantes-) |
| Séquence (fichier) | `sequenceDiagram` (UML) | Quand un autre compte peut-il ouvrir le fichier de capacité ? | API HTTP locale et distante ; Ingestion et publication (`files`) | R3 | [ci-dessous](#quand-un-autre-compte-peut-il-ouvrir-le-fichier-de-capacité-) |
| Composants | `flowchart` (composants, adaptation UML) | Quelles classes publient et vérifient la capacité ? | CLI et câblage ; API HTTP locale et distante ; Ingestion et publication (`files`) ; Gates et preuves | R2, R3 | [ci-dessous](#quelles-classes-publient-et-vérifient-la-capacité-) |
| États | `stateDiagram-v2` (UML) | Quels états le fichier de capacité traverse-t-il ? | API HTTP locale et distante | R2, R3 | [ci-dessous](#quels-états-le-fichier-de-capacité-traverse-t-il-) |
| Déploiement | `flowchart` (déploiement, adaptation UML) | Quels comptes de l'hôte atteignent quoi ? | API HTTP locale et distante | R1, R2, R3 | [ci-dessous](#quels-comptes-de-lhôte-atteignent-quoi-) |

Non applicables : activité (les décisions sont celles des deux séquences) ; classes (la capacité est un jeton et un nom d'en-tête, sans type du domaine) ; persistance (aucune table : le fichier est décrit par ses états) ; paquets (les classes sont dans `com.morpheus.api.local`, l'ordre des paquets relève d'ADR-0155) ; cas d'utilisation (un seul geste de l'opérateur, lancer `morpheus api`) ; contexte (aucun système externe).

### Où le refus intervient-il, par rapport aux défenses existantes ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R2.

```mermaid
sequenceDiagram
    participant C as Client local
    participant L as LoopbackRequestProtectedHttpServer
    participant K as CapabilityProtectedHttpServer
    participant R as Routeur / service
    C->>L: requête 127.0.0.1
    alt Host / Origin / Sec-Fetch-Site refusés
        L-->>C: refus d'origine
    else en-têtes acceptés
        L->>K: requête
        alt GET health ou GET readiness
            K->>R: servie sans capacité
        else capacité absente ou fausse
            K-->>C: 401 LOCAL_CAPABILITY_REQUIRED, base inchangée
        else capacité valide
            K->>R: servie
        end
    end
```

`LoopbackRequestProtectedHttpServer` enveloppe le serveur du JDK, et `CapabilityProtectedHttpServer` l'enveloppe à son tour :
le contrôle d'origine s'exécute donc le premier. Une requête refusée n'atteint ni un travailleur de base de données ni un
routeur. La capacité est comparée par `MessageDigest.isEqual`, et une seule valeur d'en-tête est admise.

### Quand un autre compte peut-il ouvrir le fichier de capacité ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R3.

```mermaid
sequenceDiagram
    participant S as LocalApiCapabilityFile
    participant F as Fichier local-api-capability
    participant A as Autre compte
    alt création privée possible
        S->>F: création vide avec les droits définitifs
        A--xF: ouverture refusée
        S->>F: vérification, puis écriture du jeton
        A--xF: ouverture refusée
    else création privée impossible
        S--xS: refus de démarrer, aucun fichier laissé
    end
```

Aucun état du fichier n'admet l'ouverture par un autre compte (R3).

### Quelles classes publient et vérifient la capacité ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R2, R3.

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        MM["MorpheusMain<br/>morpheus api"]
    end
    subgraph api["API HTTP locale et distante"]
        HS["MorpheusHttpServer.startForLocalClients"]
        BO["MorpheusLocalHttpServerBootstrap"]
        IC["MorpheusInternalCapability<br/>generateForLocalClients"]
        CF["LocalApiCapabilityFile"]
        LO["LoopbackRequestProtectedHttpServer"]
        CP["CapabilityProtectedHttpServer"]
    end
    subgraph fic["Ingestion et publication (files)"]
        PH["LocalWritePermissionHardener"]
    end
    FI[("local-api-capability")]
    G["LocalApiTrustBoundaryArchitectureTest"]
    MM --> HS --> BO
    BO --> IC
    BO --> CF
    BO --> CP
    CP -->|"enveloppe"| LO
    CP -->|"protect"| IC
    CF --> PH
    PH -->|"crée privé, vérifie"| FI
    CF -->|"écrit, retire"| FI
    G -.->|"interdit une surcharge sans capacité"| MM
```

Aucun port n'est en jeu : la garde est propre à l'adaptateur HTTP et `morpheus-application` ne lui prête que le contrôle des
droits. `MorpheusInternalCapability` sert aussi le saut privé de la façade distante, avec un autre en-tête et sans fichier.

### Quels états le fichier de capacité traverse-t-il ?

Type : stateDiagram-v2 (UML) · Existant vérifié · Exigences R2, R3.

```mermaid
stateDiagram-v2
    [*] --> Absent
    Absent --> Vide: createPrivateFile, droits définitifs
    Vide --> Publié: requireWriteProtectedFile puis écriture du jeton
    Vide --> Absent: droits trop larges ou erreur, démarrage refusé
    Publié --> Absent: arrêt du serveur ou échec du démarrage, jeton encore le sien
    Publié --> Remplacé: un autre serveur démarre sur le même répertoire
    Remplacé --> Remplacé: arrêt du premier serveur, fichier laissé
    Publié --> Orphelin: processus tué
    Orphelin --> Absent: démarrage suivant, deleteIfExists
```

Un démarrage supprime toujours le fichier trouvé avant de créer le sien : un jeton n'est jamais réutilisé. Un fichier orphelin
porte le jeton d'un processus qui ne sert plus. `Remplacé` se lit du point de vue du premier serveur : le fichier porte le jeton
du second, et `retire` le laisse en place.

### Quels comptes de l'hôte atteignent quoi ?

Type : flowchart (déploiement, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    subgraph hote["Hôte"]
        subgraph compte["Compte qui exécute MORPHEUS"]
            P["Processus morpheus api"]
            CL["Client du même compte"]
        end
        subgraph autre["Autre compte, non fiable"]
            X["Processus d'un autre compte"]
        end
        subgraph data["Répertoire de données"]
            F[("local-api-capability<br/>propriétaire seul")]
            DB[("Base SQLite")]
        end
    end
    P -->|"publie"| F
    P --> DB
    CL -->|"lit le jeton"| F
    CL -->|"boucle locale, avec capacité : servi"| P
    X -->|"boucle locale, sans capacité : 401"| P
    X -.->|"ouverture refusée"| F
```

La boucle locale n'identifie pas un compte ; la lecture du fichier le fait. L'autre compte peut encore joindre `health` et
`readiness`, seules routes servies sans capacité. Un administrateur de l'hôte et un processus du même compte restent de
confiance.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Les refus de capacité ne sont pas comptés dans les métriques du serveur local : la conception les
  prévoyait, le produit livré ne les compte pas. `[QUESTION]` Un compteur de refus vaut-il un nouveau champ des
  métriques publiques ?
- `[EXISTANT VÉRIFIÉ]` Le texte d'aide de `morpheus api` ne mentionne pas la capacité : l'aide est servie par une
  transcription épinglée ; la frontière est écrite dans le guide.
- `[EXISTANT VÉRIFIÉ]` Les surcharges `start` sans capacité subsistent pour les tests et l'intégration ; un test
  d'architecture sur le texte de `MorpheusMain` interdit à `morpheus api` d'en appeler une
  (`LocalApiTrustBoundaryArchitectureTest`).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | The operator reads the security policy | déploiement ; D2 | tâche 4.1 | relecture ; `SECURITY.md` section « Local API », guide `morpheus api` |
| R2 | A request from another account without the capability | diagramme ci-dessus | tâches 2.1, 3.1 | [`MorpheusLocalApiCapabilityIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusLocalApiCapabilityIntegrationTest.java)`#aRequestWithoutTheCapabilityChangesNothing` |
| R2 | A request from the operator's client with the capability | diagramme ci-dessus | tâche 3.1 | même classe : `#aRequestWithTheCapabilityIsServed` |
| R2 | The capability file is private and renewed | composants, états ; D1 | tâche 3.2 | même classe : `#theCapabilityFileIsPrivateAndRenewedAtEveryStart`, `#aServerThatCannotPublishItsCapabilityDoesNotStart` |
| R2 | The probes stay reachable | diagramme ci-dessus | tâche 3.1 | même classe : `#theProbesAnswerWithoutTheCapability` |
| R3 | Un répertoire de données existant que les autres comptes peuvent traverser | second diagramme | tâches 1.2, 2.1 | [`LocalWritePermissionHardenerTest`](../../../morpheus-application/src/test/java/com/morpheus/application/files/LocalWritePermissionHardenerTest.java)`#createsAPrivateFileWithItsFinalPosixPermissionsInADirectoryOthersCanTraverse` (Linux, macOS) |
| R3 | Un répertoire de données Windows dont les droits hérités ouvrent la lecture | second diagramme | tâches 1.3, 2.1 | même classe : `#createsAPrivateFileThatInheritsNoReadRightFromItsDirectory` (Windows) |
| R3 | Le fichier ne peut pas être créé privé | second diagramme | tâche 2.2 | `LocalWritePermissionHardenerTest#refusesAPrivateFileThatComesOutReadableByOtherAccounts`, `MorpheusLocalApiCapabilityIntegrationTest#aServerRefusedForItsDataDirectoryLeavesNoCapabilityFileBehind` (Linux, macOS) |
| R2 | (arrêt d'un serveur qui partage son répertoire de données) | états | — | même classe : `#stoppingAServerLeavesTheCapabilityOfTheOneThatReplacedItsFile` |
| R2 | (serveur élevé, client non élevé du même compte) | comportement détaillé | — | `LocalWritePermissionHardenerTest#aPrivateFileStaysOpenToTheRuntimeAccountWhenAnotherTrustedPrincipalOwnsIt` (Windows) |
| R3 | (compte de domaine et compte local de même nom) | déploiement | — | [`LocalWritePermissionPrincipalIdentityTest`](../../../morpheus-application/src/test/java/com/morpheus/application/files/LocalWritePermissionPrincipalIdentityTest.java)`#theRuntimeAccountOfADomainIsNotTheLocalAccountOfTheSameName` |

## Sources

- [ADR-0171](../../architecture/adr/SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md), `SECURITY.md`,
  [`../API.md`](../API.md), [OpenAPI](../reference/openapi/morpheus-v1.yaml).
