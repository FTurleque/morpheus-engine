# Provider SDK — développer un plugin MORPHEUS

Statut : **M22 livré et intégré** — SDK API `2` depuis 1.2.6 ; ce document décrit le comportement actuel ; la preuve de qualification du jalon reste `docs/project/validation/VALIDATION_M22.md` (historique).

MORPHEUS M22 permet de livrer un provider comme JAR externe sans modifier ni recompiler `morpheus-domain`, `morpheus-application` ni le launcher. Le launcher porte déjà le SDK (il exécute la découverte, le probe et le worker) ; `morpheus-domain`, `morpheus-application` et les providers intégrés n'en dépendent pas, et la liste des modules qui le compilent est tenue par `ProviderPluginPlatformContractTest`.

## Frontière d’architecture

```text
external provider JAR
        |
        v
morpheus-provider-sdk
        |
        +--> SpecificationProvider       -> probe / capabilities
        |
        +--> SpecificationContentReader  -> normalized reads
        |
        v
provider-neutral application/domain contracts
```

Invariants :

```text
provider plugin != domain dependency
plugin discovery != plugin activation
provider metadata != executable trust
capability declaration != capability implementation proof
probe != read
classloader isolation != security sandbox
plugin failure != core crash
```

`morpheus-domain` et `morpheus-application` ne dépendent jamais du SDK. Le SDK dépend au contraire des ports provider-neutral existants afin qu’un plugin puisse fournir un probe et une lecture normalisée sans type métier provider-specific dans le core.

**Paquet supporté.** Le SPI publié aux auteurs de plugins tient en trois types du paquet `com.morpheus.sdk.provider` : `MorpheusProviderPlugin` (le contrat), `ProviderPluginMetadata` (les métadonnées) et `ProviderSdk` (la version d’API et le chemin du manifeste). Le paquet `com.morpheus.sdk.provider.host` est l’hôte de plugins de MORPHEUS : découverte, compatibilité, activation, probe, worker, service et projections des transports. Il voyage dans le même artefact, mais un plugin ne l’importe pas et n’en dépend pas ; il n’est pas une API supportée. `ProviderPluginSpiArchitectureTest` refuse un type de plus dans le paquet du SPI et une dépendance d’un plugin vers l’hôte.

**BREAKING (1.2.4).** Un plugin tiers qui importe un type de l’hôte (`ProviderPluginDiscovery`, `ProviderPluginService`, `ProviderPluginActivator`, `ProviderPluginCompatibility` ou tout autre type de `com.morpheus.sdk.provider.host`) ne compile plus : ces types ont quitté `com.morpheus.sdk.provider`. Le SPI, lui, ne change pas, et un plugin déjà compilé qui n’emploie que le SPI se charge sans recompilation.

## 1. Dépendance Maven

Un provider externe compile contre :

```xml
<dependency>
  <groupId>io.github.fturleque</groupId>
  <artifactId>morpheus-provider-sdk</artifactId>
  <version>${morpheus.version}</version>
</dependency>
```

`morpheus.version` est une propriété de votre POM : la version de MORPHEUS que le plugin vise, 1.2.6 au minimum, première version de l'API 2.

Le template maintenu dans le dépôt est `morpheus-provider-reference`.

## 2. SPI

Implémenter :

```java
public interface MorpheusProviderPlugin {
    ProviderPluginMetadata metadata();
    SpecificationProvider createProvider();
    SpecificationContentReader createContentReader();
}
```

Les deux ports sont volontairement distincts :

```text
SpecificationProvider.probe() != SpecificationContentReader.read()
```

Le `SpecificationProvider` porte l’identité, la version, le caractère local/remote et le `probe(Path)`. Le `SpecificationContentReader` produit un `ProviderReadResult` normalisé à partir d’un `ProviderReadRequest` et d’un `EntityIdentityResolver` fournis par le host.

## 3. Métadonnées déclaratives obligatoires

Le JAR doit contenir :

```text
META-INF/morpheus-provider.properties
```

Exemple :

```properties
plugin.id=my-provider-plugin
provider.id=my-provider
plugin.version=1.0.0
sdk.apiVersion=2
morpheus.minVersion=1.2.6
# morpheus.maxVersion=1.9.0   # optionnel
```

Contraintes M22 :

- `plugin.id` stable, minuscule, borné à 128 caractères ;
- `provider.id` doit correspondre au provider **et** au content reader réellement créés ;
- `provider.id` ne contient aucun caractère de contrôle : `ProviderId` le refuse, métadonnées comprises (ADR-0168) ;
- `plugin.version`, min/max MORPHEUS utilisent une version `x.y.z` avec prerelease/build optionnels ;
- `sdk.apiVersion` doit être exactement `2`, la valeur de `ProviderSdk.API_VERSION` (§ 6).

Le manifeste est une déclaration de compatibilité, **pas une signature ni une preuve de confiance**.

## 4. ServiceLoader

Le JAR doit contenir :

```text
META-INF/services/com.morpheus.sdk.provider.MorpheusProviderPlugin
```

avec exactement une classe d’implémentation.

M22 exige exactement un `MorpheusProviderPlugin` par JAR. Cette règle conserve une unité de diagnostic, de compatibilité et d’isolation claire.

## 5. Discovery

`ProviderPluginDiscovery` :

- ne scanne qu’un répertoire explicitement fourni ;
- ne descend pas récursivement ;
- ne considère que les fichiers `.jar` ;
- trie les JARs par nom ;
- inspecte au plus 256 JARs ;
- refuse un JAR supérieur à 64 MiB ;
- lit au plus 16 Kio de métadonnées ;
- utilise `JarFile` uniquement ;
- ne crée aucun `ClassLoader` / `ServiceLoader`.

Donc :

```text
discover != activate
```

Un répertoire absent d’extensions optionnelles produit une liste vide + diagnostic, pas une panne projet.

Deux JARs déclarant le même `plugin.id` ne sont jamais départagés silencieusement : le probe retourne `PLUGIN_ID_AMBIGUOUS` et n’active aucun des deux.

## 6. Compatibilité

Avant activation :

```text
sdk.apiVersion == runtime API version
morpheus.minVersion <= runtime
runtime <= morpheus.maxVersion, si max déclaré
```

La comparaison respecte l’ordre SemVer utile au contrat, y compris l’ordre numérique des identifiants de prerelease (`rc.10 > rc.2`).

Un plugin incompatible reste visible avec ses diagnostics mais n’est pas activé.

`sdk.apiVersion` vaut `2` depuis 1.2.6, où `NormalizedProjectContent` gagne le composant `archivedChangesLeftOut` et où
`ProviderReadRequest` est une classe finale et non un record : son constructeur à trois arguments et ses accesseurs restent, mais un motif de
record sur ce type ne compile pas et `Class.getRecordComponents` ne rend rien. Elle vaut `1`
de M22 à 1.2.5, bien que 1.2.1 retire des constructeurs publics de `Constraint` et de `NormalizedProjectContent` et que 1.2.5
ajoute un composant à `ChangeProposal` : l’API 1 ne garantit donc pas qu’un plugin trouve les constructeurs qu’il appelle.

Un plugin qui déclare l’API 1 est refusé par 1.2.6 avant tout chargement, avec `SDK_API_VERSION_MISMATCH`. Il se reconstruit
contre 1.2.6 et déclare `sdk.apiVersion=2` et `morpheus.minVersion=1.2.6`. Toute rupture binaire d’un type que le SDK expose fait
monter `ProviderSdk.API_VERSION` dans le même changement.

## 7. Activation et isolation

`ProviderPluginActivator` crée un `URLClassLoader` dédié au JAR, avec le classloader MORPHEUS/SDK comme parent. Le service est ensuite résolu explicitement via `ServiceLoader`.

L’activation vérifie :

```text
exactement 1 service
manifest metadata == plugin.metadata()
manifest provider.id == provider.id()
manifest provider.id == contentReader.providerId()
```

Le handle `ProviderPluginActivation` expose le `SpecificationProvider` et le `SpecificationContentReader`. Il est `AutoCloseable` et ferme son classloader.

Cette isolation évite que les dépendances propres à deux plugins soient mélangées. Elle **n’est pas un sandbox de sécurité**.

La frontière de processus, elle, existe depuis M22 : le probe s’exécute dans une JVM enfant tuable,
à l’environnement réduit à une liste blanche, dont le sous-arbre est réapé. Ce qui n’existe pas — et
n’est pas planifié — c’est une **sandbox du système d’exploitation**. Un plugin approuvé s’exécute
sous le compte système MORPHEUS et dispose donc des mêmes droits fichiers et réseau que MORPHEUS. Le
pin SHA-256 garantit que le code exécuté est exactement celui qui a été approuvé ; il ne dit rien de
ce que ce code fait. Voir [ADR-0173](../architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md)
pour le modèle de confiance complet, garanties et non-garanties.

Pour exécuter du code tiers **non fiable**, isoler MORPHEUS ou le processus externe avec un
conteneur, un job object ou un cgroup, sous un compte dédié de moindre privilège.

## 8. Probe, capabilities et lecture

Les métadonnées plugin ne déclarent pas une capacité métier comme un fait acquis. La vérité opérationnelle commence par :

```java
ProviderProbeResult probe(Path workspaceRoot)
```

et son `ProviderCapabilitySet`.

Une capacité de lecture observée n’est cependant pas le contenu lui-même. Le host appelle ensuite :

```java
ProviderReadResult read(
    ProviderReadRequest request,
    EntityIdentityResolver identityResolver)
```

sur le `SpecificationContentReader`.

Ainsi :

```text
compatibility != supported workspace
metadata != capability proof
probe != read
```

Le reader doit respecter les catégories explicitement demandées, retourner des `ReadCategoryReport` complets et produire du `NormalizedProjectContent` provider-neutral.

`ProviderReadRequest` comprend les changements archivés, sauf si `includesArchivedChanges()` rend `false` : le reader peut alors ne pas
les lire. Ignorer cette valeur ne fausse pas l'analyse, tant que chaque changement archivé est marqué par `ChangeSourceFiling` : l'appelant
les écarte. Mais un reader qui l'ignore et rencontre une archive illisible rapporte une catégorie non lue, et l'analyse d'un changement en
cours est alors refusée. Une demande sans archive ne porte jamais la catégorie `ARCHIVES`. Le host construit la demande ; un plugin ne fait
que la lire.

### Construire le contenu normalisé

Un record du produit n'a qu'un constructeur public, le canonique : il reçoit chaque composant, et c'est lui qui
valide le graphe. Un plugin qui n'a rien à dire d'une partie du contenu le dit par une fabrique nommée, pas par un
constructeur plus court :

| Le plugin lit… | Il construit |
|---|---|
| des spécifications courantes seulement (spécifications, exigences, scénarios) | `NormalizedProjectContent.currentSpecificationsOnly(project, specifications, requirements, scenarios, evidence, diagnostics)` |
| tout sauf des critères d'acceptation | `NormalizedProjectContent.withoutAcceptanceCriteria(project, specifications, requirements, scenarios, changes, requirementDeltas, constraints, designDecisions, tasks, evidence, diagnostics)` |
| tout | `new NormalizedProjectContent(...)`, les treize composants |
| une contrainte dont la source ne donne que l'énoncé | `Constraint.withUnknownSemantics(id, changeId, statement, provenance)` |
| une contrainte dont la source donne la sémantique | `new Constraint(...)`, les neuf composants |

Les deux fabriques de `NormalizedProjectContent` rendent un `archivedChangesLeftOut` de `0` : aucun changement archivé n'est
laissé de côté. Un plugin qui lit une archive en partie passe par le constructeur et y donne le nombre de ceux qui manquent.

`withUnknownSemantics` produit une contrainte `UNKNOWN` sur l'applicabilité, la sévérité et la satisfaction, une
politique de blocage inconnue et aucune preuve à l'appui : rien n'est déduit du texte. Un `ProviderProbeResult` se
construit avec son `sourceLocator`, `Optional.empty()` quand le probe ne reconnaît aucune source.
`ReferenceSpecificationContentReader`, dans `morpheus-provider-reference`, est l'exemple suivi.

Toute lecture d'un fichier relatif au workspace passe par
`SafeWorkspaceFileResolver`. Cette frontière partagée refuse les chemins absolus,
les composants `..`, les symlinks et junctions, vérifie le confinement du real
path et revalide l'identité du fichier après lecture. Les providers ne doivent
pas réimplémenter ce contrôle avec un simple `normalize().startsWith(...)` ni
utiliser directement les méthodes de lecture `Files.*` sur un chemin fourni par
le contenu du workspace. Le locator et la provenance restent relatifs au
workspace, même si la primitive lit le chemin canonique.

Un locator et le texte d'un refus n'obéissent pas à la même règle. `SourceLocator.file(...)` normalise (`\` devient
`/`), pour que le même fichier porte le même locator sur toutes les plateformes ; le texte d'un refus nomme le fichier
tel qu'il existe et passe par `WorkspaceRelativePathText`, sans rien substituer. Un refus ne se construit donc jamais à
partir d'un locator (ADR-0028). Le paramètre `source` de chaque méthode de
`ProviderIngestionBudget.Session` (`addBlocks`, `addEntities`, `addEvidenceFragment`, `requireAdditionalFiles`) est
**le texte d'un refus** : un nom écrit par `WorkspaceRelativePathText`, une constante ou une étiquette de groupe, jamais la
valeur d'un locator. `addEvidenceLines(lines, first, last)`, sans texte, attribue les lignes citées au dernier document
lu par la session et compte chacune une fois par fichier lu : un lecteur cite les preuves d'un fichier juste après
l'avoir lu.

Chaque tentative d’ingestion ouvre en plus une session `ProviderIngestionBudget` partagée par tous les
lecteurs du provider. Les limites par défaut, vérifiées avant publication du snapshot, sont :

- 1 Mio par document ;
- 2 000 fichiers et 32 Mio cumulés ;
- 100 000 lignes, 100 000 blocs et 100 000 entités ;
- 12 Mio d’évidence cumulés, qualifiés sur des corpus mesurés (voir
  [`provider-ingestion-budget`](specifications/provider-ingestion-budget.md)).

La borne par document est appliquée pendant la lecture bornée, avant matérialisation d’une entrée non
contrôlée. Les compteurs de corpus sont cumulatifs sur toute la tentative : fractionner une charge en de
nombreux petits fichiers ne contourne donc ni le nombre de fichiers ni le volume agrégé. Un dépassement
produit un échec déterministe et le provider ne publie aucun snapshot partiel.

## 9. Identités et provenance

Un plugin ne doit pas fabriquer une identité MORPHEUS à partir d’un simple chemin. Le host transmet un `EntityIdentityResolver`. Le provider l’utilise avec son `ProviderId`, le type d’entité et son identifiant externe stable.

Pour les données normalisées, la provenance doit conserver le `ProviderId`, la source et l’évidence réellement observée. Le template M22 montre ce flux avec une `Specification`, une `Evidence` et une `Provenance`.

La racine du projet publié (`ProjectSpecification.rootLocator`) n’est pas une source : c’est la racine du workspace que le lecteur a reçue, obtenue par `ProviderProjectRoot.locator(request.workspaceRoot())` (`com.morpheus.application.read`). La publication la compare caractère par caractère avec la racine sous laquelle le projet a été enregistré ; un lecteur qui publie le fichier qu’il a lu, ou la racine normalisée autrement, rend sa propre publication impossible (ADR-0028). Les évidences et provenances, elles, nomment le fichier où elles ont été observées.

## 10. Test kit

`morpheus-provider-testkit` fournit `ProviderPluginContractAssertions.verify(...)` et
`ProviderPluginContractAssertions.verifyRead(...)`.

`verify(...)` vérifie notamment :

- version SDK ;
- cohérence metadata/provider ID ;
- cohérence metadata/content-reader ID ;
- version provider non vide ;
- probe déterministe sur workspace inchangé ;
- cohérence provider ID/version/remote entre provider et probe.

`verifyRead(...)` exerce ensuite `SpecificationContentReader.read(...)` sur le workspace fourni,
en demandant toutes les `ReadCategory` : il vérifie que le `providerId` du résultat correspond aux
métadonnées du plugin, qu'une lecture répétée sur le même workspace avec le même état de résolveur
d'identité produit un résultat rigoureusement identique (déterminisme), qu'un rapport est
présent pour chaque catégorie demandée — y compris celles non supportées par le provider — et, quand un
contenu est publié, que sa racine de projet vaut `ProviderProjectRoot.locator(...)` du workspace reçu
(comparée en `SourceLocator`, la valeur que la publication stocke et compare, et non en `Path`).

Le résolveur d'identité du test kit indexe par `EntityIdentityKey`, la clé du résolveur de production : deux
triplets `(ProviderId, type, identifiant externe)` distincts reçoivent deux identités même si leur concaténation
coïncide (un identifiant peut contenir `|`), et un triplet qui ne diffère que par des blancs de bord reçoit la
même identité, comme en production.

Le provider `morpheus-provider-reference` consomme réellement les deux méthodes du test kit.

## 11. Provider de référence

Le template M22 :

```text
morpheus-provider-reference/
  pom.xml
  src/main/java/.../ReferenceProviderPlugin.java
  src/main/java/.../ReferenceSpecificationProvider.java
  src/main/java/.../ReferenceSpecificationContentReader.java
  src/main/resources/META-INF/morpheus-provider.properties
  src/main/resources/META-INF/services/com.morpheus.sdk.provider.MorpheusProviderPlugin
```

Il reconnaît un workspace contenant `morpheus-reference.spec` et expose :

```text
DISCOVER_PROJECT
READ_CURRENT_SPECIFICATIONS
```

Sa lecture produit réellement une specification `reference-current` ainsi que son evidence/provenance normalisées.

Ce module est construit par le reactor à des fins de preuve/template, mais **n’est pas une dépendance du CLI/runtime MORPHEUS**.

## 12. Surfaces de diagnostic

CLI :

```text
morpheus --json provider-plugins discover --directory <plugins>
morpheus --json provider-plugins probe --directory <plugins> --plugin <pluginId> --workspace <workspace> --sha256 <digest>
```

MCP : aucun outil de plugin. Le module `morpheus-mcp` ne déclare ni la découverte ni le probe, et aucune option de
lancement du serveur MCP ne fournit de répertoire de plugins ; `contracts/public-surfaces.tsv` porte
`EXPLICITLY_NOT_EXPOSED` en colonne `mcp` des deux lignes `provider.plugins.*`, et un test d'architecture refuse tout
nom d'outil de plugin dans les sources du module. Le probe exécute du code tiers : il n'est jamais exposé au MCP.

Le pin `sha256` est obligatoire pour toute activation : la seule entrée publique vers du code de plugin est
`ProviderPluginService.probe`, qui prend le pin ; `ProviderPluginActivator` n'est pas public et n'active un
plugin que dans le worker du probe, jamais dans le processus de l'hôte. Le
digest est lié au `pluginId` demandé et vérifié avant la création du `URLClassLoader`, qui ne lit que la
copie vérifiée du JAR. Un pin absent ou vide est refusé par son nom (« provider plugin probe requires a trusted
SHA-256 pin »), un pin mal formé ou différent l'est aussi, et dans tous les cas aucun code du plugin
n'est exécuté.

Rotation : qualifier le nouveau JAR hors processus, calculer son SHA-256 depuis une source de confiance,
remplacer le JAR et le pin ensemble, puis lancer `discover` et `probe --sha256`. Le nom du JAR et les
métadonnées déclaratives ne constituent jamais une preuve d'intégrité.

Le provider Synthetic de vérification borne en outre son JSON à 1 MiB UTF-8, 64 niveaux, 100 000 nœuds et
65 536 caractères par chaîne. Les dépassements deviennent un diagnostic `INVALID_SOURCE` ; ils ne doivent
jamais remonter sous forme de `StackOverflowError` ou provoquer une allocation d'un second buffer d'entrée.

HTTP :

```text
GET  /api/v1/provider-plugins/discover?directory=...                    serveur local
GET  /api/v1/provider-plugins/discover                                  serveur distant, rôle READ
POST /api/v1/provider-plugins/probe?pluginId=...&workspace=...&sha256=... serveur distant, rôle ADMIN
```

Le serveur local répond `404` au probe. Sur le serveur distant, le répertoire de plugins vient de la configuration de lancement, jamais de la requête.

Aucune de ces opérations n’est appelée au démarrage.

Ces surfaces exposent discovery/probe. Elles ne remplacent pas implicitement le flux `sync` historique. L’utilisation du `SpecificationContentReader` par un workflow métier est une décision explicite du host.

## 13. Gate M22

Windows :

```powershell
scripts\validate.cmd m22 -Version <version>
```

Linux :

```bash
./scripts/validate-m22.sh <version>
```

Le reactor/architecture gate charge le JAR externe, exécute son probe puis son `SpecificationContentReader`. Le packaging gate exige que le SDK soit dans le runtime packagé, que `ReferenceProviderPlugin` n’y soit pas, puis copie le JAR de référence comme véritable plugin externe et exécute discovery + activation + probe.

ADR : [ADR-0173](../architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md).
