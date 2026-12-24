# Localisation de la racine du dépôt par les tests (`repository-root-location`)

Spec de référence : [`openspec/specs/repository-root-location/spec.md`](../../../openspec/specs/repository-root-location/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Un test qui lit des fichiers du dépôt doit savoir où est la racine. Chaque module de test a une seule classe qui la
trouve, `RepositoryRoot`, et les suites qui parcourent tout l'arbre passent par une seule classe, `RepositoryTree`, qui
écarte les copies du dépôt. Des localisateurs privés collés sous plusieurs noms et avec plusieurs ancres avaient fait
dériver les modules ; le gate refuse maintenant la copie.

- **Acteurs** : auteur d'un test ; exécution depuis Surefire (répertoire du module), l'IDE (racine ou en dessous) ou un
  worktree imbriqué dans un autre checkout.
- **Inclus** : le propriétaire de chaque module de test, son message d'échec, le refus d'un localisateur privé, la
  concordance des propriétaires entre modules, le parcours de tout le dépôt.
- **Exclus** : le contenu des fixtures M0 (seule leur résolution passe par le propriétaire).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A test module SHALL locate the repository root through one owner | une classe par module de test, une ancre documentée, trouvée depuis le module, la racine ou dessous | `[EXIGENCE]` |
| R2 | A failed location SHALL say where it started and what it looked for | échec non vérifié nommant le répertoire de départ et l'ancre | `[EXIGENCE]` |
| R3 | A private repository locator SHALL be refused | toute méthode qui remonte du répertoire de travail est refusée, nom quelconque, avec fichier et méthode | `[EXIGENCE]` |
| R4 | The owners of different modules SHALL stay in step | ancre et libellé d'échec identiques entre propriétaires | `[EXIGENCE]` |
| R5 | A walk of the whole repository SHALL go through one owner that skips copies of the repository | sorties générées, `.claude/worktrees` et tout répertoire portant son `.git` écartés ; liens non suivis ; reste de `.claude` lu | `[EXIGENCE]` |
| R6 | A validator SHALL read only the POMs and the Surefire reports of the modules the root POM declares | un validateur lit `<racine>/<module déclaré>/target/surefire-reports` et compte les POM que Git suit, sans parcourir la racine ; aucune copie de travail n'est lue | `[EXIGENCE]` |

## Comportement détaillé

- **Ancre** `[EXISTANT VÉRIFIÉ]` : la racine est l'ancêtre le plus proche du répertoire de travail dont le `pom.xml`
  contient `<modules>`, déclaré dans la constante `ANCHOR` (`a pom.xml that declares <modules>`) de
  [`RepositoryRoot`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RepositoryRoot.java).
  Un POM de module nomme le reactor comme parent mais ne déclare aucun module : il n'est jamais pris pour la racine.
  Un worktree imbriqué est trouvé avant le checkout qui le contient.
- **Échec** `[EXISTANT VÉRIFIÉ]` : `IllegalStateException` (non vérifiée) de message `no ancestor of <départ> has <ancre>` ;
  `locate()` ne déclare aucune clause `throws`. `fixture(name)` refuse une fixture absente par son chemin.
- **Propriétaires** `[EXISTANT VÉRIFIÉ]` : des copies volontaires, une par module de test (liste `OWNERS` de
  `RepositoryRootOwnershipTest`), non partagées par un module de plus ni par une arête de dépendance entre modules de
  test. `theOwnersStayInStep` compare l'ancre et tout le texte de la classe à partir de `CORE_START`.
- **Refus d'un localisateur privé** `[EXISTANT VÉRIFIÉ]` : le scan cherche une forme, pas un nom : une méthode dont le corps
  part du répertoire de travail et remonte par les parents. Les commentaires et le contenu des chaînes sont blanchis.
  Les climbs d'un autre usage sont listés par nom avec leur raison (`OTHER_PURPOSE_CLIMBS`, vide).
- **Parcours** `[EXISTANT VÉRIFIÉ]` : `RepositoryTree.files(root)` écarte `.git`, `target`, `dist`,
  `validation-output`, `node_modules`, `.idea`, `.claude/worktrees` et tout répertoire (hors racine) qui porte un `.git`,
  fichier ou répertoire ; le fichier `.git` de la racine n'est pas rendu ; le reste de `.claude` est lu.
  `RepositoryTreeOwnershipTest` refuse un parcours de la racine ailleurs que dans le propriétaire, en nommant source et
  ligne.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Comment un test trouve-t-il la racine, et quand échoue-t-il ? | Gates et preuves | R1, R2 | [ci-dessous](#comment-un-test-trouve-t-il-la-racine-et-quand-échoue-t-il-) |
| Composants | flowchart (composants, adaptation UML) | Que lit un validateur ? | Gates et preuves | R6 | [ci-dessous](#que-lit-un-validateur-) |
| Composants | flowchart (composants, adaptation UML) | Qui garde quoi ? | Gates et preuves | R3, R4, R5 | [ci-dessous](#qui-garde-quoi-) |
| Activité | flowchart (activité, adaptation UML) | Quelle entrée de l'arbre `RepositoryTree` rend-il ? | Gates et preuves | R5 | [ci-dessous](#quelle-entrée-de-larbre-repositorytree-rend-il-) |

Non applicables : séquence (aucun dialogue entre composants : des fonctions statiques lues par les tests) ; classes (deux classes utilitaires sans état ni relation) ; états (aucun cycle de vie) ; persistance (aucune table) ; paquets (les copies de `RepositoryRoot` évitent justement toute arête entre modules de test ; leur liste est la constante `OWNERS`) ; cas d'utilisation (aucune surface publique) ; déploiement (aucun processus) ; contexte (aucun système externe).

### Comment un test trouve-t-il la racine, et quand échoue-t-il ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`RepositoryRoot.from`) · Exigences R1, R2.

```mermaid
flowchart TD
    A["Répertoire de travail<br/>(module, racine ou dessous)"] --> B{"pom.xml présent<br/>et déclare un bloc modules ?"}
    B -- "oui" --> R["Racine trouvée<br/>(la plus proche : un worktree imbriqué gagne)"]
    B -- "non" --> C{"Parent existe ?"}
    C -- "oui" --> B
    C -- "non" --> E["IllegalStateException :<br/>no ancestor of départ has ancre"]
```

La remontée s'arrête au premier POM qui déclare des modules : un POM de module ne suffit pas, et un worktree imbriqué est trouvé
avant le checkout qui le contient.

### Que lit un validateur ?

Type : flowchart (composants, adaptation UML) · Existant vérifié (`scripts/lib/surefire-totals.sh`, `scripts/lib/Get-SurefireTotals.ps1`) · Exigence R6.

```mermaid
flowchart LR
    P[pom.xml racine] -->|modules déclarés| M[racine/module/target/surefire-reports]
    M --> L[bibliothèque de scripts/lib, une par langage]
    L --> V[comparaison aux clés du validateur]
    W[.claude/worktrees/x/.../TEST-*.xml] -.jamais lu.-> L
```

Le POM racine donne la liste des répertoires lus : une copie de travail n'est pas écartée par un filtre, elle n'est jamais
cherchée. Le trait pointillé marque ce chemin absent.

### Qui garde quoi ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R3, R4, R5.

```mermaid
flowchart LR
    O1["RepositoryRootOwnershipTest<br/>noTestSourceLocatesTheRepositoryOnItsOwn"] -->|"refuse une remontée privée (R3)"| S["Sources de test<br/>de tous les modules"]
    O2["RepositoryRootOwnershipTest<br/>theOwnersStayInStep"] -->|"ancre et texte identiques (R4)"| P["Les RepositoryRoot de chaque module"]
    O3["RepositoryTreeOwnershipTest<br/>noTestSourceWalksTheRepositoryRootOutsideTheOwner"] -->|"refuse un parcours de la racine (R5)"| S
    T["RepositoryTree.files"] -->|"écarte copies et sorties générées (R5)"| W["Arbre du dépôt"]
```

Chaque test garde une dérive : une remontée privée, une copie modifiée seule, un parcours privé de la racine. Les trois lisent la
source des tests, pas leur exécution.

### Quelle entrée de l'arbre `RepositoryTree` rend-il ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`RepositoryTree.files`) · Exigence R5.

```mermaid
flowchart TD
    A["Entrée rencontrée par<br/>Files.walkFileTree(racine)"] --> D{"Répertoire ?"}
    D -- "oui" --> R{"Est la racine ?"}
    R -- "oui" --> E["Parcouru"]
    R -- "non" --> G{"Nom dans GENERATED<br/>(target, dist, validation-output…) ?"}
    G -- "oui" --> X["Sous-arbre écarté"]
    G -- "non" --> W{".claude/worktrees ?"}
    W -- "oui" --> X
    W -- "non" --> C{"Porte son propre .git,<br/>fichier ou répertoire ?"}
    C -- "oui" --> X
    C -- "non" --> E
    D -- "non" --> F{"Fichier régulier,<br/>autre que .git ?"}
    F -- "non" --> N["Non rendu<br/>(lien symbolique compris)"]
    F -- "oui" --> L["Rendu dans la liste triée"]
```

La racine échappe aux trois exclusions : la suite tourne donc aussi dans un worktree, dont le `.git` est un fichier. Le reste de
`.claude` (hooks, règles) est lu, seul `.claude/worktrees` est écarté.

## Écarts et questions ouvertes

- **Preuve manquante (R2)** : « no test method needs a checked exception clause because of the location » n'est
  vérifié par aucun test ; il résulte de la signature de `locate()` (aucun `throws`).
- **Preuve manquante (R5)** : « MUST NOT follow symbolic links » est écrit dans la Javadoc de `RepositoryTree` et tenu
  par l'absence d'option de suivi dans `Files.walkFileTree`, mais aucun test ne plante un lien symbolique.
- `[EXISTANT VÉRIFIÉ]` **Ancre lue en sous-chaîne** : `from` accepte tout ancêtre dont le `pom.xml` contient le texte
  `<modules>`, y compris dans un commentaire. Non écrit dans la spec.
- `[EXISTANT VÉRIFIÉ]` **R1, « every test class of that module »** : la règle réelle (`noTestSourceLocatesTheRepositoryOnItsOwn`)
  refuse une remontée privée ; elle ne prouve pas qu'une classe de test lit la racine par le propriétaire.
- `[EXISTANT VÉRIFIÉ]` **Modules couverts** : la liste `OWNERS` est écrite à la main ; un module de test supplémentaire
  qui lirait le dépôt n'y entre qu'en y étant ajouté. `theScanCoversEveryTestModuleAndReachesEachOwner` garde le scan, pas la liste.

## Traçabilité

Tests : [`RepositoryRootTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RepositoryRootTest.java),
[`RepositoryRootOwnershipTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RepositoryRootOwnershipTest.java),
[`RepositoryTreeOwnershipTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RepositoryTreeOwnershipTest.java).

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A suite run from its module directory | premier organigramme | archive `2026-10-30-locate-the-repository-root-once-per-test-module` | `RepositoryRootTest#theRootIsFoundFromAModuleDirectory` |
| R1 | A suite run from the repository root | idem | idem | `RepositoryRootTest#theRootIsFoundFromItself` ; `#theRootIsFoundFromADirectoryNestedBelowAModule` |
| R1 | A nested checkout | idem | idem | `RepositoryRootTest#aWorktreeNestedInAnotherCheckoutIsItsOwnRoot` ; `#theRepositoryTheseTestsRunInIsTheNearestReactorAboveTheWorkingDirectory` |
| R2 | A test run outside the repository | idem | idem | `RepositoryRootTest#aDirectoryWithNoRepositoryAboveItIsRefusedNamingTheStartAndTheAnchor` ; la clause `throws` : **preuve manquante** |
| R3 | A new suite pastes the locator | « Qui garde quoi ? » | idem | `RepositoryRootOwnershipTest#noTestSourceLocatesTheRepositoryOnItsOwn` ; `#everyNamedOtherPurposeClimbStillClimbs` |
| R3 | A renamed copy | idem | idem | `RepositoryRootOwnershipTest#theShapeIsFoundWhateverTheMethodIsCalled` ; `#neitherAStartWithoutAClimbNorAClimbInACommentOrAStringIsALocator` |
| R3 | A fixture locator | idem | idem | `RepositoryRootOwnershipTest#theShapeIsFoundWhateverTheMethodIsCalled` (cas du climb borné vers les fixtures) ; `RepositoryRootTest#aFixtureIsResolvedUnderTheRootAndAMissingOneIsRefusedByItsPath` pour la résolution |
| R4 | One owner is edited alone | idem | idem | `RepositoryRootOwnershipTest#theOwnersStayInStep` ; `#theScanCoversEveryTestModuleAndReachesEachOwner` |
| R5 | A workspace copy sits under the root | « Quelle entrée de l'arbre… » | archive `2026-11-04-record-the-sprint-15-medium-decisions` | `RepositoryTreeOwnershipTest#theWalkLeavesOutAWorkspaceCopyUnderClaudeWorktrees` |
| R5 | A nested checkout elsewhere in the tree | idem | idem | `RepositoryTreeOwnershipTest#theWalkLeavesOutANestedCheckoutWhereverItIsAndTheGeneratedTrees` ; `#aRootThatIsItselfAWorktreeIsWalked` |
| R5 | Generated output is left out and the rest of `.claude` is read | idem | idem | `RepositoryTreeOwnershipTest#theWalkLeavesOutANestedCheckoutWhereverItIsAndTheGeneratedTrees` (sorties générées) ; `#theWalkLeavesOutAWorkspaceCopyUnderClaudeWorktrees` (`.claude/hooks` rendu) |
| R5 | A test walks the root itself | « Qui garde quoi ? » | idem | `RepositoryTreeOwnershipTest#noTestSourceWalksTheRepositoryRootOutsideTheOwner` ; `#aWalkOfTheRootIsFoundWhateverItsShape` ; `#aWalkBelowTheRootOrOfAnotherTreeIsNotAWalkOfTheRoot` ; `#theScanSeesTheOwnerAndEveryTestModule`. Liens symboliques : **preuve manquante** |
| R6 | A workspace copy does not fail D2 | diagramme « Que lit un validateur ? » | archive `2026-12-16-count-presence-once-from-the-declared-modules` | `test_validator_verdicts.py#test_a_copy_of_the_repository_under_claude_worktrees_is_not_counted` (`validate-d2` et `validate-m21`, `.sh` et `.ps1` ; rouge sur les quatre anciens validateurs, vert ensuite) ; `test_validator_entry_refusals.py#test_a_copy_of_the_repository_under_claude_worktrees_adds_no_pom_to_the_count` (`r2`, `r3`) |
| R6 | The executions of a copy do not hide a drop | idem | idem | même méthode de verdicts, copie qui porte un échec |
| R6 | A module that produced no report is not filled from elsewhere | idem | idem | `test_surefire_totals.py` (cas « module sans rapports », « répertoire non déclaré », « répertoire imbriqué ») |
| R6 | A recursive walk of the root in a script is refused | idem | idem | `RepositoryTreeOwnershipTest#noScriptWalksTheRepositoryRootToFindItsReports` ; violation plantée (`root.rglob(` dans `validate-m22.sh`, `Get-ChildItem -Recurse` dans `validate-d2.ps1`), refus qui nomme script et ligne, puis retour arrière |

## Sources

- Règle de dépôt : `.claude/rules/testing.md` (« Trouver la racine du dépôt… », « Parcourir tout l'arbre du dépôt… »).
- Classe du parcours : [`RepositoryTree`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RepositoryTree.java).
- Pages liées : [`reactor-module-documentation.md`](reactor-module-documentation.md), [`repository-credential-hygiene.md`](repository-credential-hygiene.md).
