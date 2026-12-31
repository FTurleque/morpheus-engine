# Profil d'outils servi par le serveur MCP (`mcp-tool-profile`)

Spec de référence : [`openspec/specs/mcp-tool-profile/spec.md`](../../../openspec/specs/mcp-tool-profile/spec.md)
· Changement archivé `2026-12-26-serve-a-declared-mcp-tool-profile`
· Changement archivé `2026-12-30-say-what-the-core-tool-profile-leaves-out` (R4, R5)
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
| R4 | Le guide des clients liste exactement ce que le profil core ne sert pas | liste par nom, sans oubli, excès ni doublon ; le build échoue en nommant l'outil ; les autres pages renvoient à elle | `[EXIGENCE]` |
| R5 | Les instructions du profil core nomment chaque famille absente | familles en clair, requêtes et exports compris ; option qui sert l'autre profil ; aucun outil non servi cité ; borne tenue | `[EXIGENCE]` |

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

Les outils hors de `core` sont listés par leur nom, par famille, dans le
[guide des clients](../../user/MCP_CLIENTS.md#outils-absents-de-core). `sync_project` est le seul outil de `core` qui
écrit. Les instructions de `core` nomment les familles absentes en clair : portefeuilles, requêtes structurées et
exports, vues enregistrées, packs de règles et leur évaluation, raisonnement, application d'une transition.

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

Relevé du 2026-12-29 sous Windows 10 : une session `mcp --stdio` par profil, processus lancé depuis les classes compilées sur
une base jetable, trame JSON-RPC entière.

| Profil | Outils | Octets |
|---|---|---|
| `core` | 27 | 25 301 |
| `all` | 61 | 69 059 |

Aucun seuil n'est fixé sur cette taille ; la trame est bornée à 1 Mio.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Où le profil est-il lu, déclaré et appliqué ? | CLI et câblage, Serveur MCP | R1, R2, R3 | [ci-dessous](#où-le-profil-est-il-lu-déclaré-et-appliqué-) |
| Activité ou décision | flowchart (activité, adaptation UML) | Que devient un appel d'outil selon le profil servi ? | Serveur MCP | R2 | [ci-dessous](#que-devient-un-appel-doutil-selon-le-profil-servi-) |
| Composants | flowchart (composants, adaptation UML) | D'où vient la liste des absences, et qui la lit ? | Serveur MCP, gates, documentation | R4 | [ci-dessous](#doù-vient-la-liste-des-absences-et-qui-la-lit-) |
| Séquence | sequenceDiagram (UML) | Comment un modèle apprend-il ce qui manque ? | Serveur MCP, client | R5 | [ci-dessous](#comment-un-modèle-apprend-il-ce-qui-manque-) |
| Activité ou décision | flowchart (activité, adaptation UML) | Quand le gate de la liste échoue-t-il ? | Gates et preuves | R4 | [ci-dessous](#quand-le-gate-de-la-liste-échoue-t-il-) |

Non applicables : classes (une énumération à deux valeurs,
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

### D'où vient la liste des absences, et qui la lit ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigence R4.

```mermaid
flowchart LR
    subgraph serveur["Serveur MCP"]
        profil["McpToolProfile"]
        texte["MorpheusMcpServer : instructions de core"]
    end
    subgraph pages["Documentation"]
        guide["MCP_CLIENTS.md : outils absents de core"]
        autres["CLI.md, MCP.md, arc42, ARCH-0179"]
    end
    gate["CoreProfileAbsencesAreDocumentedTest"]
    profil --> texte
    gate -.->|"all moins core"| profil
    gate -.->|"liste exacte"| guide
    autres -.->|"renvoient"| guide
```

Le catalogue est la source ; la liste du guide en est la copie vérifiée.

### Comment un modèle apprend-il ce qui manque ?

Type : séquence (UML) · Existant vérifié pour le texte et le refus ; ce que fait le modèle n'est pas vérifié ·
Exigence R5.

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant C as Client MCP
    participant S as MorpheusMcpServer
    U->>C: configure mcp --stdio --tools core
    C->>S: initialize
    S-->>C: instructions : familles absentes et --tools all
    U->>C: demande une requête structurée
    alt le modèle suit les instructions
        C-->>U: absent de ce profil, relancer avec --tools all
    else le modèle devine un nom
        C->>S: tools/call execute_query
        S-->>C: outil inconnu, nommé
    end
```

### Quand le gate de la liste échoue-t-il ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigence R4.

```mermaid
flowchart TD
    debut(["Lire le guide"]) --> section{"Liste trouvée et non vide ?"}
    section -->|"non"| e1["Échec : liste introuvable"]
    section -->|"oui"| ecarts["Relever chaque nom répété, oublié ou en trop"]
    ecarts --> vide{"Un écart ?"}
    vide -->|"oui"| e2["Échec : chaque outil est nommé"]
    vide -->|"non"| fin(["Conforme"])
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` L'échec ne dit pas qu'un autre profil sert l'outil : le SDK n'offre pas de point d'extension pour
  cette réponse.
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
| R4 | La liste correspond au catalogue | composants (R4) | `2026-12-30-say-what-the-core-tool-profile-leaves-out` | [`CoreProfileAbsencesAreDocumentedTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/CoreProfileAbsencesAreDocumentedTest.java)`#theGuideListsExactlyTheToolsTheShortProfileDoesNotServe` |
| R4 | Un outil ajouté hors de core sans mise à jour du guide | activité (R4) | idem | `CoreProfileAbsencesAreDocumentedTest#aToolTheListForgetsIsNamed` |
| R4 | Un outil entré dans core reste dans la liste | activité (R4) | idem | `CoreProfileAbsencesAreDocumentedTest#aListedToolThatTheShortProfileServesIsNamed`, `#aToolListedTwiceIsNamed` |
| R4 | La liste est introuvable | activité (R4) | idem | `CoreProfileAbsencesAreDocumentedTest#aListThatCannotBeFoundIsAFailureNotAnEmptyComparison` |
| R5 | Un modèle lit les absences du profil réduit | séquence (R5) | idem | `MorpheusMcpServerToolProfileTest#theShortProfileNamesEveryFamilyItLeavesOutAndTheCompleteOneNamesNone` ; `CoreProfileAbsencesAreDocumentedTest#theInstructionsNameEveryFamilyTheGuideLists`, `#aFamilyTheInstructionsDoNotNameIsRefused` |
| R5 | Aucun outil absent n'est nommé ; Les instructions restent dans leur borne | séquence (R5) | idem | `ServedCatalogueDescribesItselfTest#theInstructionsAreWithinTheirBoundAndNameOnlyServedTools` |
| R5 | Le profil complet n'annonce aucune absence | séquence (R5) | idem | `MorpheusMcpServerToolProfileTest#theShortProfileNamesEveryFamilyItLeavesOutAndTheCompleteOneNamesNone` |

## Sources

- Décisions : [ARCH-0179](../../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md),
  [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md),
  [GEN-0096](../../architecture/adr/GEN-0096-conservative-native-mcp-client-integration.md).
- Capacités voisines : [`mcp-catalogue-self-description`](mcp-catalogue-self-description.md),
  [`mcp-tool-failure-contract`](mcp-tool-failure-contract.md).
- Guide utilisateur : [`../../user/MCP_CLIENTS.md`](../../user/MCP_CLIENTS.md) ; page développeur : [`../MCP.md`](../MCP.md).
