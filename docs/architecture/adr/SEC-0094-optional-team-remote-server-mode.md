---
id: SEC-0094
title: "Le serveur d'équipe est un mode distant optionnel, en TLS, authentifié et à rôles"
domain: security
rules: false
---

# Le serveur d'équipe est un mode distant optionnel, en TLS, authentifié et à rôles

## Context

MORPHEUS est local-first et son API HTTP écoute sur la boucle locale. Une équipe peut vouloir partager une instance,
sans que l'API locale devienne un service réseau exposé par accident, ni que le serveur devienne l'autorité des faits
que publient les providers.

```text
LOCAL   loopback uniquement, HTTP local, authentification non imposée par ce mode
REMOTE  opt-in, TLS obligatoire, authentification obligatoire, RBAC obligatoire

remote != plaintext HTTP
remote startup without TLS material => FAIL
backup != live restore
restore != implicit migration
```

La capacité qui réserve l'API locale au compte qui la lance relève d'ADR-0171.

### Critères de décision

1. Aucune exposition réseau sans un choix explicite et sans contrôle d'accès. Ce critère prime.
2. L'autorité métier reste aux snapshots publiés et aux providers.
3. Le mode s'installe sans service tiers : le provider d'authentification de référence est local et portable.

### Alternatives

- **Rester local seulement** — aucune surface de plus, mais pas d'usage d'équipe. Analyse du 2026-12-22.
- **Ouvrir l'API locale à une adresse réseau** — une seule implémentation, mais sans TLS ni rôle : c'est l'exposition
  implicite que le premier critère exclut. Analyse du 2026-12-22.

### Rôles, concurrence et compteurs

READ porte les opérations métier en lecture seule, y compris les POST qui n'écrivent rien : exécution de requête,
dry-run et évaluation de policy, transition-check, contexte augmenté. WRITE porte les mutations métier et de
configuration. Le listen backlog HTTPS est distinct de la limite de concurrence : une saturation est observée et
rejetée par le contrôle applicatif, pas par un refus TCP prématuré. Le serveur garde les transactions, le busy timeout
et les CAS de SQLite. Le statut porte `startedAt`, `uptimeSeconds`, `activeRequests`, `maxConcurrentRequests`,
`totalRequests`, `authenticationFailures`, `authorizationFailures` et `throttledRequests`.

### Identités sans expiration

Les identités historiques à trois champs n'expirent pas : c'est un engagement de compatibilité, pas un défaut à
résorber. `--expires-at never` rend une identité permanente par un choix nommé. `server identity list` porte
`nonExpiring` par entrée et le total `nonExpiringIdentities`. `server identity migrate-legacy` offre `--dry-run`, une
écriture atomique verrouillée et l'audit `EXPIRY_MIGRATED`, et refuse en entier une migration qui exclurait tout
ADMIN. Cette position se rouvre sur une version majeure qui assume la rupture, ou si une identité non expirante a
servi à un accès non légitime.

### Emplacements du serveur dans le statut d'une intégration

Le statut de MINOS ou de NEXUS porte l'emplacement du JAR, du répertoire personnel et de la JVM du serveur.
`IntegrationStatusDisclosure` vit dans `morpheus-application`, à côté de `ServerLocationDisclosure` ;
`IntegrationStatusViews` ne fait que mettre en forme la route de statut. Une clé `…Configured` absente signifie qu'il
n'y a pas de réglage. La CLI ne projette pas, parce que c'est là qu'un opérateur corrige ses réglages, et
`AugmentedContextService` est partagé avec elle.

## Decision

**Statut : acceptée (2026-07-29).** Responsable : mainteneur du dépôt.

Le serveur d'équipe est un mode à part, choisi au lancement : une exposition réseau n'existe jamais sans TLS,
authentification et rôle.

1. **Modes** : `LOCAL` (par défaut, loopback seul, autre bind refusé par `LoopbackHostPolicy`) ; `REMOTE` (opt-in,
   TLS, authentification, RBAC).
2. **TLS** : HTTPS du JDK, TLSv1.3/1.2, keystore PKCS12 explicite, sinon pas de démarrage ; mot de passe selon
   ADR-0105.
3. **Authentification** : fichier d'identités (rôle, empreinte du jeton, expiration),
   `Authorization: Bearer <token>` ; un `principal` de corps ou de paramètre n'authentifie jamais.
4. **Identités à trois champs** : sans expiration ; `server identity list` les signale,
   `server identity migrate-legacy` les date sans rotation, `create`/`rotate` prennent `--expires-at` (ISO-8601 ou
   `never`).
5. **Rôles** : `READ < WRITE < ADMIN` (`MorpheusRemoteRole`) ; ADMIN pour serveur, backups, métriques. Une route
   inconnue n'a jamais WRITE ni ADMIN.
6. **Concurrence** : limite et backlog bornés, surcharge en `429` ; CAS gardés, aucun last-write-wins.
7. **Statut** : compteurs de `MorpheusRemoteRuntimeState`, sans jeton, empreinte, secret ni contenu métier.
8. **Intégrations** : seule `IntegrationStatusDisclosure` projette un statut (route de statut, `augmented-context`,
   outils `get_augmented_*_context`) ; un emplacement est dit *configuré*, jamais nommé.
9. **Backup** : `VACUUM INTO` vers une destination non symbolique, vérifié.
10. **Restauration** : offline, confirmée, vérifiée, atomique ; ni endpoint, ni base active ; base plus récente
    refusée, plus ancienne migrée au démarrage.
11. **État serveur** : configuration, jamais source de vérité métier.

Périmètre : `morpheus-api`, `morpheus-cli`, projection des statuts en `morpheus-mcp`. Hors périmètre : journal d'accès
(ADR-0188), bornes de connexion (ADR-0170).

## Do's and Don'ts

### Do

- Refuser par défaut une route inconnue.
- Passer tout statut d'intégration par `IntegrationStatusDisclosure` avant une frontière distante ou lue par un
  modèle ; lire `jar`/`home` comme `jarPath`/`homeDirectory` avant l'examen.
- Vérifier chaque backup par `PRAGMA integrity_check` et la version de `schema_migrations`.
- Restaurer par un fichier temporaire, puis un remplacement atomique quand il est possible.

### Don't

- Ne pas accepter un bind non-loopback en mode local.
- Ne pas sérialiser ni exposer le mot de passe TLS, un jeton ou son empreinte.
- Ne pas projeter le statut d'intégration dans la CLI, dans `AugmentedContextService` ni par un filtre HTTP.
- Ne pas faire expirer les identités à trois champs sans rupture de compatibilité assumée.
- Ne pas réécrire une migration historique pour restaurer une base ancienne.

## Consequences

### Positive

- Une équipe partage une instance, et un réglage manquant empêche le démarrage au lieu d'ouvrir l'accès.
- Surcharge bornée et observée, sans télémétrie obligatoire.

### Negative

- L'opérateur gère un certificat et un fichier d'identités.
- Le mode ajoute des surfaces à maintenir et à tester sur deux plateformes.

### Risks

- La garde textuelle de la projection ne voit qu'un adaptateur qui obtient un statut par les formes reconnues
  (`new AugmentedContextService(`, `….status()`) ; un autre chemin lui échappe.
- Le contenu du `TechnicalContextBundle` (`items[].path`, `excluded`, `metadata`, issus de NEXUS) n'est pas filtré :
  c'est le contenu voulu du projet indexé. Que ces chemins soient relatifs au projet est une hypothèse du contrat
  NEXUS, que MORPHEUS ne vérifie pas.
- Un message `INVALID` ou `UNAVAILABLE` qui reprend un chemin relatif de la configuration n'est pas filtré : le
  prédicat partagé ne reconnaît que les formes absolues, quotées ou espacées.

### Réversibilité

Le mode est optionnel : ne pas le lancer suffit à revenir au local, sans toucher à la base. Le retirer du produit
romprait le contrat OpenAPI distant et le fichier d'identités des équipes qui l'emploient.

## Compliance and Enforcement

### Automated Enforcement

- `m26/RemoteServerArchitectureTest` (`morpheus-architecture-tests`) : frontières du serveur, OpenAPI distant
  (authentification Bearer, restauration absente), migration d'une identité sans rotation de jeton.
- `m26/RemoteIdentityDecompositionContractTest` : décomposition du fichier d'identités.
- `LocalHttpServerBootstrapArchitectureTest` : loopback du serveur local.
- `IntegrationStatusProjectionArchitectureTest` : projection appelée dans tout adaptateur `api` ou `mcp` qui produit
  un statut, absente de la CLI (assertion textuelle).
- `MorpheusRemoteIdentityFileTest#legacyThreeFieldIdentityRemainsNonExpiring` et `MorpheusRemoteRoutePolicyTest`
  (`morpheus-api`) : identités à trois champs, rôle de chaque route.
- `MorpheusAugmentedContextApiContractTest` (`morpheus-api`) et `MorpheusAugmentedContextMcpToolsTest`
  (`morpheus-mcp`) : aucune chaîne de `technicalContext` ne nomme un emplacement du serveur ; `projectId`,
  `projectName` et `estimatedTokens` survivent.
- `contracts/public-surfaces.tsv` : `server.restore` porte `EXPLICITLY_OFFLINE_ONLY` en HTTP.

### Manual Enforcement

- La revue vérifie qu'un nouvel état du serveur reste de la configuration et qu'aucun compteur ne porte de contenu
  métier.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [§7.4, mode serveur d'équipe](../arc42/07-vue-deploiement.md),
  [§8.2, authentification et autorisation](../arc42/08-concepts-transverses.md).
- Étude ou PR : [validation M26](../../project/validation/VALIDATION_M26.md).
- Décisions liées : [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) (secrets),
  [ADR-0170](SEC-0170-the-remote-server-bounds-a-connection-before-and-after-its-request.md) (bornes d'une connexion),
  [ADR-0171](SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md) (API locale),
  [ADR-0184](DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md) (copie avant migration),
  [ADR-0188](SEC-0188-tracer-les-identites-et-les-acces-distants.md) (traces).
- Remplace : — · Remplacé par : —
