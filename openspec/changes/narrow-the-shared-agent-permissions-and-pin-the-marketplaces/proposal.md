# Proposition : resserrer les permissions d'agent partagées et épingler les marketplaces

## Why

`.claude/settings.json` est versionné : tout contributeur qui accorde sa confiance au dossier reçoit ses autorisations et ses plugins.

- Trois autorisations portent un joker avant le nom du script (AUD-SEC-30). `Bash(powershell * scripts/*.ps1*)` approuve sans question
  `powershell -Command "<n'importe quoi>" scripts/x.ps1`, et `Bash(bash scripts/*.sh *)` approuve `bash scripts/../<autre>/x.sh`. Un agent
  trompé par un contenu lu peut donc lancer du code arbitraire sans confirmation.
- Les deux marketplaces de plugins suivent une branche mobile (AUD-SEC-31), alors que le dépôt exige un SHA complet pour chaque action
  GitHub. Les hooks et agents d'un plugin s'exécutent sous le compte du contributeur.

## What Changes

- Chaque autorisation nomme un script exact ; le seul joker admis est le dernier mot, pour les arguments.
- Chaque marketplace porte `ref`, le SHA complet d'un commit relu, en commençant par `archgate`, seul tiers.
- L'activation de `openspec@ai-toolkit-registry` est retirée : ce marketplace ne publie aucun plugin de ce nom.
- Un test de cohérence refuse un joker ailleurs qu'en fin de règle, un script absent, un marketplace sans SHA et un plugin sans
  marketplace déclaré.
- `.github/AI_GOVERNANCE.md` dit la version minimale de Claude Code, la procédure de relecture d'un SHA et ce que ces règles ne ferment
  pas : `Bash(./mvnw *)` approuve toujours tout but Maven.
- **BREAKING** (poste de développement) : une version de Claude Code antérieure à 2.1.324 ne charge plus ces marketplaces ; une commande qui
  n'est pas écrite sous la forme autorisée demande une confirmation.

## Type et parties touchées

Type : technique (sécurité de l'outillage).
Parties : Gates et preuves ; Distribution et CI, seulement pour la configuration d'agent du dépôt. Aucune partie du produit.

## Capabilities

### New Capabilities
- `agent-configuration-trust` : ce que la configuration d'agent partagée peut approuver sans question, et quel code tiers elle fait
  installer. Aucune capacité n'en parle ; `repository-credential-hygiene` porte sur les fichiers de secrets.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** `permissions.allow`, `extraKnownMarketplaces`, `enabledPlugins` de `.claude/settings.json`, le test, la page de gouvernance.

**Exclus :**
- `.claude/settings.local.json`, non versionné ; son contenu est l'affaire de chaque poste (voir les écarts dans `design.md`) ;
- les règles `deny` et les hooks, qui ne changent pas ;
- le retrait de `Bash(./mvnw *)` : le dépôt demande à l'agent de lancer Maven sans interruption ;
- les plugins installés dans le profil d'un utilisateur.

## Acteurs et surfaces concernés

Le contributeur et son agent ; l'auteur d'un contenu lu par l'agent, non fiable ; le propriétaire d'un marketplace. Aucune surface
publique du produit.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Trois autorisations avec un joker avant le nom du script | existant vérifié | `.claude/settings.json`, `permissions.allow` |
| Un joker vaut n'importe quel texte, options comprises | existant vérifié | documentation de Claude Code, « Permissions » (Wildcard patterns), lue le 2026-12-27 |
| Une commande composée n'est approuvée que si chaque partie l'est | existant vérifié | même documentation, « Compound commands » |
| Un SHA complet dans `ref` fixe le marketplace, à partir de 2.1.324 ; les versions antérieures ne le chargent pas | existant vérifié | documentation de Claude Code, « Marketplace reference », lue le 2026-12-27 |
| Les plugins activés ont une source relative au marketplace | existant vérifié | `marketplace.json` de chaque dépôt, lu le 2026-12-27 |
| Le hook `pre-bash.ps1` ne compense pas | existant vérifié | son en-tête : fail-open |
| Les formes de commande à garder | proposition | commandes écrites dans `AGENTS.md`, `.claude/rules/tooling.md` et la skill `live-numbers` |

## Impact

- `.claude/settings.json`, un test de `morpheus-architecture-tests`, `.github/AI_GOVERNANCE.md`, `.claude/rules/security.md`,
  `.claude/rules/tooling.md`, `CONTRIBUTING.md` (version de Claude Code).
- Aucun code de production, aucun contrat, aucune migration. Aucun ADR : le choix est réversible en une ligne et n'engage aucune frontière.
- Fichier de gouvernance : à justifier dans la description de la pull request.

## Questions ouvertes

Aucune. La relecture du code de chaque marketplace au SHA retenu est une tâche, à faire par une personne.
