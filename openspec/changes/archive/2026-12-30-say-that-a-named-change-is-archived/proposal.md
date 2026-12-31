# Proposition : dire qu'un changement désigné est archivé

## Why

Trois lectures qui désignent un changement archivé donnent une réponse trompeuse (AUD-ARC-37). `constraints evaluate` rend une page
vide et le code 0 : l'appelant en conclut que le changement n'a aucune contrainte. `get_change_status`, `get_blocking_conditions` et
leurs routes HTTP répondent « change not found », alors que `changes get`, `list_changes` et `get_change` rendent ce changement avec
son rangement. Exclure l'archive du travail en cours est voulu ; ne pas le dire ne l'est pas.

## What Changes

- **BREAKING (CLI)** : `constraints evaluate` sur un changement archivé sort en 4 (`STATE_ERROR`) avec « change is archived », au lieu
  de 0 avec une page vide.
- **BREAKING (HTTP)** : `GET …/changes/{changeId}/status` et `…/blocking-conditions` répondent 409 `STATE_CONFLICT` au lieu de 404
  pour un changement archivé.
- **MCP** : `get_change_status` et `get_blocking_conditions` rendent une erreur d'outil qui dit que le changement est archivé.
- Les descriptions de ces deux outils et `docs/user/CLI.md` §9 le disent.
- Un changement absent garde la réponse « introuvable » ; aucun changement archivé n'est évalué.

## Type et parties touchées

Type : fonctionnel.
Parties : Requêtes et analyse ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `historical-change-reading` : exigence ajoutée, une lecture du travail en cours qui désigne un changement archivé le dit.

## Périmètre et exclusions

**Inclus :** `constraints evaluate`, `get_change_status`, `get_blocking_conditions` et les deux routes HTTP.

**Exclus :**
- les gardes de politique : `answer-unknown-when-a-guarded-change-is-absent-or-archived` leur fait rendre `UNKNOWN` ;
- la transition de cycle de vie, son évaluation et l'état d'orchestration : `historical-change-reading` exige qu'elles soient refusées
  « comme changement introuvable », et ce change ne modifie pas cette exigence ;
- `analyze-change`, qui lit le workspace et non le snapshot ;
- les requêtes DSL, les vues enregistrées et les exports filtrés par `changeId`, qui rendent une page vide pour un changement archivé ;
- le lien entre l'identité d'un changement avant et après son archivage : l'ancienne identité reste introuvable.

## Acteurs et surfaces concernés

Utilisateur de la CLI, scripts, client HTTP, agent MCP qui suit un identifiant rendu par `list_changes` avec `archived`.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| `constraints evaluate` part du contenu non archivé et filtre | existant vérifié | `ConstraintEvaluationQueryService#activeEvaluations` |
| L'état et les conditions bloquantes partent du même contenu | existant vérifié | `ChangeCompletenessService#assessActiveChange` |
| L'exclusion de l'archive est voulue | exigence | `historical-change-reading`, « Un changement historique ne compte pas comme travail en cours » |
| Le rangement se lit par `NamedChangeStanding` | existant vérifié | `NamedChangeStanding#of`, livré par `answer-unknown-when-a-guarded-change-is-absent-or-archived` |
| Un refus d'état plutôt qu'une réponse vide annotée | proposition | `design.md`, D1 |

## Impact

- `morpheus-application` (`store`, `quality`), `morpheus-cli`, `morpheus-mcp` (deux descriptions), tests des trois surfaces.
- Contrats : aucune ligne du manifeste ; l'OpenAPI déclare déjà le 409 des deux routes, dont la description dit maintenant quand il
  est rendu.
- Documentation : `docs/user/CLI.md` §9 et §19, `docs/developer/API.md`, `docs/developer/MCP.md`, pages durables
  `historical-change-reading`, `named-entity-resolution` et `current-workspace-read`, `docs/user/UPGRADE_1_2_6.md`.
- ADR : aucun à proposer.
- Ordre d'application et d'archivage : `answer-unknown-when-a-guarded-change-is-absent-or-archived`, puis
  `answer-an-absent-project-or-change-the-same-way-everywhere`, puis `project-sync-and-change-status-once`, puis celui-ci.

## Questions ouvertes

Aucune.
