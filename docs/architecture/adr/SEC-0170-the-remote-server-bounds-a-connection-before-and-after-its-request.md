---
id: SEC-0170
title: "La façade remote borne une connexion avant sa requête et pendant sa réponse"
domain: security
rules: false
---

# La façade remote borne une connexion avant sa requête et pendant sa réponse

- Statut : **Acceptée**
- Date : 2026-12-15
- Remplace : ADR-0099

## Context

ADR-0065 retient `jdk.httpserver` ; ADR-0094 en fait la base de la façade remote, avec TLS, bearer, RBAC et des
budgets explicites. Tous sont pris une fois les en-têtes de la requête lus, et ADR-0099 borne la fin de la vie d'une
connexion : l'écriture de la réponse.

Le début de cette vie n'a aucune borne. Une connexion qui s'arrête dans sa poignée TLS ou dans ses en-têtes n'est pas
une requête : elle tient un descripteur, un moteur SSL et un fil virtuel, et rien de la façade ne s'y applique.
`jdk.httpserver` d'OpenJDK 21 ne ferme seul qu'une connexion muette, en une trentaine de secondes, garde une connexion
qui envoie quelques octets, et ne borne pas le nombre de connexions ouvertes. La reproduction est
`MorpheusRemotePreAuthenticationBoundsIntegrationTest` : sans propriétés, quatre de ses cinq scénarios échouent.

`jdk.httpserver` lit ses propriétés **une fois**, au premier usage du module ; le mode remote démarre aussi un serveur
local loopback dans le même processus.

Options pour la phase avant la requête :

| Option | Sort |
|---|---|
| Propriétés de `jdk.httpserver` posées par le lancement, relues avant tout serveur | Retenue |
| Terminateur TLS ou proxy exigé devant le serveur | Écartée comme seule borne : un déploiement qui l'oublie n'en a aucune ; recommandé en plus |
| Accepter soi-même les connexions et faire la poignée TLS | Écartée : hors de l'API publique de `jdk.httpserver`, un serveur maison |
| Remplacer `jdk.httpserver` | Écartée : décision de dépendance majeure (ADR-0065) |

ADR-0099 écartait `sun.net.httpserver.maxRspTime` parce qu'un déploiement qui l'oublie n'a aucune borne. L'objection
tombe quand le lancement pose la propriété lui-même et refuse de démarrer sans elle ; elle reste vraie pour la réponse,
que l'interruption du thread écrivain borne par un contrat spécifié.

## Decision

1. **Avant la requête** : `morpheus api --remote` pose, avant le premier serveur du processus, `jdk.httpserver.maxConnections`
   (`MorpheusRemoteHttpServer.OPEN_CONNECTIONS_PER_CONCURRENT_REQUEST` fois la limite de requêtes),
   `sun.net.httpserver.maxReqTime` et `sun.net.httpserver.idleInterval` (`MorpheusRemoteHttpServer.PRE_REQUEST_TIMEOUT`) et
   `sun.net.httpserver.clockTick`, puis les relit. Une valeur d'opérateur plus stricte est gardée ; une plus lâche ou non
   numérique est refusée par son nom : le serveur ne démarre pas sans ses bornes.
2. **Pendant la réponse** : toute écriture de réponse, enveloppe et corps proxifié, passe par `TimedBoundedResponseWriter`,
   avec un budget de stall et un budget total (`RESPONSE_STALL_TIMEOUT`, `RESPONSE_TOTAL_TIMEOUT`). La deadline interrompt
   le thread écrivain, qui écrit sur le thread du handler.
3. **Compteurs** : `responseWriteTimeouts` est distinct de `requestTimeouts`.
4. **Limite écrite** : les bornes avant requête valent par processus, pas par adresse ; un terminateur TLS ou un proxy
   qui limite par adresse est recommandé devant un serveur exposé (`SECURITY.md`).

## Do's and Don'ts

### Do

- Poser et relire les propriétés de `jdk.httpserver` dans le lancement de la CLI, avant tout serveur du processus.
- Refuser le démarrage nommément quand une borne manque ou est desserrée.
- Écrire toute réponse de la façade par `TimedBoundedResponseWriter`, sur le thread du handler.
- Compter les abandons d'écriture dans `responseWriteTimeouts`, à part de `requestTimeouts`.

### Don't

- Ne poser aucune propriété `sun.net.httpserver` dans `morpheus-api`, ni invoquer `maxRspTime`.
- Ne pas fermer l'`HttpExchange` depuis un thread de surveillance ni déléguer l'écriture à un autre thread.
- Ne pas présenter la borne comme une limite par adresse.

## Consequences

### Positives

- Une connexion arrêtée avant sa requête est fermée au bout de la borne, et le nombre de connexions est borné.
- Un client qui cesse de lire ne retient pas indéfiniment un permis, un slot de réponse et un thread.
- Un déploiement qui desserre une borne ne démarre pas au lieu de servir sans elle.

### Négatives

- Un client légitime plus lent que la borne avant requête est coupé ; la valeur reste large devant une poignée normale.
- Une réponse abandonnée est avortée : le client voit un corps tronqué, sans enveloppe d'erreur.
- Deux des propriétés sont internes à `jdk.httpserver` : une version du JDK qui les renomme les rend sans effet, et
  seul le test d'intégration le voit.

### Risques

- Un attaquant peut occuper la borne de connexions pendant la durée de la borne de temps : les nouvelles connexions sont
  alors refusées. Aucune limite par adresse n'existe dans le produit.
- La garantie de la réponse repose sur un écrivain bloqué sur un canal interruptible.

## Compliance and Enforcement

- `morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemotePreAuthenticationBoundsIntegrationTest.java` : serveur
  dans un processus fils avec les propriétés du produit, poignée partielle, silence, en-têtes partiels et connexion
  au-delà de la borne.
- `morpheus-cli/src/test/java/com/morpheus/cli/launch/RemoteServerPreAuthenticationBoundsTest.java` : valeurs posées,
  valeur plus stricte gardée, valeur plus lâche ou non numérique refusée par son nom.
- `RemoteHttpServerBootstrapArchitectureTest#theRemoteLaunchPutsThePreAuthenticationBoundsInPlaceBeforeItStartsAnyServer` :
  l'ordre du lancement, en texte, parce que l'ordre des instructions est du câblage.
- `BoundaryResilienceContractTest` : `bothRemoteResponseWritePathsRunUnderTheResponseDeadline` et
  `theResponseDeadlineDoesNotRestOnAnInternalJdkProperty`.
- `MorpheusRemoteAdversarialClientTest` et `TimedBoundedResponseWriterTest` pour la réponse.
- Revue : un terminateur TLS ou un proxy est recommandé devant un serveur exposé ; rien ne le vérifie.

## References

- [ADR-0099](../../project/history/adr/0099-bounded-response-lifetime-on-the-remote-facade.md) — décision que celle-ci remplace.
- [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md) — API locale sur `jdk.httpserver`.
- [ADR-0094](SEC-0094-optional-team-remote-server-mode.md) — mode serveur remote d'équipe.
- [Serveur remote d'équipe](../../user/TEAM_REMOTE_SERVER.md), `SECURITY.md`.
