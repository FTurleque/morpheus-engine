---
id: ARCH-0150
title: "Le cœur applicatif touche le disque local par des classes nommées, et jamais le réseau"
domain: architecture
rules: false
---

# Le cœur applicatif touche le disque local par des classes nommées, et jamais le réseau

## Context

`morpheus-application` définit les ports et ne voit aucun adaptateur (`LayerDependencyTest`). Cette règle ne dit pas
quelle **technologie** il touche lui-même : sans décision, un paquet peut acquérir `java.sql` ou un second client HTTP
sans qu'aucun gate ne réagisse (constat AUD-ARC-01 de l'audit du 09/10/2026).

Une **famille** est un ensemble de types ou d'appels, dont `ApplicationTechnologyBoundaryArchitectureTest` porte la
liste complète. `java.nio.file.Path` seul est le vocabulaire d'un produit local-first, jusque dans les signatures de
ports (`SpecificationProvider`, `ProviderReadRequest`, `ProviderProjectRoot`), pas un accès ; `java.time.Clock` est le
port d'horloge, injecté par constructeur. La mesure qui a fondé la décision vit dans un
[relevé daté](../../project/research/mesure-frontiere-technologique-application-2026-10-25.md).

### Critères de décision

1. Aucune technologie n'entre dans l'application sans qu'un gate la nomme. Ce critère prime.
2. Le cœur n'ouvre aucune sortie réseau.
3. Un déplacement de code répond à un défaut observé, surtout pour les classes qui tiennent la sécurité de l'espace de
   travail.

### Alternatives

- **A — un cœur pur** : toutes les familles sortent derrière des ports. Elle déplace toutes les classes d'accès fichier
  et tous les lecteurs d'environnement, dont des classes épinglées par des assertions de sécurité textuelles ; elle
  leur cherche un foyer (un nouveau module change la population de couverture, le classpath importé et la livraison ;
  un store ou un provider est le mauvais propriétaire d'une frontière d'espace de travail) ; et `Path` reste dans les
  ports. Étudiée à l'époque (ADR-0150).
- **B — toute l'I/O en usage reste, confinée** : coût minimal, mais le réseau sortant reste dans la couche qui définit
  les ports. Étudiée à l'époque (ADR-0150).
- **C — B, avec un sort par classe nommée** : retenue. Seul le transport réseau sort, l'unique sortie du cœur, une
  classe et un appelant (`MorpheusProductCli`). L'accès local reste : il est la matière d'un cas d'usage local-first.
  Un port d'horloge propre au projet serait un second nom pour `java.time.Clock`. Étudiée à l'époque (ADR-0150).

### Pourquoi les interdits textuels de `reasoning` et `policy` ne migrent pas

Ils refusent une mention et non une dépendance, et couvrent `com.morpheus.application.store`,
`com.morpheus.application.lifecycle.mutation`, `ScriptEngine`, `SELECT * FROM` et `executeQuery(`, qui ne sont pas des
familles.

### Le résolveur des réglages de lancement des pairs MCP

`MinosIntegrationSettings` et `NexusIntegrationSettings` décident si MORPHEUS lance du code tiers : JAR, pin SHA-256,
lanceur Java en chemin absolu (ADR-0181), répertoire de travail, borne de temps. Cette résolution existe une fois,
paramétrée par le pair, dans `security.PeerLaunchSettingsResolver`, à côté de `ExternalJarIntegrity` qui vérifie le
pin : c'est la même question, quel fichier externe peut être lancé et vérifié comment. Elle lit le disque et
l'environnement du processus (`java.home`), et aucune autre famille ; le type de résultat `security.PeerLaunchSettings`
n'en atteint aucune.

Trois autres foyers ont été écartés à l'époque : `morpheus-mcp-transport`, qui ne dépend d'aucun paquet MORPHEUS et
recevrait la vérification du pin comme une fonction, dépendance cachée au lecteur ; une copie par intégration tenue
égale par un test, qui garde deux implémentations d'un chemin de confiance ; un nouveau module pour une classe.

## Decision

**Statut : acceptée (2026-10-27).** Responsable : mainteneur du dépôt.

L'application fait de l'accès local par des classes nommées et n'atteint jamais le réseau : toute technologie du cœur
est ainsi écrite et gelée, sans déplacer un code que rien ne met en défaut.

1. **Familles refusées.** Aucune classe de `com.morpheus.application..` ne dépend de `java.sql`, de Jackson, de
   l'exécution de processus, du réseau sortant ni des fils d'exécution. La découverte de mise à jour lit son manifeste
   par le port `product.UpdateManifestSource`, implémenté par `UpdateManifestFetcher` dans `morpheus-cli` ;
   `UpdateDiscoveryService` garde le refus de `http:` avant toute I/O, la borne de taille, le délai et l'analyse.
2. **Familles confinées.** L'accès fichier, l'environnement du processus, les flux standard, l'horloge murale et la
   réflexion ne sont atteints que par les classes de la table « Classes nommées » de la section *Compliance and
   Enforcement*, avec leur famille et leur sort. Toutes restent. Pour l'horloge, `java.time.Clock` est le port.
   - Une liste est exactement l'ensemble des classes qui atteignent la famille : elle rétrécit, et un nom ajouté exige
     un ADR consolidé qui remplace celui-ci.
   - `Path`, `LinkOption`, `IOException` et les flux en mémoire sont du vocabulaire, pas un accès.
3. **Les interdits textuels de `reasoning` et `policy` restent** : ils refusent aussi une mention, et davantage qu'une
   famille.
4. **Le runtime SQLite reste hors de l'application.** Ce qu'un transport tient de `SqliteOperationRuntime` et
   `SqliteServerMaintenance` relève d'ADR-0162.

Périmètre : `morpheus-application`. Hors périmètre : les technologies des modules de transport (ADR-0165).

## Do's and Don'ts

### Do

- Faire passer par un port de l'application tout accès réseau dont un cas d'usage a besoin.
- Lire et écrire l'espace de travail local par les classes nommées, en premier lieu `SafeWorkspaceFileResolver`.
- Injecter l'horloge par `java.time.Clock`.
- Retirer de la liste d'une famille une classe qui ne l'atteint plus.

### Don't

- Ne pas faire dépendre l'application de `java.sql`, de Jackson, de `ProcessBuilder` ni de `java.net.http`.
- Ne pas ajouter de classe à la liste d'une famille confinée sans un ADR consolidé qui remplace celui-ci.
- Ne pas présenter l'application comme une couche sans technologie.
- Ne pas compter `Path` comme un accès fichier.

## Consequences

### Positive

- Toute famille de technologie de l'application est écrite, et l'état présent est gelé.
- La découverte de mise à jour se teste sans client HTTP, et son transport vit dans le module qui possède le processus.
- Les listes nommées mesurent le chemin vers une éventuelle option A, comme celle des racines de composition pour
  ADR-0162.

### Negative

- Le cœur n'est pas purement hexagonal : des classes d'accès fichier et des lecteurs d'environnement y restent.
- La règle ajoute des listes de noms, que l'audit voudrait moins nombreuses (AUD-ARC-06).

### Risks

- Une classe sans appelant de production reste nommée tant qu'aucune décision ne la retire.
- Les invariants de sécurité de la découverte sont épinglés textuellement sur la classe qui les porte : une assertion
  qui lirait un fichier vidé de son code resterait verte sans rien surveiller.

### Réversibilité

Aller vers l'option A reste possible famille par famille : un port, un adaptateur, une ligne de moins dans la table.
Dans l'autre sens, rouvrir une famille refusée exige un ADR consolidé.

## Compliance and Enforcement

### Automated Enforcement

- `ApplicationTechnologyBoundaryArchitectureTest` (`morpheus-architecture-tests`), règles sur le bytecode :
  `aFamilyTheApplicationDoesNotUseIsRefusedInEveryPackage` (décisions 1 et 4),
  `aConfinedFamilyIsReachedOnlyByTheClassesNamedForIt` et `everyNamedClassStillReachesItsFamily` (décision 2, les deux
  sens), `aPathUsedAsAValueIsNotAnAccess` (le vocabulaire),
  `everyClassTheDecisionRecordNamesByAQualifiedNameExistsAtThatName` (les noms qualifiés de cet ADR).
- `ProductionClassListsArchitectureTest` : les deux listes ci-dessous sont des compteurs de dette déclarés sous cet
  ADR ; leur taille égale leur clé de `config/debt-counter-ratchets.properties`, et
  `everyListADecisionRecordEnumeratesEqualsItsEnumeration` compare nom pour nom la constante et l'énumération.
- `m27/ReasoningPlatformArchitectureTest` et `m25/PolicyPlatformArchitectureTest` : décision 3.
- `AdapterCompositionRootArchitectureTest` et `SqliteStorePackagesArchitectureTest` : ce que les transports tiennent du
  runtime SQLite (décision 4).
- `LayerDependencyTest` : l'application ne dépend d'aucun adaptateur.
- `ReflectionAndClassLoadingBoundaryArchitectureTest` : la réflexion hors de l'application, nommée usage par usage.
- Découverte de mise à jour : `UpdateTrustBoundaryContractTest` et `AuditHardeningWorkflowContractTest` lisent la
  classification de confiance et l'analyse du manifeste dans `UpdateDiscoveryService` ;
  `ProductionIntegrityContractTest` fait de `MorpheusProductCli` le seul site de `new UpdateDiscoveryService(` ;
  `SilentCatchArchitectureTest` nomme le `catch` de fermeture de `UpdateManifestFetcher.java` ;
  `UpdateManifestFetcherTest` (`morpheus-cli`) tient, sur un vrai serveur TLS, la redirection refusée, le délai, la
  taille et l'interruption.
- Pairs MCP : `McpPeerSettingsResolutionArchitectureTest` (les réglages des intégrations ne dépendent ni de l'API
  fichier ni de la vérification du pin, et les deux pairs se résolvent à l'identique) et `PeerLauncherArchitectureTest`
  (lanceur en chemin absolu).

### Manual Enforcement

- La revue vérifie qu'une classe ajoutée à une liste vient avec l'ADR consolidé qui la nomme.

### Classes nommées

Les noms sont relatifs à `com.morpheus.application`. La liste des familles confinées est
`ApplicationTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES` :

<!-- liste ApplicationTechnologyBoundaryArchitectureTest.CONFINED_FAMILIES -->
| Classe | Familles | Sort |
|---|---|---|
| `files.SafeWorkspaceFileResolver` | fichier | reste |
| `files.LocalWritePermissionHardener` | fichier, environnement | reste |
| `sync.LocalSourceInventoryScanner` | fichier | reste |
| `sync.ScanWorkspaceBoundary` | fichier | reste |
| `sync.SourceFingerprint` | fichier | reste |
| `security.ExternalJarIntegrity` | fichier | reste |
| `security.PeerLaunchSettingsResolver` | fichier, environnement | reste |
| `operability.RotatingOperationalLogFile` | fichier, flux standard | reste |
| `operability.LocalOperationalRuntime` | environnement | reste |
| `operability.SensitiveValueRedactor` | environnement | reste |
| `product.ProductMetadata` | environnement | reste |
| `operability.OperationalRuntime` | flux standard | reste |
| `operability.LocalOperabilityService` | horloge murale | reste |
| `operability.OperationalRecorder` | horloge murale | reste |
| `lifecycle.mutation.ControlledChangeLifecycleMutationService` | horloge murale | reste |
| `policy.PolicyPackService` | horloge murale | reste |
| `portfolio.PortfolioRegistryService` | horloge murale | reste |
| `query.saved.SavedViewService` | horloge murale | reste |
| `query.compact.CanonicalJsonSerializer` | réflexion | reste |
| `reasoning.ReasoningAdapterRegistry` | réflexion | reste |
<!-- fin de liste -->

La réflexion a aussi sa propre liste, `ApplicationTechnologyBoundaryArchitectureTest.REFLECTION_AND_LOADING` :

<!-- liste ApplicationTechnologyBoundaryArchitectureTest.REFLECTION_AND_LOADING -->
  `query.compact.CanonicalJsonSerializer`, `reasoning.ReasoningAdapterRegistry`.
<!-- fin de liste -->

## References

- Changement OpenSpec : `2026-10-29-decide-what-technology-the-application-core-may-touch`,
  `2026-10-29-move-marked-technology-access-behind-application-ports` et
  `2026-11-10-resolve-both-mcp-peers-through-one-settings-resolver` (archivés).
- Vues arc42 : [section 5, vue en blocs](../arc42/05-vue-blocs.md).
- Étude ou PR : audit du 09/10/2026, constats AUD-ARC-01 et AUD-QUA-09 (`docs/project/audits/2026-10-09/findings.md`).
- [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) — racines de composition nommées des transports.
- [ADR-0165](ARCH-0165-une-technologie-sortie-du-coeur-entre-dans-un-module-de-transport-qui-tient-sa-propre-table.md) — ce qu'un module de transport accueille.
- [ADR-0181](ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) — pairs MINOS et NEXUS.
- [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) — cœur local-first.
- Remplace : [ADR-0148](../../project/history/adr/0148-ce-que-le-coeur-applicatif-peut-toucher.md) · Remplacé par : —
