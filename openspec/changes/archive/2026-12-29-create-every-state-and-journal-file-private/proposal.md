# Proposition : créer privés tous les fichiers d'état et de journal

## Why

`SECURITY.md` affirme que la base et ses sauvegardes sont durcies contre les autres comptes de l'hôte. Plusieurs fichiers
naissent pourtant avec les droits de l'umask et ne sont restreints qu'après avoir reçu leur contenu : la copie avant migration,
la sauvegarde, la base restaurée, la base neuve (AUD-SEC-27), le journal d'accès distant et le journal opérationnel à chaque
rotation (AUD-SEC-28). Des droits se contrôlent à l'ouverture : un descripteur obtenu dans l'intervalle continue de lire. Un
journal déjà présent en `rw-r--r--` n'est jamais durci. AUD-SEC-26 a corrigé la même faute pour le seul fichier de capacité locale,
avec `LocalWritePermissionHardener#createPrivateFile`.

La migration vers le schéma 29 fait écrire une copie complète de chaque base existante : la fenêtre s'ouvre chez tous les
utilisateurs au moment de la mise à niveau.

## What Changes

- La base neuve, la copie avant migration, la sauvegarde et la copie de travail d'une restauration sont créées vides et privées,
  puis remplies.
- Le journal d'accès distant et le journal opérationnel sont créés privés, à l'ouverture et à chaque rotation.
- Un fichier de journal existant, courant ou ancien, ouvert à un autre compte est restreint à l'ouverture au compte qui exécute
  MORPHEUS ; si c'est impossible, l'ouverture est refusée sous le refus nommé existant de ce journal.
- Les répertoires d'état absents sont créés par le durcisseur, donc privés : aujourd'hui un premier démarrage du serveur distant crée le
  répertoire de données ouvert à la lecture.
- **BREAKING (limite)** : sur un système de fichiers qui accepte des droits sans les appliquer, la création est refusée au
  lieu de laisser un fichier ouvert sans le dire.
- Sous Windows, l'accès à un fichier restreint et à un répertoire créé va au compte qui exécute MORPHEUS, et non au propriétaire, qui
  est le groupe Administrateurs quand le processus est élevé.
- Une règle d'architecture refuse la création directe d'un fichier ou d'un répertoire par ces paquets.

## Type et parties touchées

Type : fonctionnel (sécurité).
Parties : Persistance ; Socle applicatif ; Ingestion et publication (`files`) ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities
- `local-state-file-privacy` : les fichiers et répertoires d'état que MORPHEUS crée sont réservés à son compte dès qu'ils existent.
  Aucune capacité ne décrit les droits de la base, de ses copies ni de ses répertoires.

### Modified Capabilities
- `remote-access-journal` : l'exigence « The journal SHALL be bounded, private and separate from the identity file » dit quand le
  fichier est privé et ce que devient un fichier trouvé plus ouvert.
- `logs-directory-truth` : l'exigence « An announced logs directory SHALL have a writer » reçoit les deux mêmes précisions.

## Périmètre et exclusions

**Inclus :** la base neuve, la copie avant migration, `server backup create`, `POST /api/v1/server/backups`, `server restore`, les
deux journaux et leurs générations, le remplacement du fichier d'identités, la création des répertoires parents de ces fichiers.

**Exclus :**
- un répertoire déjà présent garde ses droits (décision en vigueur : `PREEXISTING_PRESERVED`) ;
- les fichiers de verrou, qui ne portent aucun contenu ;
- le fichier d'identités et le magasin de clés à la lecture : vérifiés, jamais réparés (`remote-credential-file-trust`) ;
- les fichiers qu'une version antérieure a déjà écrits ailleurs (sauvegardes déplacées par l'opérateur) ;
- la copie vérifiée d'un JAR de plugin : voir les écarts dans `design.md`.

## Acteurs et surfaces concernés

L'opérateur du poste ou du serveur ; un autre compte de l'hôte, non fiable. Commandes : toute première ouverture d'une base, `server
backup create`, `server restore`, le démarrage du serveur distant, le mode `file` du journal opérationnel. Aucune forme de réponse ne change.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Copie et sauvegarde : `VACUUM INTO`, puis `hardenFile` | existant vérifié | `SqlitePreMigrationCopy#keepUnlessMigratedMeanwhile`, `SqliteServerMaintenance#createBackup` |
| `VACUUM INTO` vers une cible absente la crée en `rw-r--r--` ; vers une cible vide en `rw-------`, il la remplit sans changer ses droits | existant vérifié | mesuré le 2026-12-27 avec la version de sqlite-jdbc du POM, umask 022, Linux ; cible vide acceptée aussi sous Windows |
| Une restauration recopie les droits de la sauvegarde source sur la copie de travail | existant vérifié | `SqliteServerMaintenance#restoreOffline` (`Files.copy`, `REPLACE_EXISTING`) ; mesuré : source `rw-r--r--`, copie `rw-r--r--` |
| Le serveur distant crée le répertoire de données avant de le durcir | existant vérifié | `MorpheusRemoteHttpServerBootstrap` appelle `SqliteServerMaintenance#acquireServerLease` avant toute ouverture de la base |
| Un journal existant n'est jamais durci | existant vérifié | `RotatingOperationalLogFile#createPrivateFileIfMissing` |
| Restreindre plutôt que refuser un journal existant | proposition | un journal ne sert à aucune décision du produit : son contenu passé n'accorde rien |

## Impact

- `morpheus-application` : `LocalWritePermissionHardener`, `RotatingOperationalLogFile`. `morpheus-store-sqlite` :
  `SqliteDatabaseSecurity`, `SqlitePreMigrationCopy`, `SqliteServerMaintenance`, `SqliteDatabaseLease`. `morpheus-api` :
  `RemoteIdentityFileStore`.
- Aucun contrat public, aucune table, aucune migration.
- ADR : ADR-0184 (une copie avant migration), ADR-0105 et ADR-0188 restent vrais. Aucun ADR nouveau.
- Documentation : `SECURITY.md`, page durable `docs/developer/specifications/local-state-file-privacy.md` (à créer), pages des deux
  capacités modifiées, `.claude/rules/security.md`.

## Questions ouvertes

Aucune.
