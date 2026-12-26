# Profil d'outils servi par le serveur MCP (`mcp-tool-profile`)

Spec de référence : [`openspec/specs/mcp-tool-profile/spec.md`](../../../openspec/specs/mcp-tool-profile/spec.md)
· Changement archivé `2026-12-26-serve-a-declared-mcp-tool-profile`
· Relevé du 2026-12-26.

## Objet et périmètre

Quels outils le serveur MCP sert selon le profil demandé au lancement, et ce qu'il répond pour un outil hors de ce
profil.

- **Acteurs** : la personne qui écrit la commande de lancement dans la configuration d'un client MCP ; le client MCP et le
  modèle qu'il sert.
- **Inclus** : l'option `--tools`, le profil que chaque outil déclare, le filtre à l'assemblage, la réponse à un outil non
  servi, la mention du profil dans les instructions.
- **Exclus** : l'autorisation d'écrire. Un profil réduit ce qui est proposé au modèle ; ce n'est pas un contrôle d'accès.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Le serveur MCP sert le profil d'outils demandé au lancement | `core` ou `all` ; `all` sans l'option ; une autre valeur est refusée avant toute sortie | `[EXIGENCE]` |
| R2 | Un outil hors du profil servi n'est pas appelable | réponse d'un outil inconnu, qui le nomme ; rien n'est exécuté ; la session reste ouverte | `[EXIGENCE]` |
| R3 | Chaque outil servi appartient à un profil déclaré | un outil sans profil fait échouer le build ; `core` est inclus dans `all` ; les instructions disent le profil servi | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Lecture** : `McpLaunchOptions` accepte `--tools core`, `--tools=core`, `--tools all`, `--tools=all`. Une valeur vide,
  absente ou inconnue, et une option répétée, sont des erreurs d'usage (code 2) qui nomment `--tools` ; une valeur inconnue
  nomme les profils admis. Le refus précède la création du serveur : la sortie standard reste vide et rien n'est créé.
- **Déclaration** : `McpToolProfile` a deux valeurs, `CORE` puis `ALL`. Chaque `McpToolDefinition` porte le plus petit
  profil qui sert l'outil ; le constructeur refuse un profil absent (« MCP tool without a profile: … »). Aucune liste
  d'outils n'existe ailleurs dans le code de production.
- **Filtre** : une classe de capacité (`McpToolFamily`) rend ses définitions et ses gestionnaires ;
  `McpToolFamily.specifications(profil)` garde ceux que le profil sert et refuse un gestionnaire sans définition. Un outil
  écarté n'est pas enregistré auprès du SDK.
- **Frontière** : la CLI passe le nom du profil à `MorpheusMcpServer`, seul type du module qu'elle utilise ; les valeurs
  admises sont `MorpheusMcpServer.TOOL_PROFILES`.
- **Instructions** : `MorpheusMcpServer.instructions(profil)`. Le texte des deux profils a la même partie « lecture » ; la
  partie « écriture » ne cite que des outils servis ; la dernière phrase nomme le profil servi et l'option qui sert
  l'autre.
- **Installation** : la commande que le gestionnaire de clients écrit reste `mcp --stdio`, donc le profil complet. Une
  entrée où l'utilisateur a ajouté `--tools core` est gardée par une mise à jour au même emplacement : pour un client JSON
  elle compte comme modifiée, pour un client en ligne de commande comme compatible.

### Composition du profil `core`

| Famille | Outils |
|---|---|
| Catalogue de lecture | tous ceux de `MorpheusMcpToolCatalog` |
| Projets | `list_projects`, `sync_project` |
| Qualité et analyse | `get_quality_report`, `analyze_change` |
| Produit | `get_product_info` |
| Composition | `get_composition_status`, `list_composition_conflicts` |
| Orchestration, en lecture | `get_change_orchestration_state`, `evaluate_change_transition` |
| Références externes | `list_external_references`, `resolve_external_reference` |
| Contexte augmenté | `get_augmented_requirement_context`, `get_augmented_change_context` |

Hors de `core` : portefeuilles, requêtes et vues enregistrées, packs de règles, raisonnement assisté,
`apply_change_lifecycle_transition` et `check_product_update`. `sync_project` est le seul outil de `core` qui écrit.

### Réponse à un outil non servi

Le SDK 2.2.1 répond lui-même, par une erreur JSON-RPC et non par un résultat d'outil. Pour `create_policy_pack` sous
`core` :

```json
{"code": -32602, "message": "Unknown tool: invalid_tool_name", "data": "Tool not found: create_policy_pack"}
```

Le nom demandé est dans `data` ; le `message` est un texte fixe du SDK. La réponse est la même pour un outil d'un autre
profil et pour un outil qui n'existe pas : ce sont les instructions qui disent quel profil est servi. La requête suivante
est servie.

### Taille de `tools/list`

Relevé du 2026-12-26 sous Windows 10 : une session `mcp --stdio` par profil, processus lancé depuis les classes compilées sur
une base jetable, trame JSON-RPC entière.

| Profil | Outils | Octets |
|---|---|---|
| `core` | 27 | 24 881 |
| `all` | 62 | 68 982 |

Aucun seuil n'est fixé sur cette taille ; la trame est bornée à 1 Mio.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Où le profil est-il lu, déclaré et appliqué ? | CLI et câblage, Serveur MCP | R1, R2, R3 | [ci-dessous](#où-le-profil-est-il-lu-déclaré-et-appliqué-) |
| Activité ou décision | flowchart (activité, adaptation UML) | Que devient un appel d'outil selon le profil servi ? | Serveur MCP | R2 | [ci-dessous](#que-devient-un-appel-doutil-selon-le-profil-servi-) |

Non applicables : séquence (aucun échange entre composants au-delà du lancement) ; classes (une énumération à deux valeurs,
montrée dans [`mcp-catalogue-self-description.md`](mcp-catalogue-self-description.md)) ; états (le profil est fixé pour la durée du processus) ;
persistance (aucune table) ; paquets, cas d'utilisation, déploiement et contexte (aucune frontière, aucun outil ni processus
nouveau).

### Où le profil est-il lu, déclaré et appliqué ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        opts["McpLaunchOptions"]
        main["MorpheusMain"]
    end
    subgraph mcp["Serveur MCP"]
        server["MorpheusMcpServer"]
        family["McpToolFamily : classes de capacité"]
        definition["McpToolDefinition : profil de l'outil"]
    end
    sdk["SDK MCP : outils enregistrés"]
    opts -->|"nom du profil"| main
    main -->|"run(…, profil)"| server
    server -->|"specifications(profil)"| family
    family -->|"déclare"| definition
    server -->|"outils servis et instructions du profil"| sdk
```

Le profil est déclaré avec l'outil et n'est lu qu'à l'assemblage : aucun gestionnaire ne le connaît.

### Que devient un appel d'outil selon le profil servi ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigence R2.

```mermaid
flowchart TD
    a(["tools/call nom"]) --> servi{"Outil enregistré pour ce profil ?"}
    servi -->|"oui"| run["Valider les arguments, puis exécuter l'outil"]
    servi -->|"non"| inconnu["Erreur du SDK : Tool not found, avec le nom"]
    run --> suite(["Session ouverte"])
    inconnu --> suite
```

Aucune branche ne distingue un outil d'un autre profil d'un outil inexistant.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` L'échec ne dit pas qu'un autre profil sert l'outil : le SDK n'offre pas de point d'extension pour
  cette réponse.
- `[EXISTANT VÉRIFIÉ]` `check_product_update` est servi sous `all` comme bouchon de compatibilité ; son retrait est une
  décision à part.
- `[EXISTANT VÉRIFIÉ]` `--tools` se place après `mcp` : avant, la ligne n'est pas reconnue comme un lancement MCP.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Profil réduit ; Profil complet | composants | `2026-12-26-serve-a-declared-mcp-tool-profile` | [`MorpheusMcpServerToolProfileTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/server/MorpheusMcpServerToolProfileTest.java)`#theShortProfileListsNoAdministrationToolAndTheCompleteOneAddsThem` ; [`MorpheusMcpToolProfileStdioIntegrationTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusMcpToolProfileStdioIntegrationTest.java)`#theLaunchOptionDecidesTheCatalogueAndNoOptionServesTheCompleteOne` ; [`EveryServedToolBelongsToAProfileTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/EveryServedToolBelongsToAProfileTest.java)`#theCompleteProfileHoldsEveryToolOfTheManifestAndThoseOfTheShortOne` |
| R1 | Profil inconnu | composants | idem | `MorpheusMcpToolProfileStdioIntegrationTest#anUnknownProfileEndsTheProcessWithAUsageErrorAndAnEmptyProtocolStream` ; [`MorpheusMainTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusMainTest.java)`#anUnknownToolProfileIsAUsageErrorThatNamesTheDeclaredOnesAndCreatesNothing` ; `DuplicateOptionRefusalTest`, `BlankOptionValueRefusalTest` |
| R2 | Outil d'administration sous le profil réduit | activité | idem | `MorpheusMcpServerToolProfileTest#aToolOutsideTheProfileAnswersAsAnUnknownToolRunsNothingAndLeavesTheSessionOpen`, `#theSameCallCreatesThePackUnderTheCompleteProfile` |
| R2 | Outil inexistant | activité | idem | `MorpheusMcpServerToolProfileTest#aToolNoProfileServesAnswersTheSameWayInBoth` |
| R3 | Outil ajouté sans profil | composants | idem | `EveryServedToolBelongsToAProfileTest#theShortProfileHoldsExactlyTheDecidedTools` ; [`McpToolDefinitionTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolDefinitionTest.java)`#aToolWithoutAProfileIsRefusedByName` ; [`McpToolProfileTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolProfileTest.java)`#aToolServedWithoutADefinitionIsRefusedByNameWhateverTheProfile` |
| R3 | Les instructions disent le profil servi | composants | idem | `MorpheusMcpServerToolProfileTest#theInstructionsNameTheProfileServedAndTheOptionThatServesTheOther` ; [`ServedCatalogueDescribesItselfTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/ServedCatalogueDescribesItselfTest.java)`#theInstructionsAreWithinTheirBoundAndNameOnlyServedTools`, `#theDescriptionsNameOnlyServedTools` |

## Sources

- Décisions : [ARCH-0179](../../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md),
  [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md),
  [GEN-0096](../../architecture/adr/GEN-0096-conservative-native-mcp-client-integration.md).
- Capacités voisines : [`mcp-catalogue-self-description`](mcp-catalogue-self-description.md),
  [`mcp-tool-failure-contract`](mcp-tool-failure-contract.md).
- Guide utilisateur : [`../../user/MCP_CLIENTS.md`](../../user/MCP_CLIENTS.md) ; page développeur : [`../MCP.md`](../MCP.md).
