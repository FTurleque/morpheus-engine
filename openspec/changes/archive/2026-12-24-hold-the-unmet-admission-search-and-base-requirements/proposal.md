# Proposition : tenir ou corriger quatre exigences que le code ne respecte pas

## Why

Les pages durables relevées le 2026-12-24 nomment quatre exigences que le code ne tient pas. Une recherche HTTP ou MCP trop
longue ouvre la base avant d'être refusée (`requirement-page-reads`, R8). `validate-r3` échoue sur l'erreur de Git quand
`origin/main` manque, sans repli sur `main` (`single-integration-branch`, R5). `local-admission-control` demande que
`readiness` soit admise à part et que le plafond local suive celui de la façade : ADR-0159, accepté, décide l'inverse.

## What Changes

- HTTP et MCP construisent la recherche d'exigences avant d'ouvrir leur runtime : une recherche au-delà de la borne n'ouvre
  aucune connexion.
- `scripts/validate-r3.sh` et `scripts/validate-r3.ps1` cherchent la base demandée, se replient sur `main` et refusent en
  nommant les deux quand aucune n'existe.
- La spec `local-admission-control` énonce la décision d'ADR-0159 : seules les routes qui n'ont pas besoin de la base sont
  servies hors de la file, et le plafond local suit la base. Aucun comportement du serveur ne change.

## Type et parties touchées

Type : fonctionnel (refus plus tôt), outillage (`validate-r3`) et documentaire (admission). Parties : API HTTP locale et
distante, Serveur MCP, Gates et preuves.

## Capabilities

### New Capabilities

### Modified Capabilities
- `local-admission-control` : l'exigence sur les sondes est renommée et dit que `readiness` attend un travailleur ;
  l'exigence d'un plafond local égal à celui de la façade est retirée et remplacée par celle d'ADR-0159.

## Périmètre et exclusions

**Inclus :** les quatre exigences ci-dessus, leurs tests et leurs pages durables.

**Exclus :** le nombre de travailleurs, la durée d'attente et le plafond de la façade ; l'ordre de lecture des autres
arguments MCP ; `Retry-After`, que la façade ne relaie pas (écart consigné dans la page durable).

## Acteurs et surfaces concernés

Client HTTP local et distant, client MCP, sonde de supervision, mainteneur qui lance `validate-r3`. La CLI contrôle la
recherche avant d'ouvrir la base : elle ne change pas.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| une recherche refusée ouvre une connexion | existant vérifié | `MorpheusRequirementSearchBoundIntegrationTest`, rouge avant le correctif |
| le plafond local suit la base, pas la façade | décision | ADR-0159, point 4 |
| corriger la spec de l'admission et non le code | décision | mainteneur, 2026-12-24 |
| une lecture distante prend un créneau de réponse avant d'être relayée | existant vérifié | `MorpheusRemoteProxyTransport.forward` |

## Impact

`morpheus-api`, `morpheus-mcp`, `scripts/validate-r3.*`, `scripts/tests/`. Ni `contracts/public-surfaces.tsv`, ni OpenAPI, ni
schéma SQLite, ni ADR ne changent. Un projet inconnu interrogé avec une recherche trop longue reçoit le refus de la recherche
(`400`) et non `404`, comme par la CLI.

## Questions ouvertes

Aucune.
