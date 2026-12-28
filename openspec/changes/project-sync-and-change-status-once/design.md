# Conception : écrire une seule fois la fraîcheur et l'état d'un changement

**Profil :** complet — des projections passent de deux adaptateurs à l'application et deux gates s'étendent, sans changement de réponse.

## Contexte

| Projection | HTTP | MCP |
|---|---|---|
| Fraîcheur (`SyncFreshness`) | `MorpheusProjectSyncApiService#syncStatus` | `MorpheusSyncStatusMcpTools#syncStatus` |
| État d'un changement | `MorpheusDiagnosticsApiService#changeStatus` | `MorpheusChangeMcpTools#changeStatus` |
| Conditions bloquantes | `MorpheusDiagnosticsApiService#blockingConditions` | `MorpheusChangeMcpTools#blockingConditions` |
| Faits de cycle de vie, constat | méthodes privées de `MorpheusDiagnosticsApiService` | `McpContentPayloads#lifecycleFacts`, `McpContentPayloads#finding` |
| Assemblage de la complétude | `MorpheusDiagnosticsApiService#completeness` | `MorpheusChangeMcpTools#completeness` |

- [EXISTANT VÉRIFIÉ] Les deux assemblages évaluent tous les changements du snapshot puis en gardent un.
  `ChangeCompletenessService#assessChange` évalue un seul changement, avec le même résultat selon son contrat.
- [EXISTANT VÉRIFIÉ] `com.morpheus.application.payload` ne peut dépendre ni de `sync` ni de `quality`.
- [EXISTANT VÉRIFIÉ] `ProjectSynchronizationPublicView` donne le précédent : la vue publique d'un résultat vit à côté de son type.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `public-payload-convergence` | Un résultat de l'application montré par deux transports a une seule projection | §Composants, D1, D3 |
| `public-payload-convergence` | L'état d'un changement et son snapshot viennent d'une seule lecture | §Traitements, D2 |

## Composants et frontières

- `SyncFreshnessPublicView` (à créer), dans `com.morpheus.application.sync` : `of(ProjectSpecificationId, SyncFreshness)`.
- `ChangeCompletenessPublicView` (à créer), dans `com.morpheus.application.quality` : `status(ActiveChangeCompleteness)` et
  `blockingConditions(ActiveChangeCompleteness)`.
- `ChangeCompletenessService#assessActiveChange(ProjectSpecificationId, ChangeId)` (à créer) rend un
  `ActiveChangeCompleteness` (à créer) : l'identifiant du snapshot et la complétude.
- Les méthodes recopiées des deux adaptateurs disparaissent ; chacun garde la lecture de ses arguments et son enveloppe.

Cherché avant de créer : `PublicPayloads` (frontière du paquet), `CompactQualityReportService` (projette un rapport de projet,
avec d'autres clés), `ChangeLifecycleQualityService` (exige un état de cycle de vie dérivé ou explicite).

## Modèle de domaine et invariants

`ActiveChangeCompleteness` lie une complétude au snapshot qui l'a produite. Les vues sont des fonctions pures. Valeurs absentes :
`unknown` pour la fraîcheur, `none` pour la raison de reconstruction, chaîne vide pour la confiance d'un constat.

## Traitements et interactions

`assessActiveChange` lit le snapshot `ACTIVE`, puis son contenu non archivé, puis évalue le seul changement demandé par
`assessChange`. Projet absent, snapshot absent et changement absent suivent `named-entity-resolution`.

## États et transitions

Sans objet : `lifecycleState` reste `UNAVAILABLE`, l'état n'est pas déduit.

## Contrats d'interface

Trois routes et trois outils, réponses identiques à l'octet. Aucun document ne change.

## Persistance et intégrité

Sans objet : lecture seule.

## Transactions, concurrence et idempotence

L'identifiant et les constats viennent de la même métadonnée. Un snapshot remplacé pendant le calcul reste lisible : il est immuable.

## Sécurité et isolation

Sans objet : aucune donnée nouvelle n'est montrée.

## Gestion des erreurs et reprise

Inchangée après `answer-an-absent-project-or-change-the-same-way-everywhere`.

## Observabilité

Sans objet : aucun événement ni compteur.

## Performance et stratégie de mesure

La lecture d'un changement n'évalue plus les autres. Le gain n'est pas chiffré ; aucun budget n'est posé.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer. Retour arrière : revenir au code précédent.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui écrit la forme publique, avant et après ? | HTTP, MCP, Ingestion et publication, Requêtes et analyse | `public-payload-convergence` › Un résultat de l'application montré par deux transports a une seule projection | `docs/developer/specifications/public-payload-convergence.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | D'où vient le snapshot nommé par la réponse ? | Surface, Requêtes et analyse, Persistance | `public-payload-convergence` › L'état d'un changement et son snapshot viennent d'une seule lecture | `docs/developer/specifications/public-payload-convergence.md` |
| Activité ou décision | flowchart (activité) | Non applicable : aucune règle de décision ne change | | | |
| Domaine et ports | classDiagram (UML) | Quels types portent la forme partagée ? | Ingestion et publication, Requêtes et analyse | `public-payload-convergence` › Un résultat de l'application montré par deux transports a une seule projection | `docs/developer/specifications/public-payload-convergence.md` |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : chaque vue dépend de son paquet et de `foundation`, arêtes existantes | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun acteur ni commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui écrit la forme publique, avant et après ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (traits pleins) et cible (pointillés) · Exigences : `public-payload-convergence` › Un résultat de l'application montré par deux transports a une seule projection

```mermaid
flowchart LR
    http["MorpheusProjectSyncApiService et MorpheusDiagnosticsApiService"]
    mcp["MorpheusSyncStatusMcpTools et MorpheusChangeMcpTools"]
    copyH["clés écrites dans morpheus-api"]
    copyM["clés écrites dans morpheus-mcp"]
    subgraph app["morpheus-application"]
        fresh["sync.SyncFreshnessPublicView (à créer)"]
        comp["quality.ChangeCompletenessPublicView (à créer)"]
    end
    gate["SharedDomainProjectionArchitectureTest et PublicPayloadConvergenceTest"]
    http --> copyH
    mcp --> copyM
    http -.-> fresh
    http -.-> comp
    mcp -.-> fresh
    mcp -.-> comp
    gate -.->|"compare les réponses, refuse une copie"| app
```

Les deux nœuds « clés écrites » disparaissent.

### D'où vient le snapshot nommé par la réponse ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `public-payload-convergence` › L'état d'un changement et son snapshot viennent d'une seule lecture

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Client HTTP ou agent
    participant Surface as MorpheusDiagnosticsApiService ou MorpheusChangeMcpTools
    participant Service as ChangeCompletenessService
    participant Store as SpecificationKnowledgeStore et SnapshotBusinessContentStore
    participant Vue as ChangeCompletenessPublicView
    Appelant->>Surface: état du changement C du projet P
    Surface->>Service: assessActiveChange(P, C)
    Service->>Store: activeSnapshot(P)
    alt projet, snapshot ou changement absent
        Service-->>Surface: refus nommé
        Surface-->>Appelant: réponse de named-entity-resolution
    else C présent dans S1
        Service->>Store: findUnarchivedContent(S1)
        Service-->>Surface: ActiveChangeCompleteness(S1, complétude)
        Surface->>Vue: status ou blockingConditions
        Vue-->>Surface: clés et valeurs
        Surface-->>Appelant: réponse sur S1
    end
```

Une publication de S2 après la première lecture du store ne change ni l'identifiant ni les constats.

### Quels types portent la forme partagée ?

Type : classDiagram (UML, classes) · Portée : cible · Exigences : `public-payload-convergence` › Un résultat de l'application montré par deux transports a une seule projection

```mermaid
classDiagram
    class ChangeCompletenessService {
        +assessActiveChange(ProjectSpecificationId, ChangeId) ActiveChangeCompleteness
    }
    class ActiveChangeCompleteness {
        <<record, à créer>>
        +snapshotId KnowledgeSnapshotId
        +assessment ChangeCompletenessAssessment
    }
    class ChangeCompletenessPublicView {
        <<à créer>>
        +status(ActiveChangeCompleteness) Map
        +blockingConditions(ActiveChangeCompleteness) Map
    }
    class SyncFreshness {
        <<record, existant>>
    }
    class SyncFreshnessPublicView {
        <<à créer>>
        +of(ProjectSpecificationId, SyncFreshness) Map
    }
    ChangeCompletenessService ..> ActiveChangeCompleteness : rend
    ChangeCompletenessPublicView ..> ActiveChangeCompleteness : projette
    SyncFreshnessPublicView ..> SyncFreshness : projette
```

## Décisions

### D1 : une vue à côté de son type
- **Nature** : [PROPOSITION]
- **Exigences servies** : `public-payload-convergence` › Un résultat de l'application montré par deux transports a une seule projection
- **Choix** : une classe `…PublicView` dans `sync` et une dans `quality`.
- **Alternatives écartées** : `PublicPayloads` (il faudrait ouvrir `payload` à `sync` et `quality`, contre une règle existante, avec
  un risque de cycle) ; sérialiser le record tel quel (les réponses changeraient).
- **Compromis** : la forme publique n'est plus dans un seul paquet ; la liste des gates dit où elle est.
- **ADR** : non concerné.

### D2 : l'application assemble la complétude d'un changement
- **Nature** : [PROPOSITION]
- **Exigences servies** : `public-payload-convergence` › L'état d'un changement et son snapshot viennent d'une seule lecture
- **Choix** : `assessActiveChange`, fondée sur `assessChange`.
- **Alternatives écartées** : `assessActive` suivi d'un filtre dans l'application (évalue tout le projet pour une réponse).
- **Compromis** : une méthode publique de plus sur le service.
- **ADR** : non concerné.

### D3 : étendre les deux gates existants
- **Nature** : [PROPOSITION]
- **Exigences servies** : `public-payload-convergence` › Un résultat de l'application montré par deux transports a une seule projection
- **Choix** : une seconde liste, `SHARED_RESULTS` (à créer), dans `SharedDomainProjectionArchitectureTest`, lue aussi par
  `PublicPayloadConvergenceTest`. La règle reste ArchUnit : signature compilée d'une méthode d'adaptateur.
- **Alternatives écartées** : ajouter ces types à `SHARED_TYPES`, dont un test exige la projection dans `PublicPayloads`.
- **Compromis** : la règle reconnaît une projection à son unique paramètre ; une copie écrite en ligne dans un gestionnaire n'est vue
  que par la comparaison des réponses.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `snapshotId` est relu après le calcul : une publication concurrente peut nommer un autre snapshot que celui des constats, ce que l'audit ne relève pas | `MorpheusDiagnosticsApiService#changeStatus` | `MorpheusChangeMcpTools#activeSnapshotId` | D2 |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un résultat de l'application montré par deux transports a une seule projection | Fraîcheur sur deux transports | `PublicPayloadConvergenceTest` | à écrire |
| idem | Un adaptateur projette lui-même un résultat partagé | `SharedDomainProjectionArchitectureTest`, violation plantée | à écrire |
| idem | Un résultat partagé que personne ne compare | `PublicPayloadConvergenceTest` | à écrire |
| idem | Les réponses ne changent pas | `McpToolTranscriptTest`, `MorpheusApiContractTest`, `PublicHttpRouteConvergenceTest` | existant |
| L'état d'un changement et son snapshot viennent d'une seule lecture | Publication pendant la lecture | `ActiveChangeCompletenessTest` (`morpheus-application`) | à écrire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/public-payload-convergence.md` : exigences, trois vues, traçabilité.

## Questions ouvertes

Aucune.
