---
id: ARCH-0092
title: "Interroger, sauvegarder et exporter par un langage de requête neutre et borné"
domain: architecture
rules: false
---

# Interroger, sauvegarder et exporter par un langage de requête neutre et borné

## Context

Un utilisateur veut exprimer une vue métier complexe, la sauvegarder et l'exporter, sur un projet ou un portfolio.
Exposer pour cela SQL, SQLite, un provider ou un transport en ferait le langage métier de MORPHEUS.

Une définition de requête encodée vient de l'extérieur : saved view persistée, assertion de requête d'un policy pack.
Son décodage est récursif ; des budgets appliqués après coup en feraient une surface d'attaque.

### Critères de décision

1. Une requête garde le même sens quels que soient le store, le provider et la surface. Ce critère prime.
2. Une entrée hostile est refusée avant toute récursion non bornée.
3. Un résultat partiel n'est jamais présenté comme complet, ni une donnée illisible passée sous silence.

### Alternatives

- **Exposer SQL ou les noms de tables** — le schéma de stockage deviendrait un contrat public. Étudiée à l'époque
  (ADR-0092).
- **Un export qui honore `offset` et `limit`** — il changerait `QueryExport` sur les trois surfaces, rendus CSV et
  Markdown compris, et contredirait le contrat publié : un export est la vue bornée complète. Étudiée à l'époque
  (ADR-0092).
- **Sauter une saved view illisible dans une liste, ou la réparer au démarrage** — dégradation silencieuse, ou
  réécriture d'une donnée que le système ne sait pas lire. Étudiée à l'époque (ADR-0092).

### Modèle et champs

```text
QueryDefinition  QueryScope  QueryEntityType
QueryFilter (QueryPredicate | QueryAnd | QueryOr | QueryNot)
QueryOperator (EQ, NEQ, CONTAINS, STARTS_WITH, ENDS_WITH, IN, EXISTS)
QuerySort  QuerySortDirection  QueryProjection  QueryPage  QueryResult  QueryDiagnostic
```

`QuerySchemaRegistry` donne à chaque champ d'un `QueryEntityType` son type logique et ses opérateurs. Les noms SQL, les
détails de stockage, les chemins de provider et les structures de transport ne sont pas adressables.

### Budgets et décodage

Les constantes de `QueryBudgets`, à lire dans la classe, sont testées et exposées par les contrats publics :
`MAX_ENCODED_EXPRESSION_BYTES`, `MAX_AST_NODES`, `MAX_BOOLEAN_DEPTH`, `MAX_PREDICATES`, `MAX_PREDICATE_VALUES` (valeurs
d'un prédicat), `MAX_SORT_FIELDS`, `MAX_PROJECTION_FIELDS`, `MAX_PAGE_SIZE`, `MAX_EXPORT_ROWS`, `MAX_EXPORT_BYTES`,
`MAX_SAVED_VIEWS_PER_SCOPE` et `MAX_SAVED_VIEW_NAME`.

```text
untrusted encoded query -> size check -> bounded decode -> semantic validation -> QueryDefinition
```

Le contrôle de taille précède le décodage Base64. Nœuds et prédicats sont comptés globalement pendant la
désérialisation, et la profondeur est contrôlée avant chaque appel récursif. L'encodage refuse aussi une définition
invalide ou trop longue. `QueryValidator` s'arrête au premier budget dépassé, ce qui protège d'un AST construit
directement en mémoire. `MAX_PREDICATE_VALUES` est appliqué par le parseur, dont le message nomme la borne et le champ,
par le validateur, donc par l'encodeur, et par le décodeur.

### Saved views

`SavedViewStore` a une implémentation en mémoire et une en SQLite. `SavedViewStore.list` rend des `SavedViewEntry`,
lisibles ou non ; une entrée illisible porte identifiant, nom, révision, statut, dates et raison de l'échec. Les vues
publiques la rendent comme `UnreadableSavedViewView`, avec `unreadableReason` et sans `query`. `SavedViewStore.archive`
permet de la retirer.

### Export

| Format | Forme |
|---|---|
| JSON | projections transport-safe sérialisées par `CanonicalJsonSerializer` |
| CSV | UTF-8, colonnes, quoting, échappement et fins de ligne déterministes |
| Markdown | table stable et testable |

Chaque surface refuse un paramètre de page là où elle refuse déjà un paramètre inconnu (ADR-0102) :

- **MCP** : le schéma d'`export_query` ne déclare que le périmètre, `entity`, `filter`, `sort`, `fields` et `format`.
  Sa description dit que l'export est complet et borné par `QueryBudgets.MAX_EXPORT_ROWS` ; celle d'`export_saved_view`
  dit que la page stockée est ignorée.
- **CLI** : `export query` refuse `--offset` et `--limit` en disant pourquoi
  (`--limit is not accepted by export: an export is always complete…`) ; l'aide le dit aussi.
- **HTTP** : `ExportRequest.query` est un `ExportQueryRequest` fermé par `additionalProperties: false` dans
  `docs/developer/reference/openapi/morpheus-v1-query-m24.yaml` ; le décodeur strict répond `400`.
- **Saved view** : `export view` et `POST /api/v1/saved-views/{id}/export` ignorent la page stockée et le disent.

Le cadre STDIO (`BoundedStdioServerTransportProvider.DEFAULT_MAX_FRAME_BYTES`) est plus petit que
`QueryBudgets.MAX_EXPORT_BYTES`. Un export valide qui le dépasse est refusé par le transport, avec le conseil général
`MorpheusMcpServer.OVERSIZED_RESPONSE_GUIDANCE`, impossible à suivre pour un export. Les recours sont `execute_query`
paginé (mêmes lignes, sans enveloppe ni rendus CSV et Markdown), la CLI (`export query`, `export view`) et HTTP
(`POST /api/v1/exports`, `POST /api/v1/saved-views/{id}/export`). `export_saved_view` n'a pas de recours MCP paginé.

## Decision

**Statut : acceptée (2026-07-28).** Responsable : mainteneur du dépôt.

Une requête est un AST borné de `com.morpheus.application.query.dsl`, sans SQL ni type de provider ou de transport :
seule une grammaire possédée par l'application garde un sens unique sur tous les stores et toutes les surfaces.

1. **Scope** : `ProjectSpecificationId` ou `PortfolioId`, jamais un workspace, un dépôt, un provider ou une table ; un
   résultat portfolio garde son `ProjectSpecificationId`.
2. **Champs** : ceux de `QuerySchemaRegistry` seuls, à opérateurs fermés (`QueryOperator`) ; combinaison incompatible :
   diagnostic, sans exécution. Absence distincte du vide ; `EXISTS` sans coercition.
3. **Ordre** : tri stable départagé par `projectId` puis `entityId` ; projection gardant les identités ; pages avec
   `totalMatches` et `hasMore`, page hors budget refusée.
4. **Budgets et décodage** : dépasser `QueryBudgets` ne donne jamais un résultat partiel dit complet.
   `QueryDefinitionCodec` seul décode : taille, décodage borné, `QueryValidator`. Encodage déterministe, sans
   sérialisation Java ni JSON arbitraire. Une borne vaut à l'écriture et à la relecture.
5. **Saved views** : la définition est stockée, jamais le résultat, et s'exécute contre la vérité publiée.
   `SavedViewId` est indépendant du nom ; mise à jour sous `expectedRevision`, historique lisible ; migration additive
   `V014__saved_views.sql`. `SavedViewStore.list` rend aussi les illisibles ; `SavedViewStore.archive` ne décode pas.
6. **Export** : lecture seule, déterministe, borné en lignes et octets, **complet** : `offset` et `limit` refusés
   partout. Au-delà du cadre STDIO, MCP refuse (`MCP_RESPONSE_TOO_LARGE`) et `export_query` nomme les recours.
7. **Surfaces** : CLI, MCP et HTTP appellent les mêmes services ; toutes ces règles vivent dans l'application.

Périmètre : requêtes, saved views et exports. Hors périmètre : la forme de transport des réponses.

## Do's and Don'ts

### Do

- Déclarer tout champ interrogeable dans `QuerySchemaRegistry`, avec son type et ses opérateurs.
- Lire un budget dans `QueryBudgets`, jamais dans un littéral local.
- Décoder toute définition encodée par `QueryDefinitionCodec`, adaptateurs policy HTTP, MCP et CLI compris.
- Exiger `expectedRevision` sur toute mise à jour d'une saved view.
- Marquer comme telle une saved view illisible, dans la liste.
- Faire évoluer le schéma SQLite par une nouvelle migration additive.

### Don't

- Ne pas accepter de SQL, de nom de table, de chemin de provider ni de type de transport dans une requête.
- Ne pas laisser l'ordre du stockage, d'un provider ou d'un `HashMap` fixer l'ordre d'un résultat.
- Ne pas tronquer un résultat ou un export en le présentant comme complet.
- Ne pas honorer ni ignorer en silence un paramètre de page passé à un export.
- Ne pas écrire de décodeur Base64 de requête dans un adaptateur.
- Ne pas sauter, réparer ni écraser en silence une saved view.
- Ne pas réécrire une migration historique.

## Consequences

### Positive

- Le langage métier est stable et le même sur les trois surfaces.
- Une vue se partage sans devenir une seconde vérité.
- Une définition hostile est refusée avant toute récursion non bornée.

### Negative

- Le registre des champs se maintient à la main, avec un store, un versionnement et une migration de plus.
- Un export plus grand que le cadre MCP ne s'obtient qu'en lignes paginées (`execute_query`) ou hors MCP.
- `versions(id)` échoue sur une saved view illisible.

### Risks

- Un champ ajouté sans liste d'opérateurs fermée rouvrirait des combinaisons non validées ; la validation refuse toute
  combinaison non déclarée avant exécution.
- Les recours CLI et HTTP pour un export plus grand que le cadre MCP sont établis par lecture du code, pas mesurés.

### Réversibilité

Changer de grammaire obligerait à convertir les saved views et les assertions de requête persistées, et à changer les
contrats publiés sur les trois surfaces.

## Compliance and Enforcement

### Automated Enforcement

- `QueryPlatformArchitectureTest` (`morpheus-architecture-tests`, paquet `m24`) : aucune dépendance à un transport ou à
  un store concret ; mêmes familles d'intentions dans le manifeste et l'OpenAPI.
- Même paquet : `QueryDslContractTest`, `QueryDslParserContractTest` et `QueryNullSemanticsContractTest` (champs,
  opérateurs, budgets, refus du SQL, absence) ; `QueryExecutionContractTest` (tri, projection, pages, étanchéité du
  scope) ; `QueryExportContractTest` (formats, budgets) ; `SavedViewContractTest`, `SavedViewPersistenceParityTest` et
  `SavedViewBudgetConcurrencyTest` (identité, CAS, historique, parité mémoire/SQLite, budget atomique).
- `AuditHardeningWorkflowContractTest#policyAdaptersCannotBypassBoundedQueryDefinitionCodec` (paquet `m21`) : ordre du
  décodage et codec unique.
- `morpheus-application` : `QueryDefinitionCodecBudgetTest` (charges adverses), `QueryPredicateValuesBudgetTest`
  (symétrie écriture-lecture), `QueryPublicViewsUnreadableTest`, et
  `QueryExportMaterializationTest#anExportIgnoresThePageOfItsDefinitionAndIsComplete`.
- `morpheus-store-sqlite` : `SqliteSavedViewUnreadableRowTest`.
- Export sur chaque surface : `MorpheusQueryCliTest` (`morpheus-cli`), `MorpheusQueryApiContractTest` (`morpheus-api`)
  et, dans `morpheus-mcp`,
  `MorpheusQueryMcpToolsTest#anExportPastTheFrameIsRefusedByTheTransportAndItsRowsAreReadThroughPagedQueries`.

### Manual Enforcement

- La revue vérifie qu'un champ ajouté au registre a un sens métier et ne révèle aucun détail de stockage.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [plateforme de requête](../../developer/QUERY_PLATFORM.md),
  [portfolio](../../developer/PORTFOLIO_INTELLIGENCE.md),
  [VALIDATION_M24](../../project/validation/VALIDATION_M24.md).
- Remplace : — · Remplacé par : —
- [ADR-0093](ARCH-0093-provider-neutral-policy-packs-governance-automation.md) (assertions de requête),
  [ADR-0102](BE-0102-mcp-failure-contract-is-one-rule.md) (paramètre publié honoré ou refusé),
  [ADR-0123](ARCH-0123-vues-compactes-et-json-canonique.md) (JSON canonique).
