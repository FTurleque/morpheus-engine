---
id: BE-0028
title: "Contrat de lecture provider unifié et résultats partiels explicites"
domain: backend
rules: false
---

# Contrat de lecture provider unifié et résultats partiels explicites

## Context

La sonde d'un provider dit s'il reconnaît une source et ce qu'il prétend y lire ; seule la lecture dit ce qui a été
produit. Confondre les deux fait passer une collection vide pour un succès, et une lecture qui a sauté du contenu pour
une lecture complète.

La lecture alimente la publication d'un snapshot, qui impose trois contraintes :

- la racine publiée par le lecteur est comparée, caractère par caractère, à celle du projet enregistré ; toute autre
  valeur, le fichier lu par exemple, rend la publication impossible (`project identity collision`) ;
- un diagnostic bloquant refuse la publication : l'opérateur doit savoir quel fichier corriger ;
- un fichier porte le même locator sur toutes les plateformes, mais un refus doit le nommer tel que l'opérateur le
  trouvera : sous Linux et macOS, `\` est un caractère légal d'un nom.

### Critères de décision

1. Ce qui n'a pas été lu se voit, avec sa raison. Ce critère prime.
2. Les locators persistés et les classpaths des providers intégrés ne changent pas.
3. Aucune surface distante ne divulgue un emplacement du serveur.

### Alternatives

Étudiées à l'époque de la décision :

- **Relativiser le chemin d'un échec dans le diagnostic** — il faudrait retrouver un chemin dans un texte que la
  plateforme écrit parfois seule (`NoSuchFileException`) ou sous une autre forme ; un chemin à moitié retiré reste un
  chemin.
- **Placer le point unique de la racine dans `morpheus-provider-sdk`** — mettrait la mécanique des plugins sur le
  classpath des providers intégrés (`openspec`, `markdown`, `synthetic`) pour une seule méthode.
- **Modifier la normalisation de `SourceLocator`** — elle est persistée et comparée : des locators publiés et le nom
  sous lequel un projet est retrouvé changeraient.
- **Relayer la cause sans le nom du fichier** — la synchronisation HTTP filtre le message de l'exception elle-même.

### Catégories et sonde

Un lecteur lit ses groupes de contenu séparément, pour qu'un groupe en échec n'en masque pas d'autres. Une sonde
incompatible donne un échec explicite, sans contenu. OpenSpec ne revendique pas `READ_ACCEPTANCE_CRITERIA` : son lecteur
rend `ACCEPTANCE_CRITERIA` en `UNSUPPORTED`.

### Racine publiée

`ProviderProjectRoot.locator(Path)` rend `SourceLocator.file(workspaceRoot.toAbsolutePath().normalize().toString())`. Il
s'applique à la racine reçue sans dérivation : ni `resolve`, ni `getParent()`, ni seconde normalisation, ni appel
chaîné. Seule la racine du projet est la racine reçue ; preuves et provenances nomment le fichier observé.

### Attribution et texte d'un refus

- Le diagnostic `INVALID_SOURCE` porte le chemin relatif dans `source`, le chemin et la cause dans son message.
  L'attribution garde le type de l'échec (`IllegalArgumentException`, `IllegalStateException`, `UncheckedIOException`
  sur la même `IOException`) : le statut HTTP et le code de sortie (`sync`, `analyze-change`, `composition sync`) sont
  les mêmes avec ou sans elle. Un défaut, un échec de collaborateur (magasin d'identités, persistance) ou un dépassement
  de budget passe inchangé et non attribué.
- `SourceLocator.file(...)` retire les blancs de bord, réécrit `\` en `/` et retire un `./` initial : c'est une clé, pas
  un texte. `WorkspaceRelativePathText` joint les composants du chemin par `/` et ne réécrit aucun caractère ; un chemin
  qui porte une racine reste tel quel. `SafeWorkspaceFileResolver`, `ProviderIngestionBudget` et l'attribution passent
  par lui.
- Le paramètre `source` de `ProviderIngestionBudget.Session` (nom écrit par `WorkspaceRelativePathText`, étiquette de
  groupe ou constante de lecteur) ne sert qu'au message de `ProviderIngestionLimitException`.
  `addEvidenceLines(lines, first, last)` attribue les lignes au dernier document lu.
- `ProviderIngestionLimitException` hérite d'`IllegalArgumentException` : une clause large la rendrait comme une source
  mal formée.

### Diagnostics rendus à l'opérateur

- **Refus de publication** : un diagnostic qui nomme un emplacement du serveur est retenu, pas nettoyé ; les retenus et
  ceux qui dépassent la borne sont comptés dans le refus.
- **`sync`** : `BoundedDiagnostics` garde les plus graves d'abord, puis l'ordre de production, avec `truncated` et
  `truncationReason` ; `diagnosticCount` reste le total.
- **CLI** (`local`) : chaque diagnostic tel que produit, sur stdout, une ligne
  `diagnostic=<SEVERITY> <CODE> <source> {détails} <message>` puis `truncationReason=`, ou le même objet en `--json`. Ce
  sont des données du résultat, comme `diagnostics=<n>`, pas des diagnostics d'exécution (ADR-0186).
- **HTTP** (`remote`, `POST /api/v1/projects/{projectId}/sync`) : seules les clés de
  `BoundedDiagnostics.REMOTE_DETAIL_KEYS` et les valeurs que `ServerLocationDisclosure.isSafeToRelay` accepte ; un
  message refusé cède au code, une `source` refusée est retirée. L'OpenAPI type la réponse (`SyncResult`,
  `BoundedDiagnostics`, `Diagnostic`, `DiagnosticCode`, `DiagnosticSeverity`).

### Où chaque règle est écrite

- `com.morpheus.application.read` porte `ProviderReadRequest`, `ProviderReadResult`, `ReadCategory`, `ReadCategoryStatus`
  et `ReadCategoryReport`.
- `BoundedDiagnostics` borne une liste à `MAX_ITEMS` et le dit par `DIAGNOSTIC_LIMIT_REACHED:<borne>`.
- Ce qu'un lecteur OpenSpec doit attribuer et contenir est spécifié dans
  `openspec/specs/openspec-provider-reading/spec.md` ; ce que dit un refus de budget, dans
  `openspec/specs/provider-ingestion-budget/spec.md`.

## Decision

**Statut : acceptée (2026-07-22).** Responsable : mainteneur du dépôt.

La lecture rend un statut par catégorie demandée : ce qui manque se voit toujours.

### Lire

1. `SpecificationProvider.probe()` dit les capacités, `SpecificationContentReader.read()` ce qui est produit. Le contrat
   de lecture (`com.morpheus.application.read`) ne porte aucun type de provider.
2. Une catégorie est `READ`, `ABSENT` (pas une erreur), `UNSUPPORTED` (`OPTIONAL_CAPABILITY_UNAVAILABLE`), `FAILED`
   (`INVALID_SOURCE` ou diagnostic de sonde) ou `PARTIAL` (`PARTIAL_INGESTION`). Une collection vide n'est jamais un
   succès ambigu.
3. Les groupes se lisent indépendamment. Une source mal formée donne `FAILED`, sans exception sortante ; une sonde
   incompatible, rien. Aucun `Scenario` ne devient `AcceptanceCriterion`.
4. La racine publiée est `ProviderProjectRoot.locator(Path)` sur la racine reçue, telle quelle. Un constructeur de
   `ProjectSpecification` a un test de `rootLocator()` dans son module ou passe par
   `ProviderPluginContractAssertions.verifyRead`.

### Refuser

5. Un échec causé par un fichier est un `INVALID_SOURCE` qui le nomme relatif au workspace, type gardé ; une cause qui
   nomme le serveur (`ServerLocationDisclosure`) cède à son type. Défaut, collaborateur ou budget : non attribué.
6. `SourceLocator` garde sa normalisation ; un refus s'écrit par `WorkspaceRelativePathText`,
   `ProviderIngestionBudget.Session` compris ; `addEvidenceLines` exige un document lu.

### Rendre compte

7. Le refus de `ProjectSnapshotImportService` écrit les diagnostics bloquants relayables et compte les autres.
8. `sync` rend un `BoundedDiagnostics`, `local` en CLI, `remote` en HTTP ; `com.morpheus.api..` n'appelle jamais `local`.
9. Les conventions OpenSpec (`docs/developer/OPENSPEC_PROVIDER.md`) appliquent cette décision.

Périmètre : tout lecteur, plugins compris, et `sync`. Hors périmètre : le choix du provider (ADR-0178).

## Do's and Don'ts

### Do

- Rendre un `ReadCategoryReport` par catégorie demandée, `PARTIAL` quand du contenu valide est gardé et d'autre sauté.
- Rattacher un échec à son fichier là où le lecteur le normalise.
- Attraper `ProviderIngestionLimitException` par une clause propre, avant toute clause d'`IllegalArgumentException` ou
  d'un supertype ; un lecteur de contenu la rend en échec de toutes les catégories demandées, `INVALID_SOURCE` de groupe
  `ingestion-budget`, sans `source`.
- Appeler `addEvidenceLines(lines, first, last)` dans la méthode qui vient de lire le fichier.

### Don't

- Ne pas faire sortir de `read()` une exception pour un contenu lu.
- Ne pas faire dépendre un provider intégré de `morpheus-provider-sdk`.
- Ne pas publier comme racine le fichier lu, un parent, un sous-répertoire ou une racine normalisée ailleurs.
- Ne pas attribuer à un fichier un défaut, un échec de collaborateur ou un dépassement de budget.
- Ne pas laisser une clause d'`IllegalArgumentException`, `RuntimeException`, `Exception` ou `Throwable` recevoir un
  refus de budget.
- Ne pas écrire un refus depuis un locator (`.value()`, `.toString()`) ni par `replace('\\', '/')`.
- Ne pas modifier la normalisation de `SourceLocator` sans migrer les locators persistés.
- Ne pas servir à un appelant HTTP la projection locale des diagnostics.
- Ne pas activer le JAR du plugin de référence depuis un test de `morpheus-architecture-tests` : `ServiceLoader` y
  trouverait la classe du classpath, et la copie vérifiée par SHA-256 ne s'exécuterait jamais.

## Consequences

### Positive

- Une lecture partielle est visible jusqu'à la CLI et l'HTTP, avec le nom de ce qui a été sauté.
- Un workspace lu par n'importe quel provider se publie sous sa racine enregistrée.
- Un refus nomme le fichier à corriger de la même façon sous Windows et sous Linux, pour tout nom sans `\`.

### Negative

- Pour un nom qui contient `\` sous Linux ou macOS, le locator (`a/b`) et le refus (`a\b`) diffèrent.
  `ServerLocationDisclosure` prend ce `\` pour un emplacement du serveur : `sync` en CLI nomme le fichier, mais la
  synchronisation HTTP (`BoundaryFailureMessage.safe`) et `composition sync` réduisent le refus au type de l'exception.
- Rien ne vérifie l'ordre « lire puis citer » dont dépend `addEvidenceLines` : citer un autre fichier que le dernier lu
  donne un refus sous un mauvais nom.
- La projection remote retire une valeur légitime qui ressemble à un chemin (un titre contenant ` /admin`).
- La projection locale ne borne la longueur d'une valeur que par le budget d'ingestion ; la remote applique
  `ServerLocationDisclosure.MAX_RELAYED_LENGTH`.

### Risks

- Un refus réduit au type de l'exception (`invalidSource`, `BoundaryFailureMessage.safe`) ne dit pas qu'un texte a été
  retenu.
- La racine d'un projet est relue comme un chemin depuis son locator (`MorpheusProjectSyncApiService`,
  `MorpheusCompositionCli`, `ProjectWorkspace`) : sous Linux, une racine qui contient `\` devient un autre répertoire.
- `LocalSourceInventoryScanner` et `SourcePath` réécrivent `\` en `/` : sous Linux, `a\b/spec.md` et `a/b/spec.md`
  donnent la même clé d'inventaire.
- `Diagnostic.source` porte trois formes : texte d'un refus, valeur d'un locator (avertissements du lecteur de deltas
  OpenSpec) ou chemin sondé.
- Un diagnostic `FATAL` est compté et placé en tête, mais ne bloque pas la publication : `ProjectSnapshotImportService`
  ne refuse que sur `ERROR`.
- La garde de la racine lit du texte : elle ne suit pas une valeur jusqu'à l'appelant, ne voit pas une construction par
  réflexion, et vérifie par mentions le test exigé. Celle du texte des refus juge par classe : un refus qui n'appelle
  jamais `WorkspaceRelativePathText`, ou un texte passé au budget par une variable, lui échappe.

### Réversibilité

Changer les statuts ou le point unique de la racine casse le contrat des plugins (`verifyRead`) et l'OpenAPI de `sync` ;
changer la normalisation d'un locator exige de migrer les locators persistés.

## Compliance and Enforcement

### Automated Enforcement

`morpheus-architecture-tests` :

- `ProviderProjectRootArchitectureTest` : argument de chaque `new ProjectSpecification(` (formes de `ReceivedRootForm`),
  règle ArchUnit sur les mêmes fichiers (`theRuleSeesEverySourceFileTheScanReads`), test exigé par lecteur
  (`everyClassThatConstructsAProjectSpecificationHasATestThatReadsTheRootItPublishes`).
- `ProviderIngestionLimitCatchArchitectureTest` : clause propre au refus de budget, règle sur le bytecode.
- `RefusalPathTextArchitectureTest` : aucun refus écrit par un locator ; `OpenSpecSourceAttribution` ne dépend pas de
  `SourceLocator`.
- `AdapterSiblingArchitectureTest` (`builtInProvidersDoNotDependOnTheProviderSdk`), `ProjectSnapshotImportContractTest`
  (refus de publication), `SyncDiagnosticsContractTest` (choix de projection), `PublishedEnumsMatchJavaEnumsTest`.

Dans les modules :

- `morpheus-application` : `ProviderReadContractTest`, `ProviderProjectRootTest`, `WorkspaceRelativePathTextTest`,
  `ProviderIngestionBudgetTest`, `BoundedDiagnosticsTest`.
- `morpheus-provider-openspec` : `OpenSpecSpecificationContentReaderTest` (statuts, attribution,
  `aFailureThatIsNotTheFilesLeavesTheReadUnchangedAndFailsNoCategory`), `OpenSpecRefusedFileNameTest`.
- `morpheus-provider-testkit` : `ProviderPluginContractAssertions.verifyRead`, pour les plugins.
- `morpheus-api` : `MorpheusApiProjectSyncIntegrationTest` ; `morpheus-cli` : `MorpheusCliTest`.

### Manual Enforcement

- La revue vérifie la séparation sonde/lecture, l'ordre « lire puis citer », et qu'aucun test d'architecture n'active le
  JAR de référence (commentaire dans `morpheus-architecture-tests/pom.xml`).

## References

- Changement OpenSpec : [align-openspec-provider-with-upstream-format](../../../openspec/changes/archive/2026-10-09-align-openspec-provider-with-upstream-format) ;
  spécifications [openspec-provider-reading](../../../openspec/specs/openspec-provider-reading/spec.md) et
  [provider-ingestion-budget](../../../openspec/specs/provider-ingestion-budget/spec.md).
- Vues arc42 : [section 5, providers](../arc42/05-vue-blocs.md), [section 6, synchronisation](../arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M2](../../project/validation/VALIDATION_M2.md) ;
  [règles de lecture OpenSpec](../../developer/OPENSPEC_PROVIDER.md) ; [SDK des providers](../../developer/PROVIDER_SDK.md) ;
  [OpenAPI](../../developer/reference/openapi/morpheus-v1.yaml) ; [ADR-0191](BE-0191-declarer-les-capacites-d-un-provider-a-la-sonde.md),
  sonde ; [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md), critères d'acceptation ;
  [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md), modèle normalisé ; ADR-0169, OpenSpec ;
  ADR-0173, plugins ; ADR-0178, domaine de MORPHEUS ; ADR-0186, contrat de la CLI.
- Remplace : — · Remplacé par : —
