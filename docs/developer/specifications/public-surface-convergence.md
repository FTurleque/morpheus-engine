# Convergence des surfaces publiques (`public-surface-convergence`)

Spec de référence : [`openspec/specs/public-surface-convergence/spec.md`](../../../openspec/specs/public-surface-convergence/spec.md)
· Relevé du 2026-11-03 sur `ef006fb7`.
· Vues relevées le 2026-12-24 sur `9edf499a`.
· R7 et ses deux vues relevées le 2026-12-29.

## Objet et périmètre

Toute route HTTP servie, toute commande CLI servie et toute capacité déclarée concordent entre le code, le manifeste
de convergence et la documentation, ou en sont explicitement exclues avec une raison écrite. Une surface ajoutée d'un
seul côté fait échouer le build.

- **Acteurs** : mainteneur qui ajoute ou retire une surface ; client qui lit l'OpenAPI ou l'aide de la CLI.
- **Inclus** : colonne `http` du manifeste ↔ table des routes ↔ OpenAPI ; colonne `cli` ↔ chemins de commande
  déclarés ↔ aide embarquée.
- **Exclus** : le contenu des réponses (voir [`public-payload-convergence`](public-payload-convergence.md)) ; la colonne `mcp`, tenue par
  `PublicSurfaceManifestCoversEveryServedToolTest` (outils servis) sans exigence dans la spec archivée, hors les outils
  de plugin provider (R6) et de recherche de mise à jour (R7).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Served HTTP routes are documented | toute route servie figure dans un OpenAPI | `[EXIGENCE]` — écart sur les exclusions |
| R2 | Manifest, OpenAPI and code agree in both directions | la colonne `http` ne nomme que des routes servies et documentées ; une route documentée non servie échoue | `[EXIGENCE]` |
| R3 | The CLI SHALL serve exactly the command paths it declares | une déclaration unique ; chemin non déclaré refusé ; chemin déclaré routé | `[EXIGENCE]` |
| R4 | The `cli` column of the manifest and the served commands SHALL agree in both directions | chaque cellule nomme un chemin déclaré ; chaque chemin est nommé une fois ou exclu avec raison | `[EXIGENCE]` |
| R5 | The embedded help SHALL document every declared command path | chaque chemin déclaré apparaît dans une ligne d'usage de l'aide | `[EXIGENCE]` |
| R6 | Le module MCP NE DOIT déclarer aucun outil de plugin provider | aucune source de `morpheus-mcp` ne nomme `discover_provider_plugins` ni `probe_provider_plugin`, câblée ou non | `[EXIGENCE]` |
| R7 | Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | aucune source de `morpheus-mcp` ne nomme `check_product_update` (un autre nom ne serait pas vu) ; la ligne `product.update-discovery` porte `EXPLICITLY_NOT_EXPOSED` en colonne `mcp` ; `update-check` et `get_product_info` restent servis | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Sources comparées** : `MorpheusHttpRouteTable.declaredRoutes()` (`morpheus-api/.../transport/`, préfixe
  `/api/v1`, qui calcule aussi l'en-tête `Allow` local et alimente la politique distante) ;
  [`contracts/public-surfaces.tsv`](../../../contracts/public-surfaces.tsv) (colonnes `capability`, `intent`, `cli`,
  `mcp`, `http`, `notes`) ; tous les `docs/developer/reference/openapi/*.yaml` ;
  `CliCommandPaths.paths()` (`morpheus-cli/.../cli/`) ; l'aide embarquée.
- **Paramètres de chemin** : comparés par position (`{id}`, `{viewId}`, `{savedViewId}` deviennent le même segment).
- **Exclusions HTTP** (`PublicHttpRouteConvergenceTest`) : `REMOTE_ONLY` (routes servies par la seule façade
  distante, que le serveur local doit refuser par 404) et `NOT_IN_MANIFEST` (sondes d'exploitation sans ligne au
  manifeste, chacune avec sa raison). Lire les listes dans le test, pas ici.
- **Exclusions CLI** (`PublicSurfaceManifestCoversEveryServedCliCommandTest.EXCLUSIONS`) : chemins servis sans ligne
  au manifeste, chacun avec sa raison. Une cellule est comparée sur les mots qui précèdent sa première option
  (`server restore --confirm` → `server restore`). Un sentinelle (`EXPLICITLY_*`) ne nomme aucune commande.
- **Refus d'un chemin non déclaré** : `unknown command: <mots>`, code de sortie `USAGE` (2), avant toute sous-commande.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles sources sont comparées entre elles, et par quel test ? | API HTTP locale et distante, CLI et câblage, Gates et preuves | R1, R2, R3, R4, R5 | [ci-dessous](#quelles-sources-sont-comparées-entre-elles-et-par-quel-test-) |
| Activité | flowchart (activité, adaptation UML) | Que décide le contrôle de la colonne `cli` pour une ligne et pour un chemin ? | Gates et preuves, CLI et câblage | R4 | [ci-dessous](#que-décide-le-contrôle-de-la-colonne-cli-pour-une-ligne-et-pour-un-chemin-) |
| Activité | flowchart (activité, adaptation UML) | Comment le build voit-il un outil de plugin que le serveur MCP ne sert pas ? | Gates et preuves, Serveur MCP | R6 | [ci-dessous](#comment-le-build-voit-il-un-outil-de-plugin-que-le-serveur-mcp-ne-sert-pas-) |
| Composants | flowchart (composants, adaptation UML) | Que perd le catalogue MCP, et qui garde la recherche de mise à jour ? | Serveur MCP, CLI et câblage, Gates et preuves | R7 | [ci-dessous](#que-perd-le-catalogue-mcp-et-qui-garde-la-recherche-de-mise-à-jour-) |
| Séquence | sequenceDiagram (UML) | Que reçoit un client qui appelle encore l'ancien nom ? | Serveur MCP | R7 | [ci-dessous](#que-reçoit-un-client-qui-appelle-encore-lancien-nom-) |
| Séquence | sequenceDiagram (UML) | Comment une invocation est-elle lue, et par où passe un refus ? | CLI et câblage | R3 | [`cli-argument-base`](cli-argument-base.md#comment-une-invocation-est-elle-lue-et-par-où-passe-un-refus-) |

Non applicables : classes (deux tables déclaratives, sans type du domaine) ; états et persistance (le manifeste est un fichier lu,
aucun état ne change) ; paquets (aucune frontière de module) ; cas d'utilisation, déploiement et contexte (aucun acteur ni nœud nouveau).

### Quelles sources sont comparées entre elles, et par quel test ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2, R3, R4, R5.

Une arête à deux pointes est une comparaison dans les deux sens.

```mermaid
flowchart LR
    subgraph http["HTTP"]
        T["MorpheusHttpRouteTable<br/>routes servies"]
        O["OpenAPI<br/>docs/developer/reference/openapi/*.yaml"]
    end
    subgraph cli["CLI"]
        C["CliCommandPaths<br/>chemins déclarés"]
        H["aide embarquée"]
    end
    MF[("contracts/public-surfaces.tsv")]
    T <-->|"PublicHttpRouteConvergenceTest"| O
    T <-->|"colonne http"| MF
    O <-->|"colonne http"| MF
    C <-->|"PublicSurfaceManifestCovers…CliCommandTest<br/>colonne cli"| MF
    C -->|"CliCommandPathsTest"| H
    H -->|"MorpheusHelpInvocationsParseTest"| C
```

R1 et R2 tiennent la partie HTTP, R3, R4 et R5 la partie CLI. La table des routes est une source, pas le
serveur : une route qu'un serveur servirait sans l'inscrire dans la table échapperait à ces comparaisons ; la façade
distante la refuse (404), le serveur local non.

### Que décide le contrôle de la colonne `cli` pour une ligne et pour un chemin ?

Type : activité (organigramme, adaptation UML) · Existant vérifié
(`PublicSurfaceManifestCoversEveryServedCliCommandTest`) · Exigence R4.

```mermaid
flowchart TD
    L["chaque ligne du manifeste"] --> A{"cellule cli"}
    A -- vide --> X1["refus : ligne nommée"]
    A -- "sentinelle du vocabulaire" --> S["ne nomme aucune commande"]
    A -- "sentinelle inventée" --> X1
    A -- commande --> B{"mots avant la première option :<br/>chemin déclaré ?"}
    B -- non --> X2["refus : ligne et commande"]
    B -- oui --> N["chemin nommé par la ligne"]
    P["chaque chemin déclaré"] --> C{"lignes qui le nomment ?"}
    C -- une --> OK["admis"]
    C -- plusieurs --> X3["refus : toutes les lignes"]
    C -- aucune --> D{"exclusion avec raison ?"}
    D -- oui --> OK
    D -- non --> X4["refus : chemin nommé"]
    N --> C
    S --> C
```

Un sentinelle ne nomme rien : une commande servie derrière lui tombe dans la branche « aucune ». Le test refuse aussi une
exclusion qui ne dispense de rien, et une lecture vide de l'une des deux sources.

### Comment le build voit-il un outil de plugin que le serveur MCP ne sert pas ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`McpDeclaresNoProviderPluginToolTest`,
`PublicSurfaceManifestCoversEveryServedToolTest`) · Exigence R6.

```mermaid
flowchart TD
    A["sources principales de morpheus-mcp"] --> B{"au moins une source lue ?"}
    B -- non --> X0["échec : lecture vide"]
    B -- oui --> C{"un nom d'outil de plugin<br/>est écrit dans une source ?"}
    C -- oui --> X1["échec : source et outil nommés"]
    C -- non --> OK["aucun outil déclaré, câblé ou non"]
    S["outils servis par le câblage par défaut"] --> D{"un outil sans ligne<br/>au manifeste ?"}
    D -- oui --> X2["échec : outil nommé"]
    D -- non --> OK2["colonne mcp vraie"]
```

Le second contrôle ne voit que les outils servis. Le premier lit les sources : il voit aussi une déclaration derrière un
constructeur que rien n'appelle. Les deux noms refusés sont `discover_provider_plugins` et `probe_provider_plugin`.

### Que perd le catalogue MCP, et qui garde la recherche de mise à jour ?

Type : composants (organigramme, adaptation UML) · Existant vérifié (`McpDeclaresNoUpdateDiscoveryToolTest`) · Exigence R7.

```mermaid
flowchart LR
    subgraph mcp["Serveur MCP"]
        outils["MorpheusProductMcpTools"]
        info["get_product_info"]
        retire["check_product_update (retiré)"]
    end
    subgraph cli["CLI et câblage"]
        commande["update-check --manifest"]
    end
    subgraph gates["Gates et preuves"]
        manifeste["public-surfaces.tsv"]
        gate["McpDeclaresNoUpdateDiscoveryToolTest"]
    end
    outils --> info
    outils -.->|"ne sert plus"| retire
    manifeste -->|"product.update-discovery, colonne cli"| commande
    gate -->|"refuse le nom dans les sources"| outils
    gate -->|"exige EXPLICITLY_NOT_EXPOSED en colonne mcp"| manifeste
```

La capacité garde un seul point d'entrée, la commande : elle ouvre l'URI du manifeste qu'on lui donne, ce qu'un serveur ne fait
pas à la demande d'un modèle.

### Que reçoit un client qui appelle encore l'ancien nom ?

Type : séquence (UML) · Existant vérifié (`MorpheusMcpToolProfileStdioIntegrationTest`) · Exigence R7.

```mermaid
sequenceDiagram
    autonumber
    actor C as Client MCP
    participant S as MorpheusMcpServer
    C->>S: tools/list
    S-->>C: catalogue du profil, sans check_product_update
    alt outil servi
        C->>S: tools/call get_product_info
        S-->>C: identité du produit
    else ancien nom
        C->>S: tools/call check_product_update
        S-->>C: erreur du SDK, Tool not found, avec le nom
        Note over C,S: la session reste ouverte
    end
```

Le refus vient du SDK : aucun code de MORPHEUS ne garde l'ancien nom.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Écart avec R1.** La spec admet qu'une route servie soit exclue de l'OpenAPI « with a reason » ;
  le test n'a aucune exclusion de ce côté (`everyServedRouteIsDocumentedInOpenApi`). `NOT_IN_MANIFEST` dispense du
  manifeste, `REMOTE_ONLY` de la distribution locale. Le code est plus strict que la spec. `[QUESTION]` Retirer la
  clause de la spec ?
- `[EXISTANT VÉRIFIÉ]` R1 parle des routes « registered by the local or remote server » ; la preuve lit la table des
  routes. `theLocalServerDispatchesEveryRouteTheTableLists` démarre un vrai serveur local pour l'aller, pas pour le
  retour.
- `[EXISTANT VÉRIFIÉ]` Les refus HTTP nomment la capacité, pas le numéro de ligne du manifeste annoncé par le scénario
  « A manifest route that nothing serves » ; le test CLI, lui, nomme la ligne.
- `[EXISTANT VÉRIFIÉ]` Comportements testés absents de la spec : le 405 et son en-tête `Allow` exact, la distribution
  locale de chaque route de la table, le classement d'un chemin non routé, le refus d'une cellule vide ou d'un
  sentinelle inventé, la colonne `mcp`.
- `[EXISTANT VÉRIFIÉ]` Deux scénarios sont rédigés au passé : « on the corrected manifest », « as before this change ».
- La javadoc de `PublicSurfaceManifestCoversEveryServedCliCommandTest` cite `CliCommandPathsAreRoutedTest`, qui
  n'existe pas : le test réel est `CliCommandPathsTest`.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The provider-plugin discovery route | organigramme | archive `2026-10-09-close-public-surface-convergence-gaps` | **générique** : [`PublicHttpRouteConvergenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/api/PublicHttpRouteConvergenceTest.java)`#everyServedRouteIsDocumentedInOpenApi` |
| R1 | An undocumented route is refused | idem | idem | même méthode |
| R2 | A manifest route that nothing serves | idem | idem | `PublicHttpRouteConvergenceTest#everyManifestRouteIsServedAndDocumented`, `#everyDocumentedRouteIsServed` |
| R2 | Path parameter names differ | idem | idem | **implicite** : normalisation exercée par toutes les comparaisons, sans test dédié |
| R3 | A declared path is routed | idem | archive `2026-10-21-compare-the-cli-with-the-convergence-manifest` | [`CliCommandPathsTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandPathsTest.java)`#everyDeclaredPathIsRoutedToABehaviour` |
| R3 | An undeclared path is refused before any sub-command is asked | idem | idem | `CliCommandPathsTest#anUndeclaredPathIsRefusedAsAnUnknownCommandWhateverItsFamily`, `#anUnknownFirstWordAndAnUnknownOptionAreRefusedAsUnknownCommands` |
| R3 | A branch added without a declaration is not reachable | idem | idem | **partielle** : mêmes tests, simulés par un mot non déclaré |
| R3 | A declared path that nothing routes is refused by the build | idem | idem | `CliCommandPathsTest#everyDeclaredPathIsRoutedToABehaviour` ; `CliCommandDispatchIsExhaustiveTest#everyDeclaredPathIsClaimedByExactlyOneClassOfTheDispatch` |
| R4 | A manifest cell that names no served command | idem | idem | [`PublicSurfaceManifestCoversEveryServedCliCommandTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/PublicSurfaceManifestCoversEveryServedCliCommandTest.java)`#aCellThatNamesNoServedCommandIsNamedWithItsLine`, `#everyServedCommandIsInTheManifestAndEveryNamedCommandIsServed` |
| R4 | A served command without a row | idem | idem | même classe : `#aServedCommandWithoutARowIsNamed` |
| R4 | A sentinel does not hide a served command | idem | idem | même classe : `#aSentinelNamesNothingAndSoDoesNotHideAServedCommand` |
| R4 | The portfolio reads are declared as served | — | idem | **indirecte** : le gate réel passe sur les lignes `portfolio.list`, `portfolio.members`, `portfolio.conflicts` |
| R4 | A command named twice is refused | activité (R4) | idem | même classe : `#aCommandNamedTwiceIsRefusedWithBothLines` |
| R4 | A cell that carries an option is compared on its path | activité (R4) | idem | même classe : `#aCellThatCarriesAnOptionIsComparedOnItsPath` |
| R4 | An exclusion that excuses nothing is refused | activité (R4) | idem | même classe : `#anExclusionThatExcusesNothingIsRefused` |
| R4 | An empty read is a failure | activité (R4) | idem | même classe : `#anEmptyReadIsAFailureNotAPass`, `#theGuardReadSomethingOnBothSides` |
| R5 | A served action missing from the help | organigramme | idem | `CliCommandPathsTest#everyDeclaredPathIsInAUsageLineOfTheEmbeddedHelp`, `#aPathTheHelpDoesNotDocumentIsFoundMissing` |
| R5 | The help and the parser still agree the other way | organigramme | idem | [`MorpheusHelpInvocationsParseTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusHelpInvocationsParseTest.java)`#everyDocumentedInvocationIsAcceptedByItsParser` |
| R6 | Le serveur MCP ne sert aucun outil de plugin | activité (R6) | archive `2026-12-23-remove-the-unserved-provider-plugin-mcp-tool` | [`MorpheusMcpServesNoProviderPluginToolTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusMcpServesNoProviderPluginToolTest.java) (câblage par défaut) ; [`PublicSurfaceManifestCoversEveryServedToolTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/PublicSurfaceManifestCoversEveryServedToolTest.java) |
| R6 | Un outil de plugin déclaré mais non servi fait échouer le build | activité (R6) | idem | [`McpDeclaresNoProviderPluginToolTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/McpDeclaresNoProviderPluginToolTest.java)`#noMainSourceOfTheMcpModuleDeclaresAProviderPluginTool`, `#aToolDeclaredBehindAnUnwiredConstructorIsNamedWithItsSource` ; violation plantée : la classe retirée l'a fait échouer (rouge avant le retrait) |
| R6 | Le contrôle voit les sources du module | activité (R6) | idem | `McpDeclaresNoProviderPluginToolTest#theScanReadsTheMainSourcesOfTheMcpModule` |
| R7 | Le catalogue ne propose plus la recherche de mise à jour | composants (R7) | `2026-12-29-remove-the-update-stub-from-the-mcp-catalogue` | [`MorpheusProductMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusProductMcpToolsTest.java)`#noProfileServesAnUpdateDiscoveryTool` ; relevé `catalogue.txt` de `McpToolTranscriptTest` |
| R7 | Un client appelle encore l'ancien nom | séquence (R7) | idem | [`MorpheusMcpToolProfileStdioIntegrationTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusMcpToolProfileStdioIntegrationTest.java)`#aClientThatStillCallsTheRetiredUpdateToolIsToldItIsUnknownAndKeepsItsSession` |
| R7 | La commande de la CLI reste servie | composants (R7) | idem | [`MorpheusProductCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/MorpheusProductCliTest.java)`#updateCheckIsExplicitAndDoesNotApplyAnything` (manifeste local) |
| R7 | Un outil redéclaré fait échouer le build | composants (R7) | idem | [`McpDeclaresNoUpdateDiscoveryToolTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/McpDeclaresNoUpdateDiscoveryToolTest.java)`#noMainSourceOfTheMcpModuleDeclaresAnUpdateDiscoveryTool`, `#aToolDeclaredBehindAnUnwiredConstructorIsNamedWithItsSource`, `#theManifestDeclaresTheAbsenceAndKeepsTheCommand` ; rouge avant le retrait |
| R7 | Le contrôle prouve qu'il a lu des sources | composants (R7) | idem | `McpDeclaresNoUpdateDiscoveryToolTest#aScanThatReadsNoSourceIsRefused` |

## Sources

- Règle du dépôt : `.claude/rules/governance.md`, section « Le manifeste de convergence est la loi ».
- Décision : [ARCH-0066](../../architecture/adr/ARCH-0066-versioned-http-api-contract.md) (contrat HTTP versionné).
- Pages développeur : [`../API.md`](../API.md), [`../reference/README.md`](../reference/README.md).
