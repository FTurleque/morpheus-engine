# Proposition : lire les changements OpenSpec archivés comme historique

## Why

MORPHEUS ne sait pas dire pourquoi une exigence existe. Sur un projet OpenSpec, la raison d'une exigence vit dans le
changement qui l'a introduite, et ce changement est archivé dès qu'il est livré. Or le provider ne lit pas l'archive :
`OpenSpecWorkspaceListing#changeRoots` écarte le répertoire `archive`, et `OpenSpecSpecificationContentReader` déclare la
catégorie `ARCHIVES` non supportée (« archive normalization is deferred to M3 temporal projection »). Relevé du
25 décembre 2026 sur le dépôt MORPHEUS (jar 1.2.4) : 169 changements archivés, `changes list` en rend 0, le rapport
qualité affiche `tasks=0`. Entre deux changements actifs, un projet OpenSpec n'expose donc ni décision, ni tâche, ni
intention. Le README promet pourtant de distinguer ce qui est en vigueur, proposé et historique.

## What Changes

- Le provider OpenSpec lit chaque répertoire de `openspec/changes/archive/` comme un changement **historique**, avec sa
  proposition, ses décisions et ses tâches.
- Les lectures de changements acceptent un filtre d'état temporel ; par défaut elles ne rendent que les changements
  actifs, comme aujourd'hui.
- Un changement historique porte sa date d'archivage, lue du préfixe du répertoire.
- La catégorie `ARCHIVES` est rapportée lue par le provider OpenSpec.
- **Effet coûteux à inverser** : le caractère historique d'un changement doit être persisté ; `snapshot_changes` n'a pas de
  colonne pour cela. Une migration SQLite nouvelle est à prévoir, avec parité `store-memory`, montée de version produit et
  guide UPGRADE.

## Type et parties touchées

Type : fonctionnel. Parties : Providers et plugins ; Domaine ; Ingestion et publication ; Persistance ; Requêtes et
analyse ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante.

## Capabilities

### New Capabilities
- `historical-change-reading` : ce qu'un changement archivé devient dans un snapshot, et comment une lecture le demande.

### Modified Capabilities

Aucune exigence existante n'est réécrite ici. `openspec-provider-reading` et `provider-ingestion-budget` s'appliquent à la
lecture de l'archive ; leur texte est à relire avant l'apply (tâche 1.1) : si l'une dit que l'archive n'est pas lue, elle
sera modifiée dans ce changement avant toute implémentation.

## Périmètre et exclusions

**Inclus :** provider OpenSpec, modèle, stores, `changes list`, `changes get`, `list_changes`, `get_change`, routes HTTP
des changements.

**Exclus :**
- Les deltas d'exigences des changements archivés : ils sont déjà appliqués aux specs courantes ; les relire comme
  propositions ferait fuir de l'historique dans le courant.
- Le lien « cette exigence vient de ce changement » : il demande de rapprocher un delta archivé d'une exigence courante ;
  à spécifier ensuite, une fois l'historique lisible.
- Les providers Markdown et synthétique : ils rapportent `ARCHIVES` selon leur propre format, inchangé.
- Le cycle de vie des changements (`ChangeLifecycleState.ARCHIVED`) : dimension distincte de l'état temporel.

## Acteurs et surfaces concernés

Utilisateur de la CLI, client MCP, client HTTP local et distant de rôle READ.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| L'archive est écartée de la liste des changements | existant vérifié | `OpenSpecWorkspaceListing#changeRoots` |
| `ARCHIVES` est rapportée non supportée | existant vérifié | `OpenSpecSpecificationContentReader#report` |
| `TemporalState` porte `HISTORICAL` | existant vérifié | `morpheus-domain`, `TemporalState` |
| `ChangeProposal` ne porte aucun état temporel | existant vérifié | Javadoc « without M3 temporal projection » |
| `snapshot_changes` n'a pas de colonne d'état temporel | existant vérifié | migrations de `morpheus-store-sqlite` |
| 169 changements archivés, 0 rendu | existant vérifié | `changes list`, jar 1.2.4, 25/12/2026 |
| Un historique n'apparaît jamais dans une lecture par défaut | décision | invariant « proposé n'est pas en vigueur », étendu |
| L'archive de ce dépôt tient dans le budget d'ingestion | question ouverte | `ProviderIngestionBudget.DEFAULT` ; à mesurer |

## Impact

- Modules : `morpheus-provider-openspec`, `morpheus-domain`, `morpheus-application`, `morpheus-store-sqlite`,
  `morpheus-store-memory`, `morpheus-cli`, `morpheus-mcp`, `morpheus-api`.
- Contrats : `contracts/public-surfaces.tsv` (notes), OpenAPI (paramètre de filtre), schéma d'entrée de `list_changes`.
- ADR à proposer : où vit l'état temporel d'un changement (format persisté, coûteux à inverser).
- Au-delà d'une quarantaine de fichiers : découpage par partie à proposer au mainteneur (provider, puis modèle et stores,
  puis surfaces).

## Questions ouvertes

- **Modèle** (mainteneur, avant toute tâche de code) : l'état temporel est-il un composant de `ChangeProposal`, ou un
  attribut de son occurrence dans le snapshot, comme pour les exigences (`temporal_state` de `requirement_versions`) ?
- **Budget** (mainteneur, après mesure) : l'archive de ce dépôt s'ajoute à 973 sources déjà lues. Si le budget par défaut
  est dépassé, faut-il un budget propre à l'archive, ou une lecture bornée aux N changements les plus récents ?
- **Date** : un répertoire d'archive sans préfixe de date est-il refusé, ou lu avec une date inconnue ?
