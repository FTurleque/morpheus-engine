# Guide de mise à niveau et schéma SQLite (`schema-upgrade-guidance`)

Spec de référence : [`openspec/specs/schema-upgrade-guidance/spec.md`](../../../openspec/specs/schema-upgrade-guidance/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Quand une version de MORPHEUS fait avancer le schéma SQLite, l'opérateur lit un guide `docs/user/UPGRADE_*.md`. Cette
capacité dit ce que ce guide affirme (schéma atteint, sauvegarde obligatoire, retour arrière, refus d'un programme plus
ancien) et comment chaque affirmation est tenue égale au code par un test.

- **Acteurs** : l'opérateur qui met à niveau ; le mainteneur qui ajoute une migration ou ouvre une version.
- **Inclus** : le dernier guide, les guides antérieurs (bandeau), le guide qui quitte 1.2.0, le lien entre version du
  reactor, niveau de schéma de la dernière release et guide le plus récent.
- **Exclus** : la migration elle-même et sa preuve (capacités `sqlite-schema-history` et `released-schema-upgrade`),
  la commande `server backup` (code du store SQLite).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The latest upgrade guide SHALL state the schema version the code supports | le dernier guide énonce `V0NN` égal à `SUPPORTED_SCHEMA_VERSION` | `[EXIGENCE]` |
| R2 | The latest upgrade guide SHALL make the pre-upgrade backup mandatory and say which program takes it | sauvegarde avant l'installation, prise avec la version déjà installée | `[EXIGENCE]` |
| R3 | The latest upgrade guide SHALL describe the way back and quote the refusal an older program gives | restauration hors ligne, citation exacte du refus | `[EXIGENCE]` |
| R4 | The guide that leaves 1.2.0 SHALL say that 1.2.0 does not refuse a migrated database | `UPGRADE_1_2_1.md` interdit de démarrer 1.2.0 sur une base migrée | `[EXIGENCE]` |
| R5 | An earlier upgrade guide SHALL name the release it describes and point to the latest guide | bandeau d'ouverture avec lien vers le dernier guide | `[EXIGENCE]` |
| R6 | The reactor version SHALL follow the schema past the last release | pas de migration sans version ouverte ; pas de guide en avance sur le reactor | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Source des valeurs : le niveau de schéma est la constante
`SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`
([source](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteSchemaManager.java)) ;
la version du reactor est la balise `<version>` du `pom.xml` racine ; les niveaux livrés par les versions publiées sont
dans [`released-schema-levels.properties`](../../../morpheus-store-sqlite/src/test/resources/released-schema-levels.properties).
Aucune de ces valeurs n'est recopiée ici.

| Contrôle | Ce que le test lit | Message d'échec |
|---|---|---|
| Schéma atteint (R1) | le plus haut `V0NN` (trois chiffres) de tout le contenu du dernier guide, comparé à la constante | nomme le guide, le plus haut `V0NN` trouvé et la constante |
| Sauvegarde (R2) | section `## Sauvegarde obligatoire` avant `## Installation`, contenant `server backup create`, `server backup verify`, « avec la version déjà installée », « au schéma du programme qui l'exécute » ; aucun motif `sauvegarde[^.\n]*souhait` dans le guide | nomme le guide et la phrase attendue |
| Retour (R3) | la source du store contient `is newer than supported`, le guide la cite, la section `## Retour` nomme `server restore` et `--confirm` | idem |
| 1.2.0 (R4) | `UPGRADE_1_2_1.md`, lu par son nom : « 1.2.0 ne refuse pas une base migrée », « Ne jamais démarrer 1.2.0 sur une base que 1.2.1 a ouverte », `backup schema version` | idem |
| Bandeau (R5) | les 12 premières lignes de chaque guide autre que le dernier contiennent `](<dernier guide>)` | nomme le guide sans lien |
| Version (R6) | compare version du reactor, dernier guide, constante de schéma et plus haut niveau déclaré publié | « still carries », « has not opened », « write UPGRADE_… » |

`[EXISTANT VÉRIFIÉ]` Le refus d'une base plus récente que le programme est produit par `SqliteSchemaManager.rejectFutureSchema`
(`SQLite schema version <N> is newer than supported <M>`), et celui d'une sauvegarde plus récente par
`SqliteServerMaintenance` (`backup schema version <N> is newer than supported <M>`).

`[EXISTANT VÉRIFIÉ]` Le « dernier guide » est celui dont la version, comparée numériquement composante par composante
(`1.10` après `1.9`), est la plus haute parmi les noms `UPGRADE_*.md` de `docs/user/`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Quelles sources le test compare-t-il ? | Gates et preuves ; Persistance | R1 à R6 | ci-dessous |
| Activité | flowchart | Quand le build refuse-t-il la documentation de mise à niveau ? | Gates et preuves | R1 à R6 | ci-dessous |
| Séquence | sequenceDiagram | Que vit l'opérateur qui met à niveau, puis revient en arrière ? | CLI et câblage ; Persistance | R2, R3 | ci-dessous |

Non applicables : classes (aucun type du domaine ni port : le guide est un fichier Markdown lu par un test) ; états (un guide n'a que deux
situations, dernier ou antérieur, que l'activité couvre) ; persistance (aucune table propre ; le registre est montré par
[`sqlite-schema-history`](sqlite-schema-history.md)) ; cas d'utilisation (un seul acteur, dont la séquence montre le
parcours) ; paquets, contexte et déploiement (aucune frontière de module, aucun système externe, aucun nœud en jeu).

### Quelles sources le test compare-t-il ?

Type : diagramme de composants (flowchart) · Existant vérifié dans `UpgradeGuideCoherenceTest` · Exigences R1 à R6.

```mermaid
flowchart LR
    subgraph docs["docs/user"]
        latest["dernier guide UPGRADE_*.md"]
        earlier["guides antérieurs"]
        leaving["UPGRADE_1_2_1.md, lu par son nom"]
    end
    subgraph code["Persistance"]
        manager["SqliteSchemaManager : SUPPORTED_SCHEMA_VERSION et texte du refus"]
        levels["released-schema-levels.properties"]
    end
    pom["pom.xml racine : version du reactor"]
    test["UpgradeGuideCoherenceTest"]
    test -->|"R1, R2, R3"| latest
    test -->|"R4"| leaving
    test -->|"R5"| earlier
    test -->|"R1, R3"| manager
    test -->|"R6"| levels
    test -->|"R6"| pom
```

Le guide est la seule source rédigée ; le niveau de schéma, le texte du refus et la version sont lus à leur source à chaque
exécution.

### Quand le build refuse-t-il la documentation de mise à niveau ?

Type : diagramme d'activité (flowchart) · Existant vérifié dans `UpgradeGuideCoherenceTest#versionProblems` et dans les
contrôles de contenu · Exigences R1 à R6.

```mermaid
flowchart TD
    S["Tests de cohérence, indépendants les uns des autres"] --> A{"Dernier guide plus récent que le reactor ?"}
    A -->|"oui"| E1["Échec : version non ouverte (R6)"]
    S --> Q{"Schéma supporté au-dessus du niveau de la dernière release ?"}
    Q -->|"non"| P["Aucun nouveau guide exigé"]
    Q -->|"oui"| V{"Version du reactor supérieure à la dernière release ?"}
    V -->|"non"| E2["Échec : le reactor porte encore la version publiée (R6)"]
    V -->|"oui"| G{"Dernier guide antérieur à la version du reactor ?"}
    G -->|"oui"| E3["Échec : écrire le guide de cette version (R6)"]
    S --> N{"Plus haut V0NN du dernier guide égal à la constante ?"}
    N -->|"non"| E4["Échec : guide et migration divergent (R1)"]
    S --> C{"Sauvegarde, retour et avertissement 1.2.0 énoncés ?"}
    C -->|"non"| E5["Échec : guide et phrase attendue nommés (R2, R3, R4)"]
    S --> D{"Chaque guide antérieur lie le dernier ?"}
    D -->|"non"| E6["Échec : guide sans lien nommé (R5)"]
```

Les contrôles de contenu s'exécutent toujours, même sans migration nouvelle : seule l'obligation d'écrire un guide dépend du
niveau de schéma.

### Que vit l'opérateur qui met à niveau, puis revient en arrière ?

Type : diagramme de séquence · Existant vérifié dans `docs/user/UPGRADE_1_2_4.md`, `SqliteSchemaManager` et
`SqliteServerMaintenance` · Exigences R2, R3.

```mermaid
sequenceDiagram
    actor O as Opérateur
    participant A as Programme installé
    participant N as Nouveau programme
    participant DB as Base MORPHEUS
    O->>A: server backup create
    A-->>O: sauvegarde au schéma du programme installé
    O->>A: server backup verify
    O->>N: installer, puis première commande
    N->>DB: copie avant migration, puis migrations
    Note over O,DB: retour en arrière
    O->>A: remettre le programme, puis ouvrir la base migrée
    A-->>O: refus, SQLite schema version is newer than supported
    O->>A: server restore avec --confirm, hors ligne
    A->>DB: remplacer par la sauvegarde
    A-->>O: base restaurée, travail postérieur perdu
```

Une sauvegarde prise par le nouveau programme est déjà migrée : elle ne permet pas ce retour. C'est pourquoi le guide exige
la sauvegarde avant l'installation. La version 1.2.0 fait exception : elle ne refuse pas une base migrée (R4).

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le scénario « The rule holds no copy of the value » dit que la source du test ne contient aucun
  littéral entier égal à la version de schéma. `UpgradeGuideCoherenceTest` contient les littéraux `24` et `20` (et `15`)
  dans `aReactorThatKeepsTheLastReleasedVersionAfterAMigrationIsRefused` et
  `aMigrationSinceTheLastReleaseRequiresTheGuideOfTheReactorVersion` : ce sont des valeurs synthétiques d'une règle pure,
  mais l'une d'elles peut égaler la constante à un moment donné (`24` l'a égalée). Aucun test ne contrôle l'absence de littéral dans cette classe
  (`SqliteStoreTestsDeriveTheSchemaVersionTest` ne vise que les tests du store SQLite). Écart entre scénario et source.
- `[EXISTANT VÉRIFIÉ]` R6 demande que le dernier guide soit « the guide of the reactor's version » dès que le schéma a
  dépassé la dernière release ; le test l'exige par deux comparaisons, l'une refusant un guide plus ancien, l'autre un guide
  plus récent.
- `[EXISTANT VÉRIFIÉ]` Le scénario R1 « finds `V0N` stated as the schema reached » est contrôlé comme « le plus haut
  `V0NN` présent n'importe où dans le guide » : une mention d'un niveau plus haut ailleurs dans le guide fausserait le contrôle.
- Preuve manquante : la phrase de `UPGRADE_1_2.md` qui borne « schéma inchangé » à 1.2.0 (scénario R5) n'est lue par aucun
  test ; seul le lien du bandeau l'est.
- Preuve manquante : la sortie `backup schema version <N> is newer than supported 15` attribuée au programme 1.2.0 publié
  (scénario R4) ne peut pas être produite par ce dépôt ; le test ne vérifie que la présence de `backup schema version`.
- Preuve manquante : l'exemple de refus de 1.2.1 dans `UPGRADE_1_2_4.md` (`SQLite schema version 28 …`) n'est comparé
  par aucun test.
- Les « Scenario » de R2 (« contains no wording that makes the backup conditional ») sont tenus par un seul motif
  (`sauvegarde[^.\n]*souhait`) : une autre formulation de conditionnalité passerait.

## Traçabilité

Tests dans [`UpgradeGuideCoherenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UpgradeGuideCoherenceTest.java)
sauf mention contraire.

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The guide of the version being released names the schema reached | activité, composants | archive `2026-10-16-state-the-schema-upgrade-and-its-way-back` | `#theLatestUpgradeGuideStatesTheSchemaVersionTheCodeSupports` |
| R1 | A migration added without touching the guide fails the build | idem | idem | même test (message nommant guide, version énoncée, constante) |
| R1 | A patch release without a migration needs no new guide | idem | idem | `#aMigrationSinceTheLastReleaseRequiresTheGuideOfTheReactorVersion` (second `assertEquals`, niveau sans migration) |
| R1 | The rule holds no copy of the value | — | idem | **Preuve manquante** ; contredit par les littéraux de la classe (voir Écarts) |
| R2 | The backup step comes first and is not optional | activité, séquence | idem | `#theLatestUpgradeGuideMakesTheBackupMandatoryBeforeInstallingAndSaysWhichProgramTakesIt` |
| R2 | The guide warns against a backup taken by the new version | séquence | idem | même test (« au schéma du programme qui l'exécute ») |
| R3 | The quoted refusal is the one in the code | composants, séquence | idem | `#theLatestUpgradeGuideDescribesTheWayBackAndQuotesTheRefusalTheCodeGives` |
| R3 | A reworded refusal fails the build | activité | idem | même test (message nommant la phrase) |
| R3 | The way back names the offline restore | séquence | idem | même test : `server restore` et `--confirm` ; **l'ordre des quatre étapes et la perte du travail postérieur ne sont pas lus** |
| R4 | The guide does not promise a refusal that 1.2.0 never gives | activité | idem | `#theGuideThatLeavesOneDotTwoDotZeroSaysThatReleaseDoesNotRefuseAMigratedDatabase` (la valeur `15` n'est pas lue) |
| R4 | The statement stays on that guide when a later guide exists | composants | idem | même test (lecture par nom de fichier) |
| R5 | A statement true of an earlier release no longer reads as current | activité | idem | `#anEarlierUpgradeGuideNamesItsReleaseAndPointsToTheLatestGuide` (lien seulement) |
| R5 | A new guide demotes the previous one | activité | idem | même test ; `#guideVersionsAreOrderedNumericallyNotAlphabetically` pour l'ordre |
| R6 | A migration is added without opening a version | activité | archive `2026-11-04-record-the-sprint-15-medium-decisions` | `#aReactorThatKeepsTheLastReleasedVersionAfterAMigrationIsRefused` ; `#theReactorVersionIsTheVersionOfTheLatestGuideOnceTheSchemaMovedPastTheLastRelease` sur le dépôt réel |
| R6 | A guide is written ahead of the reactor | activité | idem | `#aReactorThatKeepsTheLastReleasedVersionAfterAMigrationIsRefused` (message « has not opened ») |
| R6 | The version is opened without its guide | activité | idem | `#aMigrationSinceTheLastReleaseRequiresTheGuideOfTheReactorVersion` |

## Sources

- Guides : `docs/user/UPGRADE_1_1.md`, `UPGRADE_1_2.md`, `UPGRADE_1_2_1.md`, `UPGRADE_1_2_4.md`, `UPGRADE_1_2_5.md`, `UPGRADE_1_2_6.md`.
- Test complémentaire : [`ReleasedSchemaLevelsDeclarationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ReleasedSchemaLevelsDeclarationTest.java).
- Archives OpenSpec : `2026-10-16-state-the-schema-upgrade-and-its-way-back`, `2026-10-16-back-up-before-a-schema-migration`,
  `2026-11-04-record-the-sprint-15-medium-decisions`.
- Page développeur : [`../PRODUCT_VERSION.md`](../PRODUCT_VERSION.md).
