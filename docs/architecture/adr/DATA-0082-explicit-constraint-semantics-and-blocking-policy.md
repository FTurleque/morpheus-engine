---
id: DATA-0082
title: "Sémantique explicite des contraintes et politique de blocage"
domain: data
rules: false
---

# Sémantique explicite des contraintes et politique de blocage

## Context

Une `Constraint` porte une identité, un changement, un texte et une provenance. Le cycle de vie d'un changement et son
état d'orchestration (ADR-0119) doivent savoir si elle bloque une transition, sans traiter son texte comme une
politique exécutable :

```text
applicable != blocking        UNKNOWN != BLOCKED
warning != blocker            constraint text != executable policy
```

Une évaluation (`ConstraintEvaluation`) expose `constraintId`, `changeId`, `targetState`, `state`, `applicability`,
`severity`, `satisfaction`, `blockingPolicy`, `reason`, `supportingEvidenceIds` et `sourceEvidenceId` : un blocage se
lit avec sa raison et sa provenance.

La migration `V010__constraint_semantics.sql` porte ces champs, avec deux relations ordonnées : les cibles de
lifecycle bloquées et les preuves de support.

Le provider synthétique fournit un cas de chaque sorte : une contrainte violée qui bloque la transition ciblée, une
contrainte `WARNING` violée mais `NON_BLOCKING`, une contrainte sans sémantique qui reste `UNKNOWN`.

### Critères de décision

1. Un blocage s'explique par des faits déclarés, jamais par une heuristique. Ce critère prime.
2. Une information absente reste visible comme absente.
3. Le modèle reste indépendant des providers.

### Alternatives

Étudiées à l'époque (texte initial d'ADR-0082, 2026-07-26) :

- **Déduire la politique du texte** — heuristique silencieuse, ni portable ni prouvable.
- **Bloquer dès la sévérité `CRITICAL`** — la sévérité dit l'importance d'un constat, pas la politique.
- **Tenir l'absence de sémantique pour non bloquante** — convertit `UNKNOWN` en « non ».
- **Une politique propre à un provider dans le domaine** — lie le domaine à ce provider.

## Decision

**Statut : acceptée (2026-07-26).** Responsable : mainteneur du dépôt.

Une `Constraint` ne bloque que par une politique déclarée, car c'est la seule source explicable ; son texte n'est
jamais une politique.

1. **Applicabilité** : `ConstraintApplicability`, `APPLICABLE`, `NOT_APPLICABLE` ou `UNKNOWN`,
   qui n'est jamais converti.
2. **Sévérité** : `ConstraintSeverity`, `INFO`, `WARNING`, `ERROR`, `CRITICAL` ou `UNKNOWN`, ne décide jamais seule.
3. **Satisfaction** : `ConstraintSatisfaction` ; `SATISFIED` et `VIOLATED` exigent une preuve de support, sinon
   `UNKNOWN`.
4. **Politique** : `ConstraintBlockingPolicy`, en mode `NON_BLOCKING` ou `UNKNOWN` sans cible, ou
   `BLOCK_WHEN_VIOLATED` avec au moins une cible de lifecycle explicite.
5. **Évaluation** : `Constraint.evaluateFor` (domaine) rend un `ConstraintEvaluation` pour un état cible, dans cet
   ordre : `NOT_APPLICABLE` → `NOT_APPLICABLE` ; applicabilité ou politique `UNKNOWN` → `UNKNOWN` ; `NON_BLOCKING` ou
   cible hors politique → `NON_BLOCKING` ; satisfaction `UNKNOWN` → `UNKNOWN`, `SATISFIED` → `NON_BLOCKING`,
   `VIOLATED` → `BLOCKING`. L'application la demande au domaine et ne lit aucune constante d'applicabilité, de mode ou
   de satisfaction.
6. **Sans sémantique** : la contrainte reste `UNKNOWN` sur les quatre axes, visible et requêtable, jamais bloquante.
7. **Persistance** : `store-memory` et `store-sqlite` rendent la même projection, cibles et preuves ordonnées
   comprises, y compris après réouverture.
8. **Lifecycle** : une décision structurelle `ALLOWED` et une contrainte `BLOCKING` pour la cible donnent `BLOCKED`,
   expliqué par la contrainte. `UNKNOWN` ne devient jamais un blocker ; il rend le fait de blocage indisponible quand
   il est requis.

Périmètre : domaine, application, stores, providers. Hors périmètre : invariants structurels du lifecycle (ADR-0119).

## Do's and Don'ts

### Do

- Exposer l'état, la raison et les preuves de chaque évaluation.
- Expliquer une transition bloquée par chaque contrainte `BLOCKING` qui la cause.
- Laisser `UNKNOWN` une contrainte historique ou OpenSpec sans sémantique.

### Don't

- Ne pas déduire une applicabilité, une satisfaction ou une politique du texte.
- Ne pas convertir `UNKNOWN` en `APPLICABLE`, en `BLOCKING` ni en non bloquant.
- Ne pas bloquer une transition qui n'est pas une cible explicite.
- Ne pas écrire dans le domaine une politique propre à un provider.

## Consequences

### Positive

- Un blocage s'explique toujours par une contrainte, sa politique, sa satisfaction et ses preuves.
- Une contrainte sans sémantique reste visible, sans bloquer ni être ignorée en silence.

### Negative

- Un provider sans sémantique explicite ne produit jamais de contrainte bloquante.
- Le schéma des contraintes compte deux relations ordonnées de plus.

### Risks

- Une décision qui exige le fait de blocage reste indisponible tant qu'une contrainte pertinente est `UNKNOWN` :
  l'appelant doit traiter ce cas.

### Réversibilité

L'ordre d'évaluation se change dans une seule méthode du domaine, mais change le verdict de transitions existantes.
Retirer un axe exigerait une migration SQLite et une rupture des contrats publics.

## Compliance and Enforcement

### Automated Enforcement

- `ConstraintSemanticsTest` (`morpheus-domain`) : cibles exigées ou interdites selon le mode, preuve de support exigée.
- `ConstraintEvaluateForTest` et `ConstraintBlockingDecisionTest` (`morpheus-domain`) : état et raison de chaque
  combinaison, `UNKNOWN` jamais bloquant.
- `ConstraintDecisionInTheDomainArchitectureTest` (`morpheus-architecture-tests`) : l'application ne lit aucune
  constante des entrées de blocage.
- `ConstraintSemanticsPersistenceContractTest` (`morpheus-architecture-tests`) : parité des stores et réouverture.
- `JarvisOrchestrationContractTest` (`morpheus-architecture-tests`) : effet sur les transitions.
- `MorpheusConstraintSemanticsApiContractTest` (`morpheus-api`) et `MorpheusM16McpStdioIntegrationTest`
  (`morpheus-cli`) : restitution par HTTP et MCP.

### Manual Enforcement

- La revue vérifie qu'un provider ne déclare une sémantique que si sa source la donne.

## References

- Changement OpenSpec : `decide-constraint-blocking-in-the-domain` (archivé).
- Vues arc42 : [section 6.5, mutation lifecycle contrôlée](../arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M16](../../project/validation/VALIDATION_M16.md).
- Remplace : — · Remplacé par : —
- Voir aussi : [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) (cycle de vie),
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (faits tri-état),
  [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) (persistance).
