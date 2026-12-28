# Mise à niveau vers MORPHEUS 1.2.6

Statut : **ACTIVE — MORPHEUS 1.2.6 EN PRÉPARATION**

Ce guide couvre la mise à niveau depuis MORPHEUS 1.2.5 vers MORPHEUS 1.2.6, qui n'est pas encore publiée. Il décrit ce que
la version en préparation fait de la base ; la date et les fichiers à télécharger seront ceux de sa publication.

**À lire avant d'installer.** Une sauvegarde prise avec la version installée, **avant** la première ouverture de la base par
1.2.6, est obligatoire. C'est elle qui permet de retrouver l'état d'avant la mise à niveau.

**Depuis 1.2.4 ou une version plus ancienne.** La mise à niveau directe est supportée. Lire aussi
[`UPGRADE_1_2_5.md`](UPGRADE_1_2_5.md), et [`UPGRADE_1_2_4.md`](UPGRADE_1_2_4.md) depuis 1.2.1 : leurs migrations et leurs
changements de comportement s'appliquent en même temps ; la sauvegarde se prend avec la version installée et le retour se
fait vers elle.

## Résumé

```text
1.2.5 program files  -> remplacés par 1.2.6
persistent data      -> conservées
configuration        -> conservée
SQLite schema        -> V029, celui de 1.2.5 : aucune migration à ce jour
retour à 1.2.5       -> par restauration d'une sauvegarde prise avant la mise à niveau
```

## Changements à connaître

**Serveur distant.** Une écriture lente du journal d'accès ne bloque plus les autres requêtes. La limite connue de 1.2.4 et 1.2.5,
décrite dans [TEAM_REMOTE_SERVER.md](TEAM_REMOTE_SERVER.md), est levée ; aucun réglage ne change.

## Sauvegarde obligatoire

Elle se prend **avec la version déjà installée**, avant d'installer la nouvelle.

1. Arrêter tous les processus MORPHEUS : serveur local, serveur remote, sessions MCP ouvertes par un client.
2. Créer la sauvegarde avec le programme 1.2.5 :

   ```text
   morpheus server backup create
   ```

   Le fichier est écrit dans le répertoire `backups` de l'installation
   (`%LOCALAPPDATA%\MORPHEUS\backups` sous Windows, `${XDG_STATE_HOME:-$HOME/.local/state}/morpheus/backups` sous
   Linux), ou dans le répertoire passé par `--output-dir`.
3. La vérifier, toujours avec 1.2.5 :

   ```text
   morpheus server backup verify --file <fichier de sauvegarde>
   ```

   La sortie donne la version de schéma de la sauvegarde : elle doit être celle de 1.2.5, soit 29.
4. Garder ce fichier dans le répertoire `backups` : mettre à jour ou désinstaller MORPHEUS ne le supprime pas. En garder
   une seconde copie hors du répertoire d'installation, sur un autre support si possible.

**Pourquoi la prendre avec la version installée.** `server backup create` ouvre la base avant de la copier, et l'ouvrir
migre une base plus ancienne que le programme : une sauvegarde est toujours amenée au schéma du programme qui l'exécute.
Une sauvegarde créée par un programme au schéma plus récent est refusée par `server restore` de l'ancien.

**Le filet.** À sa première ouverture d'une base au schéma plus ancien que le sien, 1.2.6 en écrit lui-même une copie avant
de la migrer, à côté de la base :

```text
morpheus.db.pre-migration-v<schéma d'origine>-<horodatage UTC>-<8 caractères>.db
```

Elle se vérifie et se restaure comme une sauvegarde (`server backup verify`, `server restore`). S'il ne peut pas l'écrire,
1.2.6 refuse de migrer (`PRE_MIGRATION_BACKUP_FAILED`) et la base reste intacte. Une base de 1.2.5 est déjà au schéma de
1.2.6 : elle n'est pas migrée et aucune copie n'est écrite. La sauvegarde de l'étape précédente est alors la seule.

## Installation

Vérifier le SHA-256 de chaque asset téléchargé avant de l'utiliser. Les installer comme ceux de la version précédente,
en remplaçant les fichiers programme et sans toucher à l'état persistant :
[INSTALLATION.md](INSTALLATION.md).

## Premier démarrage et vérifications

```text
morpheus --version
morpheus --json product-info
```

## Retour à 1.2.5

1. Arrêter tous les processus MORPHEUS 1.2.6.
2. Mettre de côté une copie de la base, pour diagnostic.
3. Remettre le programme 1.2.5.
4. Restaurer, avec 1.2.5, la sauvegarde prise avant la mise à niveau :

   ```text
   morpheus server restore --file <fichier de sauvegarde> --confirm
   ```

5. Démarrer 1.2.5 et vérifier projets, snapshots actifs et historique.
6. Retirer ou adapter les intégrations MCP qui pointent vers le binaire 1.2.6.

La restauration est hors ligne : elle échoue tant qu'un serveur tient la base, et ne doit jamais être tentée par-dessus
une base utilisée par une instance active.

**Ce qui est perdu.** Tout ce qui a été enregistré par 1.2.6 après la sauvegarde — publications, changements,
politiques, vues — n'existe pas dans la sauvegarde et ne revient pas.

## Dépannage

### `is newer than supported`

Le programme est plus ancien que la base, ou que la sauvegarde, qu'on lui présente. Il n'existe pas de migration
descendante. Utiliser la version qui a migré la base, ou suivre « Retour à 1.2.5 ».
