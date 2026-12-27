# Architecture observée, 27 décembre 2026

Relevé par script dans les POM et les sources à `b808fef3`, sans build ni ArchUnit.

## Volumes

| Module | Rôle | Classes | Lignes |
|---|---|---|---|
| `morpheus-domain` | modèle pur | 90 | 3062 |
| `morpheus-application` | ports et cas d’usage | 355 | 26315 |
| `morpheus-provider-sdk` | SPI des providers et hôte de plugins par processus | 20 | 2188 |
| `morpheus-provider-testkit` | kit de contrat pour auteurs de plugins | 1 | 155 |
| `morpheus-provider-reference` | plugin de référence | 3 | 204 |
| `morpheus-provider-openspec` | provider OpenSpec (référence) | 14 | 2773 |
| `morpheus-provider-markdown` | provider Structured Markdown | 3 | 673 |
| `morpheus-provider-synthetic` | provider de vérification (portée test) | 4 | 1204 |
| `morpheus-store-memory` | store en mémoire (vérification) | 10 | 1672 |
| `morpheus-store-sqlite` | store SQLite, schéma et migrations | 28 | 9012 |
| `morpheus-mcp-transport` | transport MCP STDIO borné partagé | 14 | 1945 |
| `morpheus-integration-minos` | client MCP de MINOS | 7 | 587 |
| `morpheus-integration-nexus` | client MCP de NEXUS | 7 | 531 |
| `morpheus-mcp` | serveur MCP STDIO | 35 | 4315 |
| `morpheus-api` | adaptateur HTTP local et distant | 91 | 10736 |
| `morpheus-cli` | CLI et câblage du processus | 45 | 6714 |
| `morpheus-architecture-tests` | gates d’architecture (aucune source principale) | 0 | 0 |
| `morpheus-coverage-report` | agrégation de couverture (aucune source) | 0 | 0 |

Points d'entrée : 84 commandes CLI, 62 outils MCP, 81 routes HTTP. Stockage : 50 tables, 29 migrations. 60 ADR en vigueur.

## Graphe des modules

Les flèches vont du module qui dépend vers celui dont il dépend. En pointillé, les exceptions aux couches. Les arêtes vers `morpheus-domain`, que tout adaptateur ou presque possède, sont omises sauf celle d'`application`.

```mermaid
flowchart TD
  domain["morpheus-domain<br/>90 classes, 3062 lignes"]
  application["morpheus-application<br/>355 classes, 26315 lignes"]
  provider_sdk["morpheus-provider-sdk<br/>20 classes, 2188 lignes"]
  provider_testkit["morpheus-provider-testkit<br/>1 classes, 155 lignes"]
  provider_reference["morpheus-provider-reference<br/>3 classes, 204 lignes"]
  provider_openspec["morpheus-provider-openspec<br/>14 classes, 2773 lignes"]
  provider_markdown["morpheus-provider-markdown<br/>3 classes, 673 lignes"]
  provider_synthetic["morpheus-provider-synthetic<br/>4 classes, 1204 lignes"]
  store_memory["morpheus-store-memory<br/>10 classes, 1672 lignes"]
  store_sqlite["morpheus-store-sqlite<br/>28 classes, 9012 lignes"]
  mcp_transport["morpheus-mcp-transport<br/>14 classes, 1945 lignes"]
  integration_minos["morpheus-integration-minos<br/>7 classes, 587 lignes"]
  integration_nexus["morpheus-integration-nexus<br/>7 classes, 531 lignes"]
  mcp["morpheus-mcp<br/>35 classes, 4315 lignes"]
  api["morpheus-api<br/>91 classes, 10736 lignes"]
  cli["morpheus-cli<br/>45 classes, 6714 lignes"]
  api --> application
  api -.-> provider_sdk
  api -.-> store_sqlite
  application --> domain
  cli --> api
  cli --> application
  cli --> integration_minos
  cli --> integration_nexus
  cli --> mcp
  cli --> provider_markdown
  cli --> provider_openspec
  cli --> provider_sdk
  cli --> store_sqlite
  integration_minos --> application
  integration_minos --> mcp_transport
  integration_nexus --> application
  integration_nexus --> mcp_transport
  mcp --> application
  mcp --> mcp_transport
  mcp -.-> store_sqlite
  provider_markdown --> application
  provider_openspec --> application
  provider_reference --> application
  provider_reference --> provider_sdk
  provider_sdk --> application
  provider_synthetic --> application
  provider_testkit --> application
  provider_testkit --> provider_sdk
  store_memory --> application
  store_sqlite --> application
```

## Exceptions, toutes nommées

| De | Vers | ADR | Raison | Classes |
|---|---|---|---|---|
| `morpheus-api` | `morpheus-store-sqlite` | ARCH-0162 | racines de composition nommées : runtime de chaque requête, sauvegarde et bail du serveur distant | `ApiRuntime`, `MorpheusRemoteHttpServer`, `MorpheusRemoteHttpServerBootstrap` |
| `morpheus-mcp` | `morpheus-store-sqlite` | ARCH-0162 | racine de composition nommée : runtime de chaque appel d’outil | `MorpheusMcpRuntime` |
| `morpheus-api` | `morpheus-provider-sdk` | SEC-0173 | routes provider-plugins : découverte et sonde épinglée | `MorpheusProviderPluginApiService` |
| `morpheus-mcp` | `morpheus-mcp-transport` | ARCH-0165 | le serveur MCP emploie le transport STDIO partagé | `MorpheusMcpServer` |
| `com.morpheus.domain.requirement` | `com.morpheus.domain.scenario` | ARCH-0162 | cycle de paquets nommé : un delta porte ses scénarios, un scénario nomme son exigence | `RequirementDelta` |
| `com.morpheus.application.query.dsl` | `com.morpheus.application.query.saved` | ARCH-0162 | cycle de paquets borné par une liste exacte d’arêtes | `QueryPublicViews` |
| `com.morpheus.store.sqlite.runtime` | `com.morpheus.store.sqlite.adapter` | ARCH-0177 | cycle de paquets borné : arêtes listées du runtime vers les stores | `SqliteOperationRuntime`, `SqliteServerMaintenance` |

## Lecture

- Aucun cycle de modules. Les trois cycles de paquets sont nommés et bornés par une règle.
- Le lot 1.2.5 a unifié la synchronisation, le rapport qualité et l'analyse d'un changement : un seul assemblage chacun dans `application`. `composition sync` est resté dehors (AUD-ARC-36).
- L'écart n'est plus dans les couches mais dans les bords : trois transports qui répondent différemment au même cas (AUD-ARC-35, 37, 38, 40) et projettent deux fois les mêmes réponses (AUD-ARC-39).
- Fichier principal le plus long : `SqlitePolicyPackStore`, 764 lignes. Aucun constat retenu.
