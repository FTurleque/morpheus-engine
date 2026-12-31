# Aide d'une commande de la CLI (`cli-command-help`)

Spec de référence : [`openspec/specs/cli-command-help/spec.md`](../../../openspec/specs/cli-command-help/spec.md)
· Changement archivé `2026-12-26-answer-help-for-one-command-and-resolve-the-project-from-the-directory`
· Relevé du 2026-12-25.

## Objet et périmètre

Ce que la CLI répond quand un utilisateur demande l'aide d'une commande, et ce qui tient une ligne d'usage égale aux
options de sa commande.

- **Acteurs** : utilisateur de la CLI `morpheus`.
- **Déclencheurs** : `help <mots>`, `<mots> --help`, `<mots> -h` ; la construction du projet pour le contrôle des
  options.
- **Inclus** : lignes d'usage rendues, refus d'un mot inconnu, reconnaissance de l'option d'aide, options portées par une
  ligne d'usage (changement `2026-12-30-keep-command-help-equal-to-its-options`).
- **Exclus** : l'existence d'une ligne par commande (voir
  [`public-surface-convergence`](public-surface-convergence.md)) et le reste du texte de l'aide générale.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'aide d'une commande n'imprime que ses lignes d'usage | lignes de l'aide générale dont le chemin commence par les mots, code `0`, aucune base ouverte | `[EXIGENCE]` |
| R2 | `--help` après une commande répond par l'aide de cette commande | même sortie que `help` suivi des mots ; les autres options ne sont pas lues ; rien n'est exécuté | `[EXIGENCE]` |
| R3 | L'aide d'une commande inconnue est refusée | erreur d'usage qui nomme les mots, sortie standard vide | `[EXIGENCE]` |
| R4 | Une option acceptée par une commande figure sur sa ligne d'usage | le build échoue en nommant la ligne et l'option ; un contrôle qui n'essaie rien échoue | `[EXIGENCE]` |
| R5 | Une option facultative d'une ligne d'usage est acceptée par sa commande | le build échoue en nommant la ligne, l'option et le refus | `[EXIGENCE]` |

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

`[EXISTANT VÉRIFIÉ]` (`MorpheusHelpInvocationsParseTest`) :

- **Verdict** : la commande documentée est lancée sur un store vide avec une option ajoutée. Les lanceurs `api` et `mcp`
  sont jugés par leur parseur.
- **Option entre crochets** : elle ne doit pas être refusée par le code `2`. `--abandonment-reason` et
  `--from-abandonment-reason` sont essayées avec l'état `ABANDONED` qu'elles expliquent. Aucun adaptateur de
  raisonnement n'est livré : le refus d'un adaptateur inconnu prouve que `--adapter` est lue.
- **`[query options]`** : vaut les options entre crochets de la ligne `query execute`. Tout autre renvoi fait échouer le
  contrôle.
- **Option absente de la ligne** : le vocabulaire réunit les options qu'écrit l'aide et celles des tables d'options par
  action. La commande doit refuser l'option elle-même ; un refus qui porte sur sa valeur compte comme une option lue.
- **Non jugés** : les options globales, `[layout]`, les commandes d'aide, et `--remote` sur la ligne `api` locale, qui
  désigne l'autre ligne.
- **Limite** : une option acceptée qu'aucune table ne déclare et que l'aide n'écrit nulle part n'est pas essayée.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles classes portent l'aide d'une commande ? | CLI et câblage | R1, R2, R3 | [ci-dessous](#quelles-classes-portent-laide-dune-commande-) |
| Séquence | sequenceDiagram (UML) | Que se passe-t-il pour `sync --help` ? | CLI et câblage | R2, R3 | [ci-dessous](#que-se-passe-t-il-pour-sync---help-) |
| Composants | flowchart (composants, adaptation UML) | Quels éléments relient l'aide aux options ? | CLI et câblage ; Gates et preuves | R4, R5 | [ci-dessous](#quels-éléments-relient-laide-aux-options-) |
| Activité | flowchart (activité, adaptation UML) | Comment une option est-elle jugée ? | Gates et preuves | R4, R5 | [ci-dessous](#comment-une-option-est-elle-jugée-) |

Non applicables : classes et persistance (aucun type ni schéma) ; états (une invocation ne garde rien) ; cas
d'utilisation, déploiement et contexte (un seul acteur, un seul processus).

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

### Quels éléments relient l'aide aux options ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R4, R5.

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        aide["MorpheusCli : texte d'aide"]
        opt["CommandOptions"]
        fam["Classes de capacité : tables d'options"]
        lan["Parseurs des lanceurs api et mcp"]
    end
    subgraph gates["Gates et preuves"]
        g["MorpheusHelpInvocationsParseTest"]
        tr["CliCommandTranscriptTest"]
    end
    fam --> opt
    g -->|"lit"| aide
    g -->|"lance"| fam
    g -->|"lance"| lan
    g -->|"complète le vocabulaire"| fam
    tr -->|"fige"| aide
```

Les tables d'options par action nourrissent le vocabulaire essayé ; le verdict vient de la commande lancée.

### Comment une option est-elle jugée ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigences R4, R5.

```mermaid
flowchart TD
    a(["Commande documentée et option"]) --> b{"Option globale, ou commande d'aide ?"}
    b -->|"oui"| c["Non jugée"]
    b -->|"non"| d{"Où l'option est-elle écrite ?"}
    d -->|"obligatoire sur la ligne"| e["Exercée par l'invocation documentée"]
    d -->|"entre crochets"| f["Lancer avec l'option"]
    d -->|"absente de la ligne"| g["Lancer avec l'option"]
    f --> h{"Code 2 ?"}
    h -->|"oui"| i["Échec : option documentée et refusée"]
    h -->|"non"| j["Conforme"]
    g --> k{"L'option elle-même est-elle refusée ?"}
    k -->|"oui"| j
    k -->|"non"| l["Échec : option acceptée et non documentée"]
```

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
| R4 | L'aide de la révision courante est complète | composants, activité | `2026-12-30-keep-command-help-equal-to-its-options` 1.1 | [`MorpheusHelpInvocationsParseTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusHelpInvocationsParseTest.java)`#noCommandAcceptsAnOptionItsUsageLineDoesNotCarry` |
| R4 | Une option acceptée manque à la ligne | activité | 1.1 | `MorpheusHelpInvocationsParseTest#theGuardNamesTheOptionsAUsageLineLeavesOut` |
| R4 | L'aide de la lecture du journal des politiques montre sa pagination | — | 1.3 | `CliCommandTranscriptTest` (transcriptions `help`, `help-policy`) ; `MorpheusCliTest#theHelpOfThePolicyAuditShowsItsPagination` |
| R4 | Aucune option n'est essayée | — | 1.1 | `MorpheusHelpInvocationsParseTest#theGuardRefusesAHelpItReadsNoOptionFrom` |
| R5 | Les options facultatives de la révision courante sont acceptées | composants, activité | 1.2 | `MorpheusHelpInvocationsParseTest#everyBracketedOptionOfTheHelpIsAccepted` |
| R5 | Une option facultative documentée n'existe pas | activité | 1.2 | `MorpheusHelpInvocationsParseTest#theGuardRefusesABracketedOptionTheCommandDoesNotKnow` |
| R5 | Une option dépend d'une autre | — | 1.2 | `MorpheusHelpInvocationsParseTest#theReasonOfAnAbandonmentIsTriedWithTheStateThatAcceptsIt` |
| R5 | Un groupe d'options est écrit par renvoi | — | 1.2 | `MorpheusHelpInvocationsParseTest#theQueryOptionsReferenceStandsForTheOptionsOfTheQueryLine`, `#theGuardRefusesAReferenceTheHelpDoesNotDescribe` |

## Sources

- Décisions : [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md).
- Lecture du jeton de commande : [`cli-argument-base`](cli-argument-base.md).
