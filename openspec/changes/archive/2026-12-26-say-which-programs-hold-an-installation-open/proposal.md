# Proposition : dire quels programmes tiennent une installation ouverte

## Why

Une mise à jour de 1.2.2 vers 1.2.4 a été refusée deux fois sur le poste du mainteneur, le 25 décembre 2026.
`%LOCALAPPDATA%\MORPHEUS\install.log` porte « could not replace …\app within 30 s » et « Accès refusé ». Seize processus
`morpheus.exe` tournaient depuis le répertoire d'installation : huit serveurs `mcp --stdio`, chacun avec sa JVM, tous lancés
par l'application Claude. Un client IA configuré par MORPHEUS lui-même garde son serveur ouvert tant qu'il tourne : la mise à
jour en place est donc refusée chez tout utilisateur qui emploie l'intégration MCP, c'est-à-dire l'usage nominal. L'installeur
attend 30 secondes, puis affiche un message générique : il ne nomme aucun programme et ne propose rien. L'installation
précédente est restée intacte : le moteur transactionnel a tenu.

## What Changes

- Avant de toucher un fichier, l'installeur relève les programmes lancés depuis le répertoire d'installation et les nomme,
  avec le programme qui les a lancés.
- L'utilisateur choisit : réessayer après les avoir fermés lui-même, laisser l'installeur fermer ces seuls programmes, ou
  annuler.
- Le moteur met de côté le lanceur `morpheus.exe` en premier, pour qu'un client IA ne puisse pas rouvrir un serveur pendant
  le remplacement.
- Un refus nomme les programmes, dans le message et dans `install.log`. Une installation silencieuse ne ferme rien.

## Type et parties touchées

Type : fonctionnel. Parties : Distribution et CI ; Gates et preuves.

## Capabilities

### New Capabilities
- `installer-held-program-recovery` : ce que l'installeur Windows fait quand un programme lancé depuis MORPHEUS tient ses
  fichiers ouverts.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** `distribution/windows/MORPHEUS.iss`, `distribution/windows/update-installation.ps1`, leurs scénarios.

**Exclus :**
- Fermer le client IA lui-même, un terminal ou tout programme situé hors du répertoire d'installation : l'installeur ne
  ferme que ce qu'il remplace.
- La désinstallation : elle rencontre la même situation ; à traiter à part, son moteur est celui d'Inno Setup.
- Un fichier tenu par un programme étranger (antivirus, éditeur) : l'attente bornée et le message de refus existants valent.
- La mise à jour sans arrêt et l'archive portable.

## Acteurs et surfaces concernés

Utilisateur Windows de l'installeur ; déploiement silencieux. Ni CLI, ni MCP, ni HTTP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Deux mises à jour refusées, « Accès refusé » sur `app` | existant vérifié | `install.log` du poste du mainteneur, 25/12/2026 |
| Seize processus `morpheus.exe`, enfants de l'application Claude | existant vérifié | liste des processus du poste, 25/12/2026 |
| L'installation précédente reste intacte | existant vérifié | version en place relue ; `scripts/verify-windows-transactional-upgrade.ps1`, scénario 10 |
| L'attente est de 30 secondes par passe | existant vérifié | `update-installation.ps1`, `$ReleaseWaitSeconds` |
| Le message ne nomme aucun programme | existant vérifié | `MORPHEUS.iss`, `PrepareToInstall` |
| Un client IA peut relancer un serveur aussitôt fermé | risque | comportement propre à chaque client ; d'où la mise de côté du lanceur en premier |
| L'installeur ne ferme un programme qu'après un choix explicite | décision | un serveur peut répondre à un client au moment où il est fermé |

## Impact

`distribution/windows/`, `scripts/verify-windows-transactional-upgrade.ps1`, `scripts/verify-windows-setup-mcp-smoke.ps1`,
`McpClientIntegrationArchitectureTest`, `docs/user/INSTALLATION.md`. Correction effective
à la release suivante : l'installeur 1.2.4 publié ne change pas. ADR : non concerné, GEN-0185 (mise à jour en place, sans
élévation, données hors du programme) et GEN-0096 (aucun client modifié sans sélection) restent respectés.

## Questions ouvertes

Aucune : les réponses sont dans `design.md`, rubrique Questions ouvertes.
