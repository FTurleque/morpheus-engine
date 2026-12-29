# Frontière de dépendance du SDK de provider (`provider-sdk-dependency-boundary`)

Spec de référence : [`openspec/specs/provider-sdk-dependency-boundary/spec.md`](../../../openspec/specs/provider-sdk-dependency-boundary/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` ; R4 à R6 ajoutées par le change
`forbid-the-mcp-server-from-reaching-an-integration-or-the-plugin-host`, R7 par
`state-that-the-launcher-carries-the-provider-sdk` et R8 et R9 par `separate-the-provider-plugin-spi-from-the-plugin-host`,
archivés le 2026-12-18.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le SDK de provider est publié aux auteurs de plugins : il ne dépend que du domaine, de l'application et du JDK, jamais
d'un adaptateur, et un adaptateur qu'il atteindrait serait publié avec lui. La capacité ajoute que la classe des règles
de frères tient une règle par sujet qu'elle déclare, et que les pages `.claude/` écrivent le paquet du SDK comme le
code.

- **Acteurs** : auteur de plugin (consommateur du SDK) ; mainteneur qui ajoute une dépendance ou un sujet de règle.
- **Inclus** : les classes de `morpheus-provider-sdk` sous `com.morpheus.sdk.provider` ; la classe
  `AdapterSiblingArchitectureTest` (`SUBJECTS`, `RULES`, `NAMED`) ; les pages `.claude/` qui décrivent la frontière.
- **Exclus** : `morpheus-provider-testkit`, qui partage le paquet mais n'est pas importé par la suite d'architecture
  (sa frontière est son POM, voir Écarts) ; l'activation d'un plugin et le pin SHA-256
  ([`../PROVIDER_SDK.md`](../PROVIDER_SDK.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The provider SDK SHALL depend on no adapter | aucune classe sous `com.morpheus.sdk..` ne dépend d'un store, provider, intégration, adaptateur MCP, HTTP ou CLI | `[EXIGENCE]` |
| R2 | The sibling rules SHALL have every subject they declare | chaque famille de `SUBJECTS` est sujet d'une règle de `RULES`, et réciproquement | `[EXIGENCE]` |
| R3 | The repository rules SHALL name the SDK's package as the code does | `.claude/` écrit `com.morpheus.sdk.provider`, jamais `provider.sdk`, et cite la règle par son nom de méthode | `[EXIGENCE]` |
| R4 | Le serveur MCP NE DOIT dépendre d'aucune intégration MINOS ou NEXUS | aucune classe de `com.morpheus.mcp..` ne dépend de `com.morpheus.integration..`, même si le POM le permet | `[EXIGENCE]` |
| R5 | Le serveur MCP NE DOIT dépendre d'aucune classe du SDK provider | aucune classe de `com.morpheus.mcp..` ne dépend de `com.morpheus.sdk..` | `[EXIGENCE]` |
| R6 | L'adaptateur HTTP N'atteint le SDK provider que par des classes nommées | une liste exacte (table de faits) des classes de `com.morpheus.api..` qui atteignent le SDK, dans les deux sens | `[EXIGENCE]` |
| R7 | Les modules qui compilent contre le SDK provider DOIVENT être exactement ceux que le build nomme | les POM qui déclarent `morpheus-provider-sdk` en compilation égalent une liste exacte, dont le launcher ; `domain`, `application` et les providers intégrés n'y sont jamais | `[EXIGENCE]` |
| R8 | Le SPI publié aux auteurs de plugins NE DOIT contenir que les types destinés aux plugins | le paquet `com.morpheus.sdk.provider` déclare exactement `SPI_TYPES` (le contrat, les métadonnées, la version d'API) ; l'hôte vit dans `com.morpheus.sdk.provider.host` et le SPI n'en dépend pas | `[EXIGENCE]` |
| R9 | Un plugin NE DOIT dépendre que du SPI, jamais de l'hôte de plugins | ni `morpheus-provider-reference` ni `morpheus-provider-testkit` ne dépendent ni ne nomment le paquet de l'hôte | `[EXIGENCE]` |

## Comportement détaillé

### R1 : le SDK ne dépend d'aucun adaptateur

`[EXISTANT VÉRIFIÉ]` `SDK_DEPENDS_ON_NO_ADAPTER` interdit à `com.morpheus.sdk..` les paquets
`com.morpheus.store..`, `com.morpheus.provider..`, `com.morpheus.integration..`, `com.morpheus.transport..`,
`com.morpheus.mcp..`, `com.morpheus.api..` et `com.morpheus.cli..`. Le message `because` dit que le SDK est compilé par
les auteurs de plugins et ne dépend que vers l'intérieur (ADR-0173). Deux moitiés :

- bytecode (`theProviderSdkDependsOnNoAdapter`) : la dépendance compilée, même non épelée ;
- texte (`noProviderSdkSourceNamesAnAdapterPackage`) : un source du SDK qui cite le préfixe d'un paquet d'adaptateur,
  ce qui attrape la constante de compilation que `javac` inline et qui ne laisse aucune dépendance.

`[EXISTANT VÉRIFIÉ]` Le sujet est non vide : le garde-fou `archRule.failOnEmptyShould` fait échouer une règle qui ne
retient aucune classe, et `everyPackageTheseRulesNameResolvesToImportedClasses` exige que chaque motif de paquet nommé
(`NAMED`) corresponde à des classes importées. Le SDK vit dans `com.morpheus.sdk.provider`, pas sous
`com.morpheus.provider` : un motif `..provider.sdk..` ne retiendrait rien.

### R2 : sujets déclarés et règles

`[EXISTANT VÉRIFIÉ]` `everyDeclaredSubjectIsTheSubjectOfARuleAndNoOther` compare `SUBJECTS` à l'union des sujets de
`RULES` dans les deux sens : une famille déclarée sans règle échoue, une règle dont le sujet n'est pas déclaré échoue
aussi. Les familles `api` et `cli` n'y figurent que comme cibles interdites.

### R3 : documentation

`[EXISTANT VÉRIFIÉ]` Relu à la main le 2026-11-04 : `.claude/rules/architecture.md` écrit `com.morpheus.sdk.provider`
et cite `AdapterSiblingArchitectureTest#theProviderSdkDependsOnNoAdapter` ; une recherche de `provider.sdk` dans les
`.md` de `.claude/` ne trouve rien. Le Javadoc de la classe renvoie à `{@link #SUBJECTS}` sans énumérer les familles.

### R4 et R5 : le serveur MCP n'atteint ni une intégration ni le SDK

`[EXISTANT VÉRIFIÉ]` `MCP_IGNORES_THE_OTHER_ADAPTERS_THE_INTEGRATIONS_AND_THE_SDK` interdit à `com.morpheus.mcp..` les
paquets `api`, `cli`, `integration` et `sdk`. Sa raison cite l'ADR-0151 (adaptateurs frères) et l'ADR-0173 (le
transport model-facing n'atteint pas l'hôte de plugins). Deux moitiés : le bytecode
(`mcpAdapterDoesNotDependOnTheHttpAdapterTheCliTheIntegrationsOrTheProviderSdk`) et le texte
(`noMcpSourceNamesAnIntegrationOrSdkPackage`), car les classes d'intégration et du SDK déclarent des constantes de
compilation que `javac` inline. Le retrait de l'outil MCP de plugins
(`remove-the-unserved-provider-plugin-mcp-tool`) est la condition de R5.

### R6 : l'adaptateur HTTP et le SDK

`[EXISTANT VÉRIFIÉ]` `API_CLASSES_REACHING_THE_SDK` nomme, avec sa raison, la seule classe de `com.morpheus.api..` qui
atteint le SDK (`MorpheusProviderPluginApiService`, mesurée par ArchUnit). C'est une table de faits déclarée dans
`ProductionClassListsArchitectureTest`, pas une racine de composition d'ADR-0162 : elle ne promet pas de rétrécir.
`aClassOfTheHttpAdapterNotNamedDoesNotDependOnTheProviderSdk` refuse une classe absente de la table et nomme la classe
du SDK atteinte ; `everyNamedClassOfTheHttpAdapterStillDependsOnTheProviderSdk` refuse une entrée qui n'atteint plus le
SDK ; `noHttpAdapterSourceNamesTheProviderSdkOutsideTheNamedClasses` tient le jumeau textuel.

### R7 : les modules qui compilent contre le SDK

`[EXISTANT VÉRIFIÉ]` `ProviderPluginPlatformContractTest#theModulesThatCompileAgainstTheProviderSdkAreExactlyTheNamedOnes`
lit les `<module>` du POM racine, puis le POM de chaque module, et compare ceux qui déclarent `morpheus-provider-sdk`
sans portée ou en portée `compile` à `MODULES_COMPILING_AGAINST_THE_SDK` : `morpheus-api`, `morpheus-cli` (le launcher,
qui exécute la découverte, le probe et le worker), `morpheus-coverage-report`, `morpheus-provider-reference` et
`morpheus-provider-testkit`. `morpheus-architecture-tests` ne le déclare qu'en portée de test. Un module en trop, un
module nommé sans le SDK et un provider intégré nommé sont refusés en nommant le module ; le plugin de référence reste
absent du POM de `morpheus-cli`. La décision écrite est ADR-0173 : le launcher porte le SDK.

### R8 et R9 : le SPI et l'hôte

`[EXISTANT VÉRIFIÉ]` `morpheus-provider-sdk` porte deux paquets. `com.morpheus.sdk.provider` (le SPI) déclare
`MorpheusProviderPlugin`, `ProviderPluginMetadata` et `ProviderSdk` : `ProviderPluginSpiArchitectureTest.SPI_TYPES`, table
de faits exacte dans les deux sens (types compilés et fichiers sources), déclarée dans
`ProductionClassListsArchitectureTest`. `com.morpheus.sdk.provider.host` porte la découverte, la compatibilité,
l'activation, le probe, le worker, le service et les projections des transports ; les bornes de découverte
(`MAX_PLUGIN_JARS` et ses trois voisines) y sont des constantes de `ProviderPluginDiscovery`, plus de `ProviderSdk`.
Le SPI ne dépend d'aucun type de l'hôte, et ni le plugin de référence ni le testkit ne dépendent de l'hôte : une règle
sur le bytecode (le plugin de référence est dans l'ensemble importé) et son jumeau textuel, le paquet de l'hôte
déclarant des constantes de compilation que `javac` inline. Le testkit n'est pas dans l'ensemble importé : le texte le
tient. Cette séparation laisse `ProviderSdk.API_VERSION` inchangée, le contrat du plugin restant le même. Une dépendance d'un plugin
vers l'hôte reste possible pour un auteur tiers ; la règle tient les plugins du dépôt.

### Comportement vérifié absent de la spec

- `[EXISTANT VÉRIFIÉ]` La même classe porte les règles de domaine et d'application (qui ignorent le SDK), des
  providers intégrés (qui l'ignorent), des stores et des providers (frères), de MINOS, de NEXUS et de l'adaptateur MCP.
  La règle du SDK (R1), celle du MCP et la table de l'adaptateur HTTP (R4 à R6) sont exigées par cette spec ; les
  autres ne le sont pas.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Paquets | flowchart (paquets, adaptation UML) | Que peut atteindre le SDK ? | Providers et plugins | R1 | [ci-dessous](#que-peut-atteindre-le-sdk-) |
| Activité | flowchart (activité, adaptation UML) | Comment la suite garde-t-elle ses sujets et ses motifs honnêtes ? | Gates et preuves | R1, R2 | [ci-dessous](#comment-la-suite-garde-t-elle-ses-sujets-et-ses-motifs-honnêtes-) |
| Paquets | flowchart (paquets, adaptation UML) | Qui atteint le SPI, qui atteint l'hôte de plugins, et qui n'atteint ni l'un ni l'autre ? | Providers et plugins, CLI et câblage, API HTTP locale et distante, Serveur MCP, Domaine, Socle applicatif | R4, R5, R6, R7, R8, R9 | [ci-dessous](#qui-atteint-le-spi-qui-atteint-lhôte-de-plugins-et-qui-natteint-ni-lun-ni-lautre-) |
| Classes | classDiagram (UML) | Que publie le SPI à l'auteur d'un plugin ? | Providers et plugins | R8, R9 | [ci-dessous](#que-publie-le-spi-à-lauteur-dun-plugin-) |

Non applicables : composants (les modules et leurs liens sont dans la vue des paquets) ; séquence (la découverte et le probe à l'exécution
relèvent des capacités de plugins, la règle se juge au build) ; états (aucun cycle de vie jugé ici) ; persistance (aucune
table) ; cas d'utilisation, déploiement et contexte (aucun acteur ni système externe propre à la règle).

### Que peut atteindre le SDK ?

Type : flowchart (paquets, adaptation UML).
Existant vérifié (`SDK_DEPENDS_ON_NO_ADAPTER`). Organigramme : flèche pleine = dépendance permise, flèche barrée =
interdit exécutable. Exigence : R1.

```mermaid
flowchart LR
    sdk["com.morpheus.sdk.provider<br/>(morpheus-provider-sdk)"]
    inward["domain, application, JDK"]
    adapters["store, provider, integration, transport,<br/>mcp, api, cli"]
    sdk --> inward
    sdk -. "refusé : bytecode + scan du texte" .-> adapters
```

### Comment la suite garde-t-elle ses sujets et ses motifs honnêtes ?

Type : flowchart (activité, adaptation UML).
Existant vérifié. Organigramme de décision. Exigences : R1 (sujet non vide), R2.

```mermaid
flowchart TD
    subj["SUBJECTS : familles déclarées"]
    rules["RULES : règles (sujets, interdits)"]
    named["NAMED : motifs de paquet que les règles nomment"]
    cmp{"SUBJECTS == union des sujets de RULES ?"}
    res{"Chaque motif de NAMED<br/>retient des classes importées ?"}
    ok["La suite passe"]
    ko1["Échec : nomme la famille<br/>déclarée sans règle ou règle sans déclaration"]
    ko2["Échec : motif vacant<br/>(il n'interdit rien)"]
    subj --> cmp
    rules --> cmp
    cmp -- oui --> res
    cmp -- non --> ko1
    named --> res
    res -- oui --> ok
    res -- non --> ko2
```

### Qui atteint le SPI, qui atteint l'hôte de plugins, et qui n'atteint ni l'un ni l'autre ?

Type : flowchart (paquets, adaptation UML) · Existant vérifié · Exigences R4, R5, R6, R7, R8, R9.

```mermaid
flowchart LR
    subgraph sdk["morpheus-provider-sdk"]
        spi["com.morpheus.sdk.provider<br/>SPI : trois types"]
        host["com.morpheus.sdk.provider.host<br/>découverte, activation, probe, vues"]
    end
    reference["morpheus-provider-reference"]
    testkit["morpheus-provider-testkit"]
    cli["CLI et câblage<br/>command.MorpheusProviderPluginCli"]
    api["API HTTP<br/>MorpheusProviderPluginApiService"]
    apiother["API HTTP<br/>toute autre classe"]
    mcp["Serveur MCP"]
    core["domain, application,<br/>providers intégrés"]
    host --> spi
    reference --> spi
    testkit --> spi
    cli --> host
    api --> host
    spi -. "refusé" .-> host
    reference -. "refusé" .-> host
    testkit -. "refusé" .-> host
    apiother -. "refusé" .-> sdk
    mcp -. "refusé" .-> sdk
    core -. "refusé, POM compris" .-> sdk
```

Un plugin compile contre le seul SPI ; l'hôte, qui lance le code du plugin, appartient au launcher et à la seule classe
HTTP nommée. Le serveur MCP n'atteint pas le SDK, donc aucun outil servi à un modèle n'atteint l'hôte. Une constante
inlinée ne laisse aucune dépendance : les refus de l'API, de MCP et des plugins ont chacun un jumeau textuel.

### Que publie le SPI à l'auteur d'un plugin ?

Type : classDiagram (UML) · Existant vérifié · Exigences R8, R9.

```mermaid
classDiagram
    direction LR
    class MorpheusProviderPlugin {
        <<interface>>
        +metadata() ProviderPluginMetadata
        +createProvider() SpecificationProvider
        +createContentReader() SpecificationContentReader
    }
    class ProviderPluginMetadata {
        <<record>>
        +pluginId
        +providerId
        +pluginVersion
        +sdkApiVersion
        +minMorpheusVersion
        +maxMorpheusVersion
    }
    class ProviderSdk {
        +API_VERSION$
        +METADATA_PATH$
    }
    class ReferenceProviderPlugin {
        <<plugin de référence>>
    }
    MorpheusProviderPlugin ..> ProviderPluginMetadata : déclare
    ReferenceProviderPlugin ..|> MorpheusProviderPlugin
```

Ces trois types sont `ProviderPluginSpiArchitectureTest.SPI_TYPES`, exacts dans les deux sens. Le plugin rend les ports de
l'application, `SpecificationProvider` et `SpecificationContentReader` : il ne connaît aucun type de l'hôte.

## Écarts et questions ouvertes

- **Le testkit n'est pas jugé (R1).** La spec dit qu'aucune classe sous `com.morpheus.sdk..` ne dépend d'un adaptateur.
  `morpheus-provider-testkit` réside sous `com.morpheus.sdk.provider.testkit` mais n'est pas dans l'ensemble importé ;
  sa frontière est son POM (dépendances actuelles : domaine, application, SDK, JUnit). Aucun test ne lit ce POM pour la
  tenir. Preuve manquante pour le testkit.
- **Pas de rejeu du refus (R1, scénario 1).** Aucun test ne plante une dépendance du SDK vers un store pour constater
  l'échec nommant les deux classes ; la règle est exécutée sur le bytecode réel, et le message `because` porte
  la raison. Preuve par rejeu manquante.
- **Documentation (R3) et Javadoc (R2, scénario 2).** Aucun test ne cherche `provider.sdk` dans `.claude/` ni ne lit le
  Javadoc de la classe ; la tenue repose sur la revue. Preuve manquante.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A dependency from the SDK to a store fails the build | « Que peut atteindre le SDK ? » | archive `2026-10-29-forbid-adapter-dependencies-from-the-provider-sdk` | [`AdapterSiblingArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AdapterSiblingArchitectureTest.java)`#theProviderSdkDependsOnNoAdapter` (ArchUnit) et `#noProviderSdkSourceNamesAnAdapterPackage` (texte) ; rejeu : preuve manquante |
| R1 | The rule judges at least one class | « Comment la suite garde-t-elle ses sujets… » | idem | `AdapterSiblingArchitectureTest#everyPackageTheseRulesNameResolvesToImportedClasses` ; `failOnEmptyShould` prouvé par [`AnEmptyArchitectureRuleFailsTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AnEmptyArchitectureRuleFailsTest.java)`#aRuleThatSelectsNoClassFailsForHavingCheckedNone` |
| R2 | A subject is declared and no rule has it | idem | idem | `AdapterSiblingArchitectureTest#everyDeclaredSubjectIsTheSubjectOfARuleAndNoOther` (comparaison des constantes `SUBJECTS` et `RULES` de la classe) |
| R2 | The documentation of the class does not restate the list | — | idem | revue seule (Javadoc de `AdapterSiblingArchitectureTest`) ; preuve automatique manquante |
| R3 | The misspelled package is gone | — | idem | revue seule : `.claude/rules/architecture-provider-sdk.md` ; preuve automatique manquante |
| R4 | Une dépendance du serveur MCP vers une intégration fait échouer le build | — | `forbid-the-mcp-server-from-reaching-an-integration-or-the-plugin-host` (D1) | `AdapterSiblingArchitectureTest#mcpAdapterDoesNotDependOnTheHttpAdapterTheCliTheIntegrationsOrTheProviderSdk` et `#noMcpSourceNamesAnIntegrationOrSdkPackage` ; violation plantée consignée dans le Javadoc de la classe |
| R4 | La règle juge au moins une classe | — | idem | `AdapterSiblingArchitectureTest#everyPackageTheseRulesNameResolvesToImportedClasses`, `failOnEmptyShould` |
| R5 | Le serveur MCP sans dépendance au SDK | paquets, SPI et hôte | idem (D2) | même règle, passe après `remove-the-unserved-provider-plugin-mcp-tool` |
| R5 | Une classe MCP qui importe la découverte de plugins fait échouer le build | — | idem | même règle ; violation plantée consignée (classe de `morpheus-mcp` référençant `ProviderPluginDiscovery`) |
| R6 | Une nouvelle classe HTTP qui atteint le SDK | paquets, SPI et hôte | idem (D3, option B) | `AdapterSiblingArchitectureTest#aClassOfTheHttpAdapterNotNamedDoesNotDependOnTheProviderSdk`, `#noHttpAdapterSourceNamesTheProviderSdkOutsideTheNamedClasses` |
| R6 | Une classe nommée qui n'atteint plus le SDK | — | idem | `AdapterSiblingArchitectureTest#everyNamedClassOfTheHttpAdapterStillDependsOnTheProviderSdk` |
| R7 | Le launcher porte le SDK et pas le plugin de référence | — | `state-that-the-launcher-carries-the-provider-sdk` (D2) | `ProviderPluginPlatformContractTest#theModulesThatCompileAgainstTheProviderSdkAreExactlyTheNamedOnes`, `#referenceProviderIsNotEmbeddedAndExecutableSurfacesAreFailClosed` |
| R7 | Un module ajoute le SDK sans être nommé | paquets, SPI et hôte | idem | `#aModuleThatAddsTheProviderSdkWithoutBeingNamedIsRefusedByName` ; violation plantée sur `morpheus-store-sqlite/pom.xml` constatée puis retirée |
| R7 | Un module nommé ne déclare plus le SDK | — | idem | `#aNamedModuleThatNoLongerDeclaresTheProviderSdkIsRefusedByName` |
| R7 | Un provider intégré nommé est refusé | — | idem | `#aBuiltInProviderNamedAsAConsumerIsRefused` |
| R8 | Le SPI ne porte que les types d'un plugin | classes du SPI | `separate-the-provider-plugin-spi-from-the-plugin-host` (D1, D2) | `ProviderPluginSpiArchitectureTest#theSpiDeclaresExactlyTheTypesAPluginImplementsOrReads`, `#theSpiSourcesDeclareExactlyTheTypesTheSpiNames` |
| R8 | Un type hôte ajouté au SPI fait échouer le build | — | idem | mêmes méthodes ; violation plantée `ProviderPluginServiceView` dans le paquet du SPI, retirée |
| R8 | Le SPI ne dépend pas de l'hôte | paquets, SPI et hôte | idem | `#theSpiDependsOnNoTypeOfThePluginHost` |
| R9 | Le plugin de référence compile contre le seul SPI | paquets, SPI et hôte | idem (D4) | `#noPluginDependsOnTheHost`, `#noPluginSourceNamesThePluginHost` |
| R9 | Un plugin qui appelle le service du probe fait échouer le build | — | idem | mêmes méthodes ; violation plantée dans `ReferenceProviderPlugin`, retirée |

## Sources

- ADR : [SEC-0173](../../architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) (SDK publié, plugins
  hors processus).
- Règles du dépôt : `.claude/rules/architecture-provider-sdk.md`, section « `com.morpheus.sdk..` (le SDK provider) ne
  dépend d'aucun adaptateur », et `.claude/rules/architecture.md`, section « `domain` et `application` ignorent le SDK plugin ».
- Pages liées : [`../PROVIDER_SDK.md`](../PROVIDER_SDK.md), [`module-package-correspondence.md`](module-package-correspondence.md).
