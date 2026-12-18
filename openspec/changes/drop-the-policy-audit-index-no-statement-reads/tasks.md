# Tâches : retirer l'index du journal d'audit des policies qu'aucune requête ne lit

Prérequis : le sprint 5 de l'audit du 17/11/2026 (`AUD-PRF-21` à `AUD-PRF-26`) est appliqué ; il modifie les mêmes
fichiers de `morpheus-store-sqlite`, dont `SqlitePolicyPackStore` (`AUD-PRF-22`).

## 1. Garde et reproduction

- [x] 1.1 Extraire le compte du journal d'audit en constante de `SqlitePolicyPackStore` et ajouter à
  `SqliteQueryPlanGuardTest.GUARDED` la page (`AUDIT_PAGE_SQL`, recherche `idx_policy_audit_pack_order`) et le compte
  (D2) — exigence : `sqlite-index-coverage` › Le journal d'audit des policies n'est indexé que par sa clé d'ordre ;
  vérification : la garde passe sur le schéma actuel, et échoue en nommant la requête quand
  `idx_policy_audit_pack_order` est retiré d'une base de test (violation plantée consignée dans la PR, puis retirée)
  - Preuve (18/12/2026) : `AUDIT_COUNT_SQL` extrait ; entrées `policy-audit.page` et `policy-audit.count` de `GUARDED` (terme de recherche `idx_policy_audit_pack_order`), garde verte sur le schéma actuel ; violation plantée (index d'ordre renommé dans `V021`, puis retiré) : échec nommé « policy-audit.page: no line of the plan searches on idx_policy_audit_pack_order, policy-audit.count: … » ; avec les colonnes de l'index permutées, « policy-audit.page: USE TEMP B-TREE FOR ORDER BY ».
- [x] 1.2 Inverser l'assertion de `SqliteSchemaMigrationTest` sur `idx_policy_audit_pack` (`assertFalse`) — exigence :
  même exigence, scénario « Une base neuve ne porte pas l'index retiré » ; vérification : le test échoue avant 2.1
  - Preuve (18/12/2026) : `assertFalse(idx_policy_audit_pack)` et `assertTrue(idx_policy_audit_pack_order)` ; échec constaté avant 2.1 (`SqliteSchemaMigrationTest:127 expected: <false> but was: <true>`), vert après.
- [x] 1.3 Écrire dans `SqlitePolicyAuditPageTest` un cas qui ouvre une base au niveau de schéma précédant la
  migration, avec un journal sur plusieurs packs, et relit les pages et le compte après l'ouverture (test à écrire) —
  exigence : même exigence, scénario « Une base mise à niveau perd l'index et garde son journal » ; vérification :
  l'absence d'index échoue avant 2.1, les pages et le compte sont identiques avant et après
  - Preuve (18/12/2026) : `SqlitePolicyAuditPageTest#anUpgradedDatabaseLosesTheUnreadIndexAndKeepsEveryPageAndCount` (deux packs de 30 et 11 enregistrements, pages de sept et comptes lus avant, base ramenée au niveau précédent par recréation de l'index et retrait de la ligne 27 du registre, puis relus après l'ouverture) ; échec constaté avant 2.1 (« opening the database applies the removal »), vert après.
- [x] 1.4 Écrire un test d'insertion d'un enregistrement d'audit pour un pack absent sur une base migrée (test à
  écrire) — exigence : même exigence, scénario « Un enregistrement sans pack reste refusé » ; vérification : refus
  constaté par le message de contrainte, journal inchangé
  - Preuve (18/12/2026) : `SqlitePolicyAuditPageTest#anAuditRecordOfAPackThatDoesNotExistIsStillRefused` (clés étrangères actives, `FOREIGN KEY constraint failed`, journal de trois enregistrements inchangé) ; vert avant et après 2.1.

## 2. Migration

- [x] 2.1 Ajouter la migration `DROP INDEX idx_policy_audit_pack;` au numéro suivant la dernière migration présente,
  avec le commentaire de `V023`, l'entrée de `SqliteSchemaManager.MIGRATIONS` et l'avancée de
  `SUPPORTED_SCHEMA_VERSION` (D1) — exigence : même exigence ; vérification : tests de 1.2 à 1.4 verts,
  `ReleasedSchemaUpgradeTest` vert
  - Preuve (18/12/2026) : `V027__drop_unread_policy_audit_index.sql`, entrée 27 de `SqliteSchemaManager.MIGRATIONS`, `SUPPORTED_SCHEMA_VERSION` à 27 ; tests de 1.2 à 1.4 et `ReleasedSchemaUpgradeTest` verts.
- [x] 2.2 Épingler l'empreinte canonique de la migration dans `SqliteMigrationChecksumGoldenTest` — exigence :
  `sqlite-schema-history` › Released migrations are pinned ; vérification : le test, rouge après 2.1, repasse
  - Preuve (18/12/2026) : empreinte LF de `V027` épinglée ; `SqliteMigrationChecksumGoldenTest` rouge sans l'entrée (`expected: <27> but was: <26>`), vert avec.
- [x] 2.3 Vérifier que `SqliteIndexRedundancyTest` et les tests de parité de persistance passent sans modification —
  exigence : `sqlite-index-coverage` › Removing a repeated index MUST NOT change what the store accepts, refuses or
  returns ; vérification : `./mvnw test -pl morpheus-store-sqlite`
  - Preuve (18/12/2026) : `./mvnw -o test -pl morpheus-store-sqlite -am -Dtest='com/morpheus/store/sqlite/**/*Test'` : 334 exécutions, 0 échec, 1 ignorée (`SqliteDatabaseLeaseTest`, selon la plateforme), dont `SqliteIndexRedundancyTest` et les tests de parité, non modifiés ; `PolicyPersistenceParityTest` et `PolicyAuditOrderTest` verts côté architecture.

## 3. Documentation durable

- [x] 3.1 Ajouter la migration et le schéma atteint au guide de mise à niveau le plus récent de `docs/user/` —
  exigence : `schema-upgrade-guidance` › The latest upgrade guide SHALL state the schema version the code supports ;
  vérification : `UpgradeGuideCoherenceTest`, `UserDocumentationSpeaksOfTheInstalledProductTest`
  - Preuve (18/12/2026) : `UPGRADE_1_2_2.md` (V027 listée, schéma atteint V027, paragraphe de la migration, exemples de sauvegarde et de refus), `docs/user/README.md` ; `UpgradeGuideCoherenceTest` et `UserDocumentationSpeaksOfTheInstalledProductTest` verts.
- [x] 3.2 Mettre à jour `docs/developer/POLICY_PLATFORM.md` (migrations), `docs/developer/specifications/sqlite-index-coverage.md`
  (exigence, traçabilité) et `docs/developer/specifications/policy-audit-order.md` (index du journal) — vérification :
  `RepositoryDocumentationCoherenceTest`
  - Preuve (18/12/2026) : `POLICY_PLATFORM.md`, `sqlite-index-coverage.md` (R6, V027), `policy-audit-order.md`, `schema-upgrade-guidance.md` (exemple de refus) ; `RepositoryDocumentationCoherenceTest` vert.

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate drop-the-policy-audit-index-no-statement-reads --strict` — vérification : aucun
  avertissement
  - Preuve (18/12/2026) : `openspec validate drop-the-policy-audit-index-no-statement-reads --strict` : « Change … is valid ».
- [x] 4.2 Compléter la matrice de traçabilité de `docs/developer/specifications/sqlite-index-coverage.md` (exigence →
  scénario → D1/D2 → tâche → test) — vérification : chaque scénario a sa preuve
  - Preuve (18/12/2026) : quatre lignes R6 ajoutées à la matrice de `docs/developer/specifications/sqlite-index-coverage.md`, une par scénario, avec sa preuve.
- [x] 4.3 Lancer `./mvnw clean verify` (le module SQLite, `UpgradeGuideCoherenceTest` et les tests de cohérence documentaire en font partie) — vérification : vert, comptes d'exécution non inférieurs aux clés de `config/m21-quality-ratchets.properties`
  Preuve : `scripts/validate-m21.ps1 -Version 1.2.2` à `c568de95`, soit un `clean verify` de tout le réacteur, vert (Windows) : 3988 exécutions déclarées pour 3801, 1882 générées pour 1872, 1240 d'architecture pour 1141, couverture agrégée 0,934785 en lignes et 0,820421 en branches ; couverture du diff 95,24 % en lignes et 86,36 % en branches.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire `openspec/specs/sqlite-index-coverage/spec.md` et sa page durable.
