# Aide d'une commande de la CLI (`cli-command-help`)

Spec de référence : [`openspec/specs/cli-command-help/spec.md`](../../../openspec/specs/cli-command-help/spec.md)
· Changement archivé `2026-12-26-answer-help-for-one-command-and-resolve-the-project-from-the-directory`
· Relevé du 2026-12-25.

## Objet et périmètre

Ce que la CLI répond quand un utilisateur demande l'aide d'une commande.

- **Acteurs** : utilisateur de la CLI `morpheus`.
- **Déclencheurs** : `help <mots>`, `<mots> --help`, `<mots> -h`.
- **Inclus** : lignes d'usage rendues, refus d'un mot inconnu, reconnaissance de l'option d'aide.
- **Exclus** : le contenu de l'aide générale et l'existence d'une ligne par commande (voir
  [`public-surface-convergence`](public-surface-convergence.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'aide d'une commande n'imprime que ses lignes d'usage | lignes de l'aide générale dont le chemin commence par les mots, code `0`, aucune base ouverte | `[EXIGENCE]` |
| R2 | `--help` après une commande répond par l'aide de cette commande | même sortie que `help` suivi des mots ; les autres options ne sont pas lues ; rien n'est exécuté | `[EXIGENCE]` |
| R3 | L'aide d'une commande inconnue est refusée | erreur d'usage qui nomme les mots, sortie standard vide | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`MorpheusCli`, `CliCommandPaths`, `GlobalArgs`) :

- **Lignes rendues** : celles du bloc « Commands: » et celles qui commencent par `morpheus`, écrites comme dans l'aide
  générale et dans son ordre. Les lignes explicatives des sections n'en font pas partie. La comparaison se fait mot par
  mot : `help sync` ne rend pas `sync-status`, et `help policy pack versions` rend la ligne `policy pack get|versions`.
- **Mots acceptés** : un chemin déclaré par `CliCommandPaths` ou son début (`policy`, `server backup`). Sinon
  `unknown command: <mots>`, code `2`.
- **Option d'aide** : `GlobalArgs` rend `help` suivi des mots de la commande ; aucune classe de capacité ni aucun
  lanceur (`api`, `mcp`) ne voit la demande. `--json` ne change pas la sortie.
- **Valeur d'option** : `-h` placé juste après une option `--x` est la valeur de cette option
  (`requirements find --query -h` cherche `-h`). `--help` n'est jamais une valeur, parce que `CommandOptions` refuse une
  valeur qui commence par `--`. La valeur d'une option globale n'est jamais lue comme une demande d'aide :
  `--db --help` est refusé par `--db requires a value`.
- **Exception nommée** : `reason --help` rend, comme `reason help`, le texte de `MorpheusReasoningCli`, qui porte la
  grammaire de ses preuves. `help reason`, `reason -h` et `reason analyze --help` suivent la règle commune.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles classes portent l'aide d'une commande ? | CLI et câblage | R1, R2, R3 | [ci-dessous](#quelles-classes-portent-laide-dune-commande-) |
| Séquence | sequenceDiagram (UML) | Que se passe-t-il pour `sync --help` ? | CLI et câblage | R2, R3 | [ci-dessous](#que-se-passe-t-il-pour-sync---help-) |

Non applicables : classes et persistance (aucun type ni schéma) ; états (une invocation ne garde rien) ; activité (la
séquence montre toutes les branches) ; cas d'utilisation, déploiement et contexte (un seul acteur, un seul processus).

### Quelles classes portent l'aide d'une commande ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    M["MorpheusMain<br/>distribue"]
    G["GlobalArgs<br/>reconnaît l'option d'aide"]
    P["CliCommandPaths<br/>chemins déclarés"]
    H["MorpheusCli<br/>seul écrivain de l'aide"]
    L["lanceurs api et mcp"]
    K["classes de capacité"]
    M --> G
    M --> P
    P --> G
    L -->|"demande d'aide ?"| G
    M -->|"help et les mots"| H
    H -->|"mots déclarés ?"| P
    M -.->|"jamais pour une demande d'aide"| K
```

La reconnaissance est écrite une fois ; le texte vient de l'aide générale, filtrée.

### Que se passe-t-il pour `sync --help` ?

Type : séquence UML · Existant vérifié · Exigences R2, R3.

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant M as MorpheusMain
    participant G as GlobalArgs
    participant H as MorpheusCli
    U->>M: morpheus sync --help
    M->>G: lire le mot de commande
    alt option globale sans valeur
        M-->>U: ligne d'erreur d'usage, aucune aide
    else mots de commande suivis de l'option d'aide
        G-->>M: help sync
        M->>H: help sync
        alt chemin déclaré ou début d'un chemin
            H-->>U: lignes d'usage de sync, code 0
        else mots inconnus
            H-->>U: MORPHEUS error [2]: unknown command: <mots>
        end
    end
```

`MorpheusProjectCli` n'est pas appelé : ses options ne sont ni lues ni validées et la base n'est pas ouverte.

## Écarts et questions ouvertes

- `[QUESTION]` `reason --help` garde son propre texte. Le rattacher à la branche de l'aide demanderait d'y déplacer la
  grammaire des preuves.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Une commande à un mot ; Une famille de commandes | composants | `2026-12-26-answer-help-for-one-command-and-resolve-the-project-from-the-directory` | [`CliCommandTranscriptTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandTranscriptTest.java) (transcriptions `help-sync`, `help-policy`) ; [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#theHelpOfACommandIsItsUsageLinesAloneInTheOrderOfTheWholeHelp` |
| R1 | L'aide générale est inchangée | — | idem | `CliCommandTranscriptTest` (transcription `help`) |
| R2 | Option d'aide seule ; Option d'aide parmi d'autres | séquence | idem | `MorpheusCliTest#aHelpOptionAfterACommandAnswersItsHelpAndRunsNothing`, `#aRequestForTheHelpOfALauncherStartsNoServer` |
| R2 | Option globale sans valeur ; Valeur d'option égale à `-h` | séquence | idem | `MorpheusCliTest#aHelpOptionGivenAsAValueDoesNotAskForTheHelp` |
| R2 | Aide propre à `reason` | — | idem | `MorpheusCliTest#theHelpOfTheReasoningFamilyKeepsItsOwnTextForItsOwnForms` |
| R3 | Mot inconnu | séquence | idem | `CliCommandTranscriptTest` (transcription `help-unknown`) ; `MorpheusCliTest#theHelpOfAnUnknownCommandIsRefusedNamingItsWordsWithoutTheWholeHelp` |
| R3 | Aide demandée en JSON | — | idem | `MorpheusCliTest#theHelpOfACommandIsTheSameTextUnderTheJsonOption` |

## Sources

- Décisions : [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md).
- Lecture du jeton de commande : [`cli-argument-base`](cli-argument-base.md).
