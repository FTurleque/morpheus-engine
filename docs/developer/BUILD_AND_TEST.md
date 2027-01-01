# Build, tests et validation

Ce guide décrit l’environnement de développement et les gates actifs sur la baseline corrective **MORPHEUS 1.2.6**. La dernière release publiée est `v1.2.6` (1er janvier 2027), qualifiée par les scripts de relecture publique.

## Toolchain

```text
Java 21 uniquement (>= 21 et < 22)
Maven >= 3.9.16 et < 4.0.0
compiler release = 21
Maven Wrapper = 3.10.3 + distribution SHA-256
Maven Enforcer = dependency convergence obligatoire
```

## Reactor Maven

Le reactor déclare les modules ci-dessous dans le bloc `<modules>` du `pom.xml` racine, dans son ordre. Le nombre ne s'écrit pas ici : il se compte dans le POM.

```text
morpheus-domain
morpheus-application
morpheus-provider-sdk
morpheus-provider-testkit
morpheus-provider-reference
morpheus-provider-openspec
morpheus-provider-markdown
morpheus-provider-synthetic
morpheus-store-memory
morpheus-store-sqlite
morpheus-mcp-transport
morpheus-integration-minos
morpheus-integration-nexus
morpheus-mcp
morpheus-api
morpheus-cli
morpheus-architecture-tests
morpheus-coverage-report
```

Les POMs actifs du reactor, parent compris, portent tous la même version MORPHEUS `1.2.6`. Les preuves de release historiques `1.2.0` ne sont pas réécrites.

## Gate Maven canonique

Windows :

```powershell
.\mvnw.cmd clean verify
```

Linux :

```bash
./mvnw clean verify
```

`clean test` est utile pour le diagnostic mais n’est pas la qualification finale : les tests d’architecture dépendent des JARs et rapports produits à `package`/`verify`.

## Gate durable M21

Pour les pull requests et les pushes sur `main`, le workflow `MORPHEUS CI` qualifie le même commit sur deux plateformes, chacune avec son gate :

| Plateforme | Gate de `MORPHEUS CI` |
|---|---|
| Ubuntu | M21 : `bash ./scripts/validate-m21.sh 1.2.6` |
| Windows | M28 : `.\scripts\validate-m28.ps1 -Version 1.2.6`, ou `.\mvnw.cmd -B -ntp clean verify` pour une [pull request de documentation seule](#voie-courte-dune-pull-request-de-documentation-seule) |

Sous Windows, M21 (`.\scripts\validate.cmd m21 -Version 1.2.6`) se lance en local ; la lane `windows-validators` de `nightly.yml` le lance aussi. Les minimums de M21 sont :

```text
baseline Surefire écrits       >= 5079
baseline Surefire générés     >= 2417
baseline architecture          >= 1539
JaCoCo aggregate line ratchet     >= 92.9%
JaCoCo aggregate branch ratchet   >= 81.4%
JaCoCo per-module line ratchet    >= 91.4%
JaCoCo per-module branch ratchet  >= 78.3%
D2 absolute line floor         40%
D2 absolute branch floor       35%
maven dependency analyze       failOnWarning=true
maven dependency convergence   required
CycloneDX SBOM                  JSON + XML
product/package version         1.2.6
```

La source normative des ratchets M21 et des deux maxima du crédit emprunté est `config/m21-quality-ratchets.properties`. Les deux échelles de couverture y sont déclarées séparément : `aggregate*` pour la mesure canonique (`morpheus-coverage-report/target/site/jacoco-aggregate/jacoco.xml`, qui fusionne aussi l'exécution cross-module des tests d'architecture) et `perModule*` pour la somme des rapports JaCoCo de chaque module pris isolément. `AggregateCoverageGateTest` et les deux validateurs `validate-m21.*` consomment la première, `CoverageQualityGateTest` la seconde ; aucun gate ne lit les clés de l'autre échelle, et `CoverageScaleSeparationTest` fait échouer le build si l'un d'eux s'y essaie. Les deux échelles portent sur la même population de modules — tout module du réacteur qui porte une classe sous `src/main/java`, outillage de vérification compris (`morpheus-store-memory`, `morpheus-provider-synthetic`, `morpheus-provider-testkit`, `morpheus-provider-reference`) — et ne diffèrent que par les exécutions autorisées à créditer une ligne : `AggregateCoverageGateTest` dérive cette population du POM racine et refuse un rapport agrégé qui en mesure une autre.

Les floors sont des ratchets de présence : ils ne sont pas abaissés automatiquement, et toute hausse ultérieure doit être fondée sur une qualification exacte du même SHA sous Windows et Linux.

## Voie courte d'une pull request de documentation seule

La jambe Windows de `MORPHEUS CI` exécute le gate M28 complet, installeurs compris (`scripts/validate-m28.ps1`), sur chaque push sur `main` et sur chaque pull request, sauf quand tous les fichiers modifiés par la pull request sont admis par `config/documentation-only-paths.txt` : elle exécute alors `.\mvnw.cmd -B -ntp clean verify` à sa place. La jambe Linux et les tests des scripts sont les mêmes dans les deux voies, et les contrôles requis gardent leur nom.

`scripts/classify-pull-request-lane.py` choisit la voie, par comparaison avec le commit de base et avec la liste que ce commit porte. Tout doute donne la voie complète ; le journal de l'étape « Choose the lane of this run on Windows » dit la voie retenue et sa raison, dont le premier fichier hors liste. Pour savoir en local quelle voie prendra une branche :

```bash
python scripts/classify-pull-request-lane.py --event=pull_request --base="$(git rev-parse origin/main)"
```

`DocumentationOnlyLaneContractTest` refuse dans la liste un chemin de source, de script, de configuration, de workflow ou de contrat public, et une page que lit le gate M28 ([page](specifications/documentation-only-change-lane.md)).

## Répétition de la release

La lane `Release rehearsal` de `nightly.yml` exécute chaque nuit, et à la demande, ce que le workflow de release exécute avant de publier : sur Windows, le gate d'installeur du tag (`scripts/validate-m28.ps1 -Version <version> -BaseRef origin/main`), puis sur les deux plateformes le build de release (`scripts/validate-m20.*`). Un tag de release ne se crée que sur un commit dont la répétition est verte ([procédure](../project/validation/RELEASE_QUALIFICATION.md)).

Modifier l'invocation du gate dans `release.yml` ou dans `nightly.yml` se fait dans les deux fichiers : `ReleaseGateRehearsalContractTest` refuse un écart d'argument ou d'interpréteur ([page](specifications/release-gate-rehearsal.md)).

## Reprise d'une nocturne tombée sur l'infrastructure

Quand la première tentative de `nightly.yml` échoue, `nightly-retry.yml` donne une cause à chaque job en échec. Si toutes sont une panne d'infrastructure connue (runner perdu, refus 429 de Maven Central avant tout test), les jobs en échec sont relancés une fois. Un test en échec, un budget M19 manqué, un gate refusé ou une cause inconnue laissent l'exécution rouge ; une panne que la liste ne connaît pas se relance à la main. La raison est dans le résumé de l'exécution « MORPHEUS Nightly retry » ([page](specifications/nightly-infrastructure-retry.md)).

GitHub signale l'échec de la première tentative avant la reprise : une alerte suivie d'un vert à la tentative 2 est une panne reprise si le résumé de « MORPHEUS Nightly retry » dit que la relance a été demandée ; sinon, une personne l'a relancée.

Un job qui restaure le cache Maven porte `cache-read-only: true`, sauf `verify` de `ci.yml`, seul à écrire l'archive partagée : `MavenArtifactIntegrityContractTest` refuse un autre écrivain ([page](specifications/maven-artifact-integrity.md)).

## Couverture différentielle des pull requests

Sur les PR, Linux exécute `scripts/check-diff-coverage.py` sur les lignes Java de production ajoutées ou modifiées. Le gate exige simultanément :

```text
changed executable line coverage   >= 80%
changed branch coverage             >= 70%
```

La couverture de branches ne porte que sur les branches JaCoCo situées sur des lignes exécutables changées. Une PR sans branche modifiée n'est donc pas pénalisée artificiellement. Le résultat est écrit dans `validation-output/m21/diff-coverage.txt` et archivé avec les preuves CI.

Cette garde différentielle complète le ratchet global : elle évite qu'une nouvelle logique conditionnelle critique soit ajoutée avec une simple couverture de ligne nominale.

## Qualité et ratchet JaCoCo

La baseline courante est verrouillée à **92,9% lignes / 81,4% branches** sur l'échelle agrégée et **91,4% lignes / 78,3% branches** par module. Les deux chiffres mesurent des populations de lignes différentes : les comparer entre eux n'a pas de sens, et comparer l'un au seuil de l'autre est précisément le défaut que la séparation des clés supprime.

Règle d’évolution :

1. une baisse sous 92,9% lignes ou 81,4% branches agrégées, ou sous 91,4% lignes ou 78,3% branches par module, fait échouer le gate M21 ;
2. les floors D2 40% / 35% restent des minima absolus et ne peuvent jamais affaiblir le ratchet ;
3. une amélioration de couverture ne relève le ratchet qu’après qualification du même SHA exact sur Windows et Linux ;
4. le ratchet n’est jamais abaissé automatiquement ; une baisse nécessite une décision d’audit explicite et motivée ;
5. les compteurs de tests sont eux aussi des ratchets de présence, pas une mesure de qualité autonome ;
6. la couverture ne justifie pas des tests artificiels : les tests doivent conserver une valeur fonctionnelle, de contrat, de sécurité ou d’architecture indépendante du chiffre.

### Relever un ratchet, ou relever un plafond

Ce sont deux gestes différents, et le premier ne donne aucun droit sur le second.

- Un **ratchet** (`config/m21-quality-ratchets.properties`) se relève par décision, tant qu'il reste sous le plafond qualifié **de sa propre échelle** et garde la distance que la règle exige. Cette distance se compte en lignes et en branches couvertes, jamais en points de pourcentage : la plus basse mesure conservée de l'échelle, moins ce que le ratchet exige de la même population, doit valoir au moins **trois fois la dispersion** des runs conservés, et jamais moins de trois fois la dispersion de référence (24 lignes, 11 branches). `CoverageQualificationEvidenceTest#everyCoverageRatchetKeepsThreeTimesTheSpreadUnderTheLowestKeptMeasurement` la calcule sur `config/coverage-qualification/` et refuse un ratchet qui la consomme, en nommant la clé et le compte manquant. Une session qui ne dispose que d'une plateforme peut relever un ratchet dans cette limite.
- Un **plafond** (`PER_MODULE_QUALIFIED_*_RATIO` dans `CoverageQualityGateTest`, `AGGREGATE_QUALIFIED_*_RATIO` dans `AggregateCoverageGateTest`) ne se relève que par une requalification : une mesure exact-head de l'échelle sur Windows **et** sur Linux, au moins deux runs par plateforme, qualifiée sur la plus basse. Les résumés de ces runs remplacent ceux de `config/coverage-qualification/` dans le même changement, et `CoverageQualificationEvidenceTest` exige que chaque plafond soit égal au plus bas ratio de son échelle dans ces fichiers.

Toute hausse d'un ratchet au-delà de cette limite passe donc par une **requalification** du plafond de son échelle, que seuls les runners CI des deux plateformes peuvent fournir : écrire des tests ne suffit pas. Quand les ratchets sont posés au plus haut millième admis, la marge restante est nulle, et le prochain objectif de couverture se planifie avec sa requalification.

Où lire ce qu'il reste : la preuve de chaque gate (`m21-per-module-coverage-summary.txt`, `m21-aggregate-coverage-summary.txt`, décrites ci-dessous) affiche côte à côte la mesure (`lineRatio`, `branchRatio`), le plafond (`qualifiedLineBaseline`, `qualifiedBranchBaseline`) et le ratchet actif (`lineRatchet`, `branchRatchet`). La distance se calcule sur ces valeurs et sur les compteurs de lignes et de branches du même fichier ; elle ne s'écrit pas dans cette page. Dans les résumés **conservés** sous `config/coverage-qualification/`, ces quatre champs sont ceux du commit mesuré, gardés tels quels : ils précèdent la requalification qui s'appuie sur eux et ne disent rien du plafond ni du ratchet en vigueur, qu'aucun test ne lit là. Seuls les compteurs et les ratios y font preuve.

Chaque gate écrit sa propre preuve, dont la première ligne déclare l'échelle mesurée : `CoverageQualityGateTest` écrit `morpheus-architecture-tests/target/m21-per-module-coverage-summary.txt` (`coverageScope=per-module`) et `AggregateCoverageGateTest` écrit `morpheus-architecture-tests/target/m21-aggregate-coverage-summary.txt` (`coverageScope=aggregate`). Les deux fichiers portent la couverture observée, la baseline qualifiée, le ratchet actif et les minima D2 ; la preuve agrégée nomme en outre les modules qu'elle a mesurés (`population=`), et la preuve par module porte, après ses totaux, les compteurs de chaque module (`module.<artifactId>.lineCovered`, `.lineMissed`, `.branchCovered`, `.branchMissed`). Les validateurs refusent de conclure sur une preuve dont l'échelle n'est pas celle qu'ils attendent.

### Le seuil propre à chaque module

Le cliquet total de l'échelle par module compare la somme des rapports : un module qui cesse de se tester s'y dilue dans les lignes couvertes des autres. `CoverageQualityGateTest` compare donc aussi le rapport propre de **chaque** module de la population à `max(plancher D2, seuil du module)`, en lignes et en branches, et refuse en une fois tous les modules en défaut, chacun avec sa grandeur, son ratio, son seuil et le remède : écrire des tests dans ce module. Le cliquet total reste en vigueur à côté ; les deux contrôles sont deux méthodes distinctes.

Les seuils vivent dans `config/m21-per-module-coverage-floors.properties`, seule source de leur valeur : deux clés par module, `<artifactId>.lineCoverageMinimum` et `<artifactId>.branchCoverageMinimum`. Le fichier suit la population dérivée du POM racine : ajouter un module qui porte une classe sous `src/main/java` exige ses deux clés, au plancher D2, dans le même changement ; retirer ou renommer un module retire ses clés. Une clé manquante ou orpheline fait échouer le build sans attendre de mesure (`theFloorFileDeclaresEveryModuleOfThePopulationAndNoOther`). Le gate agrégé et le gate du crédit emprunté ne lisent pas ce fichier (`CoverageScaleSeparationTest`).

Un seuil ne quitte le plancher D2 que sur une preuve conservée qui porte les compteurs du module : `CoverageQualificationEvidenceTest#everyModuleFloorStaysInsideItsQualifiedWindow` refuse un seuil sous le plancher, et, au-dessus, un seuil qui ne garde pas **au moins trois fois** la dispersion du module sous sa plus basse mesure conservée. Il refuse aussi, pour un module que la preuve conservée porte, un seuil qui laisse **plus de neuf fois** cette dispersion sous la même mesure, plancher D2 compris : le plancher n'y est admis que quand aucun seuil plus haut ne tient dans cette bande, et le refus nomme le plus petit seuil admis. Un module que la preuve ne porte pas reste au plancher D2. La dispersion du module est la plus grande de l'écart observé pour le module entre les résumés conservés et de sa référence, celle de l'échelle multipliée par la part du module dans la population de la grandeur, arrondie à l'unité supérieure ; elle se compte en lignes et en branches du module. Poser ou relever un seuil de module est donc une décision dans cette fenêtre de trois à neuf dispersions, comme un ratchet ; l'élargir passe par une requalification. Un seuil ne se baisse jamais pour faire passer un build ; une baisse liée à du code retiré ou à un module scindé se justifie dans la PR.

Une **requalification** garde tels quels les résumés écrits par les gates : ceux de l'échelle par module portent alors les compteurs de chaque module, et c'est sur eux que se lit la fenêtre de chaque seuil. Les deux échelles se requalifient à une seule tête, et les seuils de module se posent après les plafonds, chacun dans sa fenêtre, lignes et branches séparément.

### Le crédit emprunté aux tests des autres modules

Les deux échelles comptent les mêmes lignes et les mêmes branches pour chaque module ; ce qui les sépare est ce que la couverture d'un module doit aux tests qui vivent ailleurs. `BorrowedCoverageGateTest` (`morpheus-coverage-report`, phase `verify`, après le rapport agrégé) le compte par module, en lignes et en branches, et l'écrit dans `morpheus-architecture-tests/target/m21-borrowed-coverage-summary.txt`, dont la première ligne est `coverageScope=borrowed-credit` : ce n'est ni une échelle ni une preuve de couverture, et les validateurs refusent d'y conclure. Le gate échoue :

- quand une classe n'est couverte que par les tests d'autres modules sans figurer dans sa liste exacte, ou quand une classe listée a gagné un test de son propre module et que son entrée n'est pas retirée ;
- quand le total dépasse `borrowedLineCreditMaximum` / `borrowedBranchCreditMaximum` (`config/m21-quality-ratchets.properties`), en nommant les modules dont le crédit a crû. Ce maximum ne fait que baisser ; il est qualifié sur la plus **haute** mesure des deux plateformes ;
- quand les deux rapports d'un module ne comptent pas les mêmes lignes ou branches, quand le rapport propre couvre plus que l'agrégé, ou quand un rapport manque ou est périmé.

Le remède est un test dans le module qui porte la ligne. `morpheus-application` ne peut pas dépendre de `morpheus-store-memory` ni de `morpheus-provider-synthetic`, qui dépendent de lui : ses tests implémentent à la main les ports qu'ils lisent. La décision est [`docs/developer/QUALITY_BUDGETS.md`](QUALITY_BUDGETS.md).

`EnforcementMechanismAccountingTest` écrit `morpheus-architecture-tests/target/enforcement-composition-summary.txt`, la composition de l'enforcement du module d'architecture : sa première ligne (`method=`) nomme la méthode de lecture, les suivantes donnent les classes de test, les déclarations de test, les règles évaluées sur le bytecode, les assertions textuelles selon ce que lit la classe qui les porte, et les interdits textuels de type avec et sans intention. C'est une lecture, pas un gate : seul le compte des interdits sans intention est borné, par `UNEXPLAINED_TYPE_BAN_CEILING`, qui ne fait que baisser. Les classes marquées `@CoherenceCheck`, qui ne lisent que des documents, des scripts, des workflows ou les sources de test, se lancent seules par `./mvnw test -pl morpheus-architecture-tests -Dgroups=coherence` ; la sélection par défaut de `clean verify` ne change pas. Un échec de ces classes et un échec d'une règle sur le code ne se lisent pas de la même façon : à chaque exécution du module, `EnforcementVerdictListener` imprime deux lignes `[enforcement verdict]` (désynchronisation documentaire, violation d'architecture) et écrit `morpheus-architecture-tests/target/enforcement-verdict.txt` — méthode en première ligne, nombre de classes et d'exécutions de chaque nature, puis les tests de chaque verdict, triés. Une exécution restreinte par `-Dtest` ou `-Dgroups` écrit le verdict de sa sélection. La CI publie ce fichier dans l'artefact `m21-integrity-<OS>`.

## Frontière HTTP des corps de requête

Toutes les routes HTTP locales lisent leur corps par `MorpheusHttpRequestDecoder`, celui du serveur : les routeurs construits par `MorpheusHttpServer` qui lisent un corps le reçoivent à la construction, les contextes Query/Saved Views/Export, Policy, Policy Management et Reasoning le reçoivent à `register(...)`. Le décodeur lit par la primitive partagée `HttpRequestBodyReader`, qui délègue à `TimedBoundedInputReader`. La politique active est :

```text
request body max size     65 536 bytes
request body read timeout 15 seconds
```

Aucun routeur `*HttpRoutes` ne lit `getRequestBody()`, n'utilise `HttpRequestBodyReader` ni ne consulte le `Content-Type` lui-même. `RepositoryDocumentationCoherenceTest`, `D2RepositoryHardeningArchitectureTest` et `HttpRoutesTransportBoundaryArchitectureTest` verrouillent cette règle ; `HttpRequestBodyReaderTest` couvre succès, dépassement de taille, timeout et erreur I/O, et `ExtensionRoutesRequestBoundaryParityTest` fige octet pour octet les réponses d'échec des quatre contextes d'extension.

## SCA / dépendances

OWASP Dependency-Check est épinglé à `13.1.0` dans les profils Maven `d2-security` et
`d2-security-tests`. La version exacte est assertée par
`D2RepositoryHardeningArchitectureTest#dependencyAndQualityBaselineIsPinned` — la relire dans
`pom.xml` avant de la citer.

Deux scans, deux périmètres différents :

```text
d2-security          ce que MORPHEUS distribue        test scope ignoré
d2-security-tests    ce que le build exécute          test scope inclus
```

Le SBOM produit (`cyclonedx`, `includeTestScope=false`) et `d2-security` excluent délibérément
le scope `test` : un artefact JUnit ou ArchUnit n'est jamais installé chez un opérateur, et le
faire figurer comme composant du produit décrirait mal ce qui est livré. Mais ces artefacts
s'exécutent sur chaque machine qui construit MORPHEUS, donc `d2-security-tests` les regarde,
avec le même seuil bloquant. Il réutilise la base Dependency-Check déjà préparée par le scan
produit, donc ce second regard ne coûte aucun téléchargement NVD supplémentaire.

Commandes :

```text
./mvnw -Pd2-security       -DautoUpdate=false org.owasp:dependency-check-maven:13.1.0:aggregate
./mvnw -Pd2-security-tests -DautoUpdate=false org.owasp:dependency-check-maven:13.1.0:aggregate
```

Politique :

```text
CVSS >= 7.0      FAIL (les deux scans)
scan error       FAIL
report format    ALL
output           target/d2-security · target/d2-security-tests
```

Les suppressions versionnées dans `config/dependency-check-suppressions.xml` retirent uniquement
deux associations CPE erronées sur des modules internes : `io.github.fturleque:morpheus-store-sqlite`
n'est pas SQLite, `io.github.fturleque:morpheus-cli` n'est pas GitHub CLI. Le vrai driver
`org.xerial:sqlite-jdbc` et toutes les dépendances tierces restent analysés. Le scan produit échoue
si une règle ne sert plus (`failBuildOnUnusedSuppressionRule`), afin d'empêcher une suppression obsolète ou trop large.
Seule la règle de `morpheus-store-sqlite` en est exemptée, par `base="true"` : une base de vulnérabilités reconstruite de
zéro ne fait pas cette association, donc la règle peut ne rien retirer sans être obsolète.
`DependencyCheckSuppressionContractTest` tient la liste exacte des exemptions.

L'indice versionné dans `config/dependency-check-hints.xml`, chargé par les deux profils, fait l'inverse : il ajoute
une association que la base peut perdre. `sqlite-jdbc` embarque le moteur SQLite natif, et une base reconstruite de zéro
classe `cpe:/a:sqlite:sqlite` dans l'écosystème natif, que l'analyseur écarte pour un JAR. L'indice donne le vendeur, le
produit `sqlite` et la version du pilote aux bibliothèques natives extraites du JAR ; sa version suit
`<sqlite-jdbc.version>` (`DependencyCheckWorkflowContractTest`), donc une montée de version du pilote met l'indice à jour
dans le même changement. `security.yml` vérifie après les scans que le rapport produit porte encore
`cpe:2.3:a:sqlite:sqlite` à la version du pilote (`scripts/check-dependency-check-sqlite-identification.py`, échec
`SQLITE_ENGINE_NOT_IDENTIFIED`).

Le workflow **MORPHEUS Security** utilise une base Dependency-Check produite uniquement par des événements de confiance. Sa politique est :

```text
pull_request -> main                 cache trusted uniquement, autoUpdate=false
push         -> main                 refresh trusted + scan
schedule     -> tous les jours 04:17 UTC
manual       -> workflow_dispatch
cache max age on PR                  72 h
```

Le refresh quotidien est volontairement plus fréquent que le TTL de 72 h afin qu'un dépôt calme ne puisse pas entrer dans une fenêtre déterministe où toutes les PR échoueraient faute de base OWASP suffisamment fraîche. `AuditHardeningWorkflowContractTest` verrouille cette invariant.

Un `.github/dependabot.yml` maintient en parallèle des PRs hebdomadaires Maven et GitHub Actions vers `main`. L'activation des alertes de vulnérabilité Dependabot reste un réglage administrateur du dépôt et n'est pas supposée par ce fichier.

## Gate D2 spécialisé

D2 reste un gate local spécialisé avec interdiction de modifier `.github/workflows` dans son périmètre. Il ne remplace pas M21 et n'est donc pas le validateur approprié d'une PR dont l'objet est précisément de modifier les workflows de sécurité.

Windows :

```powershell
.\scripts\validate.cmd d2 -Version 1.2.6 -BaseRef origin/main
```

Linux / WSL :

```bash
MORPHEUS_D2_BASE_REF=origin/main bash ./scripts/validate-d2.sh 1.2.6
```

D2 conserve ses minima absolus de couverture `40% / 35%`, exécute Dependency-Check et exige le portable de la plateforme pour une qualification finale sans skip.

## Packaging et release

Windows portable :

```powershell
.\distribution\build-portable.ps1 -Version 1.2.6
```

Windows setup :

```powershell
.\distribution\build-installer.ps1 -Version 1.2.6
```

Linux portable :

```bash
bash distribution/build-portable.sh 1.2.6
```

`.mvn/maven.config` porte `--strict-checksums` : toute exécution du wrapper échoue sur une somme de contrôle absente ou
fausse au téléchargement d'un artefact, et les jobs de release ne restaurent aucun cache Maven, pour que chaque
artefact distribué soit résolu et vérifié depuis le dépôt distant ([page](specifications/maven-artifact-integrity.md)).

Les builders de release exigent un workspace propre et que le tag attendu pointe exactement sur HEAD avant de produire l'artefact et son checksum SHA-256.

Le workflow **MORPHEUS Release** complète désormais ce contrôle pour les tags `vX.Y.Z` :

- checkout du SHA exact du tag ;
- refus si le commit tagué n'est pas atteignable depuis `main` ;
- build via `distribution/build-release.sh` ;
- attestation GitHub de provenance avec OIDC (`actions/attest` pinné par SHA), dans le job `attest`, le seul à porter les
  permissions `id-token` et `attestations` : il ne fait aucun checkout et n'exécute aucun script, et ne télécharge les
  assets des jobs de construction qu'avec `digest-mismatch: error` ([page](specifications/release-attestation-isolation.md)) ;
- conservation du bundle d'attestation avec les assets ;
- création de la GitHub Release sans `--clobber` ;
- refus d'écraser une release déjà publiée.

Le `.sha256` reste utile pour l'intégrité locale, tandis que l'attestation fournit la preuve d'origine liée au workflow et au commit GitHub.

La release stable publiée est `v1.2.6` jusqu'à publication explicite d'une version suivante ; les corrections de développement ne déplacent jamais un tag existant.

## Tests ciblés

Exemples :

```powershell
.\mvnw.cmd -pl morpheus-domain test
.\mvnw.cmd -pl morpheus-api -am test
.\mvnw.cmd -pl morpheus-architecture-tests -am verify
```

Contrats de durcissement particulièrement importants :

```text
morpheus-store-sqlite/.../SqliteTransactionRunnerTest.java
morpheus-store-sqlite/.../ReleasedSchemaUpgradeTest.java
morpheus-application/.../SyncReliabilityFallbackTest.java
morpheus-api/.../MorpheusRemoteIdentityLifecycleTest.java
morpheus-api/.../ApiRuntimeSqliteSessionTest.java
morpheus-api/.../HttpRequestBodyReaderTest.java
morpheus-provider-sdk/.../ProviderPluginDiscoveryTest.java
morpheus-mcp-transport/.../McpDiagnosticRedactorTest.java
morpheus-architecture-tests/.../ProductReleaseContractTest.java
morpheus-architecture-tests/.../AuditHardeningWorkflowContractTest.java
```

`ReleasedSchemaUpgradeTest` ouvre avec le store courant une base construite par les seules migrations de chaque niveau de schéma publié, garnie de lignes dans toutes les tables qu'une migration ultérieure lit ou réécrit, puis relit ces lignes par les opérations des stores. Les niveaux sont déclarés une fois dans `morpheus-store-sqlite/src/test/resources/released-schema-levels.properties` ; une release y déclare son niveau dans la version qui la suit, et `ReleasedSchemaLevelsDeclarationTest` fait échouer le build tant qu'une version publiée dont les notes existent n'a pas sa ligne. Ces lignes sont écrites par le test, d'après les requêtes d'insertion des stores aux tags. Une seconde fabrique part des bases que les programmes publiés ont eux-mêmes écrites, une par niveau, sous `morpheus-store-sqlite/src/test/resources/published-databases/` (le `README.md` du répertoire dit quel tag, quel commit et quelle commande a produit chacune) : elle les fait monter, retrouve chaque ligne écrite à l'identique, hors la valeur que V020 renomme, et relit identités et historique par les stores. `validate-r2` exige un cas par niveau déclaré pour chaque fabrique, compte lu dans la déclaration.

Une baseline M21 n'est durable que si `validate-m21.ps1` et `validate-m21.sh` ont qualifié exactement le même SHA. `MORPHEUS CI` n'apporte que la preuve Linux ; celle de Windows vient d'une exécution locale ou de la lane nocturne `windows-validators`.

## Parallélisme JUnit

La règle est décidée par [ADR-0115](../architecture/adr/ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md) : le parallélisme JUnit n'est activé que dans un module dont aucun test ne partage un état de la JVM.

Quatre modules l'activent : `morpheus-store-sqlite`, `morpheus-api`, `morpheus-mcp` et `morpheus-cli`. Chacun porte un `src/test/resources/junit-platform.properties` versionné qui rend concurrentes les méthodes et les classes, sur un pool fixe (`config.strategy=fixed`), pour qu'une course ne dépende pas du nombre de cœurs de la machine. Dans ces modules :

- un test qui asserte sur des compteurs les lit sur le runtime ou le recorder qu'il a construit et remis au code testé (la portée de connexion compte sur le recorder de son ouvreur), jamais sur un état du processus ;
- une portée se ferme dans un `finally`, jamais seulement après des assertions ;
- une classe qui change un état lu par toute la JVM — locale ou fuseau par défaut, propriété système, flux standard, pilote de `DriverManager` — est `@Isolated`, dans tout module : `JvmMutatingTestsAreIsolatedArchitectureTest` le refuse sinon. `@ResourceLock` ne suffit pas, il n'ordonne que les tests qui déclarent le même verrou, et les lecteurs de ces valeurs n'en déclarent aucun ;
- une classe qui sature une ressource exprès ou mesure une ressource de toute la JVM est `@Isolated` : `SqliteLocalSecurityContractTest` (sature SQLite), `SqliteDatabaseLeaseTest` (descripteurs de la JVM), `MorpheusRemoteAdversarialClientTest` (ses méthodes remplissent les créneaux d'une même façade), `MorpheusRemoteLoadProfileTest` (ses mesures de temps sont une preuve, et ses méthodes écrivent `target/remote-load-profile.txt`).

Dans `morpheus-store-sqlite` seul, `NoSqliteScopeLeftBehindExtension`, enregistrée par `META-INF/services` et `junit.jupiter.extensions.autodetection.enabled`, lit après chaque test la portée encore attachée au thread (`SqliteConnectionScope.attachedToThisThread()`, visible du paquet seulement), la ferme, et fait échouer le test fautif par son nom. Les trois autres modules n'ouvrent de portée que par les runtimes de production (`ApiRuntime`, `MorpheusMcpRuntime`, `CliRuntime`), qui la ferment eux-mêmes ; l'accesseur n'est pas visible hors de son paquet, et l'extension n'y est pas reprise.

Les tests générés d'une fabrique s'exécutent eux aussi en concurrence. Une classe dont les tests partagent un état posé en `@BeforeAll` le garde en lecture seule, ou est `@Isolated` : `CliCommandTranscriptTest` ne partage que l'espace de travail copié, chaque cas construisant sa base dans son propre répertoire, et `McpToolTranscriptTest` sert ses outils sur une base publiée une fois, sans capacité d'écriture.

Les autres modules restent séquentiels. `MinosPeerLauncherResolutionTest` et `NexusPeerLauncherResolutionTest` posent `java.home` et sont `@Isolated` : activer le parallélisme dans leur module ne les trouverait pas en défaut. Aucun test n'écoute sur un port fixe. Les baux (`SqliteDatabaseLease`) et la quarantaine de l'exécuteur de transactions sont statiques mais indexés par base ou par connexion : deux tests sur deux bases temporaires n'y partagent rien.

Activer le parallélisme dans un autre module est un changement à part, précédé d'exécutions parallèles propres répétées dans ce module.

## Preuves historiques

- R3 / release 1.2.0 : [`../project/validation/VALIDATION_R3.md`](../project/validation/VALIDATION_R3.md)
- D2 historique : [`../project/validation/VALIDATION_D2.md`](../project/validation/VALIDATION_D2.md)
- plan D2 : [`../project/roadmap/D2_EXECUTION.md`](../project/roadmap/D2_EXECUTION.md)

Ces documents historiques conservent les commandes et versions réellement utilisées lors de leur qualification ; ils ne doivent pas être réécrits pour faire croire qu'ils validaient `1.2.6`.
