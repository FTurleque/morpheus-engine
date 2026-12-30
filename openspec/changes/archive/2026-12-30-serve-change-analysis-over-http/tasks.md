# Tâches : servir l'analyse d'un changement en HTTP

## Précisions de réalisation

- Déclarer aussi `503 ACCESS_JOURNAL_UNAVAILABLE` sur la façade distante.
- 3.2 emploie une échéance courte injectée. 3.4 mesure sur ce dépôt et sur un workspace OpenSpec généré au profil M19 (10 000 exigences,
  15 000 scénarios), nommés dans le relevé : le corpus du gate M19 est construit en mémoire et aucun provider ne le lit.
- `API.md` dit qu'un changement archivé rend `404`.
- Un changement qui écrit la même exigence sous deux sections est refusé par `409`. Ce refus d'état vaut aussi pour la CLI et MCP : il est livré par
  un correctif à part.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Tests qui échouent d'abord

- [x] 1.1 Vérifier que `resolve-the-registered-workspace-once-in-the-application` est appliqué — exigence : La route d'analyse ne publie rien et ne divulgue aucun emplacement ; vérification : le service de
  synchronisation n'a plus sa résolution privée
- [x] 1.2 Écrire `MorpheusChangeAnalysisHttpRouteTest` : succès, profondeur à la borne et au-delà, paramètre inconnu, et chaque refus du tableau de
  conception — exigence : L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP, Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide ; vérification : `404` de route inconnue avant l'implémentation
- [x] 1.3 Écrire `MorpheusChangeAnalysisDisclosureTest` : racine autorisée, hors racines, lien symbolique, workspace disparu — exigence : La route d'analyse ne publie rien et ne divulgue aucun emplacement ;
  vérification : aucun chemin du serveur dans une réponse, base identique avant et après

## 2. Route locale

- [x] 2.1 Écrire `MorpheusChangeAnalysisApiService` sur la résolution partagée, l'assembleur et la vue compacte existants — exigence : L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP, La route d'analyse ne publie rien et ne divulgue aucun emplacement ;
  vérification : `QualityAndAnalysisHaveOneAssemblerArchitectureTest` avec sa liste complétée
- [x] 2.2 Brancher `analysis` dans `MorpheusChangesHttpRoutes` et `MorpheusHttpRouteTable` — exigence : L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP ; vérification : 1.2 et 1.3 passent
- [x] 2.3 Rendre `404` pour `UnknownChangeException` par la règle commune, sans traduction dans le service — exigence : Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide ; vérification : changement inconnu et changement archivé
- [x] 2.4 Étendre la comparaison CLI et MCP à HTTP — exigence : L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP ; vérification : contenus égaux

## 3. Façade distante et contrat

- [x] 3.1 Donner le rôle WRITE à la route dans `MorpheusRemoteRoutePolicy` — exigence : L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire ; vérification : `403` pour READ, `200` pour WRITE et pour
  ADMIN, un cas par rôle
- [x] 3.2 Tester le plafond privilégié et l'échéance avec un amont ralenti — exigence : L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire ; vérification : `429` et code d'échéance, une lecture READ servie par un exécutant libre
  pendant ce temps
- [x] 3.3 Mettre à jour `contracts/public-surfaces.tsv` et `morpheus-v1.yaml` — exigence : L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP ; vérification : gates de convergence dans les deux sens
- [x] 3.4 Mesurer durée à chaud et taille de réponse sur ce dépôt et sur le plus gros corpus disponible — exigence : L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire ; vérification : relevé daté
  dans la page durable, sous l'échéance et la borne du mandataire

## 4. Documentation

- [x] 4.1 Créer la page durable avec exigences, matrice et quatre vues, l'inscrire à l'index, et mettre à jour les pages listées dans la conception —
  exigence : L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP à Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide ; vérification : diagrammes rendus, `RepositoryDocumentationCoherenceTest`

## 5. Vérification finale

- [x] 5.1 `openspec validate serve-change-analysis-over-http --strict`
- [x] 5.6 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
  Relevé du 2026-12-30, Windows, code de sortie 0 : 7 210 tests, 0 échec, 30 sautés, sans `CoverageQualityGateTest` ni
  `ProviderPluginPlatformContractTest`, que seul `verify` alimente. Le rendu des quatre diagrammes de la page durable est contrôlé par la campagne.

## Workflow follow-up

- Appliquer après `resolve-the-registered-workspace-once-in-the-application` et `answer-an-absent-project-or-change-the-same-way-everywhere`
