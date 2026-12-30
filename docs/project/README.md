# Suivi du projet MORPHEUS

Cet espace sert à **piloter et auditer** le projet. Il ne sert ni à utiliser MORPHEUS ([`../user/`](../user/README.md)) ni à le développer ([`../developer/`](../developer/README.md)).

| Dossier | Contenu | Nature |
|---|---|---|
| [`governance/`](governance/README.md) | [roadmap courante](governance/ROADMAP.md), [autorité documentaire](governance/DOCUMENTATION_STATUS.md), plan de cadrage | actif |
| [`roadmap/`](roadmap/README.md) | plans d'exécution des jalons, consolidations et releases (`*_EXECUTION.md`) | daté |
| [`validation/`](validation/README.md) | preuves de sortie (`VALIDATION_*.md`) et [procédure de qualification de release](validation/RELEASE_QUALIFICATION.md) | daté, sauf la procédure |
| [`audits/`](audits/README.md) | audits du dépôt, un relevé par date | daté |
| [`sprints/`](sprints/campaigns/) | manifestes de campagne et tableaux de suivi des sprints, écrits par FURY (`SUIVI.md`) | daté |
| [`fury.md`](fury.md) | fiche des agents d'une campagne FURY : contrôles, relecteurs et pièges de ce dépôt | actif |
| [`history/adr/`](history/adr/README.md) | décisions retirées du registre des ADR, avec leur sort | archivé |
| [`history/REQUALIFICATIONS_COUVERTURE.md`](history/REQUALIFICATIONS_COUVERTURE.md) | mesures et raisons de chaque hausse de ratchet de couverture | daté |
| [`history/DETTES_ET_RISQUES_CLOS.md`](history/DETTES_ET_RISQUES_CLOS.md) | analyses des dettes et des risques clos, sorties du registre | daté |
| [`history/ROADMAP_2026-12-27.md`](history/ROADMAP_2026-12-27.md) | feuille de route par jalon, dans son état du 27 décembre 2026 | daté |
| [`product/`](product/README.md) | cahier des charges, cas d'usage, MVP — cadrage C0 | daté |
| [`research/`](research/) | études et expériences M0 qui ont fondé les premières ADR | daté |
| [`ECOSYSTEME.md`](ECOSYSTEME.md) | place de MORPHEUS parmi MINOS, NEXUS et JARVIS, cadrage C0 | daté |

## Relevés datés

Un document daté dit ce qui a été décidé ou constaté à un SHA ou à une date. Il n'est jamais réécrit pour lui attribuer un résultat, une commande ou un chemin postérieur. Pour l'état courant, [`governance/ROADMAP.md`](governance/ROADMAP.md) prévaut.

En conséquence, les relevés antérieurs au 11 octobre 2026 citent dans leur prose les chemins de l'ancienne arborescence. Leurs liens ont été recalculés ; leur texte ne l'a pas été. Correspondance :

| Chemin cité | Emplacement actuel |
|---|---|
| `docs/adr/` | `docs/architecture/adr/` |
| `docs/architecture/adr/archive/` | `docs/project/history/adr/` |
| `docs/openapi/` | `docs/developer/reference/openapi/` |
| `docs/reference/` | `docs/developer/reference/` |
| `docs/contracts/` | `docs/developer/reference/contracts/` |
| `docs/domain/` | `docs/developer/reference/domain/` |
| `docs/release/` | `docs/user/release-notes/` |
| `docs/governance/` | `docs/project/governance/` |
| `docs/roadmap/` | `docs/project/roadmap/` |
| `docs/validation/` | `docs/project/validation/` |
| `docs/audits/`, `docs/audit/` | `docs/project/audits/` |
| `docs/research/` | `docs/project/research/` |
| `docs/product/` | `docs/project/product/` |
| `docs/ECOSYSTEME.md` | `docs/project/ECOSYSTEME.md` |

`docs/user/`, `docs/developer/` et `docs/architecture/` n'ont pas changé d'emplacement.

Les relevés datés citent aussi des sources des adaptateurs par leur chemin. Une source rangée depuis dans un sous-paquet de son module :

| Chemin cité | Emplacement actuel |
|---|---|
| `morpheus-api/src/{main,test}/java/com/morpheus/api/MorpheusRemote*.java`, `Remote*.java` | même module, paquet `com.morpheus.api.remote` |
| `morpheus-api/src/{main,test}/java/com/morpheus/api/MorpheusHttpServer.java`, `MorpheusLocalHttpServerBootstrap.java`, `Loopback*.java`, `*ProtectedHttpServer.java`, `DatabaseWorkOffloadingHttpServer.java`, `DatabaseCallWorkers.java`, `MorpheusInternalCapability.java`, `LocalAdmissionTest.java`, `LocalResponseSecurityHeadersTest.java` | même module, paquet `com.morpheus.api.local` |
| `morpheus-api/src/{main,test}/java/com/morpheus/api/MorpheusHttp*.java` hors `MorpheusHttpServer.java`, `HttpQueryBudget.java`, `HttpRequestBodyReader*.java`, `TimedBounded*.java`, `ApiFailure.java`, `BoundaryFailureMessage.java`, `JsonMediaType.java`, `PagedEnvelope.java`, `UnforeseenFailureTrace.java`, `ApiEnvelopeNullContractTest.java` | même module, paquet `com.morpheus.api.transport` |
| `morpheus-api/src/main/java/com/morpheus/api/Morpheus{Composition,Diagnostics,ExternalReference,IntegrationStatus,ProviderPlugin,Root,Specifications,Versions}HttpRoutes.java` | même module, paquet `com.morpheus.api.routes.bodiless` |
| `morpheus-api/src/main/java/com/morpheus/api/Morpheus{Changes,Portfolio,ProjectRoot,ProjectSync,Requirements}HttpRoutes.java`, `ProjectRegistrationRequest.java`, `SyncRequest.java` | même module, paquet `com.morpheus.api.routes.shareddecoder` |
| `morpheus-api/src/main/java/com/morpheus/api/Morpheus{Policy,PolicyManagement,Query,Reasoning}HttpRoutes.java`, `morpheus-api/src/test/java/com/morpheus/api/ExtensionRoutes*Test.java` | même module, paquet `com.morpheus.api.routes.owncontext` |
