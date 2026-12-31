# Analyse d'un changement

L'analyse explique l'étendue d'un changement avant sa promotion. Elle compare ce que le changement propose à la baseline
publiée, puis suit les dépendances des exigences touchées. Elle ne modifie rien et n'est jamais persistée.

```text
snapshot publié  -> RequirementVersionRecord CURRENT
lecture provider -> RequirementDelta ADDED / MODIFIED / REMOVED

analysis = derived view
analysis != published state
analysis != promotion
```

Le code est dans `com.morpheus.application.analysis` : `ChangeAnalysisService` produit un `ChangeAnalysisResult`, fait de
`RequirementChangeImpact`, de `ChangeDependencyImpact`, de `ChangeAnalysisWarning` et d'un `ChangeAnalysisSummary`.

## De la demande au résultat

`WorkspaceChangeAnalysis` est le seul enchaînement : il lit le workspace enregistré par le provider du projet, en extrait le
`ProposedChangeSet` et le confronte au snapshot `ACTIVE`. `analyze-change` (CLI), `analyze_change` (MCP) et la route HTTP `analysis` l'appellent et
rendent la même vue ; aucun transport ne construit `ChangeAnalysisService`.
La lecture ne demande pas l'archive du workspace ([lecture courante](specifications/current-workspace-read.md)).

La lecture résout les identités par `ReadOnlyEntityIdentityResolver` : une entité que la base connaît garde la sienne, une
entité inconnue en reçoit une le temps de l'appel, jamais enregistrée. Dans le résultat, une exigence seulement proposée
se reconnaît donc à sa clé, pas à son identifiant.

Un changement qui écrit la même exigence sous deux sections n'a pas de proposition unique : `ProposedChangeSet` le refuse par
`AmbiguousChangeProposalException`, un refus d'état (code 4, HTTP 409, erreur d'outil MCP) qui nomme l'exigence et ses deltas.

## Règles

Leur numéro est cité par des tests : ne pas les renuméroter.

1. **Dérivée.** `ChangeAnalysisService` confronte à la baseline le `ProposedChangeSet` d'un `ChangeId`, extrait d'un
   `NormalizedProjectContent` et réduit aux objets du changement : `ChangeProposal`, `RequirementDelta`, `Constraint`,
   `DesignDecision`, `ImplementationTask`. Rien n'est persisté, promu ni muté. Contraintes, décisions et tâches sont
   exposées sans relation ajoutée.
2. **Snapshot.** La baseline est un snapshot `ACTIVE` ou `RETIRED` ; un snapshot `BUILDING`, `VALIDATING`, `READY` ou
   `FAILED` est rejeté, comme une analyse entre deux projets. Sans `ACTIVE`, `analyzeActive` ne rend rien et n'invente pas
   de baseline vide.
3. **Requirements.** Chaque delta donne un `RequirementChangeImpact`, selon le tableau de la section suivante.
4. **Acceptation.** `Scenario != AcceptanceCriterion` (ADR-0124). Tout résultat porte
   `AcceptanceCoverageStatus.UNAVAILABLE_IN_NORMALIZED_MODEL` et
   `ChangeAnalysisWarningCode.ACCEPTANCE_CRITERIA_UNAVAILABLE`.
5. **Dépendances.** Seuls comptent les liens persistés `DEPENDS_ON` d'une exigence affectée `CURRENT` : sortants pour une
   `DEPENDENCY`, entrants pour un `DEPENDENT`. Un impact porte l'origine, la direction, l'entité atteinte, qui n'est pas
   forcément un `Requirement`, et le plus court `TraceabilityPath` démontré.
6. **Bornes.** `maxDepth` est obligatoire et strictement positif ; les budgets de nœuds et de liens sont ceux de la
   traversée de traçabilité (ADR-0183). Un arrêt anticipé émet `TRACEABILITY_TRAVERSAL_TRUNCATED` avec sa raison.
7. **Partiel.** Un lien non `RESOLVED` (`PARTIALLY_RESOLVED`, `UNRESOLVED`, `HEURISTIC`) reste visible avec son état et
   n'est jamais promu en fait certain ; son chemin émet `TRACEABILITY_PATH_PARTIALLY_RESOLVED`.
8. **Déterminisme.** Les sorties sont ordonnées, les impacts par origine, direction, cible puis profondeur. La
   comparaison ne dépend pas de l'ordre source. L'analyse ne lit pas l'horloge et n'emploie ni LLM, ni embedding, ni
   matching flou ou sémantique.
9. **Frontière.** L'analyse ne parcourt ni AST, ni call graph, ni SCIP, ni symboles : l'impact dans le code est le
   domaine de MINOS.

## Comparer les exigences

| Delta | Baseline | Résultat |
|---|---|---|
| `ADDED` | absente | `PRESENCE` modifiée et `PROPOSED_ONLY_REQUIREMENT_TRACEABILITY_UNAVAILABLE` |
| `ADDED` | présente | `ADDED_REQUIREMENT_ALREADY_CURRENT` |
| `MODIFIED` | présente | dimensions modifiées parmi `SPECIFICATION`, `KEY`, `TITLE`, `STATEMENT`, `SCENARIOS` |
| `MODIFIED` | présente, rien d'observable ne change | `MODIFIED_WITHOUT_DOCUMENTARY_CHANGE` |
| `MODIFIED` | absente | `MODIFIED_REQUIREMENT_BASELINE_MISSING` |
| `REMOVED` | présente | `PRESENCE` modifiée, avec le contenu de la baseline |
| `REMOVED` | absente | `REMOVED_REQUIREMENT_BASELINE_MISSING` |

- Une exigence seulement proposée n'a pas de nœud publié. L'analyse ne rapproche pas son texte d'un nœud existant, ne
  crée aucun lien et ne lui calcule aucun impact de dépendance.
- Les scénarios se comparent par leur contenu comportemental normalisé : titre, préconditions, action, résultat attendu.
  Un changement d'identité d'occurrence, de provenance ou d'ordre n'est pas un changement fonctionnel.
- Une incohérence de delta est signalée, jamais corrigée en silence.

`UNAVAILABLE_IN_NORMALIZED_MODEL` veut dire que cette analyse ne démontre pas la couverture d'acceptation : le
`ProposedChangeSet` n'extrait aucun `AcceptanceCriterion`. Cela ne veut pas dire que la source n'en a aucun ; leur
évaluation relève d'ADR-0081.

## Lire les impacts de dépendance

```text
A --DEPENDS_ON--> B --DEPENDS_ON--> C
D --DEPENDS_ON--> A

changement direct sur A :
B = DEPENDENCY depth 1
C = DEPENDENCY depth 2
D = DEPENDENT  depth 1
```

Avec `maxDepth = 1`, seuls B et D sont rendus ; avec `maxDepth = 2`, C l'est aussi. Il n'existe ni profondeur implicite,
ni profondeur illimitée. Le chemin vient d'une traversée en largeur déterministe (`TraceabilityTraversalService`) : c'est
le plus court observé dans la direction demandée.

Deux limites à connaître :

- une dépendance qui n'est pas tracée par `DEPENDS_ON` n'apparaît pas ; l'analyse ne la déduit ni d'une autre relation,
  ni d'une proximité dans le graphe, ni d'une similarité de texte ;
- sur un graphe très connecté, la liste est partielle, et seul `TRACEABILITY_TRAVERSAL_TRUNCATED` le dit.

## Contrôles

- `ChangeAnalysisContractTest` (`morpheus-architecture-tests`) : baseline jamais mutée, incohérences explicites, états de
  snapshot admis, refus entre projets, chemins bornés uniquement `DEPENDS_ON`, refus de `maxDepth = 0`, parité
  mémoire/SQLite, déterminisme après réouverture de SQLite.
- `ApplicationTechnologyBoundaryArchitectureTest` (`morpheus-architecture-tests`) : l'horloge murale n'est lue que par les
  classes de l'application qu'il nomme ; aucune n'est dans le paquet de l'analyse.
- `AnalyzeChangeWritesNothingTest` (`morpheus-cli`) : l'analyse laisse la base inchangée, octet pour octet, et la
  synchronisation qui suit garde toutes les identités.
- `QualityAndAnalysisHaveOneAssemblerArchitectureTest` (`morpheus-architecture-tests`) : aucun transport ne construit
  `ChangeAnalysisService`.
- `MorpheusCliTest` (`morpheus-cli`) : la CLI restitue `TRACEABILITY_TRAVERSAL_TRUNCATED`.
- Revue : aucune persistance du résultat, aucune inférence sémantique, aucun parcours de structure de code.

## Voir aussi

- [L'analyse servie par MCP](specifications/mcp-quality-and-analysis.md) : arguments, refus, tailles, diagrammes.
- [L'analyse servie en HTTP](specifications/http-change-analysis.md) : route, rôle distant, refus, mesures, diagrammes.
- [Coût de la traversée de l'analyse](specifications/change-analysis-traversal-cost.md).
- [ADR-0081](../architecture/adr/DATA-0081-first-class-acceptance-verification-evidence.md) (critères d'acceptation),
  [ADR-0118](../architecture/adr/ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) (taxonomie des relations),
  [ADR-0123](../architecture/adr/ARCH-0123-vues-compactes-et-json-canonique.md) (vue compacte et JSON canonique),
  [ADR-0124](../architecture/adr/ARCH-0124-qualite-findings-et-faits-tri-etat.md) (faits tri-état),
  [ADR-0136](../architecture/adr/ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (courant et proposé),
  [ADR-0192](../architecture/adr/ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) (snapshot des lectures),
  [ADR-0141](../architecture/adr/DATA-0141-contenu-metier-par-snapshot.md) (contenu par snapshot).
- Preuve : [VALIDATION_M8](../project/validation/VALIDATION_M8.md).
