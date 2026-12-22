---
id: ARCH-0065
title: "JDK HttpServer pour l'API locale"
domain: architecture
rules: true
files: ["**/pom.xml", "distribution/build-portable.ps1", "distribution/build-portable.sh"]
---

# JDK HttpServer pour l'API locale

## Context

MORPHEUS s'expose comme service headless local, sans se structurer autour d'un framework web. Il n'a besoin ni de
servlet container, ni d'injection web, ni de templating, ni de websocket, ni de stack cloud. Java 21 (ADR-0133) fournit
le module `jdk.httpserver`, suffisant pour un serveur embarqué et testable, et la distribution embarque son runtime
(ADR-0185).

Un framework (Spring) ou un serveur embarqué (Netty, servlet container) apporterait routage et décodage tout faits,
contre une dépendance externe et un runtime plus lourd, sans répondre à un besoin du produit. Analyse du 2026-12-22 ; le
texte d'origine les interdit sans les comparer.

## Decision

**Statut : acceptée (2026-07-24).** Responsable : mainteneur du dépôt.

L'API locale utilise le serveur du JDK, `com.sun.net.httpserver.HttpServer` du module `jdk.httpserver` : il couvre le
besoin sans aucune dépendance.

1. **Lancement** : `morpheus api`, avec `--host` et `--port`. Les défauts sont `MorpheusHttpServer.DEFAULT_HOST`
   (loopback) et `MorpheusHttpServer.DEFAULT_PORT`.
2. **Réseau** : aucun bind public par défaut, aucune terminaison TLS par le serveur local.
3. **Dépendances** : ni Spring, ni servlet container, ni Netty, ni autre framework HTTP.
4. **Routeur** : adaptateur fin ; les règles métier appartiennent à `morpheus-application` et `morpheus-domain`.
5. **Packaging** : `jpackage` reçoit `--add-modules jdk.httpserver`, avec les autres modules requis, pour que le runtime
   embarqué le contienne.

Périmètre : serveur local de `morpheus-api`, scripts d'image portable. Hors périmètre : contrat HTTP (ADR-0066), serveur
distant (ADR-0094).

## Do's and Don'ts

### Do

- Déléguer du routeur HTTP aux services de `morpheus-application`.
- Déclarer `jdk.httpserver` dans `--add-modules` de chaque script de packaging.
- Permettre un port éphémère en test.

### Don't

- Ne pas exposer l'API locale sur une interface publique par défaut.
- Ne pas ajouter de framework HTTP pour gagner un routage ou un filtre.
- Ne pas placer de règle métier dans le routeur.

## Consequences

### Positive

- Aucune dépendance externe pour le transport HTTP, runtime embarqué réduit.
- Un test démarre le serveur sur un port éphémère et l'interroge avec un vrai client.

### Negative

- L'API est de bas niveau : routage, décodage et écriture des réponses sont à la charge du projet.
- Ni filtre déclaratif ni négociation de contenu d'office.

### Risks

- Un runtime embarqué sans `jdk.httpserver` empêche l'API de démarrer : les scripts vérifient le module dans l'image.
- Le contrat public est celui d'ADR-0066 : changer de serveur resterait interne à `morpheus-api`, par une nouvelle
  décision.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0065-jdk-httpserver-local-api.rules.ts` : `no-server-framework-dependency`,
  `portable-image-adds-jdk-httpserver`.
- `LoopbackHostPolicyTest` (`morpheus-api`) : adresses loopback acceptées, joker et autres adresses refusés.
- `LocalHttpServerBootstrapArchitectureTest` (`morpheus-architecture-tests`) : le démarrage passe par la politique
  loopback.
- `LayerDependencyTest` (`morpheus-architecture-tests`) : `domain` et `application` ne dépendent d'aucun adaptateur.
- `distribution/build-portable.ps1` et `distribution/build-portable.sh` : une image sans le module est refusée.

### Manual Enforcement

- La revue vérifie l'absence de framework HTTP dans les POM et de règle métier dans un routeur.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 2, contraintes](../arc42/02-contraintes.md) (CT-4).
- Étude ou PR : [preuve du jalon M11](../../project/validation/VALIDATION_M11.md).
- Remplace : aucun · Remplacé par : —
