# Proposition : exiger un snapshot existant pour tout état de composition

## Why

La table `composition_snapshot_state` (migration `V012__multi_provider_composition.sql`) porte `snapshot_id TEXT PRIMARY
KEY` sans `FOREIGN KEY` vers `knowledge_snapshots(id)`. Ses trois tables filles (`composition_provider_state`,
`composition_conflict`, `composition_conflict_candidate`) référencent en cascade l'état de composition, jamais le
snapshot. `SqliteCompositionStateStore.save` ne vérifie pas l'existence du snapshot : il supprime l'état précédent, puis
insère l'état, ses fournisseurs et ses conflits. `MemoryCompositionStateStore.save` fait `states.put` sur une
`LinkedHashMap` et n'a aucune référence à un store de snapshots. Les deux stores acceptent donc un état de composition
pour un snapshot qui n'existe pas, et ce défaut n'est visible d'aucune surface.

Toutes les autres tables rattachées à un snapshot déclarent la clé étrangère (`snapshot_specification_versions`,
`snapshot_traceability_links`, `snapshot_external_references`, `snapshot_business_content`, V004 à V007), et les stores de
références externes et de traçabilité refusent un snapshot inconnu avec un message nommé, en mémoire comme en SQLite
(`snapshot not found for external reference: …`, `snapshot not found for traceability link: …`). L'état de composition
est la seule donnée de snapshot qui échappe à cette règle.

Preuve : constat daté du 15/12/2026 sur `6d062450` (design.md, Contexte) — un `INSERT` direct dans
`composition_snapshot_state` d'un identifiant absent de `knowledge_snapshots` est accepté par SQLite 3.54.1 avec
`PRAGMA foreign_keys = ON`, et `PRAGMA foreign_key_list(composition_snapshot_state)` ne rend aucune ligne. Le défaut a
été relevé pendant le sprint 2 de l'audit du 17/11/2026, par les tests de `morpheus-store-sqlite`.

## What Changes

- **Schéma SQLite** : une migration reconstruit les quatre tables de composition (SQLite ne sait pas ajouter une clé
  étrangère à une table existante) et déclare `FOREIGN KEY (snapshot_id) REFERENCES knowledge_snapshots(id) ON DELETE
  CASCADE` sur `composition_snapshot_state`. Les états existants dont le snapshot existe sont conservés avec leurs
  fournisseurs, conflits et candidats ; les états sans snapshot sont retirés (design.md, D2).
- **Refus nommé, deux stores** : `save` refuse un snapshot inconnu par `KnowledgeStoreException` de message
  `snapshot not found for composition state: <snapshotId>`, avant toute écriture. `find` d'un snapshot inconnu continue de
  rendre un résultat vide.
- **Store mémoire** : `MemoryCompositionStateStore` reçoit le `SpecificationKnowledgeStore` qui porte les snapshots,
  comme `MemoryExternalReferenceStore` et `MemoryTraceabilityStore`. **BREAKING** pour le code qui construit ce store
  sans argument (6 sites, tous des tests ; `morpheus-store-memory` est un outil de test, non livré au produit).
- **Parité** : un test de parité tient les deux stores sur les mêmes scénarios (`*PersistenceParityTest`).
- **Version de schéma** : `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION` avance d'un cran ; le guide
  `docs/user/UPGRADE_1_2_2.md` décrit la migration, car la 1.2.2 n'est pas publiée.
- Aucune surface CLI, MCP ou HTTP ne change : `contracts/public-surfaces.tsv` et l'OpenAPI restent intacts.

## Capabilities

### New Capabilities
- `composition-state-snapshot-integrity` : un état de composition n'existe que pour un snapshot existant, dans les deux
  stores et dans le schéma SQLite, et la migration qui l'impose ne perd que ce qui n'a pas de snapshot.

### Modified Capabilities

## Périmètre et exclusions

**Inclus :** `SqliteCompositionStateStore`, `MemoryCompositionStateStore`, la migration, `SqliteSchemaManager`, les tests
de ces deux stores et ceux qui les construisent, un test de parité, le guide de mise à niveau, la page durable de la
capacité.

**Exclus :**
- les autres tables de composition (identités d'entités, références externes) : elles portent déjà leur clé étrangère ;
- l'existence des fournisseurs référencés par `composition_provider_state.provider_id` et `selected_provider_id` : ce
  sont des identifiants de configuration, pas des lignes d'une table ;
- le moment où `composition sync` publie le snapshot puis enregistre son état (`MorpheusCompositionCli.sync`) : l'ordre
  actuel (publication, puis `save`) satisfait déjà la règle, aucun appelant de production ne change ;
- toute modification du cycle de vie des snapshots : aucun code ne supprime un snapshot ou un projet aujourd'hui, la
  cascade n'est qu'une garantie du schéma.

## Acteurs et surfaces concernés

Le mainteneur et l'auteur d'un store tiers (le port `CompositionStateStore` n'a pas de signature nouvelle) ; l'opérateur
d'une base existante, qui subit la migration à la première ouverture ; la CI, par les tests de parité et de mise à
niveau. La commande `composition sync` et ses jumeaux HTTP et MCP ne changent pas.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| `composition_snapshot_state` n'a aucune clé étrangère | existant vérifié | `V012__multi_provider_composition.sql`, `PRAGMA foreign_key_list` rend 0 ligne (design.md, Contexte) |
| `SqliteCompositionStateStore.save` ne vérifie pas le snapshot | existant vérifié | lecture de la classe, `save` → `deleteExisting`, `insertSnapshot` |
| `MemoryCompositionStateStore` accepte tout `KnowledgeSnapshotId` | existant vérifié | lecture de la classe ; `MemoryCompositionStateStoreTest` sauve `identity(1)` sans snapshot |
| Les stores de références externes et de traçabilité refusent un snapshot inconnu par un message nommé | existant vérifié | `MemoryExternalReferenceStore.requireSnapshot`, `SqliteExternalReferenceStore.requireSnapshot`, `MemoryTraceabilityStore`, `SqliteTraceabilityStore` |
| Le seul appelant de production de `save` publie le snapshot avant | existant vérifié | `MorpheusCompositionCli.sync`, lignes 108 à 117 |
| Aucun code de production ne supprime un snapshot ou un projet | existant vérifié | aucune occurrence de `DELETE FROM knowledge_snapshots` ni de `DELETE FROM projects` dans `src/main` |
| Une reconstruction des quatre tables conserve les données valides sous `foreign_keys = ON`, dans une transaction | existant vérifié | sondage du 15/12/2026 sur SQLite 3.54.1 (design.md, D1) |
| Les états sans snapshot sont retirés par la migration | décision | design.md, D2 |
| Le refus d'un état sans snapshot suit le message et l'exception des stores voisins | décision | design.md, D3 |
| Pas d'ADR | décision | design.md, D6 |

## Impact

- Modules : `morpheus-store-sqlite` (migration, `SqliteSchemaManager`, store), `morpheus-store-memory` (store),
  `morpheus-architecture-tests` (parité), tests de `morpheus-api`, `morpheus-mcp` et `morpheus-architecture-tests` qui
  sauvent un état (inventaire en tâche 1.1).
- Contrats : aucun. Un refus nouveau n'est atteignable depuis aucune surface publique tant que l'appelant publie son
  snapshot avant d'enregistrer son état.
- Schéma : une migration de plus ; `released-schema-levels.properties` ne change pas (la 1.2.2 n'est pas publiée, aucune
  version publiée ne livre ce niveau) ; `docs/user/UPGRADE_1_2_2.md` change.
- Tests d'architecture : aucun test n'est affaibli. Le test de parité ajouté est du code de test ; si un test existant
  doit changer de construction du store mémoire, la justification de PR le dit (`.claude/rules/governance.md`).
- Gate de gouvernance : `SqliteMigrationChecksumGoldenTest` épingle l'empreinte de la nouvelle migration.
- Couverture : le refus est testé dans `morpheus-store-sqlite` et `morpheus-store-memory`, les modules qui portent le
  code, pour ne pas faire monter le crédit emprunté (`.claude/rules/testing.md`).
- Dépendances entre changements : `drop-the-policy-audit-index-no-statement-reads` et
  `page-portfolio-references-in-the-store` ajoutent aussi une migration ; le numéro de celle-ci suit la dernière migration
  présente à l'application, et les trois changements ne s'appliquent pas en parallèle sur `SqliteSchemaManager`.
  `decide-each-persistence-invariant-once-outside-the-stores` classera le message nouveau parmi les refus propres au
  stockage (existence d'une ligne).
- ADR : aucun proposé (design.md, D6).

## Questions ouvertes

- **Q1 (mainteneur)** : la migration retire-t-elle silencieusement les états sans snapshot (décision par défaut, D2) ou
  doit-elle échouer avec un message qui compte les orphelins ? Recommandation : retirer, la copie de pré-migration
  conserve les lignes et le guide le dit.
- **Q2 (mainteneur)** : le store mémoire prend-il le `SpecificationKnowledgeStore` en paramètre (décision par défaut, D3,
  comme ses jumeaux) ou le port `CompositionStateStore` gagne-t-il une méthode d'existence ? Recommandation : le
  paramètre, aucun port ne change.
