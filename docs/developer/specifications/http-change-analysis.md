# Analyse d'un changement servie en HTTP (`http-change-analysis`)

Contrat : [`openspec/specs/http-change-analysis/spec.md`](../../../openspec/specs/http-change-analysis/spec.md) · Changement `2026-12-30-serve-change-analysis-over-http` · Relevé du 2026-12-30.

## Objet et périmètre

Ce qu'un client HTTP lit de l'impact d'un changement en cours, qui peut le demander au serveur distant, et ce que chaque refus dit.

- **Acteurs** : un client HTTP local ; un client distant WRITE ou ADMIN ; un client distant READ, refusé.
- **Inclus** : `GET /api/v1/projects/{projectId}/changes/{changeId}/analysis?depth=`, sur le serveur local et la façade distante.
- **Exclus** : le calcul de l'analyse ([`CHANGE_ANALYSIS.md`](../CHANGE_ANALYSIS.md)) ; l'outil MCP
  ([`mcp-quality-and-analysis`](mcp-quality-and-analysis.md)) ; une analyse asynchrone, mise en cache ou persistée ; un workspace, un provider ou
  une révision donnés par l'appelant.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP | même assembleur, même vue ; `depth` de 1 à 20, 2 par défaut ; tout autre paramètre est refusé | `[EXIGENCE]` |
| R2 | La route d'analyse ne publie rien et ne divulgue aucun emplacement | aucune ligne modifiée ; racines autorisées contrôlées avant la lecture ; sources relatives | `[EXIGENCE]` |
| R3 | L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire | plafond privilégié, échéance de 300 s, borne de réponse ; aucune valeur propre à la route | `[EXIGENCE]` |
| R4 | Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide | 400, 404 ou 409 ; jamais un contenu partiel | `[EXIGENCE]` |

## Comportement détaillé

- **Réponse (R1)** `[EXISTANT VÉRIFIÉ]` : `data` porte la vue compacte de `CompactChangeAnalysisViewService`, avec sa version de schéma et
  `operation` à `analyze_change`. Le contrat la décrit par un schéma fermé, `ChangeAnalysis`, dans
  [`morpheus-v1.yaml`](../reference/openapi/morpheus-v1.yaml). Une valeur absente y est `null`.
- **Identités (R1)** `[EXISTANT VÉRIFIÉ]` : une exigence que la base ne connaît pas reçoit une identité propre à l'appel ; sa clé la désigne. Un
  changement jamais synchronisé n'a donc aucune identité qu'un appelant puisse nommer.
- **Preuves (R1)** `[EXISTANT VÉRIFIÉ]` : `evidenceId` suit la même règle. Une preuve que la base connaît garde son identité d'un appel et d'une
  surface à l'autre ; celle d'un texte ajouté depuis la dernière synchronisation en reçoit une propre à l'appel. Deux analyses se comparent donc aux
  identités près des entités que la base ne connaît pas.
- **Lecture seule (R2)** `[EXISTANT VÉRIFIÉ]` : `WorkspaceChangeAnalysis` lit le workspace sans son archive
  ([`current-workspace-read`](current-workspace-read.md)), et aucune transaction d'écriture n'est ouverte.
- **Répertoire (R2)** `[EXISTANT VÉRIFIÉ]` : `ApiProjectWorkspace` le résout et lui applique les racines autorisées, comme pour `sync`
  ([`registered-workspace-resolution`](registered-workspace-resolution.md)). Aucun paramètre ne désigne un chemin.
- **Rôle (R3)** `[DÉCISION]` mainteneur, 2026-12-27 : WRITE, pour trois faits. La route montre des fichiers non publiés, elle coûte la lecture
  d'un workspace, et ce rôle porte le plafond privilégié et l'échéance des écritures. La méthode reste `GET`.
- **Échéance (R3)** `[EXISTANT VÉRIFIÉ]` : la façade rend `504 UPSTREAM_WRITE_TIMEOUT`, dont le texte invite à vérifier un effet. Une analyse n'en
  a aucun : la requête se rejoue sans risque. Le serveur local finit le calcul commencé.
- **Trace (R3)** `[EXISTANT VÉRIFIÉ]` : le journal d'accès classe la requête parmi les écritures. Sans sa ligne `accepted`, elle est refusée
  ([`remote-access-journal`](remote-access-journal.md)).

### Refus (R3, R4)

| Situation | Statut et code | Texte |
|---|---|---|
| identité ou `depth` invalide, paramètre inconnu | `400 BAD_REQUEST` | l'entrée fautive ; rien n'est lu |
| capacité locale ou jeton absent | `401` | texte commun |
| rôle READ | `403 FORBIDDEN` | rien n'est lu |
| projet inconnu | `404 NOT_FOUND` | `project not found: <id>` |
| provider non embarqué | `409 STATE_CONFLICT` | le provider du projet et ceux du serveur |
| projet jamais synchronisé | `409 STATE_CONFLICT` | `project has no ACTIVE snapshot: <id>` ; le workspace n'est pas lu |
| workspace hors des racines autorisées, ou atteint par un lien | `400 BAD_REQUEST` | celui de `sync`, le même que le répertoire existe ou non |
| workspace disparu | `409 STATE_CONFLICT` | `project workspace is no longer a directory: <id>` |
| lecture incomplète | `409 STATE_CONFLICT` | catégories non lues et fichiers relatifs ; `IncompleteProjectReadException` si ce texte dépasse 512 caractères |
| changement absent du workspace, ou archivé | `404 NOT_FOUND` | `change not found in the workspace: <id>` |
| exigence écrite sous deux sections du changement, par exemple `ADDED` et `MODIFIED` | `409 STATE_CONFLICT` | `change <id> has more than one delta for the requirement <clé> (ADDED, MODIFIED); write one` |
| autre méthode | `405 METHOD_NOT_ALLOWED` | `Allow: GET` |
| exécutants de base tous pris pendant `DatabaseCallWorkers.ADMISSION_WAIT` | `429 LOCAL_SERVER_BUSY` | réessayer ; une lecture READ reçoit le même refus |
| autant de requêtes privilégiées en cours que le plafond en admet | `429 PRIVILEGED_CONCURRENCY_LIMIT` | réessayer ; une lecture READ est servie tant qu'un exécutant de base est libre |
| autant de requêtes en cours que la façade en admet, tous rôles confondus | `429 TOO_MANY_REQUESTS` | réessayer ; une lecture READ reçoit le même refus |
| journal d'accès indisponible | `503 ACCESS_JOURNAL_UNAVAILABLE` | la requête n'est pas relayée |
| réponse au-delà de la borne de la façade | `502 UPSTREAM_RESPONSE_TOO_LARGE` | refusée entière, jamais tronquée |
| échéance de la façade | `504 UPSTREAM_WRITE_TIMEOUT` | celui du rôle WRITE |
| réponse calculée, mais aucun créneau de réponse libre avant cette échéance | `504 RESPONSE_BUDGET_WRITE_TIMEOUT` | la réponse n'est pas relayée ; la requête se rejoue sans risque |

Les refus que la façade rend à toute requête ne sont pas répétés ici : `429 AUTHENTICATION_BUSY` et `503 AUTH_STORE_UNAVAILABLE` sont dans
[`remote-access-journal`](remote-access-journal.md), `502 UPSTREAM_LENGTH_REQUIRED` et `503 UPSTREAM_INTERRUPTED` dans
[`remote-proxy-upstream-bounds`](remote-proxy-upstream-bounds.md).

`[EXISTANT VÉRIFIÉ]` Tout texte relayé passe par `ServerLocationDisclosure.relayableText` : au-delà de `MAX_RELAYED_LENGTH`, ou s'il nomme un
emplacement du serveur, il est remplacé par le nom de l'exception. Le statut et le code ne changent pas. Une lecture incomplète qui cite
plusieurs fichiers peut donc n'en nommer aucun en HTTP ; `analyze-change`, sur le poste, les nomme.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Que réutilise la route, et qu'ajoute-t-elle ? | API HTTP locale et distante ; Requêtes et analyse ; Socle applicatif | R1, R2 | [ci-dessous](#que-réutilise-la-route-et-quajoute-t-elle-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que traverse une analyse demandée à distance ? | API HTTP locale et distante ; Requêtes et analyse ; Providers et plugins | R2, R3 | [ci-dessous](#que-traverse-une-analyse-demandée-à-distance-) |
| Activité | flowchart (activité, adaptation UML) | Quel statut pour quel refus ? | API HTTP locale et distante | R4 | [ci-dessous](#quel-statut-pour-quel-refus-) |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Qui peut demander une analyse, et par où ? | API HTTP locale et distante ; CLI et câblage ; Serveur MCP | R3 | [ci-dessous](#qui-peut-demander-une-analyse-et-par-où-) |

Non applicables : classes (aucun type du domaine ni port propre) ; états et persistance (rien n'est écrit) ; paquets (aucune arête nouvelle) ;
déploiement et contexte (la façade et le serveur local gardent leur disposition, aucun système externe).

### Que réutilise la route, et qu'ajoute-t-elle ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph http["API HTTP locale et distante"]
        facade["MorpheusRemoteHttpServer"]
        routes["MorpheusChangesHttpRoutes"]
        service["MorpheusChangeAnalysisApiService"]
        workspace["ApiProjectWorkspace"]
        racines["AllowedWorkspaceRoots"]
    end
    subgraph socle["Socle applicatif"]
        resolution["RegisteredWorkspace"]
        catalogue["PublishableProviderCatalog"]
    end
    subgraph analyse["Requêtes et analyse"]
        assembleur["WorkspaceChangeAnalysis"]
        vue["CompactChangeAnalysisViewService"]
    end
    autres["CLI et MCP"]
    facade -->|"rôle WRITE"| routes
    routes --> service
    service --> workspace
    workspace --> racines
    workspace --> resolution
    service --> catalogue
    service --> assembleur
    service --> vue
    autres --> assembleur
    autres --> vue
```

La route n'ajoute qu'un service d'adaptateur ; l'analyse et sa forme publique ont un seul propriétaire.

### Que traverse une analyse demandée à distance ?

Type : sequenceDiagram (UML, séquence) · Existant vérifié · Exigences R2, R3.

```mermaid
sequenceDiagram
    autonumber
    actor C as Client distant
    participant F as MorpheusRemoteHttpServer
    participant L as MorpheusHttpServer
    participant S as MorpheusChangeAnalysisApiService
    participant W as WorkspaceChangeAnalysis
    participant P as Provider enregistré
    C->>F: GET …/changes/ID/analysis
    alt rôle READ
        F-->>C: 403
    else ligne d'accès non écrite
        F-->>C: 503
    else plafond privilégié atteint
        F-->>C: 429
    else rôle WRITE ou ADMIN
        F->>L: requête relayée, échéance de 300 s
        L->>S: profondeur validée
        S->>S: identités, provider, snapshot ACTIVE, répertoire autorisé
        S->>W: analyze(projet, provider, workspace, changement, profondeur)
        W->>P: lecture sans archive, identités en lecture seule
        P-->>W: contenu normalisé
        W-->>S: analyse, rien d'écrit
        S-->>L: vue compacte
        L-->>F: 200
        F-->>C: 200
    end
```

Tous les refus d'autorité précèdent la première lecture du workspace.

### Quel statut pour quel refus ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R4.

```mermaid
flowchart TD
    debut(["Demande autorisée"]) --> forme{"Identités et depth valides ?"}
    forme -->|"non"| e400["400"]
    forme -->|"oui"| projet{"Projet connu ?"}
    projet -->|"non"| e404a["404, projet"]
    projet -->|"oui"| provider{"Provider embarqué ?"}
    provider -->|"non"| e409a["409, provider"]
    provider -->|"oui"| actif{"Snapshot ACTIVE ?"}
    actif -->|"non"| e409c["409, jamais synchronisé"]
    actif -->|"oui"| lieu{"Workspace autorisé et présent ?"}
    lieu -->|"hors racines"| eRacine["400, celui de sync"]
    lieu -->|"disparu"| e409b["409, workspace"]
    lieu -->|"oui"| lecture{"Lecture complète ?"}
    lecture -->|"non"| e409d["409, catégories non lues"]
    lecture -->|"oui"| change{"Changement en cours connu ?"}
    change -->|"non"| e404b["404, changement"]
    change -->|"oui"| delta{"Un seul delta par exigence ?"}
    delta -->|"non"| e409e["409, exigence sous deux sections"]
    delta -->|"oui"| ok(["200, analyse"])
```

Une analyse n'est rendue qu'au bout du chemin : aucune branche ne rend un contenu partiel.

### Qui peut demander une analyse, et par où ?

Type : flowchart (cas d'utilisation, adaptation UML) · Existant vérifié · Exigence R3.

```mermaid
flowchart LR
    operateur(["Opérateur local"])
    modele(["Client MCP"])
    ecrivain(["Client distant WRITE ou ADMIN"])
    lecteur(["Client distant READ"])
    subgraph morpheus["MORPHEUS"]
        analyser(["Analyser un changement en cours"])
        lire(["Lire un changement publié"])
    end
    operateur -->|"analyze-change ou HTTP local"| analyser
    modele -->|"analyze_change"| analyser
    ecrivain -->|"HTTP distant"| analyser
    ecrivain -->|"HTTP distant"| lire
    lecteur -->|"HTTP distant"| lire
```

Le client READ garde toutes les lectures du snapshot publié.

## Mesures

Relevé du 2026-12-30, tâche 3.4 du change. Serveur local compilé depuis la branche, données et configuration jetables, Windows 10, Ryzen 7 5700G
(16 fils), poste **chargé** (processeur entre 54 et 97 %, au plus un autre build Maven) : les durées sont pessimistes. Première requête comprise.

| Corpus | Changement | Durée, `depth` 2 (6 requêtes) | Durée, `depth` 20 | Réponse |
|---|---|---|---|---|
| ce dépôt, 1 281 fichiers sous `openspec/` | `2026-12-30-serve-change-analysis-over-http`, 4 exigences ajoutées | 3,9 à 4,8 s | 3,2 à 3,7 s (6) | 45 786 octets |
| ce dépôt | `2026-12-30-resolve-new-identities-in-one-transaction`, 3 exigences ajoutées | 3,4 à 3,8 s | 3,3 à 7,7 s (6) | 32 651 octets |
| généré au profil M19 : 10 000 exigences, 15 000 scénarios, 51 changements, 93 508 lignes | un changement qui modifie 1 000 exigences | 66,8 à 106,4 s | 64,2 à 71,8 s (3) | 3 020 379 octets |

- Les bornes de la façade sont 300 s et 16 Mio : le pire relevé en prend 35 % et 18 %.
- Le corpus généré occupe 93 % du budget de 100 000 lignes d'une lecture : un workspace plus grand est refusé par `409`, à l'analyse comme à
  la synchronisation. Il est écrit par un script jetable, car le corpus du gate M19 est construit en mémoire et aucun provider ne le lit.
- L'échéance de 60 s du rôle READ aurait coupé ce dernier cas.
- La durée est celle de la lecture du workspace. Des relevés de pile sur le grand corpus y montrent une requête SQLite par identité et, pour
  chaque exigence et chaque scénario, le parcours de ceux déjà lus.
- La synchronisation HTTP de ce dépôt a pris 28,5 s dans les mêmes conditions : elle lit aussi l'archive et écrit.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le journal d'accès et le message d'échéance parlent d'une écriture, alors que l'analyse n'en est pas une : c'est un excès
  de trace, pas un manque.
- `[EXISTANT VÉRIFIÉ]` Une analyse abandonnée par la façade occupe encore un exécutant de base du serveur local jusqu'à sa fin.
- `[EXISTANT VÉRIFIÉ]` Le plafond privilégié ne réserve aucun exécutant de base aux lectures. Il vaut le quart des requêtes admises, 16 par
  défaut, pour `DatabaseCallWorkers.DATABASE_WORKERS` exécutants, 8 : huit analyses ou synchronisations en cours les prennent tous, et une
  lecture READ reçoit alors `429 LOCAL_SERVER_BUSY`. L'admission locale est celle
  d'[ADR-0159](../../architecture/adr/BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md) ; ce change n'y ajoute aucun plafond.
- `[QUESTION]` Faut-il réserver des exécutants de base aux lectures ? Cela modifierait ADR-0159 : décision du mainteneur, hors de ce change.

## Traçabilité

| Exigence | Scénario | Diagramme | Preuve |
|---|---|---|---|
| R1 | Même analyse sur les trois surfaces | composants | [`QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest.java)`#theAnalysisServedOverHttpIsTheDocumentTheCommandPrints`, `#theAnalysisIsTheDocumentTheCommandPrints` ; schéma : [`ChangeAnalysisContractMatchesItsViewTest`](../../../morpheus-api/src/test/java/com/morpheus/api/ChangeAnalysisContractMatchesItsViewTest.java) |
| R1 | Changement modifié depuis la dernière synchronisation | séquence | [`MorpheusChangeAnalysisHttpRouteTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusChangeAnalysisHttpRouteTest.java)`#aDeltaEditedSinceTheLastSynchronizationIsComparedWithTheActiveSnapshotAndNothingIsWritten` |
| R1 | Profondeur à la borne et au-delà | activité | `MorpheusChangeAnalysisHttpRouteTest#theLargestDepthIsServedAndTheNextOneIsRefusedBeforeTheWorkspaceIsRead` |
| R1 | Profondeur qui borne les dépendances | composants | `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest#theDepthAskedOverHttpBoundsTheDependenciesAsItDoesForTheCommand` |
| R1 | Paramètre inconnu | activité | `MorpheusChangeAnalysisHttpRouteTest#aParameterOtherThanTheDepthIsRefusedAndHasNoEffect` |
| R2 | Aucune écriture | séquence | [`MorpheusChangeAnalysisDisclosureTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusChangeAnalysisDisclosureTest.java)`#anAnalysisThenARefusalLeaveEveryRowAsItWas` |
| R2 | Workspace hors des racines autorisées | activité | `MorpheusChangeAnalysisDisclosureTest#aDirectoryOutsideTheAllowedRootsIsRefusedAsBySyncWhetherItExistsOrNot`, `#aSymbolicLinkInsideAnAllowedRootIsRefusedAsBySyncWhateverItLeadsTo`, `#aJunctionInsideAnAllowedRootIsRefusedAsBySyncWhateverItLeadsTo` |
| R2 | Sources rendues relatives | — | `MorpheusChangeAnalysisDisclosureTest#everySourceOfAnAnalysisIsRelativeToTheWorkspace` |
| R3 | Rôle READ | séquence, cas d'utilisation | [`MorpheusRemoteChangeAnalysisHttpTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteChangeAnalysisHttpTest.java)`#aReaderIsForbiddenBeforeTheWorkspaceIsRead` |
| R3 | Rôles WRITE et ADMIN | séquence, cas d'utilisation | `MorpheusRemoteChangeAnalysisHttpTest#aWriterAndAnAdministratorReceiveTheAnswerOfTheLocalServer` ; [`MorpheusRemoteRoutePolicyTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteRoutePolicyTest.java)`#theAnalysisOfAChangeNeedsTheWriteRoleAndItsDeadlineAlthoughItIsAGet`, `#anotherSpellingOfTheAnalysisPathIsTheSameRouteOrNone` |
| R3 | Plafond des requêtes privilégiées atteint | séquence | `MorpheusRemoteChangeAnalysisHttpTest#oneAnalysisBeyondThePrivilegedCeilingIsRefusedWhileAReadFindsAFreeWorker` |
| R3 | Échéance dépassée | séquence | `MorpheusRemoteChangeAnalysisHttpTest#anAnalysisLongerThanTheDeadlineEndsAsAWriteWouldAndChangesNoRow` |
| R3 | Borne de réponse et journal d'accès | séquence | `MorpheusRemoteChangeAnalysisHttpTest#anAnalysisBeyondTheBoundOfTheFacadeIsRefusedWhole`, `#anAnalysisIsNotServedWithoutItsAccessRecord` |
| R4 | Changement inconnu ou archivé | activité | `MorpheusChangeAnalysisHttpRouteTest#aChangeTheWorkspaceDoesNotProposeOrArchivesIsNotFoundByItsIdentityAndNothingIsWritten` |
| R4 | Changement jamais publié | activité | `MorpheusChangeAnalysisHttpRouteTest#aChangeWrittenSinceTheLastSynchronizationIsNotFoundAndIsGivenNoIdentity` |
| R4 | Projet jamais synchronisé | activité | `MorpheusChangeAnalysisHttpRouteTest#aProjectThatWasNeverSynchronizedIsAStateConflictAndItsWorkspaceIsNotRead` |
| R4 | Lecture incomplète du workspace | activité | `MorpheusChangeAnalysisHttpRouteTest#aChangeFileThatCannotBeReadRefusesTheAnalysisWithItsCategoryAndItsRelativeName` ; à distance : `MorpheusChangeAnalysisDisclosureTest#anIncompleteReadNamesItsFilesRelativeToTheWorkspace`, `#anIncompleteReadTooLongToRelayIsNamedByItsType` |
| R4 | Exigence écrite sous deux sections | activité | `MorpheusChangeAnalysisHttpRouteTest#aRequirementWrittenUnderTwoSectionsIsAStateConflictThatNamesIt` |
| R4 | Workspace disparu | activité | `MorpheusChangeAnalysisHttpRouteTest#aWorkspaceThatIsGoneIsAStateConflictThatNamesTheProjectAndNotTheDirectory` ; à distance : `MorpheusChangeAnalysisDisclosureTest#aDirectoryGoneFromItsAllowedRootIsAStateConflictWithoutItsPath` |
| R4 | Identifiant mal formé | activité | `MorpheusChangeAnalysisHttpRouteTest#anIdentifierThatIsNoIdentityIsRefusedBeforeAnyRead` |

## Sources

- Décisions : [ARCH-0192](../../architecture/adr/ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) (snapshot des lectures),
  ADR-0162 (racines de composition), ADR-0150 (accès de l'application), ADR-0188 (journal d'accès).
- Contrats : [`contracts/public-surfaces.tsv`](../../../contracts/public-surfaces.tsv), ligne `change.analysis` ;
  [`morpheus-v1.yaml`](../reference/openapi/morpheus-v1.yaml) ; [`morpheus-v1-remote-m26.yaml`](../reference/openapi/morpheus-v1-remote-m26.yaml).
- Pages liées : [`API.md`](../API.md), [`remote-proxy-upstream-bounds`](remote-proxy-upstream-bounds.md),
  [`TEAM_REMOTE_SERVER.md`](../../user/TEAM_REMOTE_SERVER.md).
