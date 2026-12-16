# Tâches : tester le store SQLite dans son propre module, puis relever son seuil (AUD-TST-31)

## 1. Décision du mainteneur

- [x] 1.1 Trancher où se fait la requalification (proposition, Questions ouvertes ; design.md, D3) : dans ce
  changement (groupe 4) ou dans un changement de requalification séparé — vérification : décision écrite dans la PR ;
  si séparée, le groupe 4 est retiré de cette liste avant l'implémentation.
  _Constaté (2026-12-15) : requalification dans un changement séparé des tests (décision du mainteneur) : livrée par la branche de finalisation, avec les trois grandeurs à la tête `e9f6ea9f`_

## 2. Mesure de départ

- [x] 2.1 Après un `./mvnw clean verify` complet, relire le rapport propre
  `morpheus-store-sqlite/target/site/jacoco/jacoco.xml` et dresser, par fichier, lignes et branches manquées (design.md,
  Contexte) ; noter les classes qui portent le crédit emprunté du module dans
  `morpheus-coverage-report/target/m21-borrowed-coverage-summary.txt` — exigence : aucune modifiée (constat
  `AUD-TST-31`) ; vérification : tableau daté joint à la PR.
  _Constaté (2026-12-16) : `./mvnw clean verify` vert sous Windows à `44636ee8`, tableau daté dans `design.md`, Contexte (755 lignes et 360 branches manquées, crédit emprunté 421 / 125, résumé écrit dans `morpheus-architecture-tests/target/`)_

## 3. Tests dans le module

- [x] 3.1 Écrire les tests de `SqliteExternalReferenceStore` (à écrire) : résolution, historique, attributs, refus d'un
  argument, effet persisté relu sur une base temporaire (D1, D2) — vérification : rapport propre relu, lignes manquées
  du fichier en baisse ; chaque refus asserte son message (`RefusalTestEvidenceArchitectureTest`).
- [x] 3.2 Écrire les tests des chemins d'échec et de conflit des stores à CAS : `SqliteVersionedRequirementStore`,
  `SqliteChangeLifecycleMutationStore`, `SqliteSavedViewStore`, `SqliteCompositionStateStore` (à écrire) : révision
  attendue périmée, entité absente, écrivain concurrent, avec l'état laissé — vérification : rapport propre relu ; les
  `*PersistenceParityTest` existants (module d'architecture) restent verts et ne reçoivent aucun cas nouveau : la
  preuve propre du store est écrite dans son module.
  _Constaté (2026-12-15) : `SqliteRequirementVersionRefusalTest` (4 refus d'écriture, état relu), à côté des tests de cycle de vie, de vues sauvegardées, d'état de composition et de versions de spécification du module_
- [x] 3.3 Poursuivre dans l'ordre du tableau de 2.1 tant que la marge des branches reste la plus serrée — vérification :
  `./mvnw test -pl morpheus-store-sqlite` vert ; aucun test ajouté sous `morpheus-architecture-tests` (il ferait monter
  le crédit emprunté).
  _Constaté (2026-12-15) : aucun test ajouté sous `morpheus-architecture-tests` pour le store ; `./mvnw clean verify` sous Windows à `ef068c34` : BUILD SUCCESS, `documentationDrift=0`, `architectureViolations=0`_
- [x] 3.4 Si un test révèle un défaut du store, ne pas le corriger ici : ouvrir un changement dédié avec son test de
  reproduction — vérification : aucune source principale modifiée par ce changement (`git diff --stat`).

## 4. Requalification (selon 1.1)

- [x] 4.1 Mesurer à une même tête sur les runners Linux et Windows (deux runs), garder les résumés des deux échelles et
  du crédit emprunté dans `config/coverage-qualification/` à cette tête, comme l'exige
  `CoverageQualificationEvidenceTest` — exigence : `per-module-coverage-floor` › Le seuil d'un module reste dans sa
  fenêtre qualifiée (inchangée) ; vérification : `evidence.tsv` et résumés cohérents, test vert. Une session à une
  seule plateforme ne touche à aucun plafond (`.claude/rules/testing.md`).
  _Constaté (2026-12-15) : `config/coverage-qualification/` à `e9f6ea9f` : deux runs par plateforme, trois grandeurs ; `CoverageQualificationEvidenceTest` vert_
- [x] 4.2 Relever `morpheus-store-sqlite.lineCoverageMinimum` et `.branchCoverageMinimum` dans
  `config/m21-per-module-coverage-floors.properties` à la valeur que nomme le gate (D3), au-dessus de la mesure du
  17/11 — vérification : `./mvnw test -pl morpheus-architecture-tests -Dtest=CoverageQualificationEvidenceTest,CoverageQualityGateTest`
  vert. Fichier de gouvernance : justification dans la PR.
  _Constaté (2026-12-15) : `morpheus-store-sqlite` : lignes `0.803` vers `0.888`, branches `0.692` vers `0.770`, valeurs nommées par le gate_
- [x] 4.3 Si la mesure le permet, baisser `borrowedLineCreditMaximum` / `borrowedBranchCreditMaximum` de
  `config/m21-quality-ratchets.properties` et les constantes qualifiées de `BorrowedCoverageGateTest` — exigence :
  `coverage-attribution-gap` › The total borrowed credit SHALL NOT exceed a recorded maximum that is only lowered ;
  vérification : `./mvnw verify` (gate du crédit emprunté lié à `verify`) vert ; justification dans la PR.
  _Constaté (2026-12-15) : maxima `873 / 413` vers `542 / 342`, mesure qualifiée `801 / 380` vers `470 / 309`_
- [x] 4.4 Répercuter toute valeur qui a bougé dans les destinations que les gates de cohérence énumèrent
  (`.claude/rules/meta.md`) — vérification : `RepositoryDocumentationCoherenceTest`, `ProductionIntegrityContractTest`,
  `GovernanceSurfaceCoherenceTest` verts.
  _Constaté (2026-12-15) : `RepositoryDocumentationCoherenceTest`, `ProductionIntegrityContractTest` et `GovernanceSurfaceCoherenceTest` verts_

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate test-the-sqlite-store-in-its-own-module --strict` — vérification : aucun
  avertissement.
  _Constaté (2026-12-15) : `openspec validate --all --strict` : 138 réussis, 0 échec_
- [x] 5.2 Matrice de design.md (Stratégie de vérification) complétée par les tests écrits et les mesures — vérification :
  chaque ligne nomme sa preuve.
  _Constaté (2026-12-15) : matrice de `design.md` portant la mesure de `e9f6ea9f`_
- [x] 5.3 Lancer `./mvnw clean verify` puis `./mvnw test -pl morpheus-architecture-tests` — vérification : 0 échec,
  `target/enforcement-verdict.txt` sans violation.
  _Constaté (2026-12-15) : `./mvnw clean verify` sous Windows à `ef068c34` : BUILD SUCCESS, `documentationDrift=0`, `architectureViolations=0`_

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
