# Tâches : ne compter que les avertissements et les erreurs dans la métrique de règle FINDINGS

## 1. Règle

- [x] 1.1 Vérifier qu'aucun ADR ni spec consolidée ne fixe l'ancien comportement — vérification : recherche de `FINDINGS` dans `docs/architecture` et `openspec/specs` le 2026-12-26, aucune occurrence
- [x] 1.2 Écrire les cas « information seule » et « avertissement » dans `QualityThresholdFactTest` (`morpheus-application`) — exigence : `policy-findings-metric` › La métrique FINDINGS ne compte que les avertissements et les erreurs ; vérification : 2 échecs avant 1.3
- [x] 1.3 Compter dans `QualityReportMetrics` et lire ce compte dans `DefaultPolicyFactResolver` — vérification : 1.2 passe ; `totalFindings` inchangé dans le même test

## 2. Documentation

- [x] 2.1 Créer la page durable avec les deux vues, l'indexer, corriger `requirement-scenario-coverage.md`, `POLICY_PLATFORM.md`, `POLICY_PACKS.md`, le guide de mise à niveau 1.2.5 et la description OpenAPI — vérification : `RepositoryDocumentationCoherenceTest` et les tests OpenAPI verts
- [x] 2.2 Rendre les deux vues — vérification : diagrammes rendus — preuve : rendu avec Mermaid Chart le 2026-12-26, sans erreur

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate count-only-warnings-and-errors-in-the-findings-policy-metric --strict` — vérification : aucun avertissement
- [x] 3.2 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes — preuve : 2026-12-26, arbre propre sur `3796e5759`, lancé par le validateur M28 : 6267 tests sous Windows et 6267 sous Linux, 0 échec, 22 sautés sous Windows, 1347 d'architecture
- [x] 3.3 Lancer `archgate check` — vérification : 2026-12-26, clone LF de `c52625e` : 40 règles, 40 réussies, aucun avertissement

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
