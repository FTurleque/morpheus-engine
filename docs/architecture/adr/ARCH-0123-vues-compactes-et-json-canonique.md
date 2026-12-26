---
id: ARCH-0123
title: "Vues compactes typées et JSON canonique"
domain: architecture
rules: true
files: ["morpheus-application/pom.xml", "morpheus-application/src/main/java/**/*.java", "morpheus-domain/pom.xml", "morpheus-domain/src/main/java/**/*.java"]
---

# Vues compactes typées et JSON canonique

## Context

Les lectures métier (ADR-0192), l'[analyse de changement](../../developer/CHANGE_ANALYSIS.md) et le rapport de qualité
(ADR-0124) rendent des objets applicatifs riches. Les scripts, les agents et les transports ont besoin d'une forme
stable : mêmes champs, même ordre, mêmes octets pour une même réponse.

Les adaptateurs échangent aussi du JSON qui n'est pas une vue : corps de requête HTTP, enveloppes MCP, réponses des
pairs MINOS et NEXUS. Le classement, la fusion de moteurs et la compression par budget de jetons relèvent de NEXUS
(ADR-0180).

### Critères de décision

1. Une même réponse donne les mêmes octets sur tous les transports. Ce critère prime.
2. Un champ interne du modèle ne fuit pas dans le contrat exposé.
3. Le domaine et l'application restent sans bibliothèque JSON.

### Alternatives

Toutes ont été étudiées à l'époque (ADR-0123).

- **Sérialiser les objets du domaine ou des stores** — leur forme suit le modèle, pas le contrat, et fuit des types
  techniques.
- **Confier les vues à une bibliothèque JSON générique** — l'ordre des champs et le traitement des absences dépendraient
  de sa configuration.
- **Persister le JSON des vues** — la vue est une exposition ; la vérité reste dans les stores.

### Contenu des vues

- `CompactQueryViewService`, `CompactChangeAnalysisViewService` et `CompactQualityReportService` construisent les vues
  `find_requirements`, `trace_requirement`, `get_change_context`, `analyze_change` et `get_quality_report`. Identités,
  `SourceLocator` et `Instant` (ISO-8601) y sont des chaînes, un enum son `name()`.
- Une vue adossée à un snapshot en porte les métadonnées. `find_requirements` porte le texte de recherche normalisé et
  sa page ; comme `RequirementSearchPage` garde la requête qui l'a produite, une page ne peut pas être présentée avec un
  autre texte.
- La provenance compacte garde fournisseur, version, source, identifiant externe, révision source et `evidenceId`.
- Le graphe de trace expose nœuds et liens sans nouvelle traversée. `PathStepView` porte aussi le lien tel que persisté,
  sans quoi une traversée entrante serait illisible.
- Un avertissement naît d'un fait observable : changement absent, cible `AFFECTS` sans occurrence `CURRENT`,
  disponibilité d'une référence externe, evidence absente. Les vues de requête emploient `CompactWarningCode` ;
  `AnalysisWarningView` admet une exigence facultative.

### Contrat du sérialiseur

`CanonicalJsonSerializer` accepte record, `String`, `char`, `URI`, booléen, nombre fini, enum, `Optional`, collection,
tableau, `Map` à clés `String` et `null`. Les champs suivent l'ordre de déclaration du record, les clés de map l'ordre
lexicographique, les collections l'ordre du DTO ; un `Optional` vide donne `null`. Il échappe guillemets, barres
inverses, caractères de contrôle et demi-codets de substitution, sans mise en forme. Le plafond d'octets de `toUtf8`
s'applique pendant le rendu. Sa réflexion se limite à `Class.getRecordComponents()`, à l'accesseur de chaque
`RecordComponent` et à `java.lang.reflect.Array`.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

Une réponse s'expose par un record compact et un sérialiseur maison : c'est la seule option dont les octets ne dépendent
ni du modèle ni d'une configuration.

1. **Vues typées** : record de `application.{query,analysis,quality}.compact` construit par son service de projection ;
   aucun objet de domaine ni de store n'est sérialisé.
2. **Métadonnées** : `QueryMetadata(schemaVersion, operation)` partout ; `schemaVersion` positif (`SCHEMA_VERSION` du
   service), `operation` non vide. `find_requirements` ne reçoit qu'une `RequirementSearchPage`, avec sa
   `RequirementSearchQuery`.
3. **Identité** : `DomainIdentity`, `EntityVersionId`, version de spécification et snapshot restent distincts.
4. **Evidence** : référencées, dédupliquées, triées ; une absente laisse la donnée avec `EVIDENCE_NOT_FOUND`, une
   projection absente échoue.
5. **Trace** : rien d'ajouté au graphe ; `truncated` et `truncationReason` (ADR-0183) ; `BROKEN_REFERENCE` garde
   l'identité du lien ; `PathStepView` porte le sens (`from`, `into`).
6. **Avertissements** : code, sévérité, message, détails ; dédupliqués, ordonnés. `WarningView` n'admet que `WARNING`,
   `AnalysisWarningView` aussi `INFO` ; `REFERENCE_RESOLVED` n'en donne aucun.
7. **Sérialiseur** : `CanonicalJsonSerializer` seul ; il refuse type hors liste, clé non `String`, `NaN`, infini ;
   `toUtf8` est borné par `CanonicalJsonSerializer.DEFAULT_MAX_UTF8_BYTES`. Ni horodatage ni empreinte en projection,
   aucun JSON de vue persisté ; il n'instancie ni ne charge de classe.
8. **Jackson 3** (`tools.jackson`) : JSON hors vue, adaptateurs seuls. Un corps HTTP passe par le seul `JsonMapper` de
   `morpheus-api`, `MorpheusHttpRequestDecoder` (`FAIL_ON_UNKNOWN_PROPERTIES`, `FAIL_ON_TRAILING_TOKENS`). Aucun typage
   par défaut.

Périmètre : vues, sérialiseur, JSON des adaptateurs. Hors périmètre : classement et compression.

## Do's and Don'ts

### Do

- Trier une collection par identité avant de la mettre dans une vue.
- Donner un plafond d'octets à une charge de transport.
- Rendre une donnée incomplète par un avertissement structuré, pas par son retrait.

### Don't

- Ne pas introduire Jackson ni une autre bibliothèque JSON dans `morpheus-domain` ou `morpheus-application`.
- Ne pas construire un second `JsonMapper` dans `morpheus-api`.
- Ne jamais appeler `activateDefaultTyping(` ou `enableDefaultTyping(`.
- Ne pas classer, fusionner ou compresser une réponse par budget de jetons.

## Consequences

### Positive

- Les sorties se comparent, se mettent en cache et se testent à l'octet, y compris après réouverture de la base.
- Le contrat exposé évolue séparément du modèle.

### Negative

- Chaque surface nouvelle demande ses DTO et sa projection.
- Deux familles de JSON coexistent, avec deux jeux de règles.

### Risks

- Une collection non triée en amont garde l'ordre de sa source : le sérialiseur n'ordonne que les clés de map.
- Les passerelles MINOS et NEXUS lisent la réponse d'un pair avec `FAIL_ON_UNKNOWN_PROPERTIES` désactivé : la règle
  stricte vaut pour les corps HTTP reçus, pas pour elles.

### Réversibilité

Aucune vue n'est persistée, donc aucune donnée à migrer. Changer de sérialiseur change en revanche les octets de toutes
les surfaces, que des clients peuvent comparer : cela demande une nouvelle `schemaVersion`.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0123-vues-compactes-et-json-canonique.rules.ts` : `inner-layers-have-no-jackson`.
- `ApplicationTechnologyBoundaryArchitectureTest` (`morpheus-architecture-tests`) : aucune bibliothèque JSON dans
  l'application, et réflexion limitée aux classes nommées.
- `CanonicalJsonSerializerTest` (même module) : ordre, valeurs nulles, échappement, refus.
- `CompactQueryViewContractTest`, `RequirementQueryMetadataRetentionTest`, `ChangeAnalysisContractTest`,
  `AggregateQualityReportContractTest` et `TraceabilityTruncationContractTest` (même module) : contenu des vues, octets
  identiques et parité des stores.
- `D2RepositoryHardeningArchitectureTest` (même module) : `untrustedJsonRemainsStrictAndDefaultTypingIsNotActivated` et
  version de Jackson épinglée (`dependencyAndQualityBaselineIsPinned`).
- `HttpRoutesTransportBoundaryArchitectureTest#everyApiJsonMapperIsStrictAboutUnknownPropertiesAndTrailingTokens` (même
  module) et `JacksonSecurityRegressionTest` (`morpheus-api`) : décodage strict.

### Manual Enforcement

- La revue vérifie `QueryMetadata` sur toute nouvelle vue : aucun test transverse ne le fait.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M5](../../project/validation/VALIDATION_M5.md), [VALIDATION_M8](../../project/validation/VALIDATION_M8.md).
- Voir aussi : [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (qualité),
  [ADR-0192](ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) (lectures),
  [ADR-0179](ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md) (MCP),
  [ADR-0180](ARCH-0180-garder-chaque-moteur-autonome-derriere-un-contrat-explicite.md) (rôle de NEXUS),
  [ADR-0183](ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) (traversée).
- Remplace : [ADR-0047](../../project/history/adr/0047-compact-query-views-and-canonical-json.md), [ADR-0058](../../project/history/adr/0058-compact-change-analysis-and-canonical-json.md) · Remplacé par : —
