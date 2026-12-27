# Tâches : enregistrer les identités neuves d'une lecture en une seule transaction

Constat traité : AUD-PRF-32.

## 1. Mesurer et reproduire

- [ ] 1.1 Ajouter à `docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md` la ligne « première publication avec identités persistantes » et son gate, dans un commit antérieur à 2.1 — vérification : lignes `M19_METRIC` du code non corrigé consignées, aucune ligne existante modifiée
- [ ] 1.2 Écrire le test de coût qui compte les transactions de deux projets de tailles différentes — exigence : `entity-identity-persistence` › Les identités neuves d'une lecture sont enregistrées en une transaction ; vérification : `SqliteEntityIdentityBatchCostTest` (à écrire) rouge, une transaction par identité
- [ ] 1.3 Écrire le test « source rejetée » — exigence : `entity-identity-persistence` › Une lecture refusée n'enregistre aucune identité ; vérification : rouge, des liaisons restent

## 2. Le port et les stores

- [ ] 2.1 Ajouter `putAll` à `EntityIdentityStore`, sans implémentation par défaut, dans `morpheus-store-sqlite` et `morpheus-store-memory` ; compléter les doublures de test de `morpheus-application` — exigence : `entity-identity-persistence` › La liaison enregistrée la première fait autorité ; vérification : `EntityIdentityStoreContractTest` complété, mêmes cas sur les deux stores : lot vide, lot rejoué, collision au milieu, panne au milieu

## 3. La lecture

- [ ] 3.1 Donner à `PersistentEntityIdentityResolver` l'exécution d'une lecture : retenue, lot, relecture unique — exigence : `entity-identity-persistence` › La liaison enregistrée la première fait autorité ; vérification : `PersistentEntityIdentityResolverTest` complété, course perdue une fois puis deux, nombre de lectures compté
- [ ] 3.2 L'employer dans `ProjectSynchronization`, l'enregistrement placé entre le jugement de la lecture et `publishFull` — exigence : `entity-identity-persistence` › Une lecture refusée n'enregistre aucune identité ; vérification : 1.2 et 1.3 verts, `PersistentIdentityOpenSpecIntegrationTest` vert sans édition
- [ ] 3.3 L'employer dans le chemin de `composition sync`, cas d'usage ou commande selon l'ordre d'application — exigence : `entity-identity-persistence` › Les identités neuves d'une lecture sont enregistrées en une transaction ; vérification : `MorpheusCompositionCliTest` vert, une transaction d'identité comptée pour deux providers
- [ ] 3.4 Tenir que la production n'emploie que le lot, par une règle ArchUnit sur le constructeur — vérification : violation plantée vue rouge puis retirée, ensemble examiné non vide

## 4. Documentation

- [ ] 4.1 Créer et indexer la page durable `entity-identity-persistence` avec ses trois vues, y renvoyer depuis `project-synchronization.md` — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate resolve-new-identities-in-one-transaction --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité et vérifier la destination de chaque vue — vérification : relecture de la page durable
- [ ] 5.3 Lancer `./mvnw clean verify` sous Windows — vérification : arbre, date, décomptes de tests, sautés compris
- [ ] 5.4 Lancer `./mvnw clean verify` sous Linux — vérification : idem
- [ ] 5.5 Lancer `scripts/validate-m19.ps1` — vérification : métrique d'avant et d'après la correction consignée
- [ ] 5.6 Lancer `scripts/validate-m19.sh` — vérification : idem
- [ ] 5.7 Lancer `archgate check` dans un clone LF — vérification : nombre de règles et résultat

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale et sa page durable.
