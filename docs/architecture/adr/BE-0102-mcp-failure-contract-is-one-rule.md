---
id: BE-0102
title: "Le contrat d'échec MCP est une règle unique, pas une convention par outil"
domain: backend
rules: false
---

# Le contrat d'échec MCP est une règle unique, pas une convention par outil

## Context

Le destinataire d'un échec MCP est un agent qui doit réparer son appel. Si chaque classe d'outils de `morpheus-mcp`
écrit sa lecture d'arguments et son mapping d'exceptions, trois choses dérivent sans que rien ne le voie : la phrase
rendue pour une même faute, les exceptions traduites en `CallToolResult` ou échappées du handler, et le refus des
arguments inconnus que chaque schéma promet par `additionalProperties: false`.

### Critères de décision

1. Un agent voit un refus comme un refus, et sait quoi corriger. Ce critère prime.
2. Un état ou un outil ajouté ne peut pas échapper au contrat sans casser le build.
3. Le contrat d'`application` et les sorties CLI et HTTP ne changent pas : le défaut est dans la traduction MCP.

### Alternatives

Étudiées à l'époque de la décision :

- **Faire lever le service quand il rend un refus comme valeur** — changerait le contrat d'`application` et les sorties
  CLI et HTTP, qui lisent l'état.
- **Deux copies de la partition succès/refus, gardées égales par un test** — la copie peut ici disparaître.
- **Un `default -> false` ou un `Set` d'états de succès** — classerait un état futur sans que personne n'en décide, ce
  qu'interdit ADR-0093.
- **Ignorer un paramètre déclaré et corriger sa description** — un client qui borne obtiendrait tout.
- **La forme `missing required MCP argument: <nom>`** — ne dit pas à quoi ressemble une valeur valide.
- **Convertir le type de l'échec d'ouverture du store** — le chemin d'ouverture MCP le convertit déjà (point 6).

### Ce que le SDK fait avant le handler

Avec `.validateToolInputs(true)`, le SDK appelle son validateur de schéma (`DefaultJsonSchemaValidator`, networknt,
dialecte draft 2020-12) avant le handler et rend sa propre erreur. Il applique `additionalProperties`, `required`,
`enum`, `minLength`, `minimum` et `maximum`, sous-schémas compris. Son message est localisé selon la JVM : le format
canonique ne gouverne que les messages que MORPHEUS écrit.

### Refus, verdict et observation

`ControlledChangeLifecycleMutationService.apply` rend son refus comme valeur : `CONFLICT`, `NOT_AUTHORIZED`,
`REQUIRES_CONFIRMATION` ou `REJECTED`. Le corps garde l'état, la raison, `lifecycleState` et `audit` ; `isError` ajoute
un fait et n'en retire aucun. De la même partition, la CLI tire son code de sortie et `ChangeLifecycleMutationResult`
son invariant (seul un succès porte un enregistrement d'audit). Dans `McpToolFailure`, `refusal(String body)` part d'un
corps déjà structuré, et `result(RuntimeException)` y délègue avec le message de l'exception.

Un verdict n'est pas un refus : `evaluate_change_transition`, `evaluate_policies` et `dry_run_policy_pack` rendent une
décision ; le statut `FAILED` d'un adaptateur de raisonnement, un statut d'intégration, un `resolutionState` ou un
conflit de composition sont des observations déclarées.

La règle des exceptions atteignables suit ce que le handler fait : `MorpheusReasoningMcpTools` n'ouvre aucun store et ne
mappe pas `KnowledgeStoreException` ; `MorpheusProductMcpTools` ne lit aucun argument et n'ouvre rien. Les services qui
refusent un état sont ceux des policies, du query DSL et des vues enregistrées.

## Decision

**Statut : acceptée (2026-09-09).** Responsable : mainteneur du dépôt.

Tout échec d'outil suit une seule règle, écrite dans `McpArguments` et `McpToolFailure` : un agent lit ainsi la même
faute de la même façon sur tous les outils.

1. **Format** : `<nom> is required and must be <attendu>` (absent), `<nom> must be <attendu>` (malformé),
   `<nom> must be <attendu> when present` (optionnel) ; `<attendu>` vaut `a non-blank string`, `an integer`,
   `an integer between <min> and <max>`, `a boolean` ou `a finite number`. Seul `McpArguments` l'écrit et lit un
   argument.
2. **Mapping exact**, rien d'autre : arguments lus, `IllegalArgumentException` ; `MorpheusMcpRuntime` ou store ouvert,
   `KnowledgeStoreException` ; service qui refuse un état, `IllegalStateException` ; policies composées,
   `PolicyConflictException`.
3. **Inconnus** : refusés par le validateur du SDK (`.validateToolInputs(true)` dans `MorpheusMcpServer`, épinglé par un
   test), sans copie par handler ; ni texte ni langue du SDK ne sont assertés.
4. **Refus comme valeur** : `isError` d'une mutation de cycle de vie suit
   `ChangeLifecycleMutationResultState.successful()` (`APPLIED`, `ALREADY_APPLIED` ; `switch` sans `default`), corps
   inchangé. Seul `McpToolFailure` pose `isError(true)` ; tout autre résultat (verdict, `BLOCK`, `UNKNOWN`, `FAILED`,
   observation d'ADR-0124) écrit `isError(false)`.
5. **Schéma honoré** : un paramètre publié est honoré ou refusé, jamais ignoré (export : ADR-0092).
6. **Store** : aucun handler n'ouvre de `SqliteConnectionScope` ; `SqliteStoreConnection.open` convertit toute
   `RuntimeException` en `KnowledgeStoreException`, refusée sans chaîne d'exception ni chemin absolu. `UNKNOWN` n'est
   pas `BLOCKED` (ADR-0093) ; un refus n'est jamais une dégradation silencieuse.

Périmètre : les outils de `morpheus-mcp`. Hors périmètre : la sémantique des échecs métier.

## Do's and Don'ts

### Do

- Lire tout argument par `McpArguments` et construire tout résultat d'erreur par `McpToolFailure`.
- Mapper exactement les exceptions que le handler peut atteindre.
- Écrire `isError(false)` explicitement sur tout autre résultat.
- Garder `.validateToolInputs(true)` dans `MorpheusMcpServer`.

### Don't

- Ne pas écrire de copie privée de `requiredString` ni d'un autre lecteur d'argument.
- Ne pas classer un état de résultat par `default` ou par ensemble implicite.
- Ne pas recopier dans un handler le refus des arguments inconnus.
- Ne pas publier dans un schéma un paramètre que le handler ignore.
- Ne pas asserter le texte ni la langue du message de validation du SDK.

## Consequences

### Positive

- Une même faute reçoit le même message sur tous les outils, proche de la forme CLI et HTTP (`MorpheusHttpQuery`).
- Un outil sans mapping, un lecteur d'argument copié ou un résultat sans `isError` décidé fait échouer le build.

### Negative

- Le message d'un argument inconnu échappe au format canonique : il est celui du SDK, localisé.

### Risks

- Les garde-fous statiques ne savent pas si un corps porte un refus : `isError(false)` autour d'un état `BLOCKED` les
  satisfait. Cette propriété se teste outil par outil.
- « Honoré ou refusé » n'est tenu que par les tests de l'export (ADR-0092), pas pour le prochain outil.
- Le sens d'un refus dans le corps diffère selon le transport :
  `POST /api/v1/projects/{projectId}/changes/{changeId}/lifecycle-transitions` répond `200`, `NOT_AUTHORIZED` compris ;
  `evaluate_policies` et `dry_run_policy_pack` rendent `isError(false)` pour `BLOCK` et `UNKNOWN`, là où
  `policy evaluate` et `policy dry-run` rendent un code de sortie d'échec.

### Réversibilité

Le contrat est du code interne à `morpheus-mcp`, donc réversible par Git ; mais `isError` et les messages sont lus par
des agents, qui verraient de nouveau un refus comme un succès.

## Compliance and Enforcement

### Automated Enforcement

- `McpFailureContractTest` (`morpheus-mcp`) : `everyPublishedToolAnswersARefusalInsteadOfThrowing`,
  `aMissingRequiredArgumentIsRefusedInTheCanonicalFormat`, `anUnknownArgumentIsRefusedBeforeAnyHandlerSeesIt`,
  `theServerArmsSchemaValidationForEveryToolItServes`, `everyPublishedToolDeclaresAStrictSchema`.
- `McpArgumentHelperOwnershipTest` et `McpResultOwnershipTest` (`morpheus-mcp`) : la lecture d'arguments et le mapping
  ont un propriétaire ; chaque résultat décide son `isError`, posé à `true` une seule fois.
- `MorpheusControlledLifecycleMcpToolsTest` (`morpheus-mcp`),
  `everyResultStateIsReachedThroughTheToolAndReadsAccordingToTheEnum` et `theDefaultWiringRefusesEveryWriteAsAnError` ;
  `MorpheusM17McpStdioIntegrationTest` (`morpheus-cli`) sur un vrai processus.
- `ChangeLifecycleMutationContractTest` (`morpheus-application`) : `onlyAppliedAndAlreadyAppliedAreSuccessful`.
- `McpStoreFailureInjectionTest` (`morpheus-mcp`) : chaque outil servi, contre une base illisible puis réservée, répond
  par un refus du store ; `theInjectedClassesAreExactlyTheServedOnes`.

### Manual Enforcement

- La revue vérifie qu'un nouvel outil honore ou refuse chaque paramètre publié, et que son corps ne cache pas un refus.

## References

- Changement OpenSpec : [unify-mcp-tool-failure-contract](../../../openspec/changes/archive/2026-10-09-unify-mcp-tool-failure-contract),
  spécification [mcp-tool-failure-contract](../../../openspec/specs/mcp-tool-failure-contract/spec.md).
- Vues arc42 : [section 8, gestion des erreurs](../arc42/08-concepts-transverses.md).
- Étude ou PR : ADR-0179, SDK MCP officiel ; [ADR-0092](ARCH-0092-provider-neutral-query-dsl-saved-views-reporting.md),
  export ; [ADR-0093](ARCH-0093-provider-neutral-policy-packs-governance-automation.md), policies ;
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md), faits tri-état ; ADR-0173, code externe ;
  [ADR-0151](BE-0151-pagination-des-collections-et-journaux.md), pagination ; `contracts/public-surfaces.tsv`.
- Remplace : — · Remplacé par : —
