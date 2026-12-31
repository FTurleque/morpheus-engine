# Publication d'un snapshot composé (`composed-snapshot-publication`)

Contrat : [`openspec/specs/composed-snapshot-publication/spec.md`](../../../openspec/specs/composed-snapshot-publication/spec.md) · Changement `2026-12-30-publish-a-composed-snapshot-through-an-application-use-case` · Relevé du 2026-12-30.

## Objet et périmètre

Un workspace peut être lu par plusieurs providers. Cette page dit qui publie leur contenu réuni, dans quel ordre les états
s'écrivent, et ce qu'une interruption laisse.

- **Acteurs** : l'utilisateur de la CLI, par `composition sync`, seule surface qui compose ; le contributeur qui ajoute une
  surface ou un provider.
- **Inclus** : la sonde des providers, le scan de leurs sources, la lecture jugée de chacun, la publication, l'état de
  composition et l'état de synchronisation.
- **Exclus** : la fusion et ses conflits (ADR-0084) ; l'existence du snapshot d'un état de composition
  ([`composition-state-snapshot-integrity`](composition-state-snapshot-integrity.md)) ; la synchronisation par le seul provider
  du projet et son refus de remplacer une composition ([`project-synchronization`](project-synchronization.md), R6).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une publication composée est exécutée par un seul cas d'usage applicatif | l'enchaînement est écrit une fois, dans l'application ; aucun transport ne publie ; `sync-status` répond pour une composition | `[EXIGENCE]` |
| R2 | Un snapshot composé n'est jamais ACTIVE sans son état de composition | l'état s'enregistre sur le candidat, avant sa validation | `[EXIGENCE]` |
| R3 | Une composition ne publie que des lectures complètes | chaque provider suit la règle de publication d'un seul ; un scan incomplet refuse avant toute lecture | `[EXIGENCE]` |
| R4 | Un provider ne quitte pas une composition tant que ses sources sont là | un provider ne quitte une composition que si ses sources sont retirées ; sinon, refus avant toute écriture, qui le nomme | `[EXIGENCE]` |

## Comportement détaillé

### L'enchaînement (R1, R3, R4)

`[EXISTANT VÉRIFIÉ]` `ProjectCompositionSynchronization` (`com.morpheus.application.sync`) exécute, dans cet ordre :

1. **Sonde** : les providers embarqués qui supportent le workspace (`PublishableProviderCatalog#supporting`). Aucun : refus, rien
   n'est écrit. Composer sans un provider dont les sources sont là retirerait son contenu en silence : deux règles le refusent, sans
   rien écrire non plus.
   - Une sonde `INVALID` ou `AMBIGUOUS`, ou `UNSUPPORTED` avec un diagnostic d'erreur (un schéma OpenSpec non pris en charge) :
     `UndecidedProviderException` nomme chaque provider, son statut et ses diagnostics, qu'il ait contribué ou non.
   - Une sonde `UNSUPPORTED` muette (`openspec/config.yaml` supprimé) d'un provider qui a contribué à l'`ACTIVE` composé, quand un de
     ses répertoires de sources existe encore : le refus nomme le provider et le répertoire.

   Les autres sondes `UNSUPPORTED` écartent leur provider, et la sortie liste les providers publiés. Supprimer le répertoire retire
   donc le provider ; `sync --replace-composition` le fait aussi quand il n'est pas celui du projet, car l'`ACTIVE` n'est plus composé.
2. **Scan** des répertoires de sources de tous ces providers. Un provider qui n'en déclare aucun lit tout le workspace : tout le
   workspace est alors relevé.
3. **Plan** forcé : une composition publie à chaque appel.
4. **Lecture** de chaque provider, jugée par `ProjectContentIngestion#completeContentOf`, la règle d'une synchronisation simple. Une
   catégorie publiée qui n'est pas lue refuse toute la composition, et le refus nomme le provider et la catégorie.
5. **Enregistrement** des identités neuves des lectures, en un seul lot
   ([`entity-identity-persistence`](entity-identity-persistence.md)) ; une course perdue fait refaire les lectures.
6. **Publication** du contenu fusionné, avec l'enregistrement de l'état de composition.
7. **Clôture** du plan, qui enregistre l'inventaire de toutes les sources et la révision demandée.

La CLI garde ses arguments, le choix du projet et de son répertoire, et la mise en forme. Un scan incomplet y sort comme celui de
`sync` : code 4, `source scan is incomplete` et les échecs. `composition sync` n'est servi ni par MCP ni par HTTP.

### Trois écritures, trois transactions (R2)

`[EXISTANT VÉRIFIÉ]` L'état de composition s'écrit sur le candidat encore `BUILDING`, puis le candidat est validé et activé, puis
l'état de synchronisation est clos. Le lot d'identités les précède, dans sa propre transaction. Chaque store ouvre la sienne ; l'ordre rend vrai chaque état intermédiaire.

| Interruption | État laissé | Reprise |
|---|---|---|
| avant l'état de composition | l'`ACTIVE` précédent et son état ; un candidat `FAILED`, ou `BUILDING` si le processus s'arrête | [reprise des publications interrompues](interrupted-publication-recovery.md) |
| entre l'état et la validation | le même `ACTIVE` ; un état sur un candidat `FAILED`, `BUILDING` ou `VALIDATING` | la même |
| entre la validation et l'activation | le même `ACTIVE` ; un état sur un candidat `READY` | aucune : ce candidat reste `READY`, et un nouveau `composition sync` en crée un autre |
| entre l'activation et la clôture | l'`ACTIVE` composé avec son état ; `sync-status` rend `REBUILD_REQUIRED` | un nouveau `composition sync` |

Aucune lecture ne montre l'état d'un candidat jamais actif. Un candidat `READY` ne peut plus devenir `FAILED` : l'état s'écrit donc
avant la validation. `ProjectSnapshotImportService` reçoit cette
étape par `SnapshotPublicationSteps` et ne sait pas ce qu'elle fait.

La révision attendue de `SyncStateStore` arbitre deux publications concurrentes : une composition dépassée est refusée par
`SyncStateConflictException` et laisse l'état de l'autre. Son snapshot peut être déjà `ACTIVE`, avec son état de composition.

### La règle (R1)

`[EXISTANT VÉRIFIÉ]` Aucune classe de `com.morpheus.cli..`, `com.morpheus.api..` ou `com.morpheus.mcp..` ne dépend de
`ProjectSnapshotImportService` ni d'`ObservedProjectSnapshotPublisher`. La règle n'a aucune exception.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui publie, pour une synchronisation simple et pour une composition ? | surfaces, Ingestion et publication | R1 | [ci-dessous](#qui-publie-pour-une-synchronisation-simple-et-pour-une-composition-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Dans quel ordre une composition écrit-elle ses états ? | CLI, cas d'usage, stores | R2, R3, R4 | [ci-dessous](#dans-quel-ordre-une-composition-écrit-elle-ses-états-) |
| Paquets | flowchart (paquets, adaptation UML) | De quels paquets la publication composée dépend-elle, sans cycle ? | paquets de l'application | R1 | [ci-dessous](#de-quels-paquets-la-publication-composée-dépend-elle-sans-cycle-) |

Non applicables : activité (les décisions sont les `alt` de la séquence) ; classes (aucun port, un record de deux étapes sans
relation) ; états et persistance (ceux du snapshot, du plan et de l'état de composition, que d'autres pages définissent) ; cas
d'utilisation (dans [`project-synchronization`](project-synchronization.md)) ; déploiement et contexte (aucun processus ni
système externe).

### Qui publie, pour une synchronisation simple et pour une composition ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart LR
    cliSync["MorpheusProjectCli"] --> simple["ProjectSynchronization"]
    mcp["MorpheusProjectMcpTools"] --> simple
    api["MorpheusProjectSyncApiService"] --> simple
    cliComp["MorpheusCompositionCli"] --> composed["ProjectCompositionSynchronization"]
    simple --> guard["ComposedSnapshotGuard"]
    simple --> planner["IncrementalSyncService"]
    composed --> planner
    composed --> multi["MultiProviderReadService"]
    simple --> publisher["ObservedProjectSnapshotPublisher"]
    composed --> publisher
    publisher --> importer["ProjectSnapshotImportService"]
    guard -->|"find"| state{{"port CompositionStateStore"}}
    composed -->|"save, avant la validation"| state
```

Une surface n'a qu'une flèche, vers un cas d'usage. Les deux cas d'usage partagent le planificateur, la clôture et la publication.

### Dans quel ordre une composition écrit-elle ses états ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R2, R3, R4.

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant C as MorpheusCompositionCli
    participant S as ProjectCompositionSynchronization
    participant Y as SyncStateStore
    participant P as ProjectSnapshotImportService
    participant K as CompositionStateStore
    U->>C: composition sync
    C->>S: projet, providers, workspace, révision
    S->>S: sonde des providers
    opt un provider indécis, ou un contributeur perdu dont le répertoire existe
        S-->>C: refus nommé, rien n'est écrit
    end
    S->>S: scan de l'union des sources
    S->>Y: tentative enregistrée
    alt scan ou lecture incomplète
        S->>Y: échec enregistré
        S-->>C: refus nommé, ACTIVE inchangé
    else lectures complètes
        S->>P: contenu fusionné et étape d'avant validation
        P->>K: état du candidat
        alt écriture de l'état refusée
            P-->>S: candidat FAILED
            S->>Y: échec enregistré
            S-->>C: échec, ACTIVE inchangé
        else état écrit
            P->>P: validation, puis activation
            S->>Y: succès, inventaire de l'union
            S-->>C: état de composition
        end
    end
```

### De quels paquets la publication composée dépend-elle, sans cycle ?

Type : flowchart (paquets, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart TB
    sync["application.sync"] --> ingestion["application.ingestion"]
    sync --> provider["application.provider"]
    sync --> composition["application.composition"]
    composition --> read["application.read"]
    composition --> foundation["application.foundation"]
    ingestion --> read
    ingestion --> store["application.store"]
```

`composition` n'atteint pas `sync` : son empreinte de workspace vient de `TextDigest`, dans `foundation`. C'est pourquoi le cas d'usage
est dans `sync`, qui lit l'état de composition pour refuser. `theApplicationPackagesAreFreeOfCycles` le contrôle.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le critère d'un contributeur est l'existence de son répertoire, pas son contenu : un répertoire vide, ou un
  `morpheus/` qui ne garde que d'autres fichiers, refuse encore. Un provider qui ne déclare aucun répertoire n'est pas jugé ainsi.
- `[EXISTANT VÉRIFIÉ]` La règle du contributeur part de l'`ACTIVE` composé. Quand l'`ACTIVE` vient d'une synchronisation simple, une
  première composition écarte sans refus un provider dont la sonde est `UNSUPPORTED` et muette.
- `[EXISTANT VÉRIFIÉ]` Un client sans CLI ne rafraîchit pas un projet composé : la composition n'est servie que par la CLI (ADR-0194).
- `[EXISTANT VÉRIFIÉ]` L'inventaire enregistré après une composition est celui de l'union des sources. Un remplacement par
  `sync --replace-composition` y voit supprimées celles des autres providers et en garde l'archive, bien que les fichiers existent.
  Aucune surface ne lit cette archive.
- `[EXISTANT VÉRIFIÉ]` `composition sync` paie un scan de plus qu'une lecture seule. Aucun budget de performance ne porte cette commande.
- Un lien nommé `morpheus` dont la cible a disparu compte comme un répertoire absent : son provider quitte la composition sans
  refus.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Composition par la CLI | composants | `2026-12-30-publish-a-composed-snapshot-through-an-application-use-case` | [`MorpheusCompositionCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/MorpheusCompositionCliTest.java)`#syncsTwoRealProvidersAndQueriesPersistedConflicts`, `#aCompositionIsFreshAndItsStateCountsTheSourcesOfEveryProviderUnderItsRevision` ; `ProjectCompositionSynchronizationTest#aCompositionPublishesItsStateWithItsSnapshotAndClosesItsPlan` |
| R1 | Un transport publie lui-même | composants | idem | [`SynchronizationHasOneUseCaseArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SynchronizationHasOneUseCaseArchitectureTest.java)`#noTransportPublishesASnapshotItself` (violation plantée vue rouge, puis retirée), `#theRuleExaminesTheThreeTransportsAndTheClassOfEachThatSynchronizes` |
| R2 | L'enregistrement de l'état échoue | séquence | idem | `ProjectCompositionSynchronizationTest#aStateThatCannotBeStoredActivatesNothing` ; `ProjectSnapshotImportServiceFailureOrderingTest#aStepThatFailsBeforeValidationLeavesTheCandidateFailedAndTheActiveSnapshotInPlace` |
| R2 | Arrêt entre l'activation et la clôture du plan | table des interruptions | idem | `ProjectCompositionSynchronizationTest#aClosureThatFailsLeavesAnActiveSnapshotWithItsStateAndTheNextCompositionCompletesIt` ; entre l'état et l'activation : `#anActivationThatFailsLeavesTheStateOnACandidateThatWasNeverActive` |
| R3 | Un des deux providers rejette une source | séquence | idem | `ProjectCompositionSynchronizationTest#oneProviderThatDoesNotReadACategoryRefusesTheWholeComposition` ; providers réels : `MorpheusCompositionCliTest#aCompositionWithAMalformedChangeIsRefusedAndKeepsTheActiveComposition` |
| R4 | Configuration d'un provider cassée après une composition | séquence | idem | `ProjectCompositionSynchronizationTest#aProviderWhoseProbeIsUndecidedRefusesTheCompositionBeforeAnythingIsWritten` ; providers réels : `MorpheusCompositionCliTest#aProviderWhoseConfigurationIsBrokenDoesNotVanishFromTheComposition` |
| R4 | Schéma non pris en charge | séquence | idem | le même test unitaire ; providers réels : `MorpheusCompositionCliTest#openSpecLeavesTheCompositionOnlyOnceItsDirectoryIsRemoved` |
| R4 | Configuration supprimée, sources restées | séquence | idem | `ProjectCompositionSynchronizationTest#aContributorWhoseSourcesAreStillThereRefusesTheCompositionBeforeAnythingIsWritten` ; providers réels : le même test CLI |
| R4 | Sources d'un provider retirées | — | idem | `ProjectCompositionSynchronizationTest#aProviderWhoseSourcesAreGoneLeavesTheComposition` ; providers réels : le même test CLI |
| R4 | Provider qui n'a jamais contribué | — | idem | `ProjectCompositionSynchronizationTest#aProviderThatNeverContributedIsLeftOutEvenWhenItsDirectoryExists` |
| R3 | Lecture partielle | — | idem | `ProjectCompositionSynchronizationTest#aPartialReadRefusesTheCompositionOnlyWhenASourceWasRejected` |
| R3 | Scan incomplet | séquence | idem | `ProjectCompositionSynchronizationTest#anIncompleteScanIsRefusedBeforeAnyProviderIsRead` ; CLI : `MorpheusCompositionCliTest#aCompositionWhoseSourcesCannotAllBeObservedIsRefusedWithTheReasonTheOperatorNeeds` |
| R3 | Deux publications concurrentes | table des interruptions | idem | `ProjectCompositionSynchronizationTest#aCompositionOvertakenByAnotherSynchronizationLeavesTheStateOfTheOther` |

Chaque issue du cas d'usage a son test unitaire dans
[`ProjectCompositionSynchronizationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/ProjectCompositionSynchronizationTest.java).

## Sources

- ADR : [DATA-0194](../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) (points 5 et 6),
  [ARCH-0084](../../architecture/adr/ARCH-0084-provider-neutral-multi-provider-composition.md) (composition).
- Pages liées : [`project-synchronization.md`](project-synchronization.md),
  [`composition-state-snapshot-integrity.md`](composition-state-snapshot-integrity.md),
  [`project-ingestion-port.md`](project-ingestion-port.md).
