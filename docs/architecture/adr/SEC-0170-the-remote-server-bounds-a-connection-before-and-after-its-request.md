---
id: SEC-0170
title: "La façade remote borne une connexion avant sa requête et pendant sa réponse"
domain: security
rules: false
---

# La façade remote borne une connexion avant sa requête et pendant sa réponse

## Context

Le serveur distant (ADR-0094) repose sur `jdk.httpserver` (ADR-0065). Ses contrôles — bearer, rôle, budgets — ne
commencent qu'une fois les en-têtes de la requête lus. Deux moments d'une connexion leur échappent.

- **Avant la requête** : une connexion arrêtée dans sa poignée TLS ou dans ses en-têtes tient un descripteur, un
  moteur SSL et un fil virtuel. `jdk.httpserver` d'OpenJDK 21 ne ferme seul qu'une connexion muette, en une trentaine
  de secondes ; il garde celle qui envoie quelques octets et ne borne pas le nombre de connexions.
- **Pendant la réponse** : un client qui cesse de lire retient un permis, un slot de réponse et un thread.

`jdk.httpserver` lit ses propriétés **une fois**, au premier usage du module, et le mode distant démarre aussi un
serveur local loopback dans le même processus : l'ordre du lancement compte.

### Critères de décision

1. Un déploiement qui oublie une borne ne démarre pas. Ce critère prime.
2. La borne passe par des contrats publics de la plateforme quand il en existe.

### Alternatives

Étudiées à l'époque, le 2026-12-15, pour la phase avant la requête :

- **Exiger un terminateur TLS ou un proxy devant le serveur** — un déploiement qui l'oublie n'a aucune borne ;
  recommandé en plus.
- **Accepter soi-même les connexions et faire la poignée TLS** — hors de l'API publique de `jdk.httpserver` : un
  serveur maison.
- **Remplacer `jdk.httpserver`** — une décision de dépendance majeure (ADR-0065).

Pour la réponse, `sun.net.httpserver.maxRspTime` est écarté (étudié à l'époque, ADR-0099) : l'interruption du thread
écrivain borne l'écriture par un contrat spécifié, la propriété par un comportement interne.

## Decision

**Statut : acceptée (2026-12-15).** Responsable : mainteneur du dépôt.

Le lancement pose et relit lui-même les bornes de `jdk.httpserver` : un démarrage sans borne est refusé sans changer
de serveur ; la façade borne ses écritures par interruption.

1. **Avant la requête** : `morpheus api --remote` pose, avant le premier serveur du processus,
   `jdk.httpserver.maxConnections` (`MorpheusRemoteHttpServer.OPEN_CONNECTIONS_PER_CONCURRENT_REQUEST` fois la limite
   de requêtes), `sun.net.httpserver.maxReqTime` et `sun.net.httpserver.idleInterval`
   (`MorpheusRemoteHttpServer.PRE_REQUEST_TIMEOUT`) et `sun.net.httpserver.clockTick`, puis les relit. Une valeur
   d'opérateur plus stricte est gardée ; une plus lâche ou non numérique est refusée par son nom, et le serveur ne
   démarre pas.
2. **Pendant la réponse** : toute écriture, enveloppe et corps proxifié, passe par `TimedBoundedResponseWriter`, avec
   un budget de stall et un budget total (`RESPONSE_STALL_TIMEOUT`, `RESPONSE_TOTAL_TIMEOUT`). La deadline interrompt
   le thread écrivain, qui écrit sur le thread du handler.
3. **Compteurs** : `responseWriteTimeouts` est distinct de `requestTimeouts`.
4. **Limite écrite** : les bornes avant requête valent par processus, pas par adresse ; un terminateur TLS ou un proxy
   qui limite par adresse est recommandé devant un serveur exposé (`SECURITY.md`).

Périmètre : façade distante de `morpheus-api`, lancement distant de `morpheus-cli`. Hors périmètre : le serveur local
et les budgets d'une requête déjà lue (ADR-0094).

## Do's and Don'ts

### Do

- Poser et relire les propriétés dans le lancement de la CLI, avant tout serveur du processus.
- Écrire toute réponse de la façade sur le thread du handler.

### Don't

- Ne poser aucune propriété `sun.net.httpserver` dans `morpheus-api`, ni invoquer `maxRspTime`.
- Ne pas fermer l'`HttpExchange` depuis un thread de surveillance ni déléguer l'écriture à un autre thread.
- Ne pas présenter la borne comme une limite par adresse.

## Consequences

### Positive

- Une connexion arrêtée avant sa requête est fermée au bout de la borne, et le nombre de connexions est borné.
- Un client qui cesse de lire ne retient pas indéfiniment les ressources du serveur.

### Negative

- Un client légitime plus lent que la borne est coupé ; la valeur reste large devant une poignée normale.
- Une réponse abandonnée est avortée : le client voit un corps tronqué, sans enveloppe d'erreur.
- Certaines propriétés sont internes à `jdk.httpserver` : une version du JDK qui les renomme les rend sans effet, et
  seul le test d'intégration le voit.

### Risks

- Un attaquant peut occuper toutes les connexions pendant la durée de la borne : les nouvelles sont alors refusées. Le
  produit n'a aucune limite par adresse.
- La garantie de la réponse suppose un écrivain bloqué sur un canal interruptible.

### Réversibilité

Aucune donnée ni aucun contrat public n'en dépend : retirer les bornes ne touche que le lancement et la façade, et
rouvre les deux épuisements de ressources.

## Compliance and Enforcement

### Automated Enforcement

- `MorpheusRemotePreAuthenticationBoundsIntegrationTest` (`morpheus-api`) : serveur dans un processus fils avec les
  propriétés du produit ; poignée partielle, silence, en-têtes partiels, connexion au-delà de la borne. Sans les
  propriétés, quatre de ses cinq scénarios échouent.
- `RemoteServerPreAuthenticationBoundsTest` (`morpheus-cli`) : valeurs posées, plus stricte gardée, plus lâche ou non
  numérique refusée par son nom.
- `RemoteHttpServerBootstrapArchitectureTest` (`morpheus-architecture-tests`) :
  `theRemoteLaunchPutsThePreAuthenticationBoundsInPlaceBeforeItStartsAnyServer`,
  l'ordre du lancement, en texte, parce que c'est du câblage.
- `BoundaryResilienceContractTest` : `bothRemoteResponseWritePathsRunUnderTheResponseDeadline`,
  `theResponseDeadlineDoesNotRestOnAnInternalJdkProperty`.
- `MorpheusRemoteAdversarialClientTest` et `TimedBoundedResponseWriterTest` : la réponse.

### Manual Enforcement

- Le guide recommande un terminateur TLS ou un proxy devant un serveur exposé ; rien ne le vérifie.

## References

- Changement OpenSpec : [connexion arrêtée avant l'authentification](../../../openspec/changes/archive/2026-12-15-close-a-remote-connection-that-stalls-before-authentication/proposal.md),
  spécification `remote-pre-authentication-bounds`.
- Vues arc42 : [§7.4, mode serveur d'équipe](../arc42/07-vue-deploiement.md),
  [§8.7, résilience et concurrence](../arc42/08-concepts-transverses.md).
- Étude ou PR : [serveur distant d'équipe](../../user/TEAM_REMOTE_SERVER.md), `SECURITY.md`.
- Décisions liées : [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md) (`jdk.httpserver`),
  [ADR-0094](SEC-0094-optional-team-remote-server-mode.md) (mode distant).
- Remplace : [ADR-0099](../../project/history/adr/0099-bounded-response-lifetime-on-the-remote-facade.md) · Remplacé par : —
