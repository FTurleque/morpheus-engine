---
id: ARCH-0124
title: "Findings de qualité explicables et faits tri-état"
domain: architecture
rules: false
---

# Findings de qualité explicables et faits tri-état

## Context

MORPHEUS signale les lacunes d'un projet : exigences sans lien, tâches qu'aucune exigence ne couvre, critères non
vérifiés, changements incomplets, décisions non tracées, références externes dégradées. Ces constats sont calculés sur
un snapshot publié.

Le snapshot ne permet pas d'observer tout ce que consulte la machine de cycle de vie (ADR-0119) : aucune donnée
normalisée ne dit, par exemple, si une conception est requise. Convertir un fait non observable en `FALSE`, ou lire une
absence d'ingestion comme une absence réelle, produirait un verdict faux.

### Critères de décision

1. Aucun verdict ne repose sur une valeur que la source n'a pas donnée. Ce critère prime.
2. Un constat nomme son sujet, sa preuve et son snapshot.
3. Les champs numériques déjà publiés gardent leur type.

### Alternatives

Toutes ont été étudiées à l'époque (ADR-0124).

- **Étendre le catalogue des diagnostics d'ingestion** — mélange lecture des sources et qualité métier.
- **Persister les findings** — crée une seconde vérité, qui vieillit avec le snapshot.
- **Inférer un lien, une justification ou un critère depuis le texte** — contraire à ADR-0189.
- **Reconstruire le cycle de vie** depuis l'état du snapshot, l'état temporel ou l'achèvement des tâches — ces états lui
  sont orthogonaux.
- **Rendre `null` le ratio d'une population vide** — casse tout client qui lit un nombre.
- **Dire ce ratio `notApplicable`** — la règle s'applique ; c'est la mesure qui n'existe pas.
- **Donner un tri-état à `ImplementationTask.completed`** — change le schéma et trois transports ; à reconsidérer
  seulement si un provider ne peut structurellement pas dire l'achèvement.

### Couverture et findings

- Un finding porte `QualityFindingCode`, `DiagnosticSeverity`, `QualityEvidenceKind`, sujet, message, détails et
  evidence triées. Un finding `DETERMINISTIC` n'a pas de confiance ; un `HEURISTIC` en exige une dans `[0, 1]`.
- `RequirementQualityService` compte comme liée une exigence qui a un lien direct, entrant ou sortant, de n'importe
  quelle relation.
- `TaskQualityService` passe par le changement de la tâche. Son finding dit seulement qu'aucun `AFFECTS` vers une
  exigence `CURRENT` n'est publié pour ce changement dans ce snapshot.
- `AcceptanceQualityService` rend `NO_CRITERIA` sans critère, sinon `EVALUATED`, et émet `ACCEPTANCE_CRITERION_FAILED`
  (`ERROR`), `ACCEPTANCE_CRITERION_PARTIALLY_VERIFIED` et `ACCEPTANCE_CRITERION_NOT_VERIFIED` (`WARNING`) ou
  `ACCEPTANCE_CRITERION_UNKNOWN` (`INFO`).
- `DecisionReferenceQualityService` émet `DECISION_JUSTIFICATION_UNAVAILABLE` (`INFO`), qui ne juge pas la décision, et
  `EXTERNAL_REFERENCE_UNVALIDATED`, `_UNRESOLVED`, `_STALE` ou `_BROKEN` ; `REFERENCE_RESOLVED` n'en donne aucun. Il lit
  l'état par `ExternalTraceabilityQueryService.inspect(...)`.
- `QualityReportService` délègue à ces services et à `ChangeCompletenessService`, concatène leurs findings, les
  déduplique et les trie.

### Ratio d'une population vide

`QualityReportMetrics#requirementCoverageStatus()` et `#taskCoverageStatus()` rendent `UNDEFINED_EMPTY_POPULATION` ou
`MEASURED`. La policy rend alors `Fact.unknown(...)` pour `REQUIREMENT_COVERAGE_PERCENT` et `TASK_COVERAGE_PERCENT` ; la
vue compacte porte les champs `requirementCoverageStatus` et `taskCoverageStatus` à côté du ratio inchangé ; le texte de
`quality` imprime `requirementCoverage=UNDEFINED_EMPTY_POPULATION`.

### Dérivation des neuf faits

`ChangeCompletenessService` les projette en `QualityFactValue` dans `ChangeLifecycleFactAssessment` :

| Fait | Valeur |
|---|---|
| `requirementsIdentified` | `TRUE` si un `AFFECTS` du changement atteint une exigence `CURRENT`, sinon `FALSE` |
| `criticalConstraintsKnown` | `TRUE` si le changement a des contraintes, toutes d'applicabilité et de sévérité connues (ADR-0082) ; sinon `UNAVAILABLE`, y compris sans contrainte |
| `acceptanceCriteriaDefined` | `TRUE` si un critère est rattaché au changement ou à une de ses exigences `CURRENT` ; sinon `FALSE` si une exigence est résolue, `UNAVAILABLE` si aucune |
| `designRequired` | toujours `UNAVAILABLE` |
| `designDecisionsAvailable` | `TRUE` si une décision est rattachée au changement, sinon `FALSE` |
| `planPresent` | `TRUE` si une tâche est rattachée, sinon `UNAVAILABLE` : l'absence de tâche ne prouve pas l'absence de plan |
| `knownBlocker` | évaluation des contraintes pour `IMPLEMENTING` (ADR-0082) : `TRUE` si l'une bloque, sinon `UNAVAILABLE` si l'une est inconnue, sinon `FALSE` |
| `blockingAcceptanceCriterionFailed` | toujours `UNAVAILABLE` |
| `blockingAcceptanceCriterionUnverified` | toujours `UNAVAILABLE` |

Le service émet `CHANGE_WITHOUT_CURRENT_REQUIREMENT` (`WARNING`) sans exigence `CURRENT` reliée, et un seul
`CHANGE_COMPLETENESS_PARTIALLY_OBSERVABLE` (`INFO`) quand un fait est `UNAVAILABLE` : MORPHEUS ne peut pas conclure, ce
qui ne rend pas le changement incorrect.

`ChangeLifecycleQualityService` sait quels faits chaque transition consulte : exigences, contraintes critiques et
critères pour `PROPOSED → SPECIFIED` ; besoin et décisions de conception pour `SPECIFIED → DESIGNED` ; besoin de
conception et plan pour `SPECIFIED → PLANNED` ; plan pour `DESIGNED → PLANNED` ; bloqueur connu pour
`PLANNED → IMPLEMENTING` ; les deux faits de critère bloquant pour `VERIFYING → COMPLETED`. En mode dérivé, un fait
requis `UNAVAILABLE` suffit à ne pas appeler la machine. Un cycle de vie dont le changement est absent du snapshot est
refusé.

### Champ absent d'une source

Un champ dont le modèle n'a pas d'état inconnu est obligatoire : pour le provider Markdown, `completed` d'un bloc
`morpheus task` vaut `true` ou `false`, et le refus nomme le bloc et sa ligne, sans chemin d'hôte. Un défaut qui est un
état du modèle est permis : `verification_status` d'un bloc `acceptance` vaut `UNKNOWN`.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

Un constat est calculé à la demande et un fait non observé reste dit tel : aucun verdict ne repose ainsi sur une valeur
inventée.

1. **Findings** : `QualityFinding`, trié par sujet, code puis message, jamais persisté, pas plus qu'un rapport ; les
   services n'en rendent que de `DETERMINISTIC`.
2. **Snapshot** : `ACTIVE` par projet (`Optional.empty()` sans lui), `ACTIVE` ou `RETIRED` explicite, exigences
   `CURRENT` seules ; sans projection métier, échec (ADR-0192).
3. **Couverture** : exigence sans lien direct → `ORPHAN_REQUIREMENT` ; tâche sans `AFFECTS` publié vers une exigence
   `CURRENT` → `IMPLEMENTATION_TASK_WITHOUT_REQUIREMENT` ; un finding par critère non vérifié, selon son
   `VerificationStatus`.
4. **Population vide** : le ratio `1.0` n'est pas une mesure ; `CoverageRatioStatus.UNDEFINED_EMPTY_POPULATION` en est
   le seul prédicat ; les comptes restent de vrais zéros.
5. **Faits tri-état** : les neuf faits du cycle de vie valent `TRUE`, `FALSE` ou `UNAVAILABLE`, dérivés du seul
   snapshot.
6. **Cycle de vie** : reçu, jamais reconstruit ; un fait requis `UNAVAILABLE` donne
   `LIFECYCLE_REQUIRED_FACT_UNAVAILABLE`, un bloqueur `LIFECYCLE_TRANSITION_BLOCKED` ; en mode explicite, les faits
   fournis passent tels quels.
7. **Décisions et références** : `DESIGN_DECISION_WITHOUT_TRACE` sans `DECIDED_BY`, justification
   `UNAVAILABLE_IN_NORMALIZED_MODEL`, un code par état dégradé, sans nouvelle résolution.
8. **Rapport agrégé** : une divergence de snapshot est une erreur ; aucun code réinterprété ; cycle de vie non agrégé
   (`REQUIRES_EXPLICIT_LIFECYCLE_INPUT`) ; mêmes findings en mémoire et en SQLite.
9. **Non observé** : toute réponse le dit, au-delà de la qualité ; jamais complète si tronquée, jamais mesurée sans
   mesure.

Périmètre : `application.quality`, ses surfaces, la lecture des sources. Hors périmètre : règles de transition
(ADR-0119).

## Do's and Don'ts

### Do

- Lire `CoverageRatioStatus` avant le ratio, sur toute surface.
- Refuser l'absence d'un champ source dont le modèle n'a pas d'état inconnu.
- Joindre à un finding l'evidence de son sujet ou du lien concerné.

### Don't

- Ne jamais convertir `UNAVAILABLE` en `FALSE` ni en `TRUE`.
- Ne pas réécrire ailleurs le prédicat de population vide, ni recalculer dans le rapport agrégé la règle d'un service.
- Ne pas synthétiser un lien, une justification ou un critère, ni convertir un `Scenario` en critère.
- Ne pas déduire le cycle de vie du snapshot, de l'état temporel ou de l'achèvement des tâches.
- Ne pas lire les risques d'un changement comme des bloqueurs.

## Consequences

### Positive

- Un verdict de transition n'est jamais rendu sur une donnée inventée.
- Le rapport agrégé et ses composants ne peuvent pas diverger.
- Un seuil de couverture sur un projet vide rend `UNKNOWN`, qu'une policy peut forcer en `BLOCK` par override explicite
  (ADR-0093).

### Negative

- Trois faits restent `UNAVAILABLE` en permanence : une transition qui les consulte n'est évaluable qu'en mode
  explicite.
- Un changement sans contrainte ne passe pas `PROPOSED → SPECIFIED` en mode dérivé.
- Un client qui ignore `requirementCoverageStatus` lit `1.0`.

### Risks

- Un critère rattaché à une exigence que le changement ne relie pas par `AFFECTS` n'est pas compté : le lien est la
  seule preuve d'appartenance.
- `knownBlocker` vaut `FALSE` sans contrainte (« aucun bloqueur connu ») ; `criticalConstraintsKnown` porte la
  complétude.
- Un ratio sur une population dupliquée par composition est `UNKNOWN` pour la policy (ADR-0084) mais publié `MEASURED`
  par `quality`.

### Réversibilité

Aucun finding n'est persisté : changer une règle de calcul ne migre rien. Retirer un code ou un état change en revanche
des contrats publics et le résultat des policies.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-architecture-tests`, sauf mention contraire :

- `RequirementQualityContractTest`, `TaskAcceptanceQualityContractTest`, `DecisionReferenceQualityContractTest` :
  couverture, critères, décisions et références, politique de snapshot, parité des stores.
- `ChangeCompletenessAbsentObservationContractTest`, `ChangeLifecycleQualityContractTest` : faits tri-état, transition
  non évaluée sur fait indisponible, mode explicite.
- `AggregateQualityReportContractTest`, `QualityReportSnapshotCoherenceTest` : agrégat, snapshot unique, cycle de vie
  exclu.
- `CoverageRatioHasOneEmptyPopulationPredicateTest`, `EmptyPopulationQualityPolicyContractTest` et
  `MorpheusCliTest#aProjectWithoutRequirementsOrTasksHasNoCoverageMeasurement` (`morpheus-cli`) : population vide.
- `StructuredMarkdownStrictValidationTest` (`morpheus-provider-markdown`) : bloc `task` sans `completed` refusé.
- Constructeurs de `QualityFinding`, `RequirementTraceabilityCoverage`, `QualityReportMetrics` et `QualityReport` :
  confiance, ratio ou findings incohérents refusés.

### Manual Enforcement

- La revue vérifie qu'une nouvelle analyse ne rend pas `FALSE` pour un fait non observé : aucune règle transverse ne le
  fait.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M6](../../project/validation/VALIDATION_M6.md).
- Décision 9, appliquée ailleurs : [ADR-0092](ARCH-0092-provider-neutral-query-dsl-saved-views-reporting.md),
  [ADR-0093](ARCH-0093-provider-neutral-policy-packs-governance-automation.md),
  [ADR-0181](ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md),
  [ADR-0183](ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md),
  [ADR-0186](GEN-0186-tenir-un-contrat-cli-scriptable-valide-avant-tout-effet.md).
- Voir aussi : [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md) (critères),
  [ADR-0082](DATA-0082-explicit-constraint-semantics-and-blocking-policy.md) (contraintes),
  [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) (cycle de vie),
  [ADR-0123](ARCH-0123-vues-compactes-et-json-canonique.md) (vue compacte),
  [ADR-0192](ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) (lectures),
  [ADR-0142](DATA-0142-references-externes.md) (références externes),
  [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) (pas de LLM).
- Remplace : [ADR-0048](../../project/history/adr/0048-quality-findings-and-requirement-coverage.md), [ADR-0049](../../project/history/adr/0049-task-requirement-coverage-and-acceptance-gap.md), [ADR-0050](../../project/history/adr/0050-change-completeness-and-lifecycle-quality.md), [ADR-0051](../../project/history/adr/0051-decision-and-external-reference-quality.md), [ADR-0052](../../project/history/adr/0052-aggregate-quality-report-and-compact-view.md) · Remplacé par : —
