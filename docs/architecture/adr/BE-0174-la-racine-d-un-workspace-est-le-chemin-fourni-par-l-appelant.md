---
id: BE-0174
title: "La racine d'un workspace est le chemin fourni par l'appelant, sans découverte"
domain: backend
rules: false
---

# La racine d'un workspace est le chemin fourni par l'appelant, sans découverte

## Context

La CLI, le serveur HTTP et le serveur MCP reçoivent le chemin d'un workspace, ou lisent la racine `file:` d'un projet
enregistré (`ProjectWorkspace.of`), et le passent tel quel aux providers. Dans un monorepo, deux sous-projets peuvent
porter chacun leur source de spécification sous un même `.git` : la racine utile est celle que l'appelant nomme.

L'autre option, le chemin explicite d'abord puis la racine Git ancêtre en repli, est la décision que cet ADR remplace.
Elle est écartée : ses classes n'étaient construites par aucun processus livré (constat AUD-QUA-27), et une remontée
silencieuse change la racine que l'appelant a désignée. Elle reste une option réelle si une surface livrée en a besoin ;
il faut alors un ADR qui remplace celui-ci et une classe que cette surface appelle.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

MORPHEUS lit le répertoire que l'appelant désigne et n'en cherche pas d'autre : le comportement reste prévisible, sans
Git ni code sans appelant.

1. **Racine fournie** : la racine d'un workspace est le chemin désigné, rendu absolu et normalisé lexicalement. Il doit
   être un répertoire existant, sinon le refus est explicite (`workspace is not a directory`).
2. **Pas de remontée** : aucune surface ne cherche un ancêtre portant `.git` ni ne change le chemin désigné.
3. **Pas de processus** : lire un workspace n'exécute ni `git` ni aucun autre processus (ADR-0150).
4. **Providers propriétaires** : les signatures de format restent dans les providers ; le locator d'un provider n'est
   jamais une `DomainIdentity`.
5. **Pas de code sans appelant** : une classe de résolution de racine n'entre dans le produit qu'avec la surface qui la
   construit.

Périmètre : la CLI, l'API HTTP, le serveur MCP et les providers. Hors périmètre : la lecture à travers un lien
symbolique (ADR-0157).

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

### Positive

- En monorepo, la racine est celle que l'utilisateur a nommée.
- La lecture d'un workspace ne dépend ni de Git ni d'un processus externe.

### Negative

- Lancée depuis un sous-répertoire, une commande ne retrouve pas la source d'un répertoire parent : l'utilisateur
  désigne la bonne racine.

### Risks

- Une surface qui voudrait la remontée Git rouvre cette décision au lieu de réintroduire une classe sans appelant.

## Compliance and Enforcement

### Automated Enforcement

- `ApplicationTechnologyBoundaryArchitectureTest` (`morpheus-architecture-tests`),
  `aFamilyTheApplicationDoesNotUseIsRefusedInEveryPackage` : l'application n'exécute aucun processus.
- `UnreferencedPublicTypeArchitectureTest` (`morpheus-architecture-tests`),
  `everyPublicTypeOfAProductModuleHasAProductionCallerOrSaysWhy` : une classe de résolution sans appelant est refusée.
- `MorpheusProjectRegistryApiServiceContractTest` (`morpheus-api`) : refus HTTP d'un chemin qui n'est pas un répertoire.

### Manual Enforcement

- La revue vérifie qu'aucune surface livrée ne remonte vers un ancêtre `.git`.

## References

- Changement OpenSpec : `give-every-public-type-of-the-product-a-production-caller`.
- Vues arc42 : [section 5, providers](../arc42/05-vue-blocs.md).
- Étude ou PR : [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md), technologies du cœur applicatif ;
  ADR-0178, provider d'un projet.
- Remplace : [ADR-0020](../../project/history/adr/BE-0020-workspace-root-resolution.md) · Remplacé par : —
