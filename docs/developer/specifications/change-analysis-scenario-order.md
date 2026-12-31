# Ordre des scénarios dans l'analyse d'un changement (`change-analysis-scenario-order`)

Spec de référence : [`openspec/specs/change-analysis-scenario-order/spec.md`](../../../openspec/specs/change-analysis-scenario-order/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

L'analyse d'un changement rend, pour chaque exigence touchée, ses scénarios actuels et ses scénarios proposés. Leur ordre
vient de la source, pas de l'identité que MORPHEUS leur a générée : la même source donne la même réponse d'une publication
à l'autre.

- **Acteurs** : une personne ou un script qui lance `analyze-change` ; `ChangeAnalysisService`, qui construit les impacts ;
  `CompactChangeAnalysisViewService`, qui les écrit en JSON.
- **Inclus** : l'ordre de `currentScenarios` et de `proposedScenarios` dans un impact d'exigence.
- **Exclus** : la détection d'un changement de scénarios, qui compare des contenus et ignore l'ordre ; l'ordre des exigences,
  des dépendances et des avertissements de l'analyse ; le coût de la traversée
  ([`change-analysis-traversal-cost.md`](change-analysis-traversal-cost.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The scenarios of an analysis SHALL follow their source key, never their generated identity | clé de source, puis titre, puis identité en dernier départage ; scénarios actuels et proposés | `[EXIGENCE]` |

## Comportement détaillé

- **Comparateur** `[EXISTANT VÉRIFIÉ]` : `RequirementChangeImpact.SOURCE_ORDER`
  ([source](../../../morpheus-application/src/main/java/com/morpheus/application/analysis/RequirementChangeImpact.java))
  compare `provenance().externalId()`, puis `title()`, puis le texte de l'identité.
- **Scénarios actuels** `[EXISTANT VÉRIFIÉ]` : le constructeur compact du record trie `currentScenarios`. Aucun appelant ne
  peut donc construire un impact dans un autre ordre.
- **Scénarios proposés** `[EXISTANT VÉRIFIÉ]` : `proposedScenarios()` trie ceux du `RequirementDelta` à chaque appel. Pour un
  delta `REMOVED`, elle rend une liste vide, quels que soient les scénarios du delta.
- **Clé de source** `[EXISTANT VÉRIFIÉ]` : c'est l'identifiant externe de la provenance. Le provider OpenSpec écrit
  `scenario:<exigence>/<titre>` pour un scénario publié et `scenario-delta:<changement>:<genre>:<exigence>/<titre>` pour un
  scénario proposé, la partie `<titre>` étant une clé stable du titre. Les scénarios d'une même exigence suivent donc en
  pratique l'ordre de leurs titres normalisés, et non leur position dans le fichier.
- **Clé absente** `[EXISTANT VÉRIFIÉ]` : une clé absente vaut la chaîne vide. Un scénario sans clé passe avant tous ceux qui en
  ont une ; entre eux, le titre puis l'identité décident.
- **Pourquoi pas l'identité** `[EXISTANT VÉRIFIÉ]` : une `DomainIdentity` est un UUIDv7 généré. Son ordre dit quand
  l'identité a été créée, pas où le scénario se trouve dans la source ; il change d'une base à l'autre.
- **Surface** `[EXISTANT VÉRIFIÉ]` : la ligne `change.analysis` de
  [`contracts/public-surfaces.tsv`](../../../contracts/public-surfaces.tsv) nomme la CLI, MCP et HTTP, qui rendent la même vue. Le JSON porte les deux
  listes ; la sortie texte de la CLI n'affiche que des comptes et des codes d'avertissement, où l'ordre ne se voit pas.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | D'où viennent les scénarios d'un impact, et qui les rend ? | Requêtes et analyse ; Providers et plugins ; Ingestion et publication ; Persistance ; CLI et câblage | R1 | [ci-dessous](#doù-viennent-les-scénarios-dun-impact-et-qui-les-rend-) |
| Classes | classDiagram | Quel type garantit l'ordre ? | Requêtes et analyse ; Domaine | R1 | [ci-dessous](#quel-type-garantit-lordre-) |
| Séquence | sequenceDiagram | Que se passe-t-il entre la commande et la liste ordonnée ? | CLI et câblage ; Requêtes et analyse ; Persistance | R1 | [ci-dessous](#que-se-passe-t-il-entre-la-commande-et-la-liste-ordonnée-) |
| Activité | flowchart (activité, adaptation UML) | Lequel de deux scénarios vient en premier ? | Requêtes et analyse | R1 | [ci-dessous](#lequel-de-deux-scénarios-vient-en-premier-) |

Non applicables : états (une analyse ne persiste rien) ; persistance (aucune table propre ; l'ordre est décidé en mémoire,
après la lecture) ; paquets (aucune frontière touchée) ; cas d'utilisation (un seul besoin) ; déploiement et contexte (aucun
nœud ni système externe).

### D'où viennent les scénarios d'un impact, et qui les rend ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        C["MorpheusChangeCli<br/>analyze-change"]
    end
    subgraph application["Application : cas d'usage et ports"]
        I["ProjectContentIngestion"]
        PRO{{"port SpecificationContentReader"}}
        P["ProposedChangeSet"]
        A["ChangeAnalysisService"]
        PC{{"port SnapshotBusinessContentStore"}}
        R["RequirementChangeImpact<br/>décide de l'ordre"]
        J["CompactChangeAnalysisViewService"]
    end
    W["Provider du projet<br/>lit le workspace"] -->|"implémente"| PRO
    ST["Persistance : stores<br/>mémoire et SQLite"] -->|"implémente"| PC
    C --> I --> PRO
    I -->|"contenu normalisé"| P
    P -->|"scénarios proposés"| A
    A -->|"scénarios actuels"| PC
    A --> R
    R --> J --> C
```

Les scénarios actuels viennent du snapshot publié, les scénarios proposés du workspace relu par le provider du projet. Les
deux listes se rejoignent dans `RequirementChangeImpact`, seul endroit où leur ordre est décidé.

### Quel type garantit l'ordre ?

Type : classDiagram · Existant vérifié · Exigence R1.

```mermaid
classDiagram
    class RequirementChangeImpact {
        <<record>>
        -Comparator~Scenario~ SOURCE_ORDER$
        +RequirementDelta delta
        +List~Scenario~ currentScenarios
        +proposedScenarios() List~Scenario~
    }
    class RequirementDelta {
        <<record>>
        +RequirementDeltaKind kind
        +List~Scenario~ scenarios
    }
    class Scenario {
        <<record>>
        +ScenarioId id
        +String title
        +Provenance provenance
    }
    class Provenance {
        <<record>>
        +Optional~String~ externalId
    }
    class ChangeAnalysisResult {
        <<record>>
        +List~RequirementChangeImpact~ requirementImpacts
    }
    ChangeAnalysisResult o-- RequirementChangeImpact
    RequirementChangeImpact --> RequirementDelta
    RequirementChangeImpact o-- Scenario : "actuels, triés à la construction"
    RequirementDelta o-- Scenario : "proposés, triés à la lecture"
    Scenario --> Provenance : "clé de source"
```

`RequirementDelta` garde les scénarios dans l'ordre reçu ; c'est l'impact qui les ordonne. Un consommateur qui lit
`delta().scenarios()` au lieu de `proposedScenarios()` n'a pas cette garantie.

### Que se passe-t-il entre la commande et la liste ordonnée ?

Type : sequenceDiagram · Existant vérifié · Exigence R1.

```mermaid
sequenceDiagram
    participant C as MorpheusChangeCli
    participant A as ChangeAnalysisService
    participant S as Stores (snapshot, contenu, exigences)
    participant R as RequirementChangeImpact
    participant J as CompactChangeAnalysisViewService
    C->>A: analyzeActive(proposition, profondeur)
    A->>S: snapshot ACTIVE du projet
    alt aucun snapshot ACTIVE
        A-->>C: vide
        C-->>C: échec NOT_FOUND
    else snapshot ACTIVE
        A->>S: contenu publié
        loop chaque delta d'exigence
            A->>S: exigence CURRENT
            A->>R: nouveau (delta, scénarios actuels)
            R->>R: trier les scénarios actuels par SOURCE_ORDER
        end
        A-->>C: ChangeAnalysisResult
        opt sortie JSON
            C->>J: toJson(résultat)
            J->>R: currentScenarios, proposedScenarios
            R-->>J: listes ordonnées par la source
            J-->>C: JSON
        end
    end
```

L'ordre est fixé avant l'écriture du JSON : la vue compacte parcourt les listes sans les retrier. Sans snapshot `ACTIVE`,
aucun impact n'est construit.

### Lequel de deux scénarios vient en premier ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`SOURCE_ORDER`) · Exigence R1.

```mermaid
flowchart TD
    A["deux scénarios d'une même liste"] --> K{"clés de source<br/>différentes ?<br/>clé absente = texte vide"}
    K -- oui --> K1["la plus petite clé d'abord"]
    K -- non --> T{"titres différents ?"}
    T -- oui --> T1["le plus petit titre d'abord"]
    T -- non --> I["la plus petite identité d'abord"]
```

L'identité ne sert que lorsque la source ne distingue pas les deux scénarios. Elle rend l'ordre total dans une base donnée,
sans promettre le même ordre dans une autre.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Tri redondant.** `ChangeAnalysisService.scenariosByRequirement` trie encore les scénarios actuels par
  identité générée, puis `RequirementChangeImpact` les retrie par leur source. Aucun résultat observable n'en dépend.
- `[EXISTANT VÉRIFIÉ]` **Mélange de scénarios avec et sans clé.** La spec ne dit pas où se place un scénario sans clé de source
  parmi d'autres qui en ont une ; le code le place en premier. Les providers livrés écrivent toujours cette clé.
- Preuve partielle : « Two scenarios published in the same millisecond ». Aucun test ne publie deux fois la même source pour
  comparer les deux analyses. Le test unitaire oppose identités et clés, et le transcrit JSON de la CLI compare une base
  neuve à une réponse figée à chaque exécution.
- Preuve partielle : « Scenarios without a source key » n'est vérifié que sur les scénarios proposés ; les scénarios actuels
  passent par le même comparateur.
- `[QUESTION]` Deux scénarios de même titre et sans clé gardent un ordre propre à leur base. Faut-il refuser ce cas à
  l'ingestion ou l'accepter comme aujourd'hui ?

## Traçabilité

Archive : `2026-11-04-record-the-sprint-15-medium-decisions` (tâche 1.7).

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Two scenarios published in the same millisecond | composants, séquence | tâche 1.7 | [`CliCommandTranscriptTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandTranscriptTest.java) (transcrit `analyze-change-json.txt`) ; [`ChangeAnalysisContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ChangeAnalysisContractTest.java)`#sqliteReopenAndCompactJsonRemainByteDeterministic` (partielle, voir Écarts) |
| R1 | Identities opposed to source keys | activité, classes | tâche 1.7 | [`RequirementChangeImpactOrderTest`](../../../morpheus-application/src/test/java/com/morpheus/application/analysis/RequirementChangeImpactOrderTest.java)`#proposedAndCurrentScenariosFollowTheirSourceKeysAndNotTheirGeneratedIdentities` |
| R1 | Scenarios without a source key | activité | tâche 1.7 | `RequirementChangeImpactOrderTest#scenariosWithoutASourceKeyFollowTheirTitleThenTheirIdentity` (scénarios proposés) |

## Sources

- Archive OpenSpec : `2026-11-04-record-the-sprint-15-medium-decisions`.
- Historique Git : `ef006fb78` (ordre par clé de source).
- Page liée : [`change-analysis-traversal-cost.md`](change-analysis-traversal-cost.md) (coût et bornes de la même analyse).
- Description de l'analyse : [`CHANGE_ANALYSIS.md`](../CHANGE_ANALYSIS.md).
