# §5 — Vue des blocs (structure statique)

> **Sources actives** : reactor `pom.xml`, POM des modules, contrats publics,
> tests d'architecture et code du HEAD `main`.

---

## 5.1 Vue conteneurs

Trois couches suffisent pour lire ce diagramme : les adaptateurs dépendent de l'application, l'application dépend du
domaine, jamais l'inverse (§5.3). Le reste est le détail des modules.

```mermaid
flowchart TB
  USER[Utilisateur / client MCP / client HTTP]

  subgraph M[MORPHEUS ENGINE]
    CLI[morpheus-cli\nCLI / launcher]
    MCP[morpheus-mcp\nMCP STDIO]
    API[morpheus-api\nHTTP /api/v1]

    APP[morpheus-application\nservices + ports]
    DOMAIN[morpheus-domain\nmodèle métier]

    PSDk[morpheus-provider-sdk\nSDK provider]
    POS[morpheus-provider-openspec\nOpenSpec]
    PMD[morpheus-provider-markdown\nStructured Markdown]
    PSYN[morpheus-provider-synthetic\ntests]
    PREF[morpheus-provider-reference\nplugin de référence]

    MEM[morpheus-store-memory]
    SQL[morpheus-store-sqlite\nsqlite-jdbc 3.55.0.0]

    MCPT[morpheus-mcp-transport\ntransport MCP borné]
    MINOS[morpheus-integration-minos]
    NEXUS[morpheus-integration-nexus]
  end

  DB[(SQLite)]
  WS[Workspace projet]
  MINOSEXT[MINOS ENGINE]
  NEXUSEXT[NEXUS ENGINE]

  USER --> CLI
  USER --> MCP
  USER --> API

  CLI --> API
  CLI --> MCP
  CLI --> MINOS
  CLI --> NEXUS
  CLI --> POS
  CLI --> PMD
  CLI --> PSDk
  CLI --> SQL
  API -- "ARCH-0162" --> SQL
  API --> PSDk
  MCP -- "ARCH-0162" --> SQL

  CLI --> APP
  MCP --> APP
  API --> APP
  APP --> DOMAIN

  POS --> APP
  PMD --> APP
  PSYN --> APP
  PREF --> PSDk
  PSDk --> APP

  MEM --> APP
  SQL --> APP
  SQL --> DB

  POS --> WS
  PMD --> WS

  MINOS --> APP
  NEXUS --> APP
  MINOS --> MINOSEXT
  NEXUS --> NEXUSEXT

  MCP --> MCPT
  MINOS --> MCPT
  NEXUS --> MCPT
```

Le diagramme exprime les dépendances logiques, pas un ordre de démarrage. Les
providers **OpenSpec** et **Structured Markdown** lisent les formats qu'ils
supportent ; OpenSpec ne doit pas être confondu avec OpenAPI.

Chaque arête entre deux modules est une dépendance de compilation du POM de sa
source, et chaque module atteint par ses arêtes ce que ses POM lui font
atteindre : `BlockViewDependenciesCoherenceTest` le compare. Les providers
intégrés ne dépendent pas du SDK (seuls le plugin de référence, le testkit,
l'adaptateur HTTP et le launcher le compilent) ; la CLI câble le processus et
compile donc chaque adaptateur, `morpheus-api` et `morpheus-mcp`. Les arêtes
`ARCH-0162` sont les exceptions bornées des racines de composition
([ADR-0162](../adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md)) :
`api` et `mcp` construisent le runtime de chaque requête à partir de
`morpheus-store-sqlite`. `api` et `mcp` ne compilent aucun provider : un projet
se publie par le provider avec lequel il a été enregistré, que le launcher leur
remet dans le catalogue des providers embarqués. Une arête vers `morpheus-domain` n'est dessinée que pour
l'application : les autres modules l'atteignent par elle.

---

## 5.2 Reactor Maven

Le parent `morpheus-engine` agrège les modules que son `pom.xml` déclare (le
nombre se compte dans le POM, il ne s'écrit pas ici) :

| Famille | Modules | Responsabilité |
|---------|---------|----------------|
| Domaine | `morpheus-domain` | Modèle métier, value objects, invariants et state machines |
| Application | `morpheus-application` | Use cases, orchestration et ports possédés par MORPHEUS ; accès au disque local, à l'environnement et à l'horloge par des classes nommées, ni SQL, ni JSON, ni processus ([ADR-0150](../adr/ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md)) |
| Provider SDK | `morpheus-provider-sdk`, `morpheus-provider-testkit`, `morpheus-provider-reference` | Contrat d'extension (SPI, paquet `com.morpheus.sdk.provider`) et hôte de plugins (paquet `com.morpheus.sdk.provider.host`, du même module), qualification et plugin de référence |
| Providers | `morpheus-provider-openspec`, `morpheus-provider-markdown`, `morpheus-provider-synthetic` | Adaptation des sources vers les contrats MORPHEUS |
| Stores | `morpheus-store-memory`, `morpheus-store-sqlite` | Persistance derrière les ports applicatifs |
| Transport partagé | `morpheus-mcp-transport` | Transport MCP STDIO borné (paquet `com.morpheus.transport.mcp`), utilisé par le serveur MCP et par les deux intégrations ; il ne dépend d'aucun autre paquet MORPHEUS |
| Intégrations | `morpheus-integration-minos`, `morpheus-integration-nexus` | Passerelles optionnelles vers les moteurs externes, par le transport partagé |
| Surfaces | `morpheus-cli`, `morpheus-mcp`, `morpheus-api` | CLI, MCP STDIO et HTTP |
| Qualification | `morpheus-architecture-tests`, `morpheus-coverage-report` | Invariants et gates d'architecture ; rapport JaCoCo agrégé, mesure canonique de couverture et gate de l'échelle agrégée |

À l'intérieur de `morpheus-api`, chaque rôle est un paquet ([ADR-0155](../adr/ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md)) :
`remote` (serveur remote et modèle d'identité), `local` (serveur local et ses protections), les trois
paquets de routeurs de `routes`, `transport` (plomberie partagée) et le paquet parent, qui porte les
services de l'application. Ces paquets sont sans cycle, dans cet ordre, et les autres modules
n'utilisent que six types de l'adaptateur.

`morpheus-cli` et `morpheus-mcp` séparent de même la distribution des appels et ce qui les sert
([ADR-0149](../adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md)) : le lanceur et le dispatcher de la CLI
dans `com.morpheus.cli`, au-dessus du câblage des serveurs (`launch`) et des classes de capacité (`command`) ; le
serveur MCP dans `com.morpheus.mcp.server`, au-dessus des classes de capacité de `com.morpheus.mcp`. Une commande ou
un outil est servi par la classe de sa famille du manifeste ; un dispatcher ne tient aucun cas d'usage.

Les nombres de classes, paquetages et endpoints ne sont volontairement pas
figés ici : ce sont des métriques volatiles et non des propriétés
architecturales.

---

## 5.3 Règle de dépendance

```mermaid
flowchart LR
  ADAPTERS[Adapters\nCLI / API / MCP / providers / stores / integrations]
  APP[Application\nservices + ports]
  DOMAIN[Domain\nmodèle pur]

  ADAPTERS --> APP --> DOMAIN
```

Règles :

- Le domaine ne dépend ni de l'application ni d'une technologie.
- L'application ne dépend d'aucun adaptateur. Elle n'utilise ni SQL, ni bibliothèque JSON, ni exécution de processus, ni
  réseau, ni fil d'exécution.
- L'application n'atteint le disque local, l'environnement, les flux standard, l'horloge et la réflexion que par des
  classes nommées ([ADR-0150](../adr/ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md)).
- Aucun type propre à un provider n'apparaît dans un contrat public du domaine, et aucun détail d'un store dans le
  domaine.
- La panne d'une intégration optionnelle ne fait perdre aucun fait local.

Le module `morpheus-architecture-tests` vérifie ces frontières de manière
exécutable.

---

## 5.4 Providers

```mermaid
flowchart LR
  WS[Workspace]
  O[morpheus-provider-openspec\nOpenSpec provider]
  M[morpheus-provider-markdown\nStructured Markdown provider]
  X[External provider plugin]
  R[morpheus-provider-reference\nplugin de référence]
  SDK[morpheus-provider-sdk\nProvider SDK]
  APP[morpheus-application\nApplication ingestion]

  WS --> O
  WS --> M
  O --> APP
  M --> APP
  X --> SDK
  R --> SDK
  SDK --> APP
```

Les providers intégrés ne passent pas par le SDK : ils implémentent directement les
ports de l'application ([ADR-0028](../adr/BE-0028-unified-provider-read-contract.md)). Le SDK est la porte
des plugins externes, et le plugin de référence en est le modèle vérifiable.

Un provider déclare le rangement que sa source donne à un changement (`ChangeSourceFiling`) : le provider OpenSpec publie
aussi les changements de `openspec/changes/archive/`, archivés et sans leurs deltas d'exigences. L'application ne lit
aucun chemin pour le savoir, et ses lectures partent des changements non archivés
([lecture des changements historiques](../../developer/specifications/historical-change-reading.md)).

```mermaid
flowchart LR
    subgraph ws["Workspace OpenSpec"]
        actifs["openspec/changes/*"]
        archive["openspec/changes/archive/*"]
    end
    subgraph provider["Providers et plugins"]
        listing["OpenSpecWorkspaceListing"]
        meta["OpenSpecChangeMetadataReader"]
        delta["OpenSpecRequirementDeltaReader"]
    end
    ingestion["ProjectContentIngestion"]
    changes[("snapshot_changes")]
    actifs --> listing
    archive --> listing
    listing -->|"actifs et archivés"| meta
    listing -->|"actifs seulement"| delta
    meta --> ingestion
    delta --> ingestion
    ingestion --> changes
```

Le Provider SDK permet l'ajout de plugins sans exposer des types provider dans
le domaine. Il tient en deux paquets : le SPI qu'un plugin implémente, et l'hôte
qui découvre, active et sonde les plugins, qu'aucun plugin n'atteint
([ADR-0173](../adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md)). L'activation d'un JAR externe reste explicite et sa provenance / son
intégrité sont contrôlées par la baseline de hardening.

---

## 5.5 Stores

```mermaid
flowchart LR
  APP[Application ports]
  MEM[Memory adapters]
  SQL[SQLite adapters]
  DB[(SQLite DB)]

  MEM --> APP
  SQL --> APP
  SQL --> DB
```

`morpheus-store-memory` et `morpheus-store-sqlite` implémentent les mêmes
frontières applicatives lorsque leur capacité le requiert. SQLite est le
seul backend persistant ; il reste encapsulé derrière des ports.

---

## 5.6 Surfaces publiques

Les trois surfaces principales sont :

```text
CLI
MCP STDIO
HTTP /api/v1
```

`contracts/public-surfaces.tsv` est la source de suivi de convergence. La
convergence signifie que les capacités métier restent cohérentes entre les
transports ; elle n'impose pas une représentation protocolaire identique.

---

## 5.7 Intégrations cross-engine

MINOS et NEXUS sont des dépendances **optionnelles** accessibles derrière des
adaptateurs. MORPHEUS conserve sa responsabilité : faits de spécification,
intentions, lifecycle, gouvernance et provenance. Une intégration externe ne
peut pas devenir implicitement la source de vérité des faits publiés.

---

## 5.8 Où commencer à lire le code

| Module | Première classe à ouvrir | Ce qu'on y trouve |
|---|---|---|
| `morpheus-cli` | `MorpheusMain`, puis `MorpheusCli` | le démarrage du processus, puis la distribution des commandes |
| `morpheus-mcp` | `MorpheusMcpServer`, puis `MorpheusMcpToolCatalog` | le serveur MCP, puis la déclaration des outils de lecture |
| `morpheus-api` | `MorpheusHttpServer`, puis `MorpheusRemoteHttpServer` | le serveur local, puis la façade distante |
| `morpheus-application` | `ProjectSynchronization`, `SpecificationKnowledgeStore` | le cas d'usage de synchronisation et le port de persistance |
| `morpheus-domain` | `Requirement`, `ChangeProposal`, `SpecificationVersion` | les types du modèle (§8.1) |
| `morpheus-store-sqlite` | `SqliteOperationRuntime` | les stores SQLite ouverts pour une opération |
| `morpheus-store-memory` | `MemorySpecificationKnowledgeStore` | le même port, en mémoire |
| `morpheus-provider-openspec` | `OpenSpecSpecificationProvider` | la lecture d'un workspace OpenSpec |
| `morpheus-provider-markdown` | `StructuredMarkdownSpecificationProvider` | la lecture de Structured Markdown |
| `morpheus-provider-synthetic` | `SyntheticSpecificationProvider` | un provider réservé aux tests |
| `morpheus-provider-sdk` | `MorpheusProviderPlugin`, puis `ProviderPluginService` | le contrat d'un plugin, puis son hôte |
| `morpheus-provider-testkit` | `ProviderPluginContractAssertions` | les vérifications qu'un plugin doit passer |
| `morpheus-provider-reference` | `ReferenceProviderPlugin` | un plugin complet à imiter |
| `morpheus-mcp-transport` | `BoundedStdioClientTransport`, `BoundedStdioServerTransportProvider` | le transport MCP borné, côté client et côté serveur |
| `morpheus-integration-minos` | `MinosIntegrationRuntime` | le lancement de MINOS |
| `morpheus-integration-nexus` | `NexusIntegrationRuntime` | le lancement de NEXUS |
| `morpheus-architecture-tests` | `LayerDependencyTest` | les règles de couches |
| `morpheus-coverage-report` | `AggregateCoverageGateTest` | le seuil de couverture agrégée |

Une demande suit toujours le même chemin. La surface la reçoit et la confie à la classe de capacité ou au routeur de sa
famille ([ADR-0149](../adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md) pour la CLI et
MCP). Une racine de composition nommée ouvre les stores SQLite
([ADR-0162](../adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md)).
Un cas d'usage de l'application fait le travail par ses ports, et la surface met le résultat en forme.
