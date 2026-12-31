# Tâches : retirer la famille d'échecs `source-watch`

Alias : **R-FAMILLE** = `suppressed-failure-trace` › Toute famille déclarée a un émetteur et une ligne d'exploitation.

## Précisions de réalisation

- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. La règle, puis la suppression

- [x] 1.1 Écrire `SuppressedFailureFamilyEmitterArchitectureTest` (`morpheus-architecture-tests`) : émetteur de chaque famille dans le bytecode, table d'`OPERABILITY.md` comparée dans les deux sens, ensembles non vides — exigence : R-FAMILLE ; vérification : rouge, `SOURCE_WATCH` nommée et elle seule
  - Preuve (2026-12-28) : rouge, `expected: <[]> but was: <[SOURCE_WATCH]>`
- [x] 1.2 Retirer `SOURCE_WATCH` et sa Javadoc de `SuppressedFailureFamily` (`morpheus-application`) — exigence : R-FAMILLE ; vérification : le test échoue encore, sur la ligne `source-watch` de la page
  - Preuve (2026-12-28) : rouge, `expected: <[]> but was: <[source-watch]>`, sur la seule comparaison des lignes de la page
- [x] 1.3 Retirer la ligne `source-watch` de `docs/developer/OPERABILITY.md` — exigence : R-FAMILLE ; vérification : 1.1 passe
- [x] 1.4 Planter une famille émise sans ligne dans la page, la voir refusée, la retirer — exigence : R-FAMILLE ; vérification : trace dans la Javadoc de la méthode ou la pull request
  - Preuve (2026-12-28) : `PLANTED_FAMILY`, employée par `OperationalRecorder` et sans ligne, refusée sous le nom `planted-family` ; la ligne `mcp-peer` doublée, refusée aussi ; les deux retirées
  - Preuve (2026-12-28), règle resserrée : `PLANTED_FAMILY`, citée par un `switch` et une comparaison sans être enregistrée, refusée ; le compteur `failure.suppressed.mcp-peer` écrit sur la ligne `mcp-peer-shutdown`, refusé ; les deux retirés, les 13 familles passent
- [x] 1.5 Lancer `SuppressedFailureTraceTest` et `SuppressedFailureCountersServedTest` — exigence : R-FAMILLE ; vérification : verts, sans édition
- [x] 1.6 Mettre à jour `docs/developer/specifications/suppressed-failure-trace.md` : exigence, vue, question « Famille sans émetteur » close, traçabilité — exigence : R-FAMILLE ; vérification : `RepositoryDocumentationCoherenceTest` vert, diagramme rendu
  - Preuve (2026-12-28) : page à jour, `RepositoryDocumentationCoherenceTest` vert, diagramme rendu sans erreur dans Mermaid Chart par le pilote ; un seul libellé changé depuis (« Enregistrée » au lieu d’« Employée »)

## 2. Vérification d'ensemble

- [x] 2.1 Lancer `openspec validate remove-the-source-watch-failure-family --strict` — vérification : aucun avertissement
- [x] 2.2 Chercher `source-watch` et `SOURCE_WATCH` dans le dépôt — vérification : seuls restent les relevés datés, les archives et ce changement
  - Restent aussi le nom de ce changement dans la traçabilité de la page durable, et le suivi de la campagne AUDIT-1227
- [x] 2.5 Lancer les tests des modules touchés et les règles d'architecture : `./mvnw test -pl morpheus-architecture-tests -am "-Dtest=*Test,!CoverageQualityGateTest,!ProviderPluginPlatformContractTest" -Dsurefire.failIfNoSpecifiedTests=false` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
  - Preuve : Windows, arbre propre sur `e75386bb8`, 2026-12-28 05:01, `BUILD SUCCESS`, 6 237 tests dont 23 sautés, aucun échec ; module d'architecture : 1 332, aucun sauté
  - `CoverageQualityGateTest` et `ProviderPluginPlatformContractTest` demandent `verify` : la suite complète de la campagne les prouve
  - Règle resserrée après cette exécution : `SuppressedFailureFamilyEmitterArchitectureTest` et le groupe `coherence` relancés seuls ; la suite complète de la campagne prouve l'ensemble

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale et sa page durable.
