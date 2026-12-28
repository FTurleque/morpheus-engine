# Tâches : faire voir les références de méthode aux règles qui interdisent un appel

## Précisions de réalisation

- S'applique après les changes qui ajoutent des lecteurs du contenu d'un snapshot.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Les trois règles de lecture (AUD-TST-38)

- [ ] 1.1 Planter dans une classe de `morpheus-application` non nommée une référence `findSnapshotContent`, puis `listCurrentRequirementVersions`, puis `listRequirementVersions`, et constater que les trois règles passent — exigences : `historical-change-reading` › Un lecteur du contenu archivé est nommé avec sa raison, `requirement-page-reads` › A reader of every CURRENT requirement SHALL be named with its reason ; vérification : `./mvnw test -pl morpheus-architecture-tests -am -Dtest='ArchivedChangesReaderArchitectureTest,CurrentRequirementReaderArchitectureTest' -Dsurefire.failIfNoSpecifiedTests=false` vert avec la violation, relevé dans la PR
- [ ] 1.2 Créer l'aide de test `AccessRules` (prédicats sur `JavaAccess<?>`) et convertir les trois interdits — vérification : les violations de 1.1 font échouer chacune sa règle, qui nomme la classe, puis sont retirées
- [ ] 1.3 Convertir les deux contrôles de liste avec le prédicat de leur interdit — vérification : une classe nommée réécrite un instant avec une référence est acceptée ; une classe nommée sans usage est refusée
- [ ] 1.4 Écrire dans la Javadoc des deux classes que la règle voit appels et références, avec la violation plantée et sa date — vérification : relecture

## 2. Les autres interdits de la suite

- [ ] 2.1 Relire le tableau de revue de `design.md` contre `git grep -nE 'callMethod|callConstructor|callCodeUnit|CallsFromSelf' -- morpheus-architecture-tests` — exigence : `enforcement-mechanism-accounting` › Un interdit d'appel sur le bytecode refuse aussi la référence ; vérification : aucun site absent du tableau
- [ ] 2.2 Convertir les interdits de `morpheus-api` et de l'identité distante — vérification : une violation plantée par règle, vue en échec puis retirée
- [ ] 2.3 Convertir les interdits du domaine, des transports, de l'intégration et du store — vérification : une violation plantée par règle, vue en échec puis retirée
- [ ] 2.4 Convertir les conditions écrites à la main (`HttpFailureDisclosureArchitectureTest`, `ReflectionAndClassLoadingBoundaryArchitectureTest`, `TechnologyFamily`, les deux classes SQLite) — vérification : `Throwable::getMessage`, `Class::forName` et `Instant::now` plantés puis retirés ; tout accès réel révélé est corrigé ou nommé avec sa raison
- [ ] 2.5 Écrire `CallBansSeeReferencesTest`, ses cas fabriqués (interdit, obligation, commentaire, exception morte) et l'assertion que l'ensemble lu contient des interdits — vérification : une règle remise en `callMethodWhere` le fait échouer, avec fichier et ligne
- [ ] 2.6 Ajouter la consigne à `.claude/rules/architecture-enforcement.md` — vérification : `./mvnw test -pl morpheus-architecture-tests -Dtest=AiConfigurationLoadingTest`

## 3. Documentation durable

- [ ] 3.1 Reporter les vues « Composants » et « Activité ou décision » dans `docs/developer/specifications/enforcement-mechanism-accounting.md` — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus
- [ ] 3.2 Mettre à jour `requirement-page-reads.md` et `historical-change-reading.md` (exigence, traçabilité) — vérification : chaque scénario a sa preuve

## 4. Vérification d'ensemble

- [ ] 4.1 `openspec validate see-method-references-in-snapshot-reader-rules --strict` — vérification : aucun avertissement
- [ ] 4.2 Relire la matrice de traçabilité des trois pages durables — vérification : aucune exigence sans preuve
- [ ] 4.5 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Annoncer dans la pull request les tests d'architecture modifiés, avec les violations plantées.
- Archiver le changement après la revue, sur demande explicite.
