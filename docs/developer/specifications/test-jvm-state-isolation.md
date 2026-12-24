# Isolation de l'état de la JVM entre tests (`test-jvm-state-isolation`)

Spec de référence : [`openspec/specs/test-jvm-state-isolation/spec.md`](../../../openspec/specs/test-jvm-state-isolation/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Quatre modules lancent leurs tests en parallèle dans une seule JVM. Cette capacité dit quel test a le droit de changer un
état que toute la JVM lit, et d'où vient un compte qu'un test vérifie, pour qu'un test ne dépende jamais de son voisin.

- **Acteurs** : auteur d'un test ; plateforme JUnit, qui ordonne les tests d'un module ; suite d'architecture, qui lit les
  sources de test.
- **Inclus** : propriétés système, flux standard, locale et fuseau par défaut, pilotes JDBC ; l'annotation `@Isolated` d'une
  classe de premier niveau ; le parallélisme de `morpheus-store-sqlite`, `morpheus-api`, `morpheus-mcp` et `morpheus-cli` ;
  les compteurs de connexions qu'un test vérifie.
- **Exclus** : le runtime opérationnel lui-même et son injection
  ([ADR-0115](../../architecture/adr/ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md)) ; la portée de
  connexion SQLite ; les classes isolées pour une autre raison qu'un état changé (saturation, mesure de temps), que décrit
  [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md) (« Parallélisme JUnit »).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A test that changes state of the whole JVM SHALL run isolated | une source de test qui change un état de la JVM est une classe de premier niveau `@Isolated` ; un verrou de ressource ne suffit pas | `[EXIGENCE]` |
| R2 | The transport modules SHALL run their tests in parallel | store SQLite, HTTP, MCP et CLI lancent classes et méthodes en concurrence sur un pool fixe ; un compte vérifié vient de l'opération jouée | `[EXIGENCE]` |

## Comportement détaillé

### Un test qui change l'état de la JVM (R1)

`[EXISTANT VÉRIFIÉ]` [`JvmMutatingTestsAreIsolatedArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/JvmMutatingTestsAreIsolatedArchitectureTest.java)
lit les `src/test/java` des modules `morpheus-*`, sauf le sien, et cherche quatre familles d'appels :

- `System.setProperty`, `clearProperty`, `setProperties`, `setOut`, `setErr`, `setIn` ;
- `Locale.setDefault` ;
- `TimeZone.setDefault` ;
- `DriverManager.registerDriver`, `deregisterDriver`.

Une source qui en contient un doit porter `@Isolated` en début de ligne, donc sur un type de premier niveau. Le refus
nomme chaque fichier et ses appels. Le test échoue aussi quand il ne trouve aucune mutation : un motif cassé ne passe pas
pour un dépôt propre.

L'annotation d'une classe imbriquée est refusée, parce que sa classe englobante continue de tourner à côté des autres.
`@ResourceLock` ne compte pas non plus : il n'ordonne que les tests qui déclarent le même verrou, et ceux qui lisent
l'état changé n'en déclarent aucun.

### Quatre modules en parallèle (R2)

`[EXISTANT VÉRIFIÉ]` `morpheus-store-sqlite`, `morpheus-api`, `morpheus-mcp` et `morpheus-cli` portent chacun un
`src/test/resources/junit-platform.properties` qui met les classes et les méthodes en mode concurrent, sur un pool de
taille fixe. Une course ne dépend donc pas du nombre de cœurs de la machine. Les autres modules restent séquentiels.

### D'où vient un compte vérifié (R2)

`[EXISTANT VÉRIFIÉ]` `SqliteConnectionScope.open(chemin, recorder)` compte ses connexions et ses vérifications de schéma sur
le recorder reçu (`sqlite.scope.connection.opened`, `sqlite.scope.connection.closed`, `sqlite.scope.schema.checked`). Un
test construit le sien et ne lit que lui. [`StaticOperationalRuntimeUsersArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/StaticOperationalRuntimeUsersArchitectureTest.java)
refuse un compteur de processus sur la portée et un test qui lirait un compteur statique.

`[EXISTANT VÉRIFIÉ]` Dans `morpheus-store-sqlite`, l'extension
[`NoSqliteScopeLeftBehindExtension`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/NoSqliteScopeLeftBehindExtension.java)
fait échouer, par son nom, un test qui laisse une portée attachée à son fil : le test suivant du même fil hériterait
sinon de son état.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Jugement d'une source | activité (`flowchart`, adaptation UML) | Comment la suite juge-t-elle une source de test qui change l'état de la JVM ? | Gates et preuves | R1 | ci-dessous |
| Deux comptes en même temps | séquence UML (`sequenceDiagram`) | Que lit chacun de deux tests qui comptent en même temps ? | Persistance ; Gates et preuves | R2 | ci-dessous |
| Modules parallèles | composants (`flowchart`, adaptation UML) | Quels modules lancent leurs tests en parallèle ? | Persistance ; API HTTP locale et distante ; Serveur MCP ; CLI et câblage | R1, R2 | ci-dessous |

Non applicables : classes (la règle vise des appels et une annotation, pas un modèle de types) ; états (un test est isolé ou ne l'est pas) ; persistance (aucune table) ; paquets (aucune frontière de module n'est jugée) ; cas d'utilisation, déploiement et contexte (aucun acteur hors de l'auteur d'un test et du build).

### Comment la suite juge-t-elle une source de test qui change l'état de la JVM ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `JvmMutatingTestsAreIsolatedArchitectureTest` · Exigence R1.

```mermaid
flowchart TD
    S["sources de test des modules morpheus-*,<br/>sauf morpheus-architecture-tests"]
    M{"appel qui change<br/>l'état de la JVM ?"}
    I{"Isolated sur un type<br/>de premier niveau ?"}
    U["source ajoutée au refus :<br/>fichier et appels"]
    Z{"au moins une mutation<br/>vue dans le dépôt ?"}
    E{"liste de refus vide ?"}
    X0["échec : le motif ne lit plus rien"]
    X1["échec : isoler la classe<br/>ou passer la valeur au code"]
    OK["suite admise"]
    S --> M
    M -- "non" --> Z
    M -- "oui" --> I
    I -- "non" --> U --> Z
    I -- "oui" --> Z
    Z -- "non" --> X0
    Z -- "oui" --> E
    E -- "non" --> X1
    E -- "oui" --> OK
```

Le remède préféré est le second : donner la valeur au code testé supprime la mutation et garde le test parallèle.
L'isolation reste nécessaire quand le code lit lui-même la locale ou une propriété de la JVM.

### Que lit chacun de deux tests qui comptent en même temps ?

Type : séquence UML (`sequenceDiagram`) · Existant vérifié, lu dans `SqliteContentionObservabilityTest` et `SqliteConnectionScope` · Exigence R2.

```mermaid
sequenceDiagram
    participant A as Test A
    participant RA as Recorder de A
    participant S as SqliteConnectionScope
    participant RB as Recorder de B
    participant B as Test B
    par fil de A
        A->>S: open(base A, recorder de A)
        S->>RA: connexion ouverte, schéma vérifié
        A->>S: close()
        S->>RA: connexion fermée
    and fil de B
        B->>S: open(base B, recorder de B)
        S->>RB: connexion ouverte, schéma vérifié
        B->>S: close()
        S->>RB: connexion fermée
    end
    A->>RA: lire ses compteurs
    B->>RB: lire ses compteurs
```

Chaque test ouvre sa portée avec son propre recorder et sa propre base temporaire. Aucun compteur n'appartient au
processus : l'ordre des deux fils ne change aucun des deux comptes.

### Quels modules lancent leurs tests en parallèle ?

Type : composants (`flowchart`, adaptation UML) · Existant vérifié, lu dans les `junit-platform.properties` des modules · Exigences R1, R2.

```mermaid
flowchart LR
    J["JUnit, une JVM par module"]
    subgraph PAR["pool fixe, classes et méthodes concurrentes"]
        ST["morpheus-store-sqlite"]
        AP["morpheus-api"]
        MC["morpheus-mcp"]
        CL["morpheus-cli"]
    end
    SE["autres modules : séquentiels"]
    IS["classe Isolated :<br/>seule pendant son exécution"]
    J --> PAR
    J --> SE
    PAR -- "suspendu par" --> IS
    SE -- "déjà seule" --> IS
```

Une classe `@Isolated` attend que le pool se vide, puis tourne seule. `MinosPeerLauncherResolutionTest` et
`NexusPeerLauncherResolutionTest` la portent dans des modules encore séquentiels : y activer le parallélisme ne les
trouverait pas en défaut.

## Écarts et questions ouvertes

1. **« In every module » contre un module non lu.** `[ÉCART]` La spec vise tous les modules. Le balayage écarte
   `morpheus-architecture-tests`. À la révision relevée, ses seules occurrences sont des textes : une chaîne interdite et
   les cas fabriqués du test lui-même.
2. **Verrou de ressource.** `[ÉCART]` R1 dit qu'un verrou ne suffit pas. La règle le refuse par construction, puisqu'elle ne
   reconnaît que `@Isolated`, mais aucun cas fabriqué ne porte `@ResourceLock` : scénario de refus non écrit, preuve
   manquante.
3. **Activation du parallélisme.** `[ÉCART]` Aucun test ne lit les quatre `junit-platform.properties` : retirer un fichier ou
   repasser en mode séquentiel laisse le build vert. Preuve manquante ; la revue le tient.
4. **Nom de test périmé dans un commentaire.** `[ÉCART]` Les `junit-platform.properties` de `morpheus-api`, `morpheus-mcp` et
   `morpheus-cli` citent `TestsThatMutateTheJvmAreIsolatedArchitectureTest`, une classe qui n'existe pas ; la règle est
   `JvmMutatingTestsAreIsolatedArchitectureTest`.
5. **Mutations hors du motif.** `[EXISTANT VÉRIFIÉ]` La règle lit du texte : une mutation passée par une aide, une référence
   de méthode ou un import statique lui échappe. Un appel écrit dans un commentaire est compté.
6. **« Two counting tests run at once ».** `[EXISTANT VÉRIFIÉ]` La preuve ouvre deux portées l'une après l'autre dans un même
   test et compare leurs compteurs. La concurrence réelle est celle du module, pas une condition que le test provoque.

## Traçabilité

Archives : `2026-11-04-record-the-sprint-15-medium-decisions` (tâche 1.6) et
`2026-10-16-inject-the-operational-runtime` (recorder remis par l'appelant).

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A locale test without isolation | activité « Jugement d'une source » | archive `2026-11-04-record-the-sprint-15-medium-decisions` | `JvmMutatingTestsAreIsolatedArchitectureTest#everyTestSourceThatChangesStateOfTheWholeJvmIsIsolated` (dépôt réel) ; cas fabriqué : `#aMutationIsFoundAndOnlyATopLevelIsolatedClassIsAccepted` |
| R1 | Isolation on a nested class only | idem | idem | `JvmMutatingTestsAreIsolatedArchitectureTest#aMutationIsFoundAndOnlyATopLevelIsolatedClassIsAccepted` |
| R2 | Two counting tests run at once | séquence « Deux comptes en même temps » ; composants « Modules parallèles » | idem | [`SqliteContentionObservabilityTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteContentionObservabilityTest.java)`#twoStoresOpenedWithTwoRecordersMoveTwoSetsOfCounters` ; comptes par opération : [`HttpRequestConnectionCountTest`](../../../morpheus-api/src/test/java/com/morpheus/api/HttpRequestConnectionCountTest.java), [`CliCommandConnectionCountTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandConnectionCountTest.java), [`McpToolCallConnectionCountTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolCallConnectionCountTest.java) ; aucun compteur de processus : `StaticOperationalRuntimeUsersArchitectureTest#noTestReadsProcessWideCountersOfTheConnectionScope`, `#theConnectionScopeKeepsNoCounterOfTheProcess` |

## Sources

- Décision : [ADR-0115](../../architecture/adr/ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md).
- Guide développeur : [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md) (« Parallélisme JUnit »).
- Règles du dépôt : `.claude/rules/testing.md`, `.claude/rules/security.md` (ouverture d'une portée avec son recorder).
- Archives OpenSpec : `2026-11-04-record-the-sprint-15-medium-decisions`, `2026-10-16-inject-the-operational-runtime`.
