# Proposition : nommer les providers embarqués quand celui du projet ne l'est pas

## Why

Un projet enregistré avec un provider que le lanceur n'embarque pas est refusé par un message qui nomme ce provider, sans dire
lesquels sont disponibles (AUD-DOC-14). Deux pages durables annoncent pourtant « le provider enregistré et ceux qui sont
disponibles ». L'opérateur ne sait pas s'il s'est trompé de lanceur ou si le projet doit être réenregistré. L'enregistrement d'un
projet, lui, donne déjà cette liste.

## What Changes

- Le refus de synchroniser ou d'analyser un tel projet nomme le provider enregistré, puis les providers embarqués.
- Le refus de la capacité `WRITE_CHANGE` pour la même cause donne la même liste.
- Les trois messages, enregistrement compris, partagent une seule mise en texte.
- Codes de sortie, statuts HTTP et types d'exception ne changent pas.

## Type et parties touchées

Type : fonctionnel (texte d'un refus).
Parties : Socle applicatif ; Gouvernance et portefeuille (capacité d'écriture) ; CLI, Serveur MCP et API HTTP, qui relaient.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `project-provider-binding` : une exigence ajoutée. Aucune exigence existante ne change.

## Périmètre et exclusions

**Inclus :** `ProviderNotPackagedException`, `RegisteredProjectWriteCapabilityResolver`, `ProjectRegistration`.

**Exclus :** un code machine pour ce refus ; le réenregistrement d'un projet avec un autre provider ; la liste des plugins externes,
qui ne sont pas embarqués par le lanceur.

## Acteurs et surfaces concernés

| Surface | Cas | Statut, inchangé |
|---|---|---|
| CLI | `sync`, `analyze-change` | `STATE_ERROR` |
| MCP | `sync_project`, `analyze_change` | erreur d'outil |
| HTTP local et distant | `POST …/sync` | `409` |
| Les trois | transition contrôlée | capacité refusée avec sa raison |

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le message ne nomme que le provider enregistré | existant vérifié | `ProviderNotPackagedException` |
| Le même texte est recopié pour `WRITE_CHANGE` | existant vérifié | `RegisteredProjectWriteCapabilityResolver` |
| L'enregistrement liste les providers embarqués, ou `none` | existant vérifié | `ProjectRegistration#packagedProviders` |
| Compléter le message plutôt que corriger les pages | proposition | la page décrit l'aide utile ; l'information est déjà en mémoire |

## Impact

- `morpheus-application` : quatre classes des paquets `provider` et `lifecycle.mutation`.
- Contrats, OpenAPI, base : inchangés. Aucune rupture : le texte d'un message n'est pas un contrat ; son début ne change pas.
- ADR : aucun.
- Documentation : `project-provider-binding.md` ; `mcp-project-bootstrap.md` et `mcp-quality-and-analysis.md` deviennent exactes.

## Questions ouvertes

Aucune.
