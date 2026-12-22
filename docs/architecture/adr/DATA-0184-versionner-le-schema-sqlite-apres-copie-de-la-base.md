---
id: DATA-0184
title: "Versionner le schéma SQLite par migrations immuables, après copie de la base"
domain: data
rules: true
files: [".gitattributes"]
---

# Versionner le schéma SQLite par migrations immuables, après copie de la base

## Context

Le schéma SQLite évolue avec le produit, sur des bases que l'utilisateur possède déjà. Deux dangers en découlent : une
histoire de schéma que personne ne peut vérifier, et une migration dont on ne revient pas. Une fois le registre avancé,
seule une copie prise avant permet de reprendre un programme antérieur, et rien d'autre dans le produit ne la garantit :

- une procédure écrite ne protège que l'opérateur qui la lit ;
- `SqliteServerMaintenance.createBackup` ouvre le store avant de copier, et ouvrir migre : une sauvegarde prise avec le
  nouveau programme est déjà au nouveau schéma ;
- une version publiée peut ouvrir sans la refuser une base plus récente qu'elle.

Les stores s'ouvrent par opération (ADR-0162) : la première ouverture d'une base ancienne peut survenir pendant un appel
HTTP ou un outil MCP.

### Le registre et son checksum

`schema_migrations` porte `version`, `name`, `checksum` et `applied_at`. Le checksum identifie le texte d'une migration,
pas les octets d'un checkout : accepter sa variante CRLF accepte une différence de fins de ligne, qui ne change pas le
SQL exécuté. `.gitattributes` fait embarquer aux builds les mêmes octets sur tous les systèmes.

Les scripts sont dans `morpheus-store-sqlite/src/main/resources/db/migration/` ; `V001__foundation.sql` ne crée que
`projects` et `knowledge_snapshots`, et chaque famille suivante arrive avec sa migration.

### Le mécanisme de copie

`SqlitePreMigrationCopy` est appelé par `SqliteStoreConnection` avant `SqliteSchemaManager.migrate`, une fois par portée
de connexion. Le fichier `<base>.pre-migration-v<NNN>-<horodatage UTC>-<8 hex>.db` se pose à côté de la base ;
`VACUUM INTO` refuse une cible existante. La version est lue avant la copie, hors transaction : si un autre processus a
migré entre-temps, la copie enregistre une autre version et son auteur la supprime. La copie ne passe pas par la
vérification de sauvegarde, qui refuserait un historique divergent à la place de la migration.

### Critères de décision

1. Aucune avancée de schéma sans chemin de retour, même si l'opérateur n'a rien préparé. Ce critère prime.
2. L'histoire du schéma se vérifie, quel que soit le système qui a construit le programme.
3. Le schéma ne fige que des contrats stabilisés.

### Alternatives

Étudiées à l'époque : ADR-0021 pour le schéma, ADR-0110 pour la copie.

| Sujet | Option écartée | Raison |
|---|---|---|
| Schéma | blob JSON générique | pas de schéma relationnel, dette immédiate |
| Schéma | toutes les tables métier d'emblée | fige des familles dont le contrat Java n'est pas stable |
| Schéma | ORM et génération automatique | l'historique doit être explicite et contrôlable |
| Schéma | Flyway ou Liquibase | un runner interne suffit ; à réévaluer si les migrations se multiplient |
| Copie | la procédure de mise à niveau seule | ne protège que l'opérateur qui la lit |
| Copie | un contrôle par l'installeur Windows | un seul artefact, qui ne connaît pas la base |
| Copie | un nom fixe par version, réutilisé | la base de même version peut être une autre après une restauration |
| Copie | le répertoire `backups` du layout | le store ne le connaît pas (`CliLayout`, dans `morpheus-cli`) |
| Copie | migrer avec un avertissement | dégradation silencieuse, sans journal lu à coup sûr |

La destination de la copie peut changer sans changer la décision, qui exige une copie et non un fichier voisin.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Le schéma avance par migrations SQL immuables à checksum, et jamais sans une copie contrôlée de la base : c'est le seul
retour possible vers un programme antérieur.

1. **Migrations** : SQL ordonné, versionné, immuable une fois appliqué, idempotent au rejeu, testé sur copie, listé par
   `SqliteSchemaManager`. Forward-only, sans down-migration.
2. **Checksum** : `schema_migrations` garde le SHA-256 du script normalisé en LF. Seuls ce checksum et celui du même
   texte en CRLF sont acceptés, sans réécriture ; toute autre valeur échoue. `.gitattributes` fixe `*.sql text eol=lf`.
3. **Restauration** : le registre d'une sauvegarde suit cette règle, vérifiée avant la quarantaine de la base vivante,
   qui reste en place sur un refus.
4. **Familles** : une famille métier a ses tables quand son contrat Java est stable ; aucun blob JSON générique.
5. **Données** : identités en UUIDv7 canonique (ADR-0168), locators en colonnes distinctes, un seul `ACTIVE` par projet,
   foreign keys activées par l'adaptateur.

Périmètre : `morpheus-store-sqlite`. Hors périmètre : sauvegarde après sinistre.

### Architecture et migration

6. **Copie** : avant de migrer une base dont la version est entre 0 et `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`,
   exclus, le store en écrit une. Base neuve, à jour ou en avance : pas de copie ; la dernière est refusée.
7. **Une par tentative**, sous un nom unique, sans remplacer un fichier. Elle passe `integrity_check` ; celle qui
   n'enregistre pas la version d'origine est supprimée.
8. **Sans copie, pas de migration** : une `KnowledgeStoreException` nomme `PRE_MIGRATION_BACKUP_FAILED` et les deux
   versions, sans aucun chemin ; le registre n'a pas bougé.
9. `server backup create` migre avant de copier : son ouverture écrit la copie pré-migration.

## Do's and Don'ts

### Do

- Faire évoluer le schéma par un nouveau script `Vnnn__nom.sql` enregistré dans `SqliteSchemaManager`.
- Documenter sauvegarde, restauration et reconstruction avant une migration destructive.
- Nommer la copie avec la version d'origine, un horodatage UTC et un suffixe aléatoire.
- Garder la cause d'une copie refusée dans la chaîne d'exceptions.
- Rejouer sur SQLite les tests de contrat du store mémoire.

### Don't

- Ne jamais modifier une migration publiée ni un checksum enregistré.
- Ne pas introduire d'ORM ni de génération de schéma.
- Ne pas exposer d'API SQL dans `com.morpheus.domain` ni dans les services de l'application.
- Ne pas réutiliser une copie existante, même de même version.
- Ne pas faire passer la copie par la vérification de sauvegarde : un historique divergent reste signalé par la
  migration.

## Consequences

### Positive

- Tout passage de schéma laisse un retour vers le programme antérieur, même si l'opérateur sauvegarde trop tard.
- Une migration modifiée ou un historique divergent est refusé explicitement.
- Les bases créées par un build Windows et par un build Linux s'ouvrent l'une l'autre.

### Negative

- Une copie de la taille de la base par tentative, jamais purgée, y compris à chaque nouvel échec.
- La première ouverture après une mise à niveau paie un `VACUUM INTO`, parfois pendant une requête.
- Un répertoire de données non inscriptible arrête la mise à niveau : c'est voulu.
- Un runner de migration interne est à maintenir.

### Risks

- La copie est sur le même volume que la base : elle ne remplace pas une sauvegarde.
- Deux ouvertures concurrentes laissent chacune au plus une copie, toujours vraie ; la perdante peut échouer sur la
  migration.

### Réversibilité

Le retour se fait hors ligne : remettre en place la copie pré-migration avec le programme de sa version, ou reconstruire
le store depuis les sources. Le point de non-retour est la première écriture après la migration : la copie ne la
contient pas. L'opérateur en est responsable, et `integrity_check` a déjà contrôlé la copie.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.rules.ts` : `sql-migrations-keep-lf`.
- `SqliteSchemaMigrationTest` (`morpheus-store-sqlite`) : fondation normalisée, rejeu idempotent, historique modifié
  refusé.
- `SqliteMigrationChecksumGoldenTest` et `SqliteMigrationLineEndingCompatibilityTest` (`morpheus-store-sqlite`) :
  checksum épinglé de chaque migration, registres LF et CRLF.
- `SqliteRestoreLedgerVerificationTest` (`morpheus-store-sqlite`) : refus « backup migration history is not accepted by
  this runtime for version N » sans toucher la base vivante.
- `SqlitePreMigrationCopyTest` (`morpheus-store-sqlite`) : copie intègre à la version d'origine, bases non copiées,
  refus nommé sans chemin, une copie par tentative, ouvertures concurrentes entre fils et entre processus, point 9.
- `SpecificationKnowledgeStoreContractTest` et `LayerDependencyTest` (`morpheus-architecture-tests`) : contrat commun
  aux deux stores, couches.

### Manual Enforcement

- La revue vérifie qu'une table nouvelle correspond à un contrat Java stable, et qu'une migration destructive documente
  son retour.

## References

- Changement OpenSpec : `fix-sqlite-migration-checksum-portability` et `back-up-before-a-schema-migration` (archivés).
- Vues arc42 : [section 8.11, déploiement, upgrade et rollback](../arc42/08-concepts-transverses.md).
- Étude ou PR : [VALIDATION_M1](../../project/validation/VALIDATION_M1.md).
- Remplace : [ADR-0021](../../project/history/adr/DATA-0021-sqlite-schema-migrations-foundation.md),
  [ADR-0110](../../project/history/adr/DATA-0110-a-copy-is-kept-before-the-schema-advances.md) · Remplacé par : —
- Voir aussi : [ADR-0182](DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) (ports et SQLite),
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (concurrence bornée),
  [guide de mise à niveau 1.2.1](../../user/UPGRADE_1_2_1.md).
