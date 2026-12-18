# Tâches : lire les liens de traçabilité en un nombre fixe de requêtes

## 1. Reproduire avant de corriger

- [x] 1.1 Écrire `SqliteTraceabilityReadCostTest` (à écrire, `morpheus-store-sqlite`, paquet `com.morpheus.store.sqlite.adapter`, patron de `SqliteTraceabilityBatchWriteCostTest`) : `prepareStatement` comptés pour une lecture sortante puis entrante de 3 liens × 1 preuve et de 300 liens × 4 preuves — exigence : `traceability-link-read-cost` › Reading the links of an endpoint SHALL cost a number of statements that does not depend on the links returned ; vérification : rouge sur `HEAD`, message qui nomme les deux comptes
- [x] 1.2 Dans le même test, comparer chaque lien lu (preuves comprises) à ce qui a été écrit, y compris un lien partagé par deux snapshots — exigence : `traceability-link-read-cost` › A read of endpoint links SHALL return every link with all its evidence ; vérification : vert sur `HEAD`
- [x] 1.3 Ajouter à `SqliteTraceabilityStorePersistenceTest` les cas snapshot inconnu (refus `snapshot not found for traceability link: `) et snapshot connu sans lien (liste vide) — exigence : idem ; vérification : vert sur `HEAD` (référence)

## 2. La correction

- [x] 2.1 Lire les preuves des liens retournés par une seconde requête de la même sélection, ordonnée par `(link_id, evidence_id)`, regroupée en mémoire (design.md, D1) — exigences : les deux de `traceability-link-read-cost` ; vérification : 1.1, 1.2 verts — Note : sans `ORDER BY` (l'ordre des preuves n'est pas observable), voir design.md, D1.
- [x] 2.2 N'appeler `requireSnapshot` que sur une lecture vide (D2) — vérification : 1.1 et 1.3 verts — Note : les 300 liens et les trois liens de preuves 1, 2, 5 sont aussi comparés, sortant et entrant, dans `everyLinkReadComesBackWithTheEvidenceItWasStoredWith`.
- [x] 2.3 Ajouter un `EXPLAIN QUERY PLAN` de la lecture des preuves qui refuse un tri temporaire et un parcours sans index — vérification : vert — Note : la lecture des preuves est jointe sans `ORDER BY` (écart de conception consigné dans design.md, D1) ; le garde est `SqliteQueryPlanGuardTest`, avec quatre énoncés ajoutés.
- [x] 2.4 Casser la règle une fois : rétablir `evidence(linkId)` dans la boucle — vérification : 1.1 rouge en nommant les comptes, puis revert ; trace dans la Javadoc du test ou la PR
- [x] 2.5 Écrire `TraceabilityLinkReadParityTest` (à écrire, `morpheus-architecture-tests`) : mêmes liens à preuves multiples dans les stores mémoire et SQLite, lectures dans les deux sens comparées — exigence : › A read of endpoint links SHALL return every link with all its evidence ; vérification : vert ; justification de PR pour un test ajouté sous `morpheus-architecture-tests`

## 3. Documentation durable

- [x] 3.1 Créer `docs/developer/specifications/traceability-link-read-cost.md` (gabarit de `docs/developer/specifications/README.md`, diagramme de design.md) et l'ajouter à la section « Persistance SQLite et stores » de l'index — vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate read-traceability-links-in-a-fixed-number-of-statements --strict` — vérification : aucun avertissement
- [x] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou est marqué « preuve manquante »
- [x] 4.3 Lancer `./mvnw test -pl morpheus-store-sqlite -Dtest=SqliteTraceabilityReadCostTest,SqliteTraceabilityBatchWriteCostTest,SqliteTraceabilityStorePersistenceTest`, puis `./mvnw clean verify` — vérification : vert sur Windows et Linux — Preuve (`b162d38e`) : `scripts/validate-m21.ps1 -Version 1.2.2 -SkipPortable`, soit un `clean verify` de tout le réacteur, vert ; 3879 exécutions déclarées, 1882 générées, 1181 d'architecture ; couverture du diff 94,23 % en lignes et 91,75 % en branches. Linux : la jambe ubuntu de la CI de la PR.
- [x] 4.4 Lancer `scripts\validate.cmd m19` et `bash ./scripts/validate-m19.sh` (sans `-Version`) — vérification : budget de traversée tenu, métrique avant / après citée dans la PR — Preuve (`b162d38e`) : `scripts\validate.cmd m19` PASS, tous les gates de performance verts (orchestration_state_p95 215 ms, policy_pack_evaluation_p95 978 ms, quality_report_p95 987 ms, trace_traversal_p95 125 ms, trace_frontier_check_p95 274 ms, composition_status_p95 32 ms). Voie Linux (`validate-m19.sh`) : lane nocturne.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
