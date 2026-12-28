# Tâches : retirer la famille d'échecs `source-watch`

Alias : **R-FAMILLE** = `suppressed-failure-trace` › Toute famille déclarée a un émetteur et une ligne d'exploitation.

## Précisions de réalisation

- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. La règle, puis la suppression

- [ ] 1.1 Écrire `SuppressedFailureFamilyEmitterArchitectureTest` (`morpheus-architecture-tests`) : émetteur de chaque famille dans le bytecode, table d'`OPERABILITY.md` comparée dans les deux sens, ensembles non vides — exigence : R-FAMILLE ; vérification : rouge, `SOURCE_WATCH` nommée et elle seule
- [ ] 1.2 Retirer `SOURCE_WATCH` et sa Javadoc de `SuppressedFailureFamily` (`morpheus-application`) — exigence : R-FAMILLE ; vérification : le test échoue encore, sur la ligne `source-watch` de la page
- [ ] 1.3 Retirer la ligne `source-watch` de `docs/developer/OPERABILITY.md` — exigence : R-FAMILLE ; vérification : 1.1 passe
- [ ] 1.4 Planter une famille émise sans ligne dans la page, la voir refusée, la retirer — exigence : R-FAMILLE ; vérification : trace dans la Javadoc de la méthode ou la pull request
- [ ] 1.5 Lancer `SuppressedFailureTraceTest` et `SuppressedFailureCountersServedTest` — exigence : R-FAMILLE ; vérification : verts, sans édition
- [ ] 1.6 Mettre à jour `docs/developer/specifications/suppressed-failure-trace.md` : exigence, vue, question « Famille sans émetteur » close, traçabilité — exigence : R-FAMILLE ; vérification : `RepositoryDocumentationCoherenceTest` vert, diagramme rendu

## 2. Vérification d'ensemble

- [ ] 2.1 Lancer `openspec validate remove-the-source-watch-failure-family --strict` — vérification : aucun avertissement
- [ ] 2.2 Chercher `source-watch` et `SOURCE_WATCH` dans le dépôt — vérification : seuls restent les relevés datés, les archives et ce changement
- [ ] 2.5 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale et sa page durable.
