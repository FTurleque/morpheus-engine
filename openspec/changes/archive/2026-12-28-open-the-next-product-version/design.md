# Conception : ouvrir la version 1.2.6

**Profil :** léger — un passage de version selon une règle existante.

## Contexte

- [EXISTANT VÉRIFIÉ] `ProductMetadata` est la source unique de la version ; les autres mentions sont comparées par des tests.
- [EXISTANT VÉRIFIÉ] `ReleasedSchemaUpgradeTest` demande une base par niveau déclaré, écrite par la CLI du tag.

## Exigences couvertes

Aucune exigence ne change (`skip_specs: true`).

## Décisions

### D1 : ouvrir la version dans un changement à part

- **Nature** : [PROPOSITION]
- **Choix** : un premier changement, dont dépendent ceux qui écrivent une note de version.
- **Alternatives écartées** : l'ouvrir dans le premier changement qui migre le schéma ; les autres attendraient ce changement, plus long.
- **Compromis** : la version courante précède d'un commit la première migration.
- **ADR** : non concerné.

### D2 : produire la base du niveau 29 par la procédure écrite

- **Nature** : [EXISTANT VÉRIFIÉ], `published-databases/README.md`.
- **Choix** : CLI construite depuis `v1.2.5` sous Linux (WSL), dans un clone temporaire supprimé ensuite.
- **ADR** : non concerné.

## Écarts constatés

- `ReleasedSchemaUpgradeTest` et `PublishedDatabaseUpgrade` connaissent la forme des lignes du niveau 29 : V029 ajoute
  `archived_in_source` et `archived_on`, et la CLI 1.2.5 lit l'archive de la fixture.

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| aucune modifiée | version cohérente partout | `GovernanceSurfaceCoherenceTest`, `UpgradeGuideCoherenceTest`, `ProductReleaseContractTest`, `D2RepositoryHardeningArchitectureTest` | existants |
| aucune modifiée | base de la 1.2.5 mise à niveau | `ReleasedSchemaLevelsDeclarationTest`, existant ; `ReleasedSchemaUpgradeTest`, adapté au niveau 29 | existants |

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Toutes | — | Non applicable : aucun composant, flux ni état ne change | | | |

## Questions ouvertes

Aucune.
