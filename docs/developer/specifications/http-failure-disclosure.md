# Texte d'un échec rendu à un appelant HTTP (`http-failure-disclosure`)

Spec de référence : [`openspec/specs/http-failure-disclosure/spec.md`](../../../openspec/specs/http-failure-disclosure/spec.md)
· Relevé du 2026-11-03 sur `836fffa5`.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le message d'une exception que MORPHEUS n'a pas écrite (plateforme, pilote JDBC, bibliothèque) est rédigé pour qui
lit les journaux du serveur, pas pour qui l'appelle. Il peut nommer un chemin du serveur. Cette capacité dit ce
qu'un tel message peut apprendre à un appelant HTTP, sur tous les routeurs de l'adaptateur.

- **Acteurs** : client du serveur local ; client distant, puisque la façade relaie les réponses du serveur local.
- **Inclus** : tout texte de réponse de `morpheus-api` tiré d'un `Throwable`.
- **Exclus** : les messages de refus que MORPHEUS rédige lui-même (validation, bornes), relayés tels quels ; la
  journalisation côté serveur ; les diagnostics des intégrations, régis par une autre capacité.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A router SHALL relay a failure message only through the boundary filter | le texte passe par `BoundaryFailureMessage.safe` ; un message qui nomme un emplacement du serveur devient le nom simple de l'exception | `[EXIGENCE]` |
| R2 | No class of the HTTP adapter SHALL turn a failure into response text by itself | hors du filtre, aucune classe ne lit `getMessage()` pour une réponse, sauf exception nommée avec sa raison | `[EXIGENCE]` |

## Comportement détaillé

`BoundaryFailureMessage.safe(failure)`
([source](../../../morpheus-api/src/main/java/com/morpheus/api/transport/BoundaryFailureMessage.java)) `[EXISTANT VÉRIFIÉ]` :

| Message de l'exception | Texte rendu |
|---|---|
| absent ou blanc | nom simple de la classe de l'exception |
| nomme un chemin POSIX ou Windows (prédicat partagé `ServerLocationDisclosure`) | nom simple de la classe de l'exception, sans tentative de nettoyage partiel |
| dépasse `ServerLocationDisclosure.MAX_RELAYED_LENGTH` | nom simple de la classe de l'exception |
| ne nomme aucun emplacement et tient dans cette borne | le message, inchangé |

Le texte de départ est celui de `FailureText.of` ; la décision de le relayer est celle de
`ServerLocationDisclosure.relayableText`. `[EXISTANT VÉRIFIÉ]` `MorpheusHttpFailureResponses.answer` choisit la réponse d'un
échec levé sous un routeur du serveur local, et ne filtre que ce que MORPHEUS n'a pas rédigé :

| Échec | Statut et code | Texte |
|---|---|---|
| `ApiFailure` | les siens | le sien, relayé tel quel |
| famille nommée par le routeur, donnée malformée, conflit d'état | ceux de la correspondance | filtré par `safe` |
| tout autre échec | `500 INTERNAL_ERROR` | texte fixe ; l'échec est tracé par `UnforeseenFailureTrace.record` |

Le détail des statuts est décrit par [`http-failure-status-mapping`](http-failure-status-mapping.md).

Le statut HTTP et le code d'erreur ne changent pas : seul le texte est remplacé. Aucun effet persisté.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | `flowchart` (composants, adaptation UML) | Quelles classes demandent un texte au filtre ? | API HTTP locale et distante ; Socle applicatif ; Gates et preuves | R1, R2 | [ci-dessous](#quelles-classes-demandent-un-texte-au-filtre-) |
| Séquence | `sequenceDiagram` (UML) | Que devient le message d'un échec avant d'atteindre l'appelant ? | API HTTP locale et distante | R1, R2 | [ci-dessous](#que-devient-le-message-dun-échec-avant-datteindre-lappelant-) |

Non applicables : activité (la décision du filtre tient dans le tableau ci-dessus) ; classes (le filtre est une fonction statique, aucun type du domaine ne porte la règle) ; états (un échec n'a pas de cycle de vie) ; persistance (rien n'est écrit) ; paquets (l'ordre des paquets de `morpheus-api` relève d'ADR-0155) ; cas d'utilisation (le client n'a qu'une interaction, recevoir une erreur) ; déploiement et contexte (aucun processus ni système externe n'est ajouté).

### Que devient le message d'un échec avant d'atteindre l'appelant ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    actor C as Client HTTP
    participant H as MorpheusHttpServer.handle ou routeur à contexte propre
    participant S as Couche sous la route (store, plateforme)
    participant M as MorpheusHttpFailureResponses
    participant B as BoundaryFailureMessage
    C->>H: requête
    H->>S: opération
    S-->>H: exception (message libre)
    H->>M: answer(exception, chemin brut)
    alt refus rédigé par MORPHEUS (ApiFailure)
        M-->>H: son statut, son code, son texte
    else famille connue
        M->>B: safe(exception)
        alt message vide, trop long, ou qui nomme un emplacement du serveur
            B-->>M: nom simple de l'exception
        else message sans emplacement
            B-->>M: message inchangé
        end
        M-->>H: statut et code de la famille, texte filtré
    else échec imprévu
        M->>M: UnforeseenFailureTrace.record
        M-->>H: 500 INTERNAL_ERROR, texte fixe
    end
    H-->>C: réponse d'erreur
```

La table de correspondance est le seul passage entre une exception et la réponse d'un routeur du serveur local. Le filtre
ne change ni le statut ni le code (R1). Un échec imprévu ne perd pas seulement son chemin : son texte et son type restent
au serveur.

### Quelles classes demandent un texte au filtre ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph api["API HTTP locale et distante"]
        H["MorpheusHttpServer.handle"]
        O["Routeurs à contexte propre<br/>query, policy, policy management, reasoning"]
        M["MorpheusHttpFailureResponses"]
        D["MorpheusHttpRequestDecoder"]
        S["MorpheusProjectRegistryApiService<br/>MorpheusProjectSyncApiService"]
        F["MorpheusRemoteHttpServer.serve"]
        B["BoundaryFailureMessage.safe"]
    end
    subgraph socle["Socle applicatif"]
        T["FailureText.of"]
        L["ServerLocationDisclosure.relayableText"]
    end
    subgraph gates["Gates et preuves"]
        G["HttpFailureDisclosureArchitectureTest"]
    end
    H --> M
    O --> M
    M --> B
    D --> B
    S --> B
    F --> B
    B --> T
    B --> L
    G -.->|"refuse une autre lecture de getMessage"| api
```

Aucun port n'est en jeu : l'adaptateur appelle deux fonctions du socle applicatif. Le décodeur et les deux services
enveloppent le texte filtré dans un `ApiFailure`, que la table relaie ensuite tel quel. La façade distante filtre ses propres
refus d'argument et relaie sans les relire les réponses du serveur local, déjà filtrées.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le filtre remplace aussi un message plus long que `ServerLocationDisclosure.MAX_RELAYED_LENGTH`. La
  spec ne nomme que le message qui désigne un emplacement, et son scénario « A message MORPHEUS authored is unchanged » dit
  « verbatim » sans cette borne. `[PROPOSITION]` Écrire la borne en exigence.
- `[EXISTANT VÉRIFIÉ]` R1 demande que tout texte tiré d'un `Throwable` vienne de `safe`. Un `ApiFailure` est aussi un
  `Throwable`, et son texte est relayé sans filtre parce que MORPHEUS le rédige. R2 couvre ce cas par sa liste nommée ; R1
  ne fait pas la distinction.
- `[EXISTANT VÉRIFIÉ]` Le scénario de R2 « The four private helpers are gone » se lit comme un interdit : aucune
  classe de l'adaptateur ne déclare de méthode `safeMessage`. Son titre nomme un retrait plutôt qu'une règle.
  `[PROPOSITION]` Le renommer en règle (par exemple « No router declares a message helper of its own ») relève d'un
  changement de spec, sans changer le comportement.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A storage failure under a query route names no path | séquence ci-dessus | archive `2026-10-30-filter-every-failure-message-at-the-http-boundary` | [`ExtensionRoutesFailureDisclosureTest`](../../../morpheus-api/src/test/java/com/morpheus/api/routes/owncontext/ExtensionRoutesFailureDisclosureTest.java)`#aQueryRefusalNamesNoLocationUnderEitherOfItsErrorCodes`, `#aStorageFailureUnderEachFamilyNamesNoLocation` |
| R1 | The same holds for policy, policy management and reasoning routes | idem | idem | même classe : `#aPolicyRefusalNamesNoLocation`, `#aPolicyManagementRefusalNamesNoLocation`, `#aReasoningRefusalNamesNoLocation` |
| R1 | A message MORPHEUS authored is unchanged | idem | idem | même classe : `#aRefusalThatNamesNoLocationKeepsItsMessage` ; [`BoundaryFailureMessageTest`](../../../morpheus-api/src/test/java/com/morpheus/api/transport/BoundaryFailureMessageTest.java)`#aMessageThatNamesNoLocationIsRelayedUnchanged` |
| R1 | A malformed body names no path either | idem | idem | **preuve manquante** : `MorpheusHttpRequestDecoder` appelle le filtre (lecture du code), mais aucune méthode de `MorpheusHttpRequestDecoderTest` n'exerce un corps dont l'échec nommerait un emplacement |
| R1 | (échec imprévu, texte fixe) | séquence, dernière alternative | — | [`MorpheusHttpFailureResponsesTest`](../../../morpheus-api/src/test/java/com/morpheus/api/transport/MorpheusHttpFailureResponsesTest.java)`#anUnforeseenFailureIsAnInternalErrorWithoutItsTextOrItsType` |
| R1 | (filtre lui-même) | composants | — | `BoundaryFailureMessageTest#aMessageNamingAPosixPathnameIsReplacedByTheFailureType`, `#aMessageNamingAWindowsPathnameIsReplacedByTheFailureType`, `#anAbsentOrBlankMessageFallsBackToTheFailureType` |
| R2 | The four private helpers are gone | composants | idem | [`HttpFailureDisclosureArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/HttpFailureDisclosureArchitectureTest.java)`#noSourceOfTheAdapterDeclaresAMessageHelperOfItsOwn` |
| R2 | A new router with its own helper fails the build | composants | idem | `HttpFailureDisclosureArchitectureTest#onlyTheBoundaryFilterReadsTheMessageOfAFailureMorpheusDidNotAuthor` |
| R2 | An excused read carries its reason | — | idem | même test (liste nommée avec raisons) |

## Sources

- Prédicat partagé qui reconnaît un emplacement du serveur : `ServerLocationDisclosure` (`morpheus-application`).
- Page développeur : [`../API.md`](../API.md).
