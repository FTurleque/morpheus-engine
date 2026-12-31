---
paths:
  - "**/src/test/**"
  - "morpheus-architecture-tests/**"
  - "scripts/validate*"
  - "experiments/m0/fixtures/**"
---

# Règles — Tests & Gates

Les seuils et les échelles de couverture sont dans `coverage.md`. Aucun seuil ne se cite sans relire
`config/m21-quality-ratchets.properties` (`rules/meta.md`).

## Deux mesures de présence : déclarées et générées

Deux questions se posent à la présence des tests : des tests ont-ils été supprimés, et la matrice d'options de la CLI
a-t-elle changé ? Un total Surefire ne peut répondre qu'à l'une des deux. Les validateurs comptent donc deux grandeurs,
**de somme égale au total Surefire** (ADR-0089) :

- une exécution **déclarée** est l'unique exécution d'une méthode de test : nom nu dans le rapport, borne `testsMinimum` ;
- une exécution **générée** vient d'une fabrique (`@TestFactory`) ou de toute source à plusieurs invocations par méthode
  (`@ParameterizedTest`, `@RepeatedTest`, `@TestTemplate`) : Surefire la nomme `méthode()[N]`, borne
  `generatedTestsMinimum`. Aucune liste de classes n'est tenue : un test paramétré ajouté plus tard est compté comme
  généré de lui-même.

`validate-m21.*` et `validate-d2.*` comparent chaque compte à **sa** clé et nomment la clé dans le refus ; aucun ne se
compare à l'autre clé ni à leur somme. `validate-m22.*` à `validate-m27.*` comparent le compte déclaré à `testsMinimum`.
`architectureTestsMinimum` borne les exécutions déclarées du module d'architecture.

**L'écart entre un compte et son plancher est borné** par `presenceFloorMarginMaximum`, dans le même fichier de ratchets :
au-delà, le plancher est oublié. `validate-m21.*` et `validate-d2.*` l'avertissent sans échouer, pour chacune des trois
clés, en donnant la valeur à écrire (le compte moins cet écart) ; `validate-m20.ps1` avertit de même et refuse avec
`-RefuseForgottenFloor`, que `nightly.yml` ne passe qu'à la répétition demandée à la main. Aucun script n'écrit le
fichier : un plancher se relève par un commit relu (`scripts/lib/presence-floor.sh`, `scripts/lib/Test-PresenceFloor.ps1`).

**Gouvernance des deux clés.** `testsMinimum` ne fait que monter. `generatedTestsMinimum` suit la matrice d'options : il
peut baisser dans le lot qui retire l'option ou la commande qui produisait ces exécutions, et ce lot le dit dans sa
description de PR ; sinon il ne fait que monter lui aussi. Aucun test ne distingue une réduction justifiée d'une
réduction injustifiée — ce que le build garantit est qu'elle est refusée sous son propre nom. Ne jamais compter un
ratchet de présence par `grep -c '@Test'` : une annotation n'est pas une exécution.

**Une fabrique qui ne génère rien échoue.** Chaque `@TestFactory` passe son flux par `GeneratedCases.nonEmpty` (une
copie dans `morpheus-cli`, une dans `morpheus-api`), et `TestFactoryAssertsItsSourceTest` refuse une fabrique qui ne le fait pas. Une
fabrique ajoutée ailleurs porte sa propre assertion `assertFalse(…isEmpty())` : la règle la reconnaît.

## TOUJOURS

- Écrire un test de reproduction qui échoue **avant** de corriger un bug
- JUnit 5 (Jupiter) exclusivement — le projet est sur `junit-bom` (voir `rules/build.md` pour la version exacte, elle évolue)
- Utiliser `morpheus-store-memory` ou `morpheus-provider-synthetic` en test ; jamais SQLite en unitaire. Exception : dans `morpheus-application`, dont ces deux modules dépendent, une dépendance de test serait un cycle du réacteur — ses tests implémentent à la main les ports qu'ils lisent, chaque double réduit à ce que son test lit
- Utiliser les fixtures de `experiments/m0/fixtures/` (`openspec-basic`, `synthetic-basic`)
- Trouver la racine du dépôt et une fixture M0 par la classe `RepositoryRoot` du module de test (`locate()`,
  `fixture(name)`) : jamais de remontée privée depuis le répertoire de travail, quel que soit son nom.
  `RepositoryRootOwnershipTest` refuse la copie et garde identiques les propriétaires des modules
- Parcourir tout l'arbre du dépôt par `RepositoryTree.files(root)` (`morpheus-architecture-tests`), qui écarte les
  sorties générées, `.claude/worktrees/` et tout répertoire portant son propre `.git` : une copie d'espace de travail
  y faussait le compte des POM. `RepositoryTreeOwnershipTest` refuse un `Files.walk`/`find`/`walkFileTree` de la
  racine ailleurs, dans les sources de test de tous les modules
- Vérifier la parité de persistance quand un store change : les tests `*PersistenceParityTest`
  exigent un comportement identique entre `store-memory` et `store-sqlite`
- Construire `morpheus-provider-reference` **avant** les tests d'architecture — M22 charge son JAR depuis `target/`
- Tester un cas d'échec par `assertThrows` **et** une assertion sur le message ou le code de rejet — un échec
  pour une autre raison ne doit pas faire passer le test. `RefusalTestEvidenceArchitectureTest` le tient pour tout
  `assertThrows` sur un type que le dépôt ne déclare pas (`IllegalArgumentException`, `NullPointerException`,
  `AssertionError`…) : le résultat doit être passé à un appel, retourné, ou lié à un nom que la méthode relit.
  Ce que la règle prouve, c'est qu'une assertion a **pu** être écrite, pas qu'elle compare le bon message — la revue
  le lit. Un type du projet n'est pas concerné (il porte sa raison), et une exception sans message (collection
  immuable, JDK) s'assert par sa cause ou son origine, jamais par `null`

## JAMAIS

- Jamais de champ `static` mutable partagé entre tests
- Jamais affaiblir un ratchet de coverage ni un budget de performance
- Jamais mocker SQLite — utiliser le store mémoire
- Jamais JUnit 4 (`org.junit.Test`, `@RunWith`, `@Rule`)
- Jamais `@Disabled` sans commentaire justificatif + ticket
- Jamais de `return;` sous un `if` qui nomme le système, ni un tel `if` sans `else` à la fin d'un test
  (`OperatingSystemEarlyReturnTest`) : le rapport compterait le test comme réussi. Un test propre à un système
  le déclare par `@EnabledOnOs` ou `@DisabledOnOs` ; sa raison, `disabledReason`, relève de la revue
- Jamais casser un gate passant (M19–M28, D2) — c'est un bloqueur prioritaire

## Anatomie d'un gate milestone

Chaque milestone livre un quadruplet **obligatoire** (asserté par le test lui-même) :

```
morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m<N>/   ← suite ArchUnit
scripts/validate-m<N>.ps1  +  scripts/validate-m<N>.sh                     ← dual-platform
docs/project/roadmap/M<N>_EXECUTION.md                                             ← plan
docs/project/validation/VALIDATION_M<N>.md                                         ← preuve
```

Un milestone sans ses 4 artefacts est incomplet — `McpClientIntegrationArchitectureTest#validationAndUserDocumentationArePartOfTheContract` le vérifie explicitement.

## Budgets de performance (M19)

`M19PerformanceGate`, `M19QueryPerformanceGate`, `M19CompositionPerformanceGate`,
`M19TraceabilityPerformanceGate`, `M19FullPublishPerformanceGate`, `M19PortfolioPerformanceGate` sont des budgets **prédéclarés**
sur fixtures larges déterministes (docs/developer/QUALITY_BUDGETS.md). Leurs noms ne correspondent à aucun motif Surefire : `clean verify` ne les
exécute **pas**. Une régression de perf casse la lane nocturne `M19 performance budgets` de `nightly.yml` (Linux et Windows,
via `validate-m19`), qui ne tourne seule qu'une fois ce workflow sur `main` — avant cela, `workflow_dispatch`, ou en
local, sans argument, `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/validate-m19.ps1` (Windows)
ou `bash scripts/validate-m19.sh` (Linux). `GateReachabilityArchitectureTest` refuse une classe de test hors sélection
Surefire qu'aucun validateur lancé par un workflow ne nomme.

## Fixtures disponibles

`experiments/m0/fixtures/` contient les jeux de données déterministes utilisés par les tests :
`openspec-basic`, `openspec-partial`, `openspec-state-matrix`, `openspec-unsupported-schema`,
`synthetic-basic`, plus `identity-scenarios.json` pour les cas d'identité scopée par provider.
Réutiliser ces fixtures plutôt qu'en inventer de nouvelles ad hoc — elles sont déjà
référencées par plusieurs suites et servent de baseline de non-régression.

## Commandes

```bash
./mvnw clean verify                                              # reactor complet + coverage
./mvnw test -pl morpheus-architecture-tests                      # tous les gates
./mvnw test -pl morpheus-architecture-tests -Dtest=*M28*         # gate M28
./mvnw test -pl morpheus-architecture-tests -Dtest=CoverageQualityGateTest    # échelle par module (après un clean verify : refuse un rapport plus ancien que les sources)
./mvnw verify                                                                 # échelle agrégée : son gate est lié à verify, default-test est ignoré dans morpheus-coverage-report
```
