# Tâches : partager les refus de lecture complète et l'analyse des lecteurs OpenSpec (AUD-QUA-34)

## 1. Préalable

- [x] 1.1 Vérifier qu'AUD-QUA-29 (clôtures de code du lecteur de deltas) et AUD-SEC-20 (motifs des lecteurs OpenSpec)
  sont appliqués sur la branche — vérification : leurs changes archivés ou leurs tâches cochées
  (constaté : l'un et l'autre sont portés par l'archive `2026-12-15-read-openspec-deltas-through-code-fences-in-linear-time`)

## 2. Refus de lecture complète (synthetic et Markdown)

- [x] 2.1 Écrire, avant le correctif, les cas « budget » et « source illisible » dans
  `SyntheticSpecificationContentReaderTest` et `StructuredMarkdownSpecificationContentReaderTest` (à écrire ou compléter :
  code, clés de détail, raison de catégorie, aucun contenu) — exigence : `provider-ingestion-budget` › The synthetic and
  structured Markdown providers word a refusal of a whole read the same way ; vérification : le cas « source illisible »
  synthetic est rouge avant 2.2
- [x] 2.2 Écrire `WholeReadRefusal` dans `com.morpheus.application.read` avec `WholeReadRefusalTest` (à écrire), puis y
  déléguer les deux `budgetRefusal` et les deux branches `IOException` (design.md D1, D2) — vérification : tests de 2.1
  verts ; `RefusalTestEvidenceArchitectureTest` et `ApplicationTechnologyBoundaryArchitectureTest` verts
  (le cas « source illisible » synthetic a été vu rouge sur l'ancien lecteur : `{source}` au lieu de `{source, provider}`)
- [x] 2.3 Mettre à jour `docs/developer/specifications/provider-ingestion-budget.md` (exigence R3, diagramme, traçabilité)
  — vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Lecteurs OpenSpec

- [x] 3.1 Écrire `OpenSpecEvidence` (package-private) et y faire passer `provenance` et `evidence` des trois lecteurs,
  avec la borne du lecteur de deltas (D3), et un test unitaire de la borne (à écrire : intervalle hors document ramené au
  document) — vérification : tests existants des trois lecteurs verts, sans modification de leurs attentes
- [x] 3.2 Écrire `OpenSpecScenarioSteps` (package-private) et y faire passer la boucle de `normalizeScenario` des deux
  lecteurs — vérification : `OpenSpecCurrentSpecificationReaderTest` et `OpenSpecRequirementDeltaReaderTest` verts sans
  modification de leurs attentes
- [x] 3.3 Mettre à jour `docs/developer/specifications/openspec-provider-reading.md` (composants partagés) —
  vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [x] 4.0 Aligner dans l'analyse partagée le bloc de code non fermé du lecteur de delta et
  `OpenSpecChangeMetadataReader.headingIndexes`, qui ignore encore les blocs de code, sur le traitement du lecteur de
  spécifications courantes — vérification : un test de parité par lecteur sur un document à bloc non fermé
- [x] 4.1 Lancer `openspec validate share-whole-read-refusals-and-openspec-evidence-between-readers --strict` —
  vérification : aucun avertissement
- [x] 4.2 Compléter la matrice de traçabilité de `docs/developer/specifications/provider-ingestion-budget.md` —
  vérification : chaque scénario a une preuve
- [x] 4.3 Lancer `./mvnw clean verify` puis `./mvnw test -pl morpheus-architecture-tests` — vérification : verts, et `PublicPayloadConvergenceTest` inchangé
  Preuve (`b21e550f`) : `scripts/validate-m21.ps1 -Version 1.2.2 -SkipPortable`, soit un `clean verify` de tout le réacteur, vert ; 3849 exécutions déclarées (seuil 3801), 1882 générées (1872), 1160 d'architecture (1141) ; couverture du diff 99,10 % en lignes et 97,14 % en branches. Après la fusion de `main` : tests d'architecture et de cohérence verts, 0 dérive documentaire, 0 violation.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
