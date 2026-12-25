# Tâches : ordonner les résultats d'une recherche d'exigences par pertinence

## 1. Mesure de départ

- [ ] 1.1 Rejouer les budgets M19 de la recherche (première page et page profonde) et consigner — vérification : `scripts/validate.cmd m19`, relevé daté

## 2. Rang

- [ ] 2.1 Écrire les tests du rang dans `RequirementPageCriteria` et le test de contrat de store (titre avant énoncé, termes répartis, égalité de rang, sans terme) — exigence : `requirement-page-reads` › Une recherche avec termes ordonne ses résultats par rang de pertinence ; vérification : tests à écrire, exécutés sur `store-memory` et `store-sqlite`, rouges avant 2.2
- [ ] 2.2 Définir le rang, ajouter la valeur d'ordre, la demander dans `RequirementQueryService`, l'appliquer dans les deux stores — vérification : 2.1 passe ; le scénario existant « The pages of a read partition its matches » reste vert
- [ ] 2.3 Rejouer les budgets M19 — vérification : mesures consignées à côté de 1.1, dans les budgets ; sinon réduire le coût, sans relever un budget
- [ ] 2.4 Ajuster les descriptions (outil MCP, OpenAPI, `docs/user/CLI.md`, `QUERY_PLATFORM.md`), écrire la note de version, reporter les deux vues dans la page durable — vérification : gates de convergence et `RepositoryDocumentationCoherenceTest` verts

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `openspec validate order-requirement-search-results-by-relevance --strict` — vérification : aucun avertissement
- [ ] 3.2 Compléter la matrice de traçabilité — vérification : l'exigence a sa preuve
- [ ] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 3.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 3.5 Lancer `scripts/validate.cmd m19` (Windows) — vérification : relevé lu
- [ ] 3.6 Lancer `bash scripts/validate-m19.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
