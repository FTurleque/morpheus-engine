# Proposition : fixer chaque marketplace d'agent à un commit relu

## Why

`.claude/settings.json` est versionné : tout contributeur qui accorde sa confiance au dossier reçoit ses plugins.

- Les deux marketplaces de plugins suivent une branche mobile (AUD-SEC-31), alors que le dépôt exige un SHA complet pour chaque action
  GitHub. Les hooks et agents d'un plugin s'exécutent sous le compte du contributeur.

## What Changes

- Chaque marketplace porte `ref`, le SHA complet d'un commit relu, en commençant par `archgate`, seul tiers.
- L'activation de `openspec@ai-toolkit-registry` est retirée : ce marketplace ne publie aucun plugin de ce nom.
- Un test de cohérence refuse un marketplace sans SHA et un plugin sans
  marketplace déclaré.
- `.github/AI_GOVERNANCE.md` dit la version minimale de Claude Code, la procédure de relecture d'un SHA.
- **BREAKING** (poste de développement) : une version de Claude Code antérieure à 2.1.324 ne charge plus ces marketplaces.

## Type et parties touchées

Type : technique (sécurité de l'outillage).
Parties : Gates et preuves ; Distribution et CI, seulement pour la configuration d'agent du dépôt. Aucune partie du produit.

## Capabilities

### New Capabilities
- `agent-configuration-trust` : quel code tiers la configuration d'agent partagée fait installer. Aucune capacité n'en parle ; `repository-credential-hygiene` porte sur les fichiers de secrets.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** `extraKnownMarketplaces`, `enabledPlugins` de `.claude/settings.json`, le test, la page de gouvernance.

**Exclus :**
- `.claude/settings.local.json`, non versionné ; son contenu est l'affaire de chaque poste (voir les écarts dans `design.md`) ;
- les règles `deny` et les hooks, qui ne changent pas ;
- les autorisations : `narrow-the-shared-agent-permissions` ;
- les plugins installés dans le profil d'un utilisateur.

## Acteurs et surfaces concernés

Le contributeur et son agent ; l'auteur d'un contenu lu par l'agent, non fiable ; le propriétaire d'un marketplace. Aucune surface
publique du produit.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Un SHA complet dans `ref` fixe le marketplace, à partir de 2.1.324 ; les versions antérieures ne le chargent pas | existant vérifié | documentation de Claude Code, « Marketplace reference », lue le 2026-12-27 |
| Les plugins activés ont une source relative au marketplace | existant vérifié | `marketplace.json` de chaque dépôt, lu le 2026-12-27 |

## Impact

- `.claude/settings.json`, un test de `morpheus-architecture-tests`, `.github/AI_GOVERNANCE.md`, `.claude/rules/security.md`,
  `CONTRIBUTING.md` (version de Claude Code).
- Aucun code de production, aucun contrat, aucune migration. Aucun ADR : le choix est réversible en une ligne et n'engage aucune frontière.
- Fichier de gouvernance : à justifier dans la description de la pull request.

## Questions ouvertes

Aucune. La relecture du code de chaque marketplace au SHA retenu est une tâche, à faire par une personne.
