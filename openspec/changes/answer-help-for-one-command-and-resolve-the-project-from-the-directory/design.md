# Conception : répondre à l'aide d'une commande et résoudre le projet depuis le répertoire

**Profil :** complet — deux comportements exécutables de la CLI changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `CliCommandPaths` déclare les chemins de commande (`PATHS`) et la table `FORMS_OF_A_COMMAND`
  (`--help`, `-h` vers `help` ; `--version` vers `version`) ; `MorpheusMain` l'interroge par `refusalOf(args)`, qui lit
  les mots par `commandWords`. `GlobalArgs#command` rend le mot de commande aux classes de capacité
  (`cli-argument-base` › The command token SHALL be read in one place).
- [EXISTANT VÉRIFIÉ] `MorpheusCli#dispatch` sert `help` par `printHelp`, qui écrit un bloc de texte puis les sections
  `MODES_AND_FAMILIES`. Les mots qui suivent `help` ne sont pas lus.
- [EXISTANT VÉRIFIÉ] `CommandOptions#parse` refuse une option non déclarée par `unknown option: <token>`.
- [EXISTANT VÉRIFIÉ] `CliCommandTranscriptTest` compare les sorties à des transcriptions sous
  `morpheus-cli/src/test/resources/com/morpheus/cli/transcripts/`.
- [EXISTANT VÉRIFIÉ] Chaque classe de capacité lit son projet par
  `ProjectSpecificationId.parse(options.required(OPT_PROJECT))` ; `ProjectWorkspace` relit ensuite `rootLocator`.
- [EXISTANT VÉRIFIÉ] Les propriétés système sont injectées dans `run(args, out, err, environment, properties)` : le
  répertoire courant (`user.dir`) est donc testable sans changer de répertoire.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `cli-command-help` | L'aide d'une commande n'imprime que ses lignes d'usage | D1, D2 |
| `cli-command-help` | `--help` après une commande répond par l'aide de cette commande | D3 |
| `cli-command-help` | L'aide d'une commande inconnue est refusée | D1 |
| `cli-project-resolution` | Une commande résout son projet depuis le répertoire courant quand `--project` est absent | D4, D5 |
| `cli-project-resolution` | Une résolution impossible ou ambiguë est refusée sans choix | D4 |
| `cli-project-resolution` | Une écriture à révision attendue exige `--project` | D6 |

## Composants et frontières

- `MorpheusCli` (branche de l'aide) : lit les mots qui suivent `help`, filtre ses propres lignes d'usage. Elle reste la
  seule classe à écrire un texte d'aide.
- `CliCommandPaths#commandWords` et `GlobalArgs#command` : reconnaissent `--help` ou `-h` placé après des mots de
  commande et rendent `help` suivi de ces mots. Lequel des deux porte la règle, pour qu'elle ne soit écrite qu'une fois,
  est à fixer en lisant le gate de `cli-argument-base`. Le lanceur ne décide rien après coup.
- **Cible** : `com.morpheus.cli.command.CliProjectSelection` (nom [PROPOSITION]) : rend l'identifiant du projet, explicite
  ou résolu. Les classes de capacité concernées l'appellent au lieu de `options.required(OPT_PROJECT)`.
- Frontières : `cli-argument-base` › A private copy of the argument base SHALL be refused (le résolveur est partagé, pas
  copié) ; `cli-technology-boundary` (lecture du répertoire courant par la propriété injectée, pas par un accès fichier
  nouveau) ; `adapter-capability-decomposition` (aucun cas d'usage dans une classe de distribution).

## Modèle de domaine et invariants

Sans objet : `ProjectStoreEntry` est lu tel quel.

## Traitements et interactions

Voir la séquence et la vue d'activité.

## États et transitions

Sans objet.

## Contrats d'interface

- `help [<mots de commande>]`, `<commande> --help`, `<commande> -h`.
- `--project` devient facultatif dans les lignes d'usage des commandes concernées : `[--project ID]`.
- Refus : par la ligne d'erreur commune (`CliErrorLine`), code d'usage.

## Persistance et intégrité

Sans objet : aucune écriture ; la résolution lit la liste des projets par `SpecificationKnowledgeStore#listProjects`.

## Transactions, concurrence et idempotence

Sans objet.

## Sécurité et isolation

La résolution ne lit aucun fichier du workspace : elle compare des chemins normalisés. Le message de refus nomme le
répertoire courant et des identifiants de projets, sur un poste local ; rien n'en sort par une surface distante.

## Gestion des erreurs et reprise

Refus avant toute lecture de snapshot. Aucune reprise.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Une lecture de la liste des projets de plus quand `--project` est absent. Pas de budget existant concerné ; aucun seuil
proposé.

## Compatibilité, migration et retour arrière

Tout appel aujourd'hui accepté garde sa sortie, sauf `morpheus help <mots>`, qui imprimait l'aide entière. Des appels
refusés deviennent acceptés. La transcription `help` gagne une ligne. Retour arrière sans perte.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quelles classes de la CLI portent l'aide et la résolution ? | CLI et câblage, Persistance | toutes | pages durables des deux capacités |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il pour `sync --help` ? | CLI et câblage | `cli-command-help` › `--help` après une commande répond par l'aide de cette commande | page durable `cli-command-help.md` |
| Activité ou décision | flowchart (activité) | Comment le projet d'une commande est-il déterminé ? | CLI et câblage | les trois exigences de `cli-project-resolution` | page durable `cli-project-resolution.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de domaine ni port nouveau | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : tout reste dans `morpheus-cli` | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : la table des exigences couvertes dit déjà qui peut quoi ; une vue la répéterait | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Quelles classes de la CLI portent l'aide et la résolution ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : toutes celles du changement

```mermaid
flowchart TB
    subgraph cli["CLI et câblage : morpheus-cli"]
        main["MorpheusMain"]
        paths["CliCommandPaths et GlobalArgs"]
        help["MorpheusCli : branche de l'aide"]
        caps["Classes de capacité : MorpheusRequirementCli, MorpheusProjectCli, ..."]
        options["CommandOptions"]
        selection["CliProjectSelection (cible)"]
    end
    subgraph application["Application"]
        store{{"port SpecificationKnowledgeStore"}}
    end
    main --> paths
    paths --> help
    paths --> caps
    caps --> options
    paths -.->|"commande --help devient help commande (cible)"| help
    caps -.->|"cible"| selection
    selection -.-> options
    selection -.->|"listProjects"| store
```

### Que se passe-t-il pour `sync --help` ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `cli-command-help` › `--help` après une commande répond par l'aide de cette commande

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant Main as MorpheusMain
    participant Paths as CliCommandPaths et GlobalArgs
    participant Help as MorpheusCli
    U->>Main: morpheus sync --help
    Main->>Paths: lire les mots de commande
    alt option globale sans valeur
        Paths-->>Main: refus d'usage
        Main-->>U: ligne d'erreur, aucune aide
    else mots de commande suivis de --help
        Paths-->>Main: help, sync
        Main->>Help: help sync
        alt chemin déclaré
            Help-->>U: lignes d'usage de sync, code 0
        else aucun chemin ne commence ainsi
            Help-->>U: erreur d'usage nommant les mots
        end
    end
```

`MorpheusProjectCli` n'est jamais appelé : ses options ne sont ni lues ni validées.

### Comment le projet d'une commande est-il déterminé ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les trois exigences de `cli-project-resolution`

```mermaid
flowchart TD
    debut(["Commande à portée de projet"]) --> explicite{"--project donné ?"}
    explicite -->|"oui"| utilise["Utiliser cet identifiant"]
    explicite -->|"non"| admis{"La commande admet la résolution ?"}
    admis -->|"non"| refusOption["Refus d'usage : --project is required"]
    admis -->|"oui"| candidats["Projets à racine file contenant le répertoire courant"]
    candidats --> combien{"Combien ?"}
    combien -->|"0"| refusAucun["Refus d'usage : aucun projet ne contient ce répertoire"]
    combien -->|"1"| utilise
    combien -->|"2 ou plus"| refusPlusieurs["Refus d'usage : identifiants candidats nommés"]
    utilise --> fin(["Commande exécutée"])
```

Aucune branche ne choisit entre deux candidats.

## Décisions

### D1 : l'aide d'une commande est un filtre des lignes d'usage existantes
- **Nature** : [PROPOSITION] (voir la question ouverte de la proposition)
- **Exigences servies** : `cli-command-help` › L'aide d'une commande n'imprime que ses lignes d'usage ; L'aide d'une commande inconnue est refusée
- **Choix** : la branche de l'aide retient, dans son propre texte, les lignes d'usage dont le chemin commence par les mots
  donnés. `public-surface-convergence` garantit déjà que chaque chemin déclaré a sa ligne.
- **Alternatives écartées** : un texte d'aide par classe de capacité (enfreint « écrite par la branche de l'aide
  seule ») ; une aide générée depuis `CommandOptions.Declared` (perd les formes `(--project ID | --portfolio ID)` et les
  valeurs énumérées que le texte porte).
- **Compromis** : les lignes explicatives des sections ne sont pas rendues.
- **ADR** : non concerné.

### D2 : l'aide générale reste comparée à l'octet
- **Nature** : [DÉCISION]
- **Exigences servies** : `cli-command-help` › L'aide d'une commande n'imprime que ses lignes d'usage (scénario « L'aide générale est inchangée »)
- **Choix** : une ligne d'usage `help [COMMAND ...]` est ajoutée au texte ; la transcription `help` est mise à jour une
  fois, dans la même PR, avec sa justification.
- **Alternatives écartées** : ne pas documenter la forme (l'aide ne dirait pas qu'elle existe).
- **Compromis** : un fichier de gouvernance de test change ; à justifier dans la description de la PR.
- **ADR** : non concerné.

### D3 : `--help` après une commande se lit là où le mot de commande est lu
- **Nature** : [DÉCISION]
- **Exigences servies** : `cli-command-help` › `--help` après une commande répond par l'aide de cette commande
- **Choix** : le lecteur du mot de commande rend `help` suivi des mots. `CommandOptions` reste inchangé.
- **Alternatives écartées** : déclarer `help` comme drapeau dans chaque `Declared` (autant de déclarations que de
  sous-commandes, et l'aide serait écrite par chaque classe) ; rattraper l'erreur `unknown option` dans le lanceur (décision après coup,
  interdite par l'exigence existante).
- **Compromis** : une valeur d'option égale à `--help` (par exemple `--query --help`) est lue comme une demande d'aide.
  `CommandOptions` refuse déjà une valeur qui commence par `--` (« requires a value ») : aucun appel accepté ne change.
  `-h` ne commence pas par `--` : placé juste après une option, il est une valeur acceptée et le reste.
- **Lecteur retenu** : `GlobalArgs`, que `CliCommandPaths` et toutes les classes de capacité interrogent.
- **ADR** : non concerné.

### D4 : un résolveur partagé, qui refuse l'ambiguïté
- **Nature** : [DÉCISION]
- **Exigences servies** : `cli-project-resolution` › Une commande résout son projet depuis le répertoire courant quand `--project` est absent ; Une résolution impossible ou ambiguë est refusée sans choix
- **Choix** : `CliProjectSelection` compare le répertoire courant normalisé et ses ancêtres aux racines `file:`.
- **Alternatives écartées** : retenir la racine la plus profonde (choix silencieux entre deux projets) ; un fichier
  marqueur dans le workspace (écrit dans le dépôt de l'utilisateur, et serait un contenu non fiable de plus à lire).
- **Compromis** : sous deux racines imbriquées, `--project` reste nécessaire.
- **ADR** : non concerné.

### D5 : le répertoire courant vient de la propriété injectée
- **Nature** : [DÉCISION]
- **Exigences servies** : `cli-project-resolution` › Une commande résout son projet depuis le répertoire courant quand `--project` est absent
- **Choix** : `user.dir` lu dans les `Properties` déjà passées à `run`.
- **Alternatives écartées** : `Path.of("")` (non testable sans changer le répertoire du processus de test).
- **Compromis** : aucun.
- **ADR** : non concerné.

### D6 : la liste des commandes qui admettent la résolution est déclarée
- **Nature** : [PROPOSITION]
- **Exigences servies** : `cli-project-resolution` › Une écriture à révision attendue exige `--project`
- **Choix** : chaque classe de capacité choisit d'appeler le résolveur ; un test tient la règle : une commande dont la ligne
  d'usage porte `--expected-revision`, `--confirm` ou `--portfolio` ne l'appelle pas. Assertion sur le texte d'usage,
  appariée à une assertion positive (au moins une commande l'appelle) ; intention : une mutation à révision attendue
  nomme toujours sa cible.
- **Alternatives écartées** : résolution partout (une mutation viserait le projet du répertoire où l'on se trouve par
  hasard).
- **`composition sync`** : écrit et n'est pas la commande `sync` que le mainteneur a nommée ; il garde `--project`
  obligatoire, et sa ligne d'usage le dit.
- **Compromis** : deux régimes à documenter dans `docs/user/CLI.md`.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `reason help` et `reason --help` sont servis par `MorpheusReasoningCli` | `MorpheusReasoningCli` (action `help`) | `adapter-capability-decomposition` › The embedded help of the CLI SHALL be written by the help branch alone, qui vise l'aide générale | l'aide générale gagne les lignes d'usage de `reason`, pour que `help reason` réponde ; le texte propre reste une exception nommée par la spec ; à trancher : rattacher à la branche de l'aide ou l'écrire comme exception nommée |
| L'aide embarquée range ses sections par jalon (« M26, opt-in », « M25 ») | `MorpheusCli#printHelp`, `MODES_AND_FAMILIES` | lecteur visé : utilisateur final | hors périmètre ; inscrit à la feuille de route |
| `docs/user/QUICKSTART.md` s'intitule « MORPHEUS 1.0 » et nomme l'installeur 1.0.0 | `docs/user/QUICKSTART.md` | version produit courante | à corriger par la tâche qui met ce guide à jour |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'aide d'une commande n'imprime que ses lignes d'usage | les trois scénarios | transcriptions `help-sync`, `help-policy` ; transcription `help` | à écrire ; existant mis à jour |
| `--help` après une commande … | les trois scénarios | `CliCommandTranscriptTest`, `MorpheusCliTest` | à écrire |
| L'aide d'une commande inconnue est refusée | les deux scénarios | `MorpheusCliTest` | à écrire |
| Une commande résout son projet … | les trois scénarios | tests de `CliProjectSelection` et d'une commande de bout en bout, `user.dir` injecté | à écrire |
| Une résolution impossible ou ambiguë … | les trois scénarios | tests de `CliProjectSelection` | à écrire |
| Une écriture à révision attendue exige `--project` | les deux scénarios | test de règle sur les lignes d'usage ; `MorpheusCliTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/cli-command-help.md` et `cli-project-resolution.md` (nouvelles, indexées) ;
`docs/user/CLI.md` ; `docs/user/QUICKSTART.md` (premier parcours sans UUID, titre et versions corrigés).

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- `sync` implicite : oui ; il ne publie que le projet qui contient le répertoire courant.
- Aide d'une commande : ses lignes d'usage seules.
