# Proposition : relayer le délai d'un refus du serveur local

## Why

Le serveur local refuse une requête restée sans travailleur par `429 LOCAL_SERVER_BUSY` et `Retry-After`. La façade distante
relaie le statut et le corps, mais pas `Retry-After` : le client distant ne sait pas quand réessayer. Les notes de version
1.2.1 disent pourtant ce refus relayé tel quel.

## What Changes

- La façade recopie `Retry-After` quand la réponse du serveur local en porte un.

## Type et parties touchées

Type : fonctionnel (correction). Partie : API HTTP locale et distante.

## Capabilities

### New Capabilities

### Modified Capabilities
- `local-admission-control` : le refus reçu par le client distant porte le délai donné par le serveur local.

## Périmètre et exclusions

**Inclus :** l'en-tête relayé, son test, la page durable et la note de version 1.2.2.

**Exclus :** les refus que la façade rend elle-même (`TOO_MANY_REQUESTS`, `RESPONSE_BUDGET_EXHAUSTED`), sans `Retry-After` ;
la valeur du délai ; la déclaration du `429` dans les documents OpenAPI.

## Acteurs et surfaces concernés

Client HTTP distant. Le client local reçoit déjà l'en-tête.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| la façade perd l'en-tête | existant vérifié | `RemoteRequestWaitsForALocalWorkerTest`, rouge avant le correctif |
| le refus est relayé tel quel | exigence | `RELEASE_NOTES_1.2.1.md` |
| corriger le relais | décision | mainteneur, 2026-12-24 |

## Impact

`morpheus-api` seulement. Ni route, ni OpenAPI, ni manifeste des surfaces, ni ADR ne change.

## Questions ouvertes

Aucune.
