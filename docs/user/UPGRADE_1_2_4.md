# Mise à niveau vers MORPHEUS 1.2.4

Statut : **ACTIVE — MORPHEUS 1.2.4 PUBLIÉ**

> Ce guide décrit la mise à niveau vers **1.2.4**, une release publiée. Ce qu'il dit du schéma SQLite (V028) vaut pour
> cette release. Pour la version en cours, voir [`UPGRADE_1_2_5.md`](UPGRADE_1_2_5.md).

Ce guide couvre la mise à niveau depuis MORPHEUS 1.2.1 vers MORPHEUS 1.2.4, publiée le
25 décembre 2026.

**À lire avant d'installer.** Comme 1.2.1, cette version fait avancer le schéma SQLite. La première ouverture de la base
par 1.2.4 la migre, et un programme plus ancien refuse ensuite de l'ouvrir. Le seul retour supporté passe par une
sauvegarde prise **avant** cette première ouverture.

## Résumé

```text
1.2.1 program files  -> remplacés par 1.2.4
persistent data      -> conservées, base migrée à la première ouverture
configuration        -> conservée
SQLite schema        -> V020 (1.2.1) vers V028
retour à 1.2.1       -> uniquement par restauration d'une sauvegarde prise avant la mise à niveau
```

Migrations appliquées, dans l'ordre, en une seule transaction :

```text
V021  policy audit order key
V022  serve ordered reads from an index
V023  source archive order key
V024  requirement page order keys
V025  composition state snapshot key
V026  portfolio reference order index
V027  drop unread policy audit index
V028  project provider
```

V021 ajoute à chaque enregistrement du journal d'audit des policies une clé d'ordre, calculée à partir de son instant,
et l'index qui permet de lire ce journal page par page. Les enregistrements eux-mêmes ne sont pas modifiés.

V022 ne change aucune donnée : elle retire onze index qui répètent le début d'un autre index de leur table, et remplace
deux index pour que la lecture des exigences courantes d'un instantané et le listage des vues enregistrées d'un
périmètre sortent de l'index dans l'ordre où ils sont rendus, sans tri temporaire.

V023 fait pour les archives de synchronisation ce que V021 fait pour l'audit des policies : elle ajoute à chaque archive
une clé d'ordre calculée à partir de son instant, et l'index qui permet de les lire page par page. Elle retire l'index
sur l'instant en texte, qu'aucune lecture n'utilise. Les archives elles-mêmes ne sont pas modifiées.

V024 permet de lire une page d'exigences courantes d'un instantané (recherche, exigences d'une spécification)
dans l'ordre où elle est rendue, sans trier toutes les exigences de l'instantané : elle ajoute trois colonnes calculées
par SQLite à partir des identifiants, et deux index qui les portent. Les exigences elles-mêmes ne sont pas modifiées.

V025 lie chaque état de composition (les fournisseurs et les conflits relevés par `composition sync`) à son
instantané. SQLite n'ajoutant pas cette contrainte à une table existante, les quatre tables de composition sont
reconstruites et recopiées. L'état d'un instantané qui existe est conservé à l'identique. **Un état dont l'instantané
n'existe pas est retiré**, avec ses fournisseurs et ses conflits : aucune commande ne pouvait le lire. La copie que
MORPHEUS écrit avant de migrer, et la sauvegarde que vous prenez, gardent ces lignes.

V026 ajoute un index sur les références inter-projets de chaque portfolio, dans l'ordre de leur identité : une page de
références et le nombre de références d'un portfolio se lisent alors sans parcourir ni trier tout le portfolio. Aucune
référence n'est modifiée.

V027 retire un index du journal d'audit des policies que plus aucune lecture n'utilise : les pages et le nombre
d'enregistrements se lisent par l'index de la clé d'ordre posé par V021, et l'ancien index, que chaque écriture devait
encore maintenir, ne sert plus. Aucun enregistrement n'est modifié ni retiré.

V028 donne à chaque projet enregistré le provider avec lequel il a été enregistré, et par lequel il se publie. Tous les
projets déjà enregistrés reçoivent `openspec`, le seul provider par lequel 1.2.1 les publiait : leur publication ne
change pas. Aucun projet n'est modifié par ailleurs, et aucune donnée n'est retirée.

**Changement de comportement à connaître.** Enregistrer un projet (`projects add`, `POST /api/v1/projects`) choisit
désormais le provider qui supporte le répertoire : à priorité égale à la plus haute, l'enregistrement est refusé
(`MULTIPLE_PROVIDER_MATCHES`), et un répertoire qu'aucun provider embarqué ne supporte l'est aussi (`NO_PROVIDER_FOUND`),
au lieu d'être enregistré puis refusé à la synchronisation. La réponse nomme le provider retenu (`provider`) et les
autres providers qui supportent le répertoire (`otherProviders`). Un projet enregistré se publie par son provider : un
répertoire Structured Markdown se publie par le provider Structured Markdown, plus par OpenSpec.

Elles sont appliquées automatiquement, vérifiées par checksum, et ne s'appliquent qu'une fois. Si l'une échoue, aucune
n'est conservée : la base reste à son schéma de départ.

**Changement de forme à connaître.** L'audit d'un pack de policies (`policy audit`, `GET
/api/v1/policy-packs/{id}/audit`) rend désormais une **page** — `offset`, `limit`, `totalMatches`, `hasMore`, `items` —
au lieu d'un tableau. Un script qui lisait le tableau doit lire `items` et suivre `hasMore`. Voir
[`POLICY_PACKS.md`](POLICY_PACKS.md).

**Changement d'ordre à connaître.** Les références d'un portfolio (`portfolio references`, `GET
/api/v1/portfolios/{id}/references`, et l'outil MCP équivalent) se lisent désormais par page, dans l'ordre de leur
identité, c'est-à-dire l'ordre dans lequel elles ont été observées, en portée portfolio comme en portée projet.
Auparavant une page suivait l'ordre de la clé de la référence (projet source, type, entité, relation, cible). Aucun champ
ne change ; un script qui comptait sur l'ancien ordre doit trier lui-même. Voir [`PORTFOLIOS.md`](PORTFOLIOS.md).

**Changement de contrat de l'API locale.** `morpheus api` exige désormais la capacité qu'il écrit dans le fichier
`local-api-capability` du répertoire de données, dans l'en-tête `X-Morpheus-Local-Capability`, sur toute route sauf
`GET /api/v1/health` et `GET /api/v1/readiness`. Un client HTTP local qui ne l'envoie pas reçoit `401
LOCAL_CAPABILITY_REQUIRED`. Adaptez vos scripts avant de relancer le serveur : lisez le fichier à chaque appel, la valeur
change à chaque démarrage. Voir [`CLI.md`](CLI.md), section « Qui peut appeler l'API locale ».

## Sauvegarde obligatoire

La sauvegarde n'est pas une précaution : c'est la seule façon de revenir à 1.2.1. Elle se prend
**avec la version déjà installée**, avant d'installer la nouvelle.

1. Arrêter tous les processus MORPHEUS : serveur local, serveur remote, sessions MCP ouvertes par un client.
2. Créer la sauvegarde avec le programme 1.2.1 :

   ```text
   morpheus server backup create
   ```

   Le fichier est écrit dans le répertoire `backups` de l'installation
   (`%LOCALAPPDATA%\MORPHEUS\backups` sous Windows, `${XDG_STATE_HOME:-$HOME/.local/state}/morpheus/backups` sous
   Linux), ou dans le répertoire passé par `--output-dir`.
3. La vérifier, toujours avec 1.2.1 :

   ```text
   morpheus server backup verify --file <fichier de sauvegarde>
   ```

   La sortie donne la version de schéma de la sauvegarde : elle doit être celle de 1.2.1, soit 20.
4. Garder ce fichier dans le répertoire `backups` : mettre à jour ou désinstaller MORPHEUS ne le supprime pas. En garder
   une seconde copie hors du répertoire d'installation, sur un autre support si possible.

**Pourquoi il ne faut pas attendre.** `server backup create` ouvre la base avant de la copier, et l'ouvrir la migre :
une sauvegarde est toujours amenée au schéma du programme qui l'exécute. Créée avec 1.2.4, elle est déjà en V028, et
`server restore` de 1.2.1 la refuse. Une sauvegarde prise après le premier démarrage de 1.2.4 protège les données ;
elle ne permet pas de revenir en arrière.

**Le filet.** À sa première ouverture d'une base plus ancienne que lui, 1.2.4 en écrit lui-même une copie avant de la
migrer, à côté de la base :

```text
morpheus.db.pre-migration-v020-<horodatage UTC>-<8 caractères>.db
```

C'est la base telle qu'elle était, à son schéma d'origine : elle se vérifie et se restaure comme une sauvegarde
(`server backup verify`, `server restore`). S'il ne peut pas l'écrire, 1.2.4 refuse de migrer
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

Une sauvegarde créée à partir de ce moment, puis vérifiée par `server backup verify`, annonce le schéma V028 dans son
champ `schemaVersion`. C'est le signe que la migration a eu lieu.

## Retour à 1.2.1

Réinstaller les fichiers 1.2.1 ne suffit pas : le programme 1.2.1 refuse d'ouvrir une base plus récente que lui, avec

```text
SQLite schema version 28 is newer than supported 20
```

Il n'existe pas de migration descendante. Le retour se fait ainsi :

1. arrêter tous les processus MORPHEUS 1.2.4 ;
2. mettre de côté une copie de la base V028, pour diagnostic ;
3. remettre le programme 1.2.1 ;
4. restaurer, avec 1.2.1, la sauvegarde prise avant la mise à niveau :

   ```text
   morpheus server restore --file <fichier de sauvegarde> --confirm
   ```

5. démarrer 1.2.1 et vérifier projets, snapshots actifs et historique ;
6. retirer ou adapter les intégrations MCP qui pointent vers le binaire 1.2.4.

La restauration est hors ligne : elle échoue tant qu'un serveur tient la base, et ne doit jamais être tentée par-dessus
une base utilisée par une instance active.

**Ce qui est perdu.** Tout ce qui a été enregistré par 1.2.4 après la sauvegarde — publications, changements,
politiques, vues — n'existe pas dans la sauvegarde et ne revient pas.

Sans sauvegarde antérieure à la mise à niveau, il n'y a pas de retour à 1.2.1 avec les données.

## Dépannage

### `is newer than supported`

Le programme est plus ancien que la base, ou que la sauvegarde, qu'on lui présente. Utiliser la version qui a migré
la base, ou suivre « Retour à 1.2.1 ».
