# Technologies que la CLI peut toucher (`cli-technology-boundary`)

Spec de référence : `openspec/specs/cli-technology-boundary/spec.md`, issue du changement archivé
`confine-the-technology-families-the-cli-uses` (delta : `openspec/changes/archive/2026-11-06-confine-the-technology-families-the-cli-uses/specs/cli-technology-boundary/spec.md`)
· Relevé du 2026-11-06 sur `8c038add`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

`morpheus-cli` câble le processus et porte le transport qu'ARCH-0150 a sorti du cœur applicatif : la lecture du
manifeste de mise à jour. Un module de transport a vocation à porter des technologies ; ce qui compte est qu'une
dépendance technique n'y entre pas sans être écrite. Le gate de la CLI donne à chaque famille du vocabulaire partagé un
régime, et tient exactement les classes qui atteignent une famille confinée.

- **Acteurs** : auteur d'une classe de `morpheus-cli` qui ajoute une dépendance technique ; relecteur.
- **Inclus** : les classes de production de `com.morpheus.cli` ; la déclaration partagée des familles
  (`TechnologyFamily`, tests d'architecture).
- **Exclus** : `morpheus-api`, qui a son propre gate de familles
  ([`api-technology-boundary.md`](api-technology-boundary.md)) ; `morpheus-mcp`, les providers, les stores, les intégrations ; les
  familles de l'application ([`application-technology-boundary.md`](application-technology-boundary.md)) ; la réflexion
  hors de l'application ([`reflection-boundary.md`](reflection-boundary.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Chaque famille technologique DOIT avoir un régime déclaré pour la CLI | refusée, confinée, libre ou tenue par un autre gate, avec sa raison | `[EXIGENCE]` |
| R2 | Une famille refusée DOIT l'être dans tout `com.morpheus.cli` | aucune classe de la CLI ne l'atteint, aucune liste ne l'admet | `[EXIGENCE]` |
| R3 | Une famille confinée DOIT n'être atteinte que par les classes que le gate de la CLI nomme pour elle | une classe non nommée qui l'atteint fait échouer le build | `[EXIGENCE]` |
| R4 | Une classe nommée pour une famille confinée DOIT encore l'atteindre | la liste égale l'ensemble mesuré sur le bytecode | `[EXIGENCE]` |
| R5 | Les listes de classes du gate de la CLI DOIVENT être des tables de faits déclarées | déclarée dans `ProductionClassListsArchitectureTest`, chaque entrée avec sa raison | `[EXIGENCE]` |

## Comportement détaillé

### Les régimes (R1)

`[EXISTANT VÉRIFIÉ]` `CliTechnologyBoundaryArchitectureTest.REGIMES` donne un régime et une raison à chaque famille de
`TechnologyFamily.VOCABULARY` ; `everyFamilyOfTheVocabularyHasARegimeInTheCli` refuse une famille sans régime et une
famille confinée sans liste. Le gate de l'application porte la même exhaustivité
(`ApplicationTechnologyBoundaryArchitectureTest#everyFamilyOfTheVocabularyHasARegimeInTheApplication`).

| Régime | Familles | Raison |
|---|---|---|
| refusée | SQL, bibliothèque JSON, exécution de processus | la persistance passe par le runtime d'opération SQLite (ARCH-0162) ; le JSON imprimé vient de l'application ; les pairs MCP sont lancés par les intégrations |
| confinée | réseau sortant, fils d'exécution, accès fichier, environnement du processus, flux standard | le transport de la découverte de mise à jour et le câblage du processus |
| libre | horloge murale | la CLI est la racine de composition qui donne son heure à une commande ; que l'application reçoive une `java.time.Clock` est tenu par le gate de l'application |
| tenue ailleurs | réflexion et chargement de classes | `ReflectionAndClassLoadingBoundaryArchitectureTest`, sur tout le produit |

### Familles refusées et confinées (R2, R3, R4)

`[EXISTANT VÉRIFIÉ]` Les règles sont celles du gate de l'application, sur le bytecode importé de `com.morpheus.cli` :
`aFamilyTheCliRefusesIsReachedByNoClassOfTheCli` (`never(reach)` par famille refusée),
`aConfinedFamilyIsReachedOnlyByTheClassesOfTheCliNamedForIt` (même règle sur les classes non nommées) et
`everyClassNamedForAConfinedFamilyStillReachesIt` (égalité des ensembles nommés et mesurés). Une classe imbriquée est
rapportée à sa classe de premier niveau. `archRule.failOnEmptyShould` fait échouer une règle qui ne retient aucune
classe.

Les classes nommées et leurs raisons sont celles de `CliTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES` ; cette
page ne les recopie pas. Deux cas y sont nommés plutôt que traités en vocabulaire, pour garder la définition de la
famille fichier de l'application : l'ouverture de la sortie standard par son descripteur
(`new FileOutputStream(FileDescriptor.out)`) et la lecture de `File.pathSeparator`.

### Déclaration partagée des familles

`[EXISTANT VÉRIFIÉ]` `TechnologyFamily` (record du paquet `com.morpheus.architecture` des tests) définit chaque famille
une fois — types atteints, appels, champs de `System` lus — et les deux gates la lisent. Une famille ajoutée au
vocabulaire fait échouer les deux tant qu'elle n'a pas de régime dans chacun.

### Tables de faits (R5)

`[DÉCISION]` La liste du gate est une table de faits (`ProductionClassListsArchitectureTest.KINDS`) : ces classes
atteignent cette famille dans un module de transport qui a vocation à la porter, et aucun ADR n'attend qu'elle
rétrécisse. Aucune clé n'est ajoutée à [`config/debt-counter-ratchets.properties`](../../../config/debt-counter-ratchets.properties).
Une table de faits peut grandir, mais pas en silence : l'exactitude dans les deux sens oblige à écrire le nom et sa
raison dans le test.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Classes | classDiagram (UML) | Qui déclare les familles, et qui les juge ? | Gates et preuves | R1, R5 | [ci-dessous](#qui-déclare-les-familles-et-qui-les-juge-) |
| Activité | flowchart (activité, adaptation UML) | Par quel régime une classe de la CLI passe-t-elle ? | Gates et preuves | R2, R3 | [ci-dessous](#par-quel-régime-une-classe-de-la-cli-passe-t-elle-) |
| Composants | flowchart (composants, adaptation UML) | Quelles classes de la CLI atteignent une famille confinée ? | CLI et câblage | R3, R4 | [ci-dessous](#quelles-classes-de-la-cli-atteignent-une-famille-confinée-) |

Non applicables : séquence (les règles se jugent au build) ; états (aucun cycle de vie) ; persistance (aucune table) ; paquets (la règle
nomme des classes ; leurs paquets figurent dans les composants) ; cas d'utilisation, déploiement et contexte (aucun acteur ni
système externe propre à la règle).

### Qui déclare les familles, et qui les juge ?

Type : classDiagram (UML).
Existant vérifié. Diagramme de classes UML des classes de test. Exigences : R1, R5.

```mermaid
classDiagram
    direction LR
    class TechnologyFamily {
        <<record>>
        name
        types
        calls
        systemFields
        VOCABULARY
        reach()
    }
    class ApplicationTechnologyBoundaryArchitectureTest {
        UNUSED_FAMILIES
        CONFINED_FAMILIES
        REFLECTION_AND_LOADING
    }
    class CliTechnologyBoundaryArchitectureTest {
        REGIMES
        CONFINED_FAMILIES
    }
    class ProductionClassListsArchitectureTest {
        KINDS
    }
    ApplicationTechnologyBoundaryArchitectureTest --> TechnologyFamily : lit
    CliTechnologyBoundaryArchitectureTest --> TechnologyFamily : lit
    ProductionClassListsArchitectureTest ..> CliTechnologyBoundaryArchitectureTest : déclare table de faits
    ProductionClassListsArchitectureTest ..> ApplicationTechnologyBoundaryArchitectureTest : déclare compteurs de dette
```

### Par quel régime une classe de la CLI passe-t-elle ?

Type : flowchart (activité, adaptation UML).
Existant vérifié. Organigramme (pas UML). Exigences : R2, R3.

```mermaid
flowchart TD
    cls["Classe de com.morpheus.cli"]
    fam{"Régime de la famille atteinte"}
    refused["Échec : nomme la classe et la famille<br/>(aFamilyTheCliRefuses…)"]
    named{"Classe nommée pour<br/>cette famille ?"}
    ok["Accepté"]
    unnamed["Échec : classe non nommée<br/>(aConfinedFamilyIsReachedOnlyBy…)"]
    free["Non jugé ici<br/>(libre ou tenue par un autre gate)"]
    cls --> fam
    fam -- refusée --> refused
    fam -- confinée --> named
    fam -- libre, tenue ailleurs --> free
    named -- oui --> ok
    named -- non --> unnamed
```

### Quelles classes de la CLI atteignent une famille confinée ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R3, R4.

```mermaid
flowchart LR
    subgraph wiring["com.morpheus.cli"]
        main["MorpheusMain"]
        cli["MorpheusCli"]
    end
    subgraph launch["com.morpheus.cli.launch"]
        remote["RemoteApiLaunchOptions"]
    end
    subgraph command["com.morpheus.cli.command"]
        fetcher["UpdateManifestFetcher"]
        workspace["ProjectWorkspace"]
        others["toute autre commande"]
    end
    env["environnement du processus"]
    streams["flux standard"]
    files["accès fichier"]
    net["réseau sortant"]
    threads["fils d'exécution"]
    main --> env
    main --> streams
    main --> files
    cli --> env
    cli --> files
    remote --> files
    workspace --> files
    fetcher --> files
    fetcher --> net
    fetcher --> threads
    others -. "refusé" .-> files
```

Les arêtes pleines sont `CliTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES`, exactes dans les deux sens. Le câblage
lit l'environnement et tient les flux, puis remet des valeurs aux commandes. La seule commande qui ouvre une connexion ou
démarre un fil lit le manifeste de mise à jour, derrière le port décrit par
[`application-infrastructure-ports.md`](application-infrastructure-ports.md). L'arête refusée vaut pour chaque famille.

## Écarts et questions ouvertes

- `[DÉCISION]` Les listes de la CLI sont des tables de faits : elles disent quelles classes atteignent chaque famille
  et ne promettent pas de rétrécir, sans ADR qui les nomme. Décidé par le mainteneur le 6 novembre 2026.
- `morpheus-api` a son gate de familles, sur la même déclaration partagée :
  [`api-technology-boundary.md`](api-technology-boundary.md).
- **« sans ADR qui les nomme » ne décrit plus le code (R5).** `ProductionClassListsArchitectureTest.KINDS` déclare la liste
  `tableOfFactsUnder("ARCH-0165")`, et [ARCH-0165](../../architecture/adr/ARCH-0165-une-technologie-sortie-du-coeur-entre-dans-un-module-de-transport-qui-tient-sa-propre-table.md),
  décision 3, la nomme par `CliTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES`. Les deux exigences de R5 restent tenues : la liste est une
  table de faits et n'a aucune clé de cliquet.
- **Raison inexacte dans le gate (R5).** Pour la famille « fils d'exécution », `CONFINED_FAMILIES` dit que
  `UpdateManifestFetcher` borne la lecture « of a local manifest ». Le code n'ouvre un fil que dans
  `readBodyWithDeadline`, appelée par `readHttps` : c'est le corps d'un manifeste `https:` qui est borné, et `readFile` lit
  sans échéance. Aucun test ne compare une raison au code.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Une famille ajoutée au vocabulaire | diagramme de classes | `confine-the-technology-families-the-cli-uses` | [`CliTechnologyBoundaryArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CliTechnologyBoundaryArchitectureTest.java)`#everyFamilyOfTheVocabularyHasARegimeInTheCli` |
| R1 | Le régime de chaque famille aujourd'hui | tableau des régimes | idem | `CliTechnologyBoundaryArchitectureTest.REGIMES` (lecture) |
| R2 | Une commande acquiert une dépendance SQL | organigramme | idem | `CliTechnologyBoundaryArchitectureTest#aFamilyTheCliRefusesIsReachedByNoClassOfTheCli` (ArchUnit) |
| R2 | Une commande écrit son JSON avec Jackson | organigramme | idem | idem, famille « JSON library » |
| R3 | Une seconde classe ouvre une connexion | organigramme | idem | `CliTechnologyBoundaryArchitectureTest#aConfinedFamilyIsReachedOnlyByTheClassesOfTheCliNamedForIt` (ArchUnit) |
| R3 | Une commande démarre ses propres fils | organigramme | idem | idem, famille « threads » |
| R3 | Une commande écrit sur la sortie standard du processus | organigramme | idem | idem, famille « standard streams » |
| R4 | La lecture du manifeste quitte la CLI | composants | idem | `CliTechnologyBoundaryArchitectureTest#everyClassNamedForAConfinedFamilyStillReachesIt` |
| R4 | La règle a quelque chose à juger | — | idem | `archRule.failOnEmptyShould`, prouvé par [`AnEmptyArchitectureRuleFailsTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AnEmptyArchitectureRuleFailsTest.java) |
| R5 | Une liste de la CLI non déclarée | diagramme de classes | idem | [`ProductionClassListsArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProductionClassListsArchitectureTest.java)`#everyListOfProductionClassesIsADebtCounterOrATableOfFacts` |
| R5 | Aucun cliquet de dette n'est créé | — | idem | `ProductionClassListsArchitectureTest#everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows` (aucune clé pour une table de faits) |

## Sources

- ADR : [ARCH-0150](../../architecture/adr/ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) (décision 1 : le
  transport de la découverte de mise à jour dans `morpheus-cli`) ; [ARCH-0162](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md).
- Règles du dépôt : `.claude/rules/architecture-cli-mcp.md`, section « Familles technologiques de la CLI (ADR-0150) ».
- Pages liées : [`application-technology-boundary.md`](application-technology-boundary.md),
  [`reflection-boundary.md`](reflection-boundary.md).
