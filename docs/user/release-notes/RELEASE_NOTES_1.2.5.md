# MORPHEUS 1.2.5 — Notes de version

Statut : **PUBLISHED / STABLE / LATEST**

Publication : 26 décembre 2026

Cette page recense ce qu'un utilisateur de 1.2.4 doit connaître avant de mettre à niveau.

## À lire avant d'installer

La première ouverture de la base par 1.2.5 fait passer son schéma de V028 à V029. MORPHEUS 1.2.4 refuse ensuite de
l'ouvrir. Prendre une sauvegarde **avec 1.2.4**, avant d'installer : la marche à suivre et le retour en arrière sont dans
[`UPGRADE_1_2_5.md`](../UPGRADE_1_2_5.md).

Le passage de 1.2.4 à 1.2.5 utilise l'installeur 1.2.5 : c'est déjà lui qui nomme les programmes ouverts.

## Limite connue

Le **serveur distant** (`morpheus api --remote`) peut cesser de répondre quelques secondes quand le disque qui porte son journal
d'accès est lent. Le défaut existe aussi en 1.2.4. La CLI, le serveur local et le serveur MCP ne sont pas concernés. La
version suivante le corrige.

## Nouveautés

### Installeur Windows : les programmes qui bloquent sont nommés

Quand un programme lancé depuis le répertoire d'installation tient ses fichiers ouverts, l'installeur le nomme, avec le
client IA qui l'a lancé, et propose de réessayer, de fermer ces seuls programmes ou d'annuler. Il ne ferme jamais le
client IA. En mode silencieux, il refuse sans rien fermer ni modifier.

### Recherche d'exigences : scénarios, accents et ordre des résultats

- La recherche lit aussi les scénarios et ignore la casse et les accents. Elle répond de la même façon en CLI, en HTTP et
  par MCP.
- Les exigences dont le titre ou la clé porte tous les termes viennent d'abord, puis celles qu'il faut trouver par
  l'énoncé, puis celles qu'il faut trouver par les scénarios.
- `œ`, `ß` et `ø` ne sont pas convertis : `oeuvre` ne trouve pas « œuvre ».

### CLI : aide par commande et projet déduit du dossier

- `morpheus sync --help`, `morpheus sync -h` et `morpheus help sync` affichent l'aide de la commande. Il en va de même pour
  les autres commandes. L'aide générale est rangée par usage.
- 22 commandes, dont `sync`, prennent le projet enregistré qui contient le dossier courant quand `--project` manque. Si
  deux projets conviennent, la commande refuse et les nomme. `composition sync` garde `--project` obligatoire.

### MCP : projets, synchronisation, qualité et profil d'outils

- `list_projects` liste les projets enregistrés et `sync_project` en synchronise un. Un assistant ne peut pas enregistrer un
  projet : cela reste une commande de l'utilisateur, `morpheus projects add`.
- `get_quality_report` et `analyze_change` rendent le rapport qualité et l'analyse d'un changement.
- À la connexion, le serveur envoie un mode d'emploi. Chaque paramètre est décrit, et les outils qui ne font que lire sont
  annotés comme tels.
- `morpheus mcp --stdio --tools core` sert un catalogue court. Sans cette option, tous les outils restent servis.

### Changements OpenSpec archivés

La synchronisation d'un projet OpenSpec lit aussi `openspec/changes/archive/`. Les changements archivés s'obtiennent par
`morpheus changes list --archived`, par l'argument `archived` de l'outil MCP `list_changes` et par `archived=true` en HTTP.
Sans ce filtre, aucune liste ne change. Un projet dont les fichiers n'ont pas changé ne publie son archive qu'avec
`morpheus sync --force`.

### Rapport qualité : exigences sans scénario

Une exigence sans scénario produit un constat d'information, `REQUIREMENT_WITHOUT_SCENARIO`, et le rapport donne la part
des exigences couvertes par un scénario. Quand le projet n'a aucun scénario, cette part vaut `null`, avec le statut
`NO_SCENARIO_OBSERVED`.

## Changements de comportement

| Sujet | 1.2.4 | 1.2.5 |
|---|---|---|
| Ordre d'une recherche d'exigences avec termes | ordre des identités | titre et clé, puis énoncé, puis scénarios |
| Reçu d'une synchronisation sans changement | décomptes à zéro | décomptes de la publication active |
| `analyze-change` sur un changement inconnu | code de sortie 2 | code de sortie 3, `change not found in the workspace: …` |
| Métrique `FINDINGS` d'une règle de politique | compte tous les constats | ne compte plus les constats d'information |
| Changement rendu en JSON, par MCP ou par HTTP | — | deux champs de plus, `archived` et `archivedOn` |
| Texte cité par projet | 4 Mio au plus | 12 Mio au plus |

Une règle de politique « aucun constat » peut donc passer là où elle bloquait, et une règle qui exige un nombre minimal de
constats peut échouer.

Lire les archives rend la première synchronisation plus longue et la base plus grande. Mesure sur le dépôt de MORPHEUS :
de 16 à 43 s, et de 17 à 31 Mo.

## Voir aussi

- [`UPGRADE_1_2_5.md`](../UPGRADE_1_2_5.md)
- [`RELEASE_NOTES_1.2.4.md`](RELEASE_NOTES_1.2.4.md)
