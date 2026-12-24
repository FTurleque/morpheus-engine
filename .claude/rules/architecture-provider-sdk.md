---
paths:
  - "morpheus-provider-sdk/**"
  - "morpheus-provider-reference/**"
  - "morpheus-provider-testkit/**"
  - "**/*ProviderPlugin*.java"
---

# Règles — SDK provider et hôte de plugins

Complète `architecture.md` et la section « Plugins providers » de `security.md`.

## `com.morpheus.sdk..` (le SDK provider) ne dépend d'**aucun** adaptateur
Interdits depuis `morpheus-provider-sdk` : `store..`, `provider..` (plugin de référence compris), `integration..`,
`transport..`, `mcp..`, `api..`, `cli..`. Le SDK est publié aux auteurs de plugins et ne dépend que du domaine, de l'application et du
JDK (ADR-0173). La règle de bytecode a un jumeau textuel : une constante de compilation d'un adaptateur ne laisserait
aucune dépendance. `morpheus-provider-testkit` partage le paquet mais n'est pas dans l'ensemble importé : sa frontière
est son POM. Les familles que `AdapterSiblingArchitectureTest` juge sont déclarées dans `SUBJECTS` et comparées à ses
règles.
> `AdapterSiblingArchitectureTest#theProviderSdkDependsOnNoAdapter`, `#noProviderSdkSourceNamesAnAdapterPackage`, `#everyDeclaredSubjectIsTheSubjectOfARuleAndNoOther`

## Le SDK publie un SPI de trois types, l'hôte de plugins est un paquet à part
`com.morpheus.sdk.provider` ne déclare que `MorpheusProviderPlugin`, `ProviderPluginMetadata` et `ProviderSdk`
(`ProviderPluginSpiArchitectureTest.SPI_TYPES`, table de faits exacte). Découverte, activation, probe, worker, service et
vues sont dans `com.morpheus.sdk.provider.host` (ADR-0173) : le SPI n'en dépend pas, et ni `morpheus-provider-reference` ni
`morpheus-provider-testkit` n'en dépendent ni ne le nomment. Le contrôle de code mort juge l'hôte et dispense le seul SPI.
> `theSpiDeclaresExactlyTheTypesAPluginImplementsOrReads`, `noPluginDependsOnTheHost`, `noPluginSourceNamesThePluginHost`, `ofTheSdkModuleOnlyThePluginHostIsJudged`

## Les modules qui compilent contre le SDK sont une liste exacte
Le launcher (`morpheus-cli`) porte le SDK : il exécute la découverte, le probe et le worker (ADR-0173
§1). Les POM qui le déclarent en compilation sont exactement `MODULES_COMPILING_AGAINST_THE_SDK` de
`ProviderPluginPlatformContractTest` ; `domain`, `application` et les providers intégrés n'y sont jamais, et aucun module
n'embarque `morpheus-provider-reference`.
> `ProviderPluginPlatformContractTest#theModulesThatCompileAgainstTheProviderSdkAreExactlyTheNamedOnes`
