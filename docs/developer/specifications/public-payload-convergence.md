# Convergence du contenu des réponses publiques (`public-payload-convergence`)

Spec de référence : [`openspec/specs/public-payload-convergence/spec.md`](../../../openspec/specs/public-payload-convergence/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

À quoi ressemble une valeur du domaine quand un transport la montre, à qui appartient cette forme, et ce qui prouve que
deux transports montrent la même.

- **Acteurs** : client qui lit une réponse HTTP, MCP ou CLI ; mainteneur qui ajoute une clé à une forme.
- **Inclus** : les types du domaine que plusieurs transports montrent, leur projection unique, la comparaison des
  réponses, l'interdit d'une projection privée.
- **Exclus** : l'enveloppe de chaque transport (page, membre de détail, contenu MCP, membre HTTP `data`) ; un type montré
  par un seul transport ; la comparaison des routes, commandes et outils (voir
  [`public-surface-convergence`](public-surface-convergence.md)) ; la construction de la carte (voir
  [`payload-map-construction`](payload-map-construction.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A domain type shown on more than one transport SHALL have one public shape | clés et valeurs définies une fois ; liste explicite des types et de leurs transports | `[EXIGENCE]` — écart pour la CLI |
| R2 | The transports SHALL be compared on the content of their answers | une fixture publiée, chaque type lu par chaque transport ; un écart nomme le type, la clé et les deux transports | `[EXIGENCE]` |
| R3 | A transport adapter SHALL NOT declare its own projection of a shared domain type | une méthode d'adaptateur qui projette un type partagé est refusée, quel que soit son nom | `[EXIGENCE]` — écart pour la CLI |
| R4 | Sharing the shapes SHALL NOT change a public answer | aucune réponse, ligne du manifeste ni opération OpenAPI ne change | `[EXIGENCE]` — libellé de migration |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Propriétaire** : `PublicPayloads` (`morpheus-application/src/main/java/com/morpheus/application/payload/`), une
  méthode statique par type, écrite avec `PayloadMap`. Un identifiant est son texte canonique, un état son nom ; une clé
  ou un identifiant optionnel absent s'écrit comme la chaîne vide. Le paquet ne dépend que du domaine et de
  `com.morpheus.application.foundation`.
- **Types partagés** (`SharedDomainProjectionArchitectureTest.SHARED_TYPES`, liste qui fait foi) : HTTP et MCP montrent
  spécification, exigence et scénario ; HTTP, MCP et CLI montrent changement, contrainte, critère d'acceptation, décision
  et tâche. `PublicPayloads.requirementVersion` enveloppe en plus une version d'exigence.
- **Appelants** : dans `morpheus-api`, les services de lecture des spécifications, des exigences, de l'historique et des
  changements ; dans `morpheus-mcp`, `MorpheusSpecificationMcpTools`, `MorpheusRequirementMcpTools` et
  `MorpheusChangeMcpTools`. La CLI n'appelle pas `PublicPayloads`.
- **Formes propres à la CLI** : ses commandes écrivent leurs propres records. Les écarts sont nommés, pas égalisés :

  | Type | Écart de la CLI | Constante de `PublicPayloadConvergenceTest` |
  |---|---|---|
  | changement | pas de clé `projectId` | `CLI_OMITTED_KEYS` |
  | changement, tâche | `key` absente écrite `null` au lieu de `""` | `CLI_ABSENT_AS_NULL_KEYS` |
  | critère d'acceptation | `requirementId` ou `changeId` absent écrit `null` au lieu de `""` | `CLI_ABSENT_AS_NULL_KEYS` |

- **Comparaison** (`PublicPayloadConvergenceTest`) : `openspec-basic` est enregistrée et publiée par la CLI dans une base
  temporaire ; `synthetic-basic`, qui porte des critères d'acceptation, y est publiée par le service d'import. Le serveur
  HTTP local, les outils MCP et la CLI répondent ensuite depuis cette base. Chaque question nomme l'enveloppe à retirer,
  puis les formes sont rapprochées par `id` et comparées clé par clé.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Où la forme d'un type partagé est-elle écrite, et qui l'emploie ? | Socle applicatif, API HTTP locale et distante, Serveur MCP, CLI et câblage | R1, R3 | [ci-dessous](#où-la-forme-dun-type-partagé-est-elle-écrite-et-qui-lemploie-) |
| Séquence | sequenceDiagram (UML) | Comment la même exigence arrive-t-elle avec la même forme par HTTP et par MCP ? | API HTTP locale et distante, Serveur MCP, Requêtes et analyse, Socle applicatif | R1 | [ci-dessous](#comment-la-même-exigence-arrive-t-elle-avec-la-même-forme-par-http-et-par-mcp-) |
| Activité | flowchart (activité, adaptation UML) | Comment le build compare-t-il les réponses, et que refuse-t-il ? | Gates et preuves | R2, R3 | [ci-dessous](#comment-le-build-compare-t-il-les-réponses-et-que-refuse-t-il-) |

Non applicables : classes (`PublicPayloads` est une suite de fonctions, et les types projetés sont décrits par le domaine) ; états et
persistance (une projection ne garde rien) ; paquets (la vue de composants nomme les paquets et le sens des dépendances) ; cas d'utilisation, déploiement et
contexte (aucun acteur ni nœud nouveau).

### Où la forme d'un type partagé est-elle écrite, et qui l'emploie ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R3.

```mermaid
flowchart LR
    H["services de lecture<br/>com.morpheus.api"]
    M["outils de contenu<br/>com.morpheus.mcp"]
    C["commandes de contenu<br/>com.morpheus.cli.command"]
    CV["records de vue de la CLI"]
    P["PublicPayloads<br/>com.morpheus.application.payload"]
    B["PayloadMap<br/>com.morpheus.application.foundation"]
    D["types du domaine"]
    H --> P
    M --> P
    P --> B
    P --> D
    C --> CV
    CV --> D
    H -.->|"projection privée refusée"| D
    M -.->|"projection privée refusée"| D
```

Une clé ajoutée à `PublicPayloads` atteint HTTP et MCP sans toucher aux adaptateurs. Elle n'atteint pas la CLI, dont les
vues sont écrites à part. Les services lisent bien les types du domaine : ce qui est refusé est une méthode qui en projette
un.

### Comment la même exigence arrive-t-elle avec la même forme par HTTP et par MCP ?

Type : séquence UML · Existant vérifié (`MorpheusSpecificationQueryApiService`, `MorpheusSpecificationMcpTools`) ·
Exigence R1.

```mermaid
sequenceDiagram
    actor W as Client HTTP
    actor A as Client MCP
    participant H as Service HTTP
    participant T as Outil MCP
    participant Q as Service de lecture de l'application
    participant P as PublicPayloads
    W->>H: GET …/specifications/{id}/context
    H->>Q: lire le contexte publié
    alt lecture refusée
        Q-->>H: exception
        H-->>W: enveloppe d'erreur, aucune forme
    else contexte trouvé
        Q-->>H: types du domaine
        H->>P: requirement(exigence)
        P-->>H: id, specificationId, key, title, statement
        H-->>W: enveloppe data, page d'exigences
    end
    A->>T: get_specification_context
    T->>Q: lire le contexte publié
    Q-->>T: types du domaine
    T->>P: requirement(exigence)
    P-->>T: mêmes clés, mêmes valeurs
    T-->>A: contenu texte MCP, page d'exigences
```

Seule l'enveloppe diffère entre les deux réponses. Un refus ne passe pas par `PublicPayloads` : sa forme appartient à
chaque transport.

### Comment le build compare-t-il les réponses, et que refuse-t-il ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`PublicPayloadConvergenceTest`,
`SharedDomainProjectionArchitectureTest`) · Exigences R2, R3.

```mermaid
flowchart TD
    A["deux fixtures publiées<br/>dans une base temporaire"] --> B["chaque type partagé lu<br/>par HTTP, MCP et CLI"]
    B --> C["enveloppe nommée retirée,<br/>formes rapprochées par id"]
    C --> D{"HTTP et MCP :<br/>mêmes clés et valeurs ?"}
    D -- non --> X1["échec : type, clé, transports"]
    D -- oui --> E{"CLI : seuls les écarts<br/>nommés ?"}
    E -- non --> X1
    E -- oui --> F{"chaque type de SHARED_TYPES<br/>comparé sur une valeur ?"}
    F -- non --> X2["échec : types non exercés"]
    F -- oui --> OK["transports convergents"]
    G["méthodes des adaptateurs"] --> H{"seul paramètre : un type partagé,<br/>hors des formes listées ?"}
    H -- oui --> X3["échec : classe et méthode"]
    H -- non --> OK
```

La règle d'architecture voit une copie sous n'importe quel nom, mais pas une forme construite dans une lambda : la
comparaison des réponses la voit, si une fixture l'atteint. Aucun écart n'est corrigé par le test.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Écart avec R1.** La spec exige que chaque transport qui montre un type emploie la définition
  commune ; la CLI montre cinq types par ses propres records. `[QUESTION]` Aligner la sortie JSON de la CLI (ordre des
  clés, valeur absente `null` ou `""`) change un contrat public : la décision est laissée ouverte par la tâche 3.3 du
  changement d'origine.
- `[EXISTANT VÉRIFIÉ]` **Écart avec R3.** Deux méthodes de la CLI, `MorpheusChangeCli.changeView` et
  `MorpheusAcceptanceCriteriaCli.view`, sont admises par `ADAPTER_SHAPES_DIFFERING_FROM_THE_SHARED_ONE`, avec leur raison ;
  la spec ne prévoit pas d'exception. Les contraintes, décisions et tâches de la CLI sont construites dans des lambdas, que
  la règle ne voit pas.
- `[EXISTANT VÉRIFIÉ]` La règle retient une méthode dont le type partagé est le **seul** paramètre, sans regarder ce qu'elle
  rend. Une projection à deux paramètres lui échappe ; une méthode qui ne projette rien serait refusée.
- `[EXISTANT VÉRIFIÉ]` La spec demande « one published fixture » ; le test en publie deux, car `openspec-basic` ne porte
  aucun critère d'acceptation.
- `[EXISTANT VÉRIFIÉ]` R4 décrit le déplacement des projections, achevé. La règle permanente est tenue par les suites des
  adaptateurs, sans test dédié.
- `[EXISTANT VÉRIFIÉ]` Les formes ne sont pas comparées aux schémas OpenAPI : une clé absente du contrat documenté ne fait
  échouer aucun des deux tests cités ici.

## Traçabilité

Abréviations : `C` = `PublicPayloadConvergenceTest`, `S` = `SharedDomainProjectionArchitectureTest`. Archive =
`2026-11-05-project-shared-domain-types-to-one-public-shape`.

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | A requirement on two transports | séquence | Archive, 2.1, 3.2 | [`C`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PublicPayloadConvergenceTest.java)`#httpAndMcpShowEverySharedTypeWithTheSameKeysAndValues` |
| R1 | A field is added to a shared shape | composants | Archive, 3.1 | par construction : [`S`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SharedDomainProjectionArchitectureTest.java)`#noMethodOfATransportAdapterProjectsASharedDomainTypeOfItsOwn` ; clés de chaque forme : [`PublicPayloadsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/payload/PublicPayloadsTest.java) ; ne vaut pas pour la CLI |
| R1 | (liste explicite des types) | composants | Archive, 1.3 | `S#theProjectionsProjectEverySharedType` |
| R2 | One transport alters a shape on its way out | activité | Archive, 2.2 | `C#httpAndMcpShowEverySharedTypeWithTheSameKeysAndValues`, `#theComparisonNamesTheTypeTheKeyAndTheTwoTransports`, `#theCliDiffersFromTheSharedShapeByTheNamedKeysOnly` |
| R2 | A shared type nobody compares | activité | Archive, 2.1 | mêmes méthodes (types exercés comparés à `SHARED_TYPES`) ; pas de fixture négative |
| R3 | A pasted projection | activité | Archive, 2.3, 3.4 | `S#noMethodOfATransportAdapterProjectsASharedDomainTypeOfItsOwn` ; violation plantée consignée en 3.4 |
| R3 | An adapter-only type | activité | Archive, 2.3 | `S#noMethodOfATransportAdapterProjectsASharedDomainTypeOfItsOwn`, par construction ; pas de test à rebours |
| R3 | (formes propres listées) | — | Archive, 3.3 | `S#everyListedAdapterShapeStillExistsAndSaysHowItDiffers` |
| R3 | (dépendances du propriétaire) | composants | Archive, 3.4 | `S#theProjectionsDependOnTheDomainAndThePayloadBuilderOnly` |
| R4 | The adapter suites and the contracts | — | Archive, 3.2, 4.1 | suites de `morpheus-api` et `morpheus-mcp` ; [`PublicHttpRouteConvergenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/api/PublicHttpRouteConvergenceTest.java) ; [`PublicSurfaceManifestCoversEveryServedToolTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/PublicSurfaceManifestCoversEveryServedToolTest.java) |

## Sources

- Changement d'origine : [`2026-11-05-project-shared-domain-types-to-one-public-shape`](../../../openspec/changes/archive/2026-11-05-project-shared-domain-types-to-one-public-shape/proposal.md).
- Règle du dépôt : `.claude/rules/governance.md`, « Contenu, type par type ».
- Aucun ADR : la tâche 3.5 du changement d'origine consigne que le filtre de `.claude/rules/adr.md` n'est pas franchi.
- Page liée : [`http-service-answer-types`](http-service-answer-types.md).
