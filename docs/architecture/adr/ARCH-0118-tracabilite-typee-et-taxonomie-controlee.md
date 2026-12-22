---
id: ARCH-0118
title: "Tracer par des liens typés selon une taxonomie contrôlée"
domain: architecture
rules: false
---

# Tracer par des liens typés selon une taxonomie contrôlée

## Context

MORPHEUS doit dire quelle exigence justifie une tâche, quels critères valident une exigence, quelle décision explique un
changement, et pourquoi un élément figure dans le contexte remis à un agent. Ces réponses demandent des relations
explicites entre entités, avec leur preuve.

Sans vocabulaire fermé, plusieurs providers nommeraient la même relation `IMPLEMENTS`, `REALIZES` ou `FULFILLS` :
requêtes, couverture et intégrations deviendraient incohérentes. Deux providers qui observent la même relation doivent
produire la même sémantique, et une relation nouvelle ne doit pas imposer de refondre le store.

### Critères de décision

1. Une relation se lit et se compare de la même façon quel que soit le provider. Ce critère prime.
2. Un lien dit d'où il vient et ce qui le prouve.
3. Le stockage reste générique quand la taxonomie s'étend.

### Alternatives

Toutes ont été étudiées à l'époque (ADR-0118).

- **Relations laissées dans le texte** — impossibles à interroger de façon déterministe sans retraitement.
- **Colonnes ou clés étrangères propres à chaque entité** — rigides dès que les types de liens évoluent.
- **Relation libre de type `String`** — impossible à gouverner dans la durée.
- **Une classe par relation** — coûteuse à faire évoluer pour un stockage générique.

### Champs d'un lien

| Champ | Rôle |
|---|---|
| `id` | `TraceabilityLinkId`, fondé sur `DomainIdentity` |
| `source`, `target` | `TraceabilityEntityRef` : un `TraceabilityEntityKind` et une `DomainIdentity` |
| `relationType` | `TraceabilityRelationType` |
| `origin` | `TraceabilityLinkOrigin` : `EXPLICIT` (déclaré par la source), `DERIVED` (calculé de façon déterministe), `HEURISTIC` (hypothèse) |
| `resolution` | `TraceabilityResolutionState` : `RESOLVED`, `PARTIALLY_RESOLVED`, `UNRESOLVED`, `HEURISTIC` |
| `confidence` | `TraceabilityConfidence` optionnelle, réel fini |
| `evidenceIds` | ensemble immuable et non vide d'`EvidenceId` |
| `observedAt` | instant où MORPHEUS a observé ou produit le lien |

Les types d'extrémité sont `PROJECT`, `SPECIFICATION`, `REQUIREMENT`, `SCENARIO`, `CHANGE`, `REQUIREMENT_DELTA`,
`CONSTRAINT`, `DESIGN_DECISION`, `IMPLEMENTATION_TASK`, `ACCEPTANCE_CRITERION`, `EVIDENCE` et `EXTERNAL_REFERENCE`. Les
couples et les cardinalités inhabituels se signalent par diagnostic, pas par une contrainte de stockage.

### Taxonomie

| Relation | Classe sémantique | Transitivité | Nom inverse |
|---|---|---|---|
| `REFINES` | `STRUCTURAL` | `CONTEXTUAL` | `REFINED_BY` |
| `DERIVES_FROM` | `STRUCTURAL` | `CONTEXTUAL` | `DERIVES` |
| `CONSTRAINS` | `CONSTRAINT` | `NON_TRANSITIVE` | `CONSTRAINED_BY` |
| `SATISFIES` | `REALIZATION` | `NON_TRANSITIVE` | `SATISFIED_BY` |
| `IMPLEMENTS` | `REALIZATION` | `NON_TRANSITIVE` | `IMPLEMENTED_BY` |
| `VALIDATES` | `VERIFICATION` | `NON_TRANSITIVE` | `VALIDATED_BY` |
| `VERIFIED_BY` | `VERIFICATION` | `NON_TRANSITIVE` | `VERIFIES` |
| `DEPENDS_ON` | `DEPENDENCY` | `CONTEXTUAL` | `DEPENDENCY_OF` |
| `AFFECTS` | `IMPACT` | `NON_TRANSITIVE` | `AFFECTED_BY` |
| `DECIDED_BY` | `DECISION` | `NON_TRANSITIVE` | `DECIDES` |
| `SUPERSEDES` | `HISTORY` | `CONTEXTUAL` | `SUPERSEDED_BY` |
| `LINKS_TO_CODE` | `EXTERNAL` | `NON_TRANSITIVE` | `CODE_LINKED_FROM` |
| `LINKS_TO_TEST` | `EXTERNAL` | `NON_TRANSITIVE` | `TEST_LINKED_FROM` |
| `RELATED_TO` | `WEAK_ASSOCIATION` | `NON_TRANSITIVE` | `RELATED_TO` |

Relations à ne pas confondre :

- `IMPLEMENTS` relie un travail à l'intention qu'il réalise ; `SATISFIES` dit une conformité plus générale ;
- `VALIDATES` décrit le rôle d'un critère ; `VERIFIED_BY` nomme une preuve ou un mécanisme concret ;
- `SUPERSEDES` reste compatible avec le versionnement et ne recopie pas les liens de prédécesseur entre snapshots.

La direction canonique se lit comme une phrase : `Scenario REFINES Requirement`, `Constraint CONSTRAINS Change`,
`ImplementationTask IMPLEMENTS Requirement`, `AcceptanceCriterion VALIDATES Requirement`.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

Un lien est générique mais typé par une énumération fermée : c'est la seule option qui donne la même sémantique à tous
les providers sans figer le stockage.

1. **Lien** : `com.morpheus.domain.traceability.TraceabilityLink`, record immuable. Son `TraceabilityLinkId` ne dérive
   ni du contenu, ni d'une version, ni d'un snapshot ; `observedAt` ne remplace ni version, ni snapshot, ni
   `TemporalState`.
2. **Extrémités** : `TraceabilityEntityKind` et `DomainIdentity` ; une identité sous deux types fait deux références. Un
   type n'entre que pour une entité normalisée de production. Aucun couple n'est vérifié.
3. **Taxonomie** : `TraceabilityRelationType` seul, avec classe, transitivité et nom inverse. La direction stockée
   compte ; l'inverse (`inverseQueryName()`) est une vue de requête, jamais persistée ni comptée comme seconde preuve.
4. **Transitivité** : `NON_TRANSITIVE` ou `CONTEXTUAL`, jamais universelle ni déduite du stockage.
5. **Orthogonalité** : le type ne code ni origine, ni résolution, ni confiance. La confiance, dans `[0.0, 1.0]`, est
   obligatoire si origine ou résolution vaut `HEURISTIC` ; un tel lien n'est jamais présenté comme explicite.
6. **Preuve** : au moins un `EvidenceId`, sans doublon. Un lien non résolu reste visible en `UNRESOLVED` ; un lien que
   la source ne porte plus est invalidé à la synchronisation ; `EXTERNAL_REFERENCE` marque un lien cross-engine.
7. **Providers** : une relation propre est mappée si sa sémantique est équivalente, sinon gardée en métadonnées ou
   proposée par ADR. Une relation n'entre que pour un besoin concret ; `RELATED_TO` n'est jamais une preuve forte.
8. **Frontière** : le domaine ignore providers, stores, transports, MINOS, NEXUS et JARVIS.

Périmètre : `com.morpheus.domain.traceability` et les providers. Hors périmètre : dérivation, persistance et traversée
(ADR-0183), références externes (ADR-0142).

## Do's and Don'ts

### Do

- Donner à chaque lien un `TraceabilityLinkId` explicite, une preuve et, s'il est heuristique, une confiance.
- Exposer une relation inverse sous le nom que porte la relation.
- Garder en métadonnées une relation de provider sans équivalent.

### Don't

- Ne pas introduire de relation de type `String`, ni laisser un provider ajouter un type public.
- Ne pas coder l'origine ou la confiance dans le nom du type (`HEURISTIC_IMPLEMENTS`).
- Ne pas persister l'arête inverse ni affirmer une arête transitive.
- Ne pas hacher `(source, relation, target)` pour en faire une identité.
- Ne pas supprimer en silence un lien non résolu.
- Ne pas employer `RELATED_TO` comme fourre-tout.

## Consequences

### Positive

- Couverture, orphelins et chemins de justification reposent sur des liens interrogeables.
- Les contrats exposés restent stables d'un provider à l'autre.

### Negative

- Certains mappings de provider restent imparfaits.
- Redéfinir une relation peut imposer une migration des liens persistés.

### Risks

- Une taxonomie trop large se dilue, trop étroite elle pousse vers `RELATED_TO` : toute extension passe par un ADR et un
  cas d'usage concret.

### Réversibilité

Ajouter une relation est peu coûteux. Retirer ou redéfinir une relation touche les liens persistés, les contrats publics
et chaque mapping de provider.

## Compliance and Enforcement

### Automated Enforcement

- `TraceabilityLinkTest` (`morpheus-domain`) : taxonomie exacte (`controlledTaxonomyContainsExactlyTheMvpRelations`),
  références typées, preuve obligatoire et dédupliquée, confiance exigée et bornée, identités distinctes pour des arêtes
  semblables. Les constructeurs de `TraceabilityLink` et `TraceabilityConfidence` rejettent à la construction.
- `LayerDependencyTest#domainMustNotDependOnAdapters` (`morpheus-architecture-tests`) : la frontière du domaine.
- `ExternalTraceabilityContractTest#brokenReferenceRemainsVisibleOnMemoryAndSQLite` (même module) : un lien non résolu
  reste visible sur les deux stores.
- `TraceabilityRelationFilterParityTest` (même module) : filtres identiques dans les deux directions et sur les deux
  stores.

### Manual Enforcement

- La revue refuse une politique de transitivité universelle, un type ajouté pour un seul provider et `RELATED_TO` retenu
  comme preuve forte.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M0](../../project/validation/VALIDATION_M0.md), [VALIDATION_M4](../../project/validation/VALIDATION_M4.md).
- Voir aussi : [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md) (critères et preuves),
  [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (état temporel),
  [ADR-0142](DATA-0142-references-externes.md) (références externes),
  [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) (identité),
  [ADR-0183](ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) (dérivation, persistance,
  traversée).
- Remplace : [ADR-0005](../../project/history/adr/0005-traceability-first-class.md), [ADR-0010](../../project/history/adr/0010-traceability-relation-taxonomy.md), [ADR-0037](../../project/history/adr/0037-traceability-domain-and-controlled-taxonomy.md) · Remplacé par : —
