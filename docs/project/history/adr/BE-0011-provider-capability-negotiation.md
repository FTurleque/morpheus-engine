---
id: BE-0011
title: "Sélectionner les providers par capacités et non par type de source uniquement"
domain: backend
rules: false
---

# Sélectionner les providers par capacités et non par type de source uniquement

> **Archivé.** Cette décision est remplacée par [ADR-0191](../../../architecture/adr/BE-0191-declarer-les-capacites-d-un-provider-a-la-sonde.md) : les capacités restent déclarées à la sonde, mais ne choisissent plus le provider. Ce texte n'est plus en vigueur et n'est pas tenu à jour.

- Statut : **Remplacée par ADR-0191**
- Date : 2026-07-22

## Context

Deux providers qui reconnaissent la même famille de sources n'offrent pas forcément les mêmes garanties : l'un lit les
spécifications mais pas les archives, l'autre expose les tâches mais pas les critères d'acceptation, l'un est read-only,
l'autre peut écrire, l'un ne comprend qu'une ancienne version du format. « Ce dossier ressemble à OpenSpec » peut donc
retenir un provider compatible mais insuffisant. La question utile est : quel provider satisfait les capacités
nécessaires à cette opération, sur cette source ?

### Critères de décision

1. Une lecture insuffisante se voit : diagnostic plutôt que faux succès incomplet. Ce critère prime.
2. Un provider s'ajoute sans modifier les services métier.
3. La sélection est déterministe, explicable et testable, sans devenir un moteur de planification général.

### Alternatives

Étudiées à l'époque de la décision :

- **Sélection par format seul** — trop grossière pour représenter une dégradation fonctionnelle.
- **Provider unique codé en dur** — contredit l'indépendance de format.
- **Composition de plusieurs providers pour une même source** — pose des questions d'identité, de fusion et de
  provenance, décidées par ADR-0084.

### Déroulement d'une sélection

La sélection part de la source détectée, de la version de format, des capacités requises, de la configuration et de la
politique de repli :

```text
1. sonder les providers candidats
2. écarter ceux qui ne supportent pas la source
3. déterminer les capacités effectives
4. écarter ceux à qui manque une capacité requise
5. classer les autres et retenir un gagnant déterministe
6. rapporter les capacités préférées indisponibles
```

Lire un changement, par exemple, exige `READ_CHANGES` et préfère `READ_DESIGN_DECISIONS`, `READ_ACCEPTANCE_CRITERIA` et
`READ_IMPLEMENTATION_TASKS`. Le classement peut considérer la préférence configurée, la fidélité connue, la version
supportée, la performance, local ou distant, read-only ou writer, et la capacité incrémentale.

## Decision

**Statut : acceptée (2026-07-22).** Responsable : mainteneur du dépôt.

Un provider est choisi sur ses capacités effectives, pas sur le format seul : c'est ce qui distingue un provider
suffisant d'un provider compatible. Types : `SpecificationProvider`, `SpecificationProviderRegistry`,
`ProviderSelectionPolicy`, `ProviderCapability`, `ProviderCapabilitySet`.

1. **Capacités effectives** : la sonde rend celles que le provider sait exercer sur cette source et cette version.
2. **Sélection** : filtre sur les capacités requises, classement, gagnant déterministe, dégradations rapportées.
3. **Taxonomie** : `ProviderCapability` est stable, étendue par évolution du contrat, faite de catégories génériques.
4. **Requises et préférées** : chaque cas d'usage définit `requiredCapabilities` et `preferredCapabilities`. Une
   préférée manquante expose une dégradation ; une requise manquante fait échouer l'opération ou demande un autre
   provider.
5. **Classement** : déterministe et explicable.
6. **Local d'abord** : à capacités équivalentes, le provider local l'emporte sauf configuration contraire ; un provider
   distant exige un opt-in.
7. **Provider explicite** (`provider = openspec`) : capacités et version restent vérifiées ; une incompatibilité n'est
   jamais un succès silencieux.
8. **Écriture** : décidée par ADR-0187 ; un provider read-only reste valide.
9. **Diagnostics**, visibles par CLI, API et MCP : `NO_PROVIDER_FOUND`, `UNSUPPORTED_SOURCE`,
   `UNSUPPORTED_FORMAT_VERSION`, `MISSING_REQUIRED_CAPABILITY`, `OPTIONAL_CAPABILITY_UNAVAILABLE`,
   `MULTIPLE_PROVIDER_MATCHES`, `EXPLICIT_PROVIDER_INCOMPATIBLE`, `REMOTE_PROVIDER_REQUIRES_OPT_IN`.

Périmètre : `morpheus-application` (paquet `provider`), `morpheus-domain`, tout provider. Hors périmètre : la
composition de plusieurs providers (ADR-0084).

## Do's and Don'ts

### Do

- Calculer les capacités effectives pour la source et la version détectées.
- Déclarer les capacités requises et préférées de chaque cas d'usage.
- Exposer une dégradation quand une capacité préférée manque.
- Vérifier capacités et version d'un provider imposé par configuration.

### Don't

- Ne pas sélectionner un provider sur la seule ressemblance du format.
- Ne pas déduire une capacité d'écriture d'une capacité de lecture.
- Ne pas retenir un provider distant sans opt-in explicite.
- Ne pas laisser le classement dépendre d'un ordre non déterministe.

## Consequences

### Positive

- Un provider ou une version de format s'ajoute sans modifier les services métier.
- La dégradation est contrôlée et la sélection explicable.

### Negative

- La taxonomie des capacités est à gouverner, et chaque provider demande des tests de compatibilité.
- La configuration est plus riche, et plusieurs providers peuvent correspondre à la même source.

### Risks

- **Explosion du nombre de capacités** : s'en tenir à des catégories génériques.
- **Provider qui ment sur ses capacités** : tests de contrat et sondes réelles sur fixtures.

### Réversibilité

Revenir à une sélection par format retirerait la politique de sélection et la taxonomie, que les sondes de tous les
providers, plugins compris, publient : le coût est une rupture du contrat provider.

## Compliance and Enforcement

### Automated Enforcement

- `ProviderSelectionPolicyTest` (`morpheus-application`) : capacités requises et préférées, préférence locale, opt-in
  distant, échec d'une capacité requise manquante, provider explicite incompatible, départage déterministe.
- `ProviderAntiLockInTest` (`morpheus-architecture-tests`) : plusieurs providers implémentent le même port, sans
  couplage au provider de référence.
- `OpenSpecSpecificationProviderTest` (`morpheus-provider-openspec`) : capacités effectives de la sonde sur fixtures,
  schéma inconnu refusé explicitement.

### Manual Enforcement

- La revue vérifie qu'un nouveau cas d'usage sépare ses capacités d'écriture, et qu'une nouvelle capacité est générique.

### Écarts constatés

- 2026-12-22 : aucune source principale n'appelle `SpecificationProviderRegistry.select` ni ne construit de
  `ProviderSelectionRequest`. L'enregistrement d'un projet choisit son provider par `ProjectRegistration` (support de la
  source, puis priorité, ADR-0178) ; les points 2 à 7 ne sont exercés que par `ProviderSelectionPolicyTest`.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 5, providers](../../../architecture/arc42/05-vue-blocs.md).
- Étude ou PR : [VALIDATION_M0](../../validation/VALIDATION_M0.md) ;
  [ADR-0028](../../../architecture/adr/BE-0028-unified-provider-read-contract.md), contrat de lecture ;
  [ADR-0084](../../../architecture/adr/ARCH-0084-provider-neutral-multi-provider-composition.md), composition ; ADR-0178, provider d'un projet ;
  ADR-0187, écriture contrôlée ; ADR-0189, cœur local-first.
- Remplace : — · Remplacé par : [ADR-0191](../../../architecture/adr/BE-0191-declarer-les-capacites-d-un-provider-a-la-sonde.md)
