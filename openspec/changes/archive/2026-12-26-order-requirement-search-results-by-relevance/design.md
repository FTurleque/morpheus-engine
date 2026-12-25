# Conception : ordonner les résultats d'une recherche d'exigences par pertinence

**Profil :** complet — l'ordre d'une lecture publique change sur trois surfaces et deux stores.

## Contexte

- [EXISTANT VÉRIFIÉ] `RequirementPageOrder` : `REQUIREMENT_ID` et `ENTITY_IDENTITY`, chacun complété par l'identifiant de
  version pour rester total.
- [EXISTANT VÉRIFIÉ] `SqliteVersionedRequirementStore#pageSql` traduit l'ordre en une colonne de tri
  (`requirement_order_key`, `identity_order_key`). Une recherche décide chaque ligne une fois, dans la table commune
  `matches`, par la fonction SQL `morpheus_requirement_matches` à cinq paramètres (clé, titre, énoncé, textes des scénarios,
  termes), qui rend 0 ou 1 ; le total et la page lisent cette évaluation, et la page parcourt l'index de son ordre.
- [EXISTANT VÉRIFIÉ] `RequirementPageCriteria#corpus` réunit la clé, le titre, l'énoncé et les textes des scénarios ;
  `#corpusHoldsEveryTerm` est la définition unique d'une correspondance. Casse et accents sont repliés par
  `DiacriticFolding`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `requirement-page-reads` | Une recherche avec termes ordonne ses résultats par rang de pertinence | D1, D2, D3 |

## Composants et frontières

`RequirementPageCriteria#rank` devient la seule définition d'une correspondance et de son rang, `NO_MATCH` compris : elle
remplace `#matches`, `#corpus` et `#corpusHoldsEveryTerm`, qu'une seconde définition obligerait à garder en phase.
`RequirementPageOrder` gagne `RELEVANCE` (le rang, puis `REQUIREMENT_ID`) ; `RequirementQueryService` la demande quand la
requête porte des termes ; chaque store l'applique. `RequirementPage#select` coupe la page pour le store mémoire et pour le
défaut du port, qui partageaient déjà le même texte. Frontière :
`requirement-page-reads` › Every shipped store SHALL answer a requirement page identically.

## Modèle de domaine et invariants

Sans objet pour le domaine. Invariants : le rang est une fonction du texte et des termes seuls ; sans terme, il est le même
pour toutes les exigences ; un terme n'a pas d'espace et les textes sont joints par une espace, donc il n'en chevauche
jamais deux.

## Traitements et interactions

Voir la vue d'activité.

## États et transitions

Sans objet.

## Contrats d'interface

Aucun paramètre. Descriptions de `find_requirements` et du paramètre `query` : « Results are ordered by where the terms are
found ».

## Persistance et intégrité

Aucun schéma. La fonction SQL, renommée `morpheus_requirement_rank`, rend le rang (0 pour une non-correspondance) au lieu
d'un booléen ; `matches` le porte avec les clés d'ordre. Par pertinence, le tri porte sur le rang puis sur ces clés, sans les
textes, et les versions de la page sont lues ensuite par leur clé primaire. Une recherche demandée dans un ordre d'identité
parcourt toujours l'index. L'énoncé d'une lecture sans terme est inchangé, et `RELEVANCE` y est `REQUIREMENT_ID`.

## Transactions, concurrence et idempotence

Lecture seule ; total et page lus dans le même état, comme aujourd'hui.

## Sécurité et isolation

Inchangé : valeurs liées, aucun joker.

## Gestion des erreurs et reprise

Inchangé.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Aucun index ne porte le rang, qui dépend des termes : le tri demande un arbre temporaire, borné aux correspondances du
snapshot et réduit au rang et aux clés d'ordre. `SqliteQueryPlanGuardTest` déclare cette exception pour ce seul énoncé, et
tient le nombre de tris de chaque ordre. En contrepartie, chaque partie du corpus est normalisée au plus une fois, et
seulement tant qu'un terme reste à trouver : une exigence de rang 1 ne normalise ni son énoncé ni ses scénarios. Stratégie :
rejouer le budget M19 de la première page et de la page profonde, avant et après ; y ajouter la dernière page d'un terme que
seuls les scénarios portent, le cas le plus cher (tout est lu, puis trié). Aucun seuil modifié ; un dépassement se corrige
dans la lecture.

## Compatibilité, migration et retour arrière

Aucune donnée. L'ordre des résultats d'une recherche change ; les lectures sans terme ne changent pas. Un client qui
pagine une recherche à cheval sur la mise à niveau reprend à `offset` 0. Aucune version n'est ouverte après 1.2.4 : cette
rupture est à reprendre dans les notes de la prochaine version, qui n'existent pas encore.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui définit le rang, et qui l'applique ? | Requêtes et analyse, Persistance | l'exigence ajoutée | page durable `requirement-page-reads.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : le parcours d'une recherche est celui de la page durable, inchangé ; seule la règle de rang est nouvelle | | | |
| Activité ou décision | flowchart (activité) | Comment le rang d'une exigence est-il décidé ? | Socle applicatif | l'exigence ajoutée | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : une valeur d'énumération | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Qui définit le rang, et qui l'applique ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `requirement-page-reads` › Une recherche avec termes ordonne ses résultats par rang de pertinence

```mermaid
flowchart TB
    subgraph app["Application"]
        service["RequirementQueryService"]
        criteria["RequirementPageCriteria.rank : correspondance et rang (cible)"]
        order["RequirementPageOrder.RELEVANCE (cible)"]
        select["RequirementPage.select (cible)"]
        port{{"port VersionedRequirementStore"}}
    end
    subgraph store["Persistance"]
        sqlite["SqliteVersionedRequirementStore"]
        memory["morpheus-store-memory"]
    end
    service --> port
    service -.->|"demande l'ordre de pertinence"| order
    sqlite -->|"implémente"| port
    memory -->|"implémente"| port
    sqlite -.->|"appelle la définition du rang"| criteria
    memory -.-> select
    select -.->|"appelle la définition du rang"| criteria
```

### Comment le rang d'une exigence est-il décidé ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `requirement-page-reads` › Une recherche avec termes ordonne ses résultats par rang de pertinence

```mermaid
flowchart TD
    d(["Exigence et termes normalisés"]) --> t{"Chaque terme dans le titre ou la clé ?"}
    t -->|"oui"| r1["Rang 1"]
    t -->|"non"| s{"Chaque terme restant dans l'énoncé ?"}
    s -->|"oui"| r2["Rang 2"]
    s -->|"non"| c{"Chaque terme restant dans les scénarios ?"}
    c -->|"oui"| r3["Rang 3"]
    c -->|"non"| zero["Pas de correspondance"]
```

## Décisions

### D1 : trois rangs lisibles, pas de score
- **Nature** : [PROPOSITION]
- **Exigences servies** : l'exigence ajoutée
- **Choix** : rang entier dérivé de l'emplacement des termes.
- **Alternatives écartées** : score par fréquence (non explicable à l'utilisateur, sensible à la longueur du texte) ; FTS5
  et son classement (index à maintenir, parité `store-memory` à réécrire).
- **Compromis** : classement grossier.
- **ADR** : ADR-0192, point 11.

### D2 : le rang est défini une fois, dans l'application
- **Nature** : [DÉCISION]
- **Exigences servies** : l'exigence ajoutée
- **Choix** : `RequirementPageCriteria#rank`, appelé par la fonction SQL et par `RequirementPage#select`.
- **Alternatives écartées** : expression SQL `CASE` (seconde définition, à garder en phase avec la normalisation Java) ;
  un rang calculé après la correspondance (le titre, la clé et l'énoncé normalisés plusieurs fois par ligne).
- **Compromis** : un appel de fonction Java par ligne candidate, comme aujourd'hui.
- **ADR** : ADR-0192, point 11.

### D3 : l'ordre par défaut d'une recherche change
- **Nature** : [DÉCISION]
- **Exigences servies** : l'exigence ajoutée
- **Choix** : pas de paramètre d'ordre ; une recherche avec termes est toujours classée.
- **Alternatives écartées** : paramètre `order` sur trois surfaces (manifeste et OpenAPI à faire bouger pour un réglage
  dont l'ancien choix n'a pas d'usage connu).
- **Compromis** : rupture d'ordre, notée.
- **ADR** : ADR-0192, point 11.

## Écarts constatés

Aucun écart constaté entre code, tests et specs sur ce point.

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une recherche avec termes … | les quatre | `RequirementPagePortTest` ; `RequirementSearchRelevanceContractTest` sur les deux stores ; `RequirementPagePersistenceParityTest` | écrit |
| The order of a requirement page … | The pages of a read partition its matches | `RequirementPagePersistenceParityTest`, sur les trois ordres | étendu |
| The cost of a deep page … | The last page is measured | validateur M19, avec la dernière page d'un terme des scénarios | rejoué |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/requirement-page-reads.md` ; `docs/developer/QUERY_PLATFORM.md` ; `docs/user/CLI.md` ;
`docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md` (mesures). Les notes de la prochaine version attendent son ouverture.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Coût : tenir les budgets M19 de la recherche est une condition de livraison ; un dépassement se corrige dans la lecture,
  jamais en relevant le budget.
