# Tâches : signaler un plancher de présence oublié et le refuser avant une release

## 1. L'avertissement et le relèvement (AUD-TST-37)

- [ ] 1.1 Écrire `scripts/tests/test_presence_floor.py` : écart égal au maximum, un au-delà, sous le plancher, clé absente, nulle ou non entière, mêmes cas en Bash et en PowerShell — exigence : `gate-verdict-currency` › Un plancher de présence en retard est signalé par les validateurs qui le comparent ; vérification : rouge avant 1.2
- [ ] 1.2 Ajouter `presenceFloorMarginMaximum=10` au fichier de ratchets, créer les deux aides de `scripts/lib/` et les appeler depuis `validate-m21.*` et `validate-d2.*` — vérification : 1.1 vert ; `python -m unittest discover -s scripts/tests`, inventaire des scripts compris
- [ ] 1.3 Relever les trois planchers : lire sur un même commit de `main` les comptes de la jambe Linux et de la jambe Windows, prendre le plus petit de chaque, moins dix — vérification : les deux exécutions et le commit sont nommés dans le commentaire du fichier ; aucun avertissement au passage suivant
- [ ] 1.4 Répercuter les valeurs : `.claude/rules/coverage.md`, `CONTRIBUTING.md`, `distribution/README.md`, arc42 §11, registre des risques, `BUILD_AND_TEST.md`, `PRODUCTION_INTEGRITY.md`, `docs/developer/README.md`, `scripts/README.md`, `DOCUMENTATION_STATUS.md`, `ROADMAP.md`, `RepositoryDocumentationCoherenceTest` ; entrée datée dans `REQUALIFICATIONS_COUVERTURE.md` — vérification : `git grep` des anciennes valeurs ne rend que des relevés datés

## 2. Le refus avant un tag

- [ ] 2.1 Étendre `ReleaseGateRehearsalContractTest` : le mode refus est transmis sur `workflow_dispatch`, jamais sur `schedule` ni dans `release.yml` ; planter chaque violation — exigence : `gate-verdict-currency` › La répétition de release demandée refuse un plancher de présence en retard ; vérification : rouge avant 2.3
- [ ] 2.2 Ajouter `-RefuseForgottenFloor` à `validate-m20.ps1`, jugé juste après la lecture des totaux — vérification : cas ajoutés à `scripts/tests/test_validator_verdicts.py` (refus avec l'option, avertissement sans elle)
- [ ] 2.3 Transmettre l'option depuis l'étape Windows de `release-rehearsal` — vérification : 2.1 vert ; `GateReachabilityArchitectureTest` vert

## 3. Documentation durable

- [ ] 3.1 Reporter les deux vues, les deux exigences et la traçabilité dans `docs/developer/specifications/gate-verdict-currency.md` — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus
- [ ] 3.2 Écrire dans `RELEASE_QUALIFICATION.md` que les planchers se relèvent avant la répétition, et dans `.claude/rules/testing.md` la règle de l'écart — vérification : relecture, `AiConfigurationLoadingTest`

## 4. Vérification d'ensemble

- [ ] 4.1 `openspec validate refuse-a-forgotten-presence-floor --strict` — vérification : aucun avertissement
- [ ] 4.2 Relire la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve
- [ ] 4.3 `./mvnw clean verify` — vérification : décomptes relevés
- [ ] 4.4 `scripts/validate-m21.sh` sous Linux — vérification : relevé sans avertissement
- [ ] 4.5 `scripts/validate-m21.ps1` sous Windows — vérification : relevé sans avertissement
- [ ] 4.6 `archgate check` — vérification : aucun avertissement
- [ ] 4.7 Mainteneur, après la fusion : une répétition demandée sur `main` — vérification : la jambe Windows juge les trois écarts

## Workflow follow-up

- Prendre la mesure de 1.3 après la fusion des autres changements qui ajoutent des tests, sinon l'écart se rouvre aussitôt.
- Justifier dans la pull request la modification du fichier de ratchets et du test d'architecture.
- Archiver le changement après la revue, sur demande explicite.
