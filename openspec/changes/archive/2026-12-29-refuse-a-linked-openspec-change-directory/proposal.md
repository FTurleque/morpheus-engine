# Proposition : refuser un répertoire de changements OpenSpec qui est un lien

## Why

Un dépôt synchronisé peut placer un lien symbolique à `openspec/changes` ou à `openspec/changes/archive`. Le provider OpenSpec suit ce
lien : il énumère un répertoire hors de l'espace de travail, prend chaque sous-dossier pour un changement, puis écrit son nom dans
le refus (AUD-SEC-29). Qui peut pousser un lien apprend ainsi des noms de dossiers de la machine, par la CLI, par MCP et, pour un
message court, par le serveur distant. Aucun contenu n'est lu et rien n'est publié.

Le même parcours a deux défauts voisins, trouvés en vérifiant celui-ci : un lien à `openspec/specs` fait sortir de la lecture une
exception qui porte un chemin absolu, et un lien rompu à `openspec/changes` se lit comme une absence de changements.

## What Changes

- Un répertoire que le provider énumère est d'abord contrôlé par `SafeWorkspaceFileResolver` ; un lien est refusé avant toute
  énumération.
- Le refus est un diagnostic `INVALID_SOURCE` qui nomme le lien, relatif à l'espace de travail ; ni la cible ni son contenu n'y entrent.
- Un dossier de changement qui est lui-même un lien est refusé sous son nom, sans regarder ce que contient sa cible.
- Un lien rompu, ou qui mène à autre chose qu'un répertoire, reçoit le même refus.
- Un document lu (`openspec/config.yaml`, la définition d'un schéma, `proposal.md`, `design.md`, `tasks.md`) atteint par un lien,
  `openspec` compris, est refusé de même avant tout test de son type.
- Aucun espace sans lien ne change de résultat.

## Type et parties touchées

Type : bug (sécurité).
Parties : Providers et plugins ; Ingestion et publication, seulement comme consommateur du statut des catégories.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `openspec-provider-reading` : deux exigences ajoutées, « Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être
  énuméré » et « Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible ».

## Périmètre et exclusions

**Inclus :** `openspec/specs`, `openspec/changes`, `openspec/changes/archive`, chaque dossier de changement et son sous-dossier `specs`,
liens symboliques et jonctions Windows ; `openspec` lui-même et chaque document que le provider lit.

**Exclus :** le scan d'inventaire (`LocalSourceInventoryScanner`), qui ignore les liens par décision (`workspace-boundary-scan-cost`) ;
les autres providers.

## Acteurs et surfaces concernés

L'auteur d'un contenu poussé dans un dépôt synchronisé, non fiable. L'opérateur ou l'agent qui lance `sync`, `sync_project`,
`analyze_change` ou la synchronisation HTTP. Aucune forme de réponse ne change ; le texte du refus change pour ces espaces.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| L'énumération suit un lien | existant vérifié | `OpenSpecWorkspaceListing#changeDirectories` : `Files.isDirectory` et `Files.list` sans `NOFOLLOW_LINKS` |
| Le nom du dossier entre dans le refus | existant vérifié | `OpenSpecChangeMetadataReader#normalizeChange`, `OpenSpec change has no proposal.md: …` ; rejoué par l'audit |
| Le contenu n'est pas lu à travers un lien | existant vérifié | `SafeWorkspaceFileResolver#requireRegularFile` |
| Un lien à `openspec/specs` fait échapper une exception au texte absolu | existant vérifié par lecture | `OpenSpecBoundedTraversal#walk`, non attribuée, relancée par `OpenSpecSpecificationContentReader#requireAttributedToASource` |
| Un lien rompu à `openspec/changes` se lit comme une absence | existant vérifié par lecture | `OpenSpecSpecificationProvider#detectCapabilities` |
| Le type d'un document était testé à travers le lien : la réponse dépendait de la cible, et un `design.md` ou un `tasks.md` lié à une cible absente était publié sans rien dire | constat de la relecture du 2026-12-29 | `OpenSpecChangeMetadataReader`, `OpenSpecSpecificationProvider#probe` : `Files.isRegularFile` et `Files.exists` sans `NOFOLLOW_LINKS` |
| Refuser plutôt qu'ignorer un dossier de changement lié | proposition | un changement ignoré en silence manquerait au snapshot publié |

## Impact

- `morpheus-provider-openspec` : `OpenSpecWorkspaceListing`, `OpenSpecSpecificationContentReader`, `OpenSpecSpecificationProvider`,
  et les deux lecteurs qui appellent l'énumération.
- Aucun contrat public, aucune persistance, aucune migration. ADR-0157 est appliqué, pas modifié : l'énumération passe par une classe
  de son périmètre.
- Documentation : `docs/developer/specifications/openspec-provider-reading.md`, `docs/developer/OPENSPEC_PROVIDER.md`.

## Questions ouvertes

Aucune.
