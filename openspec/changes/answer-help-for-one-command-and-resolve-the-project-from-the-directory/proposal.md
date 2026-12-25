# Proposition : répondre à l'aide d'une commande et résoudre le projet depuis le répertoire

## Why

Les deux premiers gestes d'un utilisateur de la CLI échouent ou coûtent trop. Relevé du 25 décembre 2026 (jar 1.2.4 et
installation 1.2.2) : `morpheus sync --help` sort en erreur d'usage, `MORPHEUS error [2]: unknown option: --help`, parce que
`CliCommandPaths` ne reconnaît `--help` que comme premier mot et que `CommandOptions#parse` refuse toute option non
déclarée ; `morpheus help sync` imprime l'aide entière, 9 866 caractères, la même que `morpheus help`. Ensuite, chaque
commande exige `--project <UUID>` : `morpheus requirements find --query x` lancé depuis le dépôt répond
`--project is required`, alors que la base sait quel projet a ce répertoire pour racine (`ProjectStoreEntry#rootLocator`).
L'utilisateur recopie un UUID à chaque commande.

## What Changes

- `morpheus help <commande>` imprime les seules lignes d'usage de cette commande.
- `morpheus <commande> --help` (et `-h`) répond comme `morpheus help <commande>` au lieu d'une erreur d'usage.
- L'aide générale gagne une ligne d'usage pour `help <commande>` ; sa transcription enregistrée est mise à jour.
- Quand `--project` est absent, une commande de lecture à portée de projet, et `sync`, résolvent le projet enregistré dont
  la racine contient le répertoire courant ; sinon elles refusent en disant pourquoi.
- Les commandes d'écriture à révision attendue gardent `--project` obligatoire.

## Type et parties touchées

Type : fonctionnel. Parties : CLI et câblage ; Gates et preuves.

## Capabilities

### New Capabilities
- `cli-command-help` : ce que la CLI répond quand on lui demande l'aide d'une commande.
- `cli-project-resolution` : comment une commande détermine son projet quand `--project` est absent, et quand elle refuse.

### Modified Capabilities

Aucune exigence existante ne change de texte. `adapter-capability-decomposition` › The embedded help of the CLI SHALL be
written by the help branch alone reste vraie : l'aide d'une commande est écrite par la même classe ; seule sa
transcription de référence gagne une ligne.

## Périmètre et exclusions

**Inclus :** les commandes servies par la CLI et déclarées dans `CliCommandPaths`.

**Exclus :**
- MCP et HTTP : ils n'ont pas de répertoire courant. `list_projects` (changement
  `let-an-mcp-client-list-projects-and-synchronize-one`) et `GET /api/v1/projects` y tiennent ce rôle. L'écart est voulu.
- Les commandes qui acceptent `(--project ID | --portfolio ID)` : la portée reste explicite.
- Un nom ou alias de projet : il demanderait une colonne (migration SQLite). À décider à part.
- La réorganisation de l'aide générale par usage plutôt que par jalon : changement documentaire distinct.
- `reason help`, que `MorpheusReasoningCli` sert lui-même : écart signalé dans `design.md`, non traité ici.

## Acteurs et surfaces concernés

Utilisateur de la CLI ; scripts (inchangés tant qu'ils passent `--project`).

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| `--help` après une commande est refusé | existant vérifié | `morpheus sync --help`, code 2, 25/12/2026 ; `CommandOptions#parse` |
| `--help`, `-h` ne valent `help` que comme mot de commande | existant vérifié | `CliCommandPaths`, table `FORMS_OF_A_COMMAND` |
| `help sync` imprime l'aide entière | existant vérifié | `MorpheusCli#dispatch` : `help` appelle `printHelp` sans lire la suite |
| Chaque chemin déclaré figure dans une ligne d'usage | exigence | `public-surface-convergence` › The embedded help SHALL document every declared command path |
| L'aide générale est comparée à l'octet à une transcription | exigence | `adapter-capability-decomposition` › The embedded help of the CLI SHALL be written by the help branch alone |
| Un projet garde sa racine | existant vérifié | `ProjectStoreEntry(id, rootLocator, providerId)` |
| La résolution implicite vaut pour les lectures et `sync`, pas pour les écritures à révision attendue | proposition à valider | ce changement, question ouverte |
| Plusieurs projets candidats : refus, jamais de choix | décision | invariant « pas de résolution silencieuse d'un conflit » |

## Impact

- `morpheus-cli` : `CliCommandPaths`, `MorpheusCli`, un résolveur partagé dans `com.morpheus.cli.command`, les classes de
  capacité qui lisent `--project`.
- Tests : `CliCommandTranscriptTest` (transcription `help`, nouvelles transcriptions), `MorpheusCliTest`, les gates de
  `cli-argument-base` et de `public-surface-convergence`.
- Contrats : `contracts/public-surfaces.tsv` inchangé (aucun chemin de commande nouveau hors forme d'aide) ;
  `docs/user/CLI.md` et `docs/user/QUICKSTART.md` à mettre à jour.
- ADR : non concerné (aucun format persisté, aucun contrat rompu : ce qui était refusé devient accepté).

## Questions ouvertes

- **`sync` implicite** (mainteneur) : `sync` écrit. Proposé : oui, il ne publie que depuis le répertoire où l'on se
  trouve. Alternative : lectures seules.
- **Aide d'une commande** (mainteneur) : lignes d'usage seules, comme proposé, ou aussi les lignes explicatives de la
  section de l'aide générale qui la contient ?
