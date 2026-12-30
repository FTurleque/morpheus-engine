# Tâches : faire échouer ou sauter visiblement deux tests muets

## Précisions de réalisation

- Le test ouvre le journal sur un fichier régulier, puis le remplace par le tube : la création privée des journaux refuse un tube préexistant.
- Compiler avant de chronométrer 1.1, et prendre un `jstack` du blocage.
- `ClaudeHooksContractTest` porte cinq tests, dont deux exécutent les hooks.
- Le hook inerte de 2.3 est une copie dans le `TMP` du changement, jamais celui du dépôt.
- Des `@Timeout` existent déjà dans le dépôt : ne pas écrire le contraire. Borner aussi le total des attentes.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Le test du journal (AUD-TST-39, `morpheus-application`, Linux seulement)

- [x] 1.1 Reproduire : faire perdre un événement par `RotatingOperationalLogFile` (violation temporaire) et constater le blocage sous Linux — vérification : `timeout 90 ./mvnw test -pl morpheus-application -am -Dtest=RotatingOperationalLogFileTest -Dsurefire.failIfNoSpecifiedTests=false` rend 124
- [x] 1.2 Réordonner la méthode (écrivains finis, compteurs, lecture, ensemble exact des messages) et la borner par `@Timeout` en `SEPARATE_THREAD` — vérification : avec la violation de 1.1, échec sur les compteurs en moins de 60 s, avec le nom de la méthode
- [x] 1.3 Planter une ligne manquante sans perte comptée — vérification : échec au délai, build terminé ; violation retirée
- [x] 1.4 Rejouer le défaut d'origine (`write` synchronisé) — vérification : l'assertion sur les porteurs échoue toujours ; violation retirée, test vert sous Linux

## 2. Les tests des hooks (AUD-TST-40, `morpheus-architecture-tests`)

- [x] 2.1 Écrire `OperatingSystemEarlyReturnTest` avec ses cas fabriqués (retour vide refusé, preuve enfermée dans une condition refusée, retour d'une valeur accepté, forme citée en commentaire acceptée) et l'assertion que des sources sont lues — exigence : `skipped-test-justification` › Un test propre à un système le déclare par une condition, jamais par un retour anticipé ; vérification : il échoue sur les deux méthodes actuelles, nommées avec leur ligne
- [x] 2.2 Annoter les deux méthodes `@EnabledOnOs(value = OS.WINDOWS, disabledReason = …)`, retirer `windows()` et les retours, mettre à jour la Javadoc — vérification : 2.1 passe
- [x] 2.3 Exécuter `ClaudeHooksContractTest` sous Windows — vérification : cinq tests exécutés, aucun sauté ; un hook rendu inerte un instant le fait échouer
- [x] 2.4 Exécuter `ClaudeHooksContractTest` sous Linux — vérification : trois exécutés, deux sautés avec leur raison
- [x] 2.5 Vérifier que le gate des sauts accepte ces deux raisons — vérification : `SkippedTestReasonGateTest` vert après « tous les modules », sous Linux : `./mvnw verify -pl morpheus-coverage-report -am -Dtest=SkippedTestReasonGateTest -Dsurefire.failIfNoSpecifiedTests=false`, le 30/12/2026 sur `7d66b8f79` : `BUILD SUCCESS`, 5 tests, 0 sauté

## 3. Documentation durable

- [x] 3.1 Ajouter l'exigence, la vue « Composants » et la traçabilité à `docs/developer/specifications/skipped-test-justification.md` — vérification : `RepositoryDocumentationCoherenceTest` ; le rendu des diagrammes se vérifie à la livraison de la campagne
- [x] 3.2 Ajouter la phrase à `.claude/rules/testing.md` — vérification : `AiConfigurationLoadingTest`

## 4. Vérification d'ensemble

- [x] 4.1 `openspec validate make-two-silent-tests-fail-or-skip-visibly --strict` — vérification : aucun avertissement
- [x] 4.2 Relire la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve
- [x] 4.6 Lancer tous les modules avec le filtre de `docs/project/fury.md` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris : le 30/12/2026 sur `7d66b8f79`, Windows et Linux, 7 157 tests, 30 sautés sur chacun

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
