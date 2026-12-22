---
id: BE-0174
title: "La racine d'un workspace est le chemin fourni par l'appelant, sans découverte"
domain: backend
rules: false
---

# La racine d'un workspace est le chemin fourni par l'appelant, sans découverte

- Statut : **Proposée**
- Date : 2026-12-17
- Remplace : ADR-0174

## Context

ADR-0174 décrivait une résolution « chemin explicite d'abord, racine Git ancêtre en repli », portée par
`WorkspaceRootResolver` et `ProjectDiscoveryService`. Ces deux classes n'étaient construites par aucun processus livré
(constat AUD-QUA-27, `git grep -lw` sur les sources principales) : la CLI, le serveur HTTP et le serveur MCP reçoivent
le chemin d'un workspace, ou lisent la racine `file:` d'un projet enregistré (`ProjectWorkspace.of`), et le passent tel
quel aux providers. Elles ont été retirées avec leurs types.

Ce qui reste vrai de ADR-0174 est ce qu'il refusait : une dépendance au binaire Git, un processus externe pendant la
lecture d'un workspace, et une remontée silencieuse vers un ancêtre qui change la racine que l'appelant a désignée.
Une racine Git ancêtre reste une option réelle si une surface livrée en a besoin ; elle exigerait alors un ADR qui
remplace celui-ci et une classe appelée par cette surface.

## Decision

1. **Racine fournie** : la racine d'un workspace est le chemin que l'appelant désigne, rendu absolu et normalisé
   lexicalement, qui doit être un répertoire existant ; sinon le refus est explicite (`workspace is not a directory`).
2. **Pas de remontée** : aucune surface ne cherche un ancêtre portant `.git` ni ne change le chemin désigné.
3. **Pas de processus** : lire un workspace n'exécute ni `git` ni aucun autre processus (ADR-0150).
4. **Providers propriétaires** : les signatures de format restent dans les providers ; le locator d'un provider n'est
   jamais une `DomainIdentity`.
5. **Pas de code sans appelant** : une classe de résolution de racine n'entre dans le produit qu'avec la surface qui
   la construit (ADR de la porte des types publics).

## Do's and Don'ts

### Do

- Normaliser le chemin reçu par `toAbsolutePath().normalize()` et refuser un chemin qui n'est pas un répertoire.
- Laisser les providers reconnaître leur format sur ce chemin seul.
- Écrire les locators fichiers relatifs avec `/` comme séparateur.

### Don't

- Ne pas remonter vers une racine Git, ni exécuter `git`, pour deviner le workspace.
- Ne pas canonicaliser un chemin par `toRealPath()` sans cas démontré.
- Ne pas ajouter une classe de découverte qu'aucune surface livrée ne construit.

## Consequences

### Positives

- Comportement prévisible en monorepo : la racine est celle que l'utilisateur a nommée.
- Aucun processus externe ni dépendance à Git dans la lecture d'un workspace.

### Négatives

- Lancée depuis un sous-répertoire, une commande ne retrouve pas la source de spécification d'un répertoire parent :
  l'utilisateur désigne la bonne racine.

### Risques

- Une surface future qui voudrait la remontée Git doit rouvrir cette décision au lieu de réintroduire une classe sans
  appelant.

## Compliance and Enforcement

- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ApplicationTechnologyBoundaryArchitectureTest.java`
  (`aFamilyTheApplicationDoesNotUseIsRefusedInEveryPackage`) : l'application n'exécute aucun processus.
- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UnreferencedPublicTypeArchitectureTest.java`
  (`everyPublicTypeOfAProductModuleHasAProductionCallerOrSaysWhy`) : une classe de résolution de racine sans appelant
  est refusée.
- Revue : aucune remontée vers un ancêtre `.git` dans une surface livrée.

## References

- [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) — ce que le cœur applicatif peut toucher.
- [ADR-0178](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md) — domaine propre à MORPHEUS.
- [ADR-0174](BE-0174-la-racine-d-un-workspace-est-le-chemin-fourni-par-l-appelant.md) — décision remplacée.
