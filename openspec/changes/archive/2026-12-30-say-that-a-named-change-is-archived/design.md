# Conception : dire qu'un changement désigné est archivé

**Profil :** complet — un code de sortie et deux statuts HTTP changent.

## Contexte

| Lecture | Changement archivé, aujourd'hui | Cible |
|---|---|---|
| `constraints evaluate` | 0, page vide | 4, « archived » |
| `get_change_status`, `get_blocking_conditions` | erreur « change not found » | erreur « archived » |
| `GET …/status`, `GET …/blocking-conditions` | 404 | 409, « archived » |
| `changes get`, `constraints list`, `change-context` | rendu | inchangé |
| `lifecycle apply`, `transition-check`, `change-orchestration state` | introuvable | inchangé |

- [EXISTANT VÉRIFIÉ] `docs/user/CLI.md` §9 énumère les commandes qui excluent l'archive et omet `constraints evaluate`.
- [EXISTANT VÉRIFIÉ] `MorpheusMcpToolCatalog` décrit les deux outils sans parler de l'archive.
- [EXISTANT VÉRIFIÉ] Un changement archivé reçoit une identité nouvelle (page durable `historical-change-reading`).

### Articulation avec les changes voisins

| Rangement lu | Qui définit la réponse |
|---|---|
| lecture de `NamedChangeStanding` par `NamedChangeStanding#of`, qui interroge `SnapshotBusinessContentStore#standingOf` si besoin | `answer-unknown-when-a-guarded-change-is-absent-or-archived` |
| `ABSENT` : introuvable | `answer-an-absent-project-or-change-the-same-way-everywhere` |
| `ARCHIVED` : refus d'état | ce change |
| `UNARCHIVED` : lecture | inchangé |

Une seule lecture décide des trois cas : aucun contrôle d'existence n'est fait avant elle.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `historical-change-reading` | Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé | §Traitements, D1, D2, D3 |

## Composants et frontières

- **Socle applicatif**, paquet `com.morpheus.application.store` : `ArchivedChangeException` (à créer) étend
  `KnowledgeStoreException` ; `NamedChangeStanding#requireUnarchived(ChangeId, int archivedChangesLeftOut)` (à créer) traduit `ARCHIVED` et `ABSENT` en
  refus ; le décompte, lu avec le contenu, complète le refus d'un changement absent.
- **Requêtes et analyse** : `ChangeCompletenessService#assessActiveChange` l'appelle sur le rangement que rend
  `NamedChangeStanding#of`. HTTP et MCP en héritent sans code propre. `absent()`, que `ChangeLifecycleQualityService` emploie, ne
  change pas : la transition et l'orchestration restent « introuvable ».
- **CLI** : `MorpheusConstraintSemanticsCli` l'appelle sur le `change()` de `ChangeConstraintEvaluations`.

Cherché avant de créer : `EntityStateException` (enfant d'`IllegalArgumentException`, rendue 400 par HTTP), `KnowledgeStoreException`
(bonne famille, mais type trop large pour un test qui distingue ce refus).

## Modèle de domaine et invariants

`requireUnarchived` ne fait rien pour `UNARCHIVED`, lève `ArchivedChangeException` pour `ARCHIVED` et l'exception d'entité introuvable
pour `ABSENT`, avec le décompte des changements archivés laissés de côté. Message : `change is archived: <id>; only changes in progress are assessed`.

## Traitements et interactions

`findUnarchivedContent` d'abord, puis `NamedChangeStanding#of` et `requireUnarchived`. Le changement trouvé dans ce contenu est évalué
sans lecture de plus ; sinon `of` appelle `standingOf` sur le même snapshot.
`ConstraintEvaluationQueryService` ne lève toujours pas : les gardes de politique lisent le même résultat et rendent `UNKNOWN`.

## États et transitions

Sans objet : le rangement est lu dans un snapshot immuable, sans transition.

## Contrats d'interface

Codes et statuts : voir le contexte. La description d'un outil change, son nom et son schéma non. Les empreintes de catalogue
éventuelles des tests MCP suivent la description.

## Persistance et intégrité

Sans objet : lecture seule de `snapshot_changes.archived_in_source`, existante.

## Transactions, concurrence et idempotence

`standingOf` reçoit l'identifiant du snapshot déjà lu : une publication concurrente ne mélange pas deux snapshots.

## Sécurité et isolation

Sans objet : le rangement est déjà rendu par `GET …/changes/{changeId}` au même rôle.

## Gestion des erreurs et reprise

`KnowledgeStoreException` est classée 4, 409 et refus d'outil par le code existant. L'appelant lit l'historique par `changes get` ou
`list_changes`.

## Observabilité

Sans objet : un refus prévu n'est pas compté comme erreur interne.

## Performance et stratégie de mesure

Une lecture ponctuelle de plus, seulement quand le changement n'est pas dans le contenu en cours.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer. Un script qui lisait une page vide lit 4. Retour arrière : revenir au code précédent.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui traduit le rangement en réponse ? | CLI, HTTP, MCP, Requêtes et analyse, Socle applicatif | `historical-change-reading` › Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé | `docs/developer/specifications/historical-change-reading.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que reçoit l'appelant selon le rangement ? | Surface, Requêtes et analyse, Persistance | la même | `docs/developer/specifications/historical-change-reading.md` |
| Activité ou décision | flowchart (activité) | Non applicable : la décision à trois issues est l'`alt` de la séquence | | | |
| Domaine et ports | classDiagram (UML) | Quel refus naît de quel rangement ? | Socle applicatif | la même | `docs/developer/specifications/historical-change-reading.md` |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : les appelants dépendent déjà de `application.store` | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun acteur ni commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui traduit le rangement en réponse ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (traits pleins) et cible (pointillés) · Exigences : `historical-change-reading` › Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé

```mermaid
flowchart LR
    cli["MorpheusConstraintSemanticsCli"]
    http["MorpheusDiagnosticsApiService"]
    mcp["MorpheusChangeMcpTools"]
    cons["ConstraintEvaluationQueryService"]
    comp["ChangeCompletenessService"]
    rang["NamedChangeStanding.requireUnarchived (à créer)"]
    port{{"port SnapshotBusinessContentStore"}}
    cli --> cons
    http --> comp
    mcp --> comp
    cons --> port
    comp --> port
    cons -.->|"rangement joint à la page"| cli
    cli -.-> rang
    comp -.-> rang
    comp -.->|"standingOf, si non trouvé"| port
```

HTTP et MCP n'ont aucune décision à prendre : le service refuse pour eux.

### Que reçoit l'appelant selon le rangement ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `historical-change-reading` › Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Script, client HTTP ou agent
    participant Surface as MorpheusConstraintSemanticsCli, MorpheusDiagnosticsApiService ou MorpheusChangeMcpTools
    participant Lecture as ConstraintEvaluationQueryService ou ChangeCompletenessService
    participant Store as SnapshotBusinessContentStore
    Appelant->>Surface: contraintes, état ou blocages du changement C
    Surface->>Lecture: lire C dans le snapshot ACTIVE S
    Lecture->>Store: findUnarchivedContent(S)
    alt C présent
        Lecture-->>Surface: résultat, page vide permise
        Surface-->>Appelant: succès
    else C non trouvé
        Lecture->>Store: standingOf(S, C)
        alt ARCHIVED
            Store-->>Lecture: ARCHIVED
            Note over Surface,Lecture: requireUnarchived lève ArchivedChangeException
            Surface-->>Appelant: 4, 409 ou erreur d'outil, change is archived
        else ABSENT
            Store-->>Lecture: ABSENT
            Note over Surface,Lecture: requireUnarchived lève l'exception d'entité introuvable
            Surface-->>Appelant: 3, 404 ou erreur d'outil, change not found
        end
    end
```

### Quel refus naît de quel rangement ?

Type : classDiagram (UML, classes) · Portée : cible · Exigences : `historical-change-reading` › Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé

```mermaid
classDiagram
    class NamedChangeStanding {
        <<enumeration, existante>>
        UNARCHIVED
        ARCHIVED
        ABSENT
        +requireUnarchived(ChangeId, int archivedChangesLeftOut) void
    }
    class ArchivedChangeException {
        <<à créer>>
    }
    class ProjectEntityNotFoundException {
        existant, introuvable
    }
    class KnowledgeStoreException {
        existant, refus d'état
    }
    KnowledgeStoreException <|-- ArchivedChangeException
    NamedChangeStanding ..> ArchivedChangeException : ARCHIVED
    NamedChangeStanding ..> ProjectEntityNotFoundException : ABSENT
```

## Décisions

### D1 : un refus d'état, pas une réponse vide annotée
- **Nature** : [PROPOSITION]
- **Exigences servies** : `historical-change-reading` › Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé
- **Choix** : 4, 409 et erreur d'outil. Le changement existe : ce n'est pas 3 ; rien n'est évalué : ce n'est pas 0.
- **Alternatives écartées** : un champ `archived` dans une page vide (un script qui ne le lit pas conclut encore à l'absence de
  contrainte) ; évaluer l'archive (contraire à l'exclusion voulue) ; garder 404 avec un autre texte (le client ne distingue pas les
  deux cas par le code).
- **Compromis** : rupture pour un client qui traite 404.
- **ADR** : non concerné.

### D2 : une exception de la famille du store
- **Nature** : [PROPOSITION]
- **Exigences servies** : la même
- **Choix** : étendre `KnowledgeStoreException`, comme l'absence de snapshot `ACTIVE`. `McpCatalogTool#answer`, commun aux lectures,
  l'attrape déjà.
- **Alternatives écartées** : `IllegalStateException` (`McpCatalogTool` ne l'attrape pas, conformément à ADR-0102 : l'élargir
  masquerait des défauts de code).
- **Compromis** : la famille mêle panne du store et refus d'état, déjà aujourd'hui.
- **ADR** : non concerné.

### D3 : la traduction est portée par l'énumération
- **Nature** : [PROPOSITION]
- **Exigences servies** : la même
- **Choix** : `requireUnarchived` sur `NamedChangeStanding`, employé par les deux lecteurs qui refusent.
- **Alternatives écartées** : un `switch` par lecteur (deux messages à garder égaux) ; faire lever `standingOf` (les gardes de
  politique ont besoin de la valeur).
- **Compromis** : une énumération qui lève des exceptions de son paquet.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| L'audit ne cite que MCP pour l'état et les conditions bloquantes ; les deux routes HTTP ont le même défaut | AUD-ARC-37 | `MorpheusDiagnosticsApiService#completeness` | inclus |
| L'état d'orchestration et la transition disent aussi « introuvable » pour un changement archivé | `ChangeOrchestrationStateService` | exigence en vigueur « Transition sur un historique » | conservé : l'exigence le demande |
| L'identifiant d'avant l'archivage est introuvable, sans que rien ne dise que le changement a été archivé sous une autre identité | page `historical-change-reading` | règle proposée | documenté dans `CLI.md` §9 |
| Une requête DSL, une vue enregistrée ou un export filtré par `changeId` rend une page vide pour un changement archivé, sans le dire | `QueryExecutionService#projectRows` | exigence de ce change | exclu : `changeId` y est une condition sur les lignes ; consigné dans les écarts de `historical-change-reading.md` |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé | Évaluation des contraintes d'un changement archivé | `ArchivedChangeRefusalCliTest` (`morpheus-cli`) | écrite |
| idem | État et conditions bloquantes par MCP | transcriptions de `McpToolTranscriptTest` | écrite |
| idem | État et conditions bloquantes par HTTP | `ArchivedChangeRefusalHttpTest` (`morpheus-api`) | écrite |
| idem | Changement absent | les trois preuves ci-dessus | écrite |
| idem | Changement en cours sans contrainte | `ArchivedChangeRefusalCliTest` | écrite |
| idem | Orchestration et transition d'un changement archivé | les trois preuves ci-dessus ; `ArchivedChangesStayOutOfCurrentWorkTest` | écrite |
| idem | Descriptions des outils | `MorpheusMcpServerContractTest` | écrite |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/historical-change-reading.md` : exigence, trois vues, traçabilité.
- `docs/user/CLI.md` §9 (ajouter `constraints evaluate`, le code 4 et l'identité nouvelle) et §19 ; `docs/developer/API.md` ;
  `docs/developer/MCP.md` ; `docs/user/UPGRADE_1_2_6.md`.
- `named-entity-resolution.md` et `current-workspace-read.md` : ce qu'elles disent d'un changement archivé.
- `docs/developer/reference/openapi/morpheus-v1.yaml` : description des deux routes.

## Questions ouvertes

Aucune.
