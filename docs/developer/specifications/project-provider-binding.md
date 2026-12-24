# Provider d'un projet enregistré (`project-provider-binding`)

Spec de référence : [`openspec/specs/project-provider-binding/spec.md`](../../../openspec/specs/project-provider-binding/spec.md)
· Relevé du 2026-12-18.

## Objet et périmètre

Un projet enregistré garde le provider avec lequel il a été enregistré ; l'enregistrement le détermine en sondant le
répertoire avec chaque provider embarqué, et la publication, l'analyse d'un changement et la résolution de
`WRITE_CHANGE` ne lisent que celui-là.

- **Acteurs** : l'enregistrement unique `ProjectRegistration` (`com.morpheus.application.provider`), appelé par
  `projects add` (`MorpheusProjectCli`) et par `POST /api/v1/projects` (`MorpheusProjectRegistryApiService`) ; le
  catalogue `PublishableProviderCatalog` que le câblage du processus (`PackagedProviders`, `MorpheusMain`) construit et
  remet aux commandes et aux serveurs ; `ProjectStoreEntry.providerId` ; `RegisteredProjectWriteCapabilityResolver`.
- **Inclus** : le provider sur l'entrée persistée (stores mémoire et SQLite, migration V028), le choix à l'enregistrement,
  le rapport de ce choix, la résolution de `WRITE_CHANGE` depuis le provider inscrit.
- **Exclus** : la lecture et la publication d'un projet ([`project-ingestion-port.md`](project-ingestion-port.md)) ; la
  décision d'autoriser l'écriture (SEC-0187 garde la capacité distincte) ; les capacités
  qu'un provider déclare à la sonde (ADR-0191), qui n'entrent pas dans le choix.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A registered project SHALL keep the provider it was registered with | `ProjectStoreEntry.providerId`, relu à l'identique des deux stores ; une racine réinscrite garde son provider | `[EXIGENCE]` |
| R2 | Registration SHALL refuse a workspace that no packaged provider supports | refus `NO_PROVIDER_FOUND`, rien n'est persisté | `[EXIGENCE]` |
| R3 | Registration SHALL report the provider it retains among several supporting ones | la plus haute priorité du catalogue l'emporte, la réponse nomme le provider retenu et les autres ; à priorité égale, refus `MULTIPLE_PROVIDER_MATCHES` | `[EXIGENCE]` |
| R4 | A project registered before its provider was recorded SHALL read back with the OpenSpec provider | la migration V028 écrit `openspec` pour tout projet existant | `[EXIGENCE]` |
| R5 | The write capability of a project SHALL be resolved from its registered provider | seul le provider inscrit est sondé ; le refus le nomme | `[EXIGENCE]` |

## Comportement détaillé

### Ce que l'enregistrement décide (R1, R2, R3)

`[EXISTANT VÉRIFIÉ]` `ProjectRegistration.register(workspace)` cherche d'abord un projet de même racine
(`SourceLocator.file`). S'il existe, il est rendu tel quel, avec son provider enregistré, et jamais refusé : seule la liste
`otherProviders` est recalculée par le catalogue d'aujourd'hui. Sinon, chaque provider du catalogue sonde le répertoire :

| Providers qui supportent le répertoire | Effet |
|---|---|
| aucun | refus `NO_PROVIDER_FOUND`, qui joint le refus de chaque provider qui a reconnu des sources (message de sa sonde) |
| un seul | enregistré avec lui, `otherProviders` vide |
| plusieurs, une priorité la plus haute | enregistré avec celui-là, les autres nommés dans `otherProviders` |
| plusieurs, la plus haute priorité partagée | refus `MULTIPLE_PROVIDER_MATCHES`, qui nomme les providers à égalité |

Les priorités sont celles que déclare le câblage du processus (`PackagedProviders` : OpenSpec 100, Structured Markdown
50), les mêmes que `composition sync`. L'ordre des identifiants ne décide jamais. Le refus est `IllegalStateException`
(`ProviderRegistrationRefusedException`) : HTTP `400`, CLI code de sortie `STATE_ERROR`. La fixture
`experiments/m0/fixtures/openspec-basic` porte à la fois `openspec/` et `morpheus/specification.md` : elle s'enregistre
avec `openspec` et rapporte `structured-markdown`.

### Le provider ne change pas après l'enregistrement (R1)

`[EXISTANT VÉRIFIÉ]` `putProject` des deux stores compare l'identité et la racine d'une entrée existante, jamais son
provider. `ProjectSnapshotImportService` ne réécrit plus l'entrée d'un projet enregistré : il vérifie la racine
(`project identity collision` sinon). Il n'insère une entrée que pour un projet absent, cas de la publication directe des
tests, avec le plus petit identifiant de provider que nomme la provenance des spécifications du contenu ; un contenu sans
spécification est refusé.

### La capacité d'écriture (R5)

`[EXISTANT VÉRIFIÉ]` `RegisteredProjectWriteCapabilityResolver` lit le provider de l'entrée dans le catalogue, ne sonde
que lui, et refuse en nommant le provider : projet non enregistré, racine qui n'est pas un fichier, provider non embarqué
par ce launcher, provider qui ne supporte plus le répertoire, provider qui ne déclare pas `WRITE_CHANGE`. Le refus
« plusieurs providers exposent `WRITE_CHANGE` » n'existe plus.

### Un provider non embarqué (R1)

`[EXISTANT VÉRIFIÉ]` Un projet dont le provider n'est pas dans le catalogue du launcher en cours est refusé par son nom
avant toute lecture, à la synchronisation et à l'analyse d'un changement : HTTP `409`, CLI `STATE_ERROR`. Aucun autre
provider ne le lit à sa place.

## Diagrammes

### Qui construit un provider, et qui le reçoit ?

```mermaid
flowchart LR
    MM[MorpheusMain] -->|PackagedProviders.catalog| CAT[PublishableProviderCatalog]
    CAT --> CLI[commandes CLI : projects, sync, analyze-change, composition, lifecycle]
    CAT --> HTTP[serveur HTTP local et façade remote]
    CLI --> REG[ProjectRegistration]
    HTTP --> REG
    REG -->|sonde chaque provider| CAT
    REG -->|putProject avec providerId| ST[(store mémoire ou SQLite)]
    CLI -->|providerOf| ST
    HTTP -->|providerOf| ST
```

### Que devient un répertoire à l'enregistrement ?

```mermaid
flowchart TD
    W[workspace] --> E{racine déjà enregistrée ?}
    E -->|oui| X[projet existant, provider inchangé, otherProviders recalculé]
    E -->|non| P[chaque provider du catalogue sonde]
    P --> S{providers qui supportent}
    S -->|aucun| N[NO_PROVIDER_FOUND, rien persisté]
    S -->|un ou plusieurs| H{une seule plus haute priorité ?}
    H -->|non| M[MULTIPLE_PROVIDER_MATCHES, rien persisté]
    H -->|oui| R[enregistré avec ce provider, les autres nommés]
```

## Écarts et questions ouvertes

- **Écart décidé : le provider non embarqué est refusé avant la lecture, sans état de synchronisation en échec.**
  Enregistrer l'échec d'une synchronisation (`syncService.fail`) exige un plan, qui exige l'inventaire scanné sous les
  répertoires du provider : il n'existe pas quand le provider est inconnu. Le refus est donc nommé et ne publie rien,
  mais n'écrit pas l'état de synchronisation.
- **Rejeu à la main** : `projects add` puis `sync` avec la CLI construite publient une copie d'`openspec-basic` et une
  copie réduite à `morpheus/`, et refusent un répertoire vide (24/12/2026, tâche 7.4 du changement).
- Le provider d'un projet ne se change pas : changer de provider suppose de réenregistrer le répertoire. Aucune
  sélection explicite à l'enregistrement n'existe (décision du mainteneur, Q3).

## Traçabilité

| Exigence | Scénario | Conception | Preuve |
|---|---|---|---|
| R1 | A Structured Markdown workspace is registered | D1, D2, D6 | [`ProjectRegistrationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/provider/ProjectRegistrationTest.java)`#aWorkspaceOnlyOneProviderSupportsIsRegisteredWithThatProvider` ; [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#aStructuredMarkdownWorkspaceIsRegisteredAndSyncedThroughItsOwnProvider` ; [`MorpheusProjectProviderBindingApiServiceContractTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusProjectProviderBindingApiServiceContractTest.java)`#aStructuredMarkdownWorkspaceIsRegisteredAndPublishedThroughTheMarkdownProvider` |
| R1 | The two stores agree | D2, D4 | [`ProjectRegistrationPersistenceParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProjectRegistrationPersistenceParityTest.java)`#bothStoresKeepTheRegisteredProviderAndReadItBackByIdentityByRootAndInTheList` |
| R1 | The same root is registered again | D4 | `ProjectRegistrationTest#aRootThatIsAlreadyRegisteredAnswersItsProjectAndItsProviderWhateverTheCatalogSaysNow` ; `ProjectRegistrationPersistenceParityTest#bothStoresLeaveTheProviderAsItWasWhenTheSameProjectIsPutAgainWithAnother` ; [`ProjectSnapshotImportContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProjectSnapshotImportContractTest.java)`#aPublicationKeepsTheProviderAProjectWasRegisteredWithAndNamesTheOneOfAProjectItRegisters` |
| R2 | A directory without any specification source | D6 | `ProjectRegistrationTest#aWorkspaceNoProviderSupportsIsRefusedUnderItsCodeAndNothingIsPersisted` ; `MorpheusCliTest#aRegistrationRefusedForAnUnsupportedWorkspaceNamesTheCodeAndWhyAndPersistsNothing` ; `MorpheusProjectProviderBindingApiServiceContractTest#aDirectoryWithoutAnySpecificationSourceIsRefusedUnderItsCodeAndNothingIsPersisted` |
| R3 | A workspace with an OpenSpec tree and a Structured Markdown source | D6 | `ProjectRegistrationTest#severalSupportingProvidersRegisterTheOneOfHighestPriorityAndNameTheOthers` ; `MorpheusProjectProviderBindingApiServiceContractTest#aWorkspaceThatTwoProvidersSupportIsRegisteredWithTheOneOfHighestPriorityAndTheOtherIsNamed` |
| R3 | Two supporting providers with the same declared priority | D6 | `ProjectRegistrationTest#providersOfTheSameHighestPriorityAreRefusedNamedAndNothingIsPersisted` ; `#theHighestPriorityDecidesNotTheOrderOfTheIdentifiers` |
| R4 | A database written by the last released schema is upgraded | D3 | [`ReleasedSchemaUpgradeTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/ReleasedSchemaUpgradeTest.java) (provider relu `openspec` après la migration) |
| R5 | The registered provider does not declare the capability | D7 | [`RegisteredProjectWriteCapabilityResolverTest`](../../../morpheus-application/src/test/java/com/morpheus/application/lifecycle/mutation/RegisteredProjectWriteCapabilityResolverTest.java)`#aRegisteredProviderThatDeclaresNoWriteCapabilityMeansNoWriteCapability` |
| R5 | Another provider supports the same root | D7 | `RegisteredProjectWriteCapabilityResolverTest#anotherWriterPackagedBesideTheRegisteredProviderIsNeitherProbedNorAnAmbiguity` |

## Sources

- Changement : `openspec/changes/archive/2026-12-24-publish-a-project-through-the-provider-it-was-registered-with/` (conception D1 à D8).
- Décision : ADR-0178 ; ADR-0169 reste le choix du provider de référence.
- Pages liées : [`project-ingestion-port.md`](project-ingestion-port.md), [`../OPENSPEC_PROVIDER.md`](../OPENSPEC_PROVIDER.md).
