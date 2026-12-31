# Journal d'accès du serveur distant (`remote-access-journal`)

Spec de référence : [`openspec/specs/remote-access-journal/spec.md`](../../../openspec/specs/remote-access-journal/spec.md)
· Relevé du 2026-11-03 sur `836fffa5` ; preuves de R6 à R8 exécutées le 2026-11-04.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le serveur distant garde la trace de qui a été autorisé à faire quoi. L'audit du fichier d'identités dit ce qui
arrive aux identifiants ; ce journal dit à quoi ils servent. Les deux restent séparés.

- **Acteurs** : principal authentifié du serveur distant et son rôle (`READ`, `WRITE`, `ADMIN`) ; opérateur qui lit
  le journal ou le compteur de pertes.
- **Inclus** : contenu d'un enregistrement, requêtes consignées et non consignées, bornes et rotation, issue d'une
  écriture impossible.
- **Exclus** : l'audit du fichier d'identités ; le journal opérationnel ; le serveur local, qui n'a pas de principal.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Every authorized remote request SHALL leave a record that attributes it | instant, identifiant de requête, principal, rôle détenu et exigé, méthode, gabarit de route, statut | `[EXIGENCE]` |
| R2 | A refused authorization SHALL be recorded and a failed authentication SHALL NOT | 403 consigné avec son principal ; 401 jamais | `[EXIGENCE]` |
| R3 | A record SHALL carry no secret and no caller-chosen text | ni jeton, ni empreinte, ni paramètre de chemin, ni requête, ni en-tête, ni corps | `[EXIGENCE]` |
| R4 | The journal SHALL be bounded, private and separate from the identity file | fichier à part, borné en taille et en générations, privé dès qu'il existe ; un fichier trop ouvert est restreint à l'ouverture, ou l'ouverture refusée | `[EXIGENCE]` |
| R5 | A record that cannot be written SHALL have a decided outcome | appliquer la politique de l'ADR, compter la perte, ne pas continuer comme si l'enregistrement existait | `[EXIGENCE]`, précisée par `[DÉCISION]` SEC-0188 §6 |
| R6 | Une écriture est consignée avant d'être servie | `accepted` avant de servir une écriture ou une administration hors `GET`/`HEAD`, puis `completed` ; une lecture ne laisse que `completed` | `[EXIGENCE]` (archive `2026-11-05-state-what-the-http-boundary-already-does`), `[DÉCISION]` SEC-0188 §4 |
| R7 | Une écriture dont l'acceptation ne peut être consignée est refusée | 503 `ACCESS_JOURNAL_UNAVAILABLE` sans servir ; lecture servie ; compteur `remote.access.journal.lost` | `[EXIGENCE]` (idem), `[DÉCISION]` SEC-0188 §6 |
| R8 | Le serveur distant ne démarre pas sans son journal | refus commençant par `ACCESS_JOURNAL_UNAVAILABLE`, sans chemin | `[EXIGENCE]` (idem), `[DÉCISION]` SEC-0188 §6 |
| R9 | Un flot de lectures ne chasse pas l'enregistrement d'une écriture | les deux phases d'une écriture autorisée vont dans leur propre fichier, qui tourne à part ; un refus de rôle et une lecture vont dans l'autre | `[EXIGENCE]`, `[DÉCISION]` SEC-0188 §1 |
| R10 | Le risque de rotation du journal par un principal authentifié est écrit | `SECURITY.md` et le guide nomment les deux rétentions, ce qui les fait tourner et la collecte continue | `[EXIGENCE]`, `[DÉCISION]` SEC-0188 §7 |

## Comportement détaillé

Lu dans [`RemoteAccessJournal`](../../../morpheus-api/src/main/java/com/morpheus/api/remote/RemoteAccessJournal.java)
et `MorpheusRemoteHttpServer.serve` ; concordant avec
[SEC-0188](../../architecture/adr/SEC-0188-tracer-les-identites-et-les-acces-distants.md),
qui remplace SEC-0113.
`[EXISTANT VÉRIFIÉ]`

| Situation | Lignes écrites | Réponse |
|---|---|---|
| échec d'authentification (401), ou sémaphore d'authentification plein (429) | aucune | 401 `UNAUTHENTICATED` / 429 `AUTHENTICATION_BUSY` |
| fichier d'identités illisible ou refusé pendant l'authentification | aucune : aucun principal n'est établi | 503 `AUTH_STORE_UNAVAILABLE` |
| authentifié, route inconnue (404) ou méthode refusée (405) | aucune : la requête n'est pas autorisée | 404 / 405 avec `Allow` |
| rôle insuffisant | `completed` avec `status=403`, niveau `WARNING`, dans le fichier des lectures | 403 `FORBIDDEN` |
| lecture (route `READ`, ou `ADMIN` en `GET`/`HEAD`) | `completed` seulement, dans le fichier des lectures | réponse servie |
| écriture ou administration (`WRITE`, ou `ADMIN` hors `GET`/`HEAD`) | `accepted` avant d'être servie, puis `completed`, dans le fichier des écritures | réponse servie |
| écriture ou administration dont `accepted` ne s'écrit pas | `completed` avec `status=503` si l'écriture réussit alors | 503 `ACCESS_JOURNAL_UNAVAILABLE` ; compteur `remote.access.journal.lost` +1 |
| écriture acceptée au journal, puis refusée faute de place (`PRIVILEGED_CONCURRENCY_LIMIT`, `TOO_MANY_REQUESTS`) | `accepted`, puis `completed` avec `status=429`, dans le fichier des écritures | 429, rien n'est relayé |
| réponse jamais envoyée | `completed` avec `status=unsent` | — |
| un des deux fichiers, ou une de ses générations, impossible à ouvrir ou à rendre privé au démarrage | — | le serveur distant ne démarre pas (`IllegalStateException` qui commence par `ACCESS_JOURNAL_UNAVAILABLE`) |

Fichiers `RemoteAccessJournal.FILE_NAME` (lectures et refus de rôle) et `RemoteAccessJournal.WRITES_FILE_NAME` (écritures
et administration autorisées), à côté du fichier d'identités, une ligne JSON par enregistrement. Bornes, communes aux
deux et appliquées à chacun : `RemoteAccessJournal.MAX_FILE_BYTES` et `RemoteAccessJournal.KEPT_GENERATIONS` (constantes
du code, non recopiées). `RotatingOperationalLogFile` crée chaque fichier vide et privé par
`LocalWritePermissionHardener`, rotations comprises. À l'ouverture il restreint au compte les fichiers et les générations
déjà présents, sans toucher à leurs enregistrements ([vue d'activité](logs-directory-truth.md#comment-un-événement-arrive-t-il-dans-le-fichier-et-quand-tourne-t-il-)). Le choix du fichier se lit dans `RemoteAccessJournal` seul : il ne dépend ni de l'échange
HTTP ni d'un jeton, seulement du rôle détenu, du rôle exigé et de la méthode.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence | `sequenceDiagram` (UML) | Dans quel ordre la façade authentifie-t-elle, autorise-t-elle, consigne-t-elle et relaie-t-elle ? | API HTTP locale et distante | R1, R2, R5, R6, R7 | [ci-dessous](#séquence-de-la-façade-distante) |
| États | `stateDiagram-v2` (UML) | Quelles lignes une requête attribuée laisse-t-elle ? | API HTTP locale et distante | R1, R2, R6, R7, R9 | [ci-dessous](#quelles-lignes-une-requête-attribuée-laisse-t-elle-) |
| Composants | `flowchart` (composants, adaptation UML) | Qui écrit le journal, et dans quels fichiers ? | API HTTP locale et distante ; Socle applicatif ; Ingestion et publication (`files`) ; Gates et preuves | R3, R4, R8 | [ci-dessous](#qui-écrit-le-journal-et-dans-quels-fichiers-) |
| Classes | `classDiagram` (UML) | Que contient une requête attribuée ? | API HTTP locale et distante | R1, R3 | [ci-dessous](#que-contient-une-requête-attribuée-) |
| Activité | `flowchart` (activité, adaptation UML) | Dans quel fichier une ligne est-elle écrite ? | API HTTP locale et distante | R5, R6, R9 | [ci-dessous](#dans-quel-fichier-une-ligne-est-elle-écrite-) |

Non applicables : persistance au sens d'un schéma de tables (le journal est fait de fichiers JSON Lines, montrés par la vue des composants) ; paquets (tout est dans `com.morpheus.api.remote`) ; cas d'utilisation (la lecture du journal se fait hors du produit) ; déploiement (le mode serveur d'équipe est dans [arc42 §7.4](../../architecture/arc42/07-vue-deploiement.md#74-mode-serveur-déquipe)) ; contexte (aucun système externe ajouté).

### Séquence de la façade distante

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2, R5, R6, R7.

Question : dans quel ordre la façade authentifie, autorise, consigne et relaie une requête, et que reçoit le client à
chaque refus ? Lu dans `MorpheusRemoteHttpServer.serve` (simplifié : les sémaphores de requête et d'écriture, et les routes
`server/status` et `server/backups` servies par la façade elle-même, sont omis).

```mermaid
sequenceDiagram
    autonumber
    actor C as Client distant
    participant F as MorpheusRemoteHttpServer
    participant P as MorpheusRemoteRoutePolicy
    participant J as RemoteAccessJournal
    participant L as Serveur local (loopback)
    C->>F: requête HTTPS + Authorization Bearer
    F->>F: en-têtes de sécurité + X-Request-Id + HSTS
    alt sémaphore d'authentification plein
        F-->>C: 429 AUTHENTICATION_BUSY
    else jeton absent ou invalide
        F-->>C: 401 UNAUTHENTICATED + WWW-Authenticate
    else fichier d'identités illisible ou refusé
        F-->>C: 503 AUTH_STORE_UNAVAILABLE
    end
    Note over F,J: sans principal, aucun de ces refus n'est consigné
    F->>P: authorize(méthode, chemin brut)
    alt chemin ou méthode refusés
        P-->>F: RoutePolicyException (404 / 405)
        F-->>C: 404 ou 405 (+ Allow)
        Note over F,J: route non attribuée : aucun enregistrement
    end
    P-->>F: Authorization (gabarit, rôle requis)
    alt rôle détenu insuffisant
        F-->>C: 403 FORBIDDEN
    else route WRITE, ou ADMIN hors GET/HEAD
        F->>J: accepted(requête attribuée)
        alt enregistrement impossible
            J-->>F: false (compteur remote.access.journal.lost)
            F-->>C: 503 ACCESS_JOURNAL_UNAVAILABLE
        end
    end
    F->>L: relais de la requête (méthode préservée, sans Authorization)
    L-->>F: réponse amont bornée
    F-->>C: réponse relayée
    F->>F: exchange.close()
    F->>J: completed(statut) pour toute requête attribuée
```

Les alternatives terminent la requête (le diagramme ne montre pas le retour anticipé). L'issue s'écrit une seule
fois, dans le `finally` de `serve`, après la fermeture de l'échange. Exigences : R1, R2, R5 ; la séquence sert aussi
[`http-response-headers`](http-response-headers.md) (en-têtes posés avant toute décision) et
[`http-path-decoding`](http-path-decoding.md) (chemin brut lu par le parseur partagé).

### Quelles lignes une requête attribuée laisse-t-elle ?

Type : stateDiagram-v2 (UML) · Existant vérifié · Exigences R1, R2, R6, R7, R9. États d'une requête, du point de vue du
journal.

```mermaid
stateDiagram-v2
    [*] --> Attribuée: authentifiée et route autorisée
    Attribuée --> Refusée403: rôle insuffisant, fichier des lectures
    Attribuée --> Servie: lecture, fichier des lectures
    Attribuée --> Acceptée: écriture ou administration, ligne accepted écrite dans le fichier des écritures
    Attribuée --> Refusée503: ligne accepted impossible, perte comptée
    Acceptée --> Servie
    Acceptée --> Refusée429: aucune place libre, fichier des écritures
    Refusée403 --> Consignée
    Refusée503 --> Consignée
    Refusée429 --> Consignée
    Servie --> Consignée: ligne completed (statut ou unsent)
    Consignée --> [*]
```

Une requête non attribuée (401, 404, 405) n'entre pas dans ce diagramme : elle ne laisse aucune ligne (R2).
L'écriture de la ligne `completed` peut elle-même échouer : la perte est alors comptée et la réponse déjà envoyée
reste inchangée.

### Qui écrit le journal, et dans quels fichiers ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R3, R4, R8.

```mermaid
flowchart LR
    subgraph api["API HTTP locale et distante"]
        S["MorpheusRemoteHttpServer.serve"]
        P["MorpheusRemoteRoutePolicy.authorize"]
        J["RemoteAccessJournal"]
        I["MorpheusRemoteIdentityFile<br/>audit des identifiants"]
    end
    subgraph socle["Socle applicatif"]
        R["RotatingOperationalLogFile"]
        M["Compteur remote.access.journal.lost"]
    end
    subgraph fic["Ingestion et publication (files)"]
        H["LocalWritePermissionHardener"]
    end
    subgraph rep["Répertoire du fichier d'identités"]
        FR[("FILE_NAME<br/>lectures et refus de rôle")]
        FW[("WRITES_FILE_NAME<br/>écritures et administration")]
        FI[("fichier d'identités et son audit")]
    end
    G["RemoteAccessJournalArchitectureTest"]
    S -->|"gabarit et rôle requis"| P
    S -->|"accepted, completed"| J
    J --> R
    J -->|"perte"| M
    R -->|"crée privé, restreint à l'ouverture"| H
    R --> FR
    R --> FW
    I --> FI
    G -.->|"ni chemin, ni jeton"| J
```

Le journal et l'audit des identifiants sont deux écrivains sans lien : aucun n'écrit dans le fichier de l'autre. Le
constructeur du serveur ouvre les deux fichiers du journal ; si l'un ne s'ouvre pas, aucun serveur n'est rendu (R8).

### Que contient une requête attribuée ?

Type : classDiagram (UML) · Existant vérifié · Exigences R1, R3.

```mermaid
classDiagram
    class RemoteAccessJournal {
        +String FILE_NAME$
        +String WRITES_FILE_NAME$
        +accepted(Request) boolean
        +completed(Request, int status) void
    }
    class Request {
        <<record>>
        String requestId
        String principal
        MorpheusRemoteRole held
        MorpheusRemoteRole required
        String method
        String template
    }
    class MorpheusRemoteRole {
        <<enumeration>>
        READ
        WRITE
        ADMIN
        +allows(MorpheusRemoteRole) boolean
    }
    RemoteAccessJournal ..> Request : consigne
    Request --> "2" MorpheusRemoteRole : détenu et exigé
```

Le record n'a ni chemin, ni jeton, ni en-tête : ce qu'il ne porte pas ne peut pas être écrit (R3). `template` est le gabarit de
la route lu dans l'autorisation, jamais le chemin reçu. L'instant et la phase sont ajoutés par le journal, le statut par
`completed`.

### Dans quel fichier une ligne est-elle écrite ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R5, R6, R9.

```mermaid
flowchart TD
    A["Ligne à écrire"] --> B{"Route WRITE, ou ADMIN<br/>hors GET et HEAD ?"}
    B -- non --> R["Fichier des lectures"]
    B -- oui --> C{"Le rôle détenu<br/>autorise-t-il la route ?"}
    C -- non --> R
    C -- oui --> W["Fichier des écritures"]
    R --> E{"Écriture réussie ?"}
    W --> E
    E -- oui --> OK["Ligne consignée,<br/>rotation propre à ce fichier"]
    E -- non --> L["Compteur de pertes +1"]
    L --> P{"Phase accepted ?"}
    P -- oui --> X["503 ACCESS_JOURNAL_UNAVAILABLE"]
    P -- non --> S["Réponse déjà envoyée, inchangée"]
```

Un refus de rôle va dans le fichier des lectures : un principal `READ` ne peut donc pas remplir celui des écritures en
essayant d'écrire. Les deux fichiers ont les mêmes bornes, appliquées séparément.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` R5 renvoie à « the policy the decision record states » sans la nommer ; R6 à R8 l'énoncent
  (SEC-0188 §4 et §6) sans modifier R5. Deux exigences parlent du même sujet, l'une générale, l'autre précise.
- `[EXISTANT VÉRIFIÉ]` Le scénario de R6 « enregistre un projet » : la preuve HTTP envoie `POST /api/v1/projects`
  avec un corps `{}`, que le serveur local refuse en 400 ; les lignes `accepted` puis `completed` sont écrites
  quand même, ce qui est la propriété énoncée. Pas un écart de comportement.
- `[PROPOSITION]` Preuves partielles de R7 : le test HTTP n'asserte ni le compteur `remote.access.journal.lost` ni
  l'absence de relais vers le serveur local (le compteur est asserté au niveau du journal). La consultation d'une route
  `ADMIN` par `GET` comme lecture n'a qu'une preuve indirecte (`RemoteAccessJournal.accepted` rend `true` sans écrire).
- `[EXISTANT VÉRIFIÉ]` R8 : l'ouverture se fait dans le constructeur du serveur distant. Un test du serveur entier
  n'est pas écrit. Preuve : refus au niveau du journal, pour un répertoire inutilisable, un répertoire ou un lien au nom
  d'un fichier, et épingle textuelle du câblage (décision du 2026-11-04, `design.md` du changement).
- `[EXISTANT VÉRIFIÉ]` R4, « A journal that cannot be restricted » : aucun test ne crée un fichier d'un autre compte, ce qui
  demande un second compte. Un répertoire et un lien au nom du journal prouvent le même refus ; le critère qui
  écarte un propriétaire étranger est prouvé dans `LocalWritePermissionOwnerTrustTest`.
- `[EXISTANT VÉRIFIÉ]` Un descripteur qu'un autre compte a ouvert avant la restriction d'un journal trop ouvert lit ce fichier
  jusqu'à sa rotation.
- `[EXISTANT VÉRIFIÉ]` Une écriture refusée faute de place laisse `accepted` puis `completed` (429) dans le fichier des
  écritures : la ligne `accepted` précède les sémaphores. Elle dit que la requête était autorisée, pas qu'elle a été servie ;
  seule la ligne `completed` porte l'issue. Aucun scénario ne le dit.
- `[EXISTANT VÉRIFIÉ]` Un `503 AUTH_STORE_UNAVAILABLE` ne laisse aucune ligne, comme un 401. R2 ne nomme que l'échec
  d'authentification.
- `[QUESTION]` La spec ne dit pas qu'une requête authentifiée vers une route inconnue (404) ou avec une méthode
  refusée (405) n'est pas consignée ; SEC-0188 §3 le décide, et `RemoteAccessJournalHttpTest` le vérifie pour le 404
  (aucune ligne après `GET /api/v1/nowhere` d'un lecteur authentifié). Faut-il l'écrire en exigence ?

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A write is attributed | séquence, états | archive `2026-10-16-record-who-acted-on-the-remote-server` | [`RemoteAccessJournalHttpTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteAccessJournalHttpTest.java)`#anAuthorizedRequestIsAttributedARefusedOneTooAndAnUnauthenticatedOneLeavesNothing` |
| R1 | The request identifier joins the two sides | séquence | idem | même test |
| R2 | A reader who tries to write is recorded | états | idem | même test |
| R2 | An unauthenticated caller cannot fill the journal | séquence | idem | même test |
| R3 | The template, not the path | classes | idem | [`RemoteAccessJournalArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m26/RemoteAccessJournalArchitectureTest.java)`#aRecordIsBuiltFromTheRouteTemplateAndNeverFromThePath` |
| R3 | No token in any form | classes | idem | [`RemoteAccessJournalTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteAccessJournalTest.java)`#aPrincipalNamedLikeASecretIsRedactedLikeAnyOtherValue` ; `RemoteAccessJournalArchitectureTest` |
| R4 | Rotation at the bound | composants | idem | `RemoteAccessJournalTest#theJournalIsRotatedAtItsBoundAndKeepsNoMoreThanItsGenerations` |
| R4 | A rotation in a directory other accounts can traverse | composants | `2026-12-29-create-every-state-and-journal-file-private` | création observée, avant tout enregistrement : [`LocalWritePermissionHardenerTest`](../../../morpheus-application/src/test/java/com/morpheus/application/files/LocalWritePermissionHardenerTest.java)`#createsAPrivateFileWithItsFinalPosixPermissionsInADirectoryOthersCanTraverse` (Linux, macOS) et `#createsAPrivateFileThatInheritsNoReadRightFromItsDirectory` (Windows) ; emploi par le journal : `StateFileCreationArchitectureTest` ; état final : `RemoteAccessJournalTest#aRotationInADirectoryOthersCanTraverseLeavesOnlyPrivateFiles` |
| R4 | A journal restored with wider permissions | composants | idem | `RemoteAccessJournalTest#theFilesOfAJournalFoundReadableByOthersAreRestrictedAtTheOpeningAndKeepTheirRecords` |
| R4 | A journal that cannot be restricted | composants | idem | `RemoteAccessJournalTest#aDirectoryOrALinkAtTheNameOfAJournalFileRefusesTheOpeningWithoutALocation` ; fichier d'un autre compte : **preuve partielle** (critère de propriétaire, `LocalWritePermissionOwnerTrustTest`) |
| R5 | The loss is visible | séquence, états | archive `2026-10-16-record-who-acted-on-the-remote-server` | `RemoteAccessJournalTest#aRecordThatCannotBeWrittenIsCountedRefusesAWriteAndLetsAReadThrough` ; `RemoteAccessJournalHttpTest#whenTheJournalCannotBeWrittenAWriteIsRefusedByNameAndAReadIsStillServed` |
| — | (issue écrite une fois, dans le `finally`) | séquence | idem | `RemoteAccessJournalArchitectureTest#theOutcomeIsRecordedOnceInTheFinallyOfServeAndTheAcceptanceBeforeAnythingIsServed` |
| — | (journal impossible à ouvrir) | tableau ci-dessus | — | `RemoteAccessJournalTest#aJournalThatCannotBeOpenedIsARefusalThatNamesNoLocation` |
| R6 | Une écriture laisse deux enregistrements | séquence, états | archive `2026-11-05-state-what-the-http-boundary-already-does` | `RemoteAccessJournalTest#aReadLeavesOneRecordAndAWriteOrAnAdministrationTwo` ; `RemoteAccessJournalHttpTest#anAuthorizedRequestIsAttributedARefusedOneTooAndAnUnauthenticatedOneLeavesNothing` |
| R6 | Une lecture laisse un seul enregistrement | séquence, états | idem | mêmes tests |
| R6 | La consultation d'une route d'administration est une lecture | états | idem | `RemoteAccessJournalTest#aRecordThatCannotBeWrittenIsCountedRefusesAWriteAndLetsAReadThrough` (`GET` `ADMIN` accepté sans écriture) : **preuve indirecte** |
| R7 | Une écriture n'est pas servie sans son enregistrement | séquence, états | idem | `RemoteAccessJournalHttpTest#whenTheJournalCannotBeWrittenAWriteIsRefusedByNameAndAReadIsStillServed` ; compteur et non-relais : **preuve partielle** (compteur asserté au niveau du journal, relais non asserté) |
| R7 | Une lecture reste servie | séquence | idem | même test HTTP ; compteur : `RemoteAccessJournalTest#aRecordThatCannotBeWrittenIsCountedRefusesAWriteAndLetsAReadThrough` |
| R8 | Un répertoire inutilisable empêche le démarrage | composants, tableau ci-dessus | idem | `RemoteAccessJournalTest#aJournalThatCannotBeOpenedIsARefusalThatNamesNoLocation` (niveau journal) ; câblage : [`RemoteAccessJournalArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m26/RemoteAccessJournalArchitectureTest.java)`#theRemoteServerOpensItsJournalBesideTheIdentityFileWhenItIsConstructed` ; pas de test du serveur entier (décision 2.2) |
| R9 | Des lectures en masse après une écriture | séquence, états | archive `2026-12-15-keep-the-access-journal-attribution-from-being-rotated-away` | `RemoteAccessJournalTest#aFloodOfReadsDoesNotRotateAWayAWriteRecord` ; à travers un serveur : `RemoteAccessJournalHttpTest#anAuthorizedRequestIsAttributedARefusedOneTooAndAnUnauthenticatedOneLeavesNothing` (un refus de rôle n'entre pas dans le fichier des écritures) |
| R9 | La rétention des écritures reste bornée | activité, composants | idem | `RemoteAccessJournalTest#theWriteRetentionRotatesWithinItsBound` ; fichier des écritures inécrivable : `RemoteAccessJournalTest#aWriteFileThatCannotBeWrittenRefusesTheWriteAndLeavesTheReadsRecorded` |
| R10 | L'opérateur lit la politique de sécurité | — | idem | relecture de `SECURITY.md` et du guide ; règle Archgate de SEC-0188 (`operator-guide-names-both-journal-files`) ; `UserDocumentationSpeaksOfTheInstalledProductTest` |

## Sources

- Décision : [SEC-0188](../../architecture/adr/SEC-0188-tracer-les-identites-et-les-acces-distants.md)
  (remplace [SEC-0113](../../project/history/adr/0113-the-remote-server-records-who-was-authorized-to-do-what.md), archivée).
- Règle de sécurité du dépôt : `.claude/rules/security.md`, section « Journal d'accès ».
- Pages développeur : [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md) ; utilisateur :
  [`../../user/TEAM_REMOTE_SERVER.md`](../../user/TEAM_REMOTE_SERVER.md).
