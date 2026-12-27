---
id: BE-0106
title: "Une borne entrante est défensive, une borne sortante est un défaut interne"
domain: backend
rules: false
---

# Une borne entrante est défensive, une borne sortante est un défaut interne

## Context

Le transport MCP STDIO (`morpheus-mcp-transport`) sert le serveur MORPHEUS et les clients des pairs MINOS et NEXUS. Il
borne la taille d'une trame (`BoundedStdioServerTransportProvider.DEFAULT_MAX_FRAME_BYTES`) et la durée d'un handler. La
réaction au dépassement d'une borne pose quatre problèmes :

- fermer la session sur une réponse trop grosse ferait tomber le serveur à chaque nouvel essai de la même requête ;
- un superviseur doit distinguer, par le code de sortie, une fin propre d'un arrêt en échec ;
- retenir toute `ProcessHandle` observée chez un pair coûte un appel système par poignée et par tick, donc croît avec
  l'historique du pair ;
- la boucle de lecture traite les messages un par un, donc un handler sans fin la bloque ; or une opération de pair
  enchaîne plusieurs requêtes (`initialize`, `tools/list` paginé, un ou plusieurs `tools/call`), que le SDK ne borne
  qu'une à une.

### Critères de décision

1. Qui est en faute paie : un pair hostile ou cassé perd sa session, pas le client d'un défaut de MORPHEUS. Ce critère
   prime.
2. Un refus est dit, jamais remplacé par une vérité partielle.
3. L'ordre séquentiel des réponses reste garanti, sans mémoire non bornée.

### Alternatives

Étudiées à l'époque de la décision :

- **Relever `DEFAULT_MAX_FRAME_BYTES`** — déplace le seuil, garde le comportement au seuil.
- **Tronquer la réponse** — présente une vérité partielle comme complète.
- **Nommer dans le transport l'outil à utiliser** — il ne connaît aucun catalogue, et le nom serait faux pour une autre
  collection ou côté client.
- **Exposer la cause terminale comme `Throwable` public** — elle peut porter du texte du pair ; un booléen suffit.
- **Libérer les poignées vivantes au-delà d'un plafond** — casserait la terminaison des descendants vivants.
- **Répondre une erreur au même `id` après un handler trop long, et continuer** — `future.cancel(true)` n'arrête pas un
  handler qui ignore l'interruption : il écrirait plus tard une seconde réponse, sauf à retenir les `id` répondus.
- **Abaisser le délai configurable des pairs** — retire un réglage publié, casse des configurations valides et laisse la
  pagination de `tools/list` non bornée.
- **Borner chaque requête par le temps restant** — le client synchrone du SDK fixe son délai à la construction.

### Trame hors borne

Entrante, `readLine(maxMessageBytes)` lève l'exception et la boucle échoue fermé. Sortante côté serveur, la réponse est
remplacée par une erreur de taille fixe, complétée par un texte d'orientation que fournit la couche qui connaît le
catalogue ; celui de `MorpheusMcpServer` conseille un `limit` plus petit puis `offset`. Le substitut ne dépasse la borne
que si le pair a choisi un `id` proche d'elle. Une trame sans requête en attente (notification, requête du serveur,
réponse sans `id`) n'a personne à qui répondre : son refus est journalisé. Côté client, c'est toujours le cas :
`sendMessage` rattrape `OutboundMessageRefusedException` avant la branche `IOException` qui échoue fermé. Le client
n'enregistre aucune capacité (`roots`, `sampling`) qui répondrait à une requête du pair ; si cela change, la
substitution se décide avec la capacité.

Une page d'une seule spécification dont la description dépasse à elle seule la borne reste refusée par
`MCP_RESPONSE_TOO_LARGE`, session ouverte.

### Codes de sortie et poignées

`morpheus-mcp` ne peut pas importer `CliExitCode`, puisque `morpheus-cli` dépend de lui : un test de
`morpheus-architecture-tests` épingle l'égalité. L'interruption rend le code d'échec, le serveur n'ayant pas atteint la
fin de son flux. La cause terminale est journalisée par `McpDiagnosticRedactor`.

Un processus mort ne peut pas être terminé, et ses enfants orphelins ne sont rattachables à lui par aucune poignée. La
règle ne touche ni au pas d'observation ni à `destroyObservedDescendants`.

### Durée d'un handler et d'une opération de pair

Un handler hors borne a rompu l'invariant de la boucle séquentielle : annuler libère le lecteur sans prouver que le
travail s'est arrêté. D'où l'échec fermé, à la différence d'une trame sortante, défaut connu et contenu.

La borne du handler se calcule depuis l'enveloppe `PeerOperationDeadline` et la dépasse toujours : un handler qui attend
un pair dont chaque requête tient dans son délai se termine par l'erreur de l'opération,
`… MCP operation exceeded its N ms deadline`. `START_UP_ALLOWANCE` couvre le lancement du processus et le travail local.
`MinosMcpCodeGateway` et `NexusMcpContextGateway` arment leur échéance à la construction et la désarment à la fermeture.
Un test calcule l'opération de chacune (`MAX_TIMEOUT_SECONDS`, `REQUESTS_PER_OPERATION`) et exige qu'elle tienne dans
l'enveloppe ; un pair ou une requête de plus repose donc la question.

### Où chaque règle est écrite

- **Côté serveur**, `BoundedStdioServerTransportProvider` remplace la réponse. Le code `MCP_RESPONSE_TOO_LARGE` est sa
  constante `RESPONSE_TOO_LARGE` ; le texte d'orientation, `OVERSIZED_RESPONSE_GUIDANCE`, est fourni par la fabrique
  unique de `MorpheusMcpServer`.
- **Côté client**, `BoundedStdioClientTransport` refuse la trame et garde la session ouverte.
- **Codes de sortie** : `terminatedInFailure()` dit si le transport s'est arrêté en échec. `EXIT_END_OF_INPUT` vaut
  `CliExitCode.SUCCESS`, `EXIT_TRANSPORT_FAILURE` vaut `IO_ERROR`.
- **Borne d'un handler** : `DEFAULT_HANDLER_DEADLINE` = `LONGEST_OPERATION + CLOSE_ALLOWANCE + HANDLER_LOCAL_WORK_MARGIN`.
- **Échéance d'une opération de pair** : délai d'une requête × nombre de requêtes + `START_UP_ALLOWANCE`.

## Decision

**Statut : acceptée (2026-09-23).** Responsable : mainteneur du dépôt.

Un dépassement ferme la session quand le pair est en faute, et reste contenu quand c'est MORPHEUS.

### Taille d'une trame

1. **Trame entrante hors borne** : `MessageTooLargeException` et échec fermé, des deux côtés.
2. **Trame sortante hors borne** : la borne n'est pas relevée.
   - Serveur : une réponse à `id` devient une erreur au même `id`, `MCP_RESPONSE_TOO_LARGE`, avec taille et borne, sans
     fragment. La session survit, sauf substitut trop grand.
   - Autre trame, ou client : `WARNING` (nature, taille, borne) et `OutboundMessageRefusedException` à l'émetteur,
     session ouverte.
3. **Orientation** : ce texte vient du catalogue, est vide par défaut et borné à `MAX_GUIDANCE_CHARS`. Le transport ne
   nomme aucun outil.
4. **`get_current_specification`** prend `offset` et `limit` (ADR-0151 §2), trie par identifiant et garde `description`.

### Fin du serveur, processus d'un pair

5. **Code de sortie** : `EXIT_END_OF_INPUT` à l'EOF ; `EXIT_TRANSPORT_FAILURE` sur échec fermé, interruption ou borne de
   handler. Une substitution n'y change rien.
6. **Poignées** : celle d'un descendant mort est libérée ; celles des vivants et de la racine sont retenues.

### Durées

7. **Handler** : `DEFAULT_HANDLER_DEADLINE` dépasse la plus longue opération de pair et se règle au constructeur seul.
   Dépassée, elle annule le handler et échoue fermé (`HandlerDeadlineExceededException`).
8. **Opération de pair** : au plus `MAX_SEQUENTIAL_REQUESTS` requêtes de `MAX_REQUEST_TIMEOUT`. Chaque passerelle déclare
   `REQUESTS_PER_OPERATION` (`tools/list` compris) et ferme à l'échéance le client du SDK.

### Manifeste

9. Un outil servi a sa ligne de `contracts/public-surfaces.tsv` (ADR-0089, point 3), qui dit s'il lance un pair.

Périmètre : `morpheus-mcp-transport`, `morpheus-mcp`, passerelles. Hors périmètre : l'échec d'un outil (ADR-0102).

## Do's and Don'ts

### Do

- Fournir le texte d'orientation depuis la couche qui connaît le catalogue.
- Dériver `DEFAULT_HANDLER_DEADLINE` de l'enveloppe `PeerOperationDeadline`.
- Armer une échéance par opération de pair, à la construction de la passerelle.
- Journaliser un refus sortant sans message d'exception.
- Comparer les colonnes `cli` et `http` d'un nouvel outil aux commandes et routes réelles, avec une sentinelle pour
  toute absence.

### Don't

- Ne pas relever `DEFAULT_MAX_FRAME_BYTES` ni tronquer une réponse pour la faire passer.
- Ne pas écrire de nom d'outil du catalogue serveur dans `morpheus-mcp-transport`.
- Ne pas exposer la cause terminale du transport comme `Throwable` public.
- Ne pas faire survivre une session dont un handler a dépassé sa borne.
- Ne pas importer `CliExitCode` dans `morpheus-mcp`.
- Ne pas rendre la borne du handler réglable par le client MCP.

## Consequences

### Positive

- Une réponse trop grosse ne ferme pas la session ; le client apprend ce qui a été refusé et quoi faire.
- Un superviseur distingue une fin propre d'un arrêt en échec.
- Surveiller un pair coûte selon ses processus vivants, et un pair lent finit par sa propre erreur bornée.

### Negative

- Un handler bloqué n'est détecté qu'au terme de la plus longue opération de pair admise, marges comprises.
- La convergence des codes de sortie et la relation entre borne et pairs ne tiennent que par des tests.

### Risks

- La terminaison des descendants d'un pair reste best-effort (`SECURITY.md`).
- Trois outils lancent un pair configuré à la demande du modèle (`resolve_external_reference`,
  `get_augmented_requirement_context`, `get_augmented_change_context`). Un pair configuré est du code de confiance ;
  savoir s'ils doivent être orientés modèle reste ouvert (ADR-0173), et aucune exposition ne change d'ici là.

### Réversibilité

Les bornes et les marges sont des constantes, changeables sans migration. Le code `MCP_RESPONSE_TOO_LARGE` et les codes
de sortie sont lus par des clients et des superviseurs : les changer rompt un contrat.

## Compliance and Enforcement

### Automated Enforcement

- `morpheus-mcp-transport` : `BoundedStdioServerTransportProviderFrameBoundTest` (dont
  `theOversizedResponseErrorDoesNotNameAToolTheTransportCannotKnow`), `BoundedStdioClientTransportTest`
  (`anOversizedOutboundRequestIsRefusedWithoutKillingThePeer`, `anInboundFrameOverTheBoundStillFailsClosed`),
  `BoundedStdioClientTransportHandlePruningTest`, `BoundedStdioServerTransportProviderHandlerDeadlineTest`,
  `PeerOperationDeadlineTest`.
- `MinosMcpOperationDeadlineTest` (`morpheus-integration-minos`) et `NexusMcpOperationDeadlineTest`
  (`morpheus-integration-nexus`) : échéance avec un vrai processus pair.
- `morpheus-mcp` : `MorpheusMcpServerExitCodeTest`, `MorpheusMcpServerOversizedResponseTest`, `CatalogueToolsAnswerTest`
  (`aBoundedSliceOfSpecificationsIsReturnedForAnOffsetAndALimit`), `MorpheusMcpToolCatalogTest`
  (`theCurrentSpecificationToolDescribesWhatItActuallyReturns`).
- `morpheus-architecture-tests` :
  - `ProductionIntegrityContractTest` : `mcpServerExitCodesConvergeWithTheCliExitCodeTable`,
    `theHandlerSafetyBoundOutlastsTheLongestPeerOperation` ;
  - `AuditHardeningWorkflowContractTest` : `mcpServerTransportAnswersAnOversizedResponseInsteadOfFailingClosed`,
    `mcpClientTransportRefusesAnOversizedOutboundFrameInsteadOfFailingClosed`, `mcpTransportNamesNoServerCatalogTool` ;
  - `PublicSurfaceManifestCoversEveryServedToolTest` : présence d'une ligne par outil servi, dans les deux sens.

### Manual Enforcement

- La revue vérifie la justesse des colonnes `cli` et `http` d'un outil, et la note d'un outil qui lance un pair.

## References

- Changement OpenSpec : [bound-concurrent-calls-to-each-mcp-peer](../../../openspec/changes/archive/2026-12-15-bound-concurrent-calls-to-each-mcp-peer),
  spécification [mcp-peer-gateway-lifecycle](../../../openspec/specs/mcp-peer-gateway-lifecycle/spec.md).
- Vues arc42 : [section 6, défaillance d'une intégration externe](../arc42/06-vue-execution.md),
  [section 8, erreurs et résilience](../arc42/08-concepts-transverses.md).
- Étude ou PR : [ADR-0089](GEN-0089-production-integrity-surface-convergence.md), manifeste des surfaces ;
  [ADR-0096](GEN-0096-conservative-native-mcp-client-integration.md), clients MCP ;
  [ADR-0102](BE-0102-mcp-failure-contract-is-one-rule.md), échec MCP ;
  [ADR-0151](BE-0151-pagination-des-collections-et-journaux.md), page ; ADR-0173, code de confiance ; ADR-0179, SDK MCP ;
  ADR-0181, pairs MINOS et NEXUS ; ADR-0189, diagnostics expurgés ; `SECURITY.md`.
- Remplace : — · Remplacé par : —
