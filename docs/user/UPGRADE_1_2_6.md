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
SQLite schema        -> V029 (1.2.5) vers V031
retour à 1.2.5       -> par restauration d'une sauvegarde prise avant la mise à niveau
```

Migrations appliquées à la première ouverture de la base :

```text
V030  archived changes left out
V031  requirement history
```

V030 ajoute à chaque snapshot un nombre : combien de changements archivés sa publication a laissés de côté. Il vaut zéro pour
les snapshots existants, dont le contenu ne change pas. Ce zéro n'est exact que pour un snapshot publié par 1.2.5 : une version plus
ancienne ne lisait pas l'archive. Si la dernière synchronisation d'un projet date de 1.2.4 ou avant, lancer une fois
`morpheus sync --project <projectId> --force`, ou `morpheus composition sync --project <projectId>` pour un projet composé, pour
publier l'archive et un nombre exact. **Une base migrée ne se rouvre pas avec 1.2.5.**

V031 ajoute les écritures que les changements archivés déclarent sur les exigences. Les snapshots existants n'en ont pas :
leur historique répond `HISTORY_NOT_READ`, et une synchronisation sans fichier modifié ne publie rien. Lancer une fois
`morpheus sync --project <projectId> --force`, ou `morpheus composition sync --project <projectId>`, pour le publier.

## Changements à connaître

**Nouveau : l'historique d'une exigence.** `morpheus requirements history --requirement <requirementId>`, l'outil MCP
`get_requirement_history` et `GET /api/v1/projects/{projectId}/requirements/{requirementId}/history` rendent les changements
archivés qui disent l'avoir écrite, et le changement d'origine quand l'archive le prouve
([CLI.md, § 8](CLI.md#8-requirements)).

**La publication OpenSpec ouvre les deltas des changements archivés.** 1.2.5 n'ouvrait pas leurs fichiers
`specs/<capacité>/spec.md`. 1.2.6 les lit pour l'historique, sans juger les énoncés ni les scénarios. Ce qui change :

- un delta archivé qui n'est pas du texte UTF-8 ou qui ne s'ouvre pas, ou un lien sous le `specs/` d'un changement archivé,
  refuse la publication ; le snapshot en service reste en place. À faire : corriger ou retirer le fichier nommé, puis relancer ;
- les deltas comptent dans le budget de l'archive : davantage de changements peuvent être laissés de côté, et un delta qui
  dépasse à lui seul une borne écarte son changement ;
- de nouveaux avertissements peuvent apparaître : une déclaration d'exigence qui ne peut pas être attribuée
  (`PARTIAL_INGESTION`), un bloc de code jamais fermé (`UNCLOSED_CODE_FENCE`). L'historique est alors lu en partie ;
- la synchronisation est plus lente. Sur ce dépôt (216 changements archivés, Windows 10), `sync --force` passe de 27,8 s à
  37,0 s en médiane, soit environ un tiers de plus.

**Une archive OpenSpec trop grande ne bloque plus la publication.** Les changements archivés ont leur propre budget de lecture,
aux mêmes bornes que le contenu courant. Quand l'archive le dépasse, la synchronisation publie le contenu courant en entier et
les changements archivés les plus récents qui tiennent, et dit combien elle en a laissé de côté. La limite décrite dans
[UPGRADE_1_2_5.md](UPGRADE_1_2_5.md) est levée. Restent les limites du relevé des fichiers, archive comprise : au-delà de 50 000
fichiers ou répertoires, de 64 Mio pour un fichier ou de 2 Gio en tout, la synchronisation est toujours refusée. Trois choses à savoir :

- le reçu de `sync`, sur la CLI, MCP et HTTP, porte un champ de plus, `archivedChangesLeftOut`, toujours présent. La liste
  demandée avec le filtre `archived`, `composition sync` et l'état de composition le portent aussi, et le refus d'un changement
  introuvable le dit quand il n'est pas nul ;
- **un client HTTP qui valide les réponses contre les schémas `SyncResult` ou `CompositionStatus` de 1.2.5 refuse ce champ**, car
  ces schémas n'admettent aucun champ inconnu : le mettre à jour avec le contrat de 1.2.6. L'énumération des codes de diagnostic gagne de même
  `INGESTION_BUDGET_HALF_USED` ;
- ce code est un avertissement : une lecture a pris plus de la moitié d'une borne. Il revient à chaque publication d'un projet
  qui reste au-dessus, et n'empêche rien ([CLI.md, § 6](CLI.md#6-synchronisation-publiée)).

**Projet, changement ou exigence introuvable : même réponse partout (rupture).** En 1.2.5, un identifiant faux donnait selon la
commande une erreur, une page vide ou un succès, et un projet jamais synchronisé passait pour un projet absent. La règle est
maintenant la même sur la CLI, HTTP et MCP :

- **ce qui est nommé n'existe pas** : code de sortie 3, HTTP `404 NOT_FOUND`, outil MCP en erreur. Corriger l'identifiant ;
- **le projet existe et n'a pas de snapshot `ACTIVE`** : code de sortie 4, HTTP `409 STATE_CONFLICT`, outil MCP en erreur. Lancer
  `morpheus sync --project <projectId>`.

Trois opérations gardent leur réponse sur un projet sans snapshot `ACTIVE` : `sync-status` rend `UNKNOWN` en succès, `policy evaluate` et
`policy dry-run` rendent leur rapport, où une règle `QUERY_ASSERTION` vaut désormais `UNKNOWN`, et une transition de cycle de vie appliquée rend son propre état de résultat (`NOT_AUTHORIZED` par
exemple ; code 4, HTTP 200). Une option malformée sort toujours en 2, même si le projet n'existe pas.

Une page vide veut donc dire que ce qui est nommé existe et ne porte rien. Les codes de la CLI qui changent :

| Commande | Projet absent | Sans snapshot `ACTIVE` | Changement, exigence ou référence absents |
|---|---|---|---|
| `sync-status` | 0 → 3 | 0, `UNKNOWN`, inchangé | — |
| `requirements find`, `changes list`, `quality` | 3, inchangé | 3 → 4 | — |
| `trace-requirement`, `changes get`, `change-context`, `analyze-change` | 3, inchangé | 3 → 4 | 3, inchangé |
| `constraints list`, `decisions list`, `tasks list` | 3, inchangé | 3 → 4 | 0 → 3 |
| `constraints evaluate`, `acceptance-criteria list` | 4 → 3 | 4, inchangé | 0 → 3 |
| `change-orchestration state` et `transition-check`, `lifecycle apply`, `augmented-context requirement` et `change`, `external-references resolve` | 4 → 3 | 4, inchangé | 4 → 3 |
| `external-references list`, `composition status` et `conflicts` | 4 → 3 | 4, inchangé | — |
| `composition sync` | 4 → 3 | publie, inchangé | — |
| `query execute`, `views execute`, `export query`, `export view`, portée projet | 0 → 3 | 0 → 4 | — |
| `policy evaluate`, `policy dry-run`, portée projet | 0 ou 4 selon la décision → 3 | code de la décision ; 0 → 4 si une règle `QUERY_ASSERTION` lit ce projet | — |

Les statuts HTTP qui changent :

| Route | Avant | Maintenant |
|---|---|---|
| `composition`, `composition/conflicts`, `orchestration`, `transition-check`, `lifecycle-transitions`, projet absent | 409 | 404 |
| `orchestration`, `transition-check`, `augmented-context`, `external-references/{referenceId}/resolution`, entité absente | 409 | 404 |
| `lifecycle-transitions`, changement absent | 409, ou 200 `NOT_AUTHORIZED` | 404 |
| `queries/execute`, `exports`, `saved-views/{id}/execute` et `export`, portée projet | 200 sans ligne | 404 si le projet est absent, 409 sans snapshot `ACTIVE` |
| `policies/evaluate`, `policies/dry-run`, portée projet, projet absent | 200 avec une décision | 404 |

Avec MCP, `get_sync_status` rend une erreur pour un projet absent, et non plus `UNKNOWN`. Les requêtes, les vues et les exports à portée
projet rendent une erreur au lieu d'un résultat vide. `evaluate_policies` et `dry_run_policy_pack` rendent une erreur pour un projet absent, au
lieu d'une décision. `apply_change_lifecycle_transition` répond « change not found » pour un
changement absent, et non plus `NOT_AUTHORIZED`. Les autres outils étaient déjà en erreur ; leur texte dit maintenant `project not found`
pour un projet absent, et `requirement not found` pour une exigence absente.

À faire, dans un script, un client HTTP ou un client généré :

- séparer 3 (identifiant à corriger) de 4 (projet à synchroniser). Un script qui lançait `sync` après un 3 doit le faire après un 4 ;
- admettre 404 et 409 là où une réponse vide arrivait. L'OpenAPI de 1.2.6 les déclare sur chaque route concernée ;
- **vérifier les identifiants de projet passés à `policy evaluate`** : un identifiant faux rendait `PASS` quand aucune politique n'y était
  active. Il sort en 3 ;
- **évaluer les projets jamais synchronisés qui ont des politiques** : une règle `QUERY_ASSERTION` y comptait zéro ligne et pouvait
  rendre `PASS`. Elle rend `UNKNOWN`, donc `policy evaluate` et `policy dry-run` sortent en 4 au lieu de 0. La première `sync`
  règle le cas.

**Changement archivé : la réponse le dit (rupture).** Trois lectures du travail en cours changent de réponse. En 1.2.5, elles rendaient pour un
changement archivé une page vide, ou « change not found ». Elles répondent maintenant `change is archived: <changeId>; only changes in
progress are assessed` :

| Lecture | Avant | Maintenant |
|---|---|---|
| `constraints evaluate` | 0, page vide | 4 |
| `GET /api/v1/projects/{projectId}/changes/{changeId}/status` et `/blocking-conditions` | 404 | `409 STATE_CONFLICT` |
| outils MCP `get_change_status` et `get_blocking_conditions` | erreur `change not found` | erreur `change is archived` |

À faire : un script qui prenait la page vide pour « aucune contrainte », ou un client qui lisait 404, traite 4 ou 409. Le changement se lit
toujours par `changes get`, et ses contraintes par `constraints list`. Une transition de cycle de vie et `change-orchestration state` répondent
toujours « change not found » pour un changement archivé.

**Répertoire d'un projet disparu : même réponse partout.** Quand le répertoire d'un projet enregistré a été déplacé, supprimé ou démonté,
la réponse est maintenant un refus d'état, qui nomme le projet et ne modifie rien :

| Surface | Avant | Maintenant |
|---|---|---|
| `sync`, `analyze-change` | code 2 | code 4 |
| `composition sync` | code 4, `no supported real provider detected` | code 4, `project workspace is no longer a directory` |
| `POST /api/v1/projects/{projectId}/sync`, serveur distant, répertoire sous une racine autorisée | 400 | `409 STATE_CONFLICT` |
| la même route, serveur local, et les outils MCP | 409, outil en erreur | inchangé |

La CLI ajoute la racine enregistrée ; HTTP et MCP ne disent aucun chemin. À faire : un script qui lisait 2 sur ces commandes, ou un client
qui lisait 400, traite 4 ou 409 : remettre le répertoire en place, puis relancer. `projects add` avec un répertoire absent sort toujours
en 2, et un répertoire hors des racines autorisées reste refusé en 400. Le message d'un projet dont la racine n'est pas un
répertoire local change aussi ; son code reste 4, ou 409.

**Validation d'un snapshot en échec : HTTP répond `409` et non plus `500`.** Quand la validation du nouveau snapshot échoue,
`POST /api/v1/projects/{projectId}/sync` répondait par une erreur interne, sans raison. Il rend maintenant `409 STATE_CONFLICT` avec le
message du refus, comme les autres refus d'une synchronisation. Le nom du type du refus remplace le message quand celui-ci nomme un
emplacement du serveur ou dépasse 512 caractères. La CLI sort toujours en 4 et `sync_project` rend toujours une erreur d'outil. Le
snapshot en service reste en place. À faire : un client HTTP qui relançait `sync` sur un 500 doit traiter ce 409. Relancer une fois ;
si le refus revient, consulter le journal opérationnel, où l'événement `SNAPSHOT_PUBLISH_FAILED` donne le type de la cause dans
`causeType`.

**Une révision n'est enregistrée qu'avec un snapshot publié.** `sync --revision B` sans fichier modifié ne publie rien ; 1.2.5
enregistrait pourtant B, et `sync-status` annonçait une révision que le snapshot lu ne portait pas. 1.2.6 garde la révision du
snapshot en service. Quatre choses à savoir :

- un script qui lit dans `sync-status` la révision qu'il vient de demander y trouve celle du snapshot. Pour attacher une révision
  sans changement de source : `morpheus sync --force --revision <revision>`, ou, pour un projet composé,
  `morpheus composition sync --project <projectId> --revision <revision>` ;
- le reçu de `sync`, sur la CLI, MCP et HTTP, porte un champ de plus, `unattachedRevision` : la révision demandée quand elle n'a pas
  été attachée, `none` sinon (`null` dans le JSON de la CLI). **Un client HTTP qui valide les réponses contre le schéma `SyncResult`
  de 1.2.5 refuse ce champ aussi.** HTTP publie à chaque appel : il y vaut toujours `none` ;
- une base où l'état et le snapshot ne disent pas la même révision est corrigée par la première synchronisation sans changement. Si
  cette `sync` ne donne pas de `--revision`, elle publie une fois, et le nouveau snapshot n'a plus de révision ;
- `composition sync --revision C` met à jour l'état de synchronisation : `sync-status` rend C et `FRESH`. En 1.2.5, il restait à
  l'ancienne révision, ou à `UNKNOWN` pour un projet jamais synchronisé autrement.

**`sync` ne remplace plus un projet composé (rupture).** En 1.2.5, un `sync` lancé après `composition sync` publiait le contenu du seul
provider du projet : celui des autres disparaissait sans avertissement. `sync`, `sync --force`, l'outil MCP `sync_project` et
`POST /api/v1/projects/{projectId}/sync` refusent maintenant, sans rien écrire, dès qu'un autre provider que celui du projet a contribué
au snapshot en service : code 4, outil en erreur, `409 STATE_CONFLICT`. Le message nomme les providers et la commande à lancer. Un projet
composé avant la mise à niveau est protégé dès l'ouverture de la base. Si la composition est publiée pendant l'appel, le refus est le
même et la tentative reste inscrite en échec. À faire :

- un script qui appelle `sync` sur un projet composé appelle `morpheus composition sync --project <projectId>` ;
- pour revenir au seul provider du projet : `morpheus sync --project <projectId> --replace-composition`. `--force` ne suffit pas, et ni
  HTTP ni MCP n'offrent ce remplacement ;
- un client HTTP ou un assistant ne relance pas : le refus reste le même tant que la composition est en service. La commande se lance
  sur la machine qui tient la base MORPHEUS.

**`composition sync` refuse deux cas qu'elle publiait (rupture).** Dans les deux, code 4 et le snapshot en service reste en place :

- un provider ne prend plus en charge le répertoire alors que ses sources sont là : `openspec/config.yaml` sans schéma, au schéma non
  pris en charge, ou supprimé après une composition. En 1.2.5, il était écarté sans avertissement et son contenu quittait le projet. Le
  message nomme le provider et la raison. À faire : corriger la source, ou supprimer le répertoire du provider (`openspec/` ou
  `morpheus/`) pour le retirer de la composition ;
- une source ne peut pas être relevée, par exemple un fichier de plus de 64 Mio : `source scan is incomplete`, comme pour `sync`.

Une source rejetée à la lecture, par exemple un changement OpenSpec mal formé, était déjà refusée avec le code 4. Le message nomme
maintenant le provider et les catégories non lues, aucun candidat en échec n'est créé, et `sync-status` porte l'échec.

**MCP : un outil retiré.** `check_product_update` n'est plus servi. Seul le profil complet (`--tools all`, ou aucune option) le
servait : un client lancé avec `--tools core` ne voit aucun changement. L'outil ne rendait qu'un refus : aucune réponse utile n'est
perdue. Un client qui l'appelle encore reçoit l'erreur d'un outil inconnu, et sa session continue. Si une liste d'autorisation d'un
client nomme cet outil, retirer le nom : l'effet d'un nom inconnu dans cette liste dépend du client. La recherche d'une mise à jour
se lance par `morpheus update-check --manifest` ([PRODUCT_INTEGRITY.md](PRODUCT_INTEGRITY.md)).

**Politiques : une garde sur un changement absent ou archivé ne réussit plus.** Une règle `CONSTRAINT_GUARD` qui nommait un
changement absent de la dernière publication, ou archivé, rendait `PASS` en 1.2.5 ; une règle `LIFECYCLE_GUARD` dans le même cas
faisait échouer toute l'évaluation. Les deux rendent maintenant `UNKNOWN` avec la raison, et les autres règles du pack sont
évaluées. Ce qui change pour un appelant :

- **`policy evaluate` et `policy dry-run` passent du code de sortie 0 au code 4** quand une telle garde de contraintes était la seule à ne
  pas pouvoir être vérifiée. Un pipeline qui bloque sur un code non nul s'arrête donc. Avec une garde de cycle de vie, le code était
  déjà 4, mais avec une erreur ; c'est maintenant un rapport ;
- **HTTP répond `200` avec la décision `UNKNOWN`** là où une garde de cycle de vie donnait `409`. Un client qui se fiait au statut
  doit lire la décision du rapport. L'outil MCP rend de même un rapport au lieu d'une erreur.

À faire : évaluer chaque projet qui a des politiques actives, et chercher `is absent from the ACTIVE snapshot` ou
`is archived in the ACTIVE snapshot` dans les raisons. Retirer du pack la garde d'un travail terminé (ou désactiver le pack avec
`policy deactivate` si elle est sa seule règle), corriger l'identifiant, ou poser un
override explicite : [POLICY_PACKS.md](POLICY_PACKS.md#une-garde-dont-le-changement-est-absent-ou-archivé). Archiver un changement
OpenSpec change son identifiant : retirer ses gardes au moment de l'archiver évite cet arrêt.

**Nouveau : analyser un changement en HTTP.** `GET /api/v1/projects/{projectId}/changes/{changeId}/analysis?depth=` rend ce que rendent
`analyze-change --json` et l'outil MCP `analyze_change` : ce que le changement en cours, lu dans le workspace tel qu'il est, touche dans la dernière
publication. Rien n'est écrit. Un changement absent du workspace ou archivé reçoit `404`, un projet jamais synchronisé `409`. Sur le serveur distant,
la route demande le rôle `WRITE` ([TEAM_REMOTE_SERVER.md](TEAM_REMOTE_SERVER.md#rôles-et-autorisation-distante)). Aucune réponse existante ne change.

**Analyse d'un changement : l'archive n'est plus lue.** `analyze-change` et l'outil MCP `analyze_change` ne lisent pas les changements
archivés du workspace. L'analyse d'un changement en cours rend le même résultat, et un document archivé mal formé ne la refuse plus ;
`sync` le refuse toujours, en nommant le fichier.

**Analyse d'un changement : une exigence écrite sous deux sections est un refus d'état.** Quand un changement écrit la même exigence sous deux
sections, par exemple `ADDED` et `MODIFIED`, `analyze-change` sort en 4 et non plus en 2, avec `change <changeId> has more than one delta for the
requirement <clé> (ADDED, MODIFIED); write one`. L'outil MCP `analyze_change` rend toujours une erreur ; son texte nomme maintenant le
changement, l'exigence par sa clé et les sections. À faire : un script qui lisait 2 traite 4 ; garder une seule section, puis relancer.

**Plugins provider : à reconstruire.** Un plugin qui construit `NormalizedProjectContent` par son constructeur canonique doit
aussi lui donner un historique d'exigences. L'API du SDK passe à la version 2. Un plugin qui déclare `sdk.apiVersion=1` est refusé avant
d'être chargé, avec `SDK_API_VERSION_MISMATCH` ; il reste visible dans la liste des plugins. Le reconstruire contre 1.2.6 et
déclarer `sdk.apiVersion=2` ([PROVIDER_SDK.md](../developer/PROVIDER_SDK.md)). Le nouveau JAR a une autre empreinte SHA-256 : mettre
à jour celle que l'activation reçoit. Les providers livrés avec MORPHEUS ne sont pas concernés.

**Serveur distant : un chemin hors des racines autorisées.** L'enregistrement d'un projet et le probe d'un plugin répondent maintenant le
même `400`, `workspace is outside the server-configured allowed roots`, que le répertoire existe ou non. En 1.2.5, un répertoire absent
donnait `workspace must be an existing real directory`, et le client pouvait en déduire ce que le disque contient. Sous une racine
autorisée, un lien est refusé par `symbolic workspace path is not allowed`. Les statuts ne changent pas ; adapter un client qui lit ces
textes.

**Windows : un lecteur absent.** `projects add --workspace Q:projet` et `POST /api/v1/projects` refusent un chemin relatif à un
lecteur qui n'est pas monté comme un répertoire inexistant : code 2, ou `400`. En 1.2.5, ce chemin provoquait une erreur interne.

**Serveur distant.** Une écriture lente du journal d'accès ne bloque plus les autres requêtes. La limite connue de 1.2.4 et 1.2.5,
décrite dans [TEAM_REMOTE_SERVER.md](TEAM_REMOTE_SERVER.md), est levée ; aucun réglage ne change.

**Fichiers et répertoires créés privés.** La base, ses copies, ses sauvegardes, les journaux et le fichier d'identités sont
réservés au compte qui exécute MORPHEUS dès l'instant où ils existent. Un répertoire de données, de sauvegarde ou d'identités que
MORPHEUS crée l'est aussi. Un répertoire déjà présent garde ses droits. Trois effets sont visibles :

- un journal (`morpheus-operational.jsonl`, `morpheus-remote-access.jsonl`, `morpheus-remote-access-writes.jsonl`) que d'autres
  comptes peuvent lire est restreint au démarrage, avec ses fichiers plus anciens. Un outil de collecte qui le lisait sous un
  autre compte perd cet accès : le faire tourner sous le compte de MORPHEUS, ou lui donner une copie ;
- un journal qui ne peut pas être restreint, parce qu'il appartient à un autre compte ou n'est pas un fichier, refuse le démarrage
  (`OPERATIONAL_LOG_FILE_UNUSABLE` ou `ACCESS_JOURNAL_UNAVAILABLE`) ;
- un emplacement qui accepte les droits sans les appliquer, comme certains partages réseau et volumes FAT, est refusé pour la base,
  ses copies, les journaux et le fichier d'identités. **Une base qui se trouve déjà sur un tel volume ne s'ouvre plus** : la
  déplacer sur un disque local avant la mise à niveau.

**Windows, MORPHEUS lancé en administrateur.** L'accès va maintenant au compte qui exécute MORPHEUS, avec ou sans élévation. Une
version antérieure lancée en administrateur a pu donner la base au groupe Administrateurs : elle est alors refusée au même compte
sans élévation. L'ouvrir une fois avec 1.2.6 lancé en administrateur la répare. Le fichier d'identités n'est jamais réparé à la
lecture : lui rendre l'accès au compte dans ses propriétés, onglet Sécurité, ou lancer en administrateur
`morpheus server identity rotate --principal <nom>`, qui le réécrit au nom du compte. Cette commande remplace le jeton de
l'identité : l'ancien est refusé dès la requête suivante, il faut donner le nouveau au client. Un
répertoire déjà présent garde ses droits : s'il a été créé de la même façon, les rendre au compte de même.

Le contenu d'une base, d'une sauvegarde et d'un journal déjà écrits ne change pas.

**Setup Windows : données dans le répertoire du programme.** Une installation ou une mise à jour que 1.2.5 acceptait est
refusée quand les données ou la configuration sont dans le répertoire du programme, ou quand celui-ci contient une base
MORPHEUS. 1.2.5 les effaçait. Le refus nomme l'emplacement ; le déplacer, puis relancer le setup :
[INSTALLATION.md](INSTALLATION.md#des-données-morpheus-sont-dans-le-répertoire-du-programme). Ne pas désinstaller 1.2.5
avant : son désinstalleur efface tout ce répertoire. Celui de 1.2.6 n'y retire que le programme.

**Setup Windows silencieux : nommer les clients IA.** 1.2.5 mettait à jour, sans qu'on le demande, un client déjà configuré dont
l'entrée était périmée. 1.2.6 ne modifie que les clients nommés par `/MORPHEUSMCPCLIENTS`. Un déploiement qui comptait sur
cette mise à jour doit les nommer ; `%LOCALAPPDATA%\MORPHEUS\install.log` liste ceux qui restent à réparer. Nommés, Copilot CLI
et Claude Code sont mis à jour, ce que 1.2.5 annonçait sans le faire ; Codex garde son entrée, comme toute entrée modifiée à la
main : [MCP_CLIENTS.md](MCP_CLIENTS.md#1-installation-windows-recommandée).

**Setup Windows : le terminal suit les répertoires choisis.** Après une installation Avancée, les commandes `morpheus` du terminal
ouvraient encore la base par défaut, alors que les clients IA utilisaient les répertoires choisis. 1.2.6 écrit
`MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR` pour l'utilisateur : **le terminal change de base**, ses journaux et ses
sauvegardes aussi. L'ancienne base reste sur le disque ; `morpheus --data-dir "%LOCALAPPDATA%\MORPHEUS\data" projects list` la
lit dans l'invite de commandes. Une archive portable lancée par le même utilisateur suit aussi ces variables. Le résumé du setup annonce le
changement. Une mise à jour silencieuse ne change pas la base du terminal si seuls les clients IA portaient ces répertoires.
Après un retour à 1.2.5, ces deux variables restent : les retirer à la main dans les variables d'environnement de Windows.

1.2.5 ne retenait pas les répertoires choisis. À la première mise à jour, 1.2.6 les reprend des clients IA configurés ; si
aucun ne l'est, les choisir une dernière fois dans l'installation Avancée. Vérifier dans tous les cas ceux que la page affiche :
[INSTALLATION.md](INSTALLATION.md#choisir-les-répertoires-de-données-et-de-configuration).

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
Créée avec 1.2.6, elle est déjà en V031, et `server restore` de 1.2.5 la refuse.

**Le filet.** À sa première ouverture d'une base au schéma plus ancien que le sien, 1.2.6 en écrit lui-même une copie avant
de la migrer, à côté de la base :

```text
morpheus.db.pre-migration-v<schéma d'origine>-<horodatage UTC>-<8 caractères>.db
```

Elle se vérifie et se restaure comme une sauvegarde (`server backup verify`, `server restore`). S'il ne peut pas l'écrire,
1.2.6 refuse de migrer (`PRE_MIGRATION_BACKUP_FAILED`) et la base reste intacte. Pour une base de 1.2.5, le schéma d'origine
est `029`. Il y a une copie par tentative de migration, aucune n'est supprimée automatiquement, et elles sont sur le même disque
que la base : le filet ne remplace pas l'étape ci-dessus.

## Installation

Vérifier le SHA-256 de chaque asset téléchargé avant de l'utiliser. Les installer comme ceux de la version précédente,
en remplaçant les fichiers programme et sans toucher à l'état persistant :
[INSTALLATION.md](INSTALLATION.md).

## Premier démarrage et vérifications

```text
morpheus --version
morpheus --json product-info
```

La première commande qui ouvre la base la migre. Une sauvegarde créée à partir de ce moment, puis vérifiée par
`server backup verify`, annonce le schéma 31 dans son champ `schemaVersion`.

## Retour à 1.2.5

Réinstaller les fichiers 1.2.5 ne suffit pas : le programme 1.2.5 refuse d'ouvrir une base migrée, avec

```text
SQLite schema version 31 is newer than supported 29
```

Il n'existe pas de migration descendante. Le retour se fait ainsi :

1. Arrêter tous les processus MORPHEUS 1.2.6.
2. Mettre de côté une copie de la base V031, pour diagnostic.
3. Remettre le programme 1.2.5.
4. Restaurer, avec 1.2.5, la sauvegarde prise avant la mise à niveau, ou à défaut la copie avant migration que 1.2.6 a écrite :

   ```text
   morpheus server restore --file <fichier de sauvegarde> --confirm
   ```

5. Démarrer 1.2.5 et vérifier projets, snapshots actifs et historique.
6. Retirer ou adapter les intégrations MCP qui pointent vers le binaire 1.2.6.
7. Sous Windows, le setup 1.2.5 propose de nouveau les répertoires par défaut : choisir les vôtres dans l'installation Avancée.
   `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR` restent en place et 1.2.5 les suit ; les retirer à la main si le terminal doit
   revenir à la base par défaut.

La restauration est hors ligne : elle échoue tant qu'un serveur tient la base, et ne doit jamais être tentée par-dessus
une base utilisée par une instance active.

**Ce qui est perdu.** Tout ce qui a été enregistré par 1.2.6 après la sauvegarde — publications, changements,
politiques, vues — n'existe pas dans la sauvegarde et ne revient pas.

## Dépannage

### `is newer than supported`

Le programme est plus ancien que la base, ou que la sauvegarde, qu'on lui présente. Il n'existe pas de migration
descendante. Utiliser la version qui a migré la base, ou suivre « Retour à 1.2.5 ».

### `OPERATIONAL_LOG_FILE_UNUSABLE` ou `ACCESS_JOURNAL_UNAVAILABLE` au démarrage

MORPHEUS ne peut pas réserver le journal, ou un de ses fichiers plus anciens, au compte qui l'exécute. Vérifier que chaque fichier du
journal est un fichier ordinaire et appartient à ce compte, ou le déplacer hors du répertoire ; un nouveau est créé au démarrage.

### `stays open to other accounts` ou `is open to other accounts`

L'emplacement n'applique pas les droits demandés. Placer les données sur un disque local qui gère les droits (NTFS, ext4, APFS…) avec
`--data-dir`.

### `the location does not guarantee permissions reserved for the account that runs MORPHEUS`

Ce motif suit `Cannot create SQLite server backup`, `PRE_MIGRATION_BACKUP_FAILED` ou `Cannot restore SQLite server backup` :
l'emplacement n'applique pas les droits demandés. Aucune copie n'est laissée et la base reste intacte. Pour une sauvegarde, choisir un
autre répertoire avec `--output-dir`. Une copie avant migration et une restauration s'écrivent à côté de la base : déplacer les données.

Trois autres motifs existent :

- `a file of that name exists already` : choisir un autre nom ;
- `a file cannot be created at that location` : vérifier les droits du répertoire et la place disponible ;
- `the account that runs MORPHEUS cannot be resolved, or is not the one this process runs as` : relancer MORPHEUS depuis une session
  ordinaire de ce compte.

### `Sensitive path` suivi d'un emplacement

Un autre compte peut écrire dans le répertoire de la base ou de la sauvegarde, ou dans un de ses parents. Ce refus vient avant toute
création et remplace les motifs ci-dessus ; lu en local, il nomme l'emplacement et, sous Windows, le compte. Retirer à ce compte
l'écriture dans ce répertoire, ou en choisir un autre : `--output-dir` pour une sauvegarde, `--data-dir` pour les données.
