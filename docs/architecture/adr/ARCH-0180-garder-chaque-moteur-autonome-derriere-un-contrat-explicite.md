---
id: ARCH-0180
title: "Garder MORPHEUS, MINOS, NEXUS et JARVIS autonomes derrière des contrats explicites"
domain: architecture
rules: true
files: ["**/pom.xml"]
---

# Garder MORPHEUS, MINOS, NEXUS et JARVIS autonomes derrière des contrats explicites

## Context

Quatre moteurs se complètent. MORPHEUS porte l'intention : exigences, changements, contraintes, décisions, tâches et
règles du cycle de vie. MINOS indexe le code. NEXUS choisit, classe, fusionne et compresse le contexte technique. JARVIS
orchestre le travail.

Leurs échanges sont riches : relier une exigence à un symbole, un critère à un test, donner à NEXUS l'intention d'une
tâche, laisser JARVIS lire un état avant d'agir. Partager des classes lierait dépôts, versions et livraisons.
Recopier une règle d'un moteur dans un autre créerait deux sources de vérité.

### Critères de décision

1. Chaque moteur démarre et sert ses propres faits sans les autres. Ce critère prime.
2. Une règle, un classement ou une décision a un seul propriétaire, à qui on peut l'attribuer.
3. Un contrat entre moteurs évolue explicitement, avec sa version.

### Alternatives

- **Monorepo et modèles partagés** — fusionne les domaines ; un partage ponctuel de DTO reste possible. Étudiée à
  l'époque (ADR-0007).
- **MORPHEUS dépend directement de MINOS** — une spécification existe indépendamment du code et de son indexation.
  Étudiée à l'époque (ADR-0007).
- **Tout échange passe par JARVIS** — les moteurs doivent rester appelables directement. Étudiée à l'époque (ADR-0007).
- **Copier le classement de NEXUS dans MORPHEUS, ou la machine d'état de MORPHEUS dans JARVIS** — deux sources de
  vérité, et des résultats impossibles à attribuer. Étudiées à l'époque (ADR-0075, ADR-0139).
- **MORPHEUS appelle JARVIS** — inverse les responsabilités. Étudiée à l'époque (ADR-0139).

### Référence externe

`ExternalReferenceTarget` porte `system`, `resourceType` et `externalId`, plus `project` et `revision` facultatifs. Un
lien de traçabilité peut avoir une cible externe. Les états de résolution (`ExternalReferenceResolutionState`) relèvent
d'ADR-0142.

### Contexte augmenté

`AugmentedContextService` compose la demande depuis le snapshot ACTIVE :

| Objet | Intention transmise |
|---|---|
| Exigence | `key`, `title`, `statement` |
| Changement | `key`, `title`, `intent`, `scope`, exigences touchées, contraintes, décisions de conception, tâches |

MORPHEUS y joint le projet, le budget, les sources, les contraintes et `explain`. NEXUS rend un `ContextBundle` déjà
sélectionné, dont scores, raisons et exclusions sont projetés tels quels.

### Client JARVIS

Il vit hors de ce dépôt. Il ne connaît que l'URL de MORPHEUS et un `projectId` configurable, consomme le JSON de l'API
HTTP locale avec ses propres DTO, sans type `com.morpheus.*`, et échoue ouvert quand MORPHEUS est désactivé ou
indisponible.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Les moteurs restent autonomes et n'échangent que par des contrats explicites : partager des types ou des règles ferait
de l'un une condition de fonctionnement de l'autre.

1. **Autonomie** : MORPHEUS démarre et fonctionne seul. Sans MINOS, NEXUS ou JARVIS, spécifications, requêtes, CLI, MCP
   et API restent servies.
2. **Dépendances** : aucun type interne, artefact Maven ou runtime d'un autre moteur dans MORPHEUS, ni de MORPHEUS chez
   JARVIS. Un contrat externe change de version explicitement.
3. **Lien externe** : `com.morpheus.domain.reference.ExternalReference`, à coordonnées neutres
   (`ExternalReferenceTarget`). Il existe sans résolution live et survit, historique compris, à la disparition de sa
   cible (ADR-0142).
4. **NEXUS** : MORPHEUS compose de façon déterministe une demande d'intention depuis le snapshot ACTIVE. Le
   `ContextBundle` rendu n'est ni reclassé, ni fusionné, ni rebudgété, ni persisté : `persisted=false`, toute autre
   valeur refusée par `AugmentedContextResult`. NEXUS absent : la réponse le dit et garde l'intention.
5. **JARVIS** : MORPHEUS porte faits, règles du cycle de vie et décisions de transition ; JARVIS séquence, orchestre et
   choisit l'action. MORPHEUS ne choisit pas l'action, ne déclenche pas JARVIS et n'écrit pas le cycle de vie d'un
   provider ; JARVIS ne recode pas la machine d'état.
6. **Contrat pour JARVIS** : `orchestration.state` et `orchestration.transition` de `contracts/public-surfaces.tsv`,
   `READ`, par le même use case sur CLI, MCP et HTTP. `transition-check` calcule sans muter ; `ALLOWED` n'est pas
   appliqué. Les raisons d'abandon (observation, source, cible) sont transmises à part.

Périmètre : frontières entre moteurs. Hors périmètre : lancement des pairs (ADR-0181), écritures (ADR-0187).

## Do's and Don'ts

### Do

- Relier une ressource d'un autre moteur par une `ExternalReference` possédée par MORPHEUS.
- Garder une référence et son historique quand sa cible est indisponible ou disparaît.
- Transmettre à NEXUS le projet, le budget, les sources, les contraintes et `explain` demandés.
- Conserver scores, raisons et exclusions du bundle tels que NEXUS les rend.
- Garder le client JARVIS optionnel, et les moteurs appelables sans lui.

### Don't

- Ne pas dépendre d'un package `com.minos..`, `com.nexus..` ou `com.jarvis..`, ni nommer JARVIS dans un POM.
- Ne pas embarquer le runtime d'un moteur dans un autre.
- Ne pas placer dans MORPHEUS de workflow JARVIS, ni de budget de tokens, de classement, de profil d'agent ou de
  compression NEXUS.
- Ne pas inventer de contexte technique quand NEXUS ne répond pas, ni muter le snapshot avec le sien.
- Ne pas muter un état depuis une surface d'orchestration.

## Consequences

### Positive

- Chaque moteur se livre, se teste et se remplace séparément.
- Chaque résultat s'attribue à un moteur : l'intention à MORPHEUS, le classement à NEXUS, l'action à JARVIS.

### Negative

- Chaque échange coûte un contrat, une sérialisation et une gestion de versions.
- JARVIS aligne à la main ses DTO sur le contrat HTTP de MORPHEUS.
- MORPHEUS ne corrige pas un contexte technique médiocre rendu par NEXUS.

### Risks

- Une référence externe devient obsolète quand sa cible change ; ADR-0142 en fait un état visible.
- Une évolution du `ContextBundle` change ce que MORPHEUS projette sans qu'il en décide.
- L'absence de dépendance de JARVIS vers MORPHEUS, et le caractère optionnel de son client, ne se vérifient que dans le
  dépôt JARVIS.

### Réversibilité

Rapprocher deux moteurs resterait possible contrat par contrat. Le retour serait coûteux : des dépendances croisées
lieraient leurs versions, et les références persistées devraient changer de forme.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0180-garder-chaque-moteur-autonome-derriere-un-contrat-explicite.rules.ts` :
  `no-jarvis-dependency`, aucun `pom.xml` ne nomme JARVIS.
- `LayerDependencyTest` (`morpheus-architecture-tests`) : `domainMustNotDependOnAdapters`,
  `applicationMustNotDependOnAdapters`, `httpApiMustRemainSiblingOfCliAndMcp`,
  `minosIntegrationMustNotDependOnOuterMorpheusAdaptersOrMinosImplementation`,
  `nexusIntegrationMustNotDependOnOuterMorpheusAdaptersOrNexusImplementation`,
  `morpheusMustNotDependOnJarvisImplementation`.
- `ExternalReferenceResolutionServiceTest` (`morpheus-application`) et `LiveExternalReferenceResolutionContractTest`
  (`morpheus-architecture-tests`) : référence conservée sans système cible, état explicite, cible supprimée `STALE`.
- `MorpheusAugmentedContextApiContractTest` (`morpheus-api`) :
  `disabledNexusStillReturnsDeterministicRequirementAndChangeIntentWithoutMutatingActiveSnapshot`,
  `availableProviderReceivesBudgetSourcesConstraintsAndExplainWithoutMorpheusReranking`.
- `MorpheusM13McpStdioIntegrationTest` (`morpheus-cli`) : contexte augmenté servi par STDIO sans NEXUS installé.
- `JarvisOrchestrationContractTest` (`morpheus-architecture-tests`) : aucun cycle de vie inféré, `UNKNOWN` distinct de
  `BLOCKED`, abandon sans raison qui demande une entrée.
- `MorpheusJarvisOrchestrationApiContractTest` (`morpheus-api`,
  `transitionCheckKeepsUnknownDistinctFromBlockedAndRequiresInputWithoutMutation`) et
  `MorpheusJarvisOrchestrationCliTest` (`morpheus-cli`) : surfaces HTTP et CLI.
- `PublicHttpRouteConvergenceTest`, `PublicSurfaceManifestCoversEveryServedToolTest` et
  `PublicSurfaceManifestCoversEveryServedCliCommandTest` (`morpheus-architecture-tests`) : surfaces et manifeste.

### Manual Enforcement

- La revue vérifie l'absence de reclassement, de fusion et de second budget dans tout code qui touche au bundle.
- La revue vérifie l'absence de workflow JARVIS dans le cœur et de runtime JARVIS embarqué.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 3, contexte](../arc42/03-contexte-perimetre.md),
  [section 4, stratégie](../arc42/04-strategie-solution.md), [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [intégrations](../../developer/INTEGRATIONS.md),
  [VALIDATION_M0](../../project/validation/VALIDATION_M0.md), [VALIDATION_M13](../../project/validation/VALIDATION_M13.md),
  [VALIDATION_M14](../../project/validation/VALIDATION_M14.md).
- Remplace : [ADR-0007](../../project/history/adr/ARCH-0007-cross-engine-integration.md),
  [ADR-0075](../../project/history/adr/ARCH-0075-morpheus-intent-vs-nexus-technical-context.md),
  [ADR-0139](../../project/history/adr/ARCH-0139-frontiere-morpheus-jarvis-en-lecture-seule.md) · Remplacé par : —
- [ADR-0066](ARCH-0066-versioned-http-api-contract.md) (contrat HTTP),
  [ADR-0094](SEC-0094-optional-team-remote-server-mode.md) (statut d'intégration à distance),
  [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) (transition tri-état),
  [ADR-0142](DATA-0142-references-externes.md) (références externes),
  [ADR-0181](ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) (lancement de MINOS et NEXUS).
