---
id: ARCH-0192
title: "Lectures métier et recherche ordonnée sur le snapshot publié"
domain: architecture
rules: false
---

# Lectures métier et recherche ordonnée sur le snapshot publié

## Context

MORPHEUS répond à des questions métier (une exigence et sa trace, un changement et son contexte) et recherche des
exigences par leur texte. Un projet porte plusieurs snapshots : un seul est `ACTIVE`, les `RETIRED` sont l'historique
publié, les autres états sont des étapes techniques de publication (ADR-0143).

Une lecture peut tromper de trois façons : montrer un contenu jamais publié, confondre « aucun snapshot actif » et
« entité absente », ou rendre vide un snapshot publié dont la projection métier manque. Une recherche peut en ajouter
deux : rester muette quand le terme cherché n'est écrit que dans un scénario de l'exigence, ou ne diffère de son texte
que par un accent ; et noyer l'exigence dont le titre porte le terme parmi celles qui le citent en passant.

### Critères de décision

1. Une réponse dit de quel snapshot elle vient et pourquoi elle est vide. Ce critère prime.
2. Un même snapshot donne le même résultat, dans le même ordre, sur les deux stores.
3. Une lecture ne change aucun état.
4. Un résultat de recherche s'explique par le seul texte de l'exigence et de ses scénarios, sans pondération.

### Alternatives

Les quatre premières et la dernière ont été étudiées à l'époque (ADR-0137) ; les autres, le 2026-12-25.

- **Lire le dernier snapshot construit** — expose des candidats non validés.
- **Réactiver un snapshot `RETIRED` pour le lire** — modifie l'état publié pour une lecture.
- **Rendre une page vide quand la projection manque** — masque une corruption.
- **Déduire les exigences affectées du texte, du titre ou de la clé** — inférence non déterministe, contraire à
  ADR-0189.
- **Recherche sémantique, classement pondéré, stemming ou fuzzy matching** — un score ne s'explique pas à celui qui le
  lit ; le classement pondéré est le rôle de NEXUS.
- **Garder l'ordre d'identité pour une recherche avec termes** — l'ordre d'un UUID ne dit rien au lecteur : la page
  tient à la pagination, pas à la question posée.
- **Chercher les scénarios par une lecture séparée** — l'appelant devrait savoir d'avance où le terme est écrit.
- **Index plein texte (FTS SQLite, Lucene)** — il couvrirait tous les snapshots, alors que seul le snapshot adressé est
  sélectif, et le total d'une page oblige de toute façon à évaluer chaque correspondance.

### Formes de lecture

Toute lecture offre la forme par projet. La forme par snapshot explicite existe quand l'historique a un sens :
recherche, trace, contexte d'un changement, spécification, analyses de qualité. L'absence de l'entité se lit dans le
résultat : `SnapshotItemResult.item` ou `ChangeContextResult.change` vide, page à `totalMatches = 0`.
`trace(requirement)` fait exception : il est vide aussi sans occurrence `CURRENT`. `TraceRequirementQueryService`
délègue à `TraceRequirementService` sans rien ajouter.

Une référence externe garde son état tel quel (`REFERENCE_UNVALIDATED`, `REFERENCE_UNRESOLVED`, `REFERENCE_RESOLVED`,
`REFERENCE_STALE`, `BROKEN_REFERENCE`), lu par `ExternalTraceabilityQueryService.inspect(...)`.

### Contexte d'un changement

Le résultat réunit, pour un seul snapshot, le changement, ses `AFFECTS` directs sortants, les exigences `CURRENT` qu'ils
résolvent, ses contraintes, décisions et tâches filtrées par `ChangeId`, un sous-graphe borné `BIDIRECTIONAL` et une vue
par référence externe. Un `AFFECTS` dont la cible ne se résout pas reste visible. Le filtre de relations de l'appelant
gouverne le sous-graphe, pas ces faits.

### Recherche d'exigences

`RequirementSearchQuery` normalise la requête et chaque champ de la même façon : `strip` Unicode, minuscules
`Locale.ROOT`, signes diacritiques repliés, découpage sur les blancs Unicode, termes vides ignorés. Le repli ne sert
qu'à comparer : le texte rendu garde ses accents. Une requête vide rend toutes les exigences `CURRENT` du snapshot, dans
l'ordre d'identité. La provenance est rendue mais n'est pas un texte de recherche.

Le rang dit où les termes sont écrits, pas combien de fois : tous dans le titre ou la clé ; tous dans le titre, la clé
ou l'énoncé ; les autres correspondances. Il n'est pas un score : deux exigences de même rang se suivent par identité. Un
scénario sans exigence n'entre dans aucun corpus.

SQLite évalue le prédicat par une fonction SQL qui appelle cette normalisation. Il filtre les lignes `CURRENT` du
snapshot : le coût est borné par leur nombre et celui de leurs scénarios. `RequirementSearchPage` et `SnapshotPage`
portent éléments, requête de page, `totalMatches` et `hasMore` ; le vocabulaire des transports suit ADR-0151.

### Changements archivés

Un snapshot publié porte aussi les changements que la source garde comme archivés. Une lecture qui énumère des
changements, des contraintes, des décisions, des tâches ou des critères les écarte par défaut ; la liste des changements
les rend sur demande, par le filtre `archived`. Le comportement est spécifié dans
`openspec/specs/historical-change-reading/spec.md`.

## Decision

**Statut : acceptée (2026-12-25).** Responsable : mainteneur du dépôt.

Une lecture métier ne voit que des snapshots publiés et nomme celui qu'elle lit : c'est la seule façon de donner un sens
à une réponse vide.

1. Par projet : le seul `ACTIVE`. Par snapshot : `ACTIVE` ou `RETIRED`, sans réactivation ; `BUILDING`, `VALIDATING`,
   `READY`, `FAILED` ou inconnu lèvent une `KnowledgeStoreException` qui nomme snapshot et état. Vaut aussi pour
   analyse et qualité.
2. Pas d'`ACTIVE` : `Optional.empty()`. Entité absente : résultat avec `KnowledgeSnapshotMetadata`.
3. Snapshot publié sans `SnapshotBusinessContent` : `KnowledgeStoreException`.
4. `BusinessContentQueryService` : spécification par `SpecificationId` ; listes filtrées, triées, paginées.
5. `TraceRequirementService` : racine `RequirementId` `CURRENT`, profondeur > 0 validée d'abord, traversée
   `BIDIRECTIONAL` bornée (ADR-0183), une `ExternalTraceabilityView` par lien externe.
6. `ChangeContextQueryService` : exigences affectées par les seuls `AFFECTS` directs sortants résolus en `CURRENT`, quel
   que soit le filtre ; liens bruts gardés ; nulle arête synthétique.
7. Une lecture ne résout aucune référence externe et ne modifie aucun lien.
8. `RequirementQueryService` : occurrences `CURRENT` ; corpus `key`, `title`, `statement`, et titre, action, résultat de
   ses scénarios du même snapshot ; casse et accents repliés ; tous les termes en sous-chaîne.
9. Page par `VersionedRequirementStore.pageCurrentRequirementVersions` (éléments et total d'un même état), selon
   `RequirementPageCriteria` et `RequirementPageOrder` ; ni `lower()` ni `LIKE` en SQLite.
10. `PageRequest` : `offset >= 0`, `1 <= limit <= PageRequest.MAX_LIMIT`, après tri.
11. Tri par identité (`UUID.compareTo`) ; avec des termes, d'abord par rang : tous dans titre ou clé ; tous dans titre,
    clé ou énoncé ; autres. Mémoire et SQLite concordent.

Périmètre : lectures de `morpheus-application` et stores. Hors périmètre : vues exposées (ADR-0123).

## Do's and Don'ts

### Do

- Vérifier l'état du snapshot dans toute nouvelle lecture.
- Distinguer dans le résultat « pas d'`ACTIVE` » et « entité absente ».
- Garder visible un `AFFECTS` dont la cible ne se résout pas.

### Don't

- Ne pas rendre une occurrence `PROPOSED` dans une lecture ou une recherche.
- Ne pas rendre un résultat vide quand la projection métier manque.
- Ne pas déduire une exigence affectée d'un texte, d'un titre ou d'une clé.
- Ne pas présenter un `Scenario` comme un critère d'acceptation (ADR-0081).
- Ne pas persister d'arête inverse pour une trace.
- Ne pas ajouter score numérique, pondération, stemming, fuzzy matching ni index dédié à la recherche, ni y inclure la
  provenance.

## Consequences

### Positive

- L'historique publié se lit sans toucher à l'activation.
- La recherche est explicable et reproductible, sans structure de persistance propre.
- Un terme écrit dans un scénario, ou saisi sans accent, retrouve son exigence ; celle qui le porte en titre vient en
  tête.

### Negative

- Chaque service répète la vérification d'état du snapshot.
- Le contexte d'un changement ne restitue pas ses deltas d'exigence, seulement les liens `AFFECTS` publiés.
- Pas de tolérance aux fautes de frappe, et le rang ne départage pas deux exigences de même emplacement.
- Une recherche avec termes évalue toutes les exigences `CURRENT` du snapshot et leurs scénarios avant de paginer.

### Risks

- Une lecture qui oublierait la vérification d'état exposerait un snapshot technique : seuls les tests de contrat de
  chaque service le voient.
- Une tâche dont le changement n'a aucun `AFFECTS` n'apparaît liée à aucune exigence ; ADR-0124 le signale.

### Réversibilité

Les lectures n'ont pas de stockage propre : changer la recherche ou l'ordre ne migre pas de donnée, mais modifie le
résultat et la pagination de toutes les surfaces publiques.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-architecture-tests`, sauf mention contraire :

- `TraceRequirementFinalValidationTest` : `ACTIVE` isolé, `RETIRED` lisible, snapshots techniques refusés, références
  externes, parité et réouverture.
- `BusinessContentQueryContractTest` et `BusinessContentQueryBackendParityTest` : historique, absence, ordre,
  pagination.
- `ChangeContextQueryContractTest` : un seul snapshot, `AFFECTS` directs, cible cassée conservée, filtre sans perte.
- `RequirementQueryContractTest` : aucune fuite `PROPOSED`, `RETIRED` ou `READY`, recherche en ET, bornes de page,
  parité.
- `SqliteQueryPlanGuardTest` (`morpheus-store-sqlite`) : plan de lecture des pages d'exigences.
- `PagedResponseVocabularyArchitectureTest` : vocabulaire de page des transports.
- Constructeurs de `PageRequest` et `RequirementSearchPage` : bornes et cohérence de `hasMore`.

### Manual Enforcement

- La revue vérifie la politique de snapshot de toute nouvelle lecture : aucune règle transverse ne le fait.

## References

- Changements OpenSpec : `2026-12-26-find-requirements-through-scenarios-and-without-accents`,
  `2026-12-26-order-requirement-search-results-by-relevance`.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M4](../../project/validation/VALIDATION_M4.md), [VALIDATION_M5](../../project/validation/VALIDATION_M5.md).
- Voir aussi : [analyse de changement](../../developer/CHANGE_ANALYSIS.md), `contracts/public-surfaces.tsv` (ligne
  `requirement.find`), [ADR-0123](ARCH-0123-vues-compactes-et-json-canonique.md) (vues),
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (qualité),
  [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (courant et proposé),
  [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) (contenu métier), [ADR-0142](DATA-0142-references-externes.md)
  (références externes), [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (snapshots),
  [ADR-0151](BE-0151-pagination-des-collections-et-journaux.md) (pagination),
  [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) (historique),
  [ADR-0183](ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) (traversée).
- Remplace : [ADR-0137](../../project/history/adr/ARCH-0137-lectures-et-recherche-sur-le-snapshot-publie.md) · Remplacé par : —
