# Proposition : ranger l'aide embarquée par usage

## Why

L'aide de la CLI est rangée dans l'ordre où MORPHEUS a été construit, pas dans celui où on s'en sert. Relevé du
25 décembre 2026 (`morpheus help`, 9 866 caractères) : ses sections s'intitulent « Team / remote server (M26, opt-in) »,
« Policy packs / governance automation (M25) », « Query DSL / saved views / reporting (M24) », « Portfolio intelligence
(M23) », « Provider plugins (M22, explicit only) », « Product integrity (M21) », « Multi-provider composition (M18) ». Un
numéro de jalon ne dit rien à un utilisateur, et l'administration du serveur distant précède les requêtes. Le texte est
écrit par une seule classe (`MorpheusCli#printHelp` et `MODES_AND_FAMILIES`) et comparé à l'octet à une transcription : le
réordonner est un changement borné.

## What Changes

- Les titres de section de l'aide ne portent plus d'identifiant de jalon.
- Les sections suivent un ordre d'usage déclaré : premiers pas, lecture, analyse, gouvernance, intégrations, serveurs.
- Aucune ligne d'usage n'est ajoutée, retirée ni modifiée ; seuls les titres et l'ordre changent.
- La transcription `help` est mise à jour une fois.

## Type et parties touchées

Type : fonctionnel (sortie de la commande `help`). Parties : CLI et câblage ; Gates et preuves.

## Capabilities

### New Capabilities
- `cli-help-organization` : l'ordre et les titres des sections de l'aide embarquée.

### Modified Capabilities

Aucune. `adapter-capability-decomposition` › The embedded help of the CLI SHALL be written by the help branch alone et
`public-surface-convergence` › The embedded help SHALL document every declared command path restent vraies.

## Périmètre et exclusions

**Inclus :** titres et ordre des sections. **Exclus :** le contenu des lignes d'usage ; l'aide par commande
(`answer-help-for-one-command-and-resolve-the-project-from-the-directory`) ; `docs/user/CLI.md`, dont l'ordre peut suivre
dans la même tâche sans exigence propre.

## Acteurs et surfaces concernés

Utilisateur de la CLI.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Sept titres de section portent un identifiant de jalon | existant vérifié | sortie de `morpheus help`, 25/12/2026 |
| L'aide est écrite par une seule classe | exigence | `adapter-capability-decomposition` › The embedded help of the CLI SHALL be written by the help branch alone |
| L'ordre d'usage proposé | proposition à valider | `design.md`, D1 |

## Impact

`morpheus-cli` (`MorpheusCli`), transcription `help`, un gate. ADR : non concerné.

## Questions ouvertes

Aucune : les réponses sont dans `design.md`, rubrique Questions ouvertes.
