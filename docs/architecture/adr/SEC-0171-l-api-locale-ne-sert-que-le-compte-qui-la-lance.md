---
id: SEC-0171
title: "L'API locale ne sert que le compte qui la lance : une capacité par processus, publiée dans un fichier privé"
domain: security
rules: false
---

# L'API locale ne sert que le compte qui la lance : une capacité par processus, publiée dans un fichier privé

- Statut : **Acceptée**
- Date : 2026-12-15

## Context

ADR-0065 retient `jdk.httpserver` pour l'API locale et la lie à la boucle locale. La liaison à `127.0.0.1` dit d'où
une requête arrive, pas de quel compte : tout processus de l'hôte atteint le port, et `LoopbackRequestPolicy` ne
refuse que les `Host`, `Origin` et `Sec-Fetch-Site` étrangers, une défense contre le navigateur qu'un processus qui
forge ses en-têtes ne rencontre pas.

Le reste du produit protège ses données contre les autres comptes de l'hôte : la base et ses sauvegardes sont durcies,
et ADR-0105 borne la protection des secrets à ce modèle de menace. L'API locale contredisait cette frontière : tout
compte local pouvait enregistrer un projet sur un répertoire lisible par le compte de l'opérateur, lancer une
synchronisation ou lire le contenu publié, c'est-à-dire écrire dans la base et lire des répertoires par un processus
que le durcissement de la base excluait.

Options :

| Option | Sort |
|---|---|
| Écrire que l'API locale fait confiance à tous les comptes de l'hôte | Retenue comme écrit, en plus de la capacité : la frontière est dite à l'opérateur |
| Capacité par processus, publiée dans un fichier privé du répertoire de données | Retenue |
| Allowlist de racines de workspace obligatoire | Écartée : borne la lecture de répertoires, laisse ouvertes les écritures de la base |
| Authentification par jeton persistant | Écartée : ADR-0105 refuse un secret réutilisable au repos |

Point d'ADR-0105. Le point 2 d'ADR-0105 interdit de persister un secret qui, lu tel quel, authentifie. La capacité
locale est un secret réutilisable, mais seulement pendant la vie du processus : elle est tirée au démarrage, écrite
dans un fichier que seul le compte propriétaire lit, et retirée à l'arrêt. Elle ne survit pas au processus qui la
vérifie. Cette lecture est proposée ici ; si le mainteneur la refuse, ADR-0105 est remplacé par un ADR consolidé qui
la dit, sans section d'amendement.

## Decision

1. **Frontière** : l'API locale sert le compte qui exécute `morpheus api`, et lui seul. Les autres comptes de l'hôte,
   un administrateur compris, ne sont pas dans le modèle de menace, comme pour la base (ADR-0105).
2. **Capacité** : le serveur local exige, sur toute route hors `GET health` et `GET readiness`, l'en-tête
   `X-Morpheus-Local-Capability`, comparé en temps constant. Une requête sans elle reçoit `401 LOCAL_CAPABILITY_REQUIRED`
   avant tout routage : rien n'est servi, la base ne change pas.
3. **Fichier** : la capacité (32 octets aléatoires) est écrite à chaque démarrage dans `local-api-capability`, dans le
   répertoire de données, créée vide, durcie au seul propriétaire, vérifiée, puis seulement remplie ; retirée à l'arrêt.
4. **Échec fermé** : si le fichier ne peut être écrit ou durci, le serveur ne démarre pas.
5. **Mécanisme** : `CapabilityProtectedHttpServer` et `MorpheusInternalCapability` sont réutilisés, avec un en-tête et
   un code de refus propres, distincts de `INTERNAL_AUTH_REQUIRED`. Le mode remote garde son saut loopback privé.
6. **Écrit** : `SECURITY.md` (section « Local API ») et `docs/user/CLI.md` (`morpheus api`) disent la frontière.

## Do's and Don'ts

### Do

- Lancer `morpheus api` par `MorpheusHttpServer.startForLocalClients` avec le fichier du répertoire de données.
- Créer, durcir et vérifier le fichier de capacité avant d'y écrire le jeton, et le retirer à l'arrêt.
- Faire lire la capacité par tout client local livré, depuis le fichier, avant chaque appel.
- Garder le refus sous son propre code (`LOCAL_CAPABILITY_REQUIRED`), distinct du saut interne.

### Don't

- Ne pas démarrer le serveur local sans capacité depuis `morpheus api`.
- Ne pas écrire la capacité dans un journal, une métrique, un message d'erreur ou la ligne de commande.
- Ne pas la réutiliser d'un démarrage à l'autre ni la persister ailleurs que dans ce fichier.
- Ne pas exempter d'autre route que `health` et `readiness`.

## Consequences

### Positives

- Un autre compte de l'hôte ne peut plus enregistrer un projet, synchroniser ni lire le contenu publié par l'API locale.
- La frontière de l'API locale est celle de la base : le compte de l'opérateur.

### Négatives

- Un client HTTP local existant (script, outil d'éditeur) est refusé tant qu'il n'envoie pas la capacité : rupture
  annoncée dans les notes de version et le guide de mise à niveau.
- Le fichier de capacité est un secret réutilisable au repos tant que le processus vit : une copie du fichier par un
  administrateur ou un processus du même compte donne accès à l'API.

### Risques

- Un arrêt brutal laisse le fichier : son jeton ne vaut plus rien, le démarrage suivant le remplace.
- Une capacité lue par un processus du même compte n'est pas distinguée de l'opérateur : la frontière est le compte.

## Compliance and Enforcement

- `morpheus-api/src/test/java/com/morpheus/api/MorpheusLocalApiCapabilityIntegrationTest.java` : sur un vrai serveur
  local, requête sans capacité refusée et sans effet, requête avec capacité servie, fichier privé et renouvelé, sondes
  ouvertes seules, serveur qui ne démarre pas si le fichier ne peut être publié.
- `LocalApiTrustBoundaryArchitectureTest` : le lancement passe par la surcharge à capacité (texte : c'est du câblage) et
  seul l'amorçage local crée la capacité et publie son fichier (règle sur le bytecode).
- `ApiTechnologyBoundaryArchitectureTest` : `LocalApiCapabilityFile` est nommée pour l'accès fichier avec sa raison.
- `PublicHttpRouteConvergenceTest` : aucune route ajoutée ni retirée ; le refus est déclaré dans l'OpenAPI.
- Revue : les clients locaux livrés (validateurs, installeurs) présentent la capacité ; rien d'autre ne le vérifie.

## References

- [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md) — API locale sur `jdk.httpserver`, liée à la boucle locale.
- [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) — modèle de menace et secret réutilisable au repos.
- [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) — opérabilité locale et sondes.
- `SECURITY.md`, [CLI](../../user/CLI.md), [frontière de confiance de l'API locale](../../developer/specifications/local-api-trust-boundary.md).
