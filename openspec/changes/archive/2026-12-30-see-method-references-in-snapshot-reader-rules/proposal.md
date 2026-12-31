# Proposition : faire voir les références de méthode aux règles qui interdisent un appel

## Why

Une règle d'architecture réserve la lecture du contenu archivé d'un snapshot à trois classes nommées, deux autres bornent les
lectures d'exigences. Les trois s'écrivent `callMethodWhere`, qui n'examine que les appels compilés : la forme
`flatMap(content::findSnapshotContent)`, courante dans ce dépôt, passe sans refus (AUD-TST-38). Les contrôles de liste ont
l'angle mort inverse : une classe nommée réécrite avec une référence serait refusée à tort. Aucune référence de ce genre
n'existe dans `src/main` : le défaut est dans le contrôle, pas dans le produit. D'autres interdits de la suite ont la même forme.

## What Changes

- Les trois règles de lecture et leurs deux contrôles de liste examinent les accès, donc les appels et les références.
- Les autres interdits d'appel de la suite passent à la même forme ; la revue de chacun est écrite dans la conception.
- Un contrôle de la suite refuse un nouvel interdit écrit avec une forme qui ne voit que les appels.
- Chaque règle convertie est prouvée par une violation plantée en référence de méthode ou de constructeur.

## Type et parties touchées

Type : outillage (gates). Partie : Gates et preuves. Aucun code de production ne change.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `requirement-page-reads` : la règle des lecteurs nommés de toutes les exigences CURRENT couvre la référence de méthode (MODIFIED).
- `historical-change-reading` : les lecteurs du contenu archivé sont nommés, par appel ou par référence (ADDED ; la règle existe
  dans la suite et dans la page durable, sans exigence).
- `enforcement-mechanism-accounting` : un interdit d'appel sur le bytecode refuse aussi la référence (ADDED).

## Périmètre et exclusions

**Inclus :** `morpheus-architecture-tests`, la règle `.claude/rules/architecture-enforcement.md` et les pages durables des trois
capacités.

**Exclus :**
- Les obligations d'appeler (`classes().should().callMethod…`) : ne pas voir une référence y produit un refus visible, jamais un
  silence.
- Les listes de lecteurs elles-mêmes. Le changement `read-current-work-without-loading-the-archive` peut modifier
  `WHOLE_CONTENT_READERS` ; celui-ci ne change que la façon de la contrôler.
- La limite textuelle que `CliOptionParsingRefusesUnknownOptionsTest` écrit déjà dans sa Javadoc.

## Acteurs et surfaces concernés

Personnes et agents qui modifient le code Java. Surfaces CLI, MCP, HTTP local et HTTP distant : aucune n'est touchée.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| `callMethodWhere` et `callConstructorWhere` n'examinent que les appels ; `accessTargetWhere` examine tous les accès | existant vérifié | source d'ArchUnit au tag v1.5.1, `ArchConditions` |
| Les trois règles et leurs deux contrôles de liste ne voient que les appels | existant vérifié | `ArchivedChangesReaderArchitectureTest`, `CurrentRequirementReaderArchitectureTest` |
| Aucune référence de méthode vers les cibles de ces règles dans `src/main` | existant vérifié | recherche textuelle du 27/12/2026 |
| La forme par accès est déjà employée | existant vérifié | `QualityAndAnalysisHaveOneAssemblerArchitectureTest#noTransportConstructsTheQualityReportOrTheChangeAnalysis` |
| Étendre la conversion aux autres interdits de la suite, avec un contrôle qui la tient | proposition à valider | ce changement ; l'audit demande la revue |

## Impact

- Une vingtaine de classes de test de `morpheus-architecture-tests`, une aide partagée, un contrôle nouveau.
- Aucune dépendance, aucun contrat public, aucun schéma, aucune rupture. ADR : non concerné (mécanique d'un gate, réversible).
- Le compte de tests déclarés d'architecture monte : le relèvement appartient à `refuse-a-forgotten-presence-floor`.

## Questions ouvertes

Aucune.
