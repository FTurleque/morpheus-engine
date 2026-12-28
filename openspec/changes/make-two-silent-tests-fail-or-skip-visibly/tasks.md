# Tâches : faire échouer ou sauter visiblement deux tests muets

## Précisions de réalisation

- Le test ouvre le journal sur un fichier régulier, puis le remplace par le tube : la création privée des journaux refuse un tube préexistant.
- Compiler avant de chronométrer 1.1, et prendre un `jstack` du blocage.
- Des `@Timeout` existent déjà dans le dépôt : ne pas écrire le contraire. Borner aussi le total des attentes.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Le test du journal (AUD-TST-39, `morpheus-application`, Linux seulement)

- [ ] 1.1 Reproduire : faire perdre un événement par `RotatingOperationalLogFile` (violation temporaire) et constater le blocage sous Linux — vérification : `timeout 90 ./mvnw test -pl morpheus-application -am -Dtest=RotatingOperationalLogFileTest -Dsurefire.failIfNoSpecifiedTests=false` rend 124
- [ ] 1.2 Réordonner la méthode (écrivains finis, compteurs, lecture, ensemble exact des messages) et la borner par `@Timeout` en `SEPARATE_THREAD` — vérification : avec la violation de 1.1, échec sur les compteurs en moins de 60 s, avec le nom de la méthode
- [ ] 1.3 Planter une ligne manquante sans perte comptée — vérification : échec au délai, build terminé ; violation retirée
- [ ] 1.4 Rejouer le défaut d'origine (`write` synchronisé) — vérification : l'assertion sur les porteurs échoue toujours ; violation retirée, test vert sous Linux

## 2. Les tests des hooks (AUD-TST-40, `morpheus-architecture-tests`)

- [ ] 2.1 Écrire `OperatingSystemEarlyReturnTest` avec ses cas fabriqués (retour vide refusé, retour d'une valeur accepté, forme citée en commentaire acceptée) et l'assertion que des sources sont lues — exigence : `skipped-test-justification` › Un test propre à un système le déclare par une condition, jamais par un retour anticipé ; vérification : il échoue sur les deux méthodes actuelles, nommées avec leur ligne
- [ ] 2.2 Annoter les deux méthodes `@EnabledOnOs(value = OS.WINDOWS, disabledReason = …)`, retirer `windows()` et les retours, mettre à jour la Javadoc — vérification : 2.1 passe
- [ ] 2.3 Exécuter `ClaudeHooksContractTest` sous Windows — vérification : quatre tests exécutés, aucun sauté ; un hook rendu inerte un instant le fait échouer
- [ ] 2.4 Exécuter `ClaudeHooksContractTest` sous Linux — vérification : deux exécutés, deux sautés avec leur raison
- [ ] 2.5 Vérifier que le gate des sauts accepte ces deux raisons — vérification : `SkippedTestReasonGateTest` vert après le réacteur, sous Linux

## 3. Documentation durable

- [ ] 3.1 Ajouter l'exigence, la vue « Composants » et la traçabilité à `docs/developer/specifications/skipped-test-justification.md` — vérification : `RepositoryDocumentationCoherenceTest`, diagramme rendu
- [ ] 3.2 Ajouter la phrase à `.claude/rules/testing.md` — vérification : `AiConfigurationLoadingTest`

## 4. Vérification d'ensemble

- [ ] 4.1 `openspec validate make-two-silent-tests-fail-or-skip-visibly --strict` — vérification : aucun avertissement
- [ ] 4.2 Relire la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve
- [ ] 4.6 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
