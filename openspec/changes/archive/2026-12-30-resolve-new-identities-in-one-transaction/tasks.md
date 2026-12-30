# Tâches : enregistrer les identités neuves d'une lecture en une seule transaction

Constat traité : AUD-PRF-32.

## Précisions de réalisation

- Borne de 1.1, fixée avant la mesure : p95 au plus 60 s pour la première publication avec identités persistantes. La ligne entre dans un commit antérieur à la correction, puis les commits du change sont réunis à l'intégration.
- Accorder le point 5 de l'ADR-0168 : le lot s'enregistre en une transaction, la contrainte persistante arbitre toujours.
- Mesurer seulement le gate de cette ligne ; les validateurs M19 complets sont une vérification de campagne.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Mesurer et reproduire

- [x] 1.1 Ajouter à `docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md` la ligne « première publication avec identités persistantes » et son gate, dans un commit antérieur à 2.1 — vérification : lignes `M19_METRIC` du code non corrigé consignées, aucune ligne existante modifiée
- [x] 1.2 Écrire le test de coût qui compte les transactions de deux projets de tailles différentes — exigence : `entity-identity-persistence` › Les identités neuves d'une lecture sont enregistrées en une transaction ; vérification : `SqliteEntityIdentityBatchCostTest` (à écrire) rouge, une transaction par identité
- [x] 1.3 Écrire le test « source rejetée » — exigence : `entity-identity-persistence` › Une lecture refusée n'enregistre aucune identité ; vérification : rouge, des liaisons restent

## 2. Le port et les stores

- [x] 2.1 Ajouter `putAll` à `EntityIdentityStore`, sans implémentation par défaut, dans `morpheus-store-sqlite` et `morpheus-store-memory` ; compléter les doublures de test de `morpheus-application` — exigence : `entity-identity-persistence` › La liaison enregistrée la première fait autorité ; vérification : `EntityIdentityStoreContractTest` complété, mêmes cas sur les deux stores : lot vide, lot rejoué, collision au milieu, panne au milieu

## 3. La lecture

- [x] 3.1 Donner à `PersistentEntityIdentityResolver` l'exécution d'une lecture : retenue, lot, relecture unique — exigence : `entity-identity-persistence` › La liaison enregistrée la première fait autorité ; vérification : `PersistentEntityIdentityResolverTest` complété, course perdue une fois puis deux, nombre de lectures compté
- [x] 3.2 L'employer dans `ProjectSynchronization`, l'enregistrement placé entre le jugement de la lecture et `publishFull` — exigence : `entity-identity-persistence` › Une lecture refusée n'enregistre aucune identité ; vérification : 1.2 et 1.3 verts, `PersistentIdentityOpenSpecIntegrationTest` vert sans édition
- [x] 3.3 L'employer dans le chemin de `composition sync`, cas d'usage ou commande selon l'ordre d'application — exigence : `entity-identity-persistence` › Les identités neuves d'une lecture sont enregistrées en une transaction ; vérification : `MorpheusCompositionCliTest` vert, une transaction d'identité comptée pour deux providers
- [x] 3.4 Tenir que la production n'emploie que le lot, par une règle ArchUnit sur le constructeur — vérification : violation plantée vue rouge puis retirée, ensemble examiné non vide

## 4. Documentation

- [x] 4.1 Créer et indexer la page durable `entity-identity-persistence` avec ses trois vues, y renvoyer depuis `project-synchronization.md` — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate resolve-new-identities-in-one-transaction --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité et vérifier la destination de chaque vue — vérification : relecture de la page durable
- [x] 5.8 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

Relevé de 5.8, 30 décembre 2026, Windows 10, JDK 21.0.12, arbre du commit du changement : `./mvnw -B -o test -pl
morpheus-architecture-tests -am "-Dtest=*Test,!CoverageQualityGateTest,!ProviderPluginPlatformContractTest"
-Dsurefire.failIfNoSpecifiedTests=false`, `BUILD SUCCESS`, 7 319 tests, 0 échec, 0 erreur, 30 sautés.

Corrections après relecture, 30 décembre 2026 :

- `put` et le mode d'écriture immédiate du résolveur sont retirés ; les tâches 2.1 et 3.1 se lisent avec `putAll` seul et
  `readAndRecord`. `PersistentIdentityOpenSpecIntegrationTest` (3.2) est donc porté sur `readAndRecord`, ses assertions
  inchangées.
- 2.1 : sur SQLite, la panne survenant dans la transaction est prouvée par
  `SqliteEntityIdentityStoreTest#aBatchThatFailsOnItsLastBindingLeavesNone` ; le cas de panne du contrat échoue pendant la
  lecture du lot, avant la transaction.
- 3.4 : la règle porte sur les appelants de `putAll` et sur les opérations du port ; la violation plantée a été vue rouge puis
  retirée.
- 5.8 : sur l'état corrigé, `./mvnw -B -o test` de tous les modules avec les mêmes exclusions, `BUILD SUCCESS`, 7 323 tests,
  0 échec, 0 erreur, 30 sautés ; puis, après `package -DskipTests`, `ProviderPluginPlatformContractTest`, 9 tests verts.
  `CoverageQualityGateTest`, qui lit les rapports d'un `verify` complet, n'est pas lancé.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale et sa page durable.
