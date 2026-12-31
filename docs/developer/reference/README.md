# Contrats et références

Index du dossier. Les fichiers `.yaml` et `contracts/public-surfaces.tsv` sont les sources lues par les tests ; les pages Markdown les expliquent.

## Surfaces publiques

- [`contracts/public-surfaces.tsv`](../../../contracts/public-surfaces.tsv) — pour chaque capacité : la commande CLI, l'outil MCP et la route HTTP, ou l'absence déclarée
- [Surfaces publiques](PUBLIC_SURFACES.md) — comment lire ce manifeste, et la raison des absences

## OpenAPI

| Contrat | Ce qu'il décrit | Page associée |
|---|---|---|
| [`morpheus-v1.yaml`](openapi/morpheus-v1.yaml) | l'API locale `/api/v1` : projets, exigences, changements, composition, intégrations | [API](../API.md) |
| [`morpheus-v1-portfolio-m23.yaml`](openapi/morpheus-v1-portfolio-m23.yaml) | les portfolios | [Portfolio Intelligence](../PORTFOLIO_INTELLIGENCE.md) |
| [`morpheus-v1-query-m24.yaml`](openapi/morpheus-v1-query-m24.yaml) | les requêtes, les vues enregistrées et les exports | [Query Platform](../QUERY_PLATFORM.md) |
| [`morpheus-v1-policy-m25.yaml`](openapi/morpheus-v1-policy-m25.yaml) | les Policy Packs | [Policy Platform](../POLICY_PLATFORM.md) |
| [`morpheus-v1-remote-m26.yaml`](openapi/morpheus-v1-remote-m26.yaml) | ce que le serveur distant ajoute ou durcit | [Remote Server Platform](../REMOTE_SERVER_PLATFORM.md) |
| [`morpheus-v1-reasoning-m27.yaml`](openapi/morpheus-v1-reasoning-m27.yaml) | l'analyse assistée | [Assisted Reasoning](../ASSISTED_REASONING.md) |

Chaque contrat porte sa version dans `info.version`.

## Contrats de ports

- [Ports courants de l'application](contracts/CURRENT_PORTS.md) — chaque port, son rôle, ses implémentations

## Modèle de domaine

- [Modèle de domaine courant](domain/CURRENT_MODEL.md) — les types par paquet et leurs états

## Cadrage C0 (historique)

Ébauches du cadrage initial : elles nomment des types et des opérations que le code ne porte pas, et ne servent pas de
référence pour programmer.

- [Provider de spécifications](contracts/SPECIFICATION_PROVIDER.md)
- [Knowledge store](contracts/SPECIFICATION_KNOWLEDGE_STORE.md)
- [Modèle](domain/MODEL.md)
- [Cycle de vie d'un changement](domain/CHANGE_LIFECYCLE.md)

Voir aussi : [référence CLI](../../user/CLI.md), [serveur MCP](../MCP.md), [architecture du code](../ARCHITECTURE.md), [registre des ADR](../../architecture/adr/README.md).
