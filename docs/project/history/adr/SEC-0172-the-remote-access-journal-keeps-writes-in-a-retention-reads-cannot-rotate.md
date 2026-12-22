---
id: SEC-0172
title: "Le journal d'accès distant garde les écritures dans une rétention que les lectures ne font pas tourner"
domain: security
rules: true
files: ["docs/user/TEAM_REMOTE_SERVER.md"]
---

# Le journal d'accès distant garde les écritures dans une rétention que les lectures ne font pas tourner

> **Archivé.** Cette décision est reprise par [ADR-0188](../../../architecture/adr/SEC-0188-tracer-les-identites-et-les-acces-distants.md). Ce texte n'est plus en vigueur et n'est pas tenu à jour.

- Statut : **Remplacée par ADR-0188**
- Date : 2026-12-15
- Remplace : ADR-0113

## Context

Le serveur distant authentifie chaque requête et autorise une seule fois sa route
(`MorpheusRemoteRoutePolicy.authorize`), qui fournit le gabarit de route et le rôle exigé ; chaque réponse porte un
identifiant de requête dans `X-Request-Id`. L'audit tenu à côté du fichier d'identités consigne ce qui arrive aux
identifiants (création, révocation, rotation), jamais ce à quoi ils servent. Sans autre trace, après l'usage abusif
d'un jeton d'écriture ou d'administration, rien ne dit quel principal a enregistré un projet, lancé une
synchronisation ou pris une sauvegarde, ni quand : le jeton à révoquer ne peut pas être désigné.

Options écartées pour le journal :

- **Tout servir et compter.** Une mutation non attribuée passerait dès que le disque est plein, c'est-à-dire au moment
  où quelqu'un a pu le remplir exprès.
- **Tout refuser, lectures comprises.** Un disque plein rendrait le serveur muet, y compris pour la route de statut
  qui dit pourquoi.
- **Consigner le chemin brut.** Il porte des identifiants et son contenu est choisi par l'appelant.
- **Consigner les 401.** Le 401 n'a pas de principal : un journal qu'un appelant non authentifié peut remplir est un
  journal qu'il peut faire tourner jusqu'à en chasser ce qui compte ; il reste un compteur. Le 403, lui, a un
  principal, et c'est ce qu'une enquête cherche.
- **Étendre l'audit du fichier d'identités.** Il est borné à un nombre d'événements et réécrit avec le fichier : le
  trafic y chasserait les mutations d'identifiants, et chaque requête réécrirait le fichier qui authentifie.
- **Une route pour lire le journal.** C'est une surface de plus, avec sa ligne au manifeste et son rôle ; une décision
  séparée. Le journal est un fichier que l'opérateur lit.

Un journal unique a le défaut du 401 pour un principal authentifié : une ligne par requête autorisée, lectures
comprises, dans une seule rotation. Un jeton de rôle READ qui enchaîne des lectures (de l'ordre de quatre-vingt mille
requêtes pour la fenêtre par défaut) en chasse les traces des écritures et des actions d'administration, précisément
après l'abus d'un jeton WRITE ou ADMIN. Une borne de débit de lecture par principal protégerait aussi l'API, mais ajoute
un état par principal et refuse des clients honnêtes ; elle est écartée au profit d'une rétention propre aux écritures.

Raisons des règles retenues. Une ligne d'écriture produite seulement après la réponse manquerait pour la requête qui
a fait tomber le serveur, d'où la ligne `accepted` avant le service. Une route d'administration consultée en `GET`
(comme les métriques) compte comme une lecture : la refuser faute de journal retirerait à l'opérateur le compteur
`remote.access.journal.lost` au moment où il en a besoin. Une écriture de fichier placée entre la réponse et la
fermeture laisse le serveur HTTP du JDK fermer une connexion dont le corps de requête n'a pas été lu (après un 403
rendu sans lire le corps), et la requête suivante du client part sur une connexion en cours de fermeture. Un refus de
rôle va avec les lectures : un principal qui n'a pas le droit d'écrire ne doit pas pouvoir remplir la rétention des
écritures par des requêtes qu'on lui refuse.

## Decision

1. **Deux fichiers**, à côté du fichier d'identités, jamais dans celui-ci ni dans son audit : un objet JSON par ligne,
   privés au compte, chacun borné en taille et en générations (`RemoteAccessJournal.MAX_FILE_BYTES`,
   `KEPT_GENERATIONS`), avec l'écrivain du journal opérationnel en fichier (ADR-0146). `morpheus-remote-access-writes.jsonl`
   (`WRITES_FILE_NAME`) garde la requête qui modifie quelque chose et que son principal avait le droit de faire ;
   `morpheus-remote-access.jsonl` (`FILE_NAME`) garde le reste, refus de rôle compris. Chaque rétention tourne à part.
2. **Contenu** : l'instant, l'identifiant de requête, le principal, le rôle détenu et le rôle exigé, la méthode, le
   gabarit de route issu de la table des routes, le statut ; ni chemin, ni requête, ni en-tête, ni corps, ni jeton, ni
   empreinte.
3. **Quoi consigner** : un 403 l'est ; un 401, un 404 ou un 405 d'un appelant authentifié ne l'est pas.
4. **Deux lignes pour une mutation**, dans le même fichier : `accepted` avant le service, puis `completed` ; une
   lecture en laisse une. Une route d'administration en `GET` est une lecture (`usesPrivilegedConcurrency`).
5. **Un seul endroit** : l'issue s'écrit dans le `finally` de `serve`, après lecture du statut et fermeture de
   l'échange ; une réponse jamais envoyée est `unsent`.
6. **Échec** : une mutation dont `accepted` ne s'écrit pas est refusée, `503 ACCESS_JOURNAL_UNAVAILABLE` ; une lecture
   est servie ; `remote.access.journal.lost` monte. Un fichier qui ne s'ouvre pas empêche le démarrage.
7. **Risque écrit** : un principal autorisé à écrire peut faire tourner la rétention des écritures, et chaque écriture
   est attribuée ; la collecte continue des deux fichiers garde une trace au-delà de leur borne (`SECURITY.md`, guide).

## Do's and Don'ts

### Do

- Écrire les deux phases d'une mutation autorisée dans `morpheus-remote-access-writes.jsonl`, tout le reste dans
  `morpheus-remote-access.jsonl`.
- Consigner les 403 avec le principal, le rôle détenu et le rôle exigé, dans le fichier des lectures.
- Écrire `accepted` après le contrôle du rôle et avant tout service ; écrire l'issue une fois, dans le `finally`.
- Refuser par `503 ACCESS_JOURNAL_UNAVAILABLE` une mutation dont `accepted` ne s'écrit pas ; servir une lecture ;
  compter la perte ; refuser de démarrer si un fichier ne s'ouvre pas.
- Écrire dans `SECURITY.md` et le guide de l'opérateur ce qui fait tourner chaque rétention.

### Don't

- Ne pas consigner les 401, ni les 404 et 405 d'un appelant authentifié.
- Ne pas consigner le chemin, la requête, un en-tête, le corps, un jeton ni une empreinte.
- Ne pas verser un refus de rôle ni une lecture dans le fichier des écritures.
- Ne pas laisser `RemoteAccessJournal` lire l'échange HTTP ou un jeton.
- Ne pas écrire l'issue branche par branche, ni entre l'envoi de la réponse et `exchange.close()`.
- Ne pas faire figurer l'emplacement des fichiers dans une réponse distante ni dans le refus de démarrage.

## Consequences

### Positives

- Une mutation distante est attribuable à un principal, et l'enregistrement se joint à la réponse par `X-Request-Id`.
- Ni un appelant non authentifié ni un principal de rôle READ ne peut faire tourner la rétention des écritures.

### Négatives

- L'opérateur collecte deux fichiers au lieu d'un, et l'ordre entre une lecture et une écriture ne se lit plus dans une
  seule suite de lignes : l'instant et l'identifiant de requête les rapprochent.
- Un disque plein ou un fichier des écritures rendu inécrivable refuse les écritures distantes. C'est voulu, et le
  guide de l'opérateur le dit avec le nom du refus.
- Chaque requête ajoute une ligne sous verrou, deux pour une mutation ; le coût croît avec le nombre de requêtes
  simultanées, accepté devant celui d'une écriture SQLite.

### Risques

- La rotation perd les enregistrements les plus anciens de chaque fichier : un journal à conserver doit être collecté.
- Un principal de rôle WRITE ou ADMIN fait tourner la rétention des écritures par des écritures, toutes attribuées à lui.
- Le coût du verrou sous forte concurrence n'est pas mesuré sous Linux.

## Compliance and Enforcement

- Règle Archgate `SEC-0172-the-remote-access-journal-keeps-writes-in-a-retention-reads-cannot-rotate.rules.ts` :
  `operator-guide-names-the-journal-refusal`, `operator-guide-names-both-journal-files`.
- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m26/RemoteAccessJournalArchitectureTest.java` :
  issue écrite une fois dans le `finally`, acceptation après le contrôle du rôle, gabarit de route jamais le chemin, le
  journal ne lit ni l'échange ni un jeton.
- `morpheus-api/src/test/java/com/morpheus/api/remote/RemoteAccessJournalTest.java` :
  `aFloodOfReadsDoesNotRotateAWayAWriteRecord`, `theWriteRetentionRotatesWithinItsBound`,
  `aWriteFileThatCannotBeWrittenRefusesTheWriteAndLeavesTheReadsRecorded`.
- `morpheus-api/src/test/java/com/morpheus/api/remote/RemoteAccessJournalHttpTest.java` : à travers un vrai serveur,
  chaque requête laisse ses enregistrements dans le bon fichier ; fichier des écritures inécrivable : `503`, lecture
  servie.
- Revue : le texte du risque dans `SECURITY.md` et le guide.

## References

- [ADR-0113](0113-the-remote-server-records-who-was-authorized-to-do-what.md) — décision que celle-ci remplace.
- [ADR-0105](../../../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) — aucun secret réutilisable persisté.
- [ADR-0124](../../../architecture/adr/ARCH-0124-qualite-findings-et-faits-tri-etat.md) — une réponse dit ce qu'elle n'a pas pu observer.
- [ADR-0146](../../../architecture/adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) — journal opérationnel borné en fichier.
- [Guide du serveur d'équipe](../../../user/TEAM_REMOTE_SERVER.md)
- `SECURITY.md`
