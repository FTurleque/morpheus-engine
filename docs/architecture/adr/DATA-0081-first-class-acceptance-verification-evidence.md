---
id: DATA-0081
title: "Faire du critère d'acceptation et de son état de vérification des entités de première classe"
domain: data
rules: false
---

# Faire du critère d'acceptation et de son état de vérification des entités de première classe

## Context

MORPHEUS refuse de convertir un `Scenario` en critère d'acceptation (ADR-0124). Pour évaluer une couverture
d'acceptation, il lui faut donc un critère qui existe par lui-même, sans confondre quatre notions voisines :

```text
Scenario != AcceptanceCriterion        Test existence != VERIFIED
AcceptanceCriterion != Test            Evidence != assertion
UNKNOWN != FAILED
```

Le domaine possède déjà `Evidence`, `EvidenceId` et `Provenance`, indépendants des providers. Un critère pose deux
questions : d'où vient sa définition (`provenance.evidenceId`), et quelles preuves soutiennent l'état affirmé
(`verificationEvidenceIds`). Les séparer évite de prendre le texte qui définit le critère pour la preuve qu'il est
satisfait.

Les liens de traçabilité qu'un critère ouvre :

```text
Requirement          VERIFIED_BY AcceptanceCriterion
ChangeProposal       VERIFIED_BY AcceptanceCriterion
AcceptanceCriterion  VERIFIED_BY Evidence
```

### Critères de décision

1. Aucun état de vérification n'est inféré. Ce critère prime.
2. Un critère garde un sens identique quel que soit le provider.
3. Aucun type du domaine n'en double un autre.

### Alternatives

Étudiées à l'époque (texte initial d'ADR-0081, 2026-07-26) :

- **Convertir un `Scenario` en `AcceptanceCriterion`** — perd le sens du scénario et viole l'invariant.
- **Une `ExternalReference` vers un test** — un test est un artefact externe, pas la condition d'acceptation ; son
  existence ne prouve pas son succès.
- **Un type `VerificationEvidence`** — double `Evidence` ; la relation au critère porte déjà la distinction.
- **Un booléen `verified`** — ne dit ni inconnu, ni partiel, ni en échec, ni non vérifié.

## Decision

**Statut : acceptée (2026-07-26).** Responsable : mainteneur du dépôt.

Le critère d'acceptation est une entité du domaine, distincte du scénario, du test et de la preuve : seule cette
séparation interdit d'inférer une vérification.

1. **Types** (`com.morpheus.domain.acceptance`) : `AcceptanceCriterionId`, identité possédée par MORPHEUS sur
   `DomainIdentity`, comme `RequirementId` ; `VerificationStatus` ; `AcceptanceCriterion` (`id`, `requirementId` et
   `changeId` optionnels, `title`, `condition`, `verificationStatus`, `verificationEvidenceIds`, `provenance`).
2. `VerificationStatus` vaut `NOT_VERIFIED`, `PARTIALLY_VERIFIED`, `VERIFIED`, `FAILED` ou `UNKNOWN`, jamais déduit de
   la seule présence d'un test, d'une référence externe ou d'un scénario.
3. Au moins un rattachement, `requirementId` ou `changeId`, est présent ; les deux seulement si la source les donne.
   Aucun n'est complété par inférence.
4. `provenance.evidenceId` n'est jamais une preuve de vérification : seuls les `verificationEvidenceIds` le sont.
5. `PARTIALLY_VERIFIED`, `VERIFIED` et `FAILED` exigent au moins une preuve ; `UNKNOWN` et `NOT_VERIFIED`, non. La
   liste est non nulle, sans doublon, triée par `EvidenceId`.
6. `TraceabilityEntityKind` porte `ACCEPTANCE_CRITERION` et `EVIDENCE`. Les liens `VERIFIED_BY` ne dérivent que des
   rattachements explicites et des `verificationEvidenceIds`.
7. `AcceptanceQualityService` (ADR-0124) évalue la couverture d'un snapshot publié ; zéro critère donne `NO_CRITERIA`.
   L'analyse d'un changement proposé n'évalue pas cette couverture.
8. Un provider sans structure d'acceptation explicite ne déclare pas `READ_ACCEPTANCE_CRITERIA` et ne produit aucun
   critère.

Périmètre : domaine, application, stores, providers. Hors périmètre : statut rendu par l'analyse de changement
(`docs/developer/CHANGE_ANALYSIS.md`).

## Do's and Don'ts

### Do

- Rattacher un critère depuis une relation explicite de la source.
- Garder `UNKNOWN` ou `NOT_VERIFIED`, selon les faits observés, quand aucune preuve n'est exploitable.
- Rendre `NO_CRITERIA` pour un snapshot sans critère, jamais « modèle indisponible ».

### Don't

- Ne pas convertir un `Scenario` en `AcceptanceCriterion`.
- Ne pas compléter un rattachement manquant à partir d'un texte.
- Ne pas créer de type de preuve concurrent d'`Evidence`.
- Ne pas affirmer que l'analyse de changement évalue les critères d'acceptation.

## Consequences

### Positive

- L'état de vérification est explicite et accompagné de ses preuves.
- La couverture se calcule et s'expose par la CLI, MCP et HTTP, de façon identique en mémoire et en SQLite.

### Negative

- Une entité normalisée et persistée de plus, avec sa migration et ses vues.
- Un provider sans structure d'acceptation explicite, comme OpenSpec, ne fournit aucun critère.

### Risks

- Lire `UNAVAILABLE_IN_NORMALIZED_MODEL`, rendu par une analyse de changement, comme une absence de critère :
  l'avertissement `ACCEPTANCE_CRITERIA_UNAVAILABLE` l'accompagne et `NO_CRITERIA` reste distinct.

### Réversibilité

Retirer l'entité coûterait une migration du schéma SQLite et une rupture des contrats CLI, MCP et HTTP. Ajouter un état
à `VerificationStatus` reste possible sans toucher aux preuves.

## Compliance and Enforcement

### Automated Enforcement

- `AcceptanceCriterionTest` (`morpheus-domain`) : rattachement, preuve exigée, liste canonique.
- `AcceptanceQualityServiceTest` et `AcceptanceTraceabilityDerivationTest` (`morpheus-application`) : `EVALUATED` et
  `NO_CRITERIA` ; liens `VERIFIED_BY` issus des seuls rattachements explicites.
- `SnapshotBusinessContentPersistenceTest` (`morpheus-architecture-tests`) : persistance en mémoire et en SQLite.
- `OpenSpecSpecificationContentReaderTest` (`morpheus-provider-openspec`),
  `unsupportedSemanticCategoriesAreExplicitAndScenarioIsNeverAcceptanceCriterion` ; `OpenSpecSpecificationProviderTest`
  : capacité non déclarée.
- `contracts/public-surfaces.tsv`, ligne `acceptance.criteria` : surfaces publiques.

### Manual Enforcement

- La revue vérifie qu'un nouveau provider ne déclare la capacité que s'il lit une structure explicite.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 8.4, données et snapshots](../arc42/08-concepts-transverses.md).
- Étude ou PR : [VALIDATION_M15](../../project/validation/VALIDATION_M15.md).
- Remplace : — · Remplacé par : —
- Voir aussi : [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (qualité),
  [ADR-0118](ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) (traçabilité),
  [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) (persistance),
  [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) (identité).
