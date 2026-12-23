# Tâches : donner un appelant de production à tout type public du produit (AUD-QUA-27)

## 1. Décision du mainteneur

- [x] 1.1 Trancher le sort de chacune des dix classes (supprimer, câbler, ou garder avec une raison écrite), design.md
  D1, et l'inscrire dans la description de la PR — exigence : `dead-code-refusal` › A public type of a product module
  SHALL have a production caller or a written reason ; vérification : une ligne par classe dans la PR
  Fait : décision du mainteneur (D1), toutes supprimées sauf `ExternalTraceabilityLinkFactory` gardée avec raison ; la liste par classe est dans le corps du commit.
- [x] 1.2 Trancher le traitement de chaque ADR qui nomme une classe supprimée (DATA-0125 (archivé), BE-0020 (archivé), BE-0035 (archivé), ARCH-0150,
  ARCH-0136, DATA-0141, DATA-0142), design.md D4 — vérification : décision écrite dans la PR ; aucun ADR déclaré accepté
  sans le mainteneur
  Fait : défaut D4 pris. ARCH-0136, DATA-0141, SEC-0157, BE-0035 (archivé) (noms) et ARCH-0150 clarifiés sans changer leur sens ; BE-0174, DATA-0175 et DATA-0176 écrits « Proposée » pour remplacer BE-0020 (archivé), DATA-0125 (archivé), BE-0035 (archivé) et DATA-0036 (archivé), qui gardent leur statut. Aucune ADR déclarée acceptée.
- [x] 1.3 Instruire `ExternalTraceabilityLinkFactory` : quelle classe livrée tient le point 4 de DATA-0142 — vérification :
  classe nommée dans design.md, ou décision de câblage
  Fait : aucune classe livrée ne tient le point 4 de DATA-0142 en dehors de la fabrique ; elle est gardée et listée (design.md, D1).

## 2. Porte des types publics

- [x] 2.1 Écrire `UnreferencedPublicTypeArchitectureTest` (à écrire) avec ses tests de forme sur des sources plantées :
  type nommé seulement par ses tests, type déclaré par un `META-INF/services`, module d'outillage, entrée sans raison,
  entrée périmée — exigence : `dead-code-refusal` › A public type of a product module SHALL have a production caller or a
  written reason ; vérification : chaque test de forme échoue sur la violation plantée puis passe, trace dans la PR
  Fait : onze tests de forme ; trace rouge `gate1.log` (neuf classes du lot nommées), verte une fois la table remplie.
- [x] 2.2 Remplir la table d'exceptions de la porte avec les types du lot et de leur cascade (raison : « en attente de la
  décision AUD-QUA-27 »), design.md D5 — vérification : `./mvnw test -pl morpheus-architecture-tests -Dtest=UnreferencedPublicTypeArchitectureTest` vert ; justification de PR (test d'architecture nouveau)
  Fait : table remplie, `UnreferencedPublicTypeArchitectureTest` vert avec les dix entrées, puis vidée classe par classe (3.1).
- [x] 2.3 Prouver que la porte ne retient pas zéro type (garde de la forme « too few public types examined », comme la
  porte des méthodes) — vérification : la garde échoue sur un ensemble vide planté
  Fait : `aScanThatExaminesTooFewTypesFailsInsteadOfPassingOnNothing`.

## 3. Exécution de la décision, classe par classe

- [x] 3.1 Pour chaque classe à supprimer : retirer la classe, les types de sa cascade (design.md, Contexte) et leurs
  tests, puis son entrée de la table de la porte — exigence : `dead-code-refusal` › A public type of a product module
  SHALL have a production caller or a written reason, scénario « No type of the audit remains without a production
  caller or a reason » ; vérification : la porte passe et l'entrée retirée n'y est plus
  Fait : neuf classes et leur cascade supprimées avec leurs tests ; la porte ne nomme plus que la fabrique gardée.
- [x] 3.2 Si `LocalSourceWatcher`, `ProjectDiscoveryService` ou `WorkspaceRootResolver` partent : les retirer de
  `ApplicationTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES` et de l'énumération balisée d'ARCH-0150, et baisser
  d'autant la clé `ApplicationTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES` de
  `config/debt-counter-ratchets.properties` dans le même commit — vérification :
  `./mvnw test -pl morpheus-architecture-tests -Dtest=ApplicationTechnologyBoundaryArchitectureTest+ProductionClassListsArchitectureTest` vert ; justification de PR (fichier de ratchet, baisse d'un compteur de dette)
  Fait : `CONFINED_FAMILIES` 26 vers 23 dans le test et dans `config/debt-counter-ratchets.properties`, énumération d'ARCH-0150 retirée ; `ApplicationTechnologyBoundaryArchitectureTest` et `ProductionClassListsArchitectureTest` verts.
- [x] 3.3 Si `LocalSourceWatcher` part : retirer `LocalSourceWatcher.java#IOException` de `SilentCatchArchitectureTest`,
  ajouter à ce change un delta MODIFIED (ou RENAMED) de `workspace-boundary-scan-cost` › What a scan remembers MUST NOT
  outlive that scan nor reach the watcher, et mettre à jour `docs/developer/specifications/workspace-boundary-scan-cost.md`
  — vérification : `openspec validate give-every-public-type-of-the-product-a-production-caller --strict`, `SilentCatchArchitectureTest` vert
  Fait : delta ADDED/REMOVED de `workspace-boundary-scan-cost` (un MODIFIED ne peut pas retirer un scénario), `openspec validate --strict` vert, `SilentCatchArchitectureTest` vert.
- [x] 3.4 Si `ExternalLinkPolicy` part : retirer `ExternalLinkPolicyTest` des `-Dtest` de `scripts/validate-m19.ps1` et
  `scripts/validate-m19.sh` (en ASCII pur pour le `.ps1`), et corriger `docs/developer/OPERABILITY.md` — vérification :
  `GateReachabilityArchitectureTest` vert, `scripts\validate.cmd m19` relu sur un run réel
  Partiel : `ExternalLinkPolicyTest` retiré des deux validateurs m19 (le `.ps1` reste ASCII), OPERABILITY.md corrigé, `GateReachabilityArchitectureTest` vert ; `validate-m19` relu sur le run nocturne 50965546856 (`a8b7530b`, 22/12/2026), Windows et Linux : les étapes de tests qui portent la sélection finissent en `BUILD SUCCESS`. Le validateur conclut pourtant en échec, sur le seul budget de performance `M19FullPublishPerformanceGate`, étranger à cette sélection.
- [x] 3.5 Pour chaque classe à câbler : la surface qui la construit, son test d'intégration de bout en bout, et, si la
  surface est publique, sa ligne de `contracts/public-surfaces.tsv` et son opération OpenAPI bornée — vérification :
  `PublicSurfaceManifestCoversEveryServedCliCommandTest`, `PublicHttpRouteConvergenceTest`,
  `PublicSurfaceManifestCoversEveryServedToolTest` verts ; justification de PR (manifeste, OpenAPI)
  Sans objet : aucune classe n'est câblée (D1), aucune surface publique ne change ; `contracts/public-surfaces.tsv` et l'OpenAPI ne bougent pas.
- [x] 3.6 Avant chaque suppression de méthodes `@Test`, comparer le compte d'exécutions déclarées restant à
  `testsMinimum` et `architectureTestsMinimum` de `config/m21-quality-ratchets.properties` — vérification : les
  validateurs `validate-m21` et `validate-d2` passent sans baisser de clé
  Partiel : mesuré sur un `./mvnw test` complet du réacteur (rapports de classes sans source écartés) : 3 816 déclarées pour `testsMinimum` 3801, 1 155 d'architecture pour 1141, 1 882 générées pour 1872 ; base avant changement 3 811 / 1 155 / 1 882. 71 exécutions déclarées retirées, 11 ajoutées par la porte, 65 tests réels ajoutés (`ReasoningContractsValidationTest`, `SourceFingerprintValueTest`, `QueryDefinitionCodecFormTest`, `PortfolioObservationRefusalTest`) ; aucune clé touchée. `validate-m21` et `validate-d2` verts sans baisse de clé : jobs `Validator m21 (Windows)`, `Validator d2 (Windows)` et `Validator validate-d2.sh (Linux)` du run nocturne 50965546856 (`a8b7530b`).

## 4. Documentation et ADR

- [x] 4.1 Corriger `docs/developer/REMOTE_SERVER_PLATFORM.md` (ligne du watcher) selon la décision — vérification :
  `RepositoryDocumentationCoherenceTest` vert
  Fait : `RepositoryDocumentationCoherenceTest` vert.
- [x] 4.2 Rédiger les ADR consolidés ou les archivages décidés en 1.2 (gabarit `docs/architecture/adr/gabarit/template.md`,
  numéro suivant le plus haut du registre et de l'archive, ligne d'index et `docs/architecture/arc42/09-decisions.md`) —
  vérification : `AdrIndexCoherenceTest`, `AdrBriefingBudgetTest`, `OpenSpecDecisionRecordCitationTest` verts
  Fait : `AdrIndexCoherenceTest`, `AdrBriefingBudgetTest` et `OpenSpecDecisionRecordCitationTest` verts.
- [x] 4.3 Mettre à jour `docs/developer/specifications/dead-code-refusal.md` : exigence R4, diagramme des portes, écarts
  et traçabilité — vérification : page relue, liens résolus par `RepositoryDocumentationCoherenceTest`
  Fait : R4, diagramme, écarts et traçabilité.

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate give-every-public-type-of-the-product-a-production-caller --strict` — vérification :
  aucun avertissement
  Fait : « Change ... is valid ».
- [x] 5.2 Compléter la matrice de traçabilité de `docs/developer/specifications/dead-code-refusal.md` (exigence →
  scénario → conception → tâche → preuve) — vérification : chaque scénario a une preuve ou « preuve manquante »
  Fait : cinq lignes R4, chacune avec sa preuve.
- [x] 5.3 À l'archivage, éditer le `## Purpose` de `openspec/specs/dead-code-refusal/spec.md` pour nommer les types —
  vérification : `openspec validate --specs --strict`
  Fait : le `## Purpose` nomme les types ; la spécification `dead-code-refusal` est valide en mode strict.
- [x] 5.4 Lancer `./mvnw clean verify` puis `./mvnw test -pl morpheus-architecture-tests` — vérification : verts, et `morpheus-architecture-tests/target/enforcement-verdict.txt` sans violation
  Preuve (`b21e550f`) : `scripts/validate-m21.ps1 -Version 1.2.2 -SkipPortable`, soit un `clean verify` de tout le réacteur, vert ; 3849 exécutions déclarées (seuil 3801), 1882 générées (1872), 1160 d'architecture (1141) ; couverture du diff 99,10 % en lignes et 97,14 % en branches. Après la fusion de `main` : tests d'architecture et de cohérence verts, 0 dérive documentaire, 0 violation.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
- Débloque `count-only-production-sources-as-callers-of-a-public-method` (AUD-QUA-28) et
  `order-the-refusal-of-a-requirement-delta-application-plan` (AUD-QUA-38).
