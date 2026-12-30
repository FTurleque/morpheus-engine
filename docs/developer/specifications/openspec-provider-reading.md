# Lecture des espaces OpenSpec par le provider (`openspec-provider-reading`)

Spec de référence : [`openspec/specs/openspec-provider-reading/spec.md`](../../../openspec/specs/openspec-provider-reading/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` ; R5 relevée le 2026-11-16 (archive
`2026-11-16-accept-a-declared-derived-openspec-schema`) ; R7 à R9 (archive
`2026-12-15-read-openspec-deltas-through-code-fences-in-linear-time`) ; R10 (archive
`2026-12-23-ignore-a-fenced-requirement-example-outside-a-delta-section`).
· Vues relevées le 2026-12-24 sur `9edf499a`.
· R11 et R12 ajoutées le 2026-12-29 par le changement `2026-12-29-refuse-a-linked-openspec-change-directory`, avec les deux vues de R11.

## Objet et périmètre

Le provider OpenSpec (`morpheus-provider-openspec`) lit un espace de travail OpenSpec et dit ce qu'il a pu lire, ce
qu'il n'a pas pu lire et à quel fichier chaque échec est imputé. La capacité fixe cinq propriétés : la sonde ne
promet pas plus que le lecteur ne sait lire, un document mal formé échoue sous son propre nom sans lever d'exception,
les variantes d'encodage courantes sont acceptées, les sections Markdown se découpent comme le fait OpenSpec, et un
répertoire ou un document atteint par un lien est refusé sans que rien ne soit dit de sa cible.

- **Acteurs** : `OpenSpecSpecificationProvider` (sonde), `OpenSpecSpecificationContentReader` (lecture par
  catégorie), `OpenSpecCurrentSpecificationReader`, `OpenSpecChangeMetadataReader`, `OpenSpecRequirementDeltaReader` ;
  `OpenSpecWorkspaceListing` et `OpenSpecDirectoryBoundary` (énumération des répertoires et refus d'un lien).
- **Inclus** : le schéma déclaré par `openspec/config.yaml` et, pour un autre schéma que `spec-driven`, sa définition
  `openspec/schemas/<schema>/schema.yaml`, le statut de chaque catégorie lue, le diagnostic
  `INVALID_SOURCE` et sa source, le BOM UTF-8, le scalaire YAML entre guillemets, la frontière de section, le refus d'un répertoire ou d'un document lié.
- **Exclus** : le budget d'ingestion (`OpenSpecIngestionBudgets`, voir
  [`provider-ingestion-budget`](provider-ingestion-budget.md)), le confinement de la lecture d'un fichier et du scan (voir
  [`workspace-boundary-scan-cost`](workspace-boundary-scan-cost.md)), la diffusion du texte d'un échec à un appelant HTTP
  (voir [`http-failure-disclosure`](http-failure-disclosure.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The probe only claims what the reader can read | un schéma n'est SUPPORTED que si ses modèles par défaut sont lus sans catégorie FAILED ; une catégorie sans source est ABSENT | `[EXIGENCE]` |
| R2 | Failures are attributed and contained | document mal formé : catégorie FAILED, diagnostic `INVALID_SOURCE` dont la source est le chemin relatif du document, aucune exception | `[EXIGENCE]` |
| R3 | Encoding variants are accepted | BOM UTF-8 en tête de tout fichier lu, `schema:` écrit en scalaire YAML entre guillemets | `[EXIGENCE]` |
| R4 | Section boundaries follow Markdown structure | une exigence finit à la prochaine exigence ou au prochain titre de niveau deux ; un titre dans un bloc de code ne compte pas | `[EXIGENCE]` |
| R5 | A project schema is read only when it declares that it derives from spec-driven | un schéma autre que `spec-driven` n'est SUPPORTED que si sa définition déclare `derives: spec-driven` ; il reçoit alors les capacités de `spec-driven` ; tout autre schéma est refusé avec un motif nommé | `[EXIGENCE]` |
| R7 | A requirement delta follows the same Markdown boundaries as a current requirement | un delta finit à la prochaine exigence ou au prochain titre de niveau deux hors bloc de code ; un titre dans un bloc ne le commence, ne le termine ni ne le coupe ; l'énoncé d'un delta égale celui de la spec courante pour le même texte | `[EXIGENCE]` |
| R8 | A scenario heading inside a code fence does not start a scenario | spec courante et delta : `#### Scenario:` dans un bloc de code n'ouvre aucun scénario et ne termine pas l'énoncé | `[EXIGENCE]` |
| R9 | Reading a line costs time linear in its length | titre, étape, décision, tâche et titre de proposition se reconnaissent en temps linéaire ; le titre est le texte rogné après le marqueur | `[EXIGENCE]` |
| R10 | A requirement example inside a closed code fence is never reported as a skipped requirement | un titre `### Requirement:` dans un bloc de code refermé d'un delta n'est ni compté comme écarté ni diagnostiqué, qu'une section de delta soit ouverte ou non ; après un bloc jamais refermé, il est compté et nommé | `[EXIGENCE]` |
| R6 | The refusal of a project schema says what would make it readable | le message du refus nomme le fichier de définition attendu et la déclaration `derives: spec-driven` ; il ne recopie le nom déclaré que s'il est un nom de schéma de 32 caractères au plus, et jamais le parent déclaré | `[EXIGENCE]` |
| R11 | Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré | lien symbolique ou jonction, rompu ou non, à `openspec/specs`, `openspec/changes`, `openspec/changes/archive`, un dossier de changement ou son `specs` : `INVALID_SOURCE` dont la source est le lien ; ni la cible ni son contenu ne sont nommés | `[EXIGENCE]` |
| R12 | Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible | `openspec`, `openspec/config.yaml`, définition d'un schéma, `proposal.md`, `design.md`, `tasks.md` : le lien est cherché avant tout test de type ; même texte pour une cible fichier, répertoire ou absente | `[EXIGENCE]` |

## Comportement détaillé

### Sonde et schéma (R1, R3)

- `[EXISTANT VÉRIFIÉ]` La sonde (`OpenSpecSpecificationProvider.probe`) lit `openspec/config.yaml` et retient le
  schéma `SUPPORTED_SCHEMA` (`spec-driven`), ou un schéma de projet qui déclare en dériver (voir ci-dessous, R5). Une
  configuration illisible ou sans schéma donne `INVALID` et `INVALID_SOURCE`. Un espace sans `openspec/` ou sans
  `config.yaml` est `UNSUPPORTED` sans diagnostic.
- `[EXISTANT VÉRIFIÉ]` La déclaration du schéma est reconnue entre guillemets doubles, simples ou nue, avec un
  commentaire de fin de ligne (`SCHEMA_PATTERN`). Des guillemets dépareillés ne la reconnaissent pas.
- `[EXISTANT VÉRIFIÉ]` Le BOM est retiré une seule fois, à la lecture, par `SafeWorkspaceFileResolver` (un second BOM
  est conservé). Tout document passé par la session du budget d'ingestion en bénéficie : configuration, spec courante,
  proposition, deltas, tâches.
- `[EXISTANT VÉRIFIÉ]` Le lecteur de contenu exécute la sonde une fois, avant de lire, et en remet le résultat aux trois
  lecteurs. Si elle n'est pas `SUPPORTED`, chaque catégorie demandée est `FAILED` avec la raison « provider probe did not support the requested
  source », sans contenu.
- `[EXISTANT VÉRIFIÉ]` Les catégories `CONSTRAINTS` et `DESIGN_DECISIONS` d'un espace écrit avec les modèles de la CLI
  sont `ABSENT` : ce dialecte ne les structure pas (`OpenSpecSpecificationContentReaderTest#aWorkspaceProducedByTheOpenSpecCliIsRead`).
  Le dialecte des propositions est décrit dans [`../OPENSPEC_PROVIDER.md`](../OPENSPEC_PROVIDER.md#proposals--deux-dialectes).

### Schéma de projet dérivé (R5)

- `[EXISTANT VÉRIFIÉ]` Pour un schéma autre que `spec-driven`, la sonde valide d'abord son nom comme un segment de
  chemin unique (lettres, chiffres, `.`, `_`, `-`, premier caractère alphanumérique, dernier caractère autre que `.`, sans `..`), puis lit
  `openspec/schemas/<schema>/schema.yaml` par `SafeWorkspaceFileResolver` ou la session du budget, et n'en extrait que
  la valeur scalaire de `derives`, par la même analyse ligne à ligne que `schema:` (`DERIVES_PATTERN`).
- `[EXISTANT VÉRIFIÉ]` `derives: spec-driven` rend `SUPPORTED`, le schéma sous son nom déclaré et les capacités que
  `detectCapabilities` donne à `spec-driven`. Les artefacts propres au schéma dérivé ne créent aucune catégorie
  (ADR-0169).
- `[EXISTANT VÉRIFIÉ]` Tout autre cas rend `UNSUPPORTED`, aucune capacité, et le diagnostic
  `UNSUPPORTED_PROVIDER_SCHEMA` dont le détail `reason` nomme le motif : `invalid-schema-name`,
  `schema-definition-missing`, `no-declared-parent`, `unsupported-parent` (avec `declaredParent`). Un seul niveau est
  suivi : un schéma qui dérive d'un schéma dérivé est refusé.
- `[EXISTANT VÉRIFIÉ]` Une définition qui est un répertoire, un lien symbolique ou un fichier illisible rend `INVALID`
  et `INVALID_SOURCE`, dont la source est le chemin relatif `openspec/schemas/<schema>/schema.yaml`.
- `[EXISTANT VÉRIFIÉ]` Le message du refus est composé par motif (`refusalMessage`) :
  `OpenSpec schema '<nom>' is not supported: openspec/schemas/<nom>/schema.yaml` suivi de
  `must declare 'derives: spec-driven'.` (`no-declared-parent`), `must exist and declare 'derives: spec-driven'.`
  (`schema-definition-missing`) ou `declares another parent; only 'derives: spec-driven' is read.`
  (`unsupported-parent`). Un nom qui n'est pas un nom de schéma, ou qui dépasse `MAX_NAMED_SCHEMA_LENGTH`, n'est pas
  recopié : le sujet est `The declared OpenSpec schema` et le fichier `openspec/schemas/<schema>/schema.yaml`. Le
  parent déclaré n'entre jamais dans le message. Le nom et le parent sont du texte du workspace, et le texte d'une
  lecture refusée n'est relayé hors de la machine que sous `ServerLocationDisclosure.MAX_RELAYED_LENGTH` et sans forme
  de chemin ; toute valeur déclarée reste dans les détails.
- `[EXISTANT VÉRIFIÉ]` Ce message atteint toutes les surfaces qui relaient le refus d'une lecture : la ligne d'erreur
  de la CLI et le `409` HTTP. Les détails (`reason`, `schema`, `supportedSchema`, `declaredParent`) sont relayés par la
  CLI sous la ligne d'erreur ([`cli-argument-base`](cli-argument-base.md)) ; la réponse HTTP ne porte que le message.

### Échecs attribués (R2)

- `[EXISTANT VÉRIFIÉ]` Un échec de contenu est rattaché au fichier lu par `OpenSpecSourceAttribution`, au point où le
  fichier est connu : le nom est relatif à l'espace de travail et ne relaie jamais un chemin absolu de la plateforme.
  Seuls trois types d'échec (`IllegalArgumentException`, `IllegalStateException`, `UncheckedIOException`) sont
  attribués, chacun gardant sa catégorie.
- `[EXISTANT VÉRIFIÉ]` Une exigence ou un scénario dupliqué, une proposition sans intention, une décision sans corps, un
  titre manquant font passer la catégorie à `FAILED` avec `INVALID_SOURCE` portant le chemin du fichier fautif ; un
  changement mal formé parmi des changements valides laisse les autres lus et la catégorie `PARTIAL`.
- `[DÉCISION]` Un répertoire `specs` de plus de 64 niveaux ou de plus de 8 192 entrées (`OpenSpecBoundedTraversal`), ou dont
  un sous-répertoire est illisible, est imputé à ce répertoire : `openspec/specs` fait échouer le groupe `current`, celui d'un
  changement les deltas. Le reste est lu, et rien n'est publié.
- `[DÉCISION]` Une configuration illisible est nommée `openspec/config.yaml`, relative à l'espace de travail.
- `[EXISTANT VÉRIFIÉ]` Un échec qui n'est pas celui d'un fichier (défaut, collaborateur comme le résolveur d'identités)
  n'est pas attribué et traverse `read` inchangé : aucun fichier innocent n'est accusé
  (`#aFailureThatIsNotTheFilesLeavesTheReadUnchangedAndFailsNoCategory`). R2 vise « le contenu qu'il lit », ce cas
  est hors de sa portée.
- `[EXISTANT VÉRIFIÉ]` Un dépassement du budget d'ingestion produit un `INVALID_SOURCE` dont le détail `group` vaut
  `ingestion-budget` et dont la source est vide, car aucun fichier n'en est la cause ; toutes les catégories demandées
  échouent.

### Répertoire atteint par un lien (R11)

- `[DÉCISION]` `OpenSpecDirectoryBoundary` contrôle un répertoire avant de l'énumérer : chaque segment depuis la racine est
  testé, puis `SafeWorkspaceFileResolver.requireDirectory` juge le chemin entier (ADR-0157). Le refus nomme le premier lien
  du chemin : `symbolic workspace path is not allowed: <lien>`. Son texte est le même que la cible soit un répertoire, un
  fichier, un chemin absent ou illisible, et il n'a pas de cause : chaque différence renseignerait l'auteur du lien sur la
  machine.
- `[DÉCISION]` La sonde compte un lien comme le répertoire dont il tient la place, sans regarder où il mène. Un lien à
  `openspec/changes` annonce donc aussi l'archive, que sa cible en contienne une ou non. Un fichier ordinaire au même endroit
  reste une absence.

  | Lien | Source du refus | Statuts |
  |---|---|---|
  | `openspec/specs` | le lien | `CURRENT_SPECIFICATIONS`, `REQUIREMENTS` et `SCENARIOS` `FAILED` |
  | `openspec/changes` | le lien, une seule fois | groupe `changes`, `REQUIREMENT_DELTAS` et `ARCHIVES` `FAILED` |
  | `openspec/changes/archive` | le lien | `ARCHIVES` `FAILED` ; groupe `changes` `PARTIAL`. Sans changement actif lu, groupe `changes` et `REQUIREMENT_DELTAS` `FAILED` |
  | un dossier de changement | le lien | groupe `changes` et `REQUIREMENT_DELTAS` `PARTIAL`, ou `FAILED` si aucun changement n'est lu |
  | le `specs` d'un changement | le lien | `REQUIREMENT_DELTAS` `FAILED` |
  | un dossier archivé, dans la fenêtre lue | le lien | `ARCHIVES` `PARTIAL`, ou `FAILED` si aucun changement archivé n'est lu ; groupe `changes` `PARTIAL`. Si aucun changement n'est lu, groupe `changes` et `REQUIREMENT_DELTAS` `FAILED` |

- `[DÉCISION]` Chacun de ces refus empêche la publication. Un dossier de changement lié n'est pas ignoré : le changement qu'il
  remplace manquerait au snapshot sans que rien ne le dise. Un lien vers un fichier, posé parmi les changements, est refusé de
  même.
- `[DÉCISION]` Un dossier archivé est contrôlé quand son tour de lecture vient. Au-delà de la fenêtre, ou après la borne
  cumulative qui arrête la lecture, un lien est compté dans `archivedChangesLeftOut` comme ses voisins et n'est pas nommé. Un
  lien refusé n'entre pas dans ce décompte.
- `[DÉCISION]` Plus bas sous un répertoire `specs`, `OpenSpecBoundedTraversal` refuse le lien ou la jonction qu'il rencontre
  (`OpenSpec traversal refuses symbolic link: <lien>`), et ce refus est imputé au lien. Chaque entrée est
  contrôlée avant d'être ouverte : `Files.walk` ouvrirait une jonction avant de la rendre.
- `[DÉCISION]` Le répertoire énuméré, ses parents et chaque sous-répertoire de `specs` sont contrôlés de nouveau après
  l'énumération : si l'un est devenu un lien, ce qui a été énuméré, ou l'échec de l'énumération, est jeté et remplacé par le
  refus. Java n'ouvre pas un répertoire relativement à un autre : un lien posé puis retiré entre les deux contrôles n'est pas vu,
  et des noms de sa cible peuvent alors entrer dans un refus. La lecture de chaque fichier garde son propre contrôle.

### Document atteint par un lien (R12)

- `[DÉCISION]` Un document n'est interrogé sur son type qu'après la recherche d'un lien sur son chemin
  (`OpenSpecDirectoryBoundary.linkRefusal`, `holdsDocument`). Tester d'abord le type suivrait le lien : la réponse dépendrait de la
  cible, et un `design.md` lié à une cible absente se lirait comme un changement sans conception.
- `[DÉCISION]` Une cible située dans l'espace de travail est refusée comme les autres.
- `[EXISTANT VÉRIFIÉ]` Un document n'est contrôlé qu'une fois avant son test de type. Un lien posé entre les deux, sur un document
  d'un changement ou sur un chemin de la sonde, laisse sa cible décider de la présence : un `design.md` peut alors se lire comme
  absent, une configuration comme un espace non pris en charge. Un contenu, lui, n'est pas lu à travers le lien : la lecture refait
  son propre contrôle.

  | Lien | Source du refus | Effet |
  |---|---|---|
  | `openspec`, `openspec/config.yaml` | le lien | sonde `INVALID`, toutes les catégories demandées `FAILED`, aucun contenu |
  | sur le chemin de `openspec/schemas/<schema>/schema.yaml` | le premier lien | idem, avec le message d'une définition illisible |
  | `proposal.md`, `design.md` ou `tasks.md` d'un changement, actif ou archivé | le lien | le changement est rejeté en entier, comme un changement mal formé |
  | un `spec.md`, courant ou delta | le lien | refus du parcours (R11) |

### Sections (R4, R7, R8, R10)

- `[EXISTANT VÉRIFIÉ]` `OpenSpecCodeFences` marque les lignes de blocs de code selon les règles de `buildCodeFenceMask`
  d'OpenSpec amont (ouverture par trois caractères ou plus, fermeture par un trait au moins aussi long, du même
  caractère, sans texte après). Les lecteurs de spec courante et de deltas ignorent les titres de ces lignes.
- `[EXISTANT VÉRIFIÉ]` Une exigence se termine à la prochaine exigence ou à la prochaine ligne `## ` hors bloc de code
  (`OpenSpecCurrentSpecificationReader.requirementEnd`). Un bloc de code jamais refermé est nommé par un diagnostic et
  rend les catégories `PARTIAL`.
- `[DÉCISION]` (R7) Un delta suit la même frontière : `OpenSpecRequirementDeltaReader.requirementEnd` saute les lignes
  d'un bloc de code, et le titre `### Requirement:` d'un bloc refermé n'ouvre aucun delta. L'énoncé d'un delta contient
  le bloc entier, clôture fermante comprise, comme celui d'une exigence courante
  (`OpenSpecDeltaAndCurrentStatementParityTest`).
- `[DÉCISION]` Après un bloc jamais refermé, les titres redeviennent visibles : une exigence y est nommée par le
  diagnostic de bloc non fermé au lieu d'être publiée, comme avant.
- `[DÉCISION]` (R10) `OpenSpecRequirementDeltaReader.normalizeDeltaFile` saute un titre `### Requirement:` d'un bloc
  refermé avant de juger la section : un exemple en préambule ou sous `## Notes` ne rend pas la catégorie `PARTIAL`. Le
  titre `## Notes` garde son propre diagnostic, `UNRECOGNIZED_SECTION`.
- `[DÉCISION]` (R8) Les quatre recherches de scénario (deux lecteurs, deux boucles chacun) ignorent les lignes d'un bloc
  de code.

### Coût d'une ligne (R9)

- `[EXISTANT VÉRIFIÉ]` Un motif de titre `^…(.+?)\s*$` retombe, sur une ligne `### Requirement: a` suivie d'une longue
  suite d'espaces puis d'un caractère, dans un coût quadratique : le moteur essaie chaque fin de capture et relit les
  espaces à chaque fois.
- `[DÉCISION]` Les neuf motifs sont écrits sans capture paresseuse ni `\s*$` (`^###\s+Requirement:(.+)$` et ses
  semblables) ; le code rogne la capture, ce qu'il faisait déjà. Un titre suivi d'espaces garde son identité
  (`OpenSpecRequirementDeltaReaderTest#aTitleFollowedByTrailingSpacesKeepsItsTitleAndItsKey`). Le coût se mesure en
  lectures de caractères, pas en secondes (`OpenSpecLineReadingCostTest`) : un chronomètre est instable en CI.

### Composants partagés des trois lecteurs

- `[DÉCISION]` `OpenSpecEvidence` (paquet privé) écrit une fois la provenance et la preuve citée d'une entité des trois
  lecteurs (spécifications courantes, deltas, métadonnées de changement). Son intervalle de lignes est ramené au
  document aux deux bouts, comme le faisait le lecteur de deltas : un intervalle qui sort du document cite la part qui
  reste, et le budget compte cette part.
- `[DÉCISION]` `OpenSpecScenarioSteps` (paquet privé) lit une fois les étapes GIVEN, AND, WHEN, THEN d'un scénario pour
  le lecteur de spécifications courantes et le lecteur de deltas : un GIVEN est une précondition, un AND suit la
  dernière section ouverte, un WHEN ou un THEN s'ajoute à l'action ou au résultat attendu, joints par `AND`. Son motif
  est celui que mesure `OpenSpecLineReadingCostTest`.
- `[DÉCISION]` `OpenSpecChangeMetadataReader` lit `design.md` avec le masque `OpenSpecCodeFences` des deux autres
  lecteurs : un titre `### …` dans un bloc de code n'est pas une décision, un `## ` dans un bloc ne termine pas la
  section, et un bloc jamais refermé masque la suite du fichier.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (flowchart) | Quels ports le provider réalise-t-il, et avec quels lecteurs ? | Ingestion et publication, Providers et plugins, CLI et câblage | R1, R2 | [ci-dessous](#quels-ports-le-provider-réalise-t-il-et-avec-quels-lecteurs-) |
| Activité | activité (flowchart) | Que devient un fichier de l'espace de travail entre le disque et le diagnostic ? | Providers et plugins | R1 à R5 | [ci-dessous](#que-devient-un-fichier-de-lespace-de-travail-entre-le-disque-et-le-diagnostic-) |
| Séquence | séquence (sequenceDiagram) | Comment une lecture se déroule-t-elle, et où peut-elle être refusée ? | Ingestion et publication, Providers et plugins | R1, R2, R5 | [ci-dessous](#comment-une-lecture-se-déroule-t-elle-et-où-peut-elle-être-refusée-) |
| Activité | activité (flowchart) | Quand un titre d'exigence d'un delta est-il lu, ignoré ou compté comme écarté ? | Providers et plugins | R7, R10 | [ci-dessous](#quand-un-titre-dexigence-dun-delta-est-il-lu-ignoré-ou-compté-comme-écarté-) |
| Séquence | séquence (sequenceDiagram) | À quel moment un lien est-il refusé, et que voit l'appelant ? | Ingestion et publication, Providers et plugins | R11 | [ci-dessous](#à-quel-moment-un-lien-est-il-refusé-et-que-voit-lappelant-) |
| Activité | activité (flowchart) | Que devient chaque entrée rencontrée pendant l'énumération ? | Providers et plugins | R11 | [ci-dessous](#que-devient-chaque-entrée-rencontrée-pendant-lénumération-) |
| États | états (stateDiagram-v2) | Quels statuts une catégorie peut-elle prendre ? | Providers et plugins | R1, R2 | [ci-dessous](#quels-statuts-une-catégorie-peut-elle-prendre-) |

Non applicables : classes (les ports sont ceux du contrat de lecture commun, montrés par les composants) ; persistance (le
provider ne persiste rien) ; paquets (un seul paquet, `com.morpheus.provider.openspec`) ; cas d'utilisation (aucune action
propre, la lecture sert la synchronisation) ; déploiement (un seul processus) ; contexte (aucun système externe, l'espace
de travail est local).

### Quels ports le provider réalise-t-il, et avec quels lecteurs ?

Type : composants · Existant vérifié (`PackagedProviders`, `ProjectContentIngestion`, paquet `com.morpheus.provider.openspec`) · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph CLI["CLI et câblage"]
        PP["PackagedProviders"]
    end
    subgraph ING["Ingestion et publication : ports et lecture"]
        PI["ProjectContentIngestion"]
        P1{{"port SpecificationProvider"}}
        P2{{"port SpecificationContentReader"}}
        BU["ProviderIngestionBudget.Session"]
    end
    subgraph PRV["Providers et plugins : morpheus-provider-openspec"]
        SP["OpenSpecSpecificationProvider"]
        CR["OpenSpecSpecificationContentReader"]
        CU["OpenSpecCurrentSpecificationReader"]
        CH["OpenSpecChangeMetadataReader"]
        DE["OpenSpecRequirementDeltaReader"]
        FE["OpenSpecCodeFences"]
        AT["OpenSpecSourceAttribution"]
    end
    PP -->|"construit"| SP
    PP -->|"construit"| CR
    PI --> P2
    SP -. "réalise" .-> P1
    CR -. "réalise" .-> P2
    CR -->|"sonde une fois"| SP
    CR --> CU & CH & DE
    CU & CH & DE -->|"masque les blocs"| FE
    CU & CH & DE -->|"impute l'échec"| AT
    CU & CH & DE -->|"lisent sous budget"| BU
```

L'application ne voit que les deux ports ; `PackagedProviders` est seul à construire les classes du provider. Le lecteur
de contenu sonde une fois et remet le résultat à ses trois lecteurs. Le masque des blocs de code et l'imputation d'un échec
à son fichier sont communs aux trois.

### Que devient un fichier de l'espace de travail entre le disque et le diagnostic ?

Type : activité · Existant vérifié (sonde et lecteurs) · Exigences R1 à R5.

```mermaid
flowchart TD
    C["openspec/config.yaml"] --> P{"sonde : schéma spec-driven ?"}
    P -- "non" --> Q{"définition du schéma<br/>déclare derives: spec-driven ?"}
    Q -- "non, ou illisible" --> U["UNSUPPORTED (motif nommé) ou INVALID<br/>catégories demandées : FAILED, aucun contenu"]
    Q -- "oui" --> D
    P -- "oui" --> D["lecture du document<br/>(un BOM de tête est retiré)"]
    D --> M["masque des blocs de code<br/>(les titres cités ne comptent pas)"]
    M --> S["découpage : exigence jusqu'à la suivante<br/>ou au prochain titre de niveau deux"]
    S --> K{"document bien formé ?"}
    K -- "oui" --> R["catégorie READ ou ABSENT<br/>(ABSENT : aucune source dans ce dialecte)"]
    K -- "non" --> F["catégorie FAILED ou PARTIAL<br/>INVALID_SOURCE, source = chemin relatif"]
```

La sonde décide avant toute lecture de contenu (R1, R5) ; le BOM et le masque agissent avant le découpage (R3, R4) ; un
échec garde le nom du fichier fautif (R2).

### Quels statuts une catégorie peut-elle prendre ?

Type : états · Existant vérifié (`OpenSpecSpecificationContentReader.report` et ses variantes) · Exigences R1, R2.

```mermaid
stateDiagram-v2
    [*] --> UNSUPPORTED : catégorie que le provider ne lit jamais
    [*] --> ABSENT : capacité non détectée, ou compte nul
    [*] --> READ : source lue sans écart
    [*] --> PARTIAL : élément écarté, bloc non fermé, changement rejeté
    [*] --> FAILED : sonde refusée, groupe en échec, budget dépassé
    UNSUPPORTED --> [*]
    ABSENT --> [*]
    READ --> [*]
    PARTIAL --> [*]
    FAILED --> [*]
```

Le statut se décide une fois, à la fin de la lecture ; aucune catégorie ne passe d'un statut à l'autre. `UNSUPPORTED`
vise les critères d'acceptation et les références externes, avec `OPTIONAL_CAPABILITY_UNAVAILABLE`. Une
exigence courante sans scénario rend `SCENARIOS` `PARTIAL`. Quand la sonde ou le budget refuse, toutes les catégories
demandées sont `FAILED`, y compris celles-là.

### Comment une lecture se déroule-t-elle, et où peut-elle être refusée ?

Type : séquence · Existant vérifié (`OpenSpecSpecificationContentReader.read`, `readAvailableGroups`) · Exigences R1, R2, R5.

```mermaid
sequenceDiagram
    participant A as ProjectContentIngestion
    participant R as OpenSpecSpecificationContentReader
    participant P as OpenSpecSpecificationProvider
    participant L as Lecteurs courant, changements, deltas
    participant B as ProviderIngestionBudget.Session
    A->>R: read(demande, identités)
    R->>P: probe(espace, session)
    P->>B: readDocument(openspec/config.yaml)
    P-->>R: statut, capacités, diagnostics
    alt sonde non SUPPORTED
        R-->>A: catégories FAILED, aucun contenu
    else sonde SUPPORTED
        R->>L: read(espace, session, résultat de la sonde)
        L->>B: readDocument(fichier)
        alt budget dépassé
            B-->>R: ProviderIngestionLimitException
            R-->>A: toutes les catégories FAILED, aucun contenu
        else fichier mal formé
            L-->>R: échec imputé à son fichier
            R-->>A: groupe FAILED ou PARTIAL, INVALID_SOURCE, le reste est lu
        else fichiers bien formés
            L-->>R: contenu, preuves, diagnostics
            R-->>A: contenu, statut par catégorie
        end
    end
```

Deux refus vident toute la lecture : la sonde et le budget. Un fichier mal formé ne vide que son groupe. Un échec qui n'est
imputé à aucun fichier n'est pas dessiné : il traverse `read` inchangé.

### Quand un titre d'exigence d'un delta est-il lu, ignoré ou compté comme écarté ?

Type : activité · Existant vérifié (`OpenSpecRequirementDeltaReader.normalizeDeltaFile`) · Exigences R7, R10.

```mermaid
flowchart TD
    H["ligne ### Requirement: d'un delta"] --> F{"dans un bloc de code ?"}
    F -- "oui, bloc refermé" --> I["ignorée : ni delta, ni diagnostic"]
    F -- "après un bloc jamais refermé" --> S["comptée comme écartée<br/>PARTIAL_INGESTION avec sa ligne"]
    F -- "non" --> K{"section de delta ouverte ?"}
    K -- "non" --> S
    K -- "oui" --> E["fin cherchée : exigence suivante<br/>ou titre de niveau deux, hors bloc"]
    E --> D["delta publié, bloc de code compris"]
    S --> P["REQUIREMENT_DELTAS PARTIAL"]
```

Le bloc de code est jugé avant la section : un exemple cité hors de toute section ne coûte rien. Après une clôture jamais
refermée, les titres de section sont masqués eux aussi ; la nature du delta serait une supposition, donc l'exigence est
nommée au lieu d'être publiée.

### À quel moment un lien est-il refusé, et que voit l'appelant ?

Type : séquence · Existant vérifié (`OpenSpecWorkspaceListing.archivedChangeRoots`, `OpenSpecDirectoryBoundary.enumerate`) · Exigence R11.

```mermaid
sequenceDiagram
    autonumber
    participant I as ProjectContentIngestion
    participant R as OpenSpecSpecificationContentReader
    participant L as OpenSpecWorkspaceListing
    participant D as OpenSpecDirectoryBoundary
    participant F as Système de fichiers
    I->>R: read(demande, identités)
    R->>L: archivedChangeRoots, par OpenSpecArchiveReader
    L->>D: enumerate(openspec/changes/archive)
    D->>F: chaque segment est-il un lien ?
    alt lien ou jonction, rompu ou non
        D-->>L: refus imputé au premier lien
        Note over D,F: la cible n'est pas listée
        L-->>R: fenêtre vide, un refus
        R-->>I: ARCHIVES FAILED, INVALID_SOURCE
        I-->>I: IncompleteProjectReadException, rien n'est publié
    else répertoire réel
        D->>F: liste des entrées
        D->>F: second contrôle des segments
        alt devenu un lien
            D-->>L: refus, la liste est jetée
        else inchangé
            D-->>L: entrées, liens compris
            L-->>R: fenêtre des plus récents
            loop chaque dossier de la fenêtre, à son tour
                R->>D: refusal(dossier)
                D-->>R: rien, ou le refus de ce dossier
            end
            R-->>I: catégories lues, PARTIAL si un dossier est refusé
        end
    end
```

Le contrôle précède toujours la liste. `openspec/changes` et les répertoires `specs` passent par le même `enumerate` ; les
dossiers des changements actifs sont contrôlés tous ensemble, juste après la liste.

### Que devient chaque entrée rencontrée pendant l'énumération ?

Type : activité · Existant vérifié (`OpenSpecWorkspaceListing`, `OpenSpecArchiveReader.read`) · Exigence R11.

```mermaid
flowchart TD
    debut(["Emplacement à énumérer"]) --> present{"Quelque chose à ce nom ?"}
    present -->|"rien, ou un fichier"| absent(["Aucun changement"])
    present -->|"lien ou jonction"| refus(["Refus : INVALID_SOURCE, nom du lien"])
    present -->|"répertoire"| lister["Lister, puis contrôler de nouveau le répertoire"]
    lister -->|"devenu un lien"| refus
    lister -->|"inchangé"| enfant{"Chaque entrée"}
    enfant -->|"fichier, ou archive vue depuis changes"| ignorer["Ignorée"]
    enfant -->|"dossier ou lien archivé, hors de la fenêtre lue"| compte["Compté parmi les laissés de côté"]
    enfant -->|"lien ou jonction"| refus
    enfant -->|"répertoire"| lire["Lu comme un changement"]
```

Un lien n'est jamais ignoré : il donne un refus, ou il est compté avec les changements archivés que le budget laisse de côté.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` R3 accepte un `schema:` écrit en scalaire YAML entre guillemets, mais la spec n'en a pas de
  scénario ; le test existe (`OpenSpecSpecificationProviderTest#aSchemaWrittenAsAQuotedScalarIsTheSameSchema`).
- `[EXISTANT VÉRIFIÉ]` **La sonde ne regarde que le schéma.** `OpenSpecSpecificationProvider.probe` ne lit ni
  proposition ni spec : elle répond `SUPPORTED` dès que `config.yaml` déclare `spec-driven`. Le scénario « An
  unreadable dialect is not reported as supported » (propositions dans un dialecte illisible) n'est donc pas tenu par
  la sonde ; le diagnostic apparaît à la lecture (`INVALID_SOURCE` sur la proposition). Aucun test ne pose ce scénario
  tel que la spec l'énonce : **preuve manquante** pour son énoncé exact. `[QUESTION]` La sonde doit-elle inspecter les
  propositions, ou la spec viser la lecture ?
- `[EXISTANT VÉRIFIÉ]` R3 dit « every file it reads » ; les tests ne posent un BOM que sur `config.yaml` et sur un
  `spec.md`. Le retrait est unique et commun (`SafeWorkspaceFileResolverTest#stripsOneLeadingByteOrderMarkAndKeepsAnyOther`),
  mais **preuve manquante** pour une proposition, un delta et un fichier de tâches précédés d'un BOM.
- `[EXISTANT VÉRIFIÉ]` Le scénario « A requirement example inside a fenced code block of its Purpose section » est
  couvert par un test dont l'exemple est dans la section Purpose (`aRequirementHeadingInsideACodeFenceIsNotARequirement`).
- Un échec hors fichier traverse `read` (voir R2 ci-dessus) : comportement vérifié, absent de la spec.

- `[EXISTANT VÉRIFIÉ]` **Un lien ajouté à un projet déjà publié n'est pas vu par une synchronisation incrémentale.** Le scan des
  sources ignore les liens ([`workspace-boundary-scan-cost`](workspace-boundary-scan-cost.md)) : sans autre changement, `sync` conclut
  qu'aucune source n'a changé, ne lit pas l'espace et garde le snapshot `ACTIVE`. `sync --force` et la synchronisation HTTP, qui
  lisent toujours, refusent le lien. Remplacer un répertoire publié par un lien retire ses fichiers du scan : la lecture a lieu.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A workspace produced by the OpenSpec CLI is read | organigramme | archive `2026-10-09-align-openspec-provider-with-upstream-format` | [`OpenSpecSpecificationContentReaderTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecSpecificationContentReaderTest.java)`#aWorkspaceProducedByTheOpenSpecCliIsRead` |
| R1 | An unreadable dialect is not reported as supported | organigramme | idem | **preuve manquante** pour l'énoncé exact (voir Écarts) ; voisins : [`OpenSpecSpecificationProviderTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecSpecificationProviderTest.java)`#rejectsUnknownOpenSpecSchemaExplicitly`, `OpenSpecSpecificationContentReaderTest#aProposalWithoutIntentIsNamedAsTheFileAtFault` |
| R2 | A requirement duplicated in a delta | organigramme, séquence, statuts | idem | `OpenSpecSpecificationContentReaderTest#aRequirementDuplicatedInADeltaFailsItsCategoryAndNamesTheFileWithoutThrowing` |
| R2 | (répertoire `specs` au-delà d'une borne, configuration invalide) | texte de R2 | correction hors changement | `OpenSpecSpecificationContentReaderTest#anUnreadableDirectoryOfSpecificationsFailsItsGroupAndLeavesTheChangesRead` (POSIX), `#currentSpecificationsNestedTooDeepFailTheirGroupAndLeaveTheChangesRead`, `#currentSpecificationsOfTooManyEntriesFailTheirGroupAndLeaveTheChangesRead`, `#theSpecificationsOfAChangeNestedTooDeepFailTheDeltasAlone` ; `OpenSpecSpecificationProviderTest#anInvalidConfigurationIsNamedRelativeToTheWorkspace` |
| R2 | One malformed change among valid ones | statuts | archive `2026-10-09-align-openspec-provider-with-upstream-format` | `OpenSpecSpecificationContentReaderTest#oneMalformedChangeNamesItsProposalAndLeavesTheValidChangeReadAsPartial` |
| R3 | A BOM before the schema declaration | organigramme | idem | `OpenSpecSpecificationContentReaderTest#aByteOrderMarkBeforeTheSchemaIsAccepted` ; `OpenSpecSpecificationProviderTest#aSchemaWrittenAsAQuotedScalarIsTheSameSchema` (volet guillemets) |
| R3 | A BOM before a specification title | organigramme | idem | `OpenSpecSpecificationContentReaderTest#aByteOrderMarkBeforeASpecificationTitleIsAccepted` |
| R4 | A requirement example inside a code fence | organigramme | idem | [`OpenSpecCurrentSpecificationReaderTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecCurrentSpecificationReaderTest.java)`#aRequirementHeadingInsideACodeFenceIsNotARequirement` ; deltas : [`OpenSpecRequirementDeltaReaderTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecRequirementDeltaReaderTest.java)`#aLevelTwoLineInsideACodeFenceNeitherEndsTheSectionNorTheRequirementNorWarns` |
| R4 | Notes after the last requirement | organigramme | idem | `OpenSpecCurrentSpecificationReaderTest#aLevelTwoSectionAfterTheLastRequirementIsNotPartOfIt` |
| R5 | A derived schema that declares its parent | organigramme | archive `2026-11-16-accept-a-declared-derived-openspec-schema` | `OpenSpecSpecificationProviderTest#aSchemaThatDeclaresItDerivesFromSpecDrivenIsReadAsSpecDriven` |
| R5 | A schema that declares no parent | organigramme | idem | `OpenSpecSpecificationProviderTest#aSchemaThatDeclaresNoParentStaysUnsupported` |
| R5 | A declared schema whose directory is missing | organigramme | idem | `OpenSpecSpecificationProviderTest#aDeclaredSchemaWithoutItsDefinitionStaysUnsupported` ; `#rejectsUnknownOpenSpecSchemaExplicitly` |
| R5 | A schema that derives from an unknown parent | organigramme | idem | `OpenSpecSpecificationProviderTest#aSchemaThatDerivesFromAnUnknownParentStaysUnsupported` ; `#aSchemaThatDerivesFromADerivedSchemaStaysUnsupported` |
| R5 | A schema definition that cannot be read | organigramme | idem | `OpenSpecSpecificationProviderTest#anUnreadableSchemaDefinitionIsInvalidAndNamed` ; `#aSymbolicSchemaDefinitionIsInvalidAndNamed` |
| R6 | A schema that declares no parent ; A declared schema whose definition is missing ; A schema that derives from another parent | — | archive `2026-11-16-relay-provider-error-details-on-a-refused-read` | `OpenSpecSpecificationProviderTest#aSchemaThatDeclaresNoParentStaysUnsupported`, `#aDeclaredSchemaWithoutItsDefinitionStaysUnsupported`, `#aSchemaThatDerivesFromAnUnknownParentStaysUnsupported` |
| R6 | A declared name that is not a schema name, or is too long to repeat | — | idem | `OpenSpecSpecificationProviderTest#aSchemaNameThatIsNotASinglePathSegmentIsRefusedBeforeAnyRead` ; `OpenSpecSchemaRefusalStaysRelayableTest#aNameLongerThanTheBoundIsNotRepeatedAndStaysInTheDetails`, `#aNameThatIsNotASchemaNameIsNotRepeatedAndTheRefusedReadIsRelayable` |
| R6 | The refused read stays relayable | — | idem | `OpenSpecSchemaRefusalStaysRelayableTest#theRefusedReadOfTheLongestNamedSchemaIsRelayableForEveryReason` ; `MorpheusApiProjectSyncIntegrationTest#aRegistrationRefusedForAnUnsupportedSchemaSaysWhatWouldMakeItReadable` |
| R7 | A level-two example inside a code fence of a delta | organigramme | `read-openspec-deltas-through-code-fences-in-linear-time`, tâches 1.1, 1.4 | [`OpenSpecRequirementDeltaReaderTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecRequirementDeltaReaderTest.java)`#aLevelTwoLineInsideACodeFenceNeitherEndsTheSectionNorTheRequirementNorWarns` |
| R7 | A requirement heading shown as an example inside a delta section | activité des deltas | idem | même classe : `#aRequirementHeadingInsideACodeFenceOfADeltaSectionIsNotADelta`, `#aRequirementHeadingInAFencedExampleBeforeAnyRequirementOfADeltaSectionIsNotPublished` |
| R7 | The same text read as a delta and as a current specification | organigramme | tâche 1.2 | [`OpenSpecDeltaAndCurrentStatementParityTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecDeltaAndCurrentStatementParityTest.java) |
| R8 | A scenario shown as an example in a statement | organigramme | tâche 1.3 | `OpenSpecRequirementDeltaReaderTest#aScenarioHeadingInsideACodeFenceIsNotAScenarioOfADelta` ; `OpenSpecCurrentSpecificationReaderTest#aScenarioHeadingInsideACodeFenceIsNotAScenario` |
| R9 | A requirement heading followed by a long run of spaces | — | tâches 2.1, 2.2 | [`OpenSpecLineReadingCostTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecLineReadingCostTest.java) |
| R9 | A title with trailing spaces keeps its identity | — | tâche 2.3 | `OpenSpecRequirementDeltaReaderTest#aTitleFollowedByTrailingSpacesKeepsItsTitleAndItsKey` ; les tests de titre existants des trois lecteurs |
| R10 | An example under a notes section | activité des deltas | `ignore-a-fenced-requirement-example-outside-a-delta-section`, tâches 1.1, 2.1 | `OpenSpecRequirementDeltaReaderTest#aRequirementHeadingInAFencedExampleUnderANotesSectionIsNotASkippedRequirement` |
| R10 | An example before the first delta section | activité des deltas, statuts | idem, tâches 1.1, 1.2, 2.1 | `OpenSpecRequirementDeltaReaderTest#aRequirementHeadingInAFencedExampleBeforeTheFirstDeltaSectionIsNotASkippedRequirement` ; `OpenSpecSpecificationContentReaderTest#aFencedRequirementExampleBeforeTheFirstDeltaSectionLeavesTheCategoryRead` |
| R10 | A requirement after a fence that never closes | activité des deltas, statuts | idem | `OpenSpecRequirementDeltaReaderTest#anUnclosedFenceIsNamedAndNoRequirementAfterItInheritsAKind` |
| (décisions de `design.md`) | A decision example inside a code fence of a design | texte des composants partagés | `share-whole-read-refusals-and-openspec-evidence-between-readers`, tâche 4.0 | [`OpenSpecChangeMetadataReaderTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecChangeMetadataReaderTest.java)`#aDecisionHeadingInsideAClosedCodeBlockIsNotADecisionAndALevelTwoHeadingInsideItDoesNotEndOne`, `#aDecisionHeadingAfterACodeBlockThatNeverClosesIsNotADecision` |
| (composants partagés) | — | texte des composants partagés | `share-whole-read-refusals-and-openspec-evidence-between-readers`, tâches 3.1, 3.2 | [`OpenSpecEvidenceTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecEvidenceTest.java) ; [`OpenSpecScenarioStepsTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecScenarioStepsTest.java) ; les tests existants des trois lecteurs, inchangés |
| R11 | L'archive est un lien vers un répertoire hors de l'espace | séquence et activité du lien | `2026-12-29-refuse-a-linked-openspec-change-directory` | [`OpenSpecLinkedDirectoryRefusalTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecLinkedDirectoryRefusalTest.java)`#aLinkedArchiveIsRefusedByItsNameAndNothingItHoldsIsNamed`, `#aLinkedArchiveWithoutAnyActiveChangeFailsTheChanges` |
| R11 | Le répertoire des changements est un lien | idem | idem | même classe : `#aLinkedChangesDirectoryIsRefusedOnceWhetherItsTargetHoldsAnArchiveOrNot` |
| R11 | Un dossier de changement est un lien | idem | idem | même classe : `#aLinkedChangeIsRefusedInTheSameWordsWhateverItsTargetIs`, `#aLinkToAFileAmongTheChangesIsRefusedLikeAnyOther`, `#theLinkedSpecificationsOfAChangeAreRefusedByTheirName`, `#aDirectReadThrowsTheRefusalOfTheLink` |
| R11 | Le lien est rompu | idem | idem | même classe : `#aBrokenLinkIsRefusedAndNeverReadAsAnAbsence`, `#aBrokenLinkToTheArchiveIsRefused` |
| R11 | Le répertoire des spécifications est un lien | idem | idem | même classe : `#aLinkedSpecificationsDirectoryIsRefusedWithoutAnExceptionLeavingTheRead`, `#aLinkFurtherDownTheSpecificationsIsRefusedByItsNameBrokenOrNot` |
| R11 | Un dossier archivé lié, hors de la fenêtre lue | activité du lien | idem | même classe : `#aLinkedArchivedChangeIsRefusedInTheWindowReadAndOnlyCountedOutsideIt` |
| R11 | Une jonction Windows | idem | idem | même classe, sous Windows seulement : `#aWindowsJunctionIsRefusedAsASymbolicLinkIs`, `#aBrokenWindowsJunctionIsRefusedWhereverItStands`, `#aWindowsJunctionToAChangeOrToSpecificationsIsRefusedByItsName` |
| R11 | Un espace sans lien | idem | idem | même classe : `#aFileWhereADirectoryIsExpectedStaysAnAbsence` ; les suites du module, sans assertion modifiée |
| R11 | (remplacement entre le contrôle et la liste) | séquence du lien | idem | [`OpenSpecDirectoryBoundaryTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecDirectoryBoundaryTest.java)`#aDirectoryReplacedByALinkAfterItsFirstCheckIsRefusedAndItsListIsDropped`, `#theFailureOfAnEnumerationThroughALinkPutInPlaceMeanwhileIsReplacedByTheRefusal` ; `OpenSpecBoundedTraversalTest#aDirectoryReplacedByALinkWhileItIsListedIsRefusedWhateverItsListingEndsIn` |
| R12 | La cible est un fichier ; La cible est absente ; La cible est un répertoire | texte de R12 | idem | `OpenSpecLinkedDirectoryRefusalTest#aLinkedDocumentOfAChangeIsRefusedInTheSameWordsWhateverItsTargetIs` |
| R12 | La configuration est un lien | texte de R12 | idem | même classe : `#aLinkedConfigurationIsRefusedInTheSameWordsWhateverItsTargetIs` |
| R12 | Le répertoire openspec est un lien | texte de R12 | idem | même classe : `#aLinkedOpenSpecDirectoryIsRefusedInTheSameWordsWhateverItsTargetIs` |
| R12 | (définition d'un schéma) | texte de R12 | idem | même classe : `#aLinkOnTheWayToASchemaDefinitionIsRefusedInTheSameWordsWhateverItsTargetIs` |

## Sources

- ADR : [ADR-0028](../../architecture/adr/BE-0028-unified-provider-read-contract.md), contrat de lecture provider
  unifié et résultats partiels explicites ;
  [ADR-0169](../../architecture/adr/ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.md),
  provider de référence et schémas qui déclarent dériver de `spec-driven` ; [ADR-0157](../../architecture/adr/SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md),
  aucun contenu lu à travers un lien ; page développeur [`../OPENSPEC_PROVIDER.md`](../OPENSPEC_PROVIDER.md).
- Archive OpenSpec : `2026-10-09-align-openspec-provider-with-upstream-format`.
- Pages liées : [`http-failure-disclosure.md`](http-failure-disclosure.md), [`workspace-boundary-scan-cost.md`](workspace-boundary-scan-cost.md).
