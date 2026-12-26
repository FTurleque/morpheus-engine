# Tâches : répondre à l'aide d'une commande et résoudre le projet depuis le répertoire

## 1. Décisions préalables

- [x] 1.1 Relire les réponses du mainteneur (`sync` implicite, contenu de l'aide) — vérification : `design.md`, Questions ouvertes

## 2. Aide d'une commande

- [x] 2.1 Écrire les transcriptions `help-sync` et `help-policy` et les tests de refus (`help frobnicate`, `--json help sync`) — exigences : `cli-command-help` › L'aide d'une commande n'imprime que ses lignes d'usage ; L'aide d'une commande inconnue est refusée ; vérification : tests à écrire dans `CliCommandTranscriptTest` et `MorpheusCliTest`, rouges avant 2.2
- [x] 2.2 Faire lire par la branche de l'aide de `MorpheusCli` les mots qui suivent `help`, et filtrer ses lignes d'usage — vérification : 2.1 passe ; le gate « l'aide est écrite par la branche de l'aide seule » reste vert
- [x] 2.3 Écrire les tests de `sync --help`, `lifecycle apply --project abc --help` et `--db` sans valeur — exigence : `cli-command-help` › `--help` après une commande répond par l'aide de cette commande ; vérification : tests à écrire, rouges avant 2.4
- [x] 2.4 Faire reconnaître l'option d'aide placée après des mots de commande, à un seul endroit (`CliCommandPaths#commandWords` ou `GlobalArgs#command`, selon le gate de `cli-argument-base`) — vérification : 2.3 passe ; les gates de `cli-argument-base` restent verts
- [x] 2.5 Ajouter la ligne d'usage `help [COMMAND ...]` à l'aide générale et mettre à jour la transcription `help` — vérification : `CliCommandTranscriptTest` vert ; changement de transcription justifié dans la description de la PR ; gate de `public-surface-convergence` sur l'aide vert
- [x] 2.6 Créer la page durable `cli-command-help.md`, y reporter les vues « Composants » et « Séquence nominale et refus », l'indexer ; mettre à jour `docs/user/CLI.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Résolution du projet

- [x] 3.1 Écrire les tests de `CliProjectSelection` (racine, sous-répertoire, explicite, aucun, deux racines imbriquées, racine non locale), `user.dir` injecté — exigences : `cli-project-resolution` › Une commande résout son projet depuis le répertoire courant quand `--project` est absent ; Une résolution impossible ou ambiguë est refusée sans choix ; vérification : tests à écrire dans `morpheus-cli`, rouges avant 3.2
- [x] 3.2 Écrire `CliProjectSelection` — vérification : 3.1 passe ; `cli-technology-boundary` reste vert
- [x] 3.3 Lister par une recherche de `options.required(OPT_PROJECT)` les commandes concernées et faire appeler le résolveur par les lectures à portée de projet et par `sync`, selon 1.1 — vérification : liste écrite dans la PR ; un test de bout en bout par famille (`requirements find`, `changes list`, `quality`, `sync-status`, `sync`)
- [x] 3.4 Écrire le test de règle : une commande dont la ligne d'usage porte `--expected-revision`, `--confirm` ou `--portfolio` n'appelle pas le résolveur, et au moins une commande l'appelle — exigence : `cli-project-resolution` › Une écriture à révision attendue exige `--project` ; vérification : violation plantée vue en échec puis retirée
- [x] 3.5 Mettre `--project` entre crochets dans les lignes d'usage des commandes concernées et mettre à jour la transcription `help` — vérification : `CliCommandTranscriptTest` vert ; justification dans la PR
- [x] 3.6 Créer la page durable `cli-project-resolution.md`, y reporter la vue « Activité ou décision », l'indexer ; mettre à jour `docs/user/CLI.md` et `docs/user/QUICKSTART.md` (parcours sans UUID, titre et noms d'installeur à la version courante) — vérification : `RepositoryDocumentationCoherenceTest` vert ; version relue par `bash .claude/skills/live-numbers/numbers.sh`

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate answer-help-for-one-command-and-resolve-the-project-from-the-directory --strict` — vérification : aucun avertissement
- [x] 4.2 Compléter les matrices de traçabilité des deux pages durables — vérification : chaque exigence a sa preuve
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests ; relevé : `7f910707e`, arbre propre, 2026-12-26, `BUILD SUCCESS`, 4160 exécutions déclarées et 1885 générées, aucun échec
- [x] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [x] 4.5 Rejouer sur Windows, avec le jar construit et une base jetable, depuis un sous-répertoire de ce dépôt : `morpheus sync --help`, `morpheus sync`, `morpheus requirements find --query session` — vérification : sorties et codes consignés dans la page durable
- [x] 4.6 Rejouer la même séquence sur Linux — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; sorties et codes consignés

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire les specs principales consolidées et les pages durables.
