# Provider OpenSpec — règles de lecture

Cette page décrit comment le provider OpenSpec (`morpheus-provider-openspec`) lit un espace de travail OpenSpec :
quels groupes il lit, comment il découpe un fichier Markdown, ce qu'il signale et ce qu'il ne sait pas lire. Elle
applique le contrat de lecture des providers, fixé par
[ADR-0028](../architecture/adr/BE-0028-unified-provider-read-contract.md) (statuts, diagnostics, racine publiée,
attribution des échecs, texte des refus) ; elle n'y déroge nulle part.

Lecteurs concernés, tous dans `com.morpheus.provider.openspec` :

| Classe | Rôle |
|---|---|
| `OpenSpecSpecificationProvider` | sonde : schéma déclaré, capacités |
| `OpenSpecSpecificationContentReader` | lecteur de contenu : lit les trois groupes et rend un rapport par catégorie |
| `OpenSpecCurrentSpecificationReader` | groupe `current` : `openspec/specs/**/spec.md` |
| `OpenSpecChangeMetadataReader` | groupe `changes` : `proposal.md`, contraintes, décisions de conception, tâches, des changements actifs et archivés |
| `OpenSpecRequirementDeltaReader` | groupe `requirement-deltas` : `openspec/changes/<change>/specs/**/spec.md` |
| `OpenSpecWorkspaceListing` | énumération des racines de changement, actives et archivées, et des `spec.md`, vérifiée contre le budget |
| `OpenSpecDirectoryBoundary` | refus d'un répertoire atteint par un lien, avant et après son énumération, et d'un document lié |
| `OpenSpecChangeRoot` | une racine de changement, son rangement et la date d'archivage que porte son nom |
| `OpenSpecCodeFences` | masque des blocs de code, partagé par les trois lecteurs |
| `OpenSpecSourceAttribution` | rattachement d'un échec au fichier qui l'a causé |
| `OpenSpecSpecificationProvider.SOURCE_DIRECTORIES` | les répertoires que lit le provider, que `sync` passe au scan des sources |

## Sonde et capacités

La sonde lit `openspec/config.yaml` et en extrait la valeur de `schema:`. Une valeur entre guillemets simples ou
doubles est la même valeur que sans guillemets ; des guillemets dépareillés ne déclarent aucun schéma.

Les capacités annoncées dépendent des répertoires présents :

| Répertoire | Capacités |
|---|---|
| `openspec/specs/` | `READ_CURRENT_SPECIFICATIONS`, `READ_REQUIREMENTS`, `READ_SCENARIOS` |
| `openspec/changes/` | `READ_CHANGES`, `READ_DESIGN_DECISIONS`, `READ_IMPLEMENTATION_TASKS` |
| `openspec/changes/archive/` | `READ_HISTORY`, `READ_ARCHIVES` |

OpenSpec ne revendique jamais `READ_ACCEPTANCE_CRITERIA`.

Ni `openspec`, ni un de ces répertoires, ni un dossier de changement ou son `specs`, ni un document lu ne peut être un lien
symbolique ou une jonction Windows.
Un lien, même rompu, compte comme présent : la lecture le refuse sous son nom (`INVALID_SOURCE`), sans énumérer sa cible, et
rien n'est publié. Pour lire l'espace de travail, remplacer le lien par ce qu'il désigne
([règles et statuts](specifications/openspec-provider-reading.md#répertoire-atteint-par-un-lien-r11)).

## Groupes, catégories et statuts

Le lecteur de contenu lit trois groupes indépendamment, pour qu'un groupe en échec ne masque pas les autres :

| Groupe | Catégories |
|---|---|
| `current` | `CURRENT_SPECIFICATIONS`, `REQUIREMENTS`, `SCENARIOS` |
| `changes` | `CHANGES`, `CONSTRAINTS`, `DESIGN_DECISIONS`, `IMPLEMENTATION_TASKS` |
| `requirement-deltas` | `REQUIREMENT_DELTAS` |

- Une catégorie dont la capacité n'est pas annoncée par la sonde est `ABSENT`, comme une catégorie lue à zéro élément.
- Les deltas désignent des changements : si le groupe `changes` échoue, `REQUIREMENT_DELTAS` est `FAILED` lui aussi, et
  les deltas ne sont pas tentés.
- `SCENARIOS` est `PARTIAL` (`PARTIAL_INGESTION`) quand au moins une exigence courante n'a aucun scénario normalisé.
- Deux catégories ne sont jamais lues et rendent `UNSUPPORTED` (`OPTIONAL_CAPABILITY_UNAVAILABLE` quand elles sont
  demandées) :

  | Catégorie | Raison |
  |---|---|
  | `ACCEPTANCE_CRITERIA` | un scénario OpenSpec n'est pas un critère d'acceptance ; aucune conversion implicite |
  | `EXTERNAL_REFERENCES` | l'ingestion des références externes depuis OpenSpec n'est pas définie |

- `ARCHIVES` compte les changements archivés, décrits ci-dessous ; un espace de travail sans `openspec/changes/archive/`
  la rend `ABSENT`. Elle est `PARTIAL` (`PARTIAL_INGESTION`) quand l'archive dépasse son budget, même si aucun changement
  archivé n'y tient ; les catégories du groupe `changes` le sont alors aussi.

La fixture `experiments/m0/fixtures/openspec-partial` illustre une lecture partielle : `CURRENT_SPECIFICATIONS` et
`REQUIREMENTS` sont `READ`, `SCENARIOS` est `PARTIAL`, `CHANGES` est `ABSENT`, et un `PARTIAL_INGESTION` est émis ; les
éléments valides restent publiés.

## Changements actifs et archivés

`OpenSpecWorkspaceListing` rend deux listes de racines (`OpenSpecChangeRoot`) : `activeChangeRoots`, les répertoires de
`openspec/changes/` hors `archive`, vérifiés contre le budget du contenu courant, avec le refus de chaque lien, et `archivedChangeRoots`, les plus récents de
`openspec/changes/archive/`, au plus autant que la borne de fichiers du budget de l'archive. Le nom `archive` est réservé : ce n'est jamais un changement.

```mermaid
flowchart TD
    d(["Répertoire sous openspec/changes"]) --> a{"Sous archive ?"}
    a -->|"non"| actif["Changement actif : métadonnées et deltas lus"]
    a -->|"oui"| date{"Préfixe de date lisible ?"}
    date -->|"oui"| hist["Changement archivé daté : métadonnées seules"]
    date -->|"non"| q["Changement archivé sans date : métadonnées seules"]
```

- `OpenSpecChangeMetadataReader` lit les archivés par les mêmes règles que les actifs : proposition, contraintes, décisions
  et tâches. Une archive écrite sous un ancien schéma est lue par les règles en vigueur.
- `OpenSpecRequirementDeltaReader` ne reçoit que les racines actives : aucun delta archivé n'est lu ni publié, puisque les
  spécifications courantes le portent déjà.
- La date d'archivage est le préfixe `AAAA-MM-JJ` du nom du répertoire, quand c'est une date du calendrier. Sinon le
  changement est archivé sans date ; aucune date n'est inventée.
- La clé d'un changement archivé est le nom de son répertoire. Son identité est tirée de `archive/<répertoire>` : elle
  est donc distincte de celle d'un changement actif de même nom, et le changement qu'on archive reçoit une identité
  nouvelle.
- Une archive illisible est refusée comme un changement actif illisible : la publication s'arrête et nomme le fichier.
- `OpenSpecArchiveReader` lit les archivés du plus récent au plus ancien, sous une session de budget à eux : au-delà d'une borne,
  les plus anciens sont laissés de côté, comptés et annoncés, sans refuser le contenu courant
  ([budget d'un provider](specifications/provider-ingestion-budget.md#une-session-pour-larchive-r4)).
- L'archive est lue quand `ARCHIVES` ou une catégorie du groupe `changes` est demandée, sauf par une requête qui exclut les
  changements archivés : elle n'est alors ni listée ni ouverte, et le détail des rapports `READ` et `ABSENT` du groupe le dit
  ([lecture courante](specifications/current-workspace-read.md)).

Ce que l'historique devient dans un snapshot est décrit dans
[lecture des changements historiques](specifications/historical-change-reading.md). Des deltas d'un changement archivé, seuls
les titres d'exigence par section et les paires d'un renommage sont lus, comme
[écritures déclarées](specifications/requirement-change-history.md) : ni énoncé ni scénario, et rien n'est proposé ni lié.

## Décodage des fichiers

Tout fichier est lu par `SafeWorkspaceFileResolver`, en UTF-8 strict. Un BOM UTF-8 initial est retiré au décodage, une
seule fois et seulement en tête : un second BOM, ou un BOM au milieu du texte, est du contenu. Un `spec.md` ou un
`config.yaml` écrit par un éditeur qui pose un BOM est donc lu comme sans BOM.

## Proposals : deux dialectes

Le lecteur de changements lit deux dialectes de `proposal.md` :

| | Dialecte d'origine | Gabarits `spec-driven` de la CLI OpenSpec |
|---|---|---|
| Titre | `# Proposal: <titre>` | `# Proposal`, sans titre : le titre est le nom du répertoire du changement |
| Intention | `## Intent` | `## Why` |
| Autres sections | contraintes, décisions | `## What Changes`, `## Capabilities`, `## Impact` |

Le titre vient de `# Proposal: <titre>` quand il est présent, sinon du nom du répertoire ; l'intention vient de
`## Intent` quand elle est présente, sinon de `## Why`. Un `proposal.md` qui n'a ni l'une ni l'autre est un échec du
changement. Les gabarits de la CLI n'ont pas de section de contraintes et écrivent les décisions de conception en texte
libre : pour un tel changement, `CONSTRAINTS` et `DESIGN_DECISIONS` sont `ABSENT`. Rien n'est inventé, rien n'échoue ;
lire ces décisions en texte libre n'est pas décidé.

La version de référence des gabarits est celle qui a produit la fixture `experiments/m0/fixtures/openspec-upstream-cli`
(générée par la CLI OpenSpec ; sa version et la procédure de régénération sont dans le `README.md` de la fixture).
Une évolution des gabarits se constate par un test en échec, pas chez un utilisateur.

## Masque des blocs de code

Les lecteurs courant et de deltas décident de la structure d'un fichier à travers un même masque, `OpenSpecCodeFences` ;
le lecteur de changements l'emploie pour les titres de `design.md`. Sa référence est OpenSpec amont
(`buildCodeFenceMask`, `src/core/parsers/code-fence.ts`), pas CommonMark : c'est le
format pour lequel ces fichiers sont écrits.

- Un bloc s'ouvre sur une suite d'au moins trois ```` ` ```` ou `~`, précédée de n'importe quelle indentation et suivie
  de n'importe quoi.
- Il ne se ferme que sur une suite **du même caractère**, **au moins aussi longue**, suivie **uniquement d'espaces**.
- Les espaces sont ceux du `\s` de JavaScript (dont l'espace insécable), pas seulement l'ASCII.
- Les lignes de délimitation font partie du bloc.
- Un bloc jamais fermé masque le reste du fichier, comme chez OpenSpec amont. Une ligne de prose qui commence par
  ```` ``` ```` ou `~~~` suivie de texte suffit à en ouvrir un.

CommonMark limiterait l'indentation à trois espaces et refuserait une info string contenant un ```` ` ```` : suivre
CommonMark ferait disparaître, par exemple, une exigence placée après un bloc indenté de quatre espaces contenant
`## Overview` en colonne 0, qu'OpenSpec tient pour bien formé.

## Titres de niveau deux

Un titre de niveau deux est `##` en colonne 0 suivi d'au moins un blanc, comme chez OpenSpec amont (`^##\s+`). Un blanc est
celui du `\s` de JavaScript : espace, tabulation, espace insécable et autres blancs Unicode. Les trois lecteurs en partagent
la définition, `OpenSpecSourceText` : `##<TAB>Notes` et `##<U+00A0>Notes` commencent une section et terminent la précédente
comme `## Notes`. `##` seul et `##Notes` sont du texte.

Les sections lues par leur nom (`Purpose`, `Intent`, `Constraints`…) sont comparées à leur titre débarrassé des blancs qui le
bordent, quel que soit le nombre de blancs après `##`, l'indentation étant ignorée.

Les mêmes blancs séparent les dièses du titre dans `### Requirement:`, `#### Scenario:`, `# Proposal:` et les décisions
`### <titre>` de `design.md`, et sont retirés aux deux bouts du titre publié.

## Spécifications courantes

- Une exigence (`### Requirement: <titre>`) se termine à l'exigence suivante ou au prochain titre de
  niveau deux. Un titre `### Requirement:` ou `## …` écrit dans un bloc de code n'ouvre ni ne ferme rien, pas plus que dans
  `## Purpose`.
- Un bloc jamais fermé dans une spécification courante est nommé par un `UNCLOSED_CODE_FENCE` (`WARNING`, détails
  `provider`, `specification`, `fence` — la suite qui l'a ouvert —, `line` — la ligne d'ouverture, base 1), et les
  catégories du groupe `current` passent `PARTIAL` (`[PARTIAL_INGESTION, UNCLOSED_CODE_FENCE]`) au lieu de perdre en
  silence les exigences masquées.
- Une exigence ou un scénario déclaré deux fois dans une même spécification est un échec du fichier.

## Deltas d'exigences

Un fichier de delta est découpé en sections de niveau deux.

1. **Sections normalisées.** `## ADDED Requirements`, `## MODIFIED Requirements` et `## REMOVED Requirements` (casse
   indifférente) posent le genre courant des exigences qui suivent.
2. **Une section termine la précédente.** Tout titre de niveau deux qui n'est pas une section normalisée remet
   le genre courant à « aucun » : le genre ne traverse pas une section étrangère.
3. **`## RENAMED Requirements` est reconnue, pas normalisée.** C'est une des quatre sections du format de delta OpenSpec
   amont. Elle termine la section précédente sans avertissement ; son contenu (`FROM:` / `TO:`) n'est pas normalisé,
   `RequirementDeltaKind` n'ayant pas de genre de renommage.
4. **Le masque est symétrique.** Une ligne de section placée dans un bloc de code ne pose pas le genre et ne le remet
   pas à zéro : un exemple Markdown contenant `## Overview` ou `## REMOVED Requirements` ne change pas le genre des
   exigences qui suivent, et ne termine pas l'exigence qui le contient. Un `### Requirement:` ou un `#### Scenario:`
   écrit dans un bloc fermé est du texte : il n'est ni publié, ni compté comme sauté.
5. **Une section non reconnue est nommée** : `UNRECOGNIZED_SECTION` (`WARNING`, détail `section` = le titre). Une section
   non reconnue qui ne contient aucune exigence laisse la catégorie `READ` : rien n'a été perdu que le modèle sache
   porter.
6. **Une exigence sans genre est sautée et nommée** : `PARTIAL_INGESTION` (`WARNING`, détail `requirement` = le titre),
   quand elle est placée hors de toute section de delta.
7. **Un bloc jamais fermé est nommé**, et aucune exigence placée après sa ligne d'ouverture ne reçoit de genre, même
   sous un en-tête de delta bien formé : après l'ouverture, tout titre de section est masqué, et le genre en vigueur ne
   serait qu'une supposition. Le fichier produit un `UNCLOSED_CODE_FENCE` (détails `fence` et `line`), et chaque
   exigence qui suit est sautée et nommée par un `PARTIAL_INGESTION` dont le message dit qu'elle suit un bloc jamais
   fermé. OpenSpec amont perd ces exigences en silence ; MORPHEUS les perd aussi, et les nomme.
8. **La catégorie passe `PARTIAL`** dès qu'une exigence est sautée ou qu'un bloc reste ouvert, même si aucune exigence
   ne suit le bloc : codes `PARTIAL_INGESTION`, plus `UNCLOSED_CODE_FENCE` pour un bloc ouvert.
9. Une exigence déclarée deux fois dans un delta, ou un scénario déclaré deux fois, est un échec du fichier.

Tous ces avertissements portent les détails `provider`, `change` et `line` (base 1), et une `source` relative à la racine
du workspace, jamais absolue. Leur `source` est la valeur du locator du fichier (voir « Noms dans les diagnostics »).

Exemples du comportement voulu :

| Fichier (résumé) | Publié | Signalé |
|---|---|---|
| `## REMOVED Requirements` / `Old`, puis `## Notes` / `A` | `REMOVED Old` | `UNRECOGNIZED_SECTION` `Notes`, `PARTIAL_INGESTION` `A` |
| ligne 1 ```` ``` ```` jamais fermé, puis `## ADDED Requirements`, `### Requirement: A` | rien | `UNCLOSED_CODE_FENCE` ligne 1, `PARTIAL_INGESTION` `A` |
| `## ADDED` / `A` + scénario ouvrant un bloc jamais fermé, puis `B` | `ADDED A` | bloc nommé, `B` nommée |
| `## ADDED` / `A`, `## Notes`, exemple **fermé** contenant `## ADDED Requirements` et un `### Requirement:` | `ADDED A` | `UNRECOGNIZED_SECTION` `Notes` |

Les deltas actifs des fixtures `openspec-basic` (`add-remember-me`) et `openspec-state-matrix` (`extend-timeout`,
`shorten-timeout`) ne contiennent aucun bloc de code et se lisent sans aucun diagnostic ; leur sortie est figée par un
test.

## Échecs, attribution et rejet par changement

- **Un échec est attribué au fichier qui l'a causé.** Chaque lecteur normalise ses fichiers un par un et rattache
  l'échec au fichier par `OpenSpecSourceAttribution`, au fichier le plus interne (le `proposal.md` d'un changement sans
  intention, le fichier de conception d'une décision sans corps, le fichier de delta d'un delta mal formé). Seuls trois
  échecs sont attribués, chacun gardant son type : `IllegalArgumentException`, `IllegalStateException`,
  `UncheckedIOException` (sur la même `IOException`). Tout autre échec passe inchangé et non attribué.
- **Le diagnostic** est un `INVALID_SOURCE` dont la `source` est le chemin du fichier relatif à la racine du workspace,
  écrit par `WorkspaceRelativePathText`, et dont le message porte ce chemin et la cause. Un message d'échec écrit par
  un lecteur pour un fichier ne porte pas son chemin absolu : l'attribution fournit le chemin relatif. Une cause dont
  le texte nomme un emplacement du serveur est remplacée par son type.
- **Aucune exception ne sort de `read()` pour un contenu lu** : un doublon, un fichier sans titre, une proposal sans
  intention produisent un `FAILED` attribué.
- **Groupe `current`** : il est lu d'un seul appel ; un fichier en échec fait tomber le groupe, `FAILED`, sans
  qu'aucune spécification déjà normalisée ne soit conservée.
- **Groupe `changes`** : chaque changement est lu séparément. Un changement dont la lecture échoue pour une raison
  attribuée à l'un de ses fichiers est rejeté **en entier** (rien de ce qui a été lu avant l'échec n'est publié) et
  nommé par un `INVALID_SOURCE` dont la source est ce fichier ; les autres changements sont publiés. `CHANGES`,
  `CONSTRAINTS`, `DESIGN_DECISIONS` et `IMPLEMENTATION_TASKS` passent alors `PARTIAL` (`[PARTIAL_INGESTION,
  INVALID_SOURCE]`), **même à zéro élément** : ce que portait le changement rejeté est inconnu, son silence n'est pas une
  absence. Ils restent `FAILED` si aucun changement n'a pu être lu. Un échec qui n'est attribuable à aucun fichier
  (défaut, magasin d'identités) ne décrit aucune catégorie : il quitte la lecture tel quel.
- **Deltas d'un changement rejeté** : ils sont retirés avec leurs preuves, puisqu'ils désigneraient un changement non
  publié, et `REQUIREMENT_DELTAS` passe `PARTIAL` (`[PARTIAL_INGESTION, INVALID_SOURCE]`) quand il en retire.
- **Publication** : `sync`, et `analyze-change` sans l'archive, lisent par ce lecteur au travers de `ProjectContentIngestion`
  (`morpheus-application`), qui refuse une lecture sans contenu, une catégorie `FAILED` ou une catégorie `PARTIAL` dont
  le rapport porte `INVALID_SOURCE`. Une catégorie `PARTIAL` pour une autre raison (exigence non normalisée, bloc de
  code jamais fermé, exigence sans scénario) est publiée avec ses diagnostics. Le refus est un échec d'état : il nomme
  chaque catégorie non lue et relaie les premières erreurs du lecteur.

## Noms dans les diagnostics et budget de preuve

- Une lecture facture chaque fichier une fois. Le lecteur de contenu lance la sonde et énumère `openspec/changes` une
  seule fois, puis remet la sonde aux trois lecteurs et les racines de changement aux lecteurs de changements et de
  deltas, qui ne les recalculent pas. Un lecteur appelé seul lance sa propre sonde et sa propre énumération.
- Le nombre d'octets et de lignes d'un document est mesuré pendant son décodage
  (`SafeWorkspaceFileResolver.readUtf8Document`), sans second parcours du texte.

- Le texte d'un refus nomme le fichier tel qu'il est (`WorkspaceRelativePathText`) ; le locator enregistré dans les
  deltas, les spécifications et les preuves est `SourceLocator.file(...)`, qui réécrit `\` en `/`. Les deux s'accordent
  pour tout chemin sans `\`, ce qui est le cas de tout chemin que ces lecteurs produisent sous Windows.
- Les trois lecteurs citent les lignes d'une preuve par
  `ProviderIngestionBudget.Session.addEvidenceLines(lines, first, last)`, dans la méthode qui vient de lire le
  fichier : le refus de budget de preuve nomme alors le dernier document lu par la session, sans passer par le
  locator. Une ligne citée par la spécification, son exigence et son scénario n'est comptée qu'une fois par fichier lu.
- `specificationKey` (`relativeParent.toString().replace('\\', '/')`) est une clé d'identité externe
  (`specification:<clé>`), pas un texte de refus.
- La `source` des avertissements `UNRECOGNIZED_SECTION` et `PARTIAL_INGESTION` du lecteur de deltas, et de
  `UNCLOSED_CODE_FENCE`, est la valeur du locator du fichier : elle s'accorde avec le texte d'un refus pour tout nom
  sans `\`.

## Écarts connus

Ces comportements sont connus et non corrigés ; les changer modifierait des contenus publiés.

- **Un titre indenté ne termine aucune section.** `   ## Notes` est un titre ATX valide en CommonMark, mais ni ces lecteurs
  ni OpenSpec amont n'y voient la fin de la section précédente : une exigence placée dessous hérite du genre précédent. Une
  section lue par son nom est pourtant trouvée quand son titre est indenté ; son texte appartient alors aussi à la section
  qui la précède.
- **Le contenu d'une section `RENAMED`** n'est ni normalisé ni signalé.
- **Une décision de `design.md` suivie d'une section `##`, puis d'un autre titre `###`**, absorbe cette section : seule la
  dernière décision s'arrête au titre `##` suivant. Son texte et sa preuve citent alors des lignes qui ne sont pas les siennes.
- **Un titre d'exigence sans blanc après les dièses, ou d'une autre casse**, comme `###Requirement: B` ou
  `### requirement: B`, est accepté par l'amont et ignoré ici : son texte rejoint l'exigence précédente, sans diagnostic.
- **Une suite de `#` à la fin d'un titre** est retirée par l'amont et gardée ici. `## ADDED Requirements ##` est signalée par
  `UNRECOGNIZED_SECTION` ; une section lue par son nom, comme `## Purpose ##`, n'est pas trouvée.
- **Un en-tête de delta bien formé placé après un bloc jamais fermé** ne publie pas ses exigences (règle 7 des deltas) ;
  ne masquer que les blocs fermés rendrait le genre, mais s'écarterait à la fois de l'amont et de CommonMark, pour qui un
  bloc non fermé se termine à la fin du document.

## Tests

- `morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecRequirementDeltaReaderTest.java` :
  sections, masque, gardes de fermeture (longueur, caractère, texte après la suite, espace insécable), bloc jamais
  fermé, exemple fermé sous une section étrangère, sortie figée des fixtures (`theRepositoryDeltaFixturesReadExactlyAsFrozen`).
- `morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecCurrentSpecificationReaderTest.java` :
  masque dans les spécifications courantes, section de niveau deux après la dernière exigence.
- `morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecSpecificationContentReaderTest.java` :
  statuts par catégorie, espace de travail produit par la CLI (`aWorkspaceProducedByTheOpenSpecCliIsRead`), doublons,
  rejet par changement (`oneMalformedChangeNamesItsProposalAndLeavesTheValidChangeReadAsPartial`), BOM, attribution.
- `morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecSourceTextTest.java` : limites d'un titre
  de niveau deux (blancs, indentation, dièses seuls).
- `morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecChangeMetadataReaderTest.java` : les
  deux dialectes de proposal.
- `morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecSpecificationProviderTest.java` :
  schéma entre guillemets.
- `morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecRefusedFileNameTest.java` : nom
  d'un fichier à `\`.
- `morpheus-application/src/test/java/com/morpheus/application/ingestion/ProjectContentIngestionTest.java` : ce qu'une
  publication refuse et ce qu'elle publie, statut par statut.
- `morpheus-application/src/test/java/com/morpheus/application/files/SafeWorkspaceFileResolverTest.java` : retrait d'un
  seul BOM initial.
