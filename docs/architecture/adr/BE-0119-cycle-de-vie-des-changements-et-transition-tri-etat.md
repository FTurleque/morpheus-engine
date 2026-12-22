---
id: BE-0119
title: "Évaluer le cycle de vie d'un changement par une machine d'état canonique et une transition tri-état"
domain: backend
rules: false
---

# Évaluer le cycle de vie d'un changement par une machine d'état canonique et une transition tri-état

## Context

MORPHEUS représente la progression d'un changement, pas seulement son contenu. Un statut libre ou recopié d'un provider
ne dit ni si un changement est prêt, ni ce qui manque, ni pourquoi une transition est bloquée, et les providers
emploient des vocabulaires différents. MORPHEUS observe pourtant un workflow sans avoir le droit de le modifier : JARVIS
consomme ces faits, MORPHEUS n'orchestre pas à sa place.

Plusieurs faits nécessaires ne sont que partiellement observables dans un snapshot publié : ils valent `TRUE`, `FALSE`
ou `UNAVAILABLE`. Convertir `UNAVAILABLE` en `false` produirait un faux blocage ; déduire un état d'une tâche, d'un
chemin ou d'une archive inventerait un fait.

### Critères de décision

1. Aucun fait n'est inventé : ce qui manque reste visible comme tel. Ce critère prime.
2. L'état a le même sens pour tous les providers et tous les contrats publics.
3. Le modèle n'impose pas toutes les étapes et ne devient pas un gestionnaire de workflow.

### Alternatives

Étudiées à l'époque de la décision :

- **Statut libre fourni par le provider** — impossible à interpréter uniformément.
- **Trois états `OPEN / DONE / ARCHIVED`** — ne distinguent pas spécification, design, implémentation et vérification.
- **Workflow configurable sans état canonique** — trop complexe, difficile à consommer par des agents.

### États et raisons d'abandon

| État | Sens |
|---|---|
| `DRAFT` | intention incomplète ou en formulation |
| `PROPOSED` | proposition explicite, spécification détaillée éventuellement absente |
| `SPECIFIED` | exigences, contraintes et critères suffisants pour concevoir |
| `DESIGNED` | décisions de conception nécessaires traitées |
| `PLANNED` | travail assez découpé pour commencer |
| `IMPLEMENTING` | réalisation commencée selon une source explicite |
| `VERIFYING` | réalisation confrontée aux critères d'acceptation |
| `COMPLETED` | changement réalisé et vérifié selon les règles applicables |
| `ARCHIVED` | changement terminé conservé comme historique |
| `ABANDONED` | changement explicitement non poursuivi |

`ChangeLifecycle` porte un `ChangeId`, un état et une `ChangeAbandonmentReason` optionnelle : `REJECTED`, `OBSOLETE`,
`DUPLICATE`, `NOT_FEASIBLE`, `NO_LONGER_NEEDED`, `SUPERSEDED_BY_OTHER_CHANGE` ou `UNKNOWN`. Un changement abandonné peut
être relié à son remplaçant par `SUPERSEDES` (ADR-0118). `ChangeProposal` ne porte pas le cycle de vie.

### Préconditions des transitions

| Transition | Bloquée quand |
|---|---|
| `DRAFT → PROPOSED` | jamais |
| `PROPOSED → SPECIFIED` | exigences non identifiées, contraintes critiques inconnues ou critères d'acceptation non définis |
| `SPECIFIED → DESIGNED` | design requis et décisions de design indisponibles |
| `SPECIFIED → PLANNED` | design requis, ou plan absent |
| `DESIGNED → PLANNED` | plan absent |
| `PLANNED → IMPLEMENTING` | bloqueur connu |
| `IMPLEMENTING → VERIFYING` | jamais |
| `VERIFYING → COMPLETED` | critère d'acceptation bloquant en échec ou non vérifié |
| `COMPLETED → ARCHIVED` | jamais |

Les pas arrière canoniques sont `SPECIFIED → PROPOSED`, `DESIGNED → SPECIFIED`, `PLANNED → DESIGNED`,
`IMPLEMENTING → PLANNED`, `VERIFYING → IMPLEMENTING` et `COMPLETED → VERIFYING` : une révision, pas une erreur.

La décision se calcule sur la demande : cycle source, état cible, `ChangeLifecycleFacts`, `ChangeLifecyclePolicy` et
raison d'abandon (paquet `com.morpheus.domain.change.lifecycle`). Le refus de rouvrir `ARCHIVED` et celui d'un pas
arrière désactivé ont chacun leur `ChangeLifecycleBlocker`. L'évaluation tri-état rend un
`ChangeTransitionEvaluationState`.

### Dimensions voisines

L'état temporel relève d'ADR-0136, l'état technique du snapshot d'ADR-0143, la résolution d'ADR-0118, la vérification
d'ADR-0081. `COMPLETED` et `ARCHIVED` ne valent pas `CURRENT` : finir l'implémentation et promouvoir la baseline sont
deux événements (ADR-0176). La sémantique des contraintes bloquantes relève d'ADR-0082, les faits de complétude
d'ADR-0124.

### État d'orchestration

`ChangeOrchestrationStateService` (paquet `com.morpheus.application.orchestration`) agrège une vue depuis le seul
snapshot `ACTIVE` du projet, sans résolution live. Un artefact n'y est manquant que si son fait vaut `FALSE` ; un fait
`UNAVAILABLE` y figure comme indisponible. Ses transitions sont celles de l'évaluation tri-état, depuis l'état fourni
par l'appelant.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

Une machine d'état canonique décide, en lecture seule, et dit ce qu'elle ne sait pas.

1. **États** : `ChangeLifecycleState` :
   `DRAFT → PROPOSED → SPECIFIED → DESIGNED → PLANNED → IMPLEMENTING → VERIFYING → COMPLETED → ARCHIVED`, et
   `ABANDONED`, seul à porter une `ChangeAbandonmentReason`, obligatoire.
2. **Dimensions** : le cycle n'est ni `TemporalState`, ni état de snapshot, ni résolution, ni vérification ; aucune
   transition ne touche une projection temporelle, aucune tâche cochée n'avance le cycle.
3. **Machine** : `ChangeLifecycleTransitionRequest.decide()` rend une `ChangeLifecycleTransitionDecision` scellée,
   `Allowed` ou `Blocked` par des `ChangeLifecycleBlocker` nommés. Une précondition manquante bloque ;
   `SPECIFIED → PLANNED` exige un design non requis et un plan.
4. **Retours, abandon** : un pas arrière exige `allowBackwardTransitions`, `COMPLETED → VERIFYING` aussi
   `allowCompletedReopen` (défaut `ChangeLifecyclePolicy.forwardOnly()`). `DRAFT` à `VERIFYING` peuvent passer à
   `ABANDONED` ; seule réouverture `ABANDONED → PROPOSED`, jamais `ARCHIVED`. Le reste, état courant compris, est
   `INVALID_TRANSITION`.
5. **Provenance** : aucun état déduit d'un chemin, d'une archive, d'un horodatage ou d'une tâche, hors convention
   documentée du provider ; un mapping garde l'état source et est testé. `ChangeLifecycleObservation` : absent
   `UNAVAILABLE`, fourni `CALLER_SUPPLIED`.
6. **Tri-état** : `ChangeTransitionEvaluationService` rend `ALLOWED`, `BLOCKED`, `UNKNOWN` (fait `UNAVAILABLE` ou
   sémantique bloquante inconnue) ou `REQUIRES_INPUT` (entrée manquante), et, faits connus, délègue à `decide()`. Il ne
   persiste rien ; `ALLOWED` ne vaut pas mutation.
7. **Orchestration** : `ChangeOrchestrationState` est une lecture ; son constructeur refuse `persisted=true`.

Périmètre : domaine, application, surfaces publiques. Hors périmètre : écrire une transition (ADR-0187).

## Do's and Don'ts

### Do

- Faire passer toute décision de transition par `ChangeLifecycleTransitionRequest.decide()`.
- Nommer chaque blocage par un `ChangeLifecycleBlocker`.
- Rendre `UNKNOWN` dès qu'un fait requis ou la sémantique d'une contrainte est indisponible.
- Rendre `REQUIRES_INPUT` quand l'abandon demandé n'a pas de raison.
- Marquer la provenance de l'état observé.
- Ne déclarer manquant, dans l'état d'orchestration, qu'un artefact dont le fait vaut `FALSE`.

### Don't

- Ne pas exposer un statut provider brut comme état public.
- Ne pas modifier `TemporalState` lors d'une transition, ni assimiler `COMPLETED` ou `ARCHIVED` à `CURRENT`.
- Ne pas convertir `UNAVAILABLE` en `false`, ni `UNKNOWN` en `BLOCKED` ou en `ALLOWED`.
- Ne pas inventer une raison d'abandon, source ou cible.
- Ne pas tenir une mutation pour réussie sans confirmation de la source ou preuve adaptée.
- Ne pas muter le snapshot ni déclencher une résolution live en construisant l'état d'orchestration.

## Consequences

### Positive

- Tous les providers et contrats publics partagent une sémantique de statut stable, et chaque blocage s'explique.
- JARVIS consomme des faits et des transitions sans couplage au workflow d'un provider.

### Negative

- Il y a plus d'états à comprendre, et des politiques à fournir pour les étapes facultatives et les retours arrière.
- Tant qu'aucun état n'est fourni, l'évaluation ne peut conclure qu'à `UNKNOWN`.

### Risks

- Un modèle trop bureaucratique : le design reste facultatif et les retours arrière sont réglés par politique.
- Un mapping provider imparfait : il garde l'état source et sa résolution.

### Réversibilité

Les valeurs d'état et de résultat sont publiées par les surfaces et lues par JARVIS : en changer le sens rompt un
contrat. Les politiques, elles, se règlent sans migration.

## Compliance and Enforcement

### Automated Enforcement

- `ChangeLifecycleTest` et `ChangeLifecycleTransitionRequestTest` (`morpheus-domain`) : dix états, raison d'abandon,
  préconditions, retours arrière, réouvertures, aucune promotion temporelle.
- `LifecycleTransitionDecisionInTheDomainArchitectureTest` (`morpheus-architecture-tests`) : seul le domaine construit
  une décision de transition.
- `JarvisOrchestrationContractTest` et `ChangeLifecycleQualityContractTest` (`morpheus-architecture-tests`) : état
  jamais inféré, contrainte inconnue jamais convertie, `REQUIRES_INPUT` sans raison, faits identiques sur les deux
  stores.
- `MorpheusJarvisOrchestrationApiContractTest` (`morpheus-api`) : contrat HTTP de l'état d'orchestration.
- Constructeurs compacts de `ChangeLifecycle`, `ChangeLifecycleObservation` et `ChangeOrchestrationState`.

### Manual Enforcement

- La revue vérifie qu'aucun provider n'expose son statut brut et que l'évaluation ne persiste rien.

## References

- Changement OpenSpec : [decide-constraint-blocking-in-the-domain](../../../openspec/changes/archive/2026-10-29-decide-constraint-blocking-in-the-domain),
  spécification [change-orchestration-state](../../../openspec/specs/change-orchestration-state/spec.md).
- Vues arc42 : [section 6, évaluation et mutation lifecycle](../arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M0](../../project/validation/VALIDATION_M0.md),
  [VALIDATION_M3](../../project/validation/VALIDATION_M3.md), [VALIDATION_M14](../../project/validation/VALIDATION_M14.md) ;
  [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md),
  [ADR-0082](DATA-0082-explicit-constraint-semantics-and-blocking-policy.md),
  [ADR-0118](ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md),
  [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md),
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md),
  [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md), [ADR-0142](DATA-0142-references-externes.md),
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md), ADR-0176, ADR-0180, ADR-0187.
- Remplace : [ADR-0013](../../project/history/adr/0013-change-lifecycle-state-machine.md),
  [ADR-0032](../../project/history/adr/0032-explicit-change-lifecycle-state-machine.md),
  [ADR-0078](../../project/history/adr/0078-explicit-lifecycle-and-tristate-transition-evaluation.md) · Remplacé par : —
