# Coût d'une évaluation de gouvernance (`policy-evaluation-cost`)

Spec de référence : delta du changement `resolve-each-governance-report-once-per-evaluation`
(`openspec/changes/resolve-each-governance-report-once-per-evaluation/specs/policy-evaluation-cost/spec.md`), spec
principale à l'archivage · Relevé du 2026-12-17 sur `7da873b2`.

## Objet et périmètre

Une évaluation de gouvernance (`policy.evaluate`, `policy.dry-run`) applique les règles d'un ou de plusieurs packs au
snapshot actif d'un projet. Plusieurs règles lisent le même rapport : la capacité fixe qu'une évaluation calcule chaque
rapport partagé une fois et lit les overrides de sa portée une fois, sans changer une décision, une raison, une valeur
observée ni une preuve.

- **Acteurs** : `PolicyEvaluationService` (`evaluate`, `evaluatePack`, `dryRun`), `PolicyFactResolver` et son
  implémentation `DefaultPolicyFactResolver`, le port `PolicyPackStore` ; clients de `policy.evaluate` et
  `policy.dry-run` (CLI `policy evaluate` / `policy dry-run`, outils MCP `evaluate_policies` / `dry_run_policy_pack`,
  `POST /api/v1/policies/evaluate` et `POST /api/v1/policies/dry-run`).
- **Inclus** : lectures des overrides de la portée, rapport qualité, état de composition, contenu métier, requirements
  CURRENT et complétude d'un changement, partagés entre les règles de qualité et de cycle de vie d'une évaluation.
- **Exclus** : le coût interne du rapport qualité (`AUD-PRF-23`) ; la lecture des candidats d'un conflit de
  composition (`AUD-PRF-26`) ; les budgets de `PolicyBudgets` ; les règles de contrainte et de requête, qui relisent
  chacune leur propre lecture du snapshot actif (voir Écarts).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | An evaluation SHALL read the overrides of its scope once | une lecture `listOverrides(scope)` par appel public, jamais un `findOverride` par règle ; chaque règle reçoit l'override de son pack et de son identité | `[EXIGENCE]` |
| R2 | An evaluation SHALL compute each report its quality and lifecycle rules share once | rapport qualité, état de composition, contenu, requirements CURRENT calculés au plus une fois ; complétude une fois par changement nommé | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` (`PolicyEvaluationService.Evaluation`) : chaque appel public ouvre une évaluation qui liste
  les overrides de la portée à la première règle qui en demande un, les indexe par pack puis par règle dans des tables
  ordonnées, et cherche dans cet index. Un override d'une autre portée n'y est pas. La méthode `findOverride` reste au
  port ; l'évaluation ne l'appelle plus. Une lecture reste bornée par `PolicyBudgets.MAX_OVERRIDES_PER_SCOPE`, elle
  comprend les overrides des packs inactifs de la portée.
- **R2** `[EXISTANT VÉRIFIÉ]` (`PolicyFactResolver.forOneEvaluation`, `DefaultPolicyFactResolver.Evaluation`) : le
  service demande au résolveur sa session une fois par appel public. La session de `DefaultPolicyFactResolver` lit le
  snapshot actif d'un projet une fois (`ChangeTransitionEvaluationService.activeSnapshot`) et garde, par projet, le
  rapport qualité (`QualityReportService.assess`), l'état de composition (`CompositionQueryService.findFor`) et les
  évaluations de transition du snapshot (`ChangeTransitionEvaluationService.onSnapshot`, classe
  `SnapshotTransitionEvaluations`), qui lisent le contenu et les requirements CURRENT une fois et évaluent la complétude
  de chaque changement une fois. L'implémentation par défaut du port rend le résolveur lui-même : une lambda de test
  reste valide. `DefaultPolicyFactResolver.resolve` ouvre une session pour la règle qu'on lui donne : appelé seul, il
  coûte ce qu'il coûtait.
- **Sans snapshot actif** : une règle de qualité est `UNKNOWN` (« no ACTIVE snapshot is available for quality
  evaluation »), une règle de cycle de vie aussi (« ... for lifecycle evaluation ») ; l'agrégat est `UNKNOWN`, jamais
  `PASS` ni `BLOCK`. Une portée de portefeuille n'applique ni l'une ni l'autre.
- **Erreur** : une exception levée par un rapport n'est pas gardée ; elle remonte et termine l'évaluation, comme avant.
- **Durée de vie** : la session et l'index des overrides meurent avec l'appel public ; rien ne survit à l'évaluation
  suivante et rien n'est partagé entre fils.

## Diagrammes

### Que lit une évaluation d'un pack de règles de qualité et de cycle de vie ?

Existant (avant) puis cible livrée. Exigences : R1, R2.

```mermaid
sequenceDiagram
    participant E as PolicyEvaluationService
    participant R as Session de DefaultPolicyFactResolver
    participant Q as QualityReportService
    participant T as SnapshotTransitionEvaluations
    participant P as PolicyPackStore
    Note over E,P: Avant : pour chaque règle
    E->>R: resolve(scope, règle)
    R->>Q: assessActive (rapport complet)
    E->>P: findOverride(scope, pack, règle)
    Note over E,P: Après : une fois par appel public
    E->>P: listOverrides(scope), indexé par pack et règle
    E->>R: forOneEvaluation()
    loop chaque règle
        E->>R: resolve(scope, règle)
        alt QUALITY_THRESHOLD, premier besoin
            R->>Q: assess(snapshot actif), gardé
        else LIFECYCLE_GUARD
            R->>T: evaluate(source, cible), contenu et requirements gardés, complétude par changement
        else CONSTRAINT_GUARD, QUERY_ASSERTION
            R->>R: inchangé
        end
    end
    alt aucun snapshot ACTIVE
        R-->>E: Fact.unknown (raison existante)
    end
```

La session vit le temps d'un appel public. Les règles de contrainte et de requête passent par leurs services, qui
relisent le snapshot actif chacun.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Cohérence d'ensemble non promise.** Les règles `CONSTRAINT_GUARD` et `QUERY_ASSERTION`
  relisent le snapshot actif par `ConstraintEvaluationQueryService` et `QueryExecutionService` : un snapshot publié
  entre deux règles d'une même évaluation peut être vu par elles et pas par les règles de qualité et de cycle de vie.
  Hors périmètre du constat, signalé, non traité.
- `[EXISTANT VÉRIFIÉ]` **Lectures qui restent par rapport.** Le rapport qualité lit lui-même le contenu et les
  requirements plusieurs fois (quatre lectures de chaque dans le banc de mesure) : `AUD-PRF-23`. La lecture de
  traçabilité par changement et par requirement croît avec les requirements : `AUD-PRF-23`.
- `[EXISTANT VÉRIFIÉ]` **Budget M19.** La ligne « évaluation d'un pack de gouvernance » de
  `docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md` (128 règles de qualité, borne 2,000 ms) est déclarée avant la
  correction ; sa mesure après correction n'est consignée qu'une fois `AUD-PRF-23` livré, le rapport qualité unique
  restant le coût dominant.
- `[EXISTANT VÉRIFIÉ]` Pas d'ADR : optimisation interne au cœur de policy, retour arrière sans coût
  (`.claude/rules/adr.md`).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Many rules, one override read | séquence | `resolve-each-governance-report-once-per-evaluation` | [`PolicyEvaluationCostTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PolicyEvaluationCostTest.java)`#manyRulesReadTheOverridesOfTheScopeOnce` (évaluation de la portée, d'un pack et essai à blanc ; rien n'est écrit) |
| R1 | Each rule receives its own override | séquence | idem | `PolicyEvaluationCostTest#eachRuleReceivesItsOwnOverride` ; [`PolicyEvaluationServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/PolicyEvaluationServiceTest.java)`#aRuleOfTheSameIdentityInTwoPacksReceivesTheOverrideOfItsOwnPack` et `#anOverrideOfAnotherScopeIsNotApplied` |
| R2 | A pack of quality rules computes one report | séquence | idem | `PolicyEvaluationCostTest#aPackOfQualityRulesComputesOneReport` et `#manyPacksOfQualityRulesComputeOneReport` ; égalité règle par règle : `#everyRuleOfASharedPackReportsWhatItReportsAlone` |
| R2 | Lifecycle guards on one change share their inputs | séquence | idem | `PolicyEvaluationCostTest#lifecycleGuardsOnOneChangeShareTheirInputs` et `#lifecycleGuardsOnTwoChangesReadTheContentAndTheRequirementsOnce` |
| R2 | No active snapshot stays unknown | séquence | idem | `PolicyEvaluationCostTest#aProjectWithoutAnActiveSnapshotStaysUnknownForQualityAndLifecycleRules` ; [`QualityThresholdFactTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/QualityThresholdFactTest.java)`#aProjectWithoutAnActiveSnapshotIsUnknownAndAPortfolioDoesNotApply` ; portefeuille : `PolicyEvaluationCostTest#aPortfolioScopeStillDoesNotApplyToQualityAndLifecycleRules` |
| R2 | The count is checked on every build | séquence | idem | les tests de comptage ci-dessus, rouges quand `findOverride` revient dans la boucle, quand le rapport qualité est refait par règle et quand les évaluations de transition sont rouvertes par règle (violations plantées, Javadoc du test) |

Surface publique : lignes `policy.evaluate` et `policy.dry-run` de
[`contracts/public-surfaces.tsv`](../../../contracts/public-surfaces.tsv).

## Sources

- Pages liées : [`change-orchestration-state.md`](change-orchestration-state.md) (évaluations de transition d'un snapshot,
  `AUD-PRF-21`).
- Budgets de coût : [`../../project/roadmap/M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
- Contrats de politique : `PolicyPackContractTest`, `PolicyPersistenceParityTest` (M25).
