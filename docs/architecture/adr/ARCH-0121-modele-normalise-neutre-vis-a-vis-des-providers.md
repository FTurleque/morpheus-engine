---
id: ARCH-0121
title: "Normaliser le contenu des providers sans temporalité ni effet appliqué"
domain: architecture
rules: false
---

# Normaliser le contenu des providers sans temporalité ni effet appliqué

## Context

Un provider transforme son format en concepts MORPHEUS. OpenSpec, par exemple, range ses fichiers en `specs/`,
`changes/` et archives, et décrit ses deltas sous `ADDED`, `MODIFIED` et `REMOVED`. Trois confusions menacent à cette
étape : lire la temporalité dans l'arborescence d'un provider, prendre un delta pour son application, et prendre une
case cochée pour l'état du changement.

Certaines sources n'identifient pas leurs éléments : une puce de contrainte ou une ligne de `tasks.md` n'a pas
d'identifiant. En prendre le texte comme identité la ferait changer à chaque reformulation.

### Critères de décision

1. Les conventions d'un provider n'entrent pas dans le domaine. Ce critère prime.
2. Une exigence garde son identité quand un changement la modifie.
3. La baseline courante et une proposition de modification coexistent.

### Alternatives

- **Porter `CURRENT`, `PROPOSED` ou `HISTORICAL` dès la normalisation** — couple la lecture structurelle au
  versionnement et laisse l'arborescence du provider dicter la temporalité. Étudiée à l'époque (ADR-0121).
- **Identifier un élément anonyme par son texte** — l'identité varie à chaque reformulation. Étudiée à l'époque
  (ADR-0121).
- **Appliquer les deltas pendant la lecture** — la proposition écraserait la baseline avant d'être acceptée. Analyse du
  2026-12-22.

### Notions gardées distinctes

```text
content normalization            != temporal projection
Scenario                         != AcceptanceCriterion
DomainIdentity                   != SourceLocator != externalId
source checkbox                  != ChangeLifecycleState
RequirementDeltaId               != RequirementId
RequirementDeltaKind             != TemporalState
structural ownership by ChangeId != traceability graph
```

`RequirementDeltaId` identifie l'occurrence « le changement X modifie l'exigence Y » ; `RequirementId` identifie
l'exigence Y. Une exigence courante et son delta `MODIFIED` partagent donc le même `RequirementId`.

### Lecture d'OpenSpec

`OpenSpecSpecificationContentReader`, le lecteur du port, assemble le résultat d'`OpenSpecCurrentSpecificationReader`,
d'`OpenSpecChangeMetadataReader` et d'`OpenSpecRequirementDeltaReader`. Ses clés sont
`constraint:<changeKey>:<ordinal>`, `task:<changeKey>:<ordinal>`, `requirement:<specificationKey>/<slug>` et
`requirement-delta:<changeKey>:<kind>:<requirementKey>`.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

La normalisation rend un contenu structurel, sans temporalité ni effet : les conventions d'un provider s'arrêtent ainsi
à son adaptateur.

1. **Contenu** : `ProjectSpecification`, `Specification`, `Requirement`, `Scenario`, `ChangeProposal`,
   `RequirementDelta`, `Constraint`, `DesignDecision`, `ImplementationTask`, `AcceptanceCriterion`, `Provenance`,
   `Evidence`, `ExternalReference`, sans `TemporalState` ; la temporalité les enveloppe (ADR-0136). Un scénario n'est
   critère d'acceptation que par règle (ADR-0081).
2. **Identité** : `DomainIdentity` (UUIDv7 par provider, ADR-0168), `SourceLocator` et clé externe sont distincts ; même
   clé, deux providers : deux identités ; jamais le texte.
3. **Changement** : `ChangeId`, `ConstraintId`, `DesignDecisionId`, `TaskId` ; chaque sous-entité référence son
   `ChangeId`. Ni cycle de vie ni promotion `CURRENT` (ADR-0119) ; une tâche garde seulement `completed`, s'il vient
   d'une case à cocher.
4. **Anonymes** : clé structurelle par position (décision titrée : `changeKey` et titre) ; la continuité se déclare,
   sans fusion par ressemblance.
5. **Deltas** : `RequirementDelta` (`ADDED`, `MODIFIED`, `REMOVED`) a sa clé ; son `RequirementId` vient de la clé de
   l'exigence courante. `ADDED` : identité hors baseline ; `MODIFIED` : même `RequirementId`, contenu séparé ; seul
   `REMOVED` se passe d'énoncé. Ses scénarios restent dans `RequirementDelta.scenarios`.
6. **Enveloppe** : `NormalizedProjectContent` refuse entité hors projet, référence inconnue, identité en double dans sa
   famille, provenance sans preuve. Chaque entité a une `Provenance` (`SourceLocator`, `EvidenceId` vers une
   `Evidence` : plage, SHA-256).
7. **Lecteurs** : séparés, pas de parser monolithique.

Périmètre : domaine, port de lecture et providers. Hors : traçabilité (ADR-0118), application des deltas, non livrée
(ADR-0176).

## Do's and Don'ts

### Do

- Donner à chaque entité une provenance et une preuve présentes dans l'enveloppe.
- Résoudre l'exigence d'un delta par la clé externe de l'exigence courante.
- Déclarer la continuité d'un élément anonyme réordonné.

### Don't

- Ne pas ajouter `TemporalState` à un record normalisé, ni le déduire d'un dossier.
- Ne pas dériver une clé ou une identité d'un texte.
- Ne pas lire une case cochée comme l'état du changement.
- Ne pas verser un `ADDED` ou les scénarios d'un delta dans le contenu courant.
- Ne pas inventer l'énoncé d'un delta `REMOVED`.

## Consequences

### Positive

- Le modèle se teste avec plusieurs providers, et chaque lecteur séparément.
- Une exigence modifiée garde son identité sans écraser sa baseline.

### Negative

- Le contenu normalisé seul ne donne pas de vue courante : il faut la projection temporelle.
- Réordonner des éléments anonymes change leur clé.

### Risks

- Un provider qui tirerait une clé du texte casserait l'identité à chaque reformulation : à relire à chaque nouveau
  lecteur.

### Réversibilité

Les identités persistées découlent des clés externes. Changer une règle de clé donne de nouvelles identités aux entités
déjà publiées et coupe leur historique, sauf migration des correspondances.

## Compliance and Enforcement

### Automated Enforcement

- `NormalizedProjectContentTest` (`morpheus-application`) : rejets de l'enveloppe, et `MODIFIED` accepté avec l'identité
  de sa baseline. Les constructeurs de `NormalizedProjectContent` et `RequirementDelta` rejettent à la construction.
- `OpenSpecChangeMetadataReaderTest#anonymousConstraintAndTaskKeysAreStructuralNotTextDerived`
  (`morpheus-provider-openspec`) : clés structurelles.
- `OpenSpecRequirementDeltaReaderTest` (même module) : identité logique réutilisée sans remplacer la baseline, `REMOVED`
  sans énoncé inventé.
- `LayerDependencyTest#domainMustNotDependOnAdapters` et `ProviderAntiLockInTest` (`morpheus-architecture-tests`) :
  neutralité du domaine et des consommateurs.

### Manual Enforcement

- La revue vérifie qu'aucun record normalisé ne porte `TemporalState` et qu'aucun lecteur ne tire une clé du texte.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M2](../../project/validation/VALIDATION_M2.md).
- Voir aussi : [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md) (critères),
  [ADR-0118](ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) (traçabilité),
  [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) (cycle de vie),
  [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (temporalité),
  [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) (persistance),
  [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) (identité),
  [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) (historique publié ; aucune
  application de delta).
- Remplace : [ADR-0022](../../project/history/adr/0022-m2-normalized-content-before-temporal-projection.md), [ADR-0024](../../project/history/adr/0024-m2-change-metadata-normalization.md), [ADR-0025](../../project/history/adr/0025-m2-requirement-delta-normalization.md) · Remplacé par : —
