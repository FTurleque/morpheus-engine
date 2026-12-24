# Décisions sur une valeur du domaine (`domain-value-decisions`)

Spec de référence : [`openspec/specs/domain-value-decisions/spec.md`](../../../openspec/specs/domain-value-decisions/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Deux décisions qui ne portent que sur une valeur du domaine sont écrites sur son type, dans `morpheus-domain`, et aucune
classe de l'application ne les refait : la transition d'un cycle de vie de changement, et l'état de résolution d'une
référence externe. La troisième décision de ce genre, le blocage d'une contrainte, a sa propre page :
[`constraint-blocking-decision.md`](constraint-blocking-decision.md).

- **Acteurs** : service applicatif qui demande une transition (`ChangeLifecycleQualityService`,
  `ChangeTransitionEvaluationService`) ; service qui résout une référence externe
  (`ExternalReferenceResolutionService`) ; relecteur d'un diff.
- **Inclus** : `ChangeLifecycleTransitionRequest.decide()`, la famille scellée `ChangeLifecycleTransitionDecision`,
  `ExternalReference` (`resolvedAs`, `withoutResolver`, `notFound`), les règles ArchUnit qui interdisent à
  l'application de les refaire.
- **Exclus** : le contenu des faits et de la politique d'une transition (voir la machine d'états du cycle de vie, ADR
  `BE-0119`) ; les résolveurs eux-mêmes (ports d'intégration).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The domain model SHALL decide a lifecycle transition | le domaine décide, résultat dans une famille fermée (autorisée vers un cycle de vie cible, ou bloquée par des bloqueurs nommés) ; l'application l'obtient, ne la reformule pas | `[EXIGENCE]` |
| R2 | The domain model SHALL move the resolution state of an external reference | introuvable : `STALE` si la référence a déjà été résolue, sinon `UNRESOLVED`, avec la raison correspondante, choisis par le domaine | `[EXIGENCE]` |

## Comportement détaillé

### La décision de transition (R1)

`[EXISTANT VÉRIFIÉ]` `ChangeLifecycleTransitionRequest.decide()` (module domaine) rend un
`ChangeLifecycleTransitionDecision`, interface **scellée** qui ne permet que `Allowed(lifecycle)` et `Blocked(blockers)`.
`Allowed` ne porte aucun bloqueur ; `Blocked` en exige au moins un.
`ChangeLifecycleTransitionDecision.blockedByAConstraint(Optional<decision>)` assemble le cas d'une contrainte
bloquante : les bloqueurs de la décision de cycle de vie, s'il y en a une, puis `BLOCKING_CONSTRAINT` **une seule fois**.
`awaitsAnAbandonmentReason()` est vrai quand `ABANDONMENT_REASON_REQUIRED` est présent. L'application appelle
`decide()` depuis `ChangeLifecycleQualityService` et la fabrique `blockedByAConstraint` depuis
`ChangeTransitionEvaluationService` ; elle ne construit jamais `Allowed` ni `Blocked`.

### L'état de résolution d'une référence externe (R2)

`[EXISTANT VÉRIFIÉ]` `ExternalReference` offre trois mouvements : `resolvedAs(cible, instant)` (état `RESOLVED`),
`withoutResolver(instant)` (état `UNRESOLVED`, raison `NO_RESOLVER`, même après une résolution passée) et
`notFound(raisonNonRésolue, raisonPérimée, instant)`. Ce dernier calcule `hasBeenResolved()` (résolue ou périmée
maintenant, ou résolue une fois dans l'historique) et choisit l'état et la raison. `ExternalReferenceResolutionService`
(application) ne fait que passer au domaine, selon le statut du résolveur, le couple de raisons possibles. Une
référence périmée dont la cible reste introuvable reste `STALE`. Le lien de traçabilité enregistre une référence
périmée comme partiellement résolue, jamais comme heuristique (`ExternalReferenceResolutionState.traceabilityResolution`).

`[EXISTANT VÉRIFIÉ]` `withoutResolver` n'est pas dans le texte de R2 (qui parle d'un résolveur qui ne trouve pas la
cible) : c'est un comportement vérifié, signalé comme tel, pas une exigence.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Classes | classDiagram (UML) | Quels types portent la décision de transition ? | Domaine | R1 | [ci-dessous](#quels-types-portent-la-décision-de-transition-) |
| États | stateDiagram-v2 (UML) | Comment une référence externe change-t-elle d'état ? | Domaine | R2 | [ci-dessous](#comment-une-référence-externe-change-t-elle-détat-) |
| Composants | flowchart (composants, adaptation UML) | Quels services demandent une décision au domaine ? | Requêtes et analyse, Domaine, Intégrations MINOS et NEXUS | R1, R2 | [ci-dessous](#quels-services-demandent-une-décision-au-domaine-) |
| Séquence | sequenceDiagram (UML) | Qui choisit l'état d'une référence dont la cible n'est pas trouvée ? | Requêtes et analyse, Domaine | R2 | [ci-dessous](#qui-choisit-létat-dune-référence-dont-la-cible-nest-pas-trouvée-) |

Non applicables : activité (l'ordre des règles de cycle de vie est dans la section « La décision de transition ») ; persistance (la
résolution observée n'est pas enregistrée) ; paquets (la frontière application vers domaine est dans les composants) ; cas
d'utilisation, déploiement et contexte (aucun acteur ni système externe propre à la règle).

### Quels types portent la décision de transition ?

Type : classDiagram (UML).
Existant vérifié (domaine). Il répond à R1.

```mermaid
classDiagram
    class ChangeLifecycleTransitionRequest {
        +decide() ChangeLifecycleTransitionDecision
    }
    class ChangeLifecycleTransitionDecision {
        <<sealed interface>>
        +allowed() boolean
        +blockers() List
        +target() Optional
        +blockedByAConstraint(Optional) Blocked
    }
    class Allowed {
        +lifecycle ChangeLifecycle
    }
    class Blocked {
        +blockers List
    }
    ChangeLifecycleTransitionRequest ..> ChangeLifecycleTransitionDecision : décide
    ChangeLifecycleTransitionDecision <|-- Allowed
    ChangeLifecycleTransitionDecision <|-- Blocked
```

### Comment une référence externe change-t-elle d'état ?

Type : stateDiagram-v2 (UML).
Existant vérifié (`ExternalReference`). Il répond à R2 ; la transition `withoutResolver` figure parce qu'elle est
vérifiée, pas parce que R2 la demande.

```mermaid
stateDiagram-v2
    [*] --> UNVALIDATED : créée, jamais tentée
    UNVALIDATED --> RESOLVED : resolvedAs
    UNVALIDATED --> UNRESOLVED : notFound ou withoutResolver
    UNRESOLVED --> RESOLVED : resolvedAs
    UNRESOLVED --> UNRESOLVED : notFound (jamais résolue) ou withoutResolver
    UNRESOLVED --> STALE : notFound (résolue une fois dans l'historique)
    RESOLVED --> RESOLVED : resolvedAs
    RESOLVED --> STALE : notFound, raison périmée
    STALE --> STALE : notFound
    STALE --> RESOLVED : resolvedAs
    RESOLVED --> UNRESOLVED : withoutResolver, NO_RESOLVER
    STALE --> UNRESOLVED : withoutResolver, NO_RESOLVER
```

### Quels services demandent une décision au domaine ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph app["application"]
        quality["ChangeLifecycleQualityService"]
        transition["ChangeTransitionEvaluationService"]
        live["LiveExternalReferenceResolutionService"]
        resolution["ExternalReferenceResolutionService"]
        port{{"port ExternalReferenceResolver"}}
    end
    subgraph dom["Domaine"]
        request["ChangeLifecycleTransitionRequest<br/>decide()"]
        decision["ChangeLifecycleTransitionDecision<br/>blockedByAConstraint()"]
        reference["ExternalReference<br/>resolvedAs, withoutResolver, notFound"]
    end
    minos["Intégration MINOS<br/>MinosMcpExternalReferenceResolver"]
    quality --> request
    transition --> quality
    transition --> decision
    request --> decision
    live --> resolution
    resolution --> reference
    resolution --> port
    minos -->|"implémente"| port
```

Chaque flèche de l'application vers le domaine demande une décision ; aucune ne lit une constante de
`ChangeLifecycleBlocker` ni n'appelle `ExternalReference.transition`. Le résolveur externe rend un statut, jamais un état
de référence.

### Qui choisit l'état d'une référence dont la cible n'est pas trouvée ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R2.

```mermaid
sequenceDiagram
    participant L as LiveExternalReferenceResolutionService
    participant S as ExternalReferenceResolutionService
    participant R as ExternalReferenceResolver (port)
    participant E as ExternalReference (domaine)
    L->>S: resolve(référence enregistrée)
    alt aucun résolveur pour le système visé
        S->>E: withoutResolver(instant)
        E-->>S: UNRESOLVED, NO_RESOLVER
    else résolveur présent
        S->>R: resolve(cible)
        R-->>S: statut
        alt FOUND
            S->>E: resolvedAs(cible résolue, instant)
            E-->>S: RESOLVED
        else cible non trouvée
            S->>E: notFound(raison non résolue, raison périmée, instant)
            E-->>S: STALE si elle a été résolue une fois, sinon UNRESOLVED
        end
    end
    S-->>L: référence observée
```

Le service traduit le statut du résolveur en deux raisons possibles et laisse la référence choisir. « Non trouvée »
regroupe `NOT_FOUND`, `UNAVAILABLE`, `AMBIGUOUS`, `REVISION_MISMATCH` et `UNSUPPORTED`. L'observation est rendue à
l'appelant sans réécrire l'instantané publié.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Étendue de l'interdit.** La règle d'architecture interdit un **constructeur** de
  `ChangeLifecycleTransitionDecision` hors du domaine ; elle n'interdit pas la fabrique statique
  `blockedByAConstraint`, que l'application appelle (`ChangeTransitionEvaluationService`). La spec dit « a class outside
  the domain builds a transition decision » : lue strictement, cet appel construit une décision. Le résultat reste
  assemblé par le domaine. `[QUESTION]` Le scénario vise-t-il aussi les fabriques ?
- `[EXISTANT VÉRIFIÉ]` `ExternalReference.transition` reste `public` ; seul l'appel depuis l'extérieur du domaine est
  refusé (règle de bytecode). Aucun écart avec R2.
- `[EXISTANT VÉRIFIÉ]` Aucune exception dans les deux règles, comme l'annonce `.claude/rules/architecture-application.md`.
- `[EXISTANT VÉRIFIÉ]` Aucun changement archivé n'est dédié à cette capacité dans `openspec/changes/archive/` ; la
  décision est consignée par l'ADR `ARCH-0162` (et, pour la contrainte, `DATA-0082`).
- Le scénario « A target found once and lost » dit qu'un lien de traçabilité enregistre la référence comme
  « partially resolved » : cela est prouvé dans le domaine
  (`ExternalReferenceResolutionTest#aTraceabilityLinkRecordsAStaleReferenceAsPartiallyResolvedAndNeverAsHeuristic`), pas
  par un test qui passe par le service de résolution jusqu'à un lien persisté.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A transition blocked by a violated constraint | diagramme de classes | ADR `ARCH-0162` (pas de changement archivé dédié) | [`ChangeLifecycleTransitionDecisionTest`](../../../morpheus-domain/src/test/java/com/morpheus/domain/change/lifecycle/ChangeLifecycleTransitionDecisionTest.java)`#aBlockingConstraintAddsItsBlockerOnceAfterTheLifecycleBlockers` |
| R1 | An application service restates the decision | idem | idem | [`LifecycleTransitionDecisionInTheDomainArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LifecycleTransitionDecisionInTheDomainArchitectureTest.java)`#noApplicationClassReadsAConstantOfALifecycleBlocker` et `#onlyTheDomainBuildsALifecycleTransitionDecision` ; famille fermée : `#aLifecycleTransitionDecisionIsAllowedOrBlockedAndNothingElse` |
| R2 | A target found once and lost | diagramme d'états | idem | [`ExternalReferenceResolutionTest`](../../../morpheus-domain/src/test/java/com/morpheus/domain/reference/ExternalReferenceResolutionTest.java)`#aTargetFoundOnceAndLostIsStaleWithTheStaleReason` et `#aTraceabilityLinkRecordsAStaleReferenceAsPartiallyResolvedAndNeverAsHeuristic` ; côté service : [`ExternalReferenceResolutionServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/reference/ExternalReferenceResolutionServiceTest.java)`#previouslyResolvedTargetBecomesStaleWhenRemoved` |
| R2 | A class outside the domain chooses the next state | idem | idem | `LifecycleTransitionDecisionInTheDomainArchitectureTest#onlyTheDomainMovesTheResolutionStateOfAnExternalReference` |

## Sources

- ADR : `ARCH-0162` (décisions dans le domaine, [registre](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md)), `BE-0119` (cycle de vie et tri-état, [ADR](../../architecture/adr/BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md)).
- Règle du dépôt : [`.claude/rules/architecture-application.md`](../../../.claude/rules/architecture-application.md), section « Une décision sur une seule valeur du domaine est écrite sur son type ».
- Page voisine : [`constraint-blocking-decision.md`](constraint-blocking-decision.md).
