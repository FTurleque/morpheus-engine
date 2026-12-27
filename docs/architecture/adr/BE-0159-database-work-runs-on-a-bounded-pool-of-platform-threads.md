---
id: BE-0159
title: "Le travail sur la base s'exécute sur un pool borné de threads plateforme"
domain: backend
rules: false
---

# Le travail sur la base s'exécute sur un pool borné de threads plateforme

## Context

Les deux serveurs HTTP exécutent chaque requête sur un thread virtuel. Le pilote SQLite est du code natif, et il attend
une base occupée à l'intérieur de l'appel natif : le thread virtuel reste monté sur son porteur, et il n'y a qu'autant
de porteurs que de processeurs. Quand assez de requêtes attendent la base, le serveur entier cesse de répondre, `health`
comprise, qui ne touche pourtant aucune base.

Ce sont les trames natives qui tiennent les porteurs, pas les moniteurs : le défaut se mesure sur un JDK où l'épinglage
par moniteur n'existe plus (JEP 491). `-Djdk.tracePinnedThreads` ne le montre pas, car il signale un thread qui se gare
épinglé, pas un thread occupé dans du code natif.

### Critères de décision

1. Une requête qui attend la base n'empêche pas les autres d'être servies. Ce critère prime.
2. L'attente est bornée et son dépassement a un nom.
3. Le comportement de l'admission est le même sur toute machine.

### Alternatives

Étudiées à l'époque de la décision :

- **Remplacer les moniteurs par des verrous, ou passer à un JDK plus récent** — ne libère pas un thread qui attend dans
  du code natif ; le second coûte le plus cher (Enforcer, CI, runtime embarqué).
- **Agrandir l'ordonnanceur (`jdk.virtualThreadScheduler.parallelism`)** — déplace la limite, et exige une propriété
  système que le lanceur devrait porter.
- **Servir toutes les requêtes sur un pool plateforme borné** — `health` attendrait derrière celles qui attendent la
  base.
- **Lire le chemin dans le décorateur pour décider** — une lecture de chemin hors du parseur partagé ; enregistrer les
  routes sans base dans leur propre contexte dit la même chose.
- **Décorer le serveur distant comme le local** — chaque requête relayée occuperait un travailleur, et l'admission
  précéderait l'authentification : un appelant anonyme tiendrait la file des sauvegardes.
- **Dériver la taille du pool du nombre de processeurs** — un travailleur attend un fichier, il ne calcule pas ; et
  l'admission changerait d'une machine à l'autre.
- **Laisser une sauvegarde distante attendre sans délai** — elle tiendrait sa requête et sa place privilégiée sans fin,
  sans que rien ne le dise.

### Serveur local

- Le thread virtuel qui a reçu la requête se gare pendant que le travailleur la traite. Le gestionnaire est remis d'un
  bloc parce que `SqliteConnectionScope` est confinée à son thread.
- Les routes sans base sont celles de `MorpheusRootHttpRoutes.ANSWERED_WITHOUT_THE_DATABASE`. `readiness` interroge la
  base et passe par les travailleurs.
- Le sémaphore a `DATABASE_WORKERS` permis, tenus exactement pendant le traitement : la file interne du pool reste vide,
  la seule file est celle de l'admission, dans l'ordre d'arrivée.
- `ADMISSION_WAIT` vaut deux fois le délai d'occupation d'une connexion. Le refus porte `Retry-After`
  (`RETRY_AFTER_SECONDS`) et les en-têtes de toute réponse locale ; il est écrit par le thread de la requête.
- Égaler le plafond réglable de la façade ramènerait dans la base la contention évitée. Une requête admise par la façade
  peut donc attendre un travailleur dans la même borne et recevoir ce `429` relayé.
- Le décorateur arrête son pool avec le serveur (`RequestProtectedHttpServer.stopped`). Le gestionnaire écrit lui-même
  sa réponse, donc son appelant attend sa fin sans délai propre.

### Serveur distant

La façade relaie ses requêtes par HTTP : ses threads virtuels attendent le réseau et se garent. La sauvegarde est la
seule route qu'elle sert avec SQLite en main ; elle a son propre pool de `DatabaseCallWorkers`. `BACKUP_DEADLINE` est le
délai d'une écriture relayée ; au-delà, l'issue est inconnue et le travailleur garde sa place jusqu'au retour de
l'appel.

### L'horloge des réponses distantes

`TimedBoundedResponseWriter` (ADR-0170) tient un thread plateforme unique, qui surveille l'échéance d'une réponse de la
façade. Il n'exécute aucun travail SQLite. `DatabaseWorkArchitectureTest` ne le voit pas : il refuse les appels à
`ofPlatform` et à `newFixedThreadPool` hors de `DatabaseCallWorkers`.

## Decision

**Statut : acceptée (2026-11-03).** Responsable : mainteneur du dépôt.

Un thread plateforme attend la base à la place du porteur, seule option qui laisse les autres requêtes être servies.

1. Tout travail SQLite des serveurs HTTP s'exécute sur un pool borné de threads plateforme, `DatabaseCallWorkers`,
   jamais sur le thread virtuel de la requête, qui se gare et rend son porteur.
2. `DATABASE_WORKERS` vaut huit sur toute machine et n'est déclaré que dans `DatabaseCallWorkers`, seul de
   l'adaptateur à exécuter du travail SQLite et à construire un pool de threads plateforme. L'horloge de
   `TimedBoundedResponseWriter`, un thread unique sans travail SQLite, n'est pas un tel pool.
3. Serveur local : `DatabaseWorkOffloadingHttpServer` remet chaque gestionnaire entier à un travailleur ; les routes qui
   répondent sans la base (`health`, `metrics`, `version`) sont enregistrées hors de lui.
4. Une place par travailleur, admise par un sémaphore équitable ; au-delà de `ADMISSION_WAIT`, refus nommé :
   `429 LOCAL_SERVER_BUSY` en local, `429 DATABASE_WORKERS_BUSY` sur la façade. Le plafond local suit la base, pas le
   réglage de la façade.
5. Serveur distant : la façade n'est pas décorée entière. Sa sauvegarde, seule route SQLite, passe par les travailleurs
   après l'authentification, le rôle et la voie privilégiée, et attend au plus `BACKUP_DEADLINE`, puis
   `504 BACKUP_TIMEOUT`, issue inconnue.
6. Le travail SQLite est un `DatabaseCall` nommé que seuls les travailleurs exécutent ; chaque pool s'arrête avec son
   serveur.

Périmètre : `morpheus-api`, serveurs local et distant. Hors périmètre : les moniteurs des stores et le serveur MCP
STDIO, qui n'emploie pas de threads virtuels pour ses appels.

## Do's and Don'ts

### Do

- Enregistrer tout routeur qui peut atteindre la base à travers `DatabaseWorkOffloadingHttpServer`.
- Garder dans `ANSWERED_WITHOUT_THE_DATABASE` les seules routes qui ne touchent aucune base.
- Écrire tout travail SQLite de l'adaptateur comme une classe nommée qui implémente `DatabaseCall`.

### Don't

- Ne pas laisser une requête attendre un travailleur sans borne.
- Ne pas décider du passage par les travailleurs en relisant le chemin dans le décorateur.
- Ne pas décorer la façade distante entière par un pool de travailleurs.
- Ne pas construire un second pool de threads plateforme dans l'adaptateur HTTP.
- Ne pas dériver la taille du pool du nombre de processeurs.
- Ne pas agrandir l'ordonnanceur des threads virtuels à la place de ce mécanisme.

## Consequences

### Positive

- `health`, `metrics` et `version` restent servies pendant qu'une base occupée retient les travailleurs.
- Un pic de requêtes devient une file bornée au lieu d'une contention de connexions.

### Negative

- Une requête du serveur local occupe deux threads : un virtuel garé, un travailleur.
- Aucun compteur ne dit les refus d'admission : le décorateur n'a pas de métriques, et le runtime statique ajouterait un
  utilisateur à une liste qui ne fait que rétrécir.

### Risks

- Ce que protège chaque moniteur des stores n'est pas documenté ; ce n'est pas une question de disponibilité.
- La cause des échecs de sauvegarde distante observés sous saturation, sans travailleurs, n'est pas établie (famine des
  porteurs ou course sur le verrou de la base) ; une sauvegarde qui passe par eux ne les produit pas.

### Réversibilité

Le mécanisme est interne à `morpheus-api` : retirer le décorateur et le pool suffit, sans migration, et ramène la famine
des porteurs. Les codes de refus sont lus par des clients.

## Compliance and Enforcement

### Automated Enforcement

- `DatabaseWorkArchitectureTest` (`morpheus-architecture-tests`), sur le bytecode de l'adaptateur :
  `SqliteServerMaintenance` n'est appelé que depuis un `DatabaseCall` (hors le bail du démarrage), seul
  `DatabaseCallWorkers` exécute un `DatabaseCall` et construit un pool plateforme.
- `LocalHttpServerBootstrapArchitectureTest` (`morpheus-architecture-tests`) : un seul enregistrement direct, celui des
  routes de `ANSWERED_WITHOUT_THE_DATABASE`.
- `PublicHttpRouteConvergenceTest` (`morpheus-architecture-tests`) : chaque route de la table reste servie.
- `DatabaseCallWorkersTest` et `LocalAdmissionTest` (`morpheus-api`) : refus nommés, `Retry-After`, places rendues.
- `SchedulerAvailabilityUnderSqliteWaitTest` et `RemoteSchedulerAvailabilityUnderSqliteWaitTest` (`morpheus-api`) :
  `health` servie pendant qu'un écrivain exclusif tient la base.

### Manual Enforcement

- La revue vérifie qu'une route ajoutée à `ANSWERED_WITHOUT_THE_DATABASE` ne touche aucune base.

## References

- Changement OpenSpec : [keep-the-scheduler-free-while-sqlite-waits](../../../openspec/changes/archive/2026-11-05-keep-the-scheduler-free-while-sqlite-waits),
  [admit-local-requests-before-they-meet-the-database](../../../openspec/changes/archive/2026-11-05-admit-local-requests-before-they-meet-the-database) ;
  spécification [database-worker-admission](../../../openspec/specs/database-worker-admission/spec.md).
- Vues arc42 : [section 8, résilience et concurrence](../arc42/08-concepts-transverses.md).
- Étude ou PR : [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md), serveur HTTP du JDK ;
  [ADR-0133](GEN-0133-toolchain-java-21-et-maven-wrapper.md), Java 21 ;
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md), concurrence SQLite ; ADR-0162, portée de
  connexion ; ADR-0189, opérabilité locale.
- Remplace : [ADR-0114](../../project/history/adr/0114-database-work-runs-on-a-bounded-pool-of-platform-threads.md) · Remplacé par : —
