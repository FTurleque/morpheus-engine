# Conception : trouver une exigence par ses scénarios et sans tenir compte des accents

**Profil :** complet — le résultat d'une lecture publique change sur trois surfaces et deux stores.

## Contexte

- [EXISTANT VÉRIFIÉ] `RequirementPageCriteria` est la définition d'une correspondance : `corpus(key, title, statement)`,
  `normalize`, `corpusHoldsEveryTerm`. Son Javadoc impose à un store qui évalue lui-même de rendre la même réponse.
- [EXISTANT VÉRIFIÉ] `SqliteVersionedRequirementStore` enregistre la fonction SQL `morpheus_requirement_matches` à quatre
  arguments (clé, titre, énoncé, termes joints) et l'appelle une fois par ligne lue de `requirement_versions`.
- [EXISTANT VÉRIFIÉ] `snapshot_scenarios` porte `snapshot_id`, `scenario_id`, `requirement_id` (facultatif), `title`,
  `action`, `expected_outcome` ; sa clé primaire est `(snapshot_id, scenario_id)`.
- [EXISTANT VÉRIFIÉ] `StableKey` (`com.morpheus.application.foundation`) replie déjà les diacritiques par
  `java.text.Normalizer` (forme NFD) pour dériver une clé.
- [EXISTANT VÉRIFIÉ] `RequirementSearchQuery` borne le nombre de termes distincts (`MAX_TERMS`).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `requirement-page-reads` | Le corpus de recherche d'une exigence inclut ses scénarios | D1, D2, §Persistance |
| `requirement-page-reads` | Un terme correspond sans tenir compte des signes diacritiques | D3 |
| `requirement-page-reads` | Moving the page SHALL NOT change what a paged read returns | D4 (scénario « A percent sign is a percent sign ») |

## Composants et frontières

- `RequirementPageCriteria` (application) : `corpus` reçoit en plus les textes de scénarios ; `normalize` replie les
  diacritiques ; `matches(Requirement)` devient `matches(Requirement, textes de scénarios)`.
- Port `VersionedRequirementStore#pageCurrentRequirementVersions` : signature inchangée ; chaque store fournit les textes
  de scénarios du même snapshot.
- `SqliteVersionedRequirementStore` : la fonction SQL reçoit un cinquième argument, les textes de scénarios de la ligne.
- `morpheus-store-memory` : même définition, appliquée en mémoire.
- Frontières : `LayerDependencyTest` ; `sqlite-read-shaping` et `sqlite-index-coverage` (toute lecture nouvelle a son
  index) ; `requirement-page-reads` › Every shipped store SHALL answer a requirement page identically.

## Modèle de domaine et invariants

Sans objet : `Requirement` et le scénario du domaine ne changent pas. Le corpus n'est ni stocké ni rendu.

## Traitements et interactions

Voir la séquence.

## États et transitions

Sans objet.

## Contrats d'interface

Aucun paramètre ajouté. La description de `find_requirements` (« deterministic lexical search ») dit en plus que les
scénarios sont cherchés ; `docs/user/CLI.md` de même. OpenAPI : description du paramètre `query` à ajuster, sans
changement de schéma.

## Persistance et intégrité

[DÉCISION] Aucune table, colonne ni index. [EXISTANT VÉRIFIÉ] `snapshot_scenarios` (V007) a pour clé primaire
`(snapshot_id, scenario_id)` et une colonne `requirement_id` facultative ; aucun index ne porte
`(snapshot_id, requirement_id)`. La recherche lit donc une fois les scénarios du snapshot par le préfixe de la clé
primaire, les groupe par exigence, puis évalue chaque ligne candidate : jamais une lecture par exigence.

## Transactions, concurrence et idempotence

Lecture seule, dans la portée transactionnelle existante de la page (le total et la page décrivent le même état).

## Sécurité et isolation

Les textes de scénarios viennent du workspace (non fiables, SEC-0157) : ils ne sont passés à SQLite que comme valeurs
liées et comparés par la fonction Java, jamais interpolés. Aucun caractère n'est un joker.

## Gestion des erreurs et reprise

Inchangé : une recherche au-delà de la borne de termes est refusée avant toute lecture.

## Observabilité

Inchangé.

## Performance et stratégie de mesure

Le coût par ligne augmente de la lecture de ses scénarios. Budget existant : `requirement-page-reads` › The cost of a deep
page SHALL be held by a performance budget that runs. Stratégie : exécuter ce budget M19 avant et après sur la fixture
existante, enrichie de scénarios ; consigner les deux mesures. Aucun seuil n'est modifié par ce changement. Si le budget
est dépassé : question ouverte de la proposition.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer. Une recherche rend un sur-ensemble. Retour arrière : revenir aux trois champs.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui définit la correspondance, et qui l'applique ? | Requêtes et analyse, Socle applicatif, Persistance | les deux exigences ajoutées | page durable `requirement-page-reads.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Comment une recherche atteint-elle les scénarios ? | Surfaces, application, store SQLite | Le corpus de recherche d'une exigence inclut ses scénarios | page durable |
| Activité ou décision | flowchart (activité) | Comment un terme et un corpus sont-ils normalisés puis comparés ? | Socle applicatif | Un terme correspond sans tenir compte des signes diacritiques | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : la signature du port ne change pas, aucun type nouveau | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | | | |
| Persistance | erDiagram (entité-relation) | Quelle relation la lecture suit-elle ? | Persistance | Le corpus de recherche d'une exigence inclut ses scénarios | page durable |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, outil ou route nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Qui définit la correspondance, et qui l'applique ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les deux exigences ajoutées à `requirement-page-reads`

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        s["requirements find, find_requirements, GET requirements"]
    end
    subgraph application["Application"]
        service["RequirementQueryService"]
        criteria["RequirementPageCriteria : corpus, normalize"]
        port{{"port VersionedRequirementStore"}}
    end
    subgraph persistance["Persistance"]
        sqlite["SqliteVersionedRequirementStore : morpheus_requirement_matches"]
        memory["morpheus-store-memory"]
        scen[("snapshot_scenarios")]
    end
    s --> service
    service --> port
    sqlite -->|"implémente"| port
    memory -->|"implémente"| port
    sqlite -->|"appelle la définition"| criteria
    memory -->|"appelle la définition"| criteria
    sqlite -.->|"lit les scénarios (cible)"| scen
```

La définition reste unique, dans l'application ; seule la donnée qu'on lui passe s'élargit.

### Comment une recherche atteint-elle les scénarios ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `requirement-page-reads` › Le corpus de recherche d'une exigence inclut ses scénarios

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as CLI, MCP ou HTTP
    participant Service as RequirementQueryService
    participant Store as SqliteVersionedRequirementStore
    participant Fn as morpheus_requirement_matches
    participant Def as RequirementPageCriteria
    Appelant->>Service: findActive(projet, requête, page)
    alt trop de termes distincts
        Service-->>Appelant: refus nommant la borne, aucune lecture
    else nominal
        Service->>Store: pageCurrentRequirementVersions(snapshot, critères)
        loop chaque exigence CURRENT du snapshot
            Store->>Fn: clé, titre, énoncé, textes de ses scénarios, termes
            Fn->>Def: corpusHoldsEveryTerm(corpus normalisé, termes)
            Def-->>Fn: vrai ou faux
        end
        Store-->>Service: page et total du même état
        Service-->>Appelant: page
    end
```

### Comment un terme et un corpus sont-ils normalisés puis comparés ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `requirement-page-reads` › Un terme correspond sans tenir compte des signes diacritiques

```mermaid
flowchart TD
    entree(["Texte : terme ou corpus"]) --> strip["Retirer les blancs de bord"]
    strip --> nfd["Décomposer (NFD)"]
    nfd --> marques["Retirer les marques combinantes"]
    marques --> casse["Mettre en minuscules, Locale.ROOT"]
    casse --> sortie(["Texte normalisé"])
    sortie --> tous{"Chaque terme est une sous-chaîne du corpus ?"}
    tous -->|"oui"| ok(["Correspond"])
    tous -->|"non"| ko(["Ne correspond pas"])
```

L'ordre décomposer puis minuscules est celui de `StableKey` ; il est à confirmer par le test de parité.

### Quelle relation la lecture suit-elle ?

Type : erDiagram (entité-relation) · Portée : existant · Exigences : `requirement-page-reads` › Le corpus de recherche d'une exigence inclut ses scénarios

```mermaid
erDiagram
    REQUIREMENT_VERSIONS ||--o{ SNAPSHOT_SCENARIOS : "référencée par"
    REQUIREMENT_VERSIONS {
        text snapshot_id
        text requirement_key
        text title
        text statement
    }
    SNAPSHOT_SCENARIOS {
        text snapshot_id PK
        text scenario_id PK
        text requirement_id "facultatif"
        text title
        text action
        text expected_outcome
    }
```

Aucune colonne n'est ajoutée. La colonne de `requirement_versions` qui porte l'identifiant référencé par
`requirement_id` est à relever dans les migrations avant d'écrire la jointure.

## Décisions

### D1 : les scénarios entrent dans le corpus, toujours
- **Nature** : [PROPOSITION]
- **Exigences servies** : Le corpus de recherche d'une exigence inclut ses scénarios
- **Choix** : pas d'option ; une recherche lit titre, énoncé, clé et scénarios.
- **Alternatives écartées** : un paramètre `--in scenarios` (trois surfaces, manifeste et OpenAPI à faire bouger pour un
  réglage que personne ne voudra désactiver) ; un outil de recherche de scénarios distinct (un outil MCP de plus).
- **Compromis** : plus de résultats pour un terme courant ; l'ordre reste celui de l'identité, sans pertinence.
- **ADR** : ADR-0192.

### D2 : corpus calculé à la lecture, sans migration
- **Nature** : [PROPOSITION], sous réserve de la mesure
- **Exigences servies** : Le corpus de recherche d'une exigence inclut ses scénarios
- **Choix** : jointure à la lecture et fonction SQL existante élargie. Cherché avant : l'index plein texte FTS5 de SQLite (index à
  maintenir à chaque publication, parité à réécrire pour `store-memory`, tokenisation propre à SQLite alors que la
  définition est dans l'application ; sa disponibilité dans le pilote épinglé n'a pas été vérifiée).
- **Alternatives écartées** : colonne de corpus matérialisée à la publication (migration, version produit, guide
  UPGRADE) ; FTS5 (ci-dessus).
- **Compromis** : coût de lecture ; repli prévu en question ouverte.
- **ADR** : ADR-0192, point 8.

### D3 : le repli des diacritiques vit dans `RequirementPageCriteria#normalize`
- **Nature** : [DÉCISION]
- **Exigences servies** : Un terme correspond sans tenir compte des signes diacritiques
- **Choix** : un seul endroit, déjà appelé par `RequirementSearchQuery` pour les termes et par les deux stores pour le
  corpus ; `java.text.Normalizer` du JDK, déjà employé par `StableKey`.
- **Alternatives écartées** : repli côté SQLite (ASCII seulement, c'est ce que l'exigence existante écarte) ; dépendance
  ICU (absente, non justifiée).
- **Compromis** : deux termes distincts par un accent deviennent un seul terme ; c'est l'effet voulu.
- **ADR** : ADR-0192.

### D4 : le scénario « A percent sign is a percent sign » parle du corpus
- **Nature** : [DÉCISION]
- **Exigences servies** : Moving the page SHALL NOT change what a paged read returns
- **Choix** : MODIFIED du bloc entier, une seule ligne changée (« whose key, title or statement contain » devient
  « whose search corpus contains »). Sans cela, l'exigence ajoutée la contredirait sans qu'aucune validation le voie.
- **Alternatives écartées** : laisser le texte (contradiction silencieuse entre deux exigences).
- **Compromis** : une exigence écrite en anglais est modifiée en anglais ; elle garde sa langue et son titre.
- **ADR** : ADR-0192.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La description publique dit « lexical search » sans dire sur quoi | `MorpheusMcpToolCatalog`, `find_requirements` | `RequirementPageCriteria` | préciser la description dans ce changement |
| Les préconditions (GIVEN) sont stockées à part des scénarios | `snapshot_scenario_preconditions` | `snapshot_scenarios` | hors périmètre, cité en exclusion |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Le corpus … inclut ses scénarios | les quatre scénarios | test de contrat de store exécuté sur mémoire et SQLite (même nature que le test de parité existant de la capacité) | à écrire |
| Un terme correspond sans … diacritiques | les trois scénarios | tests de `RequirementPageCriteria` et de `RequirementSearchQuery` ; parité des stores | à écrire |
| Moving the page SHALL NOT change … | A percent sign is a percent sign | test existant, à étendre d'un scénario portant `%` | existant, à compléter |
| budget de la page profonde | The last page is measured | validateur M19 | existant, à rejouer |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/requirement-page-reads.md` ; `docs/developer/QUERY_PLATFORM.md` ; `docs/user/CLI.md` ;
description OpenAPI du paramètre `query`.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Coût : tenir le budget M19 est une condition de livraison. S'il est dépassé, réduire le coût de lecture ; ni budget
  relevé, ni migration dans ce changement. À défaut, le changement est rendu bloqué, mesures à l'appui.
- Champ d'application : le filtre `contains` du DSL de requête reste inchangé.
