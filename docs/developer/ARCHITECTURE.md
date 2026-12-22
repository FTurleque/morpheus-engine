# Architecture MORPHEUS

Cette page décrit l’architecture logique et technique active après **M20 / MORPHEUS 1.0.0**.

## 1. Vue système

MORPHEUS reçoit des sources de spécification, les normalise dans un modèle indépendant des providers, compose plusieurs contributions, publie des snapshots versionnés et expose requêtes, traçabilité, qualité, analyse et lifecycle contrôlé.

```mermaid
flowchart LR
    SRC[Sources / workspaces] --> PROVIDERS[Providers]
    PROVIDERS --> NORM[Normalisation MORPHEUS]
    NORM --> COMP[Composition provider-neutral]
    COMP --> APP[Services applicatifs]
    APP --> DOMAIN[Domain model]
    APP --> SNAP[KnowledgeSnapshot / SpecificationVersion]
    SNAP --> STORE[(Memory / SQLite)]

    CLI[CLI] --> APP
    MCP[MCP STDIO] --> APP
    API[HTTP /api/v1] --> APP

    APP -->|port| MINOS[MINOS adapter]
    APP -->|port| NEXUS[NEXUS adapter]
    MINOS -->|MCP STDIO| MINOSRT[MINOS process]
    NEXUS -->|MCP STDIO| NEXUSRT[NEXUS process]
    JARVIS[JARVIS] -->|facts / decisions| API
```

Providers réels qualifiés : **OpenSpec + Structured Markdown**. Synthetic reste un provider de test.

## 2. Architecture en couches

```text
adapters -> application -> domain
```

Règles exécutables :

```text
domain -X-> adapters
application -X-> adapters
provider-specific types -X-> domain/application contracts
API -X-> CLI/MCP/integration
MORPHEUS -X-> com.jarvis.*
MINOS integration -X-> com.minos.*
NEXUS integration -X-> com.nexus.*
```

Ces frontières sont couvertes par `morpheus-architecture-tests` : **182/182 PASS** au gate M20 sur Windows et Linux.

## 3. Modules Maven

```text
morpheus-domain
morpheus-application
morpheus-provider-sdk
morpheus-provider-testkit
morpheus-provider-reference
morpheus-provider-openspec
morpheus-provider-markdown
morpheus-provider-synthetic
morpheus-store-memory
morpheus-store-sqlite
morpheus-mcp-transport
morpheus-integration-minos
morpheus-integration-nexus
morpheus-mcp
morpheus-api
morpheus-cli
morpheus-architecture-tests
morpheus-coverage-report
```

La liste suit le bloc `<modules>` du `pom.xml` racine, qui fait foi.

### Coordonnées Maven et namespace Java

| Identité | Valeur |
|---|---|
| Produit | MORPHEUS |
| Dépôt | `morpheus-engine` |
| `groupId` Maven | `io.github.fturleque` |
| Artefact racine et distribution | `morpheus-engine` |
| Préfixe des modules Maven | `morpheus-` |
| Namespace Java racine | `com.morpheus` |

Le `groupId` et le package Java diffèrent parce qu'ils répondent à deux besoins. Le `groupId` dit qui publie : il
désigne le propriétaire GitHub, ne revendique aucun domaine DNS tiers et reste stable si le dépôt change de nom. Le
package dit de quel produit il s'agit, sans exposer GitHub, le dépôt, le backend ni un provider. Ont été écartés
`io.github.fturleque.morpheus` (verbeux, lié à l'hébergement), `com.morpheus.engine` (`engine` n'apporte rien au domaine)
et des packages sans racine commune comme `domain.*` (collisions).

Règles pour un nouveau module ou une nouvelle classe :

- `groupId` `io.github.fturleque`, `artifactId` préfixé par `morpheus-`, classes de production sous `com.morpheus` ;
- le nom du dépôt n'apparaît pas dans un package métier ;
- `com.morpheus.domain` ne contient aucun type SQLite ou JDBC ;
- HTTP et MCP exposent des DTO explicitement versionnés, jamais un nom de classe Java comme type public : le code interne
  se réorganise ainsi sans casser un protocole.

`LayerDependencyTest` tient les frontières de packages et `ModulePackageCorrespondenceTest` le paquet racine de chaque
module ; la revue vérifie le reste.

## 4. Identité

```text
DomainIdentity != EntityVersionId != SourceLocator != ExternalReference
provider identifier != DomainIdentity
source path != identity
```

- `DomainIdentity` : identité logique stable MORPHEUS ;
- `EntityVersionId` : occurrence/version ;
- `SourceLocator` : emplacement source ;
- `ExternalReference` : lien vers une ressource externe ;
- provider identifier : identité dans l’espace du provider, jamais identité métier MORPHEUS.

## 5. Temporalité et snapshots

```text
TemporalState = CURRENT | PROPOSED | HISTORICAL
SpecificationVersion != KnowledgeSnapshot
```

Lifecycle snapshot :

```mermaid
stateDiagram-v2
    [*] --> BUILDING
    BUILDING --> VALIDATING
    VALIDATING --> READY: valide
    VALIDATING --> FAILED: invalide
    READY --> ACTIVE: activation atomique
    ACTIVE --> RETIRED: nouveau ACTIVE
```

Invariants :

```text
PROPOSED never leaks into CURRENT
failed candidate != partial ACTIVE exposure
published history = RETIRED* -> ACTIVE
APPLY != PROMOTE != ACTIVATE
```

## 6. Lifecycle métier et controlled write

États métier :

```text
DRAFT
PROPOSED
SPECIFIED
DESIGNED
PLANNED
IMPLEMENTING
VERIFYING
COMPLETED
ARCHIVED
ABANDONED
```

Évaluation :

```text
ALLOWED | BLOCKED | UNKNOWN | REQUIRES_INPUT
```

Mutation contrôlée :

```text
WRITE_CHANGE
confirmation
expectedRevision / CAS
idempotencyKey
transition evaluation
audit append-only
```

Invariants :

```text
transition evaluation != lifecycle mutation
READ_CHANGES != WRITE_CHANGE
ALLOWED != applied
published snapshot != operational lifecycle state
stale revision != overwrite
idempotent retry != duplicate mutation/audit
```

## 7. Acceptance et contraintes

```text
Scenario != AcceptanceCriterion
AcceptanceCriterion != Test
Test existence != VERIFIED
Evidence != assertion
UNKNOWN != FAILED
UNKNOWN != BLOCKED
applicable != blocking
warning != blocker
severity != blocking policy
constraint text != executable policy
```

## 8. Composition multi-provider

```mermaid
flowchart TB
    O[OpenSpec] --> PC1[ProviderContribution]
    M[Structured Markdown] --> PC2[ProviderContribution]
    PC1 --> C[MultiProviderCompositionService]
    PC2 --> C
    C --> P[Precedence policy]
    P --> R[Composed result]
    C --> F[Explicit conflicts]
    R --> S[CompositionSnapshotState]
    F --> S
    S --> MEM[Memory]
    S --> SQL[SQLite]
```

Propriétés obligatoires :

```text
provider ownership explicit
same logical entity may have multiple provider observations
precedence explicit
provenance preserved
non-selected candidates preserved
conflicts queryable
optional provider absence non-fatal
required provider absence explicit failure
```

```text
precedence != provenance erasure
conflict != silent last-write-wins
ambiguous continuity must be surfaced
```

## 9. Intégrations cross-engine

```text
MORPHEUS = specification facts + intent + lifecycle rules
           + controlled state invariants + provider composition facts
MINOS    = code intelligence
NEXUS    = context selection / ranking / fusion / compression
JARVIS   = sequencing / orchestration / action choice
```

MINOS et NEXUS sont optionnels et consommés via adapters. JARVIS n’est jamais embarqué et reste propriétaire du choix/séquencement d’actions.

## 10. Surfaces

MORPHEUS expose trois surfaces principales :

```text
CLI
MCP STDIO
HTTP /api/v1
```

La roadmap M21 introduit explicitement un objectif de **surface convergence** : les mêmes capacités métier doivent rester cohérentes entre transports sans imposer la même forme technique à chaque transport.

```text
surface parity != same transport shape
read surface != write capability
```

Dans la CLI, chaque sous-commande partage le même socle d'arguments, dans `com.morpheus.cli.command` : `GlobalArgs`
lit les options globales et le jeton de commande, `CommandOptions` analyse les options d'une sous-commande à partir de
ce qu'elle déclare (options à une valeur, options répétées, drapeaux) et refuse de la même façon toute saisie mal
formée, et `CliErrorLine` écrit la ligne d'erreur `MORPHEUS error [<code>]: <message>` et le texte d'un échec. Une
sous-commande n'en garde pas de copie privée : `CliArgumentBaseArchitectureTest` et
`CliOptionParsingRefusesUnknownOptionsTest` la refusent, et `CliOptionRefusalTableTest` exécute chaque saisie mal formée
sur chaque sous-commande.

## 11. Persistance

Backends :

```text
Memory
SQLite
```

La persistance reste derrière les ports applicatifs. Les observations live externes ne mutent jamais implicitement les snapshots publiés.

## 12. Distribution MORPHEUS 1.0

M20 ajoute une séparation produit/état persistante.

Windows programme :

```text
%LOCALAPPDATA%\Programs\MORPHEUS
```

Windows état :

```text
%LOCALAPPDATA%\MORPHEUS\data
%LOCALAPPDATA%\MORPHEUS\config
%LOCALAPPDATA%\MORPHEUS\logs
%LOCALAPPDATA%\MORPHEUS\backups
```

Linux utilise XDG data/config/state.

Artefacts :

```text
MORPHEUS-1.0.0-windows-x64-setup.exe
morpheus-1.0.0-windows-x64.zip
morpheus-1.0.0-linux-x64.tar.gz
+ SHA-256 companions + release manifests
```

Le runtime Java est embarqué. Aucun JDK utilisateur n’est requis.

```text
program != persistent state
upgrade != reset knowledge store
uninstall != delete knowledge store
```

## 13. Baseline de preuve

```text
Code qualifié   9199ed43c4bd8596a97db055eeff17ae31399eb8
Merge M20       75d0b82ab0c960692db2fee1ced146fa6547fd4a
Tests           454/454 PASS Windows + Linux
Architecture    182/182 PASS Windows + Linux
Reactor         14/14 SUCCESS
Packaging       PASS Windows + Linux
```

Preuve autoritative : [`../project/validation/VALIDATION_M20.md`](../project/validation/VALIDATION_M20.md).

## 14. Direction post-M20

La trajectoire active est [`../project/roadmap/POST_M20_EVOLUTION.md`](../project/roadmap/POST_M20_EVOLUTION.md).

Le prochain jalon est **M21 — Production Integrity & Surface Convergence**. Les évolutions ultérieures doivent préserver toutes les frontières ci-dessus.