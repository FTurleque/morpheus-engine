# Proposition : ordonner les résultats d'une recherche d'exigences par pertinence

## Why

Une recherche d'exigences rend ses résultats dans l'ordre des identités. `RequirementQueryService#findPublished` demande
toujours `RequirementPageOrder.REQUIREMENT_ID`, et `RequirementPageOrder` ne connaît que deux clés d'identité. Relevé du
25 décembre 2026 sur le dépôt MORPHEUS (jar 1.2.4) : `refuse` rend 88 exigences, et la première est « The packages of a
transport adapter SHALL form no cycle », qui ne porte le mot que dans son corps. Une exigence dont le titre contient tous
les termes n'est pas mieux placée qu'une autre. Un assistant lit la première page, cinquante résultats par défaut en MCP ;
quand la bonne exigence est au-delà, il ne la voit pas.

## What Changes

- Une recherche qui porte au moins un terme rend ses résultats par rang de pertinence, puis par l'ordre d'identité actuel.
- Le rang est déterministe et se lit du texte : tous les termes dans le titre ou la clé, puis dans l'énoncé, puis ailleurs
  dans le corpus.
- Une lecture sans terme garde l'ordre actuel.
- Parité des deux stores ; aucun paramètre ajouté.

## Type et parties touchées

Type : fonctionnel. Parties : Requêtes et analyse ; Socle applicatif (port de store) ; Persistance.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `requirement-page-reads` : ajout d'une exigence sur l'ordre d'une recherche avec termes. L'exigence « The order of a
  requirement page SHALL be declared and total » reste vraie et inchangée : le nouvel ordre est déclaré et total.

## Périmètre et exclusions

**Inclus :** ordre des recherches avec termes sur la CLI, MCP et HTTP.

**Exclus :**
- Tout score numérique, fréquence de terme ou pondération : trois rangs lisibles, pas un classement statistique.
- Le rang « ailleurs dans le corpus » n'a de contenu qu'une fois les scénarios cherchés
  (`find-requirements-through-scenarios-and-without-accents`) ; sans lui, deux rangs.
- L'ordre des autres lectures paginées.

## Acteurs et surfaces concernés

Utilisateur de la CLI, client MCP, client HTTP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| L'ordre d'une recherche est celui des identités | existant vérifié | `RequirementQueryService#findPublished` ; `RequirementPageOrder` |
| `refuse` : 88 résultats, le premier sans le mot dans son titre | existant vérifié | `requirements find --query refuse`, jar 1.2.4, 25/12/2026 |
| Un ordre de page est déclaré et total | exigence | `requirement-page-reads` › The order of a requirement page SHALL be declared and total |
| La limite par défaut d'une page MCP | existant vérifié | `MorpheusMcpToolCatalog.DEFAULT_LIMIT` |
| Trois rangs, sans score | proposition à valider | ce changement |
| L'ordre des pages d'un client existant change | décision assumée | **BREAKING** pour qui pagine une recherche à cheval sur la mise à niveau |

## Impact

- `morpheus-application` (`RequirementPageOrder`, `RequirementPageCriteria`, `RequirementQueryService`),
  `morpheus-store-sqlite`, `morpheus-store-memory`.
- Contrats : aucun schéma ; descriptions de `find_requirements` et du paramètre `query` ; notes de version.
- Coût : le rang se calcule par ligne candidate ; budget M19 de la page profonde à rejouer.
- ADR : non concerné.

## Questions ouvertes

- **Coût** (mainteneur, après mesure) : trier par rang oblige à évaluer toutes les lignes candidates avant de couper la
  page. Tenable dans le budget existant ?
