# Conception : ordonner les résultats d'une recherche d'exigences par pertinence

**Profil :** complet — l'ordre d'une lecture publique change sur trois surfaces et deux stores.

## Contexte

- [EXISTANT VÉRIFIÉ] `RequirementPageOrder` : `REQUIREMENT_ID` et `ENTITY_IDENTITY`, chacun complété par l'identifiant de
  version pour rester total.
- [EXISTANT VÉRIFIÉ] `SqliteVersionedRequirementStore` traduit l'ordre en une colonne de tri (`requirement_order_key`,
  `identity_order_key`) et filtre par la fonction SQL `morpheus_requirement_matches`, qui rend 0 ou 1.
- [EXISTANT VÉRIFIÉ] `RequirementPageCriteria#corpusHoldsEveryTerm` est la définition unique d'une correspondance.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `requirement-page-reads` | Une recherche avec termes ordonne ses résultats par rang de pertinence | D1, D2, D3 |

## Composants et frontières

`RequirementPageCriteria` gagne la définition du rang, à côté de celle de la correspondance ; `RequirementPageOrder` gagne
une valeur ; `RequirementQueryService` la demande quand la requête porte des termes ; chaque store l'applique. Frontière :
`requirement-page-reads` › Every shipped store SHALL answer a requirement page identically.

## Modèle de domaine et invariants

Sans objet pour le domaine. Invariant : le rang est une fonction du texte et des termes seuls.

## Traitements et interactions

Voir la vue d'activité.

## États et transitions

Sans objet.

## Contrats d'interface

Aucun paramètre. Descriptions de `find_requirements` et du paramètre `query` : « ordered by where the terms are found ».

## Persistance et intégrité

Aucun schéma. La fonction SQL rend le rang (0 pour une non-correspondance) au lieu d'un booléen ; le tri porte sur ce
rang puis sur la colonne d'ordre existante.

## Transactions, concurrence et idempotence

Lecture seule ; total et page lus dans le même état, comme aujourd'hui.

## Sécurité et isolation

Inchangé : valeurs liées, aucun joker.

## Gestion des erreurs et reprise

Inchangé.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Le tri par rang interdit de s'arrêter à la première page pleine dans l'ordre de l'index. Stratégie : rejouer le budget M19
de la page profonde et celui de la première page, avant et après ; consigner. Aucun seuil modifié. En cas de dépassement :
question ouverte de la proposition.

## Compatibilité, migration et retour arrière

Aucune donnée. L'ordre des résultats d'une recherche change ; les lectures sans terme ne changent pas.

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
        criteria["RequirementPageCriteria : correspondance, rang (cible)"]
        order["RequirementPageOrder : valeur de pertinence (cible)"]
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
    memory -.->|"appelle la définition du rang"| criteria
```

### Comment le rang d'une exigence est-il décidé ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `requirement-page-reads` › Une recherche avec termes ordonne ses résultats par rang de pertinence

```mermaid
flowchart TD
    d(["Exigence et termes normalisés"]) --> c{"Chaque terme dans le corpus ?"}
    c -->|"non"| zero["Pas de correspondance"]
    c -->|"oui"| t{"Chaque terme dans le titre ou la clé ?"}
    t -->|"oui"| r1["Rang 1"]
    t -->|"non"| s{"Chaque terme dans titre, clé ou énoncé ?"}
    s -->|"oui"| r2["Rang 2"]
    s -->|"non"| r3["Rang 3"]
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
- **Choix** : `RequirementPageCriteria`, appelé par la fonction SQL et par le store mémoire.
- **Alternatives écartées** : expression SQL `CASE` (seconde définition, à garder en phase avec la normalisation Java).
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
| Une recherche avec termes … | les quatre | tests de `RequirementPageCriteria` ; test de contrat exécuté sur les deux stores | à écrire |
| The cost of a deep page … | The last page is measured | validateur M19 | existant, à rejouer |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/requirement-page-reads.md` ; `docs/developer/QUERY_PLATFORM.md` ; `docs/user/CLI.md` ;
notes de version.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Coût : tenir les budgets M19 de la recherche est une condition de livraison ; un dépassement se corrige dans la lecture,
  jamais en relevant le budget.
