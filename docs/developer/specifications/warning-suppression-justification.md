# Justification des avertissements supprimés (`warning-suppression-justification`)

Spec de référence : [`openspec/specs/warning-suppression-justification/spec.md`](../../../openspec/specs/warning-suppression-justification/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Un `@SuppressWarnings` du code de production dit pourquoi l'avertissement est faux ou accepté pour ce code, à l'endroit
où un relecteur le lit. Une frontière MCP ou HTTP qui reçoit une valeur structurée la valide au lieu de la caster.

- **Acteurs** : auteur d'un `@SuppressWarnings` sous `src/main/java` ; appelant d'un outil MCP ou d'une route HTTP.
- **Inclus** : toutes les sources `src/main/java` des modules `morpheus-*`.
- **Exclus** : les suppressions des tests (elles ne cachent rien à un appelant du produit) ; le jugement sur la qualité
  de la raison (le test fait exister la raison, il ne la juge pas).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A suppressed warning in the product's sources SHALL state its reason | un commentaire sur la ligne ou la ligne au-dessus ; la clé de la règle seule n'est pas une raison | `[EXIGENCE]` |
| R2 | A boundary SHALL validate a structured value instead of casting it | une valeur reçue et utilisée comme carte est vérifiée carte à clés texte ; sinon refus nommé qui identifie le champ | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` ([`WarningSuppressionJustificationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/WarningSuppressionJustificationTest.java)).

- **R1** : la raison est un commentaire `//` en fin de ligne de l'annotation, ou sur la plus proche ligne au-dessus qui
  n'est pas une autre annotation ; une ligne qui se termine par `*/` (fin de commentaire de documentation) compte
  aussi. Un commentaire dit quelque chose s'il contient au moins 12 lettres une fois la clé de la règle retirée : un
  commentaire qui répète la clé, ou vide, est refusé. L'échec nomme `fichier:ligne`.
- **Garde contre le vide** : moins de six suppressions lues fait échouer le test.
- **R2** : la valeur d'un argument d'outil MCP utilisée comme carte passe par `McpArguments.stringMap` qui exige
  `Map` puis des clés et valeurs texte non vides ; sinon `IllegalArgumentException("<nom> must be an object of string
  values")` ou `"<nom> must contain non-blank string keys and values"`. Les trois conversions `unchecked` qui restent
  (`morpheus-provider-synthetic`) suivent un `instanceof Map` qui refuse déjà par nom (`<nom> must be an object`), sur
  des objets que `SyntheticJsonParser` construit à clés texte ; ce n'est pas une frontière MCP ou HTTP.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Une suppression est-elle acceptée ? | Gates et preuves | R1 | [ci-dessous](#une-suppression-est-elle-acceptée-) |
| Composants | flowchart (composants, adaptation UML) | Qui valide un argument d'outil utilisé comme carte ? | Serveur MCP | R2 | [ci-dessous](#qui-valide-un-argument-doutil-utilisé-comme-carte-) |
| Séquence | sequenceDiagram (UML, séquence) | Où un argument de la mauvaise forme est-il refusé ? | Serveur MCP | R2 | [ci-dessous](#où-un-argument-de-la-mauvaise-forme-est-il-refusé-) |

Non applicables : classes (`McpArguments` est une classe utilitaire sans état ni relation) ; états (aucun cycle de vie) ; persistance (aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation (les outils concernés existent déjà ; la règle n'en ajoute aucun) ; déploiement (le serveur STDIO est décrit par [arc42 §7.5](../../architecture/arc42/07-vue-deploiement.md#75-clients-mcp)) ; contexte (seul acteur : le client MCP, dans la séquence).

### Une suppression est-elle acceptée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`WarningSuppressionJustificationTest#isJustified`) · Exigence R1.

```mermaid
flowchart TD
    A["@SuppressWarnings trouvé<br/>sous src/main/java"] --> B{"Commentaire // sur la même ligne<br/>et au moins 12 lettres hors clé ?"}
    B -- "oui" --> OK["Acceptée"]
    B -- "non" --> C["Remonter au-dessus des annotations"]
    C --> D{"Ligne au-dessus ?"}
    D -- "// avec au moins 12 lettres hors clé" --> OK
    D -- "se termine par */" --> OK
    D -- "autre ou absente" --> KO["Échec : fichier:ligne"]
```

La clé de la règle est retirée avant de compter les lettres : la répéter ne dit rien. Le test fait exister une raison, la revue
la juge.

### Qui valide un argument d'outil utilisé comme carte ?

Type : flowchart (composants, adaptation UML) · Existant vérifié (`morpheus-mcp`) · Exigence R2.

```mermaid
flowchart LR
    SDK["SDK MCP armé par MorpheusMcpServer<br/>validateToolInputs(true)"] --> A["MorpheusAugmentedContextMcpTools<br/>constraints"]
    SDK --> R["MorpheusReasoningMcpTools<br/>parameters, provenance"]
    A --> M["McpArguments.stringMap"]
    R --> M
    M -->|"carte à clés et valeurs texte"| U["Port ou service de l'application"]
    M -. "IllegalArgumentException" .-> F["McpToolFailure"]
```

Un seul lecteur transforme la valeur reçue en carte typée ; aucun outil ne caste. L'exception est rendue au client comme un
résultat en erreur, selon [`mcp-tool-failure-contract`](mcp-tool-failure-contract.md).

### Où un argument de la mauvaise forme est-il refusé ?

Type : sequenceDiagram (UML, séquence) · Existant vérifié (`McpArguments`, `McpToolFailure`) · Exigence R2.

```mermaid
sequenceDiagram
    participant C as Client MCP
    participant S as Serveur (SDK MCP)
    participant T as Outil MORPHEUS
    participant A as McpArguments.stringMap
    C->>S: tools/call avec un argument structuré
    alt valeur hors du schéma publié, une liste par exemple
        S-->>C: refus de validation du SDK, outil non appelé
    else valeur conforme au schéma
        S->>T: appel du gestionnaire
        T->>A: lire l'argument par son nom
        alt clé ou valeur blanche
            A-->>T: IllegalArgumentException, must contain non-blank string keys and values
            T-->>C: résultat isError, message qui nomme l'argument
        else carte de textes
            A-->>T: carte typée
            T-->>C: réponse de l'outil
        end
    end
```

Deux barrières se suivent. Le schéma arrête une mauvaise **forme** avant l'outil ; `stringMap` arrête ce que le schéma laisse
passer, et refuse aussi une liste par `<nom> must be an object of string values` si le gestionnaire est appelé sans le SDK, comme
le font les tests.

## Écarts et questions ouvertes

- **Preuve partielle (R2, refus du SDK)** : sous le serveur, une liste est refusée par la validation de schéma du SDK
  (`McpFailureContractTest#theServerArmsSchemaValidationForEveryToolItServes` prouve qu'elle est armée). Les tests de R2
  appellent le gestionnaire directement et prouvent le refus nommé de MORPHEUS ; aucun ne lit le texte que le SDK rend pour cet
  argument.
- `[EXISTANT VÉRIFIÉ]` **« Ligne au-dessus » (R1)** : le test remonte au-dessus d'autres annotations, ce que le mot de la spec
  (« the line above ») ne dit pas.
- `[EXISTANT VÉRIFIÉ]` **`*/` accepté sans lecture** : une ligne qui se termine par `*/` est tenue pour une raison, quel que
  soit le contenu du commentaire de documentation (test `aReasonIsReadOnTheLineOrJustAboveAndTheRuleKeyAloneIsNotOne`,
  cas « the end of a documentation comment is a comment »). La spec exige un commentaire « that says why ».
- **Preuve manquante (R2, HTTP)** : le scénario ne nomme que l'outil MCP. Aucun test ne vérifie le côté HTTP ; les
  routes reçoivent leur corps par le décodeur Jackson du module `morpheus-api`, sans cast non vérifié trouvé.
- `[EXISTANT VÉRIFIÉ]` **R2 prouvé par absence de cast** : la conclusion archivée (tâches 1.2 et 3.2) est qu'aucune
  conversion `Map` ne se trouvait à une frontière ; la spec est tenue par l'absence de cast plus les tests de refus
  nommés de `McpArguments`, non par un test écrit pour ce changement (tâche 2.2 « not applicable »).
- `[EXISTANT VÉRIFIÉ]` **Population lue** : seuls les répertoires de premier niveau dont le nom commence par `morpheus-`
  et qui portent `src/main/java` sont lus.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A bare suppression fails the build | organigramme | archive `2026-10-16-justify-every-warning-suppression` | [`WarningSuppressionJustificationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/WarningSuppressionJustificationTest.java)`#everySuppressedWarningOfTheProductStatesItsReason` |
| R1 | The rule key is not a reason | idem | idem | `WarningSuppressionJustificationTest#aReasonIsReadOnTheLineOrJustAboveAndTheRuleKeyAloneIsNotOne` |
| R2 | A list where an object is expected | séquence | idem | [`MorpheusAugmentedContextMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusAugmentedContextMcpToolsTest.java)`#aConstraintsObjectOfTheWrongShapeIsRefusedByName` ; [`MorpheusReasoningMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusReasoningMcpToolsTest.java)`#adapterIdsAndParametersAreRefusedByNameWhenTheirShapeIsWrong` |

## Sources

- Code : [`McpArguments`](../../../morpheus-mcp/src/main/java/com/morpheus/mcp/McpArguments.java) (`stringMap`).
- Règle de dépôt : `.claude/rules/code-style.md` (« Rendre les échecs explicites »).
- Pages liées : [`mcp-tool-failure-contract.md`](mcp-tool-failure-contract.md).
