# Tâches : garder une répétition de release demandée à l'abri des autres exécutions

## 1. La clé et son contrat (AUD-DEP-47)

- [ ] 1.1 Ajouter à `ReleaseGateRehearsalContractTest` la lecture du bloc `concurrency` de `nightly.yml` et ses violations plantées (groupe commun, clé par commit, `cancel-in-progress: true`, bloc absent) — exigence : `release-gate-rehearsal` › Une répétition demandée n'est ni annulée ni remplacée par une autre exécution ; vérification : la méthode échoue sur le workflow actuel et nomme les deux événements
- [ ] 1.2 Donner à `nightly.yml` la clé de D1, avec un commentaire qui dit pourquoi — vérification : `./mvnw test -pl morpheus-architecture-tests -Dtest='ReleaseGateRehearsalContractTest,GateReachabilityArchitectureTest,D2RepositoryHardeningArchitectureTest'`

## 2. Documentation durable

- [ ] 2.1 Ajouter l'exigence, les deux vues et la traçabilité à `docs/developer/specifications/release-gate-rehearsal.md` — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus
- [ ] 2.2 Dire dans `RELEASE_QUALIFICATION.md`, « Avant le tag », qu'une répétition demandée n'attend pas la nocturne et n'est pas remplacée — vérification : relecture

## 3. Vérification d'ensemble

- [ ] 3.1 `openspec validate keep-a-waiting-release-rehearsal-in-the-queue --strict` — vérification : aucun avertissement
- [ ] 3.2 Relire la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou sa limite
- [ ] 3.3 `./mvnw clean verify` — vérification : décomptes relevés
- [ ] 3.4 `archgate check` — vérification : aucun avertissement
- [ ] 3.5 Mainteneur, après la fusion : deux lancements manuels rapprochés — vérification : `gh run list --workflow nightly.yml --event workflow_dispatch` montre les deux en cours, aucun annulé

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
