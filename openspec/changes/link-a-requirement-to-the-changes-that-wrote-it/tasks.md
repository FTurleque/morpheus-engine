# Tâches : relier une exigence aux changements qui l'ont écrite

## 1. Préalables

- [ ] 1.1 Rédiger l'ADR de D1 et obtenir son acceptation par le mainteneur — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : statut « acceptée »,
  `archgate check`
- [ ] 1.2 Vérifier que `give-the-archive-its-own-ingestion-budget` est livré et que le niveau de schéma de la dernière version publiée est déclaré —
  exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : `ReleasedSchemaLevelsDeclarationTest`

## 2. Domaine et publication

- [ ] 2.1 Écrire les tests puis les types de `com.morpheus.domain.requirement` — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : ancienne identité présente si et
  seulement si la nature est un renommage, dans les deux sens
- [ ] 2.2 Ajouter `RequirementHistory` à `NormalizedProjectContent` et `SnapshotBusinessContent`, sans changer les fabriques — exigence :
  Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : une écriture d'un changement actif ou inconnu est refusée ; `withoutArchivedChanges` n'en garde aucune
- [ ] 2.3 Transmettre l'historique dans la publication, l'ingestion et la composition — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit, Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré ; vérification : deux
  providers de même clé gardent deux historiques

## 3. Provider OpenSpec

- [ ] 3.1 Écrire `OpenSpecArchivedRequirementReaderTest` : quatre natures, bloc de code, titre hors section, renommage incomplet, scénario sans
  `THEN`, fichier non UTF-8 — exigence : Lire les écritures archivées ne refuse aucune archive aujourd'hui publiée ; vérification : échoue avant l'implémentation
- [ ] 3.2 Écrire le lecteur sur les motifs et la clé partagés, dans la session de l'archive — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit, Lire les écritures archivées ne refuse aucune archive aujourd'hui publiée ; vérification : 3.1
  passe ; les tests de `OpenSpecRequirementDeltaReader` sont inchangés
- [ ] 3.3 Rendre la couverture `PARTIAL` pour un élément écarté ou une archive hors budget — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : budget à la borne
  puis au-delà
- [ ] 3.4 Compléter `ProviderAntiLockInTest` pour les deux providers sans archive — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : aucune couverture déclarée

## 4. Persistance

- [ ] 4.1 Écrire la migration additive, ses contraintes et son index — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : violations de contrainte plantées, plan de
  lecture sans parcours de table
- [ ] 4.2 Écrire et lire l'historique dans SQLite et en mémoire, avec la lecture ciblée du port — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : parité, base
  rouverte, `SqliteSnapshotBusinessContentReadCostTest`
- [ ] 4.3 Compléter la mise à niveau depuis chaque niveau publié — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit ; vérification : `ReleasedSchemaUpgradeTest`, contenu ancien
  intact et historique non lu

## 5. Lecture

- [ ] 5.1 Écrire `RequirementHistoryQueryServiceTest` : renommage, reprise de l'ancien titre, boucle, borne et borne plus un — exigence : Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré ;
  vérification : échoue avant l'implémentation
- [ ] 5.2 Ajouter un cas par raison d'origine inconnue, l'origine prouvée et deux changements du même jour — exigence : L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée ; vérification :
  aucune raison ne donne `KNOWN`
- [ ] 5.3 Écrire `RequirementHistoryQueryService` — exigence : Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré, L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée ; vérification : 5.1 et 5.2 passent sur les deux stores

## 6. Surfaces

- [ ] 6.1 CLI : `requirements history`, son chemin dans `CliCommandPaths` et son aide — exigence : L'historique d'une exigence se lit de la même façon sur chaque surface ; vérification : succès, codes de refus
- [ ] 6.2 MCP : `get_requirement_history` au profil `core`, schéma fermé — exigence : L'historique d'une exigence se lit de la même façon sur chaque surface ; vérification :
  `EveryServedToolBelongsToAProfileTest`, transcription du catalogue
- [ ] 6.3 HTTP : route, service, table des routes et rôle READ — exigence : L'historique d'une exigence se lit de la même façon sur chaque surface ; vérification : `200`, `400`, `404`, `409`, et les rôles READ,
  WRITE et ADMIN à distance
- [ ] 6.4 Manifeste et OpenAPI, avec les schémas de réponse — exigence : L'historique d'une exigence se lit de la même façon sur chaque surface ; vérification : gates de convergence dans les deux sens
- [ ] 6.5 Comparer les trois réponses — exigence : L'historique d'une exigence se lit de la même façon sur chaque surface ; vérification : `RequirementHistoryIsAnsweredAlikeTest`, base sans écriture après lecture

## 7. Mesure

- [ ] 7.1 Mesurer durée de `sync --force`, taille de la base et lecture d'un historique, avant et après, à chaud — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit, L'historique d'une exigence se lit de la même façon sur chaque surface ;
  vérification : relevé daté dans la page durable ; validateur M19

## 8. Documentation

- [ ] 8.1 Créer la page durable avec exigences, matrice et six vues, et l'inscrire à l'index — exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit à Lire les écritures archivées ne refuse aucune archive aujourd'hui publiée ; vérification :
  diagrammes rendus
- [ ] 8.2 Mettre à jour les pages listées dans la conception, dont `sync --force` au guide de mise à niveau et la recompilation des plugins —
  exigence : Une publication enregistre ce que chaque changement archivé déclare avoir écrit, L'historique d'une exigence se lit de la même façon sur chaque surface ; vérification : `RepositoryDocumentationCoherenceTest`

## 9. Vérification finale

- [ ] 9.1 `openspec validate link-a-requirement-to-the-changes-that-wrote-it --strict`
- [ ] 9.2 `./mvnw clean verify` sous Windows
- [ ] 9.3 `./mvnw clean verify` sous Linux
- [ ] 9.4 `./mvnw dependency:analyze`
- [ ] 9.5 `archgate check`
- [ ] 9.6 Validateur M19, puis M28 avec la version courante

## Workflow follow-up

- [ ] Appliquer après `give-the-archive-its-own-ingestion-budget` et `answer-an-absent-project-or-change-the-same-way-everywhere`
