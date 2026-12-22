---
id: ARCH-0165
title: "Une technologie sortie du cœur entre dans un module de transport, qui tient sa propre table des classes qui l'atteignent"
domain: architecture
rules: false
---

# Une technologie sortie du cœur entre dans un module de transport, qui tient sa propre table des classes qui l'atteignent

## Context

ADR-0150 fixe ce que l'application peut toucher, par des listes de classes qui ne font que rétrécir. Les faire rétrécir,
c'est sortir une technologie du cœur : la découverte de mise à jour lit son manifeste par un port de
`application.product`, implémenté dans `morpheus-cli`, qui apporte d'un coup le réseau, les fils d'exécution et l'accès
fichier.

La discipline d'ADR-0150 s'arrête à la frontière de l'application. Sans règle de l'autre côté, une technologie retirée
du cœur entre dans un adaptateur sans qu'aucune décision ne la voie, et `morpheus-cli`, qui câble le processus, est le
module où une dépendance technique s'ajoute le plus facilement et se remarque le moins.

### Critères de décision

1. Une technologie qui quitte le cœur reste observée là où elle arrive. Ce critère prime.
2. La règle n'interdit pas à un module de transport de faire son métier.

### Alternatives

- **Rien de l'autre côté** — la technologie sortie du cœur n'est plus observée. Étudiée à l'époque (ADR-0165).
- **Un compteur de dette par module de transport** — faux par construction : porter ces technologies est le rôle du
  module, et un compteur qui ne fait que rétrécir pousserait à les déplacer sans gain. Étudiée à l'époque (ADR-0165).

## Decision

**Statut : acceptée (2026-11-07).** Responsable : mainteneur du dépôt.

Chaque module de transport tient une table de faits, qui garde la technologie visible sans la traiter comme une dette.

1. **Une technologie retirée du cœur entre dans un module de transport**, `morpheus-cli` ou `morpheus-api`, derrière un
   port de l'application. Elle n'entre pas dans le domaine, et dans l'application seulement par les classes que nomme
   ADR-0150. `morpheus-mcp` n'a pas de gate de familles et n'est pas un module d'accueil.
2. **Chaque module de transport a son gate de familles** : `CliTechnologyBoundaryArchitectureTest` pour
   `com.morpheus.cli`, `ApiTechnologyBoundaryArchitectureTest` pour `com.morpheus.api`. Chaque famille du vocabulaire
   partagé `TechnologyFamily` y a un régime, avec sa raison : refusée, confinée aux classes nommées, libre, ou tenue par
   un autre gate nommé.
3. **Les listes confinées sont des tables de faits** : `CliTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES` et
   `ApiTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES`. Chacune égale, dans les deux sens, l'ensemble mesuré sur
   le bytecode des classes qui atteignent la famille. Une classe ajoutée s'y écrit avec sa raison, dans le changement
   qui l'introduit, sans ADR ; la pull request la justifie comme toute modification d'un test d'architecture.
4. **Un régime qui change est une décision** : refuser une famille confinée se fait dans le gate ; confiner ou libérer
   une famille refusée remplace cet ADR.

Périmètre : `morpheus-cli`, `morpheus-api`. Hors périmètre : `morpheus-mcp`, et le côté application (ADR-0150).

## Do's and Don'ts

### Do

- Implémenter dans `morpheus-cli` ou `morpheus-api` le port par lequel une technologie quitte l'application.
- Nommer dans le gate du module, avec sa raison, toute classe qui atteint une famille confinée.
- Donner un régime dans chaque gate de familles à une famille ajoutée à `TechnologyFamily`.

### Don't

- Ne pas ajouter à l'application une classe qui atteint une famille refusée, ni à ses listes un nom de plus.
- Ne pas faire atteindre à une classe d'un module de transport une famille que son gate refuse.
- Ne pas transformer une liste confinée d'un module de transport en compteur de dette.

## Consequences

### Positive

- La classe qui reçoit une technologie sortie du cœur est nommée avec sa raison.
- Le vocabulaire des familles est unique : les trois gates ne peuvent pas diverger sur ce qu'est une famille.

### Negative

- Une table de faits ne promet pas de rétrécir : seule la revue borne la croissance d'une famille confinée.

### Risks

- Un module de transport sans gate de familles, `morpheus-mcp` compris, échappe à la décision : une technologie qu'il
  reçoit n'est nommée nulle part.

### Réversibilité

Retirer un gate ne touche aucun code de production ; on perdrait la seule trace de ce que le module atteint.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-architecture-tests` :

- `CliTechnologyBoundaryArchitectureTest` et `ApiTechnologyBoundaryArchitectureTest` : un régime par famille, refus
  d'une famille refusée, égalité stricte entre classes nommées et classes qui atteignent une famille confinée.
- `ApplicationTechnologyBoundaryArchitectureTest` : le côté application (ADR-0150).
- `ProductionClassListsArchitectureTest` : les deux tables de la décision 3 sont déclarées sous cet ADR, qui les nomme
  sans énumérer leurs classes.

### Manual Enforcement

- La revue vérifie qu'une classe ajoutée à une liste confinée porte sa raison et que la pull request la justifie.

## References

- Changement OpenSpec : `2026-11-06-confine-the-technology-families-the-cli-uses` et
  `2026-11-11-declare-the-decision-record-of-every-stated-table-of-facts` (archivés).
- Vues arc42 : [section 5, vue en blocs](../arc42/05-vue-blocs.md).
- Étude ou PR : aucun.
- [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) — ce que le cœur applicatif peut toucher.
- [ADR-0155](ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) — sortes de listes.
- Remplace : — · Remplacé par : —
