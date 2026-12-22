---
id: GEN-0133
title: "Toolchain de build : Java 21 et Maven par Wrapper épinglé"
domain: general
rules: true
files: ["**/pom.xml", ".github/workflows/*.yml", ".mvn/wrapper/maven-wrapper.properties", "pom.xml"]
---

# Toolchain de build : Java 21 et Maven par Wrapper épinglé

## Context

MORPHEUS a besoin d'un langage et d'un build maintenables sur une longue durée, sous Windows et Linux, pour un domaine
riche (identités, versions, états temporels, relations, preuves), des providers, un stockage local et trois surfaces
publiques. Un typage fort évite que ce domaine dérive vers des dictionnaires et des chaînes interchangeables. La
technologie des spikes de recherche ne devient pas la fondation par inertie.

Java 21 est une LTS qui apporte records, sealed types et JDBC, et que NEXUS utilise déjà. Maven offre un modèle
déclaratif, multi-module, bien pris en charge par IntelliJ ; les bibliothèques nécessaires sont sur Maven Central. La
direction des dépendances compte, pas le nombre de POM.

### Critères de décision

1. Le même build sur chaque poste et en CI, sans dépendre de ce qui y est installé. Ce critère prime.
2. Un seul écosystème de production, partagé avec NEXUS.
3. Une version plus récente seulement pour un bénéfice concret.

### Alternatives

Étudiées à l'époque (ADR-0016 et ADR-0017, que cet ADR remplace) :

- **Java 25** — aucune de ses fonctionnalités n'est nécessaire ; divergence gratuite avec NEXUS.
- **Go** — bon pour la CLI et la distribution, mais aucun besoin ne compense un second écosystème.
- **Python** — utile aux spikes ; ne justifie pas un runtime et un gestionnaire de paquets de plus.
- **Gradle** — capable, sans avantage concret pour un second modèle de build.
- **Maven 4 avant sa GA** — la fondation ne dépend pas d'une release candidate.
- **Build par scripts** — insuffisant pour les dépendances, les tests et le packaging.
- **Un workflow par jalon** — dette temporaire, CI non durable.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

Le build est en Java 21 et passe par le Maven Wrapper épinglé : le dépôt fixe ainsi lui-même sa toolchain, identique sur
chaque poste et en CI.

1. **Java 21** : Java SE 21 seul dans le code produit, sans preview feature ; `maven.compiler.release` vaut `21` dans le
   POM racine, passé en `<release>` au `maven-compiler-plugin` (`--release 21`). Une autre baseline exige une nouvelle
   décision. Un autre langage ne sert qu'aux outils et spikes, jamais à une seconde implémentation produit.
2. **Sans framework** Java (Spring, Quarkus…) dans le domaine ou la fondation ; providers et stores restent des
   adaptateurs, les contrats sont sérialisables hors JVM. Ni framework web, ni injection, ni bibliothèque CLI ne sont
   fixés ici.
3. **Wrapper** : `mvnw` / `mvnw.cmd` et `.mvn/wrapper/maven-wrapper.properties` (`only-script`, épinglé par SHA-256)
   fixent la version. L'Enforcer `enforce-foundation` impose `requireMavenVersion` `[3.9.16,4.0.0)`,
   `requireJavaVersion` `[21,22)` (JDK plus récent refusé) et `dependencyConvergence`. Maven 4 attend sa GA, une
   vérification de compatibilité, un changement de l'Enforcer et une nouvelle décision.
4. **Un seul chemin** : `./mvnw clean verify` (`.\mvnw.cmd` sous Windows). La CI requise, `.github/workflows/ci.yml`, le
   lance avec un JDK 21 sur la tête exacte, Linux et Windows, à chaque pull request et push sur `main`. Aucun workflow
   propre à un jalon.
5. **Invariants** : tests unitaires et d'architecture dans le build standard, fixtures de
   `experiments/m0/fixtures/` en non-régression ; versions explicites ou centralisées ;
   Maven Central seul ; aucun secret pour tester ; build hors réseau une fois le cache rempli. Les modules sont les
   `<module>` du POM racine.

Périmètre : POM, Wrapper, workflows. Hors périmètre : packaging (ADR-0185).

## Do's and Don'ts

### Do

- Lire la version de Maven dans `.mvn/wrapper/maven-wrapper.properties`.
- Exécuter `./mvnw clean verify` avant de déclarer une PR prête.
- Faire appeler le Wrapper par la CI, avec un JDK 21.

### Don't

- Ne pas lancer un `mvn` installé sur le poste, ni ouvrir en CI un chemin qui contourne le Wrapper.
- Ne pas utiliser d'API Java postérieure à 21.
- Ne pas embarquer de dépendance Python dans le runtime produit.
- Ne pas déclarer de dépôt Maven dans un POM.
- Ne pas rendre advisory le job CI exact-head.

## Consequences

### Positive

- La version de Maven et la cible Java sont les mêmes partout.
- Le domaine est fortement typé, sur une LTS commune avec NEXUS.
- Le workflow de CI n'est pas recréé à chaque jalon ; les validateurs locaux restent utilisables à côté.

### Negative

- Les fonctionnalités postérieures à Java 21 et les nouveautés de Maven 4 sont hors de portée.
- Un développeur doit installer un JDK 21, même s'il a plus récent.
- Le runtime est plus lourd qu'un binaire Go, et le XML plus verbeux.
- Le packaging Windows demande des outils complémentaires.

### Risks

- La baseline devient trop ancienne : la réévaluer quand une fonctionnalité, une dépendance ou une politique de support
  apporte un bénéfice concret.
- Un runner CI tombe avant le build : ce n'est pas un défaut du code ; relancer, ne pas contourner.

### Réversibilité

Monter de version Java ou Maven change le POM racine, le Wrapper et les workflows, plus les postes et le runtime
embarqué ; les POM restent en Maven 3 classique pour limiter ce coût. Revenir à un Java plus ancien demanderait de
réécrire le code qui emploie Java 21. Changer d'outil de build réécrirait tous les POM.

## Compliance and Enforcement

### Automated Enforcement

- Enforcer `enforce-foundation` du `pom.xml` racine : le build échoue hors des bornes.
- Règle Archgate `GEN-0133-toolchain-java-21-et-maven-wrapper.rules.ts` (hors CI) : `compiler-release-is-21`,
  `workflows-install-java-21`, `no-preview-features`, `maven-version-is-enforced`, `wrapper-distribution-is-pinned`,
  `no-extra-maven-repository`, `workflows-run-the-wrapper`.
- Dans `morpheus-architecture-tests` :
  `RepositoryDocumentationCoherenceTest#rootBuildEnforcerPinsQualifiedJavaAndDependencyConvergence` (bornes du POM),
  `AuditHardeningWorkflowContractTest#sonarAnalysisNeverRunsOnPullRequestsAndStaysOutOfTheRequiredVerifyJob` (job
  exact-head jamais advisory),
  `GateReachabilityArchitectureTest#theScriptTestsRunOnEachLegOfTheContinuousIntegrationWorkflow` (Linux et Windows).

### Manual Enforcement

- La revue vérifie l'absence de framework dans le domaine et l'absence de workflow propre à un jalon.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 2, contraintes](../arc42/02-contraintes.md) (CT-1, CT-2).
- Étude ou PR : [VALIDATION_M0](../../project/validation/VALIDATION_M0.md),
  [VALIDATION_M1](../../project/validation/VALIDATION_M1.md) ;
  [architecture du code](../../developer/ARCHITECTURE.md) ; ADR-0182 (SQLite par JDBC).
- Remplace : [ADR-0016](../../project/history/adr/0016-java-21-production-baseline.md),
  [ADR-0017](../../project/history/adr/0017-maven-build-foundation.md) · Remplacé par : —
