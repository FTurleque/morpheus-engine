# Frontière physique de l'espace de travail et coût d'un scan (`workspace-boundary-scan-cost`)

Spec de référence : [`openspec/specs/workspace-boundary-scan-cost/spec.md`](../../../openspec/specs/workspace-boundary-scan-cost/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le scan d'inventaire des sources (`LocalSourceInventoryScanner`) parcourt l'espace de travail local et ne doit lire
aucun contenu à travers un lien symbolique ni hors de l'espace. La capacité fixe ce que le scan refuse, ce qu'il retient
d'une validation pendant un scan, et combien de requêtes de frontière il consacre à chaque entrée.

- **Acteurs** : `LocalSourceInventoryScanner`, `ScanWorkspaceBoundary` (une instance par scan),
  `WorkspaceBoundaryEscapeException`.
- **Inclus** : le refus `WORKSPACE_BOUNDARY_ESCAPED`, le coût en requêtes avant lecture, la revalidation après
  empreinte, le remplacement d'un segment par un lien pendant le scan, la durée de vie de ce que le scan retient.
- **Exclus** : les budgets du scan (répertoires, fichiers, octets, profondeur), la lecture des fichiers par les
  providers (`SafeWorkspaceFileResolver`, voir [`openspec-provider-reading.md`](openspec-provider-reading.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A source scan SHALL refuse every path that leaves the workspace physically | refus `WORKSPACE_BOUNDARY_ESCAPED` d'une racine, d'un répertoire ou d'un fichier qui sort de l'espace (lexicalement, par lien, ou physiquement) et d'une racine d'espace qui est un lien ; le refus arrête le scan | `[EXIGENCE]` |
| R2 | The boundary work of a scan SHALL resolve each directory once and link-test every segment before each read | pas de résolution par fichier ; avant chaque lecture, un test de lien par segment, jamais répondu de mémoire (ADR-0157) | `[EXIGENCE]` |
| R3 | A segment replaced by a link during a scan MUST still be refused before the file enters the inventory | la validation après empreinte interroge le système de fichiers à cet instant, pour chaque segment | `[EXIGENCE]` |
| R4 | No content SHALL be read through a link once a validated segment has become one | un ancêtre validé puis remplacé par un lien, ou une racine remplacée, est refusé avant la lecture suivante (ADR-0157) | `[EXIGENCE]` |
| R5 | What a scan remembers MUST NOT outlive that scan | les répertoires validés sont oubliés à la fin du scan | `[EXIGENCE]` |

## Comportement détaillé

### Ce que le scan retient

- `[EXISTANT VÉRIFIÉ]` `ScanWorkspaceBoundary` garde l'ensemble `validatedDirectories` et la racine physique
  `physicalWorkspace`. `enterSourceRoot()` vide l'ensemble au début de chaque racine de sources ; l'instance est créée
  par `scanInternal` pour un seul scan et n'est jamais réutilisée (R5).

### Avant une lecture (R1, R2, R4)

`requireContainedBeforeReading(chemin)` :

1. refuse lexicalement un chemin hors de l'espace (`source path escapes workspace`) ;
2. rend immédiatement un répertoire déjà validé et entré ;
3. si le parent est validé et la racine physique connue : test de lien sur la racine de l'espace et sur chaque segment
   jusqu'au parent (une requête chacun), puis contrôle complet du seul segment de l'entrée ;
4. sinon : marche complète de la racine jusqu'à l'entrée.

Le contrôle complet d'un segment compte quatre requêtes (existence sans suivre les liens, test de lien, résolution
physique, second test de lien) ; la racine de l'espace en compte trois. Un segment absent ne peut pas s'échapper.
Messages : `workspace root must not be a symbolic link`, `source path crosses a symbolic link inside the workspace`,
`source path resolves outside the workspace`.

### Après l'empreinte (R3)

- `[EXISTANT VÉRIFIÉ]` `requireStillContained(fichier)` refait la marche complète, avec tous les tests, de la racine
  jusqu'au fichier. Un échec est rendu `WORKSPACE_BOUNDARY_ESCAPED` (jamais `SOURCE_UNREADABLE`), le budget est
  épuisé et le parcours se termine : ni le fichier ni un inventaire complet ne sont produits.

### Refus et arrêt (R1)

- `[EXISTANT VÉRIFIÉ]` Un refus de la frontière sur une racine, un répertoire ou un fichier est rendu sous le code
  `WORKSPACE_BOUNDARY_ESCAPED`, épuise le budget (`budget.exhaust()`) et termine la marche : les entrées suivantes ne
  sont pas visitées. Le refus est levé uniquement sous le nom `WorkspaceBoundaryEscapeException`, jamais comme
  `IOException` nue qui serait lue comme `SOURCE_UNREADABLE`. Les quatre endroits (racine, répertoire, fichier avant
  lecture, fichier pendant l'empreinte) l'écrivent par une seule méthode, `boundaryEscaped` de la classe imbriquée
  `SourceRootWalk` de `LocalSourceInventoryScanner` : code, chemin affiché, texte et épuisement du budget ne peuvent
  pas diverger d'un site à l'autre.
- `[EXISTANT VÉRIFIÉ]` Un lien rencontré dans l'arbre (répertoire : `SKIP_SUBTREE` ; fichier : ignoré) n'est ni entré
  ni lu, et n'entre pas dans l'inventaire.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (flowchart) | Qui lance un scan, et qui décide de la frontière ? | API HTTP locale et distante, CLI et câblage, Ingestion et publication | R1, R5 | [ci-dessous](#qui-lance-un-scan-et-qui-décide-de-la-frontière-) |
| Activité | activité (flowchart) | Que contrôle la frontière avant de lire une entrée ? | Ingestion et publication | R1, R2, R4 | [ci-dessous](#que-contrôle-la-frontière-avant-de-lire-une-entrée-) |
| Séquence | séquence (sequenceDiagram) | Dans quel ordre un fichier est-il contrôlé pendant un scan ? | Ingestion et publication | R2, R3, R4 | [ci-dessous](#dans-quel-ordre-un-fichier-est-il-contrôlé-pendant-un-scan-) |
| États | états (stateDiagram-v2) | Que retient un scan d'un répertoire, et jusqu'à quand ? | Ingestion et publication | R2, R4, R5 | [ci-dessous](#que-retient-un-scan-dun-répertoire-et-jusquà-quand-) |

Non applicables : classes (`ScanWorkspaceBoundary` est non publique et ses états sont dessinés) ; persistance (le scan rend un
inventaire en mémoire, aucune table) ; paquets (tout est dans `com.morpheus.application.sync`) ; cas d'utilisation (aucune
action propre, le scan sert la synchronisation) ; déploiement (un seul processus, un disque local) ; contexte (aucun
système externe).

### Qui lance un scan, et qui décide de la frontière ?

Type : composants · Existant vérifié (`LocalSourceInventoryScanner.scan`, `scanInternal`, et son appelant `ProjectSynchronization`) · Exigences R1, R5.

```mermaid
flowchart LR
    subgraph API["API HTTP locale et distante"]
        AS["MorpheusProjectSyncApiService"]
    end
    subgraph CLI["CLI et câblage"]
        PC["MorpheusProjectCli"]
    end
    subgraph ING["Ingestion et publication : sync"]
        UC["ProjectSynchronization"]
        SC["LocalSourceInventoryScanner"]
        W["SourceRootWalk"]
        B["ScanWorkspaceBoundary<br/>une instance par scan"]
        BU["ScanBudget"]
        FP["SourceFingerprint"]
        R["SourceInventoryScanResult"]
    end
    FS[("espace de travail local")]
    AS -->|"synchronize"| UC
    PC -->|"synchronize"| UC
    UC -->|"scan"| SC
    SC -->|"une marche par racine"| W
    W -->|"avant et après lecture"| B
    W -->|"réserve, épuise"| BU
    W -->|"empreinte"| FP
    B -->|"tests de lien, résolutions"| FS
    FP -->|"lit le contenu"| FS
    SC -->|"complete ou incomplete"| R
```

La CLI et l'API scannent par le même cas d'usage : la frontière ne dépend pas du transport. Seule `ScanWorkspaceBoundary` décide
qu'un chemin sort de l'espace, et seule `SourceFingerprint` lit un contenu. Un refus rend un résultat `incomplete`, jamais
un inventaire partiel présenté comme complet.

### Que contrôle la frontière avant de lire une entrée ?

Type : activité · Existant vérifié (`ScanWorkspaceBoundary.requireContainedBeforeReading`) · Exigences R1, R2, R4.

```mermaid
flowchart TD
    E["entrée à lire"] --> L{"chemin dans l'espace<br/>(lexicalement) ?"}
    L -- "non" --> X["WorkspaceBoundaryEscapeException"]
    L -- "oui" --> V{"répertoire déjà validé<br/>et entré ?"}
    V -- "oui" --> OK["lecture autorisée"]
    V -- "non" --> P{"parent validé<br/>et racine physique connue ?"}
    P -- "oui" --> F["test de lien sur la racine de l'espace<br/>et sur chaque segment jusqu'au parent<br/>(une requête chacun, aucune mémoire)"]
    F --> S["contrôle complet du seul segment de l'entrée<br/>(existe, lien, résolution, lien)"]
    P -- "non" --> W["marche complète de la racine à l'entrée"]
    F -- "un segment est un lien" --> X
    S -- "lien ou hors espace" --> X
    W -- "lien ou hors espace" --> X
    S --> OK
    W --> OK
```

Un répertoire validé épargne la résolution des segments au-dessus de l'entrée, jamais leur test de lien (R2, R4).

### Dans quel ordre un fichier est-il contrôlé pendant un scan ?

Type : séquence · Existant vérifié (`SourceRootWalk.visitFile`, `inventory`) · Exigences R2, R3, R4.

```mermaid
sequenceDiagram
    participant S as "scanner (visitFile)"
    participant B as "ScanWorkspaceBoundary"
    participant FS as "système de fichiers"
    S->>B: "requireContainedBeforeReading(fichier)"
    B->>FS: "tests de lien, résolution du segment du fichier"
    S->>FS: "empreinte du fichier"
    S->>B: "requireStillContained(fichier)"
    B->>FS: "marche complète : chaque segment, tous les tests"
    alt "un segment est devenu un lien"
        B-->>S: "WorkspaceBoundaryEscapeException"
        S->>S: "WORKSPACE_BOUNDARY_ESCAPED, budget épuisé, arrêt"
    else "toujours dans l'espace"
        S->>S: "entrée ajoutée à l'inventaire"
    end
```

La frontière est interrogée deux fois par fichier : avant la lecture, puis après l'empreinte. La seconde marche ne doit
rien à la mémoire du scan (R3). Une entrée n'entre dans l'inventaire qu'après les deux.

### Que retient un scan d'un répertoire, et jusqu'à quand ?

Type : états · Existant vérifié (`ScanWorkspaceBoundary.markEntered`, `enterSourceRoot`, `requireNoSegmentBecameALink`) · Exigences R2, R4, R5.

```mermaid
stateDiagram-v2
    state "Inconnu" as Inconnu
    state "Validé et entré" as Valide
    state "Oublié" as Oublie
    state "Refusé" as Refuse
    [*] --> Inconnu : scan créé
    Inconnu --> Valide : contrôle complet réussi, markEntered
    Inconnu --> Refuse : lien ou résolution hors de l'espace
    Valide --> Valide : entrée en dessous, test de lien refait sans résolution
    Valide --> Refuse : segment devenu un lien
    Valide --> Oublie : racine de sources suivante, ou fin du scan
    Refuse --> [*] : WORKSPACE_BOUNDARY_ESCAPED, scan arrêté
    Oublie --> [*]
```

La validation épargne la résolution du répertoire, jamais le test de lien. Un répertoire validé peut donc encore être
refusé quand l'entrée suivante est lue. L'ensemble des répertoires validés se vide à chaque racine de sources et
disparaît avec l'instance, à la fin du scan.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Échappement lexical : exception, pas échec de scan.** R1 demande le code
  `WORKSPACE_BOUNDARY_ESCAPED` pour une racine « qui sort lexicalement » de l'espace. `LocalSourceInventoryScanner.resolveWithin`
  lève `IllegalArgumentException("source root escapes workspace: …")` avant toute marche, et le test le fige
  (`LocalSourceInventorySecurityTest#sourceRootThatEscapesTheWorkspaceViaRelativeTraversalIsRejectedBeforeAnyFilesystemWalk`).
  Le code n'est donc pas celui de la spec pour ce cas. `[QUESTION]` Aligner la spec sur l'exception, ou le code sur
  l'échec nommé.
- `[EXISTANT VÉRIFIÉ]` **Racine de source qui est elle-même un lien.** Le scanner la rend `SYMLINK_NOT_FOLLOWED`
  (« symbolic-link source root is not followed ») et poursuit avec la racine suivante, avant tout contrôle de frontière
  (`rejectsSourceRootThatIsItselfASymbolicLinkWithoutTraversingItsTarget`). La spec nomme `WORKSPACE_BOUNDARY_ESCAPED`
  et l'arrêt du scan pour une racine qui « traverse un lien » ; elle ne tranche pas ce cas. `[QUESTION]`
- `[EXISTANT VÉRIFIÉ]` **Racine d'espace qui est un lien, au démarrage.** Sans racines de sources explicites, la racine
  de l'espace est aussi la racine de scan : le même test `Files.isSymbolicLink` la rend `SYMLINK_NOT_FOLLOWED` avant que
  la frontière ne la voie. Le message `workspace root must not be a symbolic link` n'est atteint qu'avec une racine de
  source en dessous, ou quand la racine est remplacée en cours de scan. **Preuve manquante** pour le scénario « A
  workspace root that is a link » au niveau du scan complet ; `ScanWorkspaceBoundaryTest#aWorkspaceRootReplacedByALinkDuringAScanIsRefusedBeforeTheNextEntryIsRead`
  ne teste que l'objet de frontière.
- `[EXISTANT VÉRIFIÉ]` **Preuves propres à Linux.** Les trois tests de remplacement d'un ancêtre pendant la lecture
  d'un fichier portent `@DisabledOnOs(WINDOWS)` (un répertoire parcouru y est tenu ouvert) : le scénario « An ancestor
  is replaced while a file is being fingerprinted » n'a pas de preuve sous Windows. Tous les tests de lien sont
  conditionnés par `assumeTrue` à la création possible d'un lien.
- `[EXISTANT VÉRIFIÉ]` « never `SOURCE_UNREADABLE` » (R3) : le test du remplacement d'ancêtre exige la présence de
  `WORKSPACE_BOUNDARY_ESCAPED` (`anyMatch`) et n'affirme pas l'absence de `SOURCE_UNREADABLE` ; la garde est portée par
  `WorkspaceBoundaryRefusalArchitectureTest`.
- `[EXISTANT VÉRIFIÉ]` Les scénarios « An ordinary tree is scanned completely » et « The refusal says nothing more than
  before » comparent à un état antérieur que le dépôt ne conserve pas ; le premier est tenu par comparaison à un
  inventaire recalculé dans le test, le second par les messages figés cités plus haut et, pour le chemin affiché, par
  `LocalSourceInventoryScanBoundaryRefusalTest` (quatre sites, chemin relatif à l'espace de travail ; les trois sites
  du parcours sont Linux seulement).
- Validation OpenSpec : `openspec validate workspace-boundary-scan-cost --strict` réussit à la date du relevé ; aucune
  exigence de la spec ne dépasse 500 caractères (la plus longue en compte 436).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A source root reached through a linked intermediate directory | organigramme | archive `2026-10-21-check-the-workspace-boundary-once-per-directory` | [`LocalSourceInventorySecurityTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/LocalSourceInventorySecurityTest.java)`#aSourceRootThatEscapesTheWorkspaceStopsTheScanBeforeTheNextRoot` ; [`IntermediateSymlinkBoundaryTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/IntermediateSymlinkBoundaryTest.java)`#scannerRejectsRootWhoseIntermediateComponentEscapesWorkspace` |
| R1 | A workspace root that is a link | organigramme | idem | **preuve manquante** au niveau du scan (voir Écarts) ; objet de frontière : [`ScanWorkspaceBoundaryTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/ScanWorkspaceBoundaryTest.java)`#aWorkspaceRootReplacedByALinkDuringAScanIsRefusedBeforeTheNextEntryIsRead` |
| R1 | A link inside the tree is not followed | organigramme | idem | `LocalSourceInventorySecurityTest#safeDefaultDoesNotTraverseExternalSymbolicLinkWhenPlatformSupportsLinks` (lien de répertoire) ; lien de fichier : **preuve manquante** pour un fichier lien à l'intérieur de l'arbre |
| R1 | An ordinary tree is scanned completely | organigramme | idem | `ScanWorkspaceBoundaryTest#anOrdinaryTreeProducesTheInventoryOfItsFiles` |
| R1 | The refusal says nothing more than before | — | idem | messages : `ScanWorkspaceBoundaryTest` (deux assertions de message) ; code et arrêt : [`WorkspaceBoundaryRefusalArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/WorkspaceBoundaryRefusalArchitectureTest.java)`#theScannerReportsAnEscapeAfterReadingAsAnEscapeAndStops`, `#theScanBoundaryRefusesOnlyThroughItsNamedException` ; code, chemin affiché, texte et arrêt aux quatre sites : [`LocalSourceInventoryScanBoundaryRefusalTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/LocalSourceInventoryScanBoundaryRefusalTest.java) |
| R2 | Deepening a tree adds one link test per segment and no resolution per file | organigramme | idem | `ScanWorkspaceBoundaryTest#deepeningATreeAddsOneResolutionPerDirectoryAndOneLinkTestPerSegmentAboveEachEntry` |
| R2 | A directory is resolved once per scan | activité, états | idem | `ScanWorkspaceBoundaryTest#aFileIsResolvedOnceAndOnlyLinkTestedAboveWhateverNumberOfFilesItsDirectoryHolds` |
| R2 | The source root still takes the full walk | organigramme | idem | `ScanWorkspaceBoundaryTest#theSourceRootTakesTheFullWalkBeforeAnyEntryIsVisited` |
| R2 | The proof holds no duration | — | idem | `ScanWorkspaceBoundaryTest` : assertions sur `boundaryQueriesOfLastScan()` ; aucune horloge |
| R3 | An ancestor is replaced while a file is being fingerprinted | séquence | idem | `ScanWorkspaceBoundaryTest#anAncestorReplacedByALinkInsideTheWorkspaceWhileAFileIsReadIsRefused`, `#anAncestorReplacedByALinkOutsideTheWorkspaceWhileAFileIsReadIsRefused` (Linux seulement) ; revalidation complète : `#theRevalidationAfterFingerprintingStaysAWalkOfTheWholePath` |
| R3 | The file itself is replaced by a link | séquence | idem | `LocalSourceInventorySecurityTest#replacementBySymbolicLinkDuringScanProducesNoInventoryWhenLinksAreSupported` |
| R4 | A validated ancestor becomes a link resolving inside the workspace | activité, séquence, états | idem | `ScanWorkspaceBoundaryTest#aValidatedAncestorReplacedByALinkInsideTheWorkspaceIsRefusedBeforeTheNextEntryIsRead`, `#anAncestorReplacedByALinkInsideTheWorkspaceLeavesEveryOtherFileOfTheScanUnread` (Linux seulement) |
| R4 | The workspace root becomes a link during a scan | organigramme | idem | `ScanWorkspaceBoundaryTest#aWorkspaceRootReplacedByALinkDuringAScanIsRefusedBeforeTheNextEntryIsRead` |
| R5 | A second scan validates again | états, composants | idem | `ScanWorkspaceBoundaryTest#aDirectoryReplacedByALinkBetweenTwoScansOfTheSameScannerIsRefusedByTheSecond` |

## Sources

- ADR : [SEC-0157](../../architecture/adr/SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md)
  (aucun contenu lu à travers un lien ni hors de la frontière).
- Archive OpenSpec : `2026-10-21-check-the-workspace-boundary-once-per-directory`.
- Frontières voisines : [ADR-0150](../../architecture/adr/ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md)
  (classes d'accès fichier de l'application).
