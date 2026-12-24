# Conception : tenir ou corriger quatre exigences que le code ne respecte pas

**Profil :** complet : le refus d'une recherche et la décision d'un validateur changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `RequirementSearchQuery` porte la borne dans son constructeur. `MorpheusRequirementQueryApiService` et
  `MorpheusRequirementMcpTools` le construisaient dans le bloc qui a ouvert le runtime ; `MorpheusRequirementCli` avant.
- [EXISTANT VÉRIFIÉ] `McpCatalogTool.answer` ouvre le runtime, puis donne les arguments à l'outil.
- [EXISTANT VÉRIFIÉ] `validate-d2.*` porte le repli attendu ; `validate-r3.*` passe sa base à `git diff` sans la chercher.
- [EXISTANT VÉRIFIÉ] Une lecture distante prend un créneau de réponse avant d'être relayée, une écriture après sa réponse
  (`MorpheusRemoteProxyTransport`). Il y a autant de créneaux que de travailleurs : des lectures seules reçoivent
  `RESPONSE_BUDGET_EXHAUSTED` avant de manquer de travailleur ; l'attente vient des écritures, ou de lectures abandonnées à
  leur échéance.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `requirement-page-reads` | The number of terms of a requirement search SHALL be bounded | D1 |
| `single-integration-branch` | La base de comparaison par défaut d'un validateur DOIT être main | D2 |
| `local-admission-control` | The routes that need no database SHALL answer under saturation | D3 |
| `local-admission-control` | The local ceiling SHALL follow the database and not the setting of the facade | D3 |

## Composants et frontières

`com.morpheus.api` et `com.morpheus.mcp` seulement ; aucune dépendance nouvelle. Voir « Diagrammes ».

## Modèle de domaine et invariants

Sans objet : aucun type ne change ; la borne reste l'invariant de `RequirementSearchQuery`.

## Traitements et interactions

Voir les deux séquences de « Diagrammes ».

## États et transitions

Sans objet : aucun cycle de vie n'est touché.

## Contrats d'interface

Codes et messages inchangés (`400 BAD_REQUEST`, erreur d'outil). Seul l'ordre des refus change : la borne l'emporte sur un
projet inconnu.

## Persistance et intégrité

Sans objet : aucune écriture ni aucun schéma n'est touché.

## Transactions, concurrence et idempotence

Une recherche refusée n'ouvre pas de portée SQLite. Elle occupe un travailleur le temps d'un refus sans entrée-sortie.

## Sécurité et isolation

Sans objet : ni rôle, ni secret, ni divulgation ne change.

## Gestion des erreurs et reprise

`McpCatalogTool.answerOnceRead` rend le refus d'un argument par `McpToolFailure`, comme `answer`.

## Observabilité

Une recherche refusée n'augmente plus le compteur de connexions ouvertes.

## Performance et stratégie de mesure

Sans objet : aucun budget n'est visé ; le compte de connexions est asserté.

## Compatibilité, migration et retour arrière

Aucune donnée n'est concernée ; annuler le commit suffit.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quelles classes décident avant la base ? | API HTTP locale et distante, Serveur MCP, Requêtes et analyse, Persistance | `requirement-page-reads` › The number of terms of a requirement search SHALL be bounded | `requirement-page-reads.md`, vue de composants en vigueur inchangée ; l'ordre est dans sa séquence de refus |
| Séquence nominale et refus | sequenceDiagram (UML) | Quand une recherche est-elle refusée ? | idem | idem | `requirement-page-reads.md`, séquence de refus |
| Séquence de l'attente | sequenceDiagram (UML) | Que devient une requête relayée quand tous les travailleurs sont pris ? | API HTTP locale et distante | `local-admission-control` › The local ceiling SHALL follow the database and not the setting of the facade | `local-admission-control.md`, nouvelle vue |
| Activité ou décision | flowchart (activité) | Quelle base `validate-r3` compare-t-il ? | Gates et preuves | `single-integration-branch` › La base de comparaison par défaut d'un validateur DOIT être main | `single-integration-branch.md`, vue en vigueur, que `validate-r3` rejoint |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du domaine ni port ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun statut | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma touché | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, aucun outil, aucune route | | | |
| Déploiement | flowchart (déploiement) | Non applicable : mêmes processus et mêmes ports | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Quelles classes décident avant la base ?

Type : flowchart (vue de composants, adaptation UML) · Portée : cible · Exigences : `requirement-page-reads` › The number of
terms of a requirement search SHALL be bounded

```mermaid
flowchart LR
    subgraph http["API HTTP locale et distante"]
        S["MorpheusRequirementQueryApiService"]
    end
    subgraph mcp["Serveur MCP"]
        T["MorpheusRequirementMcpTools"]
        C["McpCatalogTool.answerOnceRead"]
    end
    subgraph requetes["Requêtes et analyse"]
        Q["RequirementSearchQuery<br/>MAX_TERMS"]
        R["RequirementQueryService"]
    end
    subgraph persistance["Persistance"]
        O["SqliteOperationRuntime"]
    end
    S -->|"1. construit"| Q
    C -->|"1. lit les arguments"| T
    T -->|"construit"| Q
    S -->|"2. ouvre"| O
    C -->|"2. ouvre"| O
    S --> R
    T --> R
```

La borne reste dans un seul type. Les deux transports la consultent avant leur runtime, comme la CLI.

### Quand une recherche est-elle refusée ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : idem

```mermaid
sequenceDiagram
    actor A as Appelant
    participant T as Transport HTTP ou MCP
    participant Q as RequirementSearchQuery
    participant O as Runtime de l'opération
    A->>T: recherche
    T->>Q: construire
    alt plus de MAX_TERMS termes distincts
        Q-->>T: refus qui nomme la borne
        T-->>A: 400 ou erreur d'outil, aucune connexion ouverte
    else nombre admis
        T->>O: ouvrir et lire la page
        O-->>T: page et total
        T-->>A: réponse
    end
```

### Que devient une requête relayée quand tous les travailleurs sont pris ?

Type : sequenceDiagram (UML, séquence) · Portée : existant · Exigences : `local-admission-control` › The local ceiling SHALL
follow the database and not the setting of the facade

```mermaid
sequenceDiagram
    actor C as Client distant
    participant F as MorpheusRemoteHttpServer
    participant L as DatabaseWorkOffloadingHttpServer
    participant D as DatabaseCallWorkers
    C->>F: requête
    F->>L: relais, une place de la façade prise
    L->>D: demande d'un travailleur
    alt un travailleur revient avant ADMISSION_WAIT
        D-->>L: gestionnaire exécuté
        L-->>F: réponse
        F-->>C: réponse
    else aucun à temps
        D-->>L: NO_WORKER_IN_TIME
        L-->>F: 429 LOCAL_SERVER_BUSY
        F-->>C: 429 LOCAL_SERVER_BUSY
    end
```

### Quelle base `validate-r3` compare-t-il ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `single-integration-branch` › La base de
comparaison par défaut d'un validateur DOIT être main

```mermaid
flowchart TD
    A["Base demandée,<br/>origin/main par défaut"] --> R{"Trouvée ?"}
    R -- "oui" --> D["R3 diff base : base demandée"]
    R -- "non" --> M{"main trouvée ?"}
    M -- "oui" --> E["R3 diff base : main"]
    M -- "non" --> X["Refus qui nomme les deux"]
```

## Décisions

### D1 : lire la recherche avant d'ouvrir le runtime
- **Nature** : [DÉCISION]
- **Exigences servies** : `requirement-page-reads` › The number of terms of a requirement search SHALL be bounded
- **Choix** : HTTP construit `RequirementSearchQuery` avant `ApiRuntime` ; MCP passe par `answerOnceRead`, qui lit les
  arguments puis ouvre.
- **Alternatives écartées** : lire deux fois les arguments MCP ; ouvrir le runtime à la demande, qui change sa propriété.
- **Compromis** : deux entrées dans le cadre MCP. Les autres outils gardent `answer`, aucune exigence ne leur demande l'ordre.
- **ADR** : non concerné.

### D2 : reprendre le repli de `validate-d2`
- **Nature** : [DÉCISION]
- **Exigences servies** : `single-integration-branch` › La base de comparaison par défaut d'un validateur DOIT être main
- **Choix** : même recherche, même forme de message. La base résolue est aussi celle transmise à `validate-m28`.
- **Alternatives écartées** : un helper partagé sous `scripts/lib/` : il toucherait huit validateurs pour en corriger un.
- **Compromis** : une copie de plus d'un bloc court.
- **ADR** : non concerné.

### D3 : la spec suit ADR-0159
- **Nature** : [DÉCISION] du mainteneur, 2026-12-24
- **Exigences servies** : les deux exigences de `local-admission-control`
- **Choix** : l'exigence contraire est retirée et remplacée ; celle des sondes est renommée.
- **Alternatives écartées** : baisser le plafond de la façade à celui des travailleurs, qui refuse des appels sans base ;
  élever les travailleurs, qui ramène la contention.
- **Compromis** : une sonde `readiness` peut être refusée sous saturation.
- **ADR** : ADR-0159, inchangé.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| la façade relaie le `429` sans `Retry-After` | `MorpheusRemoteProxyTransport.relay` | notes de version 1.2.1, « relaie ce refus tel quel » | consigné dans la page durable, hors périmètre |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| The number of terms of a requirement search SHALL be bounded | A search beyond the bound over HTTP | `MorpheusRequirementSearchBoundIntegrationTest#aSearchBeyondTheBoundOpensNoDatabaseConnectionAndOneAtTheBoundOpensOne` | écrit |
| idem | A search beyond the bound through the CLI and MCP | `CatalogueToolsAnswerTest#aRequirementSearchBeyondTheTermBoundIsRefusedByNameAndOneAtTheBoundIsNot` | complété |
| La base de comparaison par défaut d'un validateur DOIT être main | Aucune base n'existe | `test_validator_entry_refusals.py`, cas `R3Cases` | écrit |
| les deux exigences de `local-admission-control` | tous les scénarios nouveaux | `RemoteRequestWaitsForALocalWorkerTest#anAdmittedRemoteRequestWaitsForAWorkerThenIsServedOrRefusedByName` | écrit |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/` : `local-admission-control.md`, `requirement-page-reads.md`, `single-integration-branch.md`.

## Questions ouvertes

Aucune.
