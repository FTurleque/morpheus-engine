# Spécifications consolidées par capacité

Ce dossier donne, pour chaque capacité OpenSpec, la vue durable qu'une spec ne porte pas : le comportement en
français, les diagrammes maintenus, les écarts connus et la traçabilité jusqu'aux tests. La spec de référence reste
la seule source normative : une page de ce dossier la résume et la relie, elle ne la remplace pas.

| Document | Rôle | Mis à jour par |
|---|---|---|
| `openspec/specs/<capacité>/spec.md` | exigences et scénarios normatifs, en vigueur | l'archivage d'un changement |
| `openspec/changes/<changement>/` | évolution proposée, conception propre au changement | le changement, jusqu'à son archivage |
| `docs/developer/specifications/<capacité>.md` | vue consolidée, diagrammes, écarts, traçabilité | le groupe de tâches qui change la capacité |
| `docs/architecture/arc42/` | vues d'ensemble, frontières, scénarios transverses | les changements d'architecture |
| `docs/architecture/adr/` | décisions durables et leurs conséquences | un ADR, selon `.claude/rules/adr.md` |

Le mode d'emploi du schéma qui produit les specs est dans [`../OPENSPEC_SCHEMA.md`](../OPENSPEC_SCHEMA.md).

## Pages disponibles

Chaque capacité de `openspec/specs/` a sa page, une capacité qu'un changement ajoute a la sienne avant son archivage, et chaque page ouvre ses diagrammes par le tableau de ses vues. Le relevé
de couverture du 2026-11-03 est dans [`AUDIT_SPECIFICATIONS_OPENSPEC_2026-11-03.md`](../../project/audits/AUDIT_SPECIFICATIONS_OPENSPEC_2026-11-03.md).

### Frontière HTTP locale et distante

Vue commune : la séquence de la façade distante, dans [`remote-access-journal.md`](remote-access-journal.md#séquence-de-la-façade-distante).

| Capacité | Page | Spec de référence |
|---|---|---|
| `http-path-decoding` | [lecture du chemin d'une requête](http-path-decoding.md) | [spec](../../../openspec/specs/http-path-decoding/spec.md) |
| `http-response-headers` | [en-têtes de sécurité des réponses](http-response-headers.md) | [spec](../../../openspec/specs/http-response-headers/spec.md) |
| `local-admission-control` | [admission des requêtes du serveur local](local-admission-control.md) | [spec](../../../openspec/specs/local-admission-control/spec.md) |
| `database-worker-admission` | [admission du travail de base de données](database-worker-admission.md) | [spec](../../../openspec/specs/database-worker-admission/spec.md) |
| `scheduler-availability` | [disponibilité de l'ordonnanceur pendant une attente SQLite](scheduler-availability.md) | [spec](../../../openspec/specs/scheduler-availability/spec.md) |
| `http-failure-disclosure` | [texte d'un échec rendu à un appelant HTTP](http-failure-disclosure.md) | [spec](../../../openspec/specs/http-failure-disclosure/spec.md) |
| `http-failure-status-mapping` | [statut et code de chaque échec HTTP](http-failure-status-mapping.md) | [spec](../../../openspec/specs/http-failure-status-mapping/spec.md) |
| `named-entity-resolution` | [réponse à un projet, un changement ou une exigence absents](named-entity-resolution.md) | [spec](../../../openspec/specs/named-entity-resolution/spec.md) |
| `registered-workspace-resolution` | [répertoire d'un projet enregistré](registered-workspace-resolution.md) | [spec](../../../openspec/specs/registered-workspace-resolution/spec.md) |
| `http-change-analysis` | [analyse d'un changement servie en HTTP](http-change-analysis.md) | [spec](../../../openspec/specs/http-change-analysis/spec.md) |
| `http-service-answer-types` | [réponses typées des services de l'adaptateur HTTP](http-service-answer-types.md) | [spec](../../../openspec/specs/http-service-answer-types/spec.md) |
| `remote-access-journal` | [journal d'accès du serveur distant](remote-access-journal.md) | [spec](../../../openspec/specs/remote-access-journal/spec.md) |
| `remote-proxy-upstream-bounds` | [bornes des appels du proxy distant](remote-proxy-upstream-bounds.md) | [spec](../../../openspec/specs/remote-proxy-upstream-bounds/spec.md) |
| `remote-pre-authentication-bounds` | [bornes avant authentification du serveur distant](remote-pre-authentication-bounds.md) | [spec](../../../openspec/specs/remote-pre-authentication-bounds/spec.md) |
| `remote-credential-file-trust` | [confiance accordée aux fichiers d'identifiants du serveur distant](remote-credential-file-trust.md) | [spec](../../../openspec/specs/remote-credential-file-trust/spec.md) |
| `local-api-trust-boundary` | [frontière de confiance de l'API locale](local-api-trust-boundary.md) | [spec](../../../openspec/specs/local-api-trust-boundary/spec.md) |

### Surfaces publiques et adaptateurs CLI et MCP

| Capacité | Page | Spec de référence |
|---|---|---|
| `public-surface-convergence` | [convergence des surfaces publiques](public-surface-convergence.md) | [spec](../../../openspec/specs/public-surface-convergence/spec.md) |
| `public-payload-convergence` | [convergence du contenu des réponses publiques](public-payload-convergence.md) | [spec](../../../openspec/specs/public-payload-convergence/spec.md) |
| `adapter-capability-decomposition` | [commandes et outils servis par des classes de capacité](adapter-capability-decomposition.md) | [spec](../../../openspec/specs/adapter-capability-decomposition/spec.md) |
| `cli-argument-base` | [base d'arguments de la CLI](cli-argument-base.md) | [spec](../../../openspec/specs/cli-argument-base/spec.md) |
| `cli-command-help` | [aide d'une commande de la CLI](cli-command-help.md) | [spec](../../../openspec/specs/cli-command-help/spec.md) |
| `cli-help-organization` | [ordre et titres de l'aide de la CLI](cli-help-organization.md) | [spec](../../../openspec/specs/cli-help-organization/spec.md) |
| `cli-project-resolution` | [projet d'une commande sans `--project`](cli-project-resolution.md) | [spec](../../../openspec/specs/cli-project-resolution/spec.md) |
| `failure-text-ownership` | [texte d'un échec formé par un seul propriétaire](failure-text-ownership.md) | [spec](../../../openspec/specs/failure-text-ownership/spec.md) |
| `payload-map-construction` | [construction des cartes de réponse](payload-map-construction.md) | [spec](../../../openspec/specs/payload-map-construction/spec.md) |
| `mcp-catalogue-self-description` | [ce que le serveur MCP dit de lui-même](mcp-catalogue-self-description.md) | [spec](../../../openspec/specs/mcp-catalogue-self-description/spec.md) |
| `mcp-project-bootstrap` | [découvrir et rafraîchir un projet par MCP](mcp-project-bootstrap.md) | [spec](../../../openspec/specs/mcp-project-bootstrap/spec.md) |
| `mcp-quality-and-analysis` | [lire la qualité et l'impact d'un changement par MCP](mcp-quality-and-analysis.md) | [spec](../../../openspec/specs/mcp-quality-and-analysis/spec.md) |
| `mcp-tool-profile` | [profil d'outils servi par le serveur MCP](mcp-tool-profile.md) | [spec](../../../openspec/specs/mcp-tool-profile/spec.md) |
| `mcp-tool-failure-contract` | [échec d'un outil MCP et borne d'un appel](mcp-tool-failure-contract.md) | [spec](../../../openspec/specs/mcp-tool-failure-contract/spec.md) |
| `mcp-peer-launch-command` | [commande de lancement d'un pair MCP](mcp-peer-launch-command.md) | [spec](../../../openspec/specs/mcp-peer-launch-command/spec.md) |
| `mcp-peer-settings-resolution` | [résolution des réglages d'un pair MCP](mcp-peer-settings-resolution.md) | [spec](../../../openspec/specs/mcp-peer-settings-resolution/spec.md) |
| `mcp-peer-gateway-lifecycle` | [cycle de vie d'un client de pair MCP](mcp-peer-gateway-lifecycle.md) | [spec](../../../openspec/specs/mcp-peer-gateway-lifecycle/spec.md) |
| `mcp-peer-response-contract` | [réponses réelles des pairs MCP rejouées](mcp-peer-response-contract.md) | [spec](../../../openspec/specs/mcp-peer-response-contract/spec.md) |
| `launch-environment-disclosure` | [variables d'environnement documentées](launch-environment-disclosure.md) | [spec](../../../openspec/specs/launch-environment-disclosure/spec.md) |

### Persistance SQLite et stores

| Capacité | Page | Spec de référence |
|---|---|---|
| `local-state-file-privacy` | [fichiers d'état privés](local-state-file-privacy.md) | [spec](../../../openspec/specs/local-state-file-privacy/spec.md) |
| `sqlite-connection-policy` | [politique de connexion SQLite d'une opération](sqlite-connection-policy.md) | [spec](../../../openspec/specs/sqlite-connection-policy/spec.md) |
| `sqlite-index-coverage` | [couverture des index SQLite](sqlite-index-coverage.md) | [spec](../../../openspec/specs/sqlite-index-coverage/spec.md) |
| `sqlite-read-shaping` | [filtre et ordre des lectures SQLite](sqlite-read-shaping.md) | [spec](../../../openspec/specs/sqlite-read-shaping/spec.md) |
| `sqlite-schema-history` | [historique des migrations du schéma SQLite](sqlite-schema-history.md) | [spec](../../../openspec/specs/sqlite-schema-history/spec.md) |
| `sqlite-store-packages` | [paquets du store SQLite](sqlite-store-packages.md) | [spec](../../../openspec/specs/sqlite-store-packages/spec.md) |
| `composition-state-snapshot-integrity` | [un état de composition pour un snapshot existant](composition-state-snapshot-integrity.md) | [spec](../../../openspec/specs/composition-state-snapshot-integrity/spec.md) |
| `store-closed-refusal` | [refus d'un store SQLite fermé](store-closed-refusal.md) | [spec](../../../openspec/specs/store-closed-refusal/spec.md) |
| `released-schema-upgrade` | [mise à niveau depuis chaque schéma publié](released-schema-upgrade.md) | [spec](../../../openspec/specs/released-schema-upgrade/spec.md) |
| `schema-upgrade-guidance` | [guide de mise à niveau et schéma SQLite](schema-upgrade-guidance.md) | [spec](../../../openspec/specs/schema-upgrade-guidance/spec.md) |
| `requirement-page-reads` | [lecture paginée des exigences d'un snapshot](requirement-page-reads.md) | [spec](../../../openspec/specs/requirement-page-reads/spec.md) |
| `append-only-journal-reads` | [lecture des journaux en ajout seul](append-only-journal-reads.md) | [spec](../../../openspec/specs/append-only-journal-reads/spec.md) |
| `traceability-link-batch-write` | [écriture d'un lot de liens de traçabilité](traceability-link-batch-write.md) | [spec](../../../openspec/specs/traceability-link-batch-write/spec.md) |
| `traceability-link-read-cost` | [coût de la lecture des liens de traçabilité](traceability-link-read-cost.md) | [spec](../../../openspec/specs/traceability-link-read-cost/spec.md) |
| `snapshot-content-read-cost` | [coût de la lecture du contenu d'un snapshot](snapshot-content-read-cost.md) | [spec](../../../openspec/specs/snapshot-content-read-cost/spec.md) |
| `quality-report-traceability-cost` | [coût de la lecture de traçabilité d'un rapport qualité](quality-report-traceability-cost.md) | [spec](../../../openspec/specs/quality-report-traceability-cost/spec.md) |
| `requirement-scenario-coverage` | [couverture des exigences par les scénarios](requirement-scenario-coverage.md) | [spec](../../../openspec/specs/requirement-scenario-coverage/spec.md) |
| `external-reference-and-conflict-read-cost` | [coût de la lecture des références externes et de l'état de composition](external-reference-and-conflict-read-cost.md) | [spec](../../../openspec/specs/external-reference-and-conflict-read-cost/spec.md) |
| `portfolio-reference-reads` | [lecture des références d'un portfolio](portfolio-reference-reads.md) | [spec](../../../openspec/specs/portfolio-reference-reads/spec.md) |
| `interrupted-publication-recovery` | [reprise des publications interrompues](interrupted-publication-recovery.md) | [spec](../../../openspec/specs/interrupted-publication-recovery/spec.md) |
| `policy-store-refusals` | [refus d'écriture du store de policies](policy-store-refusals.md) | [spec](../../../openspec/specs/policy-store-refusals/spec.md) |
| `policy-audit-order` | [ordre de l'audit des policies](policy-audit-order.md) | [spec](../../../openspec/specs/policy-audit-order/spec.md) |
| `persistence-invariant-ownership` | [propriété des invariants de persistance](persistence-invariant-ownership.md) | [spec](../../../openspec/specs/persistence-invariant-ownership/spec.md) |

### Frontières de modules et domaine

| Capacité | Page | Spec de référence |
|---|---|---|
| `adapter-internal-boundaries` | [frontières internes d'un adaptateur de transport](adapter-internal-boundaries.md) | [spec](../../../openspec/specs/adapter-internal-boundaries/spec.md) |
| `application-infrastructure-ports` | [technologie sortie de l'application derrière un port](application-infrastructure-ports.md) | [spec](../../../openspec/specs/application-infrastructure-ports/spec.md) |
| `application-package-cycles` | [paquets de l'application sans cycle](application-package-cycles.md) | [spec](../../../openspec/specs/application-package-cycles/spec.md) |
| `application-technology-boundary` | [technologies que la couche application peut toucher](application-technology-boundary.md) | [spec](../../../openspec/specs/application-technology-boundary/spec.md) |
| `cli-technology-boundary` | [technologies que la CLI peut toucher](cli-technology-boundary.md) | [spec](../../../openspec/specs/cli-technology-boundary/spec.md) |
| `api-technology-boundary` | [technologies que l'adaptateur HTTP peut toucher](api-technology-boundary.md) | [spec](../../../openspec/specs/api-technology-boundary/spec.md) |
| `module-package-correspondence` | [correspondance entre modules et paquets](module-package-correspondence.md) | [spec](../../../openspec/specs/module-package-correspondence/spec.md) |
| `provider-sdk-dependency-boundary` | [frontière de dépendance du SDK de provider](provider-sdk-dependency-boundary.md) | [spec](../../../openspec/specs/provider-sdk-dependency-boundary/spec.md) |
| `reflection-boundary` | [réflexion, chargement de classes et injection](reflection-boundary.md) | [spec](../../../openspec/specs/reflection-boundary/spec.md) |
| `record-construction` | [construction d'un record du produit](record-construction.md) | [spec](../../../openspec/specs/record-construction/spec.md) |
| `domain-value-decisions` | [décisions sur une valeur du domaine](domain-value-decisions.md) | [spec](../../../openspec/specs/domain-value-decisions/spec.md) |
| `domain-identity-generation` | [ordre des identités de domaine générées](domain-identity-generation.md) | [spec](../../../openspec/specs/domain-identity-generation/spec.md) |
| `constraint-blocking-decision` | [décision de blocage d'une contrainte](constraint-blocking-decision.md) | [spec](../../../openspec/specs/constraint-blocking-decision/spec.md) |
| `operational-runtime-injection` | [injection du runtime opérationnel](operational-runtime-injection.md) | [spec](../../../openspec/specs/operational-runtime-injection/spec.md) |
| `project-ingestion-port` | [ingestion d'un projet par le port de fournisseur](project-ingestion-port.md) | [spec](../../../openspec/specs/project-ingestion-port/spec.md) |
| `project-provider-binding` | [provider d'un projet enregistré](project-provider-binding.md) | [spec](../../../openspec/specs/project-provider-binding/spec.md) |
| `historical-change-reading` | [lecture des changements historiques](historical-change-reading.md) | [spec](../../../openspec/specs/historical-change-reading/spec.md) |
| `requirement-change-history` | [historique des écritures d'une exigence](requirement-change-history.md) | [spec](../../../openspec/specs/requirement-change-history/spec.md) |
| `current-workspace-read` | [lecture courante d'un workspace](current-workspace-read.md) | [spec](../../../openspec/specs/current-workspace-read/spec.md) |
| `project-synchronization` | [synchronisation d'un projet par un seul cas d'usage](project-synchronization.md) | [spec](../../../openspec/specs/project-synchronization/spec.md) |
| `composed-snapshot-publication` | [publication d'un snapshot composé](composed-snapshot-publication.md) | [spec](../../../openspec/specs/composed-snapshot-publication/spec.md) |
| `entity-identity-persistence` | [enregistrement des identités d'une lecture](entity-identity-persistence.md) | [spec](../../../openspec/specs/entity-identity-persistence/spec.md) |
| `text-digest-and-key-derivation` | [empreinte d'un texte et clé stable d'un titre](text-digest-and-key-derivation.md) | [spec](../../../openspec/specs/text-digest-and-key-derivation/spec.md) |
| `dead-code-refusal` | [refus du code mort et des branches inatteignables](dead-code-refusal.md) | [spec](../../../openspec/specs/dead-code-refusal/spec.md) |

### Gates, preuves et dépendances

| Capacité | Page | Spec de référence |
|---|---|---|
| `gate-reachability` | [atteignabilité des gates et des validateurs](gate-reachability.md) | [spec](../../../openspec/specs/gate-reachability/spec.md) |
| `performance-budget-coverage` | [budget d'un coût avant sa correction](performance-budget-coverage.md) | [spec](../../../openspec/specs/performance-budget-coverage/spec.md) |
| `single-integration-branch` | [une seule branche longue, `main`](single-integration-branch.md) | [spec](../../../openspec/specs/single-integration-branch/spec.md) |
| `documentation-only-change-lane` | [voie courte d'une pull request de documentation seule](documentation-only-change-lane.md) | [spec](../../../openspec/specs/documentation-only-change-lane/spec.md) |
| `release-gate-rehearsal` | [répétition du gate d'installeur avant le tag](release-gate-rehearsal.md) | [spec](../../../openspec/specs/release-gate-rehearsal/spec.md) |
| `published-installer-trial` | [essai de l'installeur publié sur une machine neuve](published-installer-trial.md) | [spec](../../../openspec/specs/published-installer-trial/spec.md) |
| `nightly-infrastructure-retry` | [reprise d'une nocturne tombée sur l'infrastructure](nightly-infrastructure-retry.md) | [spec](../../../openspec/specs/nightly-infrastructure-retry/spec.md) |
| `workflow-job-time-limit` | [limite de durée de chaque job de workflow](workflow-job-time-limit.md) | [spec](../../../openspec/specs/workflow-job-time-limit/spec.md) |
| `skipped-test-justification` | [test sauté : justification et publication](skipped-test-justification.md) | [spec](../../../openspec/specs/skipped-test-justification/spec.md) |
| `test-jvm-state-isolation` | [isolation de l'état de la JVM entre tests](test-jvm-state-isolation.md) | [spec](../../../openspec/specs/test-jvm-state-isolation/spec.md) |
| `gate-verdict-currency` | [actualité du verdict d'un gate](gate-verdict-currency.md) | [spec](../../../openspec/specs/gate-verdict-currency/spec.md) |
| `validator-self-test` | [auto-test des validateurs](validator-self-test.md) | [spec](../../../openspec/specs/validator-self-test/spec.md) |
| `coverage-attribution-gap` | [crédit de couverture emprunté](coverage-attribution-gap.md) | [spec](../../../openspec/specs/coverage-attribution-gap/spec.md) |
| `coverage-qualification-evidence` | [preuve de qualification d'un plafond de couverture](coverage-qualification-evidence.md) | [spec](../../../openspec/specs/coverage-qualification-evidence/spec.md) |
| `per-module-coverage-floor` | [seuil de couverture propre à chaque module](per-module-coverage-floor.md) | [spec](../../../openspec/specs/per-module-coverage-floor/spec.md) |
| `enforcement-mechanism-accounting` | [décompte des mécanismes d'enforcement](enforcement-mechanism-accounting.md) | [spec](../../../openspec/specs/enforcement-mechanism-accounting/spec.md) |
| `architecture-rule-vacuity-guard` | [garde contre les règles d'architecture vides](architecture-rule-vacuity-guard.md) | [spec](../../../openspec/specs/architecture-rule-vacuity-guard/spec.md) |
| `refusal-test-evidence` | [preuve de la raison d'un refus dans un test](refusal-test-evidence.md) | [spec](../../../openspec/specs/refusal-test-evidence/spec.md) |
| `reactor-module-documentation` | [modules du reactor dans la documentation courante](reactor-module-documentation.md) | [spec](../../../openspec/specs/reactor-module-documentation/spec.md) |
| `repository-root-location` | [localisation de la racine du dépôt par les tests](repository-root-location.md) | [spec](../../../openspec/specs/repository-root-location/spec.md) |
| `repository-credential-hygiene` | [hygiène des fichiers d'identité et de clés](repository-credential-hygiene.md) | [spec](../../../openspec/specs/repository-credential-hygiene/spec.md) |
| `agent-configuration-trust` | [autorisations d'agent partagées](agent-configuration-trust.md) | [spec](../../../openspec/specs/agent-configuration-trust/spec.md) |
| `warning-suppression-justification` | [justification des avertissements supprimés](warning-suppression-justification.md) | [spec](../../../openspec/specs/warning-suppression-justification/spec.md) |
| `dependency-line-currency` | [dépendance tenue sur une ligne de versions](dependency-line-currency.md) | [spec](../../../openspec/specs/dependency-line-currency/spec.md) |
| `dependency-version-management` | [gestion des versions de dépendances et de plugins](dependency-version-management.md) | [spec](../../../openspec/specs/dependency-version-management/spec.md) |
| `risk-register-references` | [renvois des workflows vers le registre des risques](risk-register-references.md) | [spec](../../../openspec/specs/risk-register-references/spec.md) |
| `stated-fact-currency` | [actualité d'un fait recopié par un document vivant](stated-fact-currency.md) | [spec](../../../openspec/specs/stated-fact-currency/spec.md) |
| `adr-briefing-budget` | [borne du briefing des ADR remis aux agents](adr-briefing-budget.md) | [spec](../../../openspec/specs/adr-briefing-budget/spec.md) |
| `decision-record-source-citations` | [sources citées par un ADR en vigueur](decision-record-source-citations.md) | [spec](../../../openspec/specs/decision-record-source-citations/spec.md) |
| `vulnerability-feed-freshness` | [fraîcheur de la base de vulnérabilités du gate CVE](vulnerability-feed-freshness.md) | [spec](../../../openspec/specs/vulnerability-feed-freshness/spec.md) |
| `dependency-check-suppression-contract` | [contrat du fichier de suppressions du gate CVE](dependency-check-suppression-contract.md) | [spec](../../../openspec/specs/dependency-check-suppression-contract/spec.md) |
| `release-attestation-isolation` | [attestation de release dans un job sans code du dépôt](release-attestation-isolation.md) | [spec](../../../openspec/specs/release-attestation-isolation/spec.md) |
| `sonar-quality-gate-classification` | [rapport lu et hôte du jeton du classificateur Sonar](sonar-quality-gate-classification.md) | [spec](../../../openspec/specs/sonar-quality-gate-classification/spec.md) |
| `maven-artifact-integrity` | [sommes de contrôle des artefacts Maven résolus, archive Maven partagée](maven-artifact-integrity.md) | [spec](../../../openspec/specs/maven-artifact-integrity/spec.md) |

### Exploitation, providers et coûts

| Capacité | Page | Spec de référence |
|---|---|---|
| `operational-log-mode` | [mode du journal opérationnel](operational-log-mode.md) | [spec](../../../openspec/specs/operational-log-mode/spec.md) |
| `logs-directory-truth` | [répertoire de logs annoncé et journal écrit](logs-directory-truth.md) | [spec](../../../openspec/specs/logs-directory-truth/spec.md) |
| `third-party-log-capture` | [capture des journaux des bibliothèques embarquées](third-party-log-capture.md) | [spec](../../../openspec/specs/third-party-log-capture/spec.md) |
| `suppressed-failure-trace` | [trace d'un échec écarté](suppressed-failure-trace.md) | [spec](../../../openspec/specs/suppressed-failure-trace/spec.md) |
| `openspec-provider-reading` | [lecture des espaces OpenSpec par le provider](openspec-provider-reading.md) | [spec](../../../openspec/specs/openspec-provider-reading/spec.md) |
| `provider-ingestion-budget` | [budget d'ingestion d'un provider et texte de ses refus](provider-ingestion-budget.md) | [spec](../../../openspec/specs/provider-ingestion-budget/spec.md) |
| `provider-plugin-pinned-entry` | [entrée épinglée du code de plugin provider](provider-plugin-pinned-entry.md) | [spec](../../../openspec/specs/provider-plugin-pinned-entry/spec.md) |
| `portfolio-provider-identity` | [fournisseurs mémorisés par une appartenance de portefeuille](portfolio-provider-identity.md) | [spec](../../../openspec/specs/portfolio-provider-identity/spec.md) |
| `change-analysis-traversal-cost` | [coût de l'explication des dépendances d'un changement](change-analysis-traversal-cost.md) | [spec](../../../openspec/specs/change-analysis-traversal-cost/spec.md) |
| `change-analysis-scenario-order` | [ordre des scénarios dans l'analyse d'un changement](change-analysis-scenario-order.md) | [spec](../../../openspec/specs/change-analysis-scenario-order/spec.md) |
| `workspace-boundary-scan-cost` | [frontière physique de l'espace de travail et coût d'un scan](workspace-boundary-scan-cost.md) | [spec](../../../openspec/specs/workspace-boundary-scan-cost/spec.md) |
| `change-orchestration-state` | [état d'orchestration d'un changement](change-orchestration-state.md) | [spec](../../../openspec/specs/change-orchestration-state/spec.md) |
| `policy-evaluation-cost` | [coût d'une évaluation de gouvernance](policy-evaluation-cost.md) | [spec](../../../openspec/specs/policy-evaluation-cost/spec.md) |
| `policy-findings-metric` | [constats comptés par une règle de politique](policy-findings-metric.md) | [spec](../../../openspec/specs/policy-findings-metric/spec.md) |
| `release-component-disclosure` | [divulgation des composants d'une release](release-component-disclosure.md) | [spec](../../../openspec/specs/release-component-disclosure/spec.md) |
| `installer-held-program-recovery` | [programmes qui tiennent une installation ouverte](installer-held-program-recovery.md) | [spec](../../../openspec/specs/installer-held-program-recovery/spec.md) |
| `installer-program-data-separation` | [données persistantes et répertoire du programme](installer-program-data-separation.md) | [spec](../../../openspec/specs/installer-program-data-separation/spec.md) |
| `installer-chosen-roots` | [racines retenues par l'installeur](installer-chosen-roots.md) | [spec](../../../openspec/specs/installer-chosen-roots/spec.md) |
| `installer-mcp-client-repair` | [réparation des clients MCP en ligne de commande par l'installeur](installer-mcp-client-repair.md) | [spec](../../../openspec/specs/installer-mcp-client-repair/spec.md) |

## Conventions

- **Exigences citées par leur titre exact**, dans la langue de la spec. Le titre est la clé de synchronisation
  d'OpenSpec : il n'est ni traduit ni renuméroté ici. Les alias `R1`, `R2`… d'une page ne valent que dans cette page.
- **Nature de chaque affirmation** : `[EXIGENCE]` (dit par la spec), `[EXISTANT VÉRIFIÉ]` (lu dans le code ou un test,
  avec sa référence), `[DÉCISION]` (ADR ou décision écrite), `[PROPOSITION]` (à valider, portée par un changement),
  `[QUESTION]` (à trancher). Un comportement vérifié dans le code mais absent de la spec n'est pas une exigence : il
  est signalé comme tel.
- **Diagrammes** : Mermaid. Chaque diagramme suit la question à laquelle il répond, dit s'il montre l'existant ou une
  cible, et nomme les exigences concernées. Un `flowchart` est un organigramme, pas un diagramme UML.
- **Preuve** : un test cité par chemin de fichier et nom de méthode. « Preuve manquante » est écrit en clair. Le build refuse une classe, une méthode ou un changement cité en span de code que le dépôt ne déclare pas ([`stated-fact-currency`](stated-fact-currency.md)) : un nom qui n'est pas un test reçoit une mention et sa raison dans `SpecificationPageCitationTest.MENTIONS`.
- **Changements** : un changement actif est cité par son nom en code, sans lien (l'archivage déplace son dossier) ;
  un changement archivé par son dossier daté sous `openspec/changes/archive/`.
- **Chiffres** : une borne citée renvoie à la constante ou au fichier qui la porte.

## Gabarit d'une page de capacité

```markdown
# <Titre en français> (`<capability-path>`)

Spec de référence : lien vers openspec/specs/<capability-path>/spec.md · Relevé du <date> sur <SHA>

## Objet et périmètre
Acteurs, déclencheurs, ce qui est inclus, ce qui est exclu.

## Exigences
| Alias | Exigence (titre exact) | En bref | Nature |

## Comportement détaillé
Entrées, validations, sorties, refus (code, message), effets persistés ou leur absence, bornes.

## Diagrammes
| Vue | Type réel | Question | Parties | Exigences | Emplacement |
Une ligne par vue exigée par la nature de la capacité (règles `design` de openspec/config.yaml),
présente dans la page ou par lien, puis une ligne « Non applicables : <vues et raison> ».
Pour chaque vue : question → diagramme → explication → exigences concernées.

## Écarts et questions ouvertes
Divergences code / tests / spec / documentation, et décisions attendues.

## Traçabilité
| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |

## Sources
ADR, archives OpenSpec, pages développeur liées.
```
