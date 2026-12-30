# Proposition : séparer les ébauches de cadrage de la référence du modèle

## Why

L'index de référence présente comme contrats de ports et modèle de domaine quatre ébauches du cadrage C0, du 22 juillet
2026 (AUD-DOC-09). Elles décrivent des types qui n'existent dans aucun module : `ProjectKey`, `RequirementCategory`,
`ProbeResult`, `ProviderSnapshot` ou `StoreSnapshotResult`. Chaque page porte bien une notice historique, mais les pages qui
y mènent ne la répercutent pas : `ARCHITECTURE.md` et arc42 §8 y envoient pour « le détail du modèle ». Un contributeur ou un
agent programme alors contre un port inventé, faute de référence du modèle réel.

## What Changes

- Deux pages courtes décrivent l'existant : `docs/developer/reference/domain/CURRENT_MODEL.md` (types du domaine, par rôle) et
  `docs/developer/reference/contracts/CURRENT_PORTS.md` (ports de l'application, avec leurs implémentations).
- Les index et les pages actives renvoient à ces deux pages. Les quatre ébauches y restent citées, comme cadrage
  historique.
- `docs/project/ECOSYSTEME.md`, daté du même cadrage, n'est plus classé « actif ».

## Type et parties touchées

Type : documentaire. Parties : Domaine ; Socle applicatif ; Providers et plugins ; Persistance.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

Aucune : aucune exigence ne change. Le changement pose `skip_specs: true`.

## Périmètre et exclusions

**Inclus :** les deux pages nouvelles, les renvois des pages actives, le classement de `ECOSYSTEME.md`.

**Exclus :**

- Le texte et l'emplacement des quatre ébauches : ce sont des relevés datés, que le cahier des charges et des validations
  citent par leur chemin.
- `docs/architecture/overview.md`, historique lui aussi, qui porte déjà sa notice et son renvoi vers arc42.
- Le diagramme de classes d'arc42 §8.1, juste, cité et non recopié.
- Tout type ou port du code.

## Acteurs et surfaces concernés

Contributeur, auteur d'un provider, agent IA. Aucune surface (CLI, MCP, HTTP local, HTTP distant) n'est concernée.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Neuf noms cités par les ébauches ne sont déclarés dans aucune source de production | existant vérifié | recherche sur `src/main` : `ProjectKey`, `ChangeKey`, `TaskState`, `RequirementCategory`, `EntityRef`, `ProbeResult`, `ProviderSnapshot`, `StoreSnapshotResult`, `ALLOWED_WITH_WARNINGS` |
| Les ports réels s'appellent `SpecificationProvider` et `SpecificationKnowledgeStore`, avec d'autres opérations que l'ébauche | existant vérifié | `morpheus-application`, paquets `com.morpheus.application.provider` et `com.morpheus.application.store` |
| Les ébauches portent une notice historique | existant vérifié | en-tête des quatre pages |
| Les ébauches ne sont pas déplacées | proposition | `design.md`, D1 |

## Impact

Deux pages créées, sept pages retouchées sur un lien ou un classement. Aucun code, aucune migration, aucun ADR.

## Questions ouvertes

Aucune.
