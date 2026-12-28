# Mise à niveau vers MORPHEUS 1.2.5

Statut : **ACTIVE — MORPHEUS 1.2.5 PUBLIÉ**

> Ce guide décrit la mise à niveau vers **1.2.5**, une release publiée. Ce qu'il dit du schéma SQLite (V029) vaut pour
> cette release. Pour la version en cours, voir [`UPGRADE_1_2_6.md`](UPGRADE_1_2_6.md).

Ce guide couvre la mise à niveau depuis MORPHEUS 1.2.4 vers MORPHEUS 1.2.5, publiée le
26 décembre 2026.

**À lire avant d'installer.** Cette version fait avancer le schéma SQLite. La première ouverture de la base par 1.2.5 la
migre, et un programme plus ancien refuse ensuite de l'ouvrir. Le seul retour supporté passe par une sauvegarde prise
**avant** cette première ouverture.

**Depuis 1.2.1 ou une version plus ancienne.** La mise à niveau directe est supportée. Lire aussi
[`UPGRADE_1_2_4.md`](UPGRADE_1_2_4.md), dont les migrations et les changements de comportement s'appliquent en même temps ;
la sauvegarde se prend avec la version installée et le retour se fait vers elle.

## Résumé

```text
1.2.4 program files  -> remplacés par 1.2.5
persistent data      -> conservées, base migrée à la première ouverture
configuration        -> conservée
SQLite schema        -> V028 (1.2.4) vers V029
retour à 1.2.4       -> uniquement par restauration d'une sauvegarde prise avant la mise à niveau
```

Migration appliquée, en une seule transaction :

```text
V029  change source filing
```

V029 ajoute à chaque changement publié deux informations : si sa source le range parmi ses archives, et à quelle date quand
elle la donne. Les changements déjà publiés se lisent comme non archivés. Aucune donnée n'est modifiée ni retirée. La
migration est appliquée automatiquement, vérifiée par checksum, et ne s'applique qu'une fois. Si elle échoue, la base reste à
son schéma de départ.

**Changement de comportement à connaître.** La synchronisation d'un projet OpenSpec lit aussi les changements de
`openspec/changes/archive/` et les publie comme archivés. Ils ne changent aucune liste, mesure de qualité, politique ni
requête : ils s'obtiennent par `morpheus changes list --archived`, par l'argument `archived` de l'outil MCP `list_changes`
et par le paramètre `archived=true` de la route HTTP des changements.

- Un projet dont les fichiers n'ont pas changé depuis sa dernière synchronisation n'est pas republié, donc son archive n'est
  pas encore visible. La publier demande une synchronisation complète :

  ```text
  morpheus sync --project <projectId> --force
  ```

- Un changement archivé dont la proposition est illisible fait refuser la synchronisation, comme un changement en cours. Le
  refus nomme le fichier, et la dernière publication reste en place.
- L'archive compte dans les bornes de lecture d'un projet. La borne sur le texte cité passe de 4 à 12 Mio pour lui faire
  place ; les autres ne changent pas. Une archive très volumineuse peut encore faire refuser une synchronisation que 1.2.4
  acceptait : le refus nomme la borne atteinte, et la dernière publication reste en place.

**Règles de politique.** La métrique `FINDINGS` d'une règle `QUALITY_THRESHOLD` ne compte plus les constats de gravité
`INFO` : elle compte ceux de gravité `WARNING` et au-delà. Une règle « aucun constat » qui bloquait un projet pour une simple
information peut donc passer ; une règle qui exige un nombre minimal de constats peut échouer. Le rapport qualité et son
total ne changent pas. Voir [les packs de règles](POLICY_PACKS.md).

**Changement de forme à connaître.** Chaque changement rendu par la CLI en JSON, par MCP ou par HTTP porte deux champs de
plus, `archived` et `archivedOn`. `changes get` les affiche aussi en texte. Aucun champ existant ne change.

## Sauvegarde obligatoire

La sauvegarde n'est pas une précaution : c'est la seule façon de revenir à 1.2.4. Elle se prend
**avec la version déjà installée**, avant d'installer la nouvelle.

1. Arrêter tous les processus MORPHEUS : serveur local, serveur remote, sessions MCP ouvertes par un client.
2. Créer la sauvegarde avec le programme 1.2.4 :

   ```text
   morpheus server backup create
   ```

   Le fichier est écrit dans le répertoire `backups` de l'installation
   (`%LOCALAPPDATA%\MORPHEUS\backups` sous Windows, `${XDG_STATE_HOME:-$HOME/.local/state}/morpheus/backups` sous
   Linux), ou dans le répertoire passé par `--output-dir`.
3. La vérifier, toujours avec 1.2.4 :

   ```text
   morpheus server backup verify --file <fichier de sauvegarde>
   ```

   La sortie donne la version de schéma de la sauvegarde : elle doit être celle de 1.2.4, soit 28.
4. Garder ce fichier dans le répertoire `backups` : mettre à jour ou désinstaller MORPHEUS ne le supprime pas. En garder
   une seconde copie hors du répertoire d'installation, sur un autre support si possible.

**Pourquoi il ne faut pas attendre.** `server backup create` ouvre la base avant de la copier, et l'ouvrir la migre :
une sauvegarde est toujours amenée au schéma du programme qui l'exécute. Créée avec 1.2.5, elle est déjà en V029, et
`server restore` de 1.2.4 la refuse. Une sauvegarde prise après le premier démarrage de 1.2.5 protège les données ;
elle ne permet pas de revenir en arrière.

**Le filet.** À sa première ouverture d'une base plus ancienne que lui, 1.2.5 en écrit lui-même une copie avant de la
migrer, à côté de la base :

```text
morpheus.db.pre-migration-v028-<horodatage UTC>-<8 caractères>.db
```

C'est la base telle qu'elle était, à son schéma d'origine : elle se vérifie et se restaure comme une sauvegarde
(`server backup verify`, `server restore`). S'il ne peut pas l'écrire, 1.2.5 refuse de migrer
(`PRE_MIGRATION_BACKUP_FAILED`) et la base reste intacte. Il y en a une par tentative de migration, elle n'est jamais
supprimée automatiquement, et elle est sur le même disque que la base : elle ne remplace pas l'étape ci-dessus, elle
rattrape celui qui l'a oubliée.

## Installation

Vérifier le SHA-256 de chaque asset téléchargé avant de l'utiliser. Les installer comme ceux de la version précédente,
en remplaçant les fichiers programme et sans toucher à l'état persistant :
[INSTALLATION.md](INSTALLATION.md).

## Premier démarrage et vérifications

La première commande qui ouvre la base la migre. Vérifier ensuite :

```text
morpheus --version
morpheus --json product-info
```

Une sauvegarde créée à partir de ce moment, puis vérifiée par `server backup verify`, annonce le schéma V029 dans son
champ `schemaVersion`. C'est le signe que la migration a eu lieu.

## Retour à 1.2.4

Réinstaller les fichiers 1.2.4 ne suffit pas : le programme 1.2.4 refuse d'ouvrir une base plus récente que lui, avec

```text
SQLite schema version 29 is newer than supported 28
```

Il n'existe pas de migration descendante. Le retour se fait ainsi :

1. arrêter tous les processus MORPHEUS 1.2.5 ;
2. mettre de côté une copie de la base V029, pour diagnostic ;
3. remettre le programme 1.2.4 ;
4. restaurer, avec 1.2.4, la sauvegarde prise avant la mise à niveau :

   ```text
   morpheus server restore --file <fichier de sauvegarde> --confirm
   ```

5. démarrer 1.2.4 et vérifier projets, snapshots actifs et historique ;
6. retirer ou adapter les intégrations MCP qui pointent vers le binaire 1.2.5.

La restauration est hors ligne : elle échoue tant qu'un serveur tient la base, et ne doit jamais être tentée par-dessus
une base utilisée par une instance active.

**Ce qui est perdu.** Tout ce qui a été enregistré par 1.2.5 après la sauvegarde — publications, changements,
politiques, vues — n'existe pas dans la sauvegarde et ne revient pas.

Sans sauvegarde antérieure à la mise à niveau, il n'y a pas de retour à 1.2.4 avec les données.

## Dépannage

### `is newer than supported`

Le programme est plus ancien que la base, ou que la sauvegarde, qu'on lui présente. Utiliser la version qui a migré
la base, ou suivre « Retour à 1.2.4 ».
