# Proposition : relier une exigence aux changements qui l'ont écrite

## Why

MORPHEUS publie les exigences courantes et, depuis la 1.2.5, les changements archivés, mais rien ne les relie : devant une exigence,
ni l'utilisateur ni un modèle ne peut savoir quel changement l'a introduite, puis modifiée, ni donc lire la décision qui l'explique.
L'information existe dans la source : les deltas des changements archivés nomment les exigences qu'ils ajoutent, modifient, retirent
ou renomment. Le change archivé `2026-12-26-read-archived-openspec-changes-as-history` les a laissés de côté et a inscrit ce lien
comme reste à faire. Relevé sur ce dépôt le 2026-12-27 : 500 des 516 exigences courantes sont nommées par au moins un delta archivé.

## What Changes

- La synchronisation d'un projet OpenSpec lit, dans chaque changement archivé, **quelles exigences il déclare avoir écrites** : nature
  (ajout, modification, retrait, renommage), titre et fichier. Ni énoncé ni scénario ne sont publiés, et aucune proposition n'est créée.
- Une lecture nouvelle rend l'historique d'une exigence, renommages déclarés compris, et son changement d'origine quand il est
  prouvé. Sinon l'origine est `UNKNOWN`, avec sa raison.
- Trois surfaces nouvelles : `morpheus requirements history`, l'outil MCP `get_requirement_history`, et
  `GET /api/v1/projects/{projectId}/requirements/{requirementId}/history`.
- Migration SQLite additive : deux tables.
- **BREAKING** pour un auteur de plugin qui appelle le constructeur canonique de `NormalizedProjectContent` : il gagne un composant.
  Les fabriques nommées gardent leur signature.

## Type et parties touchées

Type : fonctionnel, avec un format persisté étendu et un contrat public ajouté.
Parties : Domaine ; Providers et plugins ; Ingestion et publication ; Requêtes et analyse ; Persistance ; CLI et câblage ; Serveur
MCP ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities
- `requirement-change-history` : ce qu'une publication garde des écritures déclarées par les changements archivés, comment elles rejoignent
  une exigence, et ce qu'une lecture en dit. `historical-change-reading` porte les changements eux-mêmes, `openspec-provider-reading`
  la lecture d'un fichier ; aucune ne porte ce lien.

### Modified Capabilities

Aucune. `historical-change-reading` › « Un changement archivé est publié comme historique » reste vraie : aucun delta archivé n'est
publié comme proposition. `give-the-archive-its-own-ingestion-budget` modifie cette exigence ; ce change-ci n'y touche pas.

## Périmètre et exclusions

**Inclus :** les changements archivés, les trois providers (deux n'ont pas d'historique et le disent), les deux stores, les trois
surfaces.

**Exclus :**
- les changements actifs : la traçabilité les relie déjà à leurs exigences par `AFFECTS` ;
- l'énoncé d'une exigence tel qu'un changement l'avait écrit, et toute comparaison de textes ;
- un lien de traçabilité nouveau, et donc `trace-requirement`, la qualité et l'analyse, qui ne changent pas ;
- tout rapprochement par ressemblance de titre ou d'énoncé ;
- l'historique Git ;
- une vue inverse, « les exigences écrites par ce changement ».

## Acteurs et surfaces concernés

| Surface | Entrée | Droit |
|---|---|---|
| CLI | `requirements history --requirement ID [--project ID] [--offset N] [--limit N]` | local |
| MCP | `get_requirement_history`, profil `core` | lecture |
| HTTP local | `GET …/requirements/{requirementId}/history?offset=&limit=` | capability locale |
| HTTP distant | même route | rôle READ |

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Les deltas archivés ne sont pas lus | existant vérifié | `OpenSpecSpecificationContentReader#readAvailableGroups` ne remet que les racines actives au lecteur de deltas |
| Un delta et l'exigence courante du même titre ont la même identité | existant vérifié | `OpenSpecRequirementDeltaReader`, `OpenSpecCurrentSpecificationReader` : clé `<capacité>/<StableKey du titre>` |
| Une section de renommage n'est pas normalisée | existant vérifié | `OpenSpecRequirementDeltaReader`, motif `UNNORMALIZED_DELTA_SECTION` |
| Couverture relevée : 500 sur 516 ici, 684 sur 684 et 304 sur 304 sur deux autres dépôts réels | existant vérifié | relevé du 2026-12-27, clés exactes |
| Retenir cette évolution | décision | mainteneur, 2026-12-27 |
| Une écriture déclarée n'est pas un lien `AFFECTS` | proposition | ARCH-0183 et ARCH-0192 réservent ces liens aux références de `NormalizedProjectContent` |

## Impact

- `morpheus-domain`, `morpheus-application`, `morpheus-provider-openspec`, `morpheus-store-sqlite`, `morpheus-store-memory`,
  `morpheus-cli`, `morpheus-mcp`, `morpheus-api`, `morpheus-architecture-tests`.
- Contrats : une ligne de `contracts/public-surfaces.tsv`, une route de `morpheus-v1.yaml`, la table des rôles distants.
- Persistance : une migration additive ; première ouverture à sens unique, comme toute migration (DATA-0184).
- **ADR à proposer** : ce que MORPHEUS déduit d'un changement archivé (voir D1). À accepter avant de coder.
- **Dépendance** : `give-the-archive-its-own-ingestion-budget` d'abord. Les deltas ajoutent 12 599 lignes aux 48 147 déjà lues dans l'archive de ce
  dépôt ; sans budget propre, ce change avancerait le refus de synchronisation que l'autre supprime.
- **Ordre** : `answer-an-absent-project-or-change-the-same-way-everywhere` avant celui-ci, dont il reprend les refus.

## Questions ouvertes

Aucune ne bloque. La numérotation de la migration se prend au moment d'écrire le code.
