---
id: SEC-0173
title: "Un plugin provider est du code de confiance, sondé hors du processus MORPHEUS ; le launcher porte le SDK"
domain: security
rules: true
files: ["distribution/build-portable.ps1", "distribution/build-portable.sh"]
---

# Un plugin provider est du code de confiance, sondé hors du processus MORPHEUS ; le launcher porte le SDK

## Context

MORPHEUS s'étend par un JAR provider externe, sans recompiler le cœur ni lier `morpheus-domain` et
`morpheus-application` à un provider. Il exécute ainsi du code qu'il n'a pas écrit : un **plugin provider** qu'un
opérateur active, et un **pair MCP** (MINOS, NEXUS) dont l'opérateur configure le lancement.

Trois confusions sont à éviter : inspecter un répertoire de plugins n'est pas exécuter du code ; un manifeste ne
prouve ni la confiance ni le comportement ; sonder un provider n'est pas lire son contenu (ADR-0028). Une quatrième
est dangereuse : les contrôles qui entourent ce code peuvent faire croire que MORPHEUS isole du code non fiable. Un
plugin approuvé s'exécute sous le compte de MORPHEUS, avec ses droits fichiers et réseau ; le pin garantit que le code
exécuté est celui qui a été approuvé, il ne dit rien de ce qu'il fait.

### Critères de décision

1. L'opérateur sait exactement ce que la frontière garantit et ce qu'elle ne garantit pas. Ce critère prime.
2. Aucun code tiers ne s'exécute sans l'approbation explicite de l'opérateur, ni dans le processus de MORPHEUS.
3. Le probe fonctionne dans la distribution packagée, sur les deux plateformes.

### Alternatives

Étudiées à l'époque (ADR-0129) :

- **Présenter la frontière de processus comme une sandbox** — faux, et dangereux dans le seul sens qui compte.
- **Restreindre le plugin par un `SecurityManager`** — retiré de la plateforme Java ; une réimplémentation partielle
  donnerait la même fausse assurance.
- **Lancer le probe dans un conteneur** — la distribution n'utilise pas Docker (ADR-0185).
- **Restreindre l'enfant par ACL sur chaque OS** — non portable, non testable de façon reproductible.
- **Chercher la JVM enfant dans le `PATH`** — un `java` substituable rendrait le pin sans valeur.
- **Déclarer le probe non supporté dans la distribution packagée** — retirerait une surface publique,
  `provider.plugins.probe`, pour une raison de packaging.
- **Ne rien documenter, puisque le code est correct** — une absence de garantie ne se déduit pas du code.

Étudiée à l'époque, le 2026-12-17 : **un module Maven pour l'hôte de plugins** — une entrée de plus au réacteur, sans
rien changer à ce qu'un plugin voit tant que le SDK n'est pas publié à part.

### Modèle de confiance

```text
un plugin provider activé explicitement    = code de confiance
un pair MCP explicitement configuré        = code de confiance
```

L'approbation est un acte d'opérateur, que MORPHEUS ne peut pas vérifier. Pour du code non fiable, la réponse est de
ne pas l'exécuter ici : isoler MORPHEUS ou le processus externe avec un conteneur, un job object ou un cgroup, sous un
compte dédié de moindre privilège.

| Garantie | Mécanisme |
|---|---|
| Le code exécuté est celui qui a été approuvé | pin SHA-256 exigé à l'activation, revérifié dans l'enfant |
| Le JAR ne peut pas être substitué entre vérification et chargement | copie de staging vérifiée, seule exposée au classloader |
| La découverte n'exécute rien | métadonnées seules, `NOFOLLOW_LINKS`, aucun classloading |
| Un probe ne tourne pas indéfiniment | délai borné, terminaison gracieuse puis forcée |
| Un probe ne laisse pas de processus derrière lui | le worker termine son sous-arbre, le parent l'arbre observé |
| Un probe n'hérite pas des secrets d'environnement | environnement reconstruit depuis une liste blanche, jamais filtré |
| Le modèle ne déclenche pas l'exécution d'un plugin | probe `EXPLICITLY_NOT_EXPOSED` en MCP, remote et `ADMIN` en HTTP |
| Un appelant remote ne choisit pas le répertoire de plugins | répertoire imposé côté serveur |
| Une exception de plugin ne révèle rien au client remote | projection sur liste blanche, jamais un modèle interne filtré |

```text
PAS une sandbox du système d'exploitation
PAS une limite sur les fichiers que le code approuvé peut lire ou écrire
PAS une limite sur le réseau que le code approuvé peut joindre
PAS une garantie de terminaison des descendants d'un pair MCP (best-effort)
```

Un classloader n'est pas une frontière de sécurité. Le worker du probe est du code MORPHEUS : il termine son
sous-arbre quand celui-ci est encore énumérable, ce qu'un pair MCP ne fait pas. Une véritable sandbox serait
explicite, testée, fail-closed, portable ou documentée comme limitée à une plateforme.

### SPI, hôte et launcher

Un plugin fournit ses `ProviderPluginMetadata`, un `SpecificationProvider` qui sonde et négocie les capacités
(`ProviderCapability`) et un `SpecificationContentReader` qui lit par `ProviderReadRequest` / `ProviderReadResult`. Il
n'a besoin de rien d'autre : l'hôte est un paquet à part, jugé par le contrôle de code mort comme tout code du
produit, dont le SPI est dispensé parce qu'il est une API offerte. Le launcher unique, `MorpheusMain` dans
`morpheus-cli` (ADR-0185), exécute la découverte, le probe et le worker, et passe son classpath à la JVM enfant : il
compile donc contre le SDK. Le plugin de référence, code tiers par nature, n'en est pas une dépendance.
`morpheus-provider-reference` sert de modèle vérifiable et `morpheus-provider-testkit` fournit des assertions aux
auteurs.

### Manifeste, chargement et runtime

Le manifeste porte `plugin.id`, `provider.id`, `plugin.version`, `sdk.apiVersion` et `morpheus.minVersion` ;
`morpheus.maxVersion` est facultatif. Les versions se comparent en ordre SemVer, identifiants de prerelease comparés
numériquement. La découverte s'appuie sur `LinkOption.NOFOLLOW_LINKS` et `Files.isSymbolicLink`, et résout un ancêtre
lié par `toRealPath()`. Un `plugin.id` déclaré par plusieurs JAR n'en active aucun. Le `URLClassLoader` est
parent-first vers les contrats MORPHEUS. Un refus d'activation ou de probe est un diagnostic borné au plugin, qui ne
fait pas tomber MORPHEUS. Intégrer un plugin à un workflow métier est une décision explicite de l'hôte.

Le build portable passe à `jpackage` les options `jlink` par défaut moins `--strip-native-commands`
(`--strip-debug --no-man-pages --no-header-files`) ; l'installeur Windows réutilise cette image. Une JVM enfant
absente est un échec explicite du probe.

### Exposition par transport

| Capacité | CLI | MCP | HTTP |
|---|---|---|---|
| `provider.plugins.discover` | `provider-plugins discover` | `EXPLICITLY_NOT_EXPOSED` | `GET /api/v1/provider-plugins/discover` |
| `provider.plugins.probe` | `provider-plugins probe` (pin exigé) | `EXPLICITLY_NOT_EXPOSED` | `POST /api/v1/provider-plugins/probe`, remote seulement, rôle `ADMIN` |

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Le code approuvé est sondé hors du processus, sans isolation promise.

1. **SDK** : `morpheus-provider-sdk` publie le SPI (`com.morpheus.sdk.provider` : `MorpheusProviderPlugin`,
   `ProviderPluginMetadata`, `ProviderSdk`) ; le reste est l'hôte, `com.morpheus.sdk.provider.host`, qu'aucun plugin
   n'atteint. `domain`, `application` et les providers intégrés ne dépendent pas du SDK ; le launcher le porte ; aucun
   module n'embarque `morpheus-provider-reference`.
2. **Découverte** : explicite ; lit `META-INF/morpheus-provider.properties` seul, sans classloading ni processus ;
   répertoire lié refusé, JAR lié ignoré, ancêtre lié déclaré (`PLUGIN_DIRECTORY_PATH_RESOLVED`).
3. **Compatibilité** : `sdk.apiVersion` = `ProviderSdk.API_VERSION`, version dans l'intervalle, sinon non chargé.
4. **Activation** : pin SHA-256 exigé, revérifié par l'enfant ; seule la copie de staging vérifiée (propriétaire seul)
   va au `URLClassLoader` dédié, puis à `ServiceLoader<MorpheusProviderPlugin>` : un seul service par JAR. Manifeste,
   métadonnées, `SpecificationProvider.id()` et `SpecificationContentReader.providerId()` concordent ; `plugin.id` en
   double : `PLUGIN_ID_AMBIGUOUS`.
5. **JVM enfant** : `java.home/bin/java`, jamais le `PATH` ; environnement en liste blanche ; délai borné ; le worker
   tue son sous-arbre, le parent l'arbre observé.
6. **Capacités** : observées par `probe(...)` seul ; lecture par `SpecificationContentReader` ; `sync` jamais
   remplacé.
7. **Exposition** : rien en MCP ; `morpheus-mcp` ne dépend ni du SDK ni des intégrations ; HTTP n'atteint le SDK que
   par des classes nommées ; probe remote, `ADMIN` ; répertoire et workspaces imposés par le serveur ; réponse en liste
   blanche.
8. **Confiance** : plugin activé, pair MCP configuré = code de confiance ; ni limite fichiers ni réseau.

Périmètre : SDK, launcher, HTTP, MCP, build portable. Hors périmètre : ADR-0181 (pairs).

## Do's and Don'ts

### Do

- Garder `bin/java` dans le runtime embarqué.
- Garder le probe `EXPLICITLY_NOT_EXPOSED` en MCP, remote seulement et `ADMIN` en HTTP.
- Décrire la frontière comme une frontière de processus et d'environnement.

### Don't

- Ne pas activer un plugin sans pin, ni à la découverte, ni au démarrage.
- Ne pas passer `--strip-native-commands` à `jlink`.
- Ne pas transmettre `MORPHEUS_SERVER_TLS_PASSWORD` ni une variable d'injection JVM à l'enfant.
- Ne pas laisser un appelant MCP ou remote choisir le répertoire de plugins.
- Ne pas déclarer dans le paquet du SPI un type qu'un plugin n'implémente ni ne lit.
- Ne pas déclarer d'outil MCP de plugin, sous aucun câblage.
- Ne pas imiter une sandbox OS sans ADR.
- Ne jamais présenter la frontière comme une sandbox, ni promettre la terminaison des descendants d'un pair MCP.

## Consequences

### Positive

- Un provider externe s'ajoute sans recompiler le cœur ; compatibilité et échecs sont des diagnostics explicites.
- Le probe packagé résout sa JVM comme dans le build.

### Negative

- Le SPI est une surface publique à maintenir de façon compatible ; l'hôte, dans le même artefact, n'en est pas une.
- Les métadonnées sont dupliquées entre manifeste et objet plugin.
- L'hôte décide explicitement quand employer un reader de plugin.
- Le runtime embarqué est un peu plus gros, puisqu'il garde ses commandes natives.

### Risks

- Un plugin approuvé peut lire, écrire et joindre tout ce que le compte MORPHEUS atteint.
- Un descendant d'un pair MCP, créé puis orphelin entre deux observations, peut survivre ; `SECURITY.md` le dit.
- **Question ouverte** : `resolve_external_reference`, `get_augmented_requirement_context` et
  `get_augmented_change_context` lancent à la demande du modèle le pair MCP configuré, comme le disent leurs lignes de
  `contracts/public-surfaces.tsv`. La garantie « le modèle ne déclenche pas l'exécution » ne porte que sur le probe de
  plugin ; exposer ces trois outils au modèle est une décision de produit à prendre.

### Réversibilité

Déplacer l'hôte ou le launcher ne touche que le dépôt. Changer le SPI casse les plugins publiés et exige une nouvelle
`ProviderSdk.API_VERSION`. Retirer le pin ou la JVM enfant se fait sans migration, mais retire la garantie : cela
demande un ADR de remplacement.

## Compliance and Enforcement

### Automated Enforcement

Tests de `morpheus-architecture-tests`, sauf mention contraire.

- Règle Archgate `SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.rules.ts` :
  `embedded-runtime-keeps-native-commands`.
- `m22/ProviderPluginTrustBoundaryContractTest` : pin exigé et revérifié, copie de staging seule chargée, découverte
  sans classloading ni lien, liste blanche d'environnement, délai et terminaison du sous-arbre, probe refusé en
  local ; refus de toute formulation de sandbox dans `SECURITY.md`, `docs/developer/PROVIDER_SDK.md`,
  `docs/developer/MCP.md`, cet ADR et les sources du SDK.
- `m22/ProviderPluginPlatformContractTest` : découverte sans activation, POM de `domain` et `application` sans SDK,
  plugin de référence absent de `morpheus-cli/pom.xml`, lignes `provider.plugins.*` du manifeste, projection remote,
  et `theModulesThatCompileAgainstTheProviderSdkAreExactlyTheNamedOnes`.
- `AdapterSiblingArchitectureTest` : `domain` et `application` sans SDK, MCP sans SDK ni intégration, HTTP par les
  seules classes de `API_CLASSES_REACHING_THE_SDK`.
- `ProviderPluginSpiArchitectureTest` : le paquet du SPI déclare exactement `SPI_TYPES` et ne dépend pas de l'hôte ;
  ni la référence ni le testkit n'en dépendent ou ne le nomment. `UnreferencedPublicMethodArchitectureTest` juge
  l'hôte et dispense le SPI.
- `McpDeclaresNoProviderPluginToolTest` : aucune source de `morpheus-mcp` ne nomme un outil de plugin.
- `distribution/build-portable.ps1` et `.sh` échouent sans launcher Java dans le runtime ; `scripts/validate-m22.ps1`
  exécute `discover`, activation et `probe` depuis le launcher packagé et exige `SUPPORTED`.

### Manual Enforcement

- La revue vérifie qu'une page nouvelle sur les plugins ou les pairs ne promet aucune isolation.

## References

- Changement OpenSpec : [le launcher porte le SDK](../../../openspec/changes/archive/2026-12-18-state-that-the-launcher-carries-the-provider-sdk/proposal.md),
  [SPI et hôte séparés](../../../openspec/changes/archive/2026-12-18-separate-the-provider-plugin-spi-from-the-plugin-host/proposal.md),
  [MCP sans intégration ni hôte](../../../openspec/changes/archive/2026-12-18-forbid-the-mcp-server-from-reaching-an-integration-or-the-plugin-host/proposal.md).
- Vues arc42 : [§4, stratégie de solution](../arc42/04-strategie-solution.md),
  [§5, vue des blocs](../arc42/05-vue-blocs.md).
- Étude ou PR : [guide du SDK provider](../../developer/PROVIDER_SDK.md),
  [preuve du jalon M22](../../project/validation/VALIDATION_M22.md), `SECURITY.md`, `contracts/public-surfaces.tsv`.
- Décisions liées : [ADR-0028](BE-0028-unified-provider-read-contract.md) (lecture provider),
  [ADR-0096](GEN-0096-conservative-native-mcp-client-integration.md) (clients MCP),
  [ADR-0181](ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) (pairs MINOS et NEXUS),
  [ADR-0185](GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) (distribution et launcher).
- Remplace : [ADR-0129](../../project/history/adr/SEC-0129-plugins-provider-code-de-confiance-hors-processus.md) · Remplacé par : —
