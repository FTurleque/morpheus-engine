# MORPHEUS 1.2.6 — Notes de version

Statut : **EN PRÉPARATION — non publiée**

Cette page recense ce qu'un utilisateur de 1.2.5 doit connaître avant de mettre à niveau. La version publiée reste la 1.2.5.

## À lire avant d'installer

- **Sauvegarde obligatoire.** La première ouverture de la base par 1.2.6 fait passer son schéma de V029 à V031, et 1.2.5
  refuse ensuite de l'ouvrir. Prendre la sauvegarde **avec 1.2.5**, avant d'installer :
  [`UPGRADE_1_2_6.md`](../UPGRADE_1_2_6.md).
- **Ne pas désinstaller 1.2.5 avant de mettre à niveau** si les données ou la configuration sont dans le répertoire du
  programme : son désinstalleur efface tout ce répertoire. Le setup 1.2.6 refuse ce cas et nomme l'emplacement à déplacer.
- **Une base sur un volume qui n'applique pas les droits** (certains partages réseau, volumes FAT) ne s'ouvre plus : la
  déplacer sur un disque local avant la mise à niveau.
- **Plugins provider** : reconstruire contre 1.2.6 et déclarer `sdk.apiVersion=2`.

## Nouveautés

### Historique d'une exigence

`morpheus requirements history --requirement <requirementId>`, l'outil MCP `get_requirement_history` et la route HTTP
`GET /api/v1/projects/{projectId}/requirements/{requirementId}/history` disent quels changements archivés déclarent avoir écrit
une exigence, et lequel est à son origine quand l'archive le prouve. Après la mise à niveau, lancer une fois
`morpheus sync --project <projectId> --force`, ou `morpheus composition sync --project <projectId>` pour un projet composé.

### Analyse d'un changement en HTTP

`GET /api/v1/projects/{projectId}/changes/{changeId}/analysis` rend ce que rendent `analyze-change --json` et l'outil MCP
`analyze_change`. Sur le serveur distant, la route demande le rôle `WRITE`.

### Archive OpenSpec volumineuse

Les changements archivés ont leur propre budget de lecture. Une archive trop grande ne bloque plus la synchronisation : le
contenu courant est publié en entier, avec les changements archivés les plus récents qui tiennent, et le reçu dit combien
ont été laissés de côté (`archivedChangesLeftOut`).

### Installeur Windows

- Les répertoires de données et de configuration choisis sont retenus d'une mise à jour à l'autre.
- Le terminal suit ces répertoires, comme les clients IA.
- La réparation des entrées de Copilot CLI et de Claude Code fonctionne.

## Corrections

- Les fichiers et répertoires créés par MORPHEUS (base, copies, sauvegardes, journaux, identités) sont réservés au compte qui
  l'exécute dès leur création.
- Sous Windows, une base utilisée en administrateur appartient au compte, et non plus au groupe Administrateurs.
- Une écriture lente du journal d'accès ne bloque plus les autres requêtes du serveur distant. La limite connue de 1.2.4 et
  1.2.5 est levée.
- Une révision n'est enregistrée qu'avec un snapshot publié : `sync-status` ne peut plus annoncer une révision que le
  snapshot lu ne porte pas.
- Une source illisible ou un lien placé sur le dossier d'un changement OpenSpec refuse la publication ; le snapshot en service
  reste en place.
- Une validation de snapshot en échec répond `409` en HTTP, avec sa raison, et non plus `500`.
- Le refus d'un projet dont le provider n'est pas embarqué liste les providers disponibles.
- L'aide de `policy audit` montre `--offset` et `--limit`, et les exemples du guide des requêtes sont acceptés par le
  produit.
- La liste complète des outils absents du profil MCP `core` est donnée dans [MCP_CLIENTS.md](../MCP_CLIENTS.md).
- La première synchronisation enregistre les nouvelles identités en une seule fois : une lecture refusée n'en enregistre
  plus aucune.

## Changements de comportement

Les points marqués **rupture** peuvent demander d'adapter un script, un client HTTP ou un assistant. Le détail et les gestes
à faire sont dans [`UPGRADE_1_2_6.md`](../UPGRADE_1_2_6.md#changements-à-connaître).

| Sujet | 1.2.5 | 1.2.6 |
|---|---|---|
| Projet, changement ou exigence introuvable (**rupture**) | erreur, page vide ou succès selon la commande | code 3, HTTP 404, outil MCP en erreur |
| Projet existant jamais synchronisé (**rupture**) | confondu avec un projet absent, ou page vide | code 4, HTTP 409 |
| `sync` sur un projet composé (**rupture**) | remplaçait la composition sans le dire | refusé ; `--replace-composition` pour remplacer |
| `composition sync` quand un provider ne lit plus ses sources (**rupture**) | publiait sans ce provider | refusé |
| Lecture du travail en cours sur un changement archivé (**rupture**) | page vide ou « introuvable » | « change is archived » |
| Répertoire d'un projet disparu | codes différents selon la surface | refus d'état qui nomme le projet |
| Garde de politique sur un changement absent ou archivé | `PASS`, ou erreur | `UNKNOWN`, avec la raison |
| Outil MCP `check_product_update` (**rupture**) | servi, ne rendait qu'un refus | retiré |
| Setup silencieux (**rupture**) | réparait aussi des clients IA non nommés | ne touche que ceux de `/MORPHEUSMCPCLIENTS` |
| Répertoires personnalisés (**rupture**) | ignorés par le terminal | le terminal change de base |

La publication lit aussi les deltas des changements archivés : la synchronisation est plus lente, d'environ un tiers sur le
dépôt de MORPHEUS, et un delta illisible la refuse.

## Voir aussi

- [`UPGRADE_1_2_6.md`](../UPGRADE_1_2_6.md)
- [`RELEASE_NOTES_1.2.5.md`](RELEASE_NOTES_1.2.5.md)
