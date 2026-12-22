---
id: SEC-0171
title: "L'API locale ne sert que le compte qui la lance : une capacité par processus, publiée dans un fichier privé"
domain: security
rules: false
---

# L'API locale ne sert que le compte qui la lance : une capacité par processus, publiée dans un fichier privé

## Context

L'API locale écoute sur la boucle locale (ADR-0065). `127.0.0.1` dit d'où une requête arrive, pas de quel compte :
tout processus de l'hôte atteint le port. `LoopbackRequestPolicy` ne refuse que les `Host`, `Origin` et
`Sec-Fetch-Site` étrangers, une défense contre le navigateur que contourne un processus qui forge ses en-têtes.

Le reste du produit protège ses données contre les autres comptes : la base et ses sauvegardes sont durcies, et
ADR-0105 fixe ce modèle de menace pour les secrets. Sans contrôle propre, l'API locale le contredit : un autre compte
peut enregistrer un projet sur un répertoire que l'opérateur peut lire, lancer une synchronisation ou lire le contenu
publié.

### Critères de décision

1. La frontière de l'API locale est celle de la base : le compte de l'opérateur. Ce critère prime.
2. Aucun secret réutilisable ne survit au processus qui le vérifie (ADR-0105).

### Alternatives

Étudiées à l'époque, le 2026-12-15 :

- **Écrire que l'API locale fait confiance à tous les comptes de l'hôte** — ne protège rien ; de cette option reste
  l'obligation de dire la frontière à l'opérateur.
- **Allowlist de racines de workspace obligatoire** — borne la lecture de répertoires, laisse ouvertes les écritures
  de la base.
- **Authentification par jeton persistant** — ADR-0105 refuse un secret réutilisable au repos.

### Accord avec ADR-0105

Le point 2 d'ADR-0105 interdit de persister un secret qui, lu tel quel, authentifie. La capacité en est un, mais
seulement pendant la vie du processus : tirée au démarrage, écrite dans un fichier que seul le compte propriétaire
lit, retirée à l'arrêt. Elle ne survit pas au processus qui la vérifie, et c'est à ce titre qu'elle est admise.

## Decision

**Statut : acceptée (2026-12-15).** Responsable : mainteneur du dépôt.

L'API locale exige une capacité propre à chaque processus : c'est la seule option qui ferme lectures et écritures aux
autres comptes sans secret durable.

1. **Frontière** : l'API locale sert le compte qui exécute `morpheus api`, et lui seul. Un administrateur de l'hôte
   n'est pas dans le modèle de menace, comme pour la base (ADR-0105).
2. **Capacité** : le serveur local exige, sur toute route hors `GET health` et `GET readiness`, l'en-tête
   `X-Morpheus-Local-Capability`, comparé en temps constant. Une requête sans elle reçoit
   `401 LOCAL_CAPABILITY_REQUIRED` avant tout routage : rien n'est servi, la base ne change pas.
3. **Fichier** : la capacité (32 octets aléatoires) est écrite à chaque démarrage dans `local-api-capability`, dans le
   répertoire de données ; le fichier est créé vide avec un accès réservé au compte qui exécute `morpheus api` dès sa
   création, vérifié, puis seulement rempli ; le serveur qui l'a écrit le retire à son arrêt.
4. **Échec fermé** : si le fichier ne peut être écrit ou durci, le serveur ne démarre pas.
5. **Mécanisme** : `CapabilityProtectedHttpServer` et `MorpheusInternalCapability` sont réutilisés, avec un en-tête et
   un code de refus propres, distincts de `INTERNAL_AUTH_REQUIRED`. Le mode distant garde son saut loopback privé.
6. **Écrit** : `SECURITY.md` (section « Local API ») et `docs/user/CLI.md` (`morpheus api`) disent la frontière.

Périmètre : serveur local de `morpheus-api`, lancement `morpheus api`, clients locaux livrés. Hors périmètre : le mode
distant (ADR-0094).

## Do's and Don'ts

### Do

- Lancer `morpheus api` par `MorpheusHttpServer.startForLocalClients` avec le fichier du répertoire de données.
- Faire lire la capacité par tout client local livré, depuis le fichier, avant chaque appel.

### Don't

- Ne pas démarrer le serveur local sans capacité depuis `morpheus api`.
- Ne pas créer le fichier avec des droits plus larges pour le restreindre ensuite : un descripteur ouvert entre-temps
  lit le jeton.
- Ne pas écrire la capacité dans un journal, une métrique, un message d'erreur ou la ligne de commande.
- Ne pas la réutiliser d'un démarrage à l'autre ni la persister ailleurs que dans ce fichier.
- Ne pas exempter d'autre route que `health` et `readiness`.

## Consequences

### Positive

- Un autre compte de l'hôte ne peut ni enregistrer un projet, ni synchroniser, ni lire le contenu publié par l'API
  locale.

### Negative

- Un client HTTP local (script, outil d'éditeur) est refusé tant qu'il n'envoie pas la capacité : une rupture,
  annoncée dans les notes de version et le guide de mise à niveau.
- Tant que le processus vit, une copie du fichier donne accès à l'API.

### Risks

- Un arrêt brutal laisse le fichier : son jeton ne vaut plus rien, et le démarrage suivant le remplace.
- Un processus du même compte qui lit la capacité n'est pas distingué de l'opérateur : la frontière est le compte.

### Réversibilité

Rien n'est persisté au-delà du processus : retirer la capacité ne demande aucune migration, mais rouvre l'API à tous
les comptes de l'hôte.

## Compliance and Enforcement

### Automated Enforcement

- `MorpheusLocalApiCapabilityIntegrationTest` (`morpheus-api`) : sur un vrai serveur, requête sans capacité refusée et
  sans effet, requête avec capacité servie, fichier privé et renouvelé, sondes seules ouvertes, démarrage refusé si le
  fichier ne peut être publié.
- `LocalApiTrustBoundaryArchitectureTest` (`morpheus-architecture-tests`) : le lancement passe par la surcharge à
  capacité (texte : c'est du câblage), seul l'amorçage local crée la capacité et publie son fichier, et
  `LocalApiCapabilityFile` ne crée pas le fichier lui-même (bytecode).
- `LocalWritePermissionHardenerTest` (`morpheus-application`) : droits POSIX et ACL Windows lus à la création du
  fichier ; chaque cas ne s'exécute que sur son système.
- `ApiTechnologyBoundaryArchitectureTest` : `LocalApiCapabilityFile` est nommée pour l'accès fichier, avec sa raison.
- `PublicHttpRouteConvergenceTest` : aucune route ajoutée ni retirée ; le refus est déclaré dans l'OpenAPI.

### Manual Enforcement

- La revue vérifie que les clients locaux livrés (validateurs, installeurs) présentent la capacité ; rien d'autre ne
  le vérifie.

## References

- Changement OpenSpec : [à qui l'API locale fait confiance](../../../openspec/changes/archive/2026-12-15-decide-who-the-local-api-trusts/proposal.md),
  spécification `local-api-trust-boundary`.
- Vues arc42 : [§8.2, authentification et autorisation](../arc42/08-concepts-transverses.md).
- Étude ou PR : [frontière de confiance de l'API locale](../../developer/specifications/local-api-trust-boundary.md),
  [CLI](../../user/CLI.md), `SECURITY.md`.
- Décisions liées : [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md) (API sur la boucle locale),
  [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) (modèle de menace),
  [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) (sondes).
- Remplace : — · Remplacé par : —
