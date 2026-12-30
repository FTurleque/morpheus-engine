# Base d'arguments de la CLI (`cli-argument-base`)

Spec de référence : [`openspec/specs/cli-argument-base/spec.md`](../../../openspec/specs/cli-argument-base/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`, changement OpenSpec `2026-11-04-report-every-cli-failure-through-one-error-line` archivé et synchronisé dans la spec.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Ce que toutes les sous-commandes de la CLI partagent quand elles lisent leurs arguments et rapportent un échec, et
ce qui refuse une sous-commande qui en garde sa propre copie.

- **Acteurs** : utilisateur de la CLI `morpheus` ; script qui lit son code de sortie ou sa sortie JSON.
- **Inclus** : jeton de commande, analyse des options, ligne d'erreur et code de sortie, interdits d'architecture.
- **Exclus** : le contenu des réponses de chaque commande ; la liste des chemins de commande (voir
  [`public-surface-convergence`](public-surface-convergence.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Every CLI failure SHALL be reported through one error line | une ligne, un format, un écrivain, lanceurs compris ; texte = message, ou nom du type si le message est vide ; écrire la ligne ne change pas le code de sortie que la commande répond | `[EXIGENCE]` |
| R2 | The command token SHALL be read in one place | premier argument qui n'est ni une option globale ni sa valeur, lu par un seul lecteur | `[EXIGENCE]` |
| R3 | A sub-command SHALL declare its options to one shared parser | options déclarées à `CommandOptions` ; refus nommés de l'option inconnue, répétée, sans valeur, vide | `[EXIGENCE]` |
| R4 | The same malformed input SHALL be refused the same way by every sub-command | même refus partout, sauf différence déclarée et testée | `[EXIGENCE]` |
| R5 | A private copy of the argument base SHALL be refused | le build refuse une copie des aides, une seconde écriture du format, un analyseur privé | `[EXIGENCE]` |
| R6 | Aucune commande n'écrit son propre préfixe d'erreur | le build refuse un littéral `"MORPHEUS …error…` hors de `CliErrorLine.java` | `[EXIGENCE]` |
| R7 | The error line of a refused project read SHALL relay the provider's error diagnostics | une lecture de projet refusée fait suivre la ligne d'erreur des diagnostics d'erreur du fournisseur, au format d'un `sync` publié ; les autres erreurs ne changent pas | `[EXIGENCE]` |
| R8 | Un échec qu'aucune commande ne prévoit sort avec le code d'erreur interne | un échec qu'aucun refus d'une famille ne classe sort en `10` sur toutes les commandes, compté ; un refus d'état garde `4` | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`morpheus-cli/src/main/java/com/morpheus/cli/command/`) :

- **Ligne d'erreur** (`CliErrorLine`) : texte `MORPHEUS error [<code>]: <message>` ; avec `--json`, un objet
  `{"exitCode":…,"code":"…","message":"…"}`. Le texte d'un échec est son message, ou le nom simple de son type si le
  message est absent ou blanc, formé par `FailureText.of` (voir
  [`failure-text-ownership`](failure-text-ownership.md)), y compris pour une `CliFailure`.
- **Lecture de projet refusée** (R7) : `CliCommandRun` rend une `IncompleteProjectReadException` par l'écriture de
  `CliErrorLine` qui reçoit `BoundedDiagnostics.local(providerErrors())`. En texte, la ligne d'erreur est suivie d'une
  ligne `diagnostic=<sévérité> <code> <source ou -> {détails triés} <message>` par diagnostic, puis de
  `truncationReason=` s'il y en a une ; avec `--json`, l'objet unique porte en plus le membre `diagnostics`
  (`items`, `truncated`, `truncationReason`). `CliDiagnosticLines` écrit ces lignes pour le refus comme pour un `sync`
  publié. `sync` et `analyze change` sont servis par ce même cadre.
- **Familles à correspondance propre** : `version`, `product-info`, `update-check`, `reason`, `provider-plugins`,
  `server`, les familles de gouvernance (`policy`, `portfolio`, `query`, `views`, `export`, `lifecycle`…) et les
  lanceurs `api`, `api --remote`, `mcp` gardent leur table entre type d'échec et code de sortie, mais écrivent la ligne
  par `CliErrorLine.refuse(args, err, code, échec)`, qui choisit la forme JSON quand les arguments portent `--json`.
  Un démarrage refusé d'un lanceur s'écrit `MORPHEUS error [10]: MCP startup failed: …` (de même `API`, `remote API`).
- **Codes de sortie** (`CliExitCode`) : `SUCCESS` 0, `USAGE` 2, `NOT_FOUND` 3, `STATE_ERROR` 4, `IO_ERROR` 5,
  `INTERNAL_ERROR` 10.
- **Cadre d'exécution** (`CliCommandRun`) : `CliFailure` → son propre code ; `EntityNotFoundException` → `NOT_FOUND` et
  `EntityStateException` → `STATE_ERROR`, examinées avant l'`IllegalArgumentException` qu'elles étendent ;
  `IllegalArgumentException` → `USAGE` ;
  `KnowledgeStoreException`, `IllegalStateException` ou l'un des six refus de l'application qui ne sont ni l'un ni
  l'autre (`PolicyConflictException`, `SyncStateConflictException`, `PublishedHistoryException`,
  `IdentityCollisionException`, `IdentityContinuityException`, `SnapshotValidationException`) → `STATE_ERROR` ; autre `RuntimeException` → `INTERNAL_ERROR`,
  compté sur le recorder du processus sous `cli-internal-error` (R8). Cette classification est écrite une fois, dans
  `CliCommandRun.refuse` : `run` et le dernier `catch (RuntimeException)` des familles qui gardent leurs refus nommés
  (`acceptance-criteria`, `augmented-context`, `composition`, `constraints evaluate`, `lifecycle`,
  `external-references`, `change-orchestration`, `policy`, `portfolio`, `version`/`product-info`/`update-check`,
  `provider-plugins`, `query`, `reason`) l'appellent. `server` garde `INTERNAL_ERROR` pour tout échec non nommé et le
  compte par `CliCommandRun.internalError`.
- **Options globales** (`GlobalArgs`) : `--json`, `--data-dir`, `--config-dir`, `--db` ; une option de disposition
  répétée est refusée, `--json` répété est admis.
- **Demande d'aide** (`GlobalArgs`) : `<mots> --help` et `<mots> -h` sont lus comme `help <mots>` (voir
  [`cli-command-help`](cli-command-help.md)). Le projet d'une commande sans `--project` est donné par
  `CliProjectSelection` (voir [`cli-project-resolution`](cli-project-resolution.md)).
- **Analyseur partagé** (`CommandOptions`) : refus, dans cet ordre, de `unexpected positional argument: X`,
  `unknown option: --x`, `duplicate option: --x`, `--x requires a value`, puis
  `--x requires a non-blank value; omit the option to leave it unset`. Une sous-commande n'obtient des options
  analysées qu'en passant sa déclaration (`Declared`) à `parse`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles classes partagent les sous-commandes, et laquelle possède chaque lecture ? | CLI et câblage, Socle applicatif | R1, R2, R3, R5, R6, R7 | [ci-dessous](#quelles-classes-partagent-les-sous-commandes-et-laquelle-possède-chaque-lecture-) |
| Séquence | sequenceDiagram (UML) | Comment une invocation est-elle lue, et par où passe un refus ? | CLI et câblage | R1, R2, R3, R4 | [ci-dessous](#comment-une-invocation-est-elle-lue-et-par-où-passe-un-refus-) |
| Activité | flowchart (activité, adaptation UML) | Quel code de sortie reçoit un échec dans le cadre partagé ? | CLI et câblage | R1, R7, R8 | [ci-dessous](#quel-code-de-sortie-reçoit-un-échec-dans-le-cadre-partagé-) |

Non applicables : classes (la règle porte sur le propriétaire de chaque conversion, montré par la vue de composants) ; états et
persistance (une invocation ne garde aucun état) ; paquets (tout vit dans `com.morpheus.cli` et `com.morpheus.cli.command`) ; cas d'utilisation, déploiement et
contexte (l'utilisateur de la CLI est le seul acteur).

### Comment une invocation est-elle lue, et par où passe un refus ?

Type : séquence UML · Existant vérifié (`MorpheusMain.run`, `CliCommandRun`, `CommandOptions`, `CliErrorLine`) ·
Exigences R1, R2, R3, R4.

La classe de capacité désigne la sous-commande qui revendique le chemin (voir
[`adapter-capability-decomposition`](adapter-capability-decomposition.md)).

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant M as MorpheusMain.run
    participant P as CliCommandPaths
    participant K as Classe de capacité
    participant O as CommandOptions
    participant R as CliCommandRun
    participant E as CliErrorLine
    U->>M: morpheus [options globales] <commande> [options]
    M->>P: refusalOf(arguments)
    alt chemin non déclaré
        P-->>M: unknown command: <mots>
        M->>E: write(USAGE, message)
        E-->>U: MORPHEUS error [2]: unknown command: …
    end
    M->>K: run(arguments)
    K->>O: parse(options, déclaration)
    alt option inconnue, répétée, sans valeur ou vide
        O-->>K: IllegalArgumentException nommée
    end
    alt échec dans le cadre partagé (CliCommandRun)
        K->>R: exécuter le cas d'usage
        R->>E: write(code selon le type d'échec, texte)
        E-->>U: MORPHEUS error [c]: … ou objet JSON si --json, code c
    else échec dans une famille à correspondance propre
        K->>E: refuse(arguments, code de la famille, échec)
        E-->>U: MORPHEUS error [c]: … ou objet JSON si --json, code c
    else succès
        K-->>U: sortie texte ou JSON, code 0
    end
```

R1 : ligne d'erreur unique, quelle que soit la table de codes ; R2 (`CliCommandPaths` et `GlobalArgs`
lisent le jeton) ; R3 et R4 : analyseur partagé. Les deux branches d'échec aboutissent au même écrivain ; seule la
correspondance entre type d'échec et code de sortie diffère.

### Quelles classes partagent les sous-commandes, et laquelle possède chaque lecture ?

Type : composants (organigramme, adaptation UML) · Existant vérifié (`com.morpheus.cli.command`) · Exigences R1, R2, R3,
R5, R6, R7.

```mermaid
flowchart LR
    K["classes de capacité<br/>et lanceurs"]
    G["GlobalArgs<br/>jeton de commande, options globales"]
    O["CommandOptions<br/>options déclarées"]
    V["OptionValue, OptionOccurrence<br/>valeur vide, répétition"]
    R["CliCommandRun<br/>cadre et classification"]
    E["CliErrorLine<br/>seul écrivain de la ligne"]
    D["CliDiagnosticLines<br/>lignes diagnostic="]
    F["FailureText<br/>(morpheus-application)"]
    GA["CliArgumentBaseArchitectureTest<br/>CliOptionParsingRefusesUnknownOptionsTest"]
    K --> G
    K --> O
    K --> R
    K --> E
    G --> V
    O --> V
    R --> E
    E --> D
    E --> F
    GA -.->|"refuse une copie ailleurs"| K
```

Chaque lecture ou écriture a un propriétaire, et les deux tests refusent qu'une classe de capacité en porte une copie.
Une famille à correspondance propre appelle `CliErrorLine` sans passer par le cadre `CliCommandRun`.

### Quel code de sortie reçoit un échec dans le cadre partagé ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`CliCommandRun.refuse`) · Exigences R1, R7, R8.

```mermaid
flowchart TD
    A["échec d'une commande"] --> B{"CliFailure ?"}
    B -- oui --> B1["son propre code"]
    B -- non --> N{"EntityNotFoundException ?"}
    N -- oui --> N1["NOT_FOUND"]
    N -- non --> S{"EntityStateException ?"}
    S -- oui --> S1["STATE_ERROR"]
    S -- non --> C{"IllegalArgumentException ?"}
    C -- oui --> C1["USAGE"]
    C -- non --> D{"IncompleteProjectReadException ?"}
    D -- oui --> D1["STATE_ERROR<br/>et diagnostics du provider"]
    D -- non --> F{"KnowledgeStoreException,<br/>IllegalStateException ou<br/>refus nommé de l'application ?"}
    F -- oui --> F1["STATE_ERROR"]
    F -- non --> G["INTERNAL_ERROR,<br/>compté cli-internal-error"]
    B1 --> E["CliErrorLine : une ligne ou un objet JSON"]
    N1 --> E
    S1 --> E
    C1 --> E
    D1 --> E
    F1 --> E
    G --> E
```

Les questions sont posées dans cet ordre, une seule fois. Les refus nommés sont les six types que cite le comportement
détaillé. La valeur numérique de chaque code se lit dans `CliExitCode`.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` L'unification des lignes d'erreur (choix du mainteneur, 2026-11-03), portée par le changement
  archivé `2026-11-04-report-every-cli-failure-through-one-error-line`, est écrite dans la spec principale : la clause « The format and the exit codes MUST NOT
  change » n'existe plus, le format et les codes y sont énoncés.
- `[EXISTANT VÉRIFIÉ]` Point d'injection de `UnforeseenFailureExitCodeTest` : le répertoire personnel que lit la
  résolution de la disposition, dans les propriétés que chaque famille reçoit. `product-info`, `update-check`,
  `provider-plugins` et `reason` ne reçoivent ni propriétés ni environnement : leur dernier `catch` est tenu par le test
  de `CliCommandRun` et par `CliArgumentBaseArchitectureTest#noCommandClassWritesAnExitCodeInTheCatchOfARuntimeFailure`.
- `[EXISTANT VÉRIFIÉ]` Comportements testés absents de la spec principale : la table des codes de sortie, le refus
  d'un argument positionnel.
- `[EXISTANT VÉRIFIÉ]` La détection de `--json` par `CliErrorLine.refuse` lit les arguments bruts : un `--json` employé
  comme valeur d'une option serait pris pour la demande de sortie JSON, comme pour le refus d'un chemin non déclaré.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Two sub-commands, the same kind of failure | séquence | archive `2026-10-29-share-one-argument-base-across-cli-subcommands` ; archive `2026-11-04-report-every-cli-failure-through-one-error-line` | [`CliOptionRefusalTableTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliOptionRefusalTableTest.java)`#everyCellOfTheTableIsWhatTheSubCommandAnswers` (toutes les cellules au format unique) |
| R1 | A failure without a message | séquence | idem | [`CliErrorLineTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/CliErrorLineTest.java)`#aFailureWithoutAMessageIsWordedByItsTypeName`, `#aCommandRefusalWithoutAMessageIsWordedByItsTypeName` ; [`FailureTextOwnershipArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/FailureTextOwnershipArchitectureTest.java)`#noProductionMethodButTheTwoOwnersTurnsAFailureIntoText` |
| R1 | The format after the change | — | idem | suites de `morpheus-cli` |
| R1 | A command family that answered with its own prefix | séquence | archive `2026-11-04-report-every-cli-failure-through-one-error-line` | [`OneErrorLineForEveryFamilyTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/OneErrorLineForEveryFamilyTest.java)`#aRefusalWithoutJsonIsTheOneTextLineForEveryFamily` ; `CliOptionRefusalTableTest` |
| R1 | A refused launch of a server | — | archive `2026-11-04-report-every-cli-failure-through-one-error-line` | `OneErrorLineForEveryFamilyTest#aRefusedLaunchOfEveryServerIsTheOneErrorLineWithTheUsageCode` |
| R1 | A refusal under the JSON output | séquence | archive `2026-11-04-report-every-cli-failure-through-one-error-line` | `OneErrorLineForEveryFamilyTest#aRefusalUnderTheJsonOutputIsOneJsonObjectWithTheSameExitCode` ; `CliErrorLineTest#aRefusalIsTheTextLineUnlessTheInvocationAsksForJson` |
| R7 | A sync refused for an unsupported schema, in text ; The same refusal under the JSON output | — | archive `2026-11-16-relay-provider-error-details-on-a-refused-read` | `MorpheusCliTest#aSyncRefusedForAnUnsupportedSchemaRelaysTheDetailsOfItsDiagnostic` ; `CliErrorLineTest#aRefusedReadIsFollowedByOneLinePerDiagnosticInText`, `#aRefusedReadIsOneJsonObjectThatCarriesItsDiagnostics` |
| R7 | A refused read whose provider reported no error | — | idem | `CliErrorLineTest#aRefusedReadWithoutAnyDiagnosticIsTheErrorLineAlone` |
| R7 | Any other failure | — | idem | `CliErrorLineTest#theJsonLineCarriesTheExitCodeItsNameAndTheMessage` |
| R8 | Un défaut interne sous une famille qui le rendait en 4 ; Le même défaut sur deux familles ; Un défaut interne sous la sortie JSON | séquence, activité | archive `2026-12-15-answer-an-unforeseen-cli-failure-as-an-internal-error` | [`UnforeseenFailureExitCodeTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/UnforeseenFailureExitCodeTest.java)`#everyFamilyAnswersAnUnforeseenFailureWithTheInternalCodeAndCountsIt` ; [`CliInternalErrorCountTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/CliInternalErrorCountTest.java) |
| R8 | Un refus d'état garde son code | séquence | idem | [`MorpheusStateRefusalExitCodeTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusStateRefusalExitCodeTest.java) ; `UnforeseenFailureExitCodeTest#aRefusalOfAnotherCodeIsNotCountedOnAnyFamilyThatTakesOptions` ; `CliInternalErrorCountTest#aRefusalOfAnotherCodeIsNotCounted` |
| R8 | Un refus nommé de l'application garde le code 4 | activité | idem | `CliInternalErrorCountTest#aRefusalTheApplicationNamesIsAStateErrorAndIsNotCounted` (les six types) ; [`MorpheusPolicyCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/MorpheusPolicyCliTest.java)`#policyPackVersioningAndStaleCasAreVisibleOnCli` (révision périmée, code `4`) |
| R8 | (délégation, aucune copie de la classification) | — | idem | `CliArgumentBaseArchitectureTest#noCommandClassWritesAnExitCodeInTheCatchOfARuntimeFailure`, `#aCatchOfARuntimeFailureThatNamesAnExitCodeIsRecognisedAndAnotherIsNot` |
| R6 | Un préfixe propre réintroduit ; Une ligne d'information n'est pas un préfixe d'erreur | — | archive `2026-11-04-report-every-cli-failure-through-one-error-line` | [`CliArgumentBaseArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CliArgumentBaseArchitectureTest.java)`#noCliSourceButTheWriterOfTheErrorLineSpellsAnErrorPrefix`, `#aFamilyPrefixIsAnErrorPrefixAndAnInformationLineIsNot` |
| R2 | Global flags before the command | séquence | idem | **partielle** : [`BlankOptionValueRefusalTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/BlankOptionValueRefusalTest.java)`#aNonBlankLayoutIsStillAcceptedByEveryParser` ; `CliArgumentBaseArchitectureTest#noCliTypeButTheOwnerReadsTheCommandTokenFromTheRawArguments` ; aucun test unitaire de `GlobalArgs` |
| R3 | An undeclared option | séquence | idem | [`CommandOptionsTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/CommandOptionsTest.java)`#anUndeclaredOptionIsRefusedByNameBeforeItsValueIsRead` ; `CliOptionRefusalTableTest` |
| R3 | An option given twice | séquence | idem | `CommandOptionsTest#aSingleValuedOptionOrAFlagGivenTwiceIsRefused` ; `DuplicateOptionRefusalTest#aRepeatedCommandOptionIsRefusedNamingIt` |
| R3 | A flag and a value option on the same sub-command | — | idem | `CommandOptionsTest#aFlagAndAValueOptionAreReadWithoutAParserOfTheSubCommand` |
| R3 | A value option without a value | séquence | idem | `CommandOptionsTest#aValueOptionWithoutAValueIsRefused` ; `CliOptionRefusalTableTest` |
| R3 | A blank value | séquence | idem | `CommandOptionsTest#aBlankValueIsRefusedByTheOneDefinition` ; `BlankOptionValueRefusalTest#aBlankValueIsRefusedNamingItsOptionBeforeAnythingIsWritten` |
| R4 | A value that looks like an option | — | idem | `CliOptionRefusalTableTest` (colonne `dash-value`) |
| R4 | A declared difference | — | idem | `CliOptionRefusalTableTest#everyDeclaredDifferenceIsWhatTheSubCommandAnswers` (`DECLARED_DIFFERENCES`) |
| R5 | A new sub-command pastes the helpers | composants | idem | [`CliArgumentBaseArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CliArgumentBaseArchitectureTest.java)`#noCliTypeButTheOwnerReadsTheCommandTokenFromTheRawArguments`, `#noCliTypeButTheOwnerWritesTheErrorLine` ; la conversion d'un échec en texte : [`FailureTextOwnershipArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/FailureTextOwnershipArchitectureTest.java)`#noProductionMethodButTheTwoOwnersTurnsAFailureIntoText`, `#noMainSourceButTheOwnersSpellsTheConversion` |
| R5 | A second spelling of the format | — | idem | `CliArgumentBaseArchitectureTest#theErrorLineFormatIsSpelledInOneSourceFile` |
| R5 | A private option parser | composants | idem | [`CliOptionParsingRefusesUnknownOptionsTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CliOptionParsingRefusesUnknownOptionsTest.java)`#theOptionTokensOfEverySubCommandAreParsedByTheSharedParserOrANamedException` |

## Sources

- Décision : [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md).
- Règle du dépôt : `.claude/rules/architecture-cli-mcp.md`, section « `morpheus-cli` et `morpheus-mcp` ».
