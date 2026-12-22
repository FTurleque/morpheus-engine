---
id: ARCH-0095
title: "Raisonner avec assistance sans jamais confondre un fait et une inférence"
domain: architecture
rules: false
---

# Raisonner avec assistance sans jamais confondre un fait et une inférence

## Context

MORPHEUS publie des faits de spécification, des observations de providers, des résultats de politiques et du contexte
externe. Une analyse assistée peut enrichir une réponse, mais sa sortie est heuristique ou probabiliste. La difficulté
n'est pas de produire du texte : c'est de garder vérifiable la frontière entre ce que MORPHEUS sait, ce qu'un
adaptateur déduit et ce qu'il suggère, sans rendre un LLM obligatoire ni muter le cycle de vie.

### Critères de décision

1. Une machine distingue un fait publié d'une déduction. Ce critère prime.
2. MORPHEUS rend ses faits sans adaptateur, et malgré l'échec d'un adaptateur.
3. Analyser ne change aucun état.

### Alternatives

- **Une réponse en texte libre qui mêle faits et déductions** — aucun contrôle ne pourrait les séparer. Analyse du
  2026-12-22.
- **Un LLM intégré au cœur** — il deviendrait une condition de fonctionnement, contre ADR-0189. Analyse du 2026-12-22.
- **Promouvoir une claim au-delà d'un score** — la confiance n'est pas une probabilité de vérité publiée. Analyse du
  2026-12-22.

### Forme des données

Le score de confiance tombe dans l'une des cinq bandes ci-dessous.

```text
Evidence : id, kind, subject, statement, provenance
Claim    : id, kind, statement, confidence, evidenceIds, adapterId, provenance

[0.00, 0.20) VERY_LOW   [0.20, 0.40) LOW   [0.40, 0.65) MEDIUM   [0.65, 0.85) HIGH   [0.85, 1.00] VERY_HIGH
```

### Budgets et surfaces

Les constantes de `ReasoningContracts`, à lire dans la classe, bornent les évidences (`MAX_EVIDENCE`), les adaptateurs
sélectionnés (`MAX_ADAPTERS`), les claims acceptées (`MAX_CLAIMS`), les références par claim
(`MAX_EVIDENCE_REFERENCES`), les entrées de provenance (`MAX_PROVENANCE_ENTRIES`) et de paramètres
(`MAX_PARAMETER_ENTRIES`), la question (`MAX_QUESTION_CHARS`) et un énoncé (`MAX_STATEMENT_CHARS`).

En mode distant, une route absente de la politique est refusée (`404 NOT_FOUND`), de même qu'une méthode non déclarée
(`405 METHOD_NOT_ALLOWED`).

## Decision

**Statut : acceptée (2026-07-30).** Responsable : mainteneur du dépôt.

Le raisonnement rend à part les faits et des claims citant leurs preuves : les types rendent la frontière vérifiable.

1. Noyau neutre dans `com.morpheus.application.reasoning` : `Evidence` et `Claim`, de kind `INFERENCE` |
   `HEURISTIC` | `SUGGESTION`. `PUBLISHED_FACT` est une catégorie d'`Evidence`, jamais de `Claim`.
2. Évidence : catégories fermées `PUBLISHED_FACT`, `SOURCE_EXCERPT`, `POLICY_RESULT`, `EXTERNAL_CONTEXT`,
   `OBSERVATION` ; identité stable, provenance explicite. Une claim acceptée cite au moins une évidence
   de la même enveloppe. `facts` égale, dans l'ordre, les `PUBLISHED_FACT` de l'enveloppe.
3. Confiance : score fini dans `[0.0, 1.0]` et bande concordante (`VERY_LOW` à `VERY_HIGH`), sinon rejet ; elle
   n'autorise aucune promotion.
4. Adaptateurs : `ReasoningAdapter`, SPI en lecture seule ; découverte libre, exécution du seul identifiant
   sélectionné, sinon faits seuls. `builtin-evidence-synthesis-v1` (`EvidenceSynthesisReasoningAdapter`) est
   local, sans réseau ni LLM ; provider `ServiceLoader` invalide, indisponible ou dupliqué : isolé.
5. Isolation : exception, budget dépassé, claim dupliquée, `adapterId` mensonger ou citation inconnue :
   exécution `FAILED`, aucune de ses claims acceptée, faits intacts.
6. Mutation : `mutated = false`, `true` rejeté au constructeur ; aucune commande ni route `apply`, `promote`,
   `activate`, `override` ou de cycle de vie.
7. Budgets : constantes `MAX_*` de `ReasoningContracts` et `MorpheusHttpServer.MAX_REQUEST_BODY_BYTES` ;
   dépassement : échec, sans troncature.
8. Surfaces : `reasoning.adapters` et `reasoning.analyze` de `contracts/public-surfaces.tsv`, `READ` partout ;
   `POST /api/v1/reasoning/analyze` en rôle `READ` dans `MorpheusRemoteRoutePolicy`.
9. Ni store, ni table, ni migration : tout est éphémère.

Périmètre : raisonnement assisté. Hors périmètre : promouvoir une claim, qui exige un ADR distinct.

## Do's and Don'ts

### Do

- Ranger un fait publié dans l'enveloppe comme `Evidence` `PUBLISHED_FACT`, à l'identité stable dans la requête.
- Faire citer à chaque claim au moins une évidence de la même enveloppe.
- Exiger un `adapterId` explicitement sélectionné pour exécuter un adaptateur.
- Exécuter chaque adaptateur séparément et rendre les faits même quand il échoue.
- Donner à une future promotion capability d'écriture, confirmation, CAS, acteur, raison et audit.

### Don't

- Ne pas reconstruire la liste `facts` à partir d'une claim, ni écraser un fait par une inférence.
- Ne pas accepter une partie des claims d'un adaptateur défaillant.
- Ne pas exposer de route ou de commande `apply`, `promote`, `activate` ou `override` sur le raisonnement.
- Ne pas présenter une analyse tronquée comme complète.
- Ne pas persister une demande ou un résultat de raisonnement.
- Ne pas importer de transport, de persistance ni d'exécution de processus dans `application.reasoning..`.

## Consequences

### Positive

- Une machine sépare faits et inférences, et remonte de chaque claim à ses preuves.
- MORPHEUS raisonne en local sans LLM (ADR-0189), et un adaptateur s'ajoute sans fragiliser les faits.

### Negative

- L'appelant doit fournir des preuves identifiées, dans un format strict.
- Il n'y a ni mémoire conversationnelle, ni promotion automatique.

### Risks

- Un adaptateur découvert par `ServiceLoader` s'exécute dans le processus MORPHEUS : il est isolé dans ses échecs, pas
  dans ses effets.

### Réversibilité

Rien n'est persisté : un retrait supprime le paquet, ses deux capacités publiques et leur contrat OpenAPI, sans donnée à
migrer.

## Compliance and Enforcement

### Automated Enforcement

- `ReasoningPlatformArchitectureTest` (`morpheus-architecture-tests`, paquet `m27`) : noyau sans dépendance à un
  adaptateur, à un store concret ni au paquet de mutation ; aucune occurrence de `java.net.http`, `tools.jackson`,
  `java.sql`, `ProcessBuilder`, `Runtime.getRuntime` ; manifeste et OpenAPI `READ`, bornés, `const: false` ; analyse
  classée `READ` par la façade distante.
- `ReasoningServiceTest` (`morpheus-application`) : faits seuls sans adaptateur, claims séparées et citées, faits
  conservés après un échec, citation inconnue rejetée.
- `ReasoningAdapterRegistryTest` (`morpheus-application`) : adaptateur intégré toujours présent, provider défaillant
  écarté, identité dupliquée refusée.
- `PublicHttpRouteConvergenceTest` et `PublicSurfaceManifestCoversEveryServedToolTest` (`morpheus-architecture-tests`) :
  convergence des surfaces.

### Manual Enforcement

- La revue vérifie l'absence de store, de table et de migration propres au raisonnement.

## References

- Changement OpenSpec : `openspec/changes/archive/2026-10-29-name-every-use-of-reflection/` (chargement de services).
- Vues arc42 : [section 2, contraintes](../arc42/02-contraintes.md),
  [section 4, stratégie](../arc42/04-strategie-solution.md), [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [raisonnement assisté](../../developer/ASSISTED_REASONING.md),
  [contrat OpenAPI](../../developer/reference/openapi/morpheus-v1-reasoning-m27.yaml),
  [VALIDATION_M27](../../project/validation/VALIDATION_M27.md).
- Remplace : — · Remplacé par : —
- [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) (cœur local-first sans LLM).
