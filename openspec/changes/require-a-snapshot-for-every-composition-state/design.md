# Conception : exiger un snapshot existant pour tout état de composition

Étiquettes : [EXISTANT VÉRIFIÉ], [DÉCISION], [PROPOSITION], [QUESTION]. Les décisions D1 à D7 sont prises par défaut sur
la recommandation consignée ; Q1 et Q2 (proposal.md) sont tranchées par le mainteneur.

## Contexte

Motivation : voir proposal.md, section Why. État vérifié le 15/12/2026 sur `6d062450` (`origin/main`).

- [EXISTANT VÉRIFIÉ] `V012__multi_provider_composition.sql` crée `composition_snapshot_state(snapshot_id TEXT PRIMARY KEY,
  primary_provider_id TEXT NOT NULL)` sans clé étrangère. `composition_provider_state` et `composition_conflict`
  référencent `composition_snapshot_state(snapshot_id)` `ON DELETE CASCADE` ; `composition_conflict_candidate`
  référence `composition_conflict(conflict_id)` `ON DELETE CASCADE`. `V020__composition_precedence_recorded.sql` ne fait
  qu'un `UPDATE` de valeur : aucune migration n'a touché ces tables depuis.
- [EXISTANT VÉRIFIÉ] **Constat daté, schéma.** Sondage hors dépôt du 15/12/2026 : SQLite 3.54.1 (celle de
  `sqlite-jdbc` 3.54.1.0), `PRAGMA foreign_keys = ON`, `V001` puis `V012` rejoués dans une base mémoire sans aucun
  snapshot. Résultat : `snapshots=0`, `orphan states accepted=1` (un `INSERT` dans `composition_snapshot_state` et un
  dans `composition_provider_state` pour `'no-such-snapshot'` réussissent), `foreign keys on
  composition_snapshot_state=0`. La clé étrangère est active sur les connexions des stores
  (`SqliteCompositionStateStore.configure`, `SqliteDatabaseSecurity.configureSecureDefaults`) : l'absence de refus vient
  du schéma, pas de la configuration.
- [EXISTANT VÉRIFIÉ] **Constat daté, store SQLite.** `SqliteCompositionStateStore.save` (lignes 38 à 49) enchaîne
  `deleteExisting`, `insertSnapshot`, `insertProviders`, `insertConflicts` dans une transaction, sans lire
  `knowledge_snapshots`. Son `find` ne lit que `composition_snapshot_state` et ses filles.
- [EXISTANT VÉRIFIÉ] **Constat daté, store mémoire.** `MemoryCompositionStateStore` n'a pas de constructeur et garde une
  `LinkedHashMap<KnowledgeSnapshotId, CompositionSnapshotState>` ; `save` fait `states.put(state.snapshotId(), state)`.
  `MemoryCompositionStateStoreTest` sauve des états pour `identity(1)` et `identity(2)` sans qu'aucun snapshot existe.
- [EXISTANT VÉRIFIÉ] Le patron voisin : `MemoryExternalReferenceStore(SpecificationKnowledgeStore snapshots)` et
  `MemoryTraceabilityStore(SpecificationKnowledgeStore snapshots)` appellent `snapshots.findSnapshot(id)` et lèvent
  `KnowledgeStoreException("snapshot not found for external reference: " + id)` (traçabilité : `… for traceability
  link: …`) ; leurs jumeaux SQLite font `SELECT 1 FROM knowledge_snapshots WHERE id = ?` et lèvent le même message
  (`SqliteExternalReferenceStore.requireSnapshot`, `SqliteTraceabilityStore`). Les deux tables portent aussi la clé
  étrangère (V005, V006).
- [EXISTANT VÉRIFIÉ] Appelant de production : `MorpheusCompositionCli.sync` publie le snapshot par
  `ObservedProjectSnapshotPublisher.publishFull` (lignes 108 à 115), puis appelle `runtime.compositions().save(state)` avec
  `imported.snapshot().id()` (lignes 116 et 117). Le snapshot existe donc déjà quand l'état est enregistré ; les runtimes
  de la CLI, de l'API et du MCP ouvrent une seule connexion par opération (`SqliteOperationRuntime`).
- [EXISTANT VÉRIFIÉ] Aucune instruction `DELETE FROM knowledge_snapshots` ni `DELETE FROM projects` dans `src/main` : un
  snapshot n'est jamais supprimé, il passe à `RETIRED`.
- [EXISTANT VÉRIFIÉ] Le mécanisme de migration : `SqliteSchemaManager.MIGRATIONS` liste les scripts, `migrate` les
  applique dans **une seule transaction** (`SqliteTransactionRunner.runVoid`), après `SqlitePreMigrationCopy.keepIfTheSchemaWillAdvance`
  qui garde une copie vérifiée de la base quand le schéma avance. `PRAGMA foreign_keys = ON` est posé **avant** la
  migration (`SqliteStoreConnection.open` appelle `prepare` avant `migrate`). Aucune migration existante ne reconstruit une
  table (aucun `RENAME` ni `DROP TABLE` dans `db/migration/`).
- [EXISTANT VÉRIFIÉ] Dernière migration : `V024` (`SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`, à relire dans la
  constante). La version du réacteur est `1.2.2`, non publiée (tags `v1.2.0` et `v1.2.1` seulement ;
  `released-schema-levels.properties` s'arrête à `1.2.1=20`).
- [EXISTANT VÉRIFIÉ] Les tests de mise à niveau écrivent déjà de l'état de composition : `ReleasedSchemaUpgradeTest.writeComposition`
  (une ligne d'état, deux fournisseurs) pour chaque niveau publié, relu par les stores
  (`released-schema-upgrade` › What an upgraded database held SHALL be read back through the store).
  `SqliteCompositionResolutionMigrationTest` insère `'s'` dans `composition_snapshot_state` par une connexion JDBC
  nue (clés étrangères inactives par défaut).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `composition-state-snapshot-integrity` | A composition state SHALL be saved only for a snapshot that exists | D3, D4, Traitements, Gestion des erreurs |
| `composition-state-snapshot-integrity` | Reading the composition state of an unknown snapshot SHALL answer empty | D4 |
| `composition-state-snapshot-integrity` | The SQLite schema SHALL tie every composition state to its snapshot | D1, Persistance |
| `composition-state-snapshot-integrity` | The migration SHALL keep the composition state of every existing snapshot | D1, Compatibilité |
| `composition-state-snapshot-integrity` | The migration SHALL remove only the composition state that has no snapshot | D2, Compatibilité |

## Composants et frontières

Question : qui connaît l'existence d'un snapshot, pour chacun des deux stores ?

```mermaid
flowchart LR
    subgraph Existant
        P0[CompositionStateStore<br/>port application] --> M0[MemoryCompositionStateStore<br/>aucun accès aux snapshots]
        P0 --> S0[SqliteCompositionStateStore<br/>aucune lecture de knowledge_snapshots]
    end
    subgraph Cible
        P1[CompositionStateStore<br/>signatures inchangées] --> M1[MemoryCompositionStateStore<br/>reçoit SpecificationKnowledgeStore]
        P1 --> S1[SqliteCompositionStateStore<br/>requireSnapshot + clé étrangère]
        M1 -->|findSnapshot| K[SpecificationKnowledgeStore<br/>port application]
        S1 -->|SELECT 1 FROM knowledge_snapshots| T[(knowledge_snapshots)]
    end
```

Exigence : `composition-state-snapshot-integrity` › A composition state SHALL be saved only for a snapshot that exists.
Aucune frontière ne bouge : `morpheus-store-memory` dépend déjà de l'application et reçoit déjà ce port dans deux de ses
stores ; `com.morpheus.store.sqlite.adapter` n'ajoute ni moniteur ni dépendance (`SqliteStoreAdapterHoldsNoMonitorArchitectureTest`).
`SqliteConnectionScopeUseArchitectureTest` nomme déjà les deux stores : la construction n'ajoute aucun site.

## Modèle de domaine et invariants

Le domaine ne change pas. `CompositionSnapshotState(snapshotId, primaryProviderId, providers, conflicts)` garde ses
invariants de constructeur. Nouvel invariant de persistance : **un état de composition référence un snapshot stocké**.
Il est tenu deux fois pour SQLite — par `requireSnapshot` (refus nommé) et par la clé étrangère (garantie du schéma, y
compris pour un écrivain qui contourne le store) — et une fois en mémoire, par `requireSnapshot` seul.

## Traitements et interactions

Question : dans quel ordre `save` contrôle-t-il et écrit-il après le changement ?

```mermaid
sequenceDiagram
    participant A as appelant (composition sync)
    participant S as store (mémoire ou SQLite)
    participant K as snapshots
    A->>S: save(state)
    S->>S: requireNonNull(state)
    S->>K: le snapshot de l'état existe-t-il ?
    alt snapshot absent
        S-->>A: KnowledgeStoreException "snapshot not found for composition state: id"
        Note over S: rien n'est écrit, aucun état n'est remplacé
    else snapshot présent
        S->>S: SQLite : deleteExisting, insertSnapshot, insertProviders, insertConflicts (une transaction)
        S->>S: mémoire : states.put
        S-->>A: succès
    end
```

Exigences : `A composition state SHALL be saved only for a snapshot that exists`, `Reading the composition state of an
unknown snapshot SHALL answer empty`. En SQLite, la lecture d'existence a lieu **dans** la transaction de `save`, avant
`deleteExisting` : un refus ne laisse ni suppression ni insertion (`SqliteTransactionRunner` relance une
`RuntimeException` après retour arrière). `find` ne contrôle rien.

## États et transitions

Sans objet : l'état de composition n'a pas de cycle de vie propre ; il suit celui du snapshot qu'il décrit, que ce
changement ne touche pas.

## Contrats d'interface

Sans objet : aucune ligne de `contracts/public-surfaces.tsv` ni d'OpenAPI ne change, et aucune surface publique ne peut
atteindre le refus tant que l'appelant publie le snapshot avant son état (Contexte). Le message du refus est un contrat
de store, lu par les tests de parité ; il n'est pas une réponse documentée.

## Persistance et intégrité

```mermaid
erDiagram
    knowledge_snapshots ||--o| composition_snapshot_state : "snapshot_id (clé étrangère, cascade) — cible"
    composition_snapshot_state ||--o{ composition_provider_state : "snapshot_id, cascade"
    composition_snapshot_state ||--o{ composition_conflict : "snapshot_id, cascade"
    composition_conflict ||--o{ composition_conflict_candidate : "conflict_id, cascade"
```

Dans l'existant, la première relation n'existe pas ; les trois autres sont celles de `V012`.

**Migration** (numéro : celui qui suit la dernière migration présente lors de l'application, `V025` sur l'arbre actuel ;
nom de fichier `V025__composition_state_snapshot_key.sql`, nom de ledger `composition-state-snapshot-key`). Contenu,
éprouvé le 15/12/2026 sur SQLite 3.54.1 avec `foreign_keys = ON`, dans une transaction, sur une base portant un état
valide et un état orphelin (chacun avec fournisseur, conflit et candidat) :

1. créer les quatre tables sous un nom provisoire (`composition_snapshot_state_next`, `composition_provider_state_next`,
   `composition_conflict_next`, `composition_conflict_candidate_next`), avec les colonnes de `V012` et, sur la première,
   `FOREIGN KEY (snapshot_id) REFERENCES knowledge_snapshots(id) ON DELETE CASCADE` ; les filles référencent la table
   provisoire de leur parent ;
2. copier dans l'ordre parent puis filles, chaque `INSERT … SELECT` filtré sur le parent déjà copié
   (`snapshot_id IN (SELECT id FROM knowledge_snapshots)` pour l'état ; `IN (SELECT snapshot_id FROM
   composition_snapshot_state_next)` pour fournisseurs et conflits ; `conflict_id IN (SELECT conflict_id FROM
   composition_conflict_next)` pour les candidats), `conflict_id` copié explicitement ;
3. `DROP TABLE` des quatre anciennes, **filles d'abord** (candidats, conflits, fournisseurs, état) : supprimer le parent
   avec ses filles encore présentes ferait cascader la suppression implicite et perdrait les données ;
4. `ALTER TABLE … RENAME TO` des quatre tables provisoires vers leur nom d'origine : SQLite réécrit les clauses
   `REFERENCES` des filles vers le nom final ;
5. recréer `composition_conflict_unique` (supprimé avec l'ancienne table `composition_conflict`).

Résultat du sondage : un état et ses filles conservés, l'orphelin et les siennes retirés, `PRAGMA foreign_key_list` rend
`knowledge_snapshots(id)` pour l'état et le parent provisoire renommé pour les filles, `PRAGMA foreign_key_check` vide, un
`INSERT` pour un identifiant inconnu échoue en `FOREIGN KEY constraint failed`, et la suppression du snapshot vide les
quatre tables. `sqlite_sequence` suit le renommage de `composition_conflict` ; sa valeur est celle du plus grand
`conflict_id` copié (un identifiant de conflit est interne, aucune surface ne l'expose).

`SqliteSchemaManager.MIGRATIONS` gagne l'entrée et `SUPPORTED_SCHEMA_VERSION` avance d'un cran ; les tests lisent la
constante (`sqlite-schema-history` › Store tests derive the expected schema version from the declaring constant).
`SqliteMigrationChecksumGoldenTest` épingle l'empreinte canonique.

**Parité `store-memory` / `store-sqlite`** : même exception, même message, même ordre (contrôle avant toute écriture), même
résultat vide pour `find`. Le store mémoire n'a ni migration ni contrainte : seul le refus nommé le tient.

## Transactions, concurrence et idempotence

- SQLite : le contrôle d'existence et l'écriture partagent la transaction de `save` ; la connexion est confinée à
  l'opération (`SqliteConnectionScope`), et un snapshot ne se supprime pas en cours d'opération (aucun code ne le
  supprime). La clé étrangère ferme la fenêtre restante pour un écrivain concurrent d'un autre processus.
- Mémoire : `save` reste `synchronized` ; la lecture d'existence passe par le port, sans état partagé de plus.
- Idempotence : un second `save` pour le même snapshot remplace l'état comme aujourd'hui (scénario « A second save for an
  existing snapshot still replaces its state »).
- Migration : une seule transaction, rejouable seulement une fois (ledger) ; un échec la rend entière.

## Sécurité et isolation

Sans objet : aucune frontière de confiance ne bouge. Le message du refus ne porte qu'un identifiant de snapshot, déjà
présent dans le message d'échec de `save` (`"Cannot save composition state for " + snapshotId`).

## Gestion des erreurs et reprise

- Refus nommé : `KnowledgeStoreException("snapshot not found for composition state: " + snapshotId)`, sans cause, rien
  d'écrit. Aucun repli (ni création implicite du snapshot, ni écriture sans contrainte).
- Échec de migration : la base reste à son schéma de départ (transaction) et la copie de pré-migration existe
  (`sqlite-schema-history` › The store SHALL keep a verified copy of an existing database before advancing its schema).
- Une base qui contient des orphelins n'échoue pas à s'ouvrir (D2).

## Observabilité

Sans objet : pas de journal ni de compteur nouveau. Le nombre de lignes retirées par la migration n'est pas journalisé
(un script SQL ne le peut pas) ; la copie de pré-migration le conserve (D2).

## Performance et stratégie de mesure

Un `SELECT 1` par clé primaire par `save`, négligeable devant les insertions du même appel ; la clé primaire de
`composition_snapshot_state` sert déjà d'index à la clé étrangère. `M19CompositionPerformanceGate` sauve un état pour un
snapshot qu'il a créé et activé (`putSnapshot`, `activateSnapshot`, puis `save`) : la règle ne le change pas, et la lane
nocturne reste l'arbitre. Aucun budget n'est ajouté ni baissé.

## Compatibilité, migration et retour arrière

- [EXISTANT VÉRIFIÉ] La 1.2.2 n'est pas publiée ; le schéma courant dépasse déjà celui de la 1.2.1
  (`released-schema-levels.properties` : `1.2.1=20`, `UPGRADE_1_2_2.md` : « V020 (1.2.1) vers V024 »). La migration entre
  donc dans la version ouverte, sans passage de version ni ligne nouvelle dans `released-schema-levels.properties`
  (`schema-upgrade-guidance` › The reactor version SHALL follow the schema past the last release).
- [PROPOSITION] Si la 1.2.2 est publiée avant l'application de ce changement, la migration ouvre la version suivante
  et son guide `UPGRADE_<version>.md`, et `released-schema-levels.properties` gagne la ligne de la 1.2.2 : lot indivisible
  de `.claude/rules/governance.md`, hors de ce changement.
- Données existantes : tout état dont le snapshot existe est conservé à l'identique (D1). Un état sans snapshot est
  retiré (D2). En pratique la population attendue est vide : l'appelant de production publie avant d'enregistrer et aucun
  code ne supprime un snapshot ; les orphelins viennent de bases construites par des tests ou par un écrivain extérieur.
- Mise à niveau depuis chaque niveau publié (12, 15, 20) : `ReleasedSchemaUpgradeTest` et `PublishedDatabaseUpgrade`
  l'exécutent déjà avec de l'état de composition, et relisent la base par les stores.
- Retour arrière : aucune migration descendante. Le seul retour supporté est la restauration de la sauvegarde prise avant
  la mise à niveau (`UPGRADE_1_2_2.md`) ; un programme plus ancien refuse ensuite la base. Ce qui est perdu en revenant : rien,
  la sauvegarde porte l'état antérieur, orphelins compris. Retirer la clé étrangère plus tard serait une migration de plus.

## Décisions

### D1 : reconstruire les quatre tables dans une migration, filles d'abord à la suppression
- **Nature** : [DÉCISION]
- **Exigences servies** : `composition-state-snapshot-integrity` › The SQLite schema SHALL tie every composition state to
  its snapshot ; › The migration SHALL keep the composition state of every existing snapshot
- **Choix** : créer les quatre tables sous un nom provisoire, copier les lignes valides, supprimer les anciennes tables
  filles d'abord, renommer, recréer l'index unique (Persistance et intégrité).
- **Alternatives écartées** : (a) reconstruire la seule table parent — sa suppression, clés étrangères actives,
  supprime en cascade les filles et perd toutes les données ; (b) la procédure en douze étapes de SQLite avec
  `PRAGMA foreign_keys = OFF` — la pragma est sans effet dans une transaction et la migration en est une, et changer le
  runner pour une migration serait un changement de plus au chemin le plus critique du store ; (c) un déclencheur
  `BEFORE INSERT` qui lève une erreur — il ne cascade pas à la suppression d'un snapshot, il n'est pas une clé
  étrangère (`PRAGMA foreign_key_list` ne le voit pas) et il laisse l'écrivain extérieur sans la garantie de forme que
  portent les autres tables de snapshot ; (d) ne rien changer au schéma et ne contrôler que dans les stores — un
  écrivain qui contourne le store reste libre d'écrire un état sans snapshot.
- **Compromis** : une migration longue de quatre tables qui recopie les données ; le coût est celui d'une base de
  composition par snapshot, petite devant le contenu du snapshot lui-même. Le script doit être relu comme du code
  (ordre des suppressions) : le test de mise à niveau avec données en est la preuve.
- **ADR** : non concerné (D6).

### D2 : retirer les états sans snapshot, dans la migration
- **Nature** : [DÉCISION], confirmée (Q1)
- **Exigences servies** : › The migration SHALL remove only the composition state that has no snapshot
- **Choix** : le filtre de copie (D1, étape 2) ne reprend que les états dont le snapshot existe ; les fournisseurs,
  conflits et candidats d'un état retiré le sont avec lui. La migration ne touche aucune autre table et n'échoue pas.
  La copie de pré-migration (`SqlitePreMigrationCopy`) conserve les lignes retirées, et le guide de mise à niveau le dit.
- **Alternatives écartées** : (a) faire échouer la migration en comptant les orphelins — la base ne s'ouvre plus et
  l'opérateur n'a ni outil ni commande pour supprimer ces lignes (aucune surface ne permet d'écrire dans la table) ;
  (b) conserver les orphelins dans une table de quarantaine — une table de plus à nommer, à lire et à documenter pour une
  population attendue vide, et une table sans lecteur est une dette ; (c) créer la clé étrangère sans copier les
  orphelins (`foreign_keys` désactivé) — impossible dans une transaction, et une base qui porte un orphelin contredirait
  la garantie du schéma. Un état sans snapshot n'est lisible par aucune surface : `CompositionQueryService` passe par le
  snapshot actif, donc le retirer ne change aucune réponse.
- **Compromis** : une suppression de données sans trace dans la base elle-même ; atténuée par la copie de pré-migration et
  par le guide.
- **ADR** : non concerné (D6).

### D3 : un refus nommé dans les deux stores, plus la clé étrangère en SQLite
- **Nature** : [DÉCISION], confirmée (Q2)
- **Exigences servies** : › A composition state SHALL be saved only for a snapshot that exists
- **Choix** : `requireSnapshot` dans les deux stores, sur le patron de `SqliteExternalReferenceStore` et de
  `MemoryExternalReferenceStore` ; message `snapshot not found for composition state: <snapshotId>`, type
  `KnowledgeStoreException`. `MemoryCompositionStateStore` reçoit `SpecificationKnowledgeStore` dans son constructeur
  (un seul constructeur public, sans surcharge sans argument : un second serait un shim, `.claude/rules/code-style.md`).
- **Alternatives écartées** : (a) laisser la clé étrangère seule refuser en SQLite — l'erreur serait une
  `SQLException` « FOREIGN KEY constraint failed » enveloppée dans « Cannot save composition state for … », sans le nom
  du défaut, et le store mémoire n'aurait aucun refus : la parité exige un message commun ; (b) ajouter une méthode
  d'existence au port `CompositionStateStore` — un port change pour un contrôle que le store sait faire avec un port
  déjà injecté chez ses voisins ; (c) vérifier dans le service appelant — `composition sync` n'est pas le seul écrivain
  possible d'un store tiers, et la règle est une règle de persistance, pas d'orchestration.
- **Compromis** : six sites de construction de tests changent ; le message est écrit deux fois (un littéral de plus
  commun aux deux stores, que `decide-each-persistence-invariant-once-outside-the-stores` rangera parmi les refus propres
  au stockage : l'existence d'une ligne).
- **ADR** : non concerné (D6).

### D4 : le contrôle précède toute écriture ; `find` ne contrôle rien
- **Nature** : [DÉCISION]
- **Exigences servies** : › A composition state SHALL be saved only for a snapshot that exists ; › Reading the composition
  state of an unknown snapshot SHALL answer empty
- **Choix** : en SQLite le contrôle précède `deleteExisting` dans la transaction de `save` ; en mémoire il précède
  `states.put`. `Objects.requireNonNull(state, "state")` reste le premier contrôle (message `state`, déjà testé).
  `find` d'un snapshot sans état rend `Optional.empty()`, existant ou non.
- **Alternatives écartées** : refuser aussi `find` d'un snapshot inconnu, comme `MemoryExternalReferenceStore` le fait pour
  ses lectures — `CompositionQueryService.findActive` appelle `find` pour un snapshot actif qui n'a pas encore d'état de
  composition (un projet jamais synchronisé en multi-provider) et attend un résultat vide ; un refus casserait cette
  lecture (`composition status` rend « project has no ACTIVE snapshot with composition state »).
- **Compromis** : les deux stores ne contrôlent pas leurs lectures de la même manière que leurs voisins ; c'est voulu et
  écrit dans l'exigence.
- **ADR** : non concerné (D6).

### D5 : un test de parité, des tests dans le module qui porte le code
- **Nature** : [DÉCISION]
- **Exigences servies** : toutes
- **Choix** : un `CompositionStatePersistenceParityTest` dans `morpheus-architecture-tests` (patron
  `PolicyPersistenceParityTest`, `RequirementPagePersistenceParityTest`) exécute les mêmes cas sur le store mémoire et sur
  le store SQLite : refus, rien d'écrit, remplacement, lecture vide. Les tests propres au refus et à la clé étrangère
  vivent dans `morpheus-store-sqlite` et `morpheus-store-memory`, qui portent le code : un test seulement dans le module
  d'architecture ferait monter le crédit emprunté (`.claude/rules/testing.md`).
- **Alternatives écartées** : se contenter des tests de chaque module — rien ne prouverait que les deux messages restent
  identiques ; un test de parité seul — la couverture du module et le crédit emprunté en pâtiraient.
- **Compromis** : trois emplacements de test pour une règle ; chacun répond à une question différente (message commun,
  contrainte du schéma, comportement du store mémoire).
- **ADR** : non concerné (D6).

### D6 : pas d'ADR
- **Nature** : [DÉCISION], à confirmer par le mainteneur à la revue
- **Exigences servies** : aucune ; elle borne le périmètre.
- **Choix** : le filtre de `.claude/rules/adr.md` ne passe pas. (1) Il n'y a pas de choix entre options d'architecture
  réelles : la règle « une donnée de snapshot référence son snapshot » est déjà celle de V004 à V007 et des stores
  voisins ; ce changement la rend vraie pour la dernière table qui y échappait. (2) La portée est un module de
  persistance et son jumeau en mémoire, sans surface publique ni modèle de confiance. (3) Le retour arrière est une
  migration ordinaire, sans perte de contrat ; les orphelins retirés sont gardés par la copie de pré-migration. Le
  mécanisme de reconstruction de table (D1) est une technique de migration, pas une décision d'architecture. Le numéro
  d'ADR n'est pas consommé : le plus haut attribué sur `origin/main`, registre et archive, est `0169`, et `0170` à `0176`
  sont réservés à d'autres lots.
- **Alternatives écartées** : un ADR « tout état de snapshot est lié à son snapshot » — une règle sans test
  d'architecture ne le serait pas (`.claude/rules/adr.md` : sans contrainte vérifiable un ADR est suspect), et la clé
  étrangère d'un schéma est sa propre preuve.
- **Compromis** : la règle n'a pas de page de décision ; elle vit dans la capacité `composition-state-snapshot-integrity`.
- **ADR** : non concerné.

### D7 : numéro de migration et version du produit
- **Nature** : [DÉCISION]
- **Exigences servies** : › The migration SHALL keep… ; `schema-upgrade-guidance` › The latest upgrade guide SHALL state
  the schema version the code supports
- **Choix** : la migration prend le numéro qui suit la dernière migration présente lors de l'application ; le guide
  `UPGRADE_1_2_2.md` décrit la migration, ajoute le niveau atteint à son résumé et dit qu'un état de composition sans
  snapshot est retiré ; la version du réacteur ne change pas tant que la 1.2.2 n'est pas publiée.
- **Alternatives écartées** : réserver `V025` dès maintenant — deux autres changements ouverts ajoutent une migration et le
  numéro se décide au dernier moment (`drop-the-policy-audit-index-no-statement-reads`, design.md, D1).
- **Compromis** : le numéro exact est connu à l'application, pas à la rédaction.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Les stores voisins refusent aussi la **lecture** d'un snapshot inconnu ; celui-ci rend un résultat vide | `MemoryExternalReferenceStore`, `MemoryTraceabilityStore` | `CompositionQueryService.findActive` attend `Optional.empty()` pour un snapshot sans état | D4 : seul `save` contrôle, écrit dans l'exigence |
| `V012` crée une relation d'état à ses filles mais pas à son snapshot, alors que toute autre table de snapshot la porte | `V012__multi_provider_composition.sql` | `V004` à `V007` | D1 |
| Un test insère `'s'` dans `composition_snapshot_state` par une connexion JDBC nue | `SqliteCompositionResolutionMigrationTest` (ligne 25) | clé étrangère de la cible | la connexion nue n'active pas les clés étrangères : le test passe tel quel ; à vérifier à l'application (tâche 1.1) |
| Six sites construisent `MemoryCompositionStateStore` sans argument | arbre courant (`new MemoryCompositionStateStore()`) | constructeur à un argument (D3) | inventaire et réécriture en tâche 1.1, avec les tests qui sauvent un état pour un snapshot sans le créer |

### Inventaire des tests qui sauvent un état ou construisent le store mémoire (tâche 1.1, 16/12/2026)

Six sites construisaient `MemoryCompositionStateStore` sans argument, comme relevé ci-dessus.

| Test | Classement | Ce qui a été fait |
|---|---|---|
| `MemoryCompositionStateStoreTest` (3 sites) | à corriger | snapshots créés dans un `MemorySpecificationKnowledgeStore` |
| `DuplicatedCompositionPolicyContractTest` (1 site) | crée déjà son snapshot | constructeur à un argument |
| `EmptyPopulationQualityPolicyContractTest` (1 site) | ne sauve aucun état | constructeur à un argument |
| `MultiProviderCompositionContractTest` (1 site mémoire, 1 store SQLite) | à corriger | snapshot créé dans les deux stores |
| `MorpheusCompositionApiContractTest` | crée déjà son snapshot (`publishFull`) | inchangé |
| `MorpheusCompositionMcpToolsTest` | crée déjà son snapshot (projet publié) | inchangé |
| `M19CompositionPerformanceGate` | crée déjà son snapshot (`putSnapshot`) | inchangé |
| `SqliteConnectionScopeTest`, `SqliteLocalSecurityContractTest`, `ApiRuntimeSqliteSessionTest` | ne sauvent aucun état | inchangés |
| `SqliteClosedStoreRefusalTest` | `save(null)` après `close()` : refusé avant le contrôle | inchangé |
| `SqliteCompositionResolutionMigrationTest` | écrit par JDBC nu, clés étrangères inactives | inchangé |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| A composition state SHALL be saved only for a snapshot that exists | A state for an unknown snapshot is refused by the SQLite store | `SqliteCompositionStateStoreTest` (classe à écrire) : message, quatre tables sans ligne, état de `S1` intact | à écrire |
| idem | A state for an unknown snapshot is refused by the memory store | `MemoryCompositionStateStoreTest` : même exception et même message | à écrire |
| idem | idem (les deux) | `CompositionStatePersistenceParityTest` : mêmes cas sur les deux stores | à écrire |
| idem | A second save for an existing snapshot still replaces its state | `MemoryCompositionStateStoreTest` (cas existant, snapshot créé) et le test SQLite ci-dessus | existant (mémoire, à adapter) · à écrire |
| Reading the composition state of an unknown snapshot SHALL answer empty | A snapshot without a composition state | `CompositionStatePersistenceParityTest` | à écrire |
| The SQLite schema SHALL tie every composition state to its snapshot | A direct insert for an unknown snapshot is refused by the schema | `SqliteSchemaMigrationTest` (méthode de rejeu, assertion sur `PRAGMA foreign_key_list`) et un cas d'insertion directe | à écrire |
| idem | Deleting a snapshot removes its whole composition state | cas dédié de `SqliteCompositionStateStoreTest` : suppression de la ligne de `knowledge_snapshots`, comptes des quatre tables | à écrire |
| The migration SHALL keep the composition state of every existing snapshot | A database at the last released schema level is upgraded | `ReleasedSchemaUpgradeTest` et `PublishedDatabaseUpgrade` (niveaux publiés avec `writeComposition`) ; ajouter l'ordre des fournisseurs, des candidats et le refus d'un conflit en double | existant · à compléter |
| idem | An upgraded database still accepts a new composition state | cas ajouté à `ReleasedSchemaUpgradeTest` (« An upgraded database SHALL still accept the writes its family allows ») | à écrire |
| The migration SHALL remove only the composition state that has no snapshot | A database holds a state without a snapshot | test de migration (classe à écrire, patron de `SqliteCompositionResolutionMigrationTest`) : base au niveau précédent avec un état valide et un orphelin chacun avec ses filles ; violation plantée : retirer le filtre de copie et constater l'échec de l'ouverture (`FOREIGN KEY constraint failed`) | à écrire |
| idem | idem (copie de pré-migration) | même test : la copie de `SqlitePreMigrationCopy` contient les lignes de l'orphelin | à écrire |
| idem | A database without any orphan is migrated unchanged | même test : comptes des quatre tables égaux avant et après | à écrire |
| (garde de l'historique) | — | `SqliteMigrationChecksumGoldenTest`, `SqliteSchemaMigrationTest` (version lue sur `SUPPORTED_SCHEMA_VERSION`) | à écrire (empreinte) |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/composition-state-snapshot-integrity.md` (nouvelle, gabarit de
  `docs/developer/specifications/README.md`) et son entrée d'index, section « Persistance SQLite et stores » ; y reprendre
  le `sequenceDiagram` et le `erDiagram` de cette conception.
- `docs/user/UPGRADE_1_2_2.md` : migration ajoutée à la liste, schéma atteint, phrase sur le retrait des états sans snapshot
  (`schema-upgrade-guidance` › The latest upgrade guide SHALL state the schema version the code supports) ;
  `UpgradeGuideCoherenceTest` et `UserDocumentationSpeaksOfTheInstalledProductTest` (aucun SHA, aucun nom de gate dans
  une page de `docs/user/`).
- `docs/developer/specifications/sqlite-schema-history.md` : aucune exigence ne change ; relire la traçabilité si elle
  énumère les migrations.
- `docs/architecture/arc42/` : aucune vue ne nomme la table ; à confirmer par une recherche à l'application.

## Questions ouvertes

Aucune : Q1 et Q2 de proposal.md sont tranchées (D2, D3).
