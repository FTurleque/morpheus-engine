@../AGENTS.md

# Propre à Claude Code

Les consignes communes sont dans `AGENTS.md`, importé ci-dessus : Claude Code ne le lit pas de lui-même dès qu'un
`CLAUDE.md` existe. Ne rien recopier de l'un dans l'autre (`AiConfigurationLoadingTest`).

## Règles chargées à la demande

Chaque page de `.claude/rules/` porte un en-tête `paths` : elle se charge quand un fichier de son domaine est **lu ou
édité par un outil**, pas quand une commande shell le modifie (`sed -i`, script). Avant un plan, une revue ou une édition
par script, ouvrir la page que nomme la table d'`AGENTS.md`. **Ne jamais importer une règle par `@` ici** : un import
charge la page à chaque session et annule son `paths`.

## Skills — procédures

`.claude/skills/<nom>/SKILL.md` dit *comment faire*, une règle dit *ce qui est interdit* ; une skill ne duplique pas une
règle. `live-numbers` (relire tout chiffre périssable), `coverage-ratchet` (relever un ratchet ou un plafond),
`enforcement-choice` (règle ArchUnit ou assertion textuelle), `public-capability` (livrer une surface publique),
`milestone-quadruplet` (les quatre artefacts d'un milestone).

## Garde-fous (hooks)

`.claude/hooks/pre-bash.ps1` et `post-edit.ps1` avertissent ou bloquent des opérations risquées. Ils sont **fail-open sur
un bug interne** : un hook qui bloque une commande anodine est un bug à corriger, pas une règle à contourner ; un hook
muet ne se signale pas de lui-même, donc il se teste après édition (`rules/tooling.md`).

`.claude/settings.local.json` n'est **pas versionné** : il porte les permissions propres à une machine. Une permission
dont tout contributeur a besoin va dans `settings.json`. Ce qui est chargé, par quoi et pourquoi :
`.github/AI_GOVERNANCE.md`.
