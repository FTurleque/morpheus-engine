# Proposition : tenir l'aide d'une commande égale à ses options

## Why

`morpheus help policy audit` ne montre que `--id`, alors que la commande accepte `--offset` et `--limit` et ne rend
qu'une page par défaut (AUD-DOC-07). Un utilisateur qui se fie à l'aide croit lire tout le journal. Le guide affirme pourtant
que `morpheus help <commande>` donne les options exactes. La garde existante lance chaque commande documentée mais laisse de
côté les options entre crochets ; elle ne voit ni une option absente de l'aide, ni une option facultative que la commande
refuserait. Le guide de la CLI dit aussi que les options globales doivent précéder la commande, ce que l'analyseur
n'exige pas.

## What Changes

- L'aide de `policy audit` porte `[--offset N] [--limit N]`.
- Le build refuse une option acceptée que sa ligne d'usage ne porte pas, et une option facultative documentée que la
  commande refuse.
- `docs/user/CLI.md` dit où une option globale s'écrit réellement.
- L'ADR-0186 cite toutes les formes de demande d'aide en vigueur, sans que sa décision change.

## Type et parties touchées

Type : fonctionnel (texte d'aide), documentaire, avec un gate. Parties : CLI et câblage ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `cli-command-help` : ajout des exigences « Une option acceptée par une commande figure sur sa ligne d'usage » et « Une option facultative d'une ligne d'usage est acceptée par sa commande ».

## Périmètre et exclusions

**Inclus :** l'aide embarquée (générale et `reason help`), la garde, `docs/user/CLI.md`, une clarification de l'ADR-0186.

**Exclus :**

- Les options elles-mêmes : aucune n'est ajoutée, retirée ni renommée.
- La pagination par défaut de `policy audit`, inchangée.
- L'existence d'une ligne par commande, tenue par `public-surface-convergence`.
- Les codes de sortie 3 et 4, portés par un autre lot de l'audit.

## Acteurs et surfaces concernés

Utilisateur de la CLI. Surface : CLI seulement. MCP publie le schéma de ses outils et HTTP son contrat OpenAPI, tenus par d'autres gardes ; ils ne lisent pas cette aide.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| L'aide de `policy audit` ne porte que `--id` | existant vérifié | `MorpheusCli`, transcriptions `help.txt` et `help-policy.txt` |
| La commande accepte `id`, `offset` et `limit` | existant vérifié | `MorpheusPolicyCli`, table `ACTION_OPTIONS` ; `MorpheusPolicyAuditPagingCliTest` |
| La garde ne passe jamais une option entre crochets | existant vérifié | Javadoc de `MorpheusHelpInvocationsParseTest` ; ADR-0186, compromis |
| Une option globale est lue à toute position, hors lanceurs | existant vérifié | `GlobalArgs#parse` |
| Contrôler l'écart en lançant la commande | proposition | `design.md`, D1 |

## Impact

`MorpheusCli` (une ligne de texte), `MorpheusHelpInvocationsParseTest`, deux transcriptions, `docs/user/CLI.md`, ADR-0186, la page durable. Aucune rupture : l'aide gagne deux options facultatives. Aucune migration, aucun nouvel ADR.

## Questions ouvertes

Aucune.
