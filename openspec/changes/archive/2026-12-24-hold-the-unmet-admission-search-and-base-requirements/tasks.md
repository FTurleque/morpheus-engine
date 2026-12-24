# Tâches : tenir ou corriger quatre exigences que le code ne respecte pas

## 1. Refuser une recherche trop longue avant la base

- [x] 1.1 Écrire les tests HTTP et MCP — exigence : `requirement-page-reads` › The number of terms of a requirement search SHALL be bounded ; vérification : rouges avant 1.2 (une connexion ouverte, un fichier de base créé)
- [x] 1.2 Construire la recherche avant le runtime (`morpheus-api`, `morpheus-mcp`) — même exigence ; vérification : `MorpheusRequirementSearchBoundIntegrationTest`, `CatalogueToolsAnswerTest`, `ServedToolsAreClaimedOnceTest` verts
- [x] 1.3 Corriger la séquence de refus et la traçabilité de `requirement-page-reads.md` — vérification : page relue

## 2. Donner à `validate-r3` le repli sur `main`

- [x] 2.1 Écrire les deux cas de `R3Cases`, sur les deux interpréteurs — exigence : `single-integration-branch` › La base de comparaison par défaut d'un validateur DOIT être main ; vérification : quatre échecs avant 2.2
- [x] 2.2 Résoudre la base dans `validate-r3.sh` et `validate-r3.ps1` — même exigence ; vérification : `test_validator_entry_refusals`, `test_script_inventory`, `test_validate_dispatcher`, 92 tests verts le 2026-12-24
- [x] 2.3 Corriger `single-integration-branch.md` — vérification : page relue

## 3. Aligner l'admission sur ADR-0159

- [x] 3.1 Écrire le test à travers la façade — exigences : `local-admission-control` › The local ceiling SHALL follow the database and not the setting of the facade ; The routes that need no database SHALL answer under saturation ; vérification : `RemoteRequestWaitsForALocalWorkerTest` vert
- [x] 3.2 Reporter la séquence d'une requête relayée dans `local-admission-control.md` et y lever les deux écarts — vérification : page relue

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate hold-the-unmet-admission-search-and-base-requirements --strict` — vérification : aucun avertissement
- [x] 4.2 Lancer `./mvnw clean verify` — vérification : par `scripts/validate-m21.ps1 -Version 1.2.2 -SkipPortable`, vert à `954e43f7` le 2026-12-24 sous Windows, 6 002 tests, 22 sautés ; les retouches de relecture postérieures (un test, une Javadoc, la prose) sont prouvées par les tests touchés et par la CI
- [x] 4.3 Lancer `archgate check` — vérification : 5 règles, aucune violation
