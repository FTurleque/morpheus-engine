# Proposition : resserrer les permissions d'agent partagées

## Why

`.claude/settings.json` est versionné : tout contributeur qui accorde sa confiance au dossier reçoit ses autorisations.

- Trois autorisations portent un joker avant le nom du script (AUD-SEC-30). `Bash(powershell * scripts/*.ps1*)` approuve sans question
  `powershell -Command "<n'importe quoi>" scripts/x.ps1`, et `Bash(bash scripts/*.sh *)` approuve `bash scripts/../<autre>/x.sh`. Un agent
  trompé par un contenu lu peut donc lancer du code arbitraire sans confirmation.

## What Changes

- Chaque autorisation nomme un script exact ; le seul joker admis est le dernier mot, pour les arguments.
- Un test de cohérence refuse un joker ailleurs qu'en fin de règle et un script absent.
- `.github/AI_GOVERNANCE.md` dit ce que ces règles ne ferment
  pas : `Bash(./mvnw *)` approuve toujours tout but Maven.
- **BREAKING** (poste de développement) : une commande qui
  n'est pas écrite sous la forme autorisée demande une confirmation.

## Type et parties touchées

Type : technique (sécurité de l'outillage).
Parties : Gates et preuves ; Distribution et CI, seulement pour la configuration d'agent du dépôt. Aucune partie du produit.

## Capabilities

### New Capabilities
- `agent-configuration-trust` : ce que la configuration d'agent partagée peut approuver sans question. Aucune capacité n'en parle ; `repository-credential-hygiene` porte sur les fichiers de secrets.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** `permissions.allow` de `.claude/settings.json`, le test, la page de gouvernance.

**Exclus :**
- `.claude/settings.local.json`, non versionné ; son contenu est l'affaire de chaque poste (voir les écarts dans `design.md`) ;
- les règles `deny` et les hooks, qui ne changent pas ;
- le retrait de `Bash(./mvnw *)` : le dépôt demande à l'agent de lancer Maven sans interruption ;
- les plugins installés dans le profil d'un utilisateur ;
- les marketplaces : `pin-the-agent-marketplaces-to-a-read-commit`.

## Acteurs et surfaces concernés

Le contributeur et son agent ; l'auteur d'un contenu lu par l'agent, non fiable. Aucune surface
publique du produit.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Trois autorisations avec un joker avant le nom du script | existant vérifié | `.claude/settings.json`, `permissions.allow` |
| Un joker vaut n'importe quel texte, options comprises | existant vérifié | documentation de Claude Code, « Permissions » (Wildcard patterns), lue le 2026-12-27 |
| Une commande composée n'est approuvée que si chaque partie l'est | existant vérifié | même documentation, « Compound commands » |
| Le hook `pre-bash.ps1` ne compense pas | existant vérifié | son en-tête : fail-open |
| Les formes de commande à garder | proposition | commandes écrites dans `AGENTS.md`, `.claude/rules/tooling.md` et la skill `live-numbers` |

## Impact

- `.claude/settings.json`, un test de `morpheus-architecture-tests`, `.github/AI_GOVERNANCE.md`, `.claude/rules/security.md`,
  `.claude/rules/tooling.md`, `CONTRIBUTING.md`.
- Aucun code de production, aucun contrat, aucune migration. Aucun ADR : le choix est réversible en une ligne et n'engage aucune frontière.
- Fichier de gouvernance : à justifier dans la description de la pull request.

## Questions ouvertes

Aucune.
