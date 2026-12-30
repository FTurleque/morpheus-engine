# Tâches : tenir l'aide d'une commande égale à ses options

## Précisions de réalisation

- Une option acceptée seulement avec une autre s'essaie avec elle : `state --abandonment-reason` avec `--lifecycle ABANDONED`, `transition-check --from-abandonment-reason` avec `--from ABANDONED`. Table nommée dans le test.
- `[layout]` désigne les options globales et n'est pas jugé.
- La clarification de l'ADR-0186 porte sur Context et Risks seulement.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Garde et aide

- [x] 1.1 Étendre `MorpheusHelpInvocationsParseTest` (`morpheus-cli`) : essayer sur chaque commande documentée chaque option du vocabulaire absente de sa ligne, attendre le code `2`, refuser un vocabulaire vide — exigence : `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; constat AUD-DOC-07 ; vérification : rouge sur `policy audit` seulement avant 1.3
- [x] 1.2 Essayer chaque option entre crochets, résoudre `[query options]`, et planter une ligne avec `[--page N]` puis une ligne avec un renvoi inconnu — exigence : `cli-command-help` › Une option facultative d'une ligne d'usage est acceptée par sa commande ; constat AUD-DOC-07 ; vérification : les deux lignes plantées sont refusées en étant nommées, une ligne valide voisine est acceptée
- [x] 1.3 Ajouter `[--offset N] [--limit N]` à la ligne `policy audit` de `MorpheusCli` et mettre à jour les transcriptions `help.txt` et `help-policy.txt` — exigence : `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; constat AUD-DOC-07 ; vérification : 1.1 et `CliCommandTranscriptTest` passent
- [x] 1.4 Réécrire la Javadoc de `MorpheusHelpInvocationsParseTest` avec ce que la garde voit et sa limite restante (D1) — exigence : `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; constat AUD-DOC-07 ; vérification : relecture ; durée de la classe avant et après consignée (le 2026-12-30, classe seule, Windows : 7 tests en 25,9 s avant, 15 tests en 52,8 s après)

## 2. Documentation

- [x] 2.1 Corriger dans `docs/user/CLI.md` la phrase sur la position des options globales, avec l'exception des lanceurs `api` et `mcp` — exigence : `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; constat AUD-DOC-07 ; vérification : phrase conforme à `GlobalArgs#parse` et couverte par `MorpheusCliTest` ou un cas ajouté là
- [x] 2.2 Clarifier l'ADR-0186 (formes d'aide, compromis sur les options facultatives) sans toucher à sa décision — exigence : `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; constat AUD-DOC-07 ; vérification : `AdrSourceCitationTest` et `AdrBriefingBudgetTest` verts
- [x] 2.3 Reporter les deux exigences, les deux vues et la traçabilité dans `docs/developer/specifications/cli-command-help.md` — exigence : `cli-command-help` › Une option facultative d'une ligne d'usage est acceptée par sa commande ; constat AUD-DOC-07 ; vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate keep-command-help-equal-to-its-options --strict` — vérification : valide, aucun avertissement
- [x] 3.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa ligne et sa preuve, chaque vue dessinée a atteint la page
- [x] 3.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris (BUILD SUCCESS le 2026-12-30 sur la branche de campagne avec ce change, après `package` : 7447 tests, 0 échec, 30 sautés, hors CoverageQualityGateTest)

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, recalculer les liens relatifs du changement et relire la spec principale consolidée et la page durable.
