# Proposition : trouver une exigence par ses scénarios et sans tenir compte des accents

## Why

La recherche d'exigences ne voit qu'une partie de ce qu'une spec dit. `RequirementPageCriteria#corpus` joint la clé, le
titre et l'énoncé ; les scénarios, stockés à part (`snapshot_scenarios` : `title`, `action`, `expected_outcome`), n'y sont
pas. Relevé du 25 décembre 2026 sur le dépôt MORPHEUS (jar 1.2.4, 471 exigences, 1 277 scénarios) : `loopback` rend
0 résultat alors que le mot figure dans deux étapes de scénario de `http-response-headers` ; `429` figure dans l'énoncé
d'une exigence et dans les seuls scénarios de quatre autres. Ce que les scénarios décrivent, codes de refus et cas
limites compris, est introuvable. Second manque : `RequirementPageCriteria#normalize` met en minuscules sans replier les accents. Dans un
corpus bilingue comme celui-ci (129 des 471 exigences portent un texte accentué), `specification` ne trouve pas
« spécification ». Pour
un assistant qui formule sa requête en langage courant, ces deux manques donnent souvent une page vide, qu'il lit comme
« aucune exigence ».

## What Changes

- Le corpus d'une exigence inclut le titre, l'action et le résultat attendu de ses scénarios.
- Un terme correspond sans tenir compte des signes diacritiques, en plus de la casse.
- Les trois surfaces (`requirements find`, `find_requirements`, `GET /api/v1/projects/{projectId}/requirements`) en
  héritent par le port ; aucun paramètre n'est ajouté.
- Parité tenue entre `morpheus-store-memory` et `morpheus-store-sqlite`.

## Type et parties touchées

Type : fonctionnel. Parties : Requêtes et analyse ; Socle applicatif (port de store) ; Persistance ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `requirement-page-reads` : l'exigence « Moving the page SHALL NOT change what a paged read returns » voit son scénario
  « A percent sign is a percent sign » parler du corpus et non plus de trois champs ; deux exigences sont ajoutées
  (scénarios dans le corpus, repli des diacritiques).

## Périmètre et exclusions

**Inclus :** définition du corpus, normalisation, les deux stores, les trois surfaces.

**Exclus :**
- Un ordre par pertinence : l'ordre déclaré et total (`RequirementPageOrder`) est inchangé. À étudier ensuite.
- Une recherche approchée, par racine ou par synonyme, et tout index plein texte (FTS5).
- La recherche dans les changements, décisions et tâches.
- Les préconditions des scénarios (`snapshot_scenario_preconditions`) : à ajouter si le besoin est constaté.

## Acteurs et surfaces concernés

Utilisateur de la CLI, client MCP, client HTTP local et distant de rôle READ.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le corpus est clé, titre et énoncé | existant vérifié | `RequirementPageCriteria#corpus` ; `SqliteVersionedRequirementStore` appelle `morpheus_requirement_matches(requirement_key, title, statement, ?)` |
| La normalisation ne replie pas les accents | existant vérifié | `RequirementPageCriteria#normalize` : `strip().toLowerCase(Locale.ROOT)` |
| Tous les termes sont exigés, chacun comme sous-chaîne | exigence | `requirement-page-reads` › Moving the page SHALL NOT change what a paged read returns |
| Un scénario référence son exigence | existant vérifié | colonne `requirement_id` de `snapshot_scenarios` (migrations de `morpheus-store-sqlite`) |
| `loopback` : 0 résultat sur 471 exigences | existant vérifié | `requirements find --query loopback`, jar 1.2.4, 25/12/2026 |
| Le coût de la recherche reste dans le budget existant | question ouverte | à mesurer : `requirement-page-reads` › The cost of a deep page SHALL be held by a performance budget that runs |

## Impact

- `morpheus-application` (`RequirementPageCriteria`, port `VersionedRequirementStore`), `morpheus-store-sqlite`
  (`SqliteVersionedRequirementStore`, fonction SQL de correspondance), `morpheus-store-memory`.
- Effet coûteux à inverser : **aucune migration SQLite n'est proposée** (le corpus est calculé à la lecture). Si la mesure
  impose de le matérialiser, ce sera une migration nouvelle, une montée de version produit et un guide UPGRADE
  (DATA-0184) : décision du mainteneur, hors de ce changement.
- Contrats : aucune ligne de manifeste ni d'OpenAPI ne change ; la description de `find_requirements` est à ajuster.
- Résultats : une recherche rend un sur-ensemble de ce qu'elle rendait.
- ADR : non concerné tant qu'aucun format persisté ne change.

## Questions ouvertes

- **Coût** (mainteneur, après mesure) : la lecture des scénarios à chaque recherche tient-elle le budget M19 de la page
  profonde ? Sinon : matérialiser le corpus à la publication (migration) ou renoncer aux scénarios.
- **Champ d'application** (mainteneur) : le repli des diacritiques doit-il valoir aussi pour le filtre `contains` du DSL
  de requête (`QUERY_PLATFORM.md`) ? Non traité ici.
