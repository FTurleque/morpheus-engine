---
id: ARCH-0093
title: "Automatiser la gouvernance par des policy packs déclaratifs, versionnés et neutres"
domain: architecture
rules: false
---

# Automatiser la gouvernance par des policy packs déclaratifs, versionnés et neutres

## Context

MORPHEUS évalue déjà les contraintes (ADR-0082), les transitions (ADR-0119), les mutations contrôlées du cycle de vie
(ADR-0187), la qualité (ADR-0124) et les requêtes (ADR-0092). Une équipe veut réunir ces règles en ensembles qu'elle
distribue, versionne et active. Ces ensembles ne doivent créer ni un second moteur de vérité, ni un moyen d'exécuter
du texte, du SQL ou du code fourni dans une configuration.

### Critères de décision

1. Une règle n'exécute rien que MORPHEUS n'ait défini. Ce critère prime.
2. Une décision reste explicable et reproductible : la version, la preuve et l'override se retrouvent.
3. Évaluer, simuler ou activer une politique ne change aucun fait publié.

### Alternatives

- **Des règles en script, expression libre ou SQL** — plus expressives, mais elles rendent une configuration
  exécutable. Analyse du 2026-12-22.
- **Déduire la politique du texte des contraintes** — le texte d'une contrainte n'est pas une politique exécutable, et
  deux lectures en donneraient deux règles. Analyse du 2026-12-22.
- **Modifier un pack en place** — une décision passée ne serait plus reproductible. Analyse du 2026-12-22.

### Identifiants

```text
PolicyIds.PackId     identité stable du pack
PolicyIds.VersionId  identité immuable d'une version
PolicyIds.RuleId     identité stable d'une règle dans le pack
revision             CAS de la configuration courante du pack
versionNumber        numéro monotone et immuable d'une version publiée
```

### Ce que lit chaque type de règle

- **Garde de contraintes** : les `ConstraintEvaluation` du moteur de contraintes, et la présence de décisions
  explicitement bloquantes pour une cible de cycle de vie déclarée.
- **Garde de cycle de vie** : l'évaluation de transition en lecture seule ; elle recommande `BLOCK`, `WARN`, `PASS` ou
  `UNKNOWN`.
- **Seuil de qualité** : une métrique du registre fermé `PolicyRule.QualityMetric`, comparée à un seuil numérique.
- **Assertion de requête** : `QueryDefinition` et `QueryExecutionService` ; `totalMatches` est comparé par un opérateur
  de comptage fermé.

### Budgets

`PolicyBudgets` borne notamment les règles par pack, les packs actifs et les overrides par scope, la longueur du nom
d'un pack et de la description d'une règle, et les règles évaluées par un dry-run. Le budget d'une garde de contraintes
compte une entrée d'evidence par évaluation : il borne l'observation sans refuser la configuration. Une page
d'évaluations (`ConstraintEvaluationQueryService`) filtre et trie toutes les contraintes du changement, d'où un total et
un ordre déterministes, puis n'évalue que sa tranche.

## Decision

**Statut : acceptée (2026-07-29).** Responsable : mainteneur du dépôt.

La gouvernance s'écrit en policy packs déclaratifs à types de règles fermés (`com.morpheus.application.policy`) : rien
de configuré n'est exécutable.

1. Le nom n'est pas l'identité. Une mise à jour crée une version (`versionNumber` monotone), sans toucher une version
   publiée ; `revision` est le CAS.
2. `PolicyRule.Kind` fermé (`CONSTRAINT_GUARD`, `LIFECYCLE_GUARD`, `QUALITY_THRESHOLD`, `QUERY_ASSERTION`),
   configuration scellée `PolicyRule.Config`. Ni script, expression libre, SQL, nom de classe, code de plugin ou gabarit
   LLM, ni analyse de `Constraint.statement()`, ni syntaxe ajoutée au DSL.
3. `PolicyScope` : `ProjectSpecificationId` ou `PortfolioId`, jamais workspace, dépôt, provider ou chemin.
4. Applicabilité `APPLICABLE` / `NOT_APPLICABLE` / `UNKNOWN`, décision `PASS` / `WARN` / `BLOCK` / `UNKNOWN`.
   Information absente : `UNKNOWN`. Seule une règle ou un override explicite produit `BLOCK`.
5. `PolicyConfiguration.Override` (règle, scope, mode `DISABLE` / `FORCE_WARN` / `FORCE_BLOCK`, raison, acteur,
   révision, instant) garde décision, provenance, evidence et raison d'origine.
6. Activation de `(PackId, VersionId)` sur un scope, sous CAS. Un dry-run n'active, n'override ni n'audite rien. Rien
   ne publie de snapshot ni ne mute cycle de vie ou vérité provider.
7. Chaque `PolicyConfiguration.AuditAction` écrit un `PolicyConfiguration.AuditRecord` append-only, hors audit
   d'ADR-0187.
8. Dépassement de `PolicyBudgets` rejeté avant exécution partielle. Au-delà de
   `PolicyBudgets.MAX_CONSTRAINT_EVALUATIONS_PER_FACT`, une garde rend `UNKNOWN`
   (`EVALUATION_BUDGET_REACHED:<budget> …`) ; tout observé : `PASS` ; `BLOCKING` vue : `FAIL`.
9. Port `PolicyPackStore` (mémoire, SQLite), migration additive `V015__policy_packs.sql`. Mêmes intentions sur CLI, MCP
   et HTTP (`contracts/public-surfaces.tsv`).

Périmètre : policy packs. Hors périmètre : règles du domaine et mutations.

## Do's and Don'ts

### Do

- Créer une nouvelle version pour toute mise à jour d'un pack.
- Activer une version par CAS, sur un scope projet ou portfolio explicite.
- Rendre `UNKNOWN`, avec sa raison, quand l'information manque ou que le budget a arrêté le parcours.
- Garder la décision originale à côté de l'override appliqué.
- Auditer création, mise à jour de version, activation, désactivation, pose et retrait d'override.
- Simuler une version non active par un dry-run, qui rend une réponse transport-safe.

### Don't

- Ne pas convertir `UNKNOWN` en `BLOCK`, ni conclure `PASS` après un parcours interrompu par un budget.
- Ne pas déduire un blocage de la sévérité d'une règle.
- Ne pas exécuter un script, une expression libre, du SQL, un nom de classe ou du code de plugin comme règle.
- Ne pas analyser le texte d'une contrainte pour en déduire une politique.
- Ne pas muter cycle de vie, snapshot ou vérité provider depuis une évaluation, une activation ou un dry-run.
- Ne pas modifier le contenu d'une version publiée, ni réécrire une migration.
- Ne pas dériver un scope d'un workspace, d'un dépôt, d'un provider ou d'un chemin.

## Consequences

### Positive

- Les politiques se partagent, se versionnent et s'expliquent, en réutilisant les sémantiques existantes.
- Une politique se simule sans effet avant d'être activée.

### Negative

- Les types de règles et les métriques n'évoluent que par un changement de code.
- La configuration a son propre store, ses versions, son audit et sa migration SQLite.
- Un changement dont les contraintes dépassent le budget rend `UNKNOWN` même sans contrainte bloquante observée ; une
  politique qui force `UNKNOWN` en `BLOCK` par override explicite le bloque.

### Risks

- La garde de cycle de vie (`DefaultPolicyFactResolver.lifecycle()`) passe par `ChangeTransitionEvaluationService`, qui
  évalue toutes les contraintes du changement sans budget. La borner changerait sa sémantique : c'est une autre
  décision.

### Réversibilité

Retirer les packs laisserait intacts les faits, les contraintes et le cycle de vie, qu'ils ne modifient pas. Il
faudrait retirer leurs surfaces publiques et abandonner la configuration et l'audit persistés.

## Compliance and Enforcement

### Automated Enforcement

- `PolicyPlatformArchitectureTest` (`morpheus-architecture-tests`, paquet `m25`) : aucune dépendance à un adaptateur, un
  provider ou un store concret ; aucun contrat d'exécution de script, de SQL ou de réflexion ; mêmes familles
  d'intentions dans le manifeste et l'OpenAPI.
- Même paquet : `PolicyPackContractTest`, `PolicyCodecAndBudgetContractTest`, `PolicyPersistenceParityTest`,
  `PolicyStoreAtomicityContractTest`, `PolicyAuditOrderTest`.
- `morpheus-application` : `ConstraintGuardBudgetTest` (`UNKNOWN` au-delà du budget, `PASS` si tout est observé, `FAIL`
  sur une contrainte bloquante vue) et `ConstraintEvaluationPageTest` (une page n'évalue que sa tranche).
- `scripts/validate-m25.ps1` et `scripts/validate-m25.sh` : gate du jalon.

### Manual Enforcement

- La revue vérifie que le dry-run et l'activation ne mutent rien au-delà de ce que les tests exercent.

## References

- Changement OpenSpec : `openspec/changes/archive/2026-10-29-decide-constraint-blocking-in-the-domain/`.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [plateforme de politiques](../../developer/POLICY_PLATFORM.md),
  [portfolio](../../developer/PORTFOLIO_INTELLIGENCE.md),
  [VALIDATION_M25](../../project/validation/VALIDATION_M25.md).
- Remplace : — · Remplacé par : —
- [ADR-0082](DATA-0082-explicit-constraint-semantics-and-blocking-policy.md) (contraintes),
  [ADR-0084](ARCH-0084-provider-neutral-multi-provider-composition.md) (ratio `UNKNOWN` sous duplication),
  [ADR-0092](ARCH-0092-provider-neutral-query-dsl-saved-views-reporting.md) (DSL de requête),
  [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) (transition tri-état),
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (qualité),
  [ADR-0187](SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md) (écriture contrôlée).
