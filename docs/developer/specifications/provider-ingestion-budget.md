# Budget d'ingestion d'un provider (`provider-ingestion-budget`)

Spec de référence : [`openspec/specs/provider-ingestion-budget/spec.md`](../../../openspec/specs/provider-ingestion-budget/spec.md)
· R2 modifiée par le changement archivé `2026-12-26-read-archived-openspec-changes-as-history`.
· Relevé du 2026-11-16 sur `968431af` ; borne d'évidence requalifiée le 2026-12-26.
· Vues relevées le 2026-12-24 sur `9edf499a` ; Composants et Activité de l'archive le 2026-12-29.
· R2 modifiée, R4 et R5 ajoutées par le changement `2026-12-29-give-the-archive-its-own-ingestion-budget`.

## Objet et périmètre

Un provider qui lit un espace de travail le fait sous un budget fail-closed, `ProviderIngestionBudget`
(`morpheus-application`) : au-delà d'une borne, la lecture du contenu courant est refusée en bloc et rien n'est publié.
L'archive OpenSpec a une session à elle, aux mêmes bornes : au-delà, elle est lue en partie, et le dit. La capacité fixe
le texte de ce refus, pour que l'opérateur sache quelle grandeur a dépassé sa borne et où la lecture s'est arrêtée,
sans qu'un fichier soit accusé d'un total auquel tous les fichiers lus ont contribué. Elle qualifie aussi la borne
d'évidence par défaut sur des corpus mesurés, et fixe la manière dont un lecteur OpenSpec compte un passage qu'il cite
plusieurs fois.

- **Acteurs** : `ProviderIngestionBudget` et sa `Session` (une par tentative d'ingestion, deux pour OpenSpec : le courant et
  l'archive), les lecteurs des providers OpenSpec, Markdown structuré et synthétique, qui l'ouvrent et la chargent.
- **Inclus** : les deux familles de grandeurs, les deux formes de refus, le refus d'une lecture bornée qui s'arrête
  avant de connaître la taille du document, la borne d'évidence par défaut, le comptage des lignes citées, la lecture
  partielle de l'archive et l'avertissement à mi-borne.
- **Exclus** : le refus de budget du lecteur OpenSpec, qui garde son diagnostic propre (voir Écarts) ; la valeur des autres bornes de `ProviderIngestionBudget.DEFAULT` ; un budget réglable par l'opérateur ;
  une publication partielle du contenu courant ; la traduction du refus en diagnostic
  `INVALID_SOURCE` de groupe `ingestion-budget` par le lecteur OpenSpec, qui relève de ce provider (voir
  [`openspec-provider-reading`](openspec-provider-reading.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A cumulative budget refusal names the whole read, not the file being read | un total de session dépassé se dit « pour toute la lecture » et nomme le fichier comme l'endroit de l'arrêt ; une grandeur d'un seul document nomme ce document comme la cause | `[EXIGENCE]` |
| R2 | The default evidence budget is qualified on measured corpora | la borne d'évidence par défaut admet les corpus de qualification, changements archivés compris, avec la marge déclarée et refuse toujours au-delà, sans rien publier | `[EXIGENCE]` |
| R3 | The synthetic and structured Markdown providers word a refusal of a whole read the same way | un refus de budget et un refus de source illisible portent le même code, les mêmes clés de détail et la même raison de catégorie chez les deux providers ; seuls le provider, le groupe et la cause relayée changent | `[EXIGENCE]` (archive `2026-12-18-share-whole-read-refusals-and-openspec-evidence-between-readers`) |
| R4 | The archive is read under a budget of its own | l'archive est comptée sur sa propre session, du changement le plus récent au plus ancien, chacun entier ou pas du tout ; ce qui dépasse est laissé de côté et compté, sans refuser le courant | `[EXIGENCE]` |
| R5 | A budget session past half of a bound SHALL be announced before it is exhausted | un avertissement par borne et par session dès qu'une lecture en a pris plus de la moitié ; aucun statut ne change | `[EXIGENCE]` |

## Comportement détaillé

### Deux familles de grandeurs (R1)

- `[EXISTANT VÉRIFIÉ]` **Par document** : `document bytes` (taille d'un document). Le document nommé est la cause du
  refus.
- `[EXISTANT VÉRIFIÉ]` **Cumulatives**, comptées sur toute la session : `file count`, `aggregate bytes`, `line count`,
  `block count`, `entity count`, `evidence bytes`. Chaque fichier lu avant l'arrêt a contribué au total ; le fichier
  nommé est celui qu'on lisait quand le total a dépassé sa borne. Des lignes citées par
  `addEvidenceLines(lines, first, last)` sont rapportées au dernier document dont la session a commencé la lecture.

### Formes du refus (R1)

| Famille | Valeur mesurée | Lecture arrêtée par sa borne |
|---|---|---|
| par document | `provider ingestion <grandeur> exceeds budget for <fichier>: <valeur> > <maximum>` | `provider ingestion <grandeur> exceeds budget for <fichier>: more than <maximum>` |
| cumulative | `provider ingestion <grandeur> for the whole read exceeds the budget: <total> > <maximum>, reached while reading <fichier>` | `provider ingestion <grandeur> for the whole read exceeds the budget: more than <maximum>, reached while reading <fichier>` |

- `[EXISTANT VÉRIFIÉ]` Une lecture est bornée par ce qui reste du budget du document, de l'agrégat et, pour une lecture
  d'évidence, de l'évidence. Quand `SafeWorkspaceFileResolver` refuse le fichier à cette borne
  (`WorkspaceFileTooLargeException`), la taille du document n'est pas connue : le refus dit « more than » et n'imprime
  aucune valeur. Il en va de même quand le budget est déjà plein avant la lecture.
- `[EXISTANT VÉRIFIÉ]` La lecture bornée attribue le dépassement à l'agrégat si c'est lui qui la bornait, puis à
  l'évidence, puis au document ; le texte d'un refus nomme toujours le fichier tel qu'il existe
  (`WorkspaceRelativePathText`), ou l'étiquette de groupe que le lecteur a fournie (`openspec/changes`).
- `[EXISTANT VÉRIFIÉ]` Un refus ne fait avancer aucun compteur, sauf pour un document déjà lu en entier dans les bornes
  d'octets : son fichier et ses octets sont comptés, même quand ses lignes ou son évidence sont ensuite refusées.

### Borne d'évidence et comptage des lignes citées (R2)

- `[EXISTANT VÉRIFIÉ]` Les lecteurs OpenSpec citent la spécification entière, puis chaque exigence avec ses scénarios,
  puis chaque scénario, et comptent leurs lignes par `addEvidenceLines` : la session garde les lignes déjà citées du
  dernier fichier lu, et une ligne coûte ses octets UTF-8 plus un octet de fin de ligne, **une fois par fichier lu**,
  quel que soit le nombre de citations qui la couvrent. Un refus ne compte rien et ne retient aucune ligne. Le Markdown
  structuré et le provider synthétique comptent un fichier d'évidence entier (`readEvidence`) ou un bloc
  (`addEvidenceFragment(fragment, source)`).
- `[EXISTANT VÉRIFIÉ]` La borne d'évidence de `DEFAULT` vaut 12 Mio, commune aux trois providers. Son commentaire
  déclare la marge, **la moitié de la borne**, et renvoie à cette page pour la mesure qui la fonde. Un corpus qui cite plus de la moitié
  de la borne sort de ce qui a été qualifié ; au-delà de la borne, la lecture est refusée comme pour toute grandeur
  cumulative. La lecture d'évidence d'un fichier entier reste bornée par la borne par document : un fichier d'évidence
  du Markdown structuré ou du provider synthétique est lu jusqu'au plus petit de `maxDocumentBytes` et de la borne
  d'évidence, soit 1 Mio avec `DEFAULT`.
- `[EXISTANT VÉRIFIÉ]` Mesure du 2026-11-16, sans les changements archivés, face à la borne de 4 Mio de cette date (`OpenSpecEvidenceMeasurement`, outil de test ; arbres de travail lus en
  lecture seule, borne hors d'atteinte pour lire chaque corpus en entier) :

  | Corpus | specs (o) | évidence par extrait (o) | évidence une fois par ligne (o) | dont changements actifs (o) | exigences | médiane / max par exigence (o) | rapport au texte, médian / max |
  |---|---|---|---|---|---|---|---|
  | `morpheus-engine` | 408 613 | 1 027 637 | 427 285 | 26 619 (3) | 361 | 1 486 / 5 391 | 1,62 / 1,83 |
  | `nexus-context-engine` | 163 850 | 462 533 | 214 502 | 53 180 (2) | 168 | 1 249 / 5 210 | 1,63 / 1,84 |
  | `minos-code-intelligence` | 531 513 | 2 077 195 | 1 241 544 | 717 443 (33) | 441 | 1 817 / 5 423 | 1,63 / 1,83 |

  « Par exigence » compte le bloc de l'exigence et les blocs de ses scénarios, rapportés au texte du bloc. Une ligne par
  fichier, le plus gros corpus occupe moins d'un tiers de la borne ; il occupait 237 % de l'ancienne borne de 512 Kio,
  que le comptage fusionné seul ne suffisait donc pas à qualifier.
- `[EXISTANT VÉRIFIÉ]` Mesure du 2026-12-26, même outil, changements archivés compris (contraintes, décisions et tâches ;
  leurs deltas ne sont pas lus). C'est elle qui qualifie la borne de 12 Mio. Chaque grandeur est donnée avec sa part de la
  borne de `DEFAULT` :

  | Corpus | changements archivés | fichiers | octets agrégés | lignes | blocs | entités | évidence (o) |
  |---|---|---|---|---|---|---|---|
  | `morpheus-engine` | 183 | 667 (33 %) | 4 163 700 (12 %) | 60 126 (60 %) | 5 111 (5 %) | 10 222 (10 %) | 2 277 806 (18 %) |
  | `nexus-context-engine` | 52 | 215 (11 %) | 2 238 810 (7 %) | 19 311 (19 %) | 2 079 (2 %) | 4 158 (4 %) | 1 376 688 (11 %) |
  | `minos-code-intelligence` | 258 | 822 (41 %) | 7 427 145 (22 %) | 72 316 (72 %) | 7 627 (8 %) | 15 254 (15 %) | 5 201 825 (41 %) |

  L'évidence des trois corpus tient sous la marge. L'outil mesure un espace de travail même quand la sonde du provider en
  refuse le schéma : voir Écarts.
- `[EXISTANT VÉRIFIÉ]` Synchronisation de bout en bout du 2026-12-26, sous Windows, avec le jar construit, une base jetable
  et la taille de tas par défaut de la JVM : une copie de `minos-code-intelligence` (`29975f807`), dont le schéma déclare en
  plus `derives: spec-driven`, est publiée en 89 s à froid puis 30 s avec `--force`, pour 670 exigences, 6 changements
  actifs et 258 archivés ; le tas occupé n'a pas dépassé 452 Mio, pour 768 Mio réservés.
- `[EXISTANT VÉRIFIÉ]` La qualification se rejoue sans les projets mesurés :
  `OpenSpecEvidenceBudgetQualificationTest` génère un espace de travail dont les spécifications dépassent le quart de la
  borne et les fichiers cités en entier les neuf vingtièmes, changements actifs et archivés compris, au-dessus du plus gros
  corpus mesuré ; il le lit avec `DEFAULT` et exige que tout soit lu, l'évidence des deux sessions réunies sous la marge. Un
  second espace, dont le contenu courant est au-delà de la borne, est refusé sans rien publier.
- `[EXISTANT VÉRIFIÉ]` Les mesures ci-dessus comptent le courant et l'archive ensemble, sur une seule session. L'outil donne
  une ligne par session.

### Une session pour l'archive (R4)

- `[DÉCISION]` `OpenSpecIngestionBudgets` ouvre `DEFAULT` une seconde fois pour l'archive : aucune borne n'est relevée, et le
  volume maximal d'une lecture double. La sonde et `config.yaml` restent comptés sur la session du courant.
- `[DÉCISION]` `OpenSpecWorkspaceListing` compte tous les répertoires archivés et ne retient que les plus récents, au plus
  autant que la borne de fichiers : date du nom décroissante, nom croissant à date égale, puis les répertoires sans date.
  L'ordre du système de fichiers n'y change rien. Au-delà du nombre de répertoires qu'un scan de sources admet
  (`SourceScanPolicy`, 50 000), le décompte serait inconnu : c'est la seule borne de l'archive qui refuse toute la lecture.
  Une synchronisation, simple ou composée, ne l'atteint pas, son scan refusant d'abord.
- `[DÉCISION]` `OpenSpecArchiveReader` lit chaque changement dans un tampon à lui. Une borne **cumulative** arrête la lecture :
  ce changement et tous les plus anciens sont laissés de côté, car essayer les suivants rendrait un historique troué dont le
  trou dépendrait des tailles. Un changement qui dépasse une borne **à lui seul** n'écarte que lui, car aucun ordre de
  lecture ne l'admettrait : un document au-delà de la borne par document ou de la borne de lignes, ou plus de blocs ou
  d'entités que l'archive entière n'en admet (`ProviderIngestionLimitException.exceededAlone`).
- `[DÉCISION]` Un changement dont **plusieurs** documents dépassent ensemble une borne de lignes ou d'octets arrête la lecture
  comme tout total : au document où elle s'arrête, rien ne distingue ce changement d'une archive déjà pleine. Ce que la
  lecture d'un changement écarté a compté reste compté, le fichier et les octets du document refusé pour ses lignes
  compris : une suite de documents trop longs atteint la borne d'octets et arrête la lecture. Un document au-delà de la
  borne par document est refusé sur sa taille, sans être lu, et ne compte rien.
- `[DÉCISION]` Ce qui est laissé de côté est compté dans `NormalizedProjectContent.archivedChangesLeftOut` et dit par un
  avertissement `PARTIAL_INGESTION` (détails `provider`, `group=archive`, `category=ARCHIVES`, et `change` pour un
  changement trop grand à lui seul), sans chemin. Celui qui dit où l'historique s'arrête compte les seuls changements plus
  anciens et passe avant tout autre diagnostic : un reçu n'en relaie que 32, et son décompte donne le total. `ARCHIVES` et les catégories qui portent sur des changements sont `PARTIAL`, jamais `ABSENT`, et sans
  `INVALID_SOURCE` : la publication passe. Un document mal formé d'un changement lu refuse toujours.

### Avertir dès la moitié d'une borne (R5)

- `[DÉCISION]` `Session.halfUsedWarnings(provider, nom)` rend un avertissement `INGESTION_BUDGET_HALF_USED` par borne
  cumulative dont plus de la moitié est prise ; la moitié exacte n'avertit pas. La moitié est la marge que déclare déjà la
  borne d'évidence. Les trois providers l'émettent pour la session `current`, OpenSpec aussi pour `archive`.
- `[DÉCISION]` Une archive dont une borne cumulative a arrêté la lecture n'émet pas cet avertissement : celui de la
  troncature le remplace. Un changement écarté à lui seul ne l'empêche pas.

### Les bornes du scan des sources, qui refusent toujours

`sync` relève d'abord les sources du workspace, archive comprise (`SourceScanPolicy`) : au plus 50 000 répertoires, 50 000
fichiers, 64 Mio par fichier et 2 Gio en tout. Au-delà, la synchronisation est refusée avant toute lecture par le provider :
une archive qui dépasse ces bornes bloque donc encore la publication.

### Un refus de lecture complète, écrit une fois (R3)

- `[DÉCISION]` `WholeReadRefusal` (`com.morpheus.application.read`, à côté de `ProviderIngestionBudget`) construit le
  `ProviderReadResult` d'une lecture complète refusée : toutes les catégories demandées, triées, sont `FAILED` avec le
  code `INVALID_SOURCE`, aucun contenu n'est rendu, le refus n'est attribué à aucun fichier (ADR-0028). Le lecteur
  synthétique et le lecteur Markdown structuré lui délèguent, sans classe de base commune ni arête nouvelle entre
  adaptateurs.
- `[DÉCISION]` Budget dépassé : détails `provider`, `group` (`ingestion-budget`) et `exception`, raison de catégorie
  `provider ingestion budget exceeded`, cause relayée par `ServerLocationDisclosure.relayableText`.
- `[DÉCISION]` Source illisible (`IOException` ou `IllegalArgumentException`) : détails `provider` et `source`, raison de
  catégorie fixe `provider source could not be read`, cause relayée par le même filtre dans le message du diagnostic. Le
  lecteur synthétique n'écrivait pas la clé `provider` et laissait la raison vide ; le lecteur Markdown mettait le
  message brut de l'exception en raison de catégorie, que rien ne filtrait.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (flowchart) | Qui compte l'archive, et qui dit qu'elle est tronquée ? | Providers et plugins, Ingestion et publication, Persistance, surfaces | R4 | [ci-dessous](#qui-compte-larchive-et-qui-dit-quelle-est-tronquée-) |
| Activité | activité (flowchart) | Quel changement archivé est lu, laissé de côté ou refusé ? | Providers et plugins | R4 | [ci-dessous](#quel-changement-archivé-est-lu-laissé-de-côté-ou-refusé-) |
| Composants | composants (flowchart) | Quels providers lisent sous le budget, et qui écrit le refus ? | Ingestion et publication, Providers et plugins | R1, R3 | [ci-dessous](#quels-providers-lisent-sous-le-budget-et-qui-écrit-le-refus-) |
| Classes | classes (classDiagram) | Où vivent les bornes, les compteurs et le refus ? | Ingestion et publication | R1, R2, R3 | [ci-dessous](#où-vivent-les-bornes-les-compteurs-et-le-refus-) |
| Séquence | séquence (sequenceDiagram) | Que se passe-t-il quand une lecture atteint une borne ? | Ingestion et publication, Providers et plugins | R1, R3 | [ci-dessous](#que-se-passe-t-il-quand-une-lecture-atteint-une-borne-) |
| Activité | activité (flowchart) | Quelle forme prend un refus ? | Ingestion et publication | R1 | [ci-dessous](#quelle-forme-prend-un-refus-) |
| Activité | activité (flowchart) | Combien coûte au budget un passage cité plusieurs fois ? | Ingestion et publication, Providers et plugins | R2 | [ci-dessous](#combien-coûte-au-budget-un-passage-cité-plusieurs-fois-) |

Non applicables : états (une session ne fait qu'avancer ses compteurs, un refus la termine) ; persistance (le décompte
enregistré est décrit dans [`historical-change-reading`](historical-change-reading.md)) ; paquets (aucune arête nouvelle entre modules) ; cas d'utilisation (le budget n'est pas réglable) ;
déploiement (un seul processus) ; contexte (aucun système externe).

### Qui compte l'archive, et qui dit qu'elle est tronquée ?

Type : composants · Existant vérifié · Exigence R4.

```mermaid
flowchart LR
    subgraph provider["Providers et plugins"]
        reader["OpenSpecSpecificationContentReader"]
        archive["OpenSpecArchiveReader"]
        s1["Session du courant"]
        s2["Session de l'archive"]
    end
    subgraph application["Ingestion et publication"]
        ingestion["ProjectContentIngestion"]
        importer["ProjectSnapshotImportService"]
        sync["ProjectSynchronization"]
    end
    port{{"port SnapshotBusinessContentStore"}}
    surfaces["CLI, serveur MCP, API HTTP"]
    sync --> ingestion --> reader
    reader --> s1
    reader --> archive --> s2
    sync --> importer --> port
    sync -->|"décompte de l'ACTIVE"| port
    surfaces --> sync
    surfaces -->|"décompte de la liste et du refus"| port
```

La seconde session n'est jamais vue hors du provider : seuls le décompte et les diagnostics en sortent.

### Quel changement archivé est lu, laissé de côté ou refusé ?

Type : activité · Existant vérifié (`OpenSpecArchiveReader#read`) · Exigence R4.

```mermaid
flowchart TD
    start(["Répertoire archivé suivant, du plus récent au plus ancien"]) --> link{"Le répertoire est un lien ?"}
    link -->|"oui"| refuse
    link -->|"non"| doc{"Le changement dépasse une borne à lui seul ?"}
    doc -->|"oui"| skip["Laissé de côté et compté"] --> start
    doc -->|"non"| total{"Une borne cumulative de l'archive est dépassée ?"}
    total -->|"oui"| stop(["Lui et les plus anciens laissés de côté et comptés"])
    total -->|"non"| form{"Document mal formé ?"}
    form -->|"oui"| refuse["INVALID_SOURCE : publication refusée"] --> start
    form -->|"non"| keep["Ajouté au contenu en entier"] --> start
```

La borne cumulative arrête la lecture ; un changement trop grand à lui seul ne masque pas les plus anciens. Une archive de plus
de répertoires que le scan n'en admet est refusée avant la première étape.

### Quels providers lisent sous le budget, et qui écrit le refus ?

Type : composants · Existant vérifié (appels de `ProviderIngestionBudget.open` et de `WholeReadRefusal`) · Exigences R1, R3.

```mermaid
flowchart LR
    subgraph PRV["Providers et plugins"]
        OS["OpenSpecSpecificationContentReader<br/>OpenSpecIngestionBudgets"]
        MD["StructuredMarkdownSpecificationContentReader"]
        SY["SyntheticSpecificationContentReader"]
    end
    subgraph ING["Ingestion et publication"]
        P{{"port SpecificationContentReader"}}
        B["ProviderIngestionBudget"]
        W["WholeReadRefusal"]
        F["SafeWorkspaceFileResolver"]
    end
    FS[("espace de travail")]
    OS & MD & SY -. "réalise" .-> P
    OS -->|"ouvre deux sessions"| B
    MD -->|"ouvre une session"| B
    SY -->|"ouvre une session"| B
    B -->|"lecture bornée"| F
    F --> FS
    MD -->|"refus"| W
    SY -->|"refus"| W
```

Les trois providers partagent les mêmes bornes. Le Markdown structuré et le synthétique écrivent leur refus par
`WholeReadRefusal` ; aucun trait n'y mène depuis le lecteur OpenSpec, qui garde son propre diagnostic (voir Écarts).

### Où vivent les bornes, les compteurs et le refus ?

Type : classes · Existant vérifié (`ProviderIngestionBudget`, `Session`, `WholeReadRefusal`) · Exigences R1, R2, R3.

```mermaid
classDiagram
    class ProviderIngestionBudget {
        <<record>>
        +DEFAULT ProviderIngestionBudget
        +maxDocumentBytes long
        +maxFiles int
        +maxAggregateBytes long
        +maxLines int
        +maxBlocks int
        +maxEntities int
        +maxEvidenceBytes int
        +open(SafeWorkspaceFileResolver) Session
    }
    class Session {
        +readDocument(Path) String
        +readEvidence(Path) String
        +addBlocks(long, String)
        +addEntities(long, String)
        +addEvidenceLines(List, int, int)
        +addEvidenceFragment(String, String)
        +requireAdditionalFiles(long, String)
        +halfUsedWarnings(ProviderId, String) List
    }
    class Scope {
        <<enumeration>>
        DOCUMENT
        WHOLE_READ
    }
    class ProviderIngestionLimitException {
        +metric() String
        +amount() String
        +exceededAlone() boolean
    }
    class WholeReadRefusal {
        +budgetExceeded(ProviderId, String, ProviderReadRequest, ProviderIngestionLimitException) ProviderReadResult
        +unreadableSource(ProviderId, String, String, ProviderReadRequest, Exception) ProviderReadResult
    }
    class ProviderReadResult
    ProviderIngestionBudget ..> Session : ouvre une par lecture
    Session --> "1" ProviderIngestionBudget : bornes
    ProviderIngestionBudget ..> Scope : choisit la phrase
    ProviderIngestionBudget ..> ProviderIngestionLimitException : lève
    WholeReadRefusal ..> ProviderIngestionLimitException : relaie la cause
    WholeReadRefusal ..> ProviderReadResult : construit
```

Le record porte des bornes immuables et refuse une borne nulle ou un document plus grand que l'agrégat. Les compteurs
vivent dans la session, ouverte pour une seule lecture. `Scope`, privé, décide si le fichier nommé est la cause du refus ou
l'endroit de l'arrêt.

### Quelle forme prend un refus ?

Type : activité · Existant vérifié (`ProviderIngestionBudget.refusal`) · Exigence R1.

```mermaid
flowchart TD
    Q["grandeur au-delà de sa borne"] --> F{"grandeur d'un seul document ?"}
    F -- "oui : document bytes" --> D["exceeds budget for &lt;fichier&gt;<br/>le fichier est la cause"]
    F -- "non : total de la session" --> W["for the whole read exceeds the budget<br/>reached while reading &lt;fichier&gt;"]
    D --> M{"taille mesurée ?"}
    W --> M
    M -- "oui" --> V["&lt;valeur&gt; &gt; &lt;maximum&gt;"]
    M -- "non : lecture arrêtée à sa borne" --> P["more than &lt;maximum&gt;"]
```

La famille de la grandeur choisit le sujet de la phrase ; la lecture, mesurée ou arrêtée, choisit la quantité.

### Combien coûte au budget un passage cité plusieurs fois ?

Type : activité · Existant vérifié (lecteurs OpenSpec, `ProviderIngestionBudget.Session#addEvidenceLines`) · Exigence R2.

```mermaid
flowchart TD
    F["spec.md lu une fois<br/>agrégat : 1 x"] --> S["citation de la spécification<br/>lignes 1..n"]
    F --> R["citation de chaque exigence<br/>bloc avec ses scénarios"]
    F --> C["citation de chaque scénario"]
    S --> L{"ligne déjà citée<br/>dans ce fichier ?"}
    R --> L
    C --> L
    L -- "oui" --> Z["0 octet"]
    L -- "non" --> B[("budget d'évidence<br/>octets de la ligne + 1")]
    B --> M{"total au-delà de la borne ?"}
    M -- "non" --> K["lecture poursuivie"]
    M -- "oui" --> X["refus : evidence bytes for the whole read<br/>rien n'est publié"]
```

Une ligne de scénario, citée trois fois, coûte une fois ses octets : la borne mesure le texte cité, pas la profondeur
d'imbrication des citations.

### Que se passe-t-il quand une lecture atteint une borne ?

Type : séquence · Existant vérifié (`Session.read`, `StructuredMarkdownSpecificationContentReader.read`) · Exigences R1, R3.

```mermaid
sequenceDiagram
    participant A as Appelant du port
    participant L as Lecteur Markdown structuré
    participant S as Session
    participant F as SafeWorkspaceFileResolver
    participant W as WholeReadRefusal
    A->>L: read(demande, identités)
    L->>S: readDocument(fichier)
    S->>F: readUtf8Document(fichier, plus petite borne restante)
    alt le document tient dans la borne
        F-->>S: texte, octets, lignes
        S->>S: contrôle chaque total, puis avance les compteurs
        S-->>L: texte
        L-->>A: contenu et catégories lues
    else lecture arrêtée à la borne
        F-->>S: WorkspaceFileTooLargeException
        S-->>L: ProviderIngestionLimitException, « more than »
        L->>W: budgetExceeded(provider, libellé, demande, limite)
        W-->>A: toutes les catégories FAILED, aucun contenu
    end
```

Le refus précède l'avancée des compteurs. Une lecture arrêtée à sa borne ne connaît pas la taille du fichier, d'où le texte
sans valeur mesurée. Le provider synthétique suit le même chemin ; un total dépassé après la lecture (blocs, entités,
évidence) rejoint le même refus, avec sa valeur.

## Écarts et questions ouvertes

- `[QUESTION]` Le refus de budget du lecteur OpenSpec (`OpenSpecSpecificationContentReader`, diagnostic
  `invalidSource("ingestion-budget", …)`, raisons par `failed(…)`) a une forme propre et ne passe pas par
  `WholeReadRefusal` : l'y aligner changerait le diagnostic d'une lecture OpenSpec refusée. Laissé à une décision du
  mainteneur.
- Les autres bornes de `DEFAULT` (fichiers, agrégat, lignes, blocs, entités) n'ont pas été qualifiées sur ces corpus ;
  elles y tiennent. Celle des lignes, 100 000, est la première qu'une archive atteint. `[DÉCISION]` Elle n'est pas relevée :
  l'archive a sa session, elle est lue en partie au-delà, et l'avertissement à mi-borne l'annonce. Un projet durablement
  au-dessus de la moitié, comme ce dépôt, reçoit cet avertissement à chaque publication.
- Un espace dont le schéma de projet ne déclare pas `derives: spec-driven` est refusé par la sonde du provider
  (`NO_PROVIDER_FOUND`, ADR-0169) avant toute borne : l'outil de mesure, lui, le lit.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Evidence accumulated over many small files | organigramme | archive `2026-11-15-name-a-cumulative-budget-refusal-as-a-session-total` | [`OpenSpecRefusedFileNameTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecRefusedFileNameTest.java)`#anEvidenceTotalReachedOnASmallFileDoesNotAccuseIt` |
| R1 | One document larger than the per-document budget | organigramme | idem | [`ProviderIngestionBudgetPrecisionTest`](../../../morpheus-application/src/test/java/com/morpheus/application/read/ProviderIngestionBudgetPrecisionTest.java)`#aDocumentReadIsNeverAttributedToTheEvidenceBudget`, `ProviderIngestionBudgetTest#sessionRejectsOversizedDocumentWithoutAdvancingCounters` |
| R1 | A bounded read that stops before the total is known | organigramme, séquence | idem | `ProviderIngestionBudgetPrecisionTest#aBoundedReadThatStopsEarlySaysMoreThanTheMaximum` |
| R1 | (les six grandeurs cumulatives) | organigramme | idem | [`ProviderIngestionBudgetTest`](../../../morpheus-application/src/test/java/com/morpheus/application/read/ProviderIngestionBudgetTest.java)`#everyCumulativeQuantityIsRefusedForTheWholeRead` |
| R2 | The qualification corpus larger than the largest measured project | organigramme du comptage | archive `2026-11-16-qualify-the-evidence-budget-on-real-corpora` | [`OpenSpecEvidenceBudgetQualificationTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecEvidenceBudgetQualificationTest.java)`#aCorpusLargerThanTheLargestMeasuredProjectIsRead` ; `ProviderIngestionBudgetTest#aLineCitedSeveralTimesFromTheSameDocumentIsCountedOnce` |
| R2 | A corpus beyond the limit | organigramme du comptage | idem | `OpenSpecEvidenceBudgetQualificationTest#aCorpusWhoseCurrentContentIsBeyondTheLimitIsRefusedAndPublishesNothing` |
| R2 | The specification corpus of this repository | — | idem | [`RepositorySpecificationCorpusFitsTheDefaultBudgetTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RepositorySpecificationCorpusFitsTheDefaultBudgetTest.java)`#theOpenSpecCorpusOfThisRepositoryIsProbedAndReadWithinTheDefaultBudget` |
| R3 | A budget exceeded by either provider | séquence, classes, composants | archive `2026-12-18-share-whole-read-refusals-and-openspec-evidence-between-readers`, tâches 2.1, 2.2 | [`WholeReadRefusalTest`](../../../morpheus-application/src/test/java/com/morpheus/application/read/WholeReadRefusalTest.java) ; les cas « budget » de [`SyntheticSpecificationContentReaderTest`](../../../morpheus-provider-synthetic/src/test/java/com/morpheus/provider/synthetic/SyntheticSpecificationContentReaderTest.java) et de [`StructuredMarkdownSpecificationContentReaderTest`](../../../morpheus-provider-markdown/src/test/java/com/morpheus/provider/markdown/StructuredMarkdownSpecificationContentReaderTest.java) |
| R3 | A source that cannot be read by either provider | classes, composants | idem | `WholeReadRefusalTest` ; `SyntheticSpecificationContentReaderTest` et `StructuredMarkdownSpecificationContentReaderTest#aMalformedSourceFailsEveryCategoryAsAnInvalidSourceWithTheReasonTheSyntheticProviderGives` |
| R4 | An archive larger than its budget | composants, activité | `2026-12-29-give-the-archive-its-own-ingestion-budget` | [`OpenSpecArchiveBudgetTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecArchiveBudgetTest.java)`#anArchiveLargerThanItsBudgetLeavesTheCurrentContentWholeAndKeepsTheMostRecentChanges`, `#theArchiveReadInPartIsReportedPartialAndNeverAsAnInvalidSource`, `#anArchiveOfWhichNothingFitsIsPartialAndNotAbsent` |
| R4 | The archive does not consume the room of the current content | composants | idem | `OpenSpecArchiveBudgetTest#anArchiveAndACurrentContentThatFitApartButNotTogetherAreBothReadWhole` |
| R4 | A change that does not fit is not published in part | activité | idem | `OpenSpecArchiveBudgetTest#aChangeThatDoesNotFitLeavesNothingBehindAndNoOlderOneIsRead` |
| R4 | One archived document larger than the document bound | activité | idem | `OpenSpecArchiveBudgetTest#aDocumentLargerThanItsBoundLeavesOutItsChangeAloneAndTheNeighboursAreRead`, `#aDocumentLongerThanTheWholeLineBoundLeavesOutItsChangeAlone`, `#aChangeOfMoreBlocksOrEntitiesThanTheWholeArchiveMayHoldIsLeftOutAlone` ; `ProviderIngestionBudgetTest#aRefusalSaysWhetherTheItemExceedsTheBoundByItselfAndThenGivesItsOwnAmount` |
| R4 | More archived directories than a source scan admits | activité | idem | `OpenSpecArchiveBudgetTest#anArchiveOfMoreDirectoriesThanTheScanAdmitsRefusesTheWholeReadAndPublishesNothing` |
| R4 | (ordre des avertissements ; lien hors du workspace) | — | idem | `OpenSpecArchiveBudgetTest#theWarningOfTheTruncatedHistoryPrecedesThoseOfTheChangesLeftOutAloneAndOfTheCurrentContent`, `#anArchivedDirectoryThatIsALinkOutOfTheWorkspaceIsRefusedAndNothingOfItIsRead` |
| R4 | More archived directories than the file bound | activité | idem | `OpenSpecArchiveBudgetTest#moreArchivedDirectoriesThanTheFileBoundKeepTheMostRecentOnesWithoutARefusal`, `#theWindowOfTheArchiveDoesNotDependOnTheOrderTheDirectoriesAreEnumeratedIn` |
| R5 | Current content past half of the line bound | — | idem | `OpenSpecArchiveBudgetTest#theCurrentContentPastHalfOfABoundIsAnnouncedAndPublished` ; `ProviderIngestionBudgetTest#aSessionAnnouncesEachBoundOfWhichItUsedMoreThanHalf` ; `StructuredMarkdownSpecificationContentReaderTest#aReadPastHalfOfTheLineBoundIsPublishedWithOneWarning` ; `SyntheticSpecificationContentReaderTest#aReadPastHalfOfTheLineBoundIsPublishedWithOneWarningMore` |
| R5 | An archive read in part | — | idem | `OpenSpecArchiveBudgetTest#anArchivePastHalfOfABoundIsAnnouncedOnlyWhenItWasReadWhole`, `#aReadPastHalfOfABoundIsAnnouncedBesideAChangeLeftOutAlone` |
| R5 | Under half of every bound | — | idem | `OpenSpecArchiveBudgetTest#anArchivePastHalfOfABoundIsAnnouncedOnlyWhenItWasReadWhole` |

## Sources

- ADR : [ADR-0028](../../architecture/adr/BE-0028-unified-provider-read-contract.md), contrat de lecture provider
  unifié et résultats partiels explicites.
- Pages liées : [`openspec-provider-reading.md`](openspec-provider-reading.md),
  [`workspace-boundary-scan-cost.md`](workspace-boundary-scan-cost.md).
