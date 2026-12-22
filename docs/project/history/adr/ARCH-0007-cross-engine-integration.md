---
id: ARCH-0007
title: "Les intégrations cross-engine utilisent des contrats explicites et découplés"
domain: architecture
rules: false
---

# Les intégrations cross-engine utilisent des contrats explicites et découplés

> **Archivé.** Cette décision est reprise par [ADR-0180](../../../architecture/adr/ARCH-0180-garder-chaque-moteur-autonome-derriere-un-contrat-explicite.md). Ce texte n'est plus en vigueur et n'est pas tenu à jour.

- Statut : **Remplacée par ADR-0180**
- Date : 2026-07-22

## Context

MORPHEUS fait partie d'un écosystème qui comprend notamment MINOS, NEXUS et JARVIS. Les interactions entre moteurs
sont riches :

- relier une exigence à un symbole MINOS ;
- relier un critère d'acceptation à un test ;
- fournir à NEXUS les exigences pertinentes pour une tâche ;
- permettre à JARVIS d'orchestrer la récupération d'intention puis l'analyse du code.

Une intégration directe par partage des classes de domaine créerait un couplage fort entre dépôts, versions et cycles
de livraison. MORPHEUS doit rester utilisable seul.

Options considérées :

- **Monorepo et modèles partagés** : non retenu comme contrainte architecturale. Un partage technique ponctuel de DTO
  reste envisageable, mais les domaines ne fusionnent pas.
- **MORPHEUS dépend directement de MINOS** : rejetée. Une spécification existe indépendamment du code ou de son
  indexation.
- **Toutes les interactions passent obligatoirement par JARVIS** : rejetée. Les moteurs restent appelables
  directement.
- **Contrats explicites et références externes** : retenue.

La cible d'une référence externe porte des coordonnées neutres :

```text
ExternalReferenceTarget
├── system
├── project        (optionnel)
├── resourceType
├── externalId
└── revision       (optionnelle)
```

Une relation cross-engine peut être portée par un lien de traçabilité dont la cible est externe. Une référence externe
peut devenir invalide si le système cible change ; ses états de résolution (`ExternalReferenceResolutionState`)
relèvent d'ADR-0142. La séparation entre l'intention MORPHEUS et le contexte technique NEXUS est décidée par ADR-0075,
le partage des responsabilités avec JARVIS par ADR-0139.

## Decision

Les moteurs restent autonomes et communiquent par des **contrats d'intégration explicites**. MORPHEUS ne référence
pas directement les objets internes de domaine d'un autre moteur.

Un lien vers un système externe passe par la référence externe possédée par MORPHEUS,
`com.morpheus.domain.reference.ExternalReference`, dont la cible `ExternalReferenceTarget` n'a que des coordonnées
neutres.

**MINOS.** Une exigence se relie à un symbole MINOS par une référence externe (`system = MINOS`), conservée même si
MINOS est indisponible : la résolution live est une capacité d'intégration, pas une condition d'existence du lien.

**NEXUS.** NEXUS consomme le contexte de spécification par un contrat ou un adaptateur (ADR-0075). MORPHEUS ne connaît
ni ses budgets de tokens, ni son ranking, ni ses profils d'agents, ni sa compression.

**JARVIS.** JARVIS appelle les opérations MORPHEUS ; le cœur MORPHEUS ne contient aucun workflow JARVIS (ADR-0139).

**Références obsolètes.** La disparition d'une cible ne supprime ni la référence ni son historique (ADR-0142).

Invariants :

1. MORPHEUS démarre et fonctionne sans autre moteur.
2. Une indisponibilité de MINOS n'empêche pas la lecture des spécifications.
3. Une indisponibilité de NEXUS n'empêche pas les requêtes MORPHEUS.
4. Une indisponibilité de JARVIS n'empêche pas l'usage direct de la CLI, de MCP ou de l'API.
5. Aucun package interne d'un autre moteur n'est une dépendance du domaine MORPHEUS.
6. Les versions des contrats externes peuvent évoluer explicitement.

## Do's and Don'ts

### Do

- Relier MORPHEUS à une ressource d'un autre moteur par une `ExternalReference` possédée par MORPHEUS.
- Conserver une référence externe et son historique quand le système cible est indisponible ou que la cible disparaît.
- Laisser les moteurs appelables directement, sans passage obligé par JARVIS.

### Don't

- Ne pas faire dépendre le domaine ni l'application MORPHEUS d'un package `com.minos..`, `com.nexus..` ou
  `com.jarvis..`.
- Ne pas faire de la résolution live d'une référence une condition d'existence du lien.
- Ne pas placer de workflow JARVIS, ni de logique de budget, de ranking ou de compression NEXUS, dans le cœur
  MORPHEUS.

## Consequences

### Positives

- Autonomie, déploiement séparé et évolution indépendante des moteurs.
- Tests isolés et tolérance aux indisponibilités.
- Possibilité de remplacer un consommateur ; responsabilités claires.

### Négatives

- Contrats supplémentaires, sérialisation et mapping.
- Gestion de versions inter-services.

### Risques

- Des références externes peuvent devenir obsolètes ; elles exigent des mécanismes de résolution ou de validation
  différée.

## Compliance and Enforcement

- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LayerDependencyTest.java` :
  `domainMustNotDependOnAdapters`, `applicationMustNotDependOnAdapters`, `httpApiMustRemainSiblingOfCliAndMcp`,
  `minosIntegrationMustNotDependOnOuterMorpheusAdaptersOrMinosImplementation`,
  `nexusIntegrationMustNotDependOnOuterMorpheusAdaptersOrNexusImplementation`,
  `morpheusMustNotDependOnJarvisImplementation` interdisent les dépendances vers les autres moteurs.
- `morpheus-application/src/test/java/com/morpheus/application/reference/ExternalReferenceResolutionServiceTest.java`
  prouve qu'une référence existe sans système cible, qu'un résolveur absent ou un système indisponible produit un état
  explicite sans échec, et qu'une cible supprimée devient `STALE`.
- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LiveExternalReferenceResolutionContractTest.java`
  tient le contrat de résolution live.
- Revue : la vue de contexte consommée par NEXUS et l'absence de workflow JARVIS dans le cœur.

## References

- [ADR-0075](ARCH-0075-morpheus-intent-vs-nexus-technical-context.md) — intention MORPHEUS et contexte technique NEXUS.
- [ADR-0142](../../../architecture/adr/DATA-0142-references-externes.md) — résolution optionnelle des références externes, résolution live sans
  mutation du snapshot.
- [ADR-0139](ARCH-0139-frontiere-morpheus-jarvis-en-lecture-seule.md) — frontière d'orchestration JARVIS.
- [ADR-0128](ARCH-0128-pairs-minos-et-nexus-par-mcp-stdio.md) — pairs MINOS et NEXUS par MCP STDIO.
- [Validation M0](../../validation/VALIDATION_M0.md)
