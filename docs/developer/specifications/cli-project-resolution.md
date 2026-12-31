# Projet d'une commande sans `--project` (`cli-project-resolution`)

Spec de référence : [`openspec/specs/cli-project-resolution/spec.md`](../../../openspec/specs/cli-project-resolution/spec.md)
· Changement archivé `2026-12-26-answer-help-for-one-command-and-resolve-the-project-from-the-directory`
· Relevé du 2026-12-25.

## Objet et périmètre

Comment une commande de la CLI trouve son projet quand `--project` est absent, et quand elle refuse de le deviner.

- **Acteurs** : utilisateur de la CLI `morpheus` placé dans le dossier d'un projet.
- **Inclus** : les commandes dont la ligne d'usage porte `[--project ID]`.
- **Exclus** : l'enregistrement d'un projet (voir [`project-provider-binding`](project-provider-binding.md)) ; les
  serveurs HTTP et MCP, où l'identifiant reste obligatoire.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une commande résout son projet depuis le répertoire courant quand `--project` est absent | le seul projet dont la racine locale est le répertoire courant ou un ancêtre ; même sortie qu'avec `--project` | `[EXIGENCE]` |
| R2 | Une résolution impossible ou ambiguë est refusée sans choix | erreur d'usage ; plusieurs candidats sont tous nommés | `[EXIGENCE]` |
| R3 | Une écriture à révision attendue exige `--project` | `--expected-revision`, `--confirm` ou `--portfolio` dans l'usage : jamais de résolution | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`com.morpheus.cli.command.CliProjectSelection`, `ProjectWorkspace.located`) :

- **Ordre** : les options sont lues et validées, puis la base est ouverte, puis le projet est résolu. Une autre option
  obligatoire absente est donc refusée la première.
- **`--project` donné** : l'identifiant est vérifié de même ; un projet absent est refusé en 3 avant toute autre lecture
  ([`named-entity-resolution`](named-entity-resolution.md)).
- **Répertoire courant** : la propriété `user.dir` du processus ; absente, la commande est refusée avant d'ouvrir la base.
- **Comparaison** : le chemin réel du répertoire et celui de chaque racine, liens et jonctions suivis, dans la casse que
  le système de fichiers donne aux noms. Elle se fait nom par nom : `/work/app-two` n'est pas sous `/work/app`.
- **Racine introuvable** : une racine supprimée ou illisible est comparée par son chemin absolu normalisé.
- **Racine écartée** : schéma autre que `file`, ou valeur qui n'est pas un chemin absolu de cette plateforme.
- **Aucun candidat** : `--project is required: no registered project has the current directory <dossier> under its root`.
- **Plusieurs candidats** (racines imbriquées, ou une même racine) : `--project is required: <n> registered projects have the
  current directory <dossier> under their root: <identifiants triés>`. La racine la plus profonde n'est pas préférée.

| Régime | Commandes |
|---|---|
| Résolvent | `sync`, `sync-status`, `requirements find`, `trace-requirement`, `changes list`, `changes get`, `constraints list`, `constraints evaluate`, `decisions list`, `tasks list`, `change-context`, `analyze-change`, `quality`, `composition status`, `composition conflicts`, `acceptance-criteria list`, `external-references list`, `external-references resolve`, `augmented-context requirement`, `augmented-context change`, `change-orchestration state`, `change-orchestration transition-check` |
| Exigent `--project` | `lifecycle apply`, `composition sync`, et toute commande qui admet `--portfolio` |

`composition sync` publie un état et n'est pas la commande `sync` : la résolution implicite ne lui est pas accordée.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles classes portent la résolution ? | CLI et câblage, Application | R1, R3 | [ci-dessous](#quelles-classes-portent-la-résolution-) |
| Activité | flowchart (activité, adaptation UML) | Comment le projet d'une commande est-il déterminé ? | CLI et câblage | R1, R2, R3 | [ci-dessous](#comment-le-projet-dune-commande-est-il-déterminé-) |

Non applicables : classes (aucun type du domaine) ; séquence (un seul appel, montré par l'activité) ; états et persistance
(rien n'est écrit) ; cas d'utilisation, déploiement et contexte (un seul acteur, un seul processus).

### Quelles classes portent la résolution ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R3.

```mermaid
flowchart LR
    K["classes de capacité<br/>qui résolvent"]
    X["classes de capacité<br/>qui exigent --project"]
    S["CliProjectSelection"]
    O["CommandOptions"]
    W["ProjectWorkspace<br/>chemin réel"]
    P{{"port SpecificationKnowledgeStore"}}
    K --> S
    X --> O
    S --> O
    S --> W
    S -->|"listProjects"| P
```

La résolution existe une fois. Elle ne lit aucun fichier d'un workspace.

### Comment le projet d'une commande est-il déterminé ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TD
    A(["commande à portée de projet"]) --> B{"--project donné ?"}
    B -->|"oui"| U["utiliser cet identifiant"]
    B -->|"non"| C{"la commande admet la résolution ?"}
    C -->|"non"| R1["refus d'usage : --project is required"]
    C -->|"oui"| D["projets à racine file qui contiennent le répertoire courant"]
    D --> E{"combien ?"}
    E -->|"0"| R2["refus d'usage : no registered project"]
    E -->|"1"| U
    E -->|"2 ou plus"| R3["refus d'usage : identifiants nommés"]
    U --> F(["commande exécutée"])
```

Aucune branche ne choisit entre deux candidats.

## Exécution observée

Relevé du 2026-12-25 sur `a1e0d8bbf`, avec le JAR `morpheus-cli-1.2.4-all.jar`, une base jetable (`--data-dir`) et ce dépôt
enregistré comme seul projet ; sous Linux, dans un clone en fins de ligne LF. Le répertoire courant est `docs/user`, sauf pour `quality`, lancé hors du dépôt.

| Commande | Windows | Linux |
|---|---|---|
| `sync --help` | code `0`, la seule ligne `sync [--project ID] [--revision REV] [--force] [--replace-composition]`, aucun dossier de données créé | code `0`, même ligne, aucun dossier de données créé |
| `sync` | code `0`, `published=true`, projet du dépôt | code `0`, `published=true`, projet du dépôt |
| `requirements find --query session` | code `0`, `total=3` | code `0`, `total=3` |
| `sync-status` | code `0`, `state=FRESH` | code `0`, `state=FRESH` |
| `quality` hors du dépôt | code `2`, `no registered project has the current directory …` | code `2`, même refus |
| `lifecycle apply …` sans `--project` | code `2`, `--project is required` | code `2`, même refus |

## Écarts et questions ouvertes

Aucun.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Depuis la racine du projet ; Depuis un sous-répertoire | activité | `2026-12-26-answer-help-for-one-command-and-resolve-the-project-from-the-directory` | [`CliProjectSelectionTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/CliProjectSelectionTest.java)`#theRootAndADirectoryThreeLevelsUnderItSelectTheProject` ; [`MorpheusHelpInvocationsParseTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusHelpInvocationsParseTest.java)`#aProjectTakenFromTheDirectoryGivesTheAnswerOfTheExplicitOne` (toutes les lectures) |
| R1 | `--project` explicite | activité | idem | `CliProjectSelectionTest#anExplicitProjectIsUsedWithoutConsultingTheCurrentDirectory` |
| R1 | (liens, jonctions, casse) | — | idem | `CliProjectSelectionTest#aDirectoryReachedThroughALinkIsUnderTheRootItLeadsTo`, `#theCaseOfAPathFollowsThePlatform` |
| R2 | Aucun projet ne contient le répertoire | activité | idem | `CliProjectSelectionTest#aDirectoryOutsideEveryRootIsRefusedNamingTheDirectory`, `#aRootIsComparedByWholeNamesAndTheParentOfARootIsNotUnderIt` |
| R2 | Deux racines imbriquées ; Deux projets sur une même racine | activité | idem | `CliProjectSelectionTest#nestedRootsAreRefusedNamingBothProjectsInTheOrderOfTheirIdentifiers`, `#twoProjectsOnOneRootAreRefusedNamingBoth` |
| R2 | Projet à racine non locale | activité | idem | `CliProjectSelectionTest#aRootThatIsNotAnAbsoluteLocalPathIsNoCandidate` |
| R3 | Mutation de cycle de vie sans projet | activité, composants | idem | `MorpheusHelpInvocationsParseTest#onlyTheLinesThatMakeTheProjectOptionalTakeItFromTheCurrentDirectory` |
| R3 | Synchronisation sans projet | activité | idem | `MorpheusHelpInvocationsParseTest#aProjectTakenFromTheDirectoryGivesTheAnswerOfTheExplicitOne` |

## Sources

- Décisions : [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md),
  [ARCH-0162](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md).
- Options et refus : [`cli-argument-base`](cli-argument-base.md) ; accès aux fichiers :
  [`cli-technology-boundary`](cli-technology-boundary.md).
