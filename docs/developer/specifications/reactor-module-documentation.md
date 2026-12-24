# Modules du reactor dans la documentation courante (`reactor-module-documentation`)

Spec de référence : [`openspec/specs/reactor-module-documentation/spec.md`](../../../openspec/specs/reactor-module-documentation/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` ; R3 et R4 ajoutées par l'archive
`2026-12-18-draw-the-block-view-from-the-compile-dependencies-of-the-poms`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le POM racine est la seule déclaration des modules du reactor Maven. Une page de documentation courante qui énumère le
reactor doit l'énumérer en entier, et aucune page courante ne dit combien de modules, de projets Maven ou de POM il
compte : un total est la copie que le prochain module rend fausse, même exacte le jour où on l'écrit.

- **Acteurs** : mainteneur qui ajoute ou retire un module ; auteur d'une page `docs/developer/` ou `docs/architecture/`.
- **Inclus** : les listes de modules (bloc de code, liste à puces, tableau), les phrases qui énoncent un total, et les
  arêtes des diagrammes de dépendances de la vue en blocs (R3, R4).
- **Exclus** : les ADR, les relevés de validation, les audits, les notes de version et le guide utilisateur, qui sont des
  enregistrements datés ou ne parlent pas du reactor ; les mesures qui portent leur propre date ou leur propre commit.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A current page that lists the reactor's modules SHALL list every module the root POM declares | une page qui nomme plus de la moitié des modules les nomme tous ; un module retiré du POM et resté dans une liste échoue aussi | `[EXIGENCE]` |
| R2 | A current page SHALL NOT state how many modules or Maven projects the reactor has | aucun total présent de modules, projets ou POM, même juste ; une mesure datée est un relevé | `[EXIGENCE]` |
| R3 | Une arête dessinée entre deux modules de la vue en blocs DOIT être une dépendance de compilation | chaque arête d'un diagramme `flowchart` de `05-vue-blocs.md` entre deux nœuds qui désignent des modules du réacteur est une dépendance directe `compile` ou `runtime` du POM de sa source ; une dépendance `test` n'en autorise pas | `[EXIGENCE]` |
| R4 | Un module de la vue en blocs DOIT atteindre par ses arêtes tout ce que ses POM lui font atteindre | pour chaque module dessiné, les modules dessinés qu'il atteint par les arêtes du diagramme égalent ceux qu'il atteint par les POM | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Le gate est une classe de cohérence (`@CoherenceCheck`) qui lit le POM racine et les pages en
texte, puisque les cibles sont du Markdown et un POM.

- **Modules déclarés** : les entrées `<module>` du bloc `<modules>` du POM racine. Un POM sans module fait échouer la
  règle (`no <module> read from the <modules> block`), elle ne passe pas sur le vide.
- **Pages lues** : tout `.md` sous `docs/developer` et `docs/architecture`, hors `docs/architecture/adr`, plus
  `README.md`, `CONTRIBUTING.md` et `docs/README.md`.
- **Une liste de modules** : un bloc de code dont des lignes ne portent qu'un nom `morpheus-…`, une liste à puces de la
  même forme, ou un tableau dont une cellule ne contient que des noms entre accents graves (les noms après le premier
  peuvent perdre le préfixe `morpheus`, `` `morpheus-a`, `-b` ``). La liste est comptée par bloc, par tableau ou par suite
  de lignes consécutives.
- **R1** : une liste qui nomme plus de la moitié des modules déclarés doit nommer tous les modules ; chaque absence est
  rapportée `<page>:<ligne> omits <module>, which the root POM declares`, chaque nom inconnu `names <module>, which the
  root POM does not declare`. Une liste qui en nomme la moitié ou moins n'est pas concernée. Si aucune page ne liste le
  reactor, la règle échoue (`no page lists the reactor`).
- **R2** : tout motif « nombre + module(s) / projet(s) / project(s) / POM(s) » (un entier suivi du mot « modules », ou deux entiers séparés d'une barre oblique et suivis du même mot) sur une page courante est rapporté `<page>:<ligne> "<expression>"`. Si l'ensemble de pages est vide, la règle
  échoue (`no current page`).
- **Relevé daté** : une section (découpée aux titres de niveau 1 et 2, hors blocs de code) qui contient une date
  (`JJ/MM/AAAA` ou `AAAA-MM-JJ`) ou un commit (7 à 40 caractères hexadécimaux avec au moins un chiffre et une lettre)
  est un relevé : ni R1 ni R2 ne la lisent.

### La vue en blocs (R3, R4)

`[EXISTANT VÉRIFIÉ]`
[`BlockViewDependenciesCoherenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/BlockViewDependenciesCoherenceTest.java)
(`@CoherenceCheck`) lit les `<module>` du POM racine, les `<dependency>` de chaque POM de module (hors
`dependencyManagement`, `build` et `profiles`, commentaires retirés) et les blocs `mermaid` de
`docs/architecture/arc42/05-vue-blocs.md`.

- **Nœud** : un nœud désigne un module quand son libellé contient exactement un nom `morpheus-…` que le POM racine
  déclare ; un libellé qui en nomme deux, ou un nom non déclaré, est refusé. Les nœuds qui ne désignent aucun module
  (utilisateur, base, workspace, moteurs externes) gardent leurs arêtes, non comparées ; les libellés d'arête sont
  ignorés.
- **R3** : chaque arête entre deux modules est refusée `diagram N: the edge A -> B is not a compile dependency of the
  POM of A` quand le POM de `A` ne déclare pas `B` en portée `compile` ou `runtime`.
- **R4** : pour chaque module dessiné, l'atteignabilité par les arêtes du diagramme, restreinte aux modules que ce
  diagramme dessine, est comparée à celle des POM (fermeture transitive sur tout le réacteur, restreinte aux mêmes
  modules) ; chaque module manquant est refusé `diagram N: A does not reach B`. Une arête omise qu'un autre chemin
  porte (un provider atteint le domaine par l'application) passe, par choix : l'égalité stricte imposerait chaque
  arête vers le domaine.
- **Le vide ne passe pas** : une page sans `flowchart`, ou dont aucun diagramme ne nomme un module, échoue ; un diagramme
  de rôle qui ne nomme aucun module (§5.3, §5.5) est laissé tel quel quand un autre en nomme.
- **Ce que le contrôle ne voit pas** : un diagramme hors `flowchart`/`graph`, les dépendances `provided` ou
  `optional`, et l'exactitude des libellés `ARCH-0162` des arêtes, qui sont du texte.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Comment une page est-elle jugée par les deux règles ? | Gates et preuves | R1, R2 | [ci-dessous](#comment-une-page-est-elle-jugée-par-les-deux-règles-) |
| Activité | flowchart (activité, adaptation UML) | Comment une arête de la vue en blocs est-elle jugée ? | Gates et preuves | R3, R4 | [ci-dessous](#comment-une-arête-de-la-vue-en-blocs-est-elle-jugée-) |
| Paquets | flowchart (paquets, adaptation UML) | Quels modules dépendent de quels modules ? | toutes | R3, R4 | [arc42 §5.2](../../architecture/arc42/05-vue-blocs.md#52-reactor-maven) |

Non applicables : composants (deux classes de test et des pages Markdown) ; séquence (gates statiques, remplacée par les vues d'activité) ; classes (aucun type de production) ; états (aucun cycle de vie) ; persistance (aucune table) ; cas d'utilisation (aucune surface publique) ; déploiement (aucun processus) ; contexte (aucun système externe).

### Comment une page est-elle jugée par les deux règles ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`ReactorModuleDocumentationTest`) · Exigences R1, R2.

```mermaid
flowchart TD
    P["Page courante<br/>(developer, architecture, 3 pages d'entrée)"] --> S["Découpe en sections<br/>aux titres de niveau 1 et 2"]
    S --> D{"La section porte<br/>une date ou un commit ?"}
    D -- "oui : relevé" --> N["Non lue par R1 ni R2"]
    D -- "non" --> L["Extraction des listes de modules"]
    D -- "non" --> T["Recherche d'un total<br/>nombre + modules/projets/POM"]
    L --> M{"La liste nomme plus<br/>de la moitié des modules ?"}
    M -- "non" --> N2["Ignorée"]
    M -- "oui" --> C["Comparaison au POM racine :<br/>module absent ou inconnu = échec"]
    T --> F["Chaque total trouvé = échec,<br/>même s'il est exact"]
```

R1 compare une liste au POM ; R2 ne compare rien, il refuse l'énoncé d'un total. Une section datée échappe aux deux.

### Comment une arête de la vue en blocs est-elle jugée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`BlockViewDependenciesCoherenceTest`) · Exigences R3, R4.

```mermaid
flowchart TD
    P["Blocs mermaid de 05-vue-blocs.md"] --> F{"Au moins un flowchart ou graph ?"}
    F -- "non" --> X0["Échec : the page holds no flowchart"]
    F -- "oui" --> N{"Libellé de chaque nœud"}
    N -- "deux modules" --> X1["Refus : names two modules"]
    N -- "module non déclaré" --> X2["Refus : which is not a module of the reactor"]
    N -- "aucun module" --> I["Nœud gardé, arêtes non comparées"]
    N -- "un module déclaré" --> E{"Arête A vers B en portée compile<br/>ou runtime dans le POM de A ?"}
    E -- "non" --> X3["Refus R3 : the edge A -> B is not<br/>a compile dependency of the POM of A"]
    E -- "oui" --> R{"A atteint par les arêtes tout module<br/>dessiné qu'il atteint par les POM ?"}
    R -- "non" --> X4["Refus R4 : A does not reach B"]
    R -- "oui" --> OK["Diagramme fidèle aux POM"]
    I -. "aucun nœud de la page<br/>ne nomme un module" .-> X5["Échec : rien à comparer"]
```

Chaque refus porte le numéro du diagramme (`diagram N`). R4 ne rapporte que les modules **manquants** ; un module atteint en
trop suppose une arête que R3 refuse déjà, donc les deux règles ensemble tiennent l'égalité que la spec énonce. Une arête omise
qu'un autre chemin porte est acceptée.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Périmètre plus large que la spec** : la spec parle des pages « developer and architecture » ;
  le test lit aussi `README.md`, `CONTRIBUTING.md` et `docs/README.md` (`ENTRY_PAGES`). Comportement non écrit dans la
  spec.
- `[EXISTANT VÉRIFIÉ]` **Relevé détecté par section, pas par mesure** : la spec exempte « a measurement that carries its
  own date or commit » ; le test exempte toute la section dès qu'une date ou un commit y figure, même sans rapport avec
  la mesure. Une date étrangère dans une section suffit donc à masquer un total.
- `[EXISTANT VÉRIFIÉ]` **Total écrit en toutes lettres non reconnu** : le motif cherche des chiffres ; « dix-sept
  modules » passe (limite reconnue dans le commentaire du test).
- **Scénarios sans test dédié** : « The coverage report module is listed » n'a pas de test propre ; il est tenu par
  `everyCurrentPageThatListsTheReactorListsEveryModuleTheRootPomDeclares` sur les pages réelles, qui exige tout module du
  POM. « The four pages of the finding no longer carry a total » est tenu par
  `noCurrentPageStatesHowManyModulesOrProjectsTheReactorHas` sur l'ensemble des pages, sans nommer les quatre.

## Traçabilité

Tests dans [`ReactorModuleDocumentationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ReactorModuleDocumentationTest.java).

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A module added to the POM and not to the pages | organigramme ci-dessus | archive `2026-10-21-list-the-reactor-modules-from-the-pom` | `#aModuleAddedToThePomAndNotToAListIsNamedWithItsPage` ; sur les pages réelles `#everyCurrentPageThatListsTheReactorListsEveryModuleTheRootPomDeclares` |
| R1 | The coverage report module is listed | idem | idem | indirecte : `#everyCurrentPageThatListsTheReactorListsEveryModuleTheRootPomDeclares` (pas de test qui nomme `morpheus-coverage-report`) |
| R1 | A page that mentions a few modules is not concerned | idem | idem | `#aPageThatNamesFewModulesIsNotRequiredToNameTheOthers` |
| R1 | A module removed from the POM and left on a page | idem | idem | `#aModuleRemovedFromThePomAndLeftInAListIsNamedWithItsPage` |
| R1 | The rule found something to check | idem | idem | `#theListRuleFailsInsteadOfPassingWhenItFindsNothingToCheck` |
| R2 | A stated total is refused even when it is right | idem | idem | `#aStatedTotalIsRefusedWithItsPageEvenWhenItIsRight` ; sur les pages réelles `#noCurrentPageStatesHowManyModulesOrProjectsTheReactorHas` |
| R2 | The four pages of the finding no longer carry a total | idem | idem | indirecte : `#noCurrentPageStatesHowManyModulesOrProjectsTheReactorHas` |
| R2 | A dated measurement is left as it is | idem | idem | `#aMeasurementThatCarriesItsDateOrCommitIsARecordAndIsLeftAlone` (et `#aListInASectionThatCarriesItsDateIsARecordOfThatRunAndIsLeftAlone` pour R1) |
| R2 | A dated record is not scanned | idem | idem | `#decisionRecordsStepsAndTheUserGuideAreNotRead` ; `#theTotalRuleFailsInsteadOfPassingWhenTheScannedSetIsEmpty` pour le garde contre le vide |
| R3 | Une arête provider vers SDK que le POM ne déclare pas | organigramme des arêtes | archive `2026-12-18-draw-the-block-view-from-the-compile-dependencies-of-the-poms` (D1, D2) | `BlockViewDependenciesCoherenceTest#anEdgeFromABuiltInProviderToTheSdkThatThePomDoesNotDeclareIsRefusedByName` ; sur la page réelle `#theBlockViewEdgesAreTheCompileDependenciesOfThePoms`, rouge avant le correctif sur les trois arêtes des providers intégrés |
| R3 | Une dépendance de test n'autorise pas une arête | idem | idem | `#aTestDependencyDoesNotAuthoriseAnEdge` ; `#aDependencyDeclaredInABuildOrAManagementSectionIsNotACompileDependency` |
| R4 | Le câblage de la CLI absent du diagramme | idem | idem (D3) | `#theWiringOfTheCliThatTheDiagramHidesIsRefusedByName` ; page réelle, rouge avant le correctif sur treize atteignabilités manquantes (api, cli, mcp) |
| R4 | Une exception d'ARCH-0162 cachée | idem | idem | `#anExceptionOfTheAdaptersThatTheDiagramHidesIsRefusedByName` |
| R4 | Le contrôle a quelque chose à comparer | idem | idem | `#aPageWithoutADiagramOrWithoutAModuleNodeFailsInsteadOfPassing` ; `#aDiagramThatNamesNoModuleIsLeftAloneWhenAnotherOneDoes`, `#aLabelThatNamesTwoModulesOrAnUndeclaredOneIsRefused`, `#anOmittedEdgeThatAnotherPathCarriesIsAccepted`, `#theNodesThatAreNotModulesKeepTheirEdgesWithoutBeingCompared` |

## Sources

- Règle de dépôt : `.claude/rules/architecture.md` (modules lus dans le POM, jamais cités de mémoire) et
  `.claude/rules/meta.md`.
- Pages liées : [`../BUILD_AND_TEST.md`](../BUILD_AND_TEST.md), [`../README.md`](../README.md).
- Pages de la même famille : [`repository-root-location.md`](repository-root-location.md) (le gate localise la racine
  par `RepositoryRoot`).
