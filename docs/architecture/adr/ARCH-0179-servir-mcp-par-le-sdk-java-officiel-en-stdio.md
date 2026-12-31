---
id: ARCH-0179
title: "Servir MCP par le SDK Java officiel en STDIO, avec des outils de lecture qui disent l'absence"
domain: architecture
rules: false
---

# Servir MCP par le SDK Java officiel en STDIO, avec des outils de lecture qui disent l'absence

## Context

MORPHEUS sert ses capacités à des agents par MCP, depuis une distribution native qui embarque son runtime Java. Cette
surface ne doit apporter ni serveur web, ni framework, ni seconde pile métier. Un agent tient pour un fait ce qu'un
outil lui rend : un outil qui comble une absence par une valeur inventée lui transmet un faux fait.

### Critères de décision

1. L'agent distingue ce que MORPHEUS sait de ce qu'il ne sait pas. Ce critère prime pour les réponses.
2. Le protocole, sa négociation et la validation des arguments suivent l'implémentation de référence.
3. Servir MCP ne demande rien d'autre que la distribution locale.

### Alternatives

- **Écrire le protocole MCP à la main** — MORPHEUS devrait en suivre seul la négociation et les évolutions. Analyse du
  2026-12-22.
- **Servir MCP par HTTP (Streamable HTTP ou SSE)** — un serveur et une surface réseau de plus pour un usage local. Le
  SDK le laisse possible plus tard sans toucher au domaine. Étudiée à l'époque (ADR-0062).
- **Combler une absence par une valeur déduite** — un critère d'acceptation tiré d'un scénario, ou un état de cycle de
  vie supposé, serait lu comme un fait. Étudiée à l'époque (ADR-0063).

### Versions et transport

`mcp-bom` est importé dans le `<dependencyManagement>` du POM racine ; `reactor-bom` y décide de la version de Reactor
résolue. MORPHEUS tient une ligne Reactor qui reçoit encore des correctifs et sur laquelle la version du SDK est
qualifiée (`DependencyLineCurrencyTest`). `BoundedStdioServerTransportProvider` implémente le
`McpServerTransportProvider` du SDK, dont le transport STDIO ne borne ni les trames ni la durée d'un handler.

### Ce que lit un outil

Les lectures portent sur le snapshot publié : spécification, exigences, changements, contraintes, critères, décisions,
tâches, traçabilité, contextes, statut et blocages d'un changement, fraîcheur. `get_specification_context` n'agrège que
les relations `AFFECTS` persistées. `get_blocking_conditions` réutilise `ChangeCompletenessService` et les faits
tri-état de qualité (ADR-0124).

### Profils du catalogue

`morpheus mcp --stdio --tools core|all` choisit les outils servis. `all`, le défaut, sert tout le catalogue ; `core` en
sert une partie, et le [guide des clients](../../user/MCP_CLIENTS.md#outils-absents-de-core) liste les outils qu'il ne
sert pas. Un profil réduit ce qu'un modèle se voit proposer, ce n'est pas un contrôle d'accès. Le comportement est
spécifié dans `openspec/specs/mcp-tool-profile/spec.md`.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

MORPHEUS sert MCP par le SDK Java officiel, en STDIO seulement, et ses outils de lecture nomment ce qui manque : un
agent n'a pas d'autre moyen de distinguer un fait d'une absence.

1. **SDK** : `io.modelcontextprotocol.sdk`, par son BOM `mcp-bom`, modules `mcp-core` et `mcp-json-jackson3`, version de
   la propriété `mcp-sdk.version` du POM racine.
2. **Serveur** : `McpServer.sync(...)` dans `MorpheusMcpServer`, sur `BoundedStdioServerTransportProvider`
   (`morpheus-mcp-transport`), borné selon ADR-0106. Seule la capacité `tools` est annoncée.
3. **Arguments** : `validateToolInputs(true)` ; le SDK refuse un argument hors schéma avant tout handler.
4. **Exclus** : Spring, conteneur de servlets, transports MCP Streamable HTTP et SSE, Docker.
5. **Flux** : la sortie standard ne porte que les trames JSON-RPC ; tout diagnostic va sur la sortie d'erreur.
6. **Catalogue** : `contracts/public-surfaces.tsv` donne les outils servis et leur intention.
7. **Outil `READ`** : valider les arguments, résoudre l'état `ACTIVE` ou courant, appeler un service ou un port
   existant de l'application, rendre une réponse déterministe. Ni mutation, ni règle métier dans l'adaptateur.
8. **Absence** : un `Scenario` n'est jamais un `AcceptanceCriterion`, ni un test un fait d'acceptance.
   `get_acceptance_criteria` rend les seuls critères persistés (ADR-0081), statut et preuves compris, ou une page vide.
   `get_change_status` rend `status = UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT` et
   `lifecycleState = UNAVAILABLE`, sans rien inférer.
9. **Réponses** : vues compactes et JSON canonique (ADR-0123) quand c'est possible ; une vue propre à MCP reste
   déterministe, ordonnée et liée au snapshot.

Périmètre : `morpheus-mcp`, `morpheus-mcp-transport`. Hors périmètre : outils `WRITE` (ADR-0187), échecs (ADR-0102).

## Do's and Don'ts

### Do

- Déclarer chaque outil dans `contracts/public-surfaces.tsv` avec son intention.
- Garder `validateToolInputs(true)` et des schémas d'entrée stricts et bornés.
- Résoudre un outil `READ` contre le snapshot `ACTIVE`, par un service ou un port existant.
- Rendre une absence par un statut nommé ou une collection vide.

### Don't

- Ne pas écrire de journal, de trace ou de message humain sur la sortie standard du processus MCP.
- Ne pas exposer MCP par Streamable HTTP ni par SSE sans nouvelle décision.
- Ne pas déclarer de version du SDK dans un POM de module.
- Ne pas muter un état ni réimplémenter une règle métier dans un handler `READ`.
- Ne pas présenter un `Scenario` ou la présence d'un test comme un critère d'acceptation.
- Ne pas inférer un état de cycle de vie que le snapshot publié ne porte pas.
- Ne pas recopier le total des outils servis.

## Consequences

### Positive

- L'implémentation de référence maintient le protocole ; le domaine ignore le transport.
- CLI, MCP et HTTP partagent les mêmes règles métier.
- Un agent sait quand MORPHEUS ne sait pas.

### Negative

- MORPHEUS maintient son propre fournisseur de transport borné et sa ligne Reactor.
- Un agent doit traiter des statuts d'indisponibilité au lieu d'une valeur prête à l'emploi.

### Risks

- Une écriture accidentelle sur la sortie standard corrompt le flux JSON-RPC du client.
- Aucun test ne vérifie la justesse de la colonne `intent` : un outil qui écrit, déclaré `READ`, ne serait vu qu'en
  revue.

### Réversibilité

Le SDK et le transport sont confinés à deux modules : les remplacer laisse l'application intacte. Les noms d'outils et
leurs réponses sont un contrat public, dont le changement casse les agents clients.

## Compliance and Enforcement

### Automated Enforcement

- `McpFailureContractTest#theServerArmsSchemaValidationForEveryToolItServes` (`morpheus-mcp`) : arguments validés.
- `MorpheusMcpStdioIntegrationTest` (`morpheus-cli`) : négociation, `tools/list`, `tools/call` et refus d'un argument
  invalide sur un vrai processus STDIO.
- `OperationalSlf4jServiceProviderTest` (`morpheus-cli`) : journal opérationnel sur la sortie d'erreur, sortie standard
  vide, dans un processus réel.
- `McpClientIntegrationArchitectureTest` (`morpheus-architecture-tests`) : aucun `docker` dans l'intégration des
  clients MCP.
- `PublicSurfaceManifestCoversEveryServedToolTest` (`morpheus-architecture-tests`) : outils servis et manifeste en
  bijection.
- `CatalogueToolsAnswerTest#executesEntireReadOnlyCatalogWithoutInventingUnavailableSemantics` (`morpheus-mcp`) :
  page de critères vide, scénario jamais relabellisé, `lifecycleState` `UNAVAILABLE`.
- `MorpheusMcpToolCatalogTest` (`morpheus-mcp`) : schémas d'entrée stricts et bornés.

### Manual Enforcement

- La revue vérifie l'absence de Spring, de conteneur de servlets et de transport MCP HTTP ou SSE.
- La revue vérifie qu'un handler `READ` ne mute rien et que l'intention déclarée est juste.

## References

- Changement OpenSpec : `openspec/changes/archive/2026-12-15-decide-the-reactor-line-the-mcp-transport-runs-on/`,
  `openspec/changes/archive/2026-12-15-tie-the-mcp-sdk-version-to-the-reactor-line-it-is-qualified-on/`.
- Vues arc42 : [section 2, contraintes](../arc42/02-contraintes.md),
  [section 3, contexte](../arc42/03-contexte-perimetre.md), [section 4, stratégie](../arc42/04-strategie-solution.md),
  [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [serveur MCP](../../developer/MCP.md), [VALIDATION_M10](../../project/validation/VALIDATION_M10.md).
- Remplace : [ADR-0062](../../project/history/adr/ARCH-0062-official-java-mcp-sdk-and-native-stdio.md),
  [ADR-0063](../../project/history/adr/ARCH-0063-read-only-mcp-tool-contract.md) · Remplacé par : —
- [ADR-0106](BE-0106-inbound-bound-is-defensive-outbound-bound-is-a-defect.md) (bornes du transport),
  [ADR-0133](GEN-0133-toolchain-java-21-et-maven-wrapper.md) (Java 21 et Maven),
  [ADR-0181](ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) (MORPHEUS client de MINOS et NEXUS),
  [ADR-0185](GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) (distribution native).
