---
id: SEC-0105
title: "Pas de coffre de secrets : MORPHEUS ne stocke aucun secret réutilisable, et le seul qu'il lit vient de l'environnement"
domain: security
rules: false
---

# Pas de coffre de secrets : MORPHEUS ne stocke aucun secret réutilisable, et le seul qu'il lit vient de l'environnement

## Context

Faut-il confier les secrets de MORPHEUS à un coffre (Gestionnaire d'identification ou magasin de certificats Windows,
trousseau Linux, identifiants systemd) ? La réponse dépend de ce que MORPHEUS manipule et de qui il se protège. Ces
secrets n'existent qu'en mode serveur distant (ADR-0094) :

| Secret | Où il vit | Ce que MORPHEUS en garde |
|---|---|---|
| Jeton bearer d'une identité | Chez l'utilisateur, à qui il est rendu une seule fois | Son empreinte SHA-256, dans `remote-auth.txt` |
| Mot de passe du keystore TLS | Environnement du processus serveur | Rien de durable : un `char[]` le temps d'ouvrir le keystore, puis écrasé |
| Clé privée TLS | Keystore PKCS12 de l'opérateur, dans un répertoire exigé protégé en écriture (`requireWriteProtectedDirectory`) | Rien de durable : octets écrasés dès que le contexte TLS existe ; ni créée ni recopiée |

En usage local, le seul secret est la capacité de l'API locale, limitée à la vie du processus : ADR-0171 la décide.

### Critères de décision

1. Le mécanisme protège réellement contre un attaquant du modèle de menace, les autres comptes de la machine. Ce
   critère prime.
2. Pas de code natif ni de chemin propre à une plateforme sans gain correspondant.

### Alternatives

Étudiées à l'époque, le 2026-09-22 :

- **Gestionnaire d'identification Windows (DPAPI)** — pas d'API Java, donc une dépendance native, sans meilleure
  protection contre la compromission du compte.
- **Magasin de certificats Windows (`Windows-MY`)** — le meilleur candidat : plus de mot de passe, clé non exportable.
  Il change un invariant asserté (`KeyStore.getInstance("PKCS12")`), exige `jdk.crypto.mscapi` dans l'image jlink et
  crée un chemin propre à Windows, pour les seuls opérateurs du mode distant.
- **Trousseau Linux (Secret Service, libsecret)** — absent d'un serveur sans session graphique, là où tourne ce mode ;
  exige D-Bus et une bibliothèque native.
- **Identifiants systemd (`LoadCredentialEncrypted=`)** — crédible, mais propre à systemd, et demande d'accepter un
  fichier de mot de passe. Un fichier d'environnement protégé en approche l'effet sans changer MORPHEUS.
- **Mot de passe en propriété JVM, documenté** — une propriété `-D` est un argument de ligne de commande : la
  documenter inscrirait dans le contrat une fuite vers les autres comptes.

### Pourquoi une empreinte et une variable suffisent

Un coffre protégerait des empreintes, qui n'authentifient personne. Cela tient parce que les jetons sont générés :
l'empreinte non salée d'un secret choisi par un humain serait attaquable par dictionnaire, celle de 256 bits
aléatoires ne l'est pas.

`/proc/<pid>/cmdline` est lisible par tous les comptes d'un Linux par défaut ; `/proc/<pid>/environ` ne l'est que par
le propriétaire du processus et root. Le keystore, le fichier d'identités, les racines de workspace et la concurrence
acceptent une propriété `morpheus.server.*` parce qu'aucun n'est un secret. Non vérifiés : un système monté avec
`hidepid`, et la visibilité de la ligne de commande d'un autre compte sous Windows.

Le compte qui exécute MORPHEUS lit son propre environnement : un code malveillant sous ce compte utiliserait la clé
depuis un coffre aussi bien. La JVM détient une copie `String` du mot de passe dès la lecture de l'environnement ;
MORPHEUS n'en fabrique pas d'autre et ne peut pas effacer celle-là. La documentation recommande un compte de service
dédié.

## Decision

**Statut : acceptée (2026-09-22).** Responsable : mainteneur du dépôt.

MORPHEUS se passe de coffre, parce qu'il ne garde au repos rien qu'un coffre protégerait des autres comptes.

1. **Pas de coffre** de secrets, sur aucune plateforme.
2. **Aucun secret réutilisable au repos** : MORPHEUS ne persiste jamais un secret qui, lu tel quel, authentifie. Un
   jeton est généré, jamais choisi : 32 octets de `SecureRandom` (`RemoteIdentityCredentialService.TOKEN_BYTES`),
   persistés en empreinte SHA-256 seulement.
3. **Mot de passe TLS par l'environnement seul** : lu dans `MORPHEUS_SERVER_TLS_PASSWORD`, jamais d'un argument
   (`--tls-password`) ni d'une propriété JVM (`-D`) ; seul réglage du mode distant sans repli `morpheus.server.*`.
   Sans la variable, mot de passe en `-D` compris, le démarrage est refusé par un message qui la nomme.
   `TlsKeystorePassword` ne retient pas la valeur : il la relit en un `char[]` que l'appelant écrase.
4. **Modèle de menace** : protège des autres comptes de la machine — `remote-auth.txt` en `rw-------`, répertoire en
   `rwx------` (POSIX et ACL Windows), aucun lien suivi, fichier temporaire durci avant le déplacement atomique. Ne
   protège pas de la compromission du compte, d'un administrateur (root), d'une sauvegarde ou d'un disque non chiffré,
   de la conservation du mot de passe par l'opérateur, ni des copies `String` de la JVM.
5. **Réouverture** si MORPHEUS doit stocker un secret réutilisable (clé d'API, jeton tiers, secret partagé), si le
   mode distant tourne sur des machines partagées ou sous un compte non dédié, si une conformité impose un coffre ou
   une clé non exportable, ou si un jeton devient choisi. Candidats : `Windows-MY` ; sous Linux, un fichier de mot de
   passe compatible avec systemd.

Périmètre : `morpheus-api`, `morpheus-cli`, processus externes. Hors périmètre : signature des binaires Windows.

## Do's and Don'ts

### Do

- Comparer une empreinte de jeton par `MessageDigest.isEqual`.
- Écraser le `char[]` du mot de passe dès que le contexte TLS existe.
- Durcir tout fichier d'identités avant de le publier.

### Don't

- Ne jamais accepter le mot de passe TLS en flag ni en propriété JVM (`morpheus.server.tls.password`).
- Ne jamais retenir le mot de passe TLS dans un champ ni le rendre dans un `toString()`.
- Ne jamais écrire un jeton en clair, dans un fichier ou un journal.
- Ne jamais transmettre `MORPHEUS_SERVER_TLS_PASSWORD` à un processus externe.

## Consequences

### Positive

- Une fuite du fichier d'identités ne donne aucun accès.
- Pas de dépendance native ; le mot de passe TLS reste invisible des autres comptes d'un Linux par défaut.

### Negative

- L'opérateur conserve lui-même le mot de passe TLS (script de démarrage, fichier d'environnement).
- La clé privée vit dans un keystore PKCS12, donc exportable.

### Risks

- Un jeton qui deviendrait choisi rendrait l'empreinte non salée attaquable : c'est une condition de réouverture.

### Réversibilité

Ajouter un coffre plus tard ne demande aucune migration de données : rien de réutilisable n'est stocké. Le coût est
une dépendance native ou un chemin par plateforme, et le remplacement de l'invariant PKCS12.

## Compliance and Enforcement

### Automated Enforcement

- `RemoteApiLaunchOptionsTest` (`morpheus-cli`) : mot de passe refusé en argument et en propriété JVM
  (`aTlsPasswordGivenOnlyAsAJvmPropertyIsRefused`), ni retenu ni rendu
  (`parsedOptionsNeitherRetainNorRenderTheTlsPassword`).
- `RemoteHttpServerBootstrapArchitectureTest` (`morpheus-architecture-tests`) : `--tls-password` et
  `morpheus.server.tls.password` interdits dans `RemoteApiLaunchOptions`, « protected property » interdit dans les
  messages de refus, `char[]` écrasé dans le lanceur et l'amorçage.
- `m22/ProviderPluginTrustBoundaryContractTest` et `ExternalCodeTrustBoundaryArchitectureTest` : la variable n'est
  jamais héritée par un processus externe.
- `RemoteIdentityCredentialServiceTest`, `RemoteIdentityFileStoreTest`, `MorpheusRemoteIdentityFileTest`
  (`morpheus-api`) : empreinte seule, `MessageDigest.isEqual`, `toString()` masqué, fichier durci avant publication.

### Manual Enforcement

- La revue vérifie qu'aucun coffre et aucun autre secret persisté n'apparaît.

## References

- Changement OpenSpec : [fichiers d'identifiants distants](../../../openspec/changes/archive/2026-12-15-refuse-remote-credential-files-other-accounts-can-write/proposal.md).
- Vues arc42 : [§8.2, authentification et autorisation](../arc42/08-concepts-transverses.md).
- Étude ou PR : aucun.
- Décisions liées : [ADR-0094](SEC-0094-optional-team-remote-server-mode.md) (mode distant),
  [ADR-0171](SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md) (capacité locale),
  [ADR-0188](SEC-0188-tracer-les-identites-et-les-acces-distants.md) (audit d'identités),
  [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) (diagnostics expurgés) ;
  `SECURITY.md`.
- Remplace : — · Remplacé par : —
