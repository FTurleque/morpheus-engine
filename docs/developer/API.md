# API HTTP MORPHEUS

MORPHEUS expose une API JSON locale versionnée. Cette page documente la surface humaine du contrat ; le contrat machine complet reste [`reference/openapi/morpheus-v1.yaml`](reference/openapi/morpheus-v1.yaml).

```text
OpenAPI 3.1.0
API contract version 1.8.0
base /api/v1
server par défaut http://127.0.0.1:8765/api/v1
```

La version d’URL reste `/api/v1` : les évolutions sont additives et versionnées dans le document OpenAPI.

## 1. Démarrage

```bash
morpheus api
morpheus api --host 127.0.0.1 --port 8765
morpheus --db /path/to/morpheus.db api
```

La CLI, MCP et l’API utilisent les mêmes données lorsqu’ils reçoivent le même layout ou le même `--db`.

Vérification minimale :

```bash
curl http://127.0.0.1:8765/api/v1/health
curl http://127.0.0.1:8765/api/v1/readiness
```

Toute autre route exige l'en-tête `X-Morpheus-Local-Capability`, dont la valeur est écrite au démarrage dans le fichier `local-api-capability` du répertoire de données ; sans lui, la réponse est `401 LOCAL_CAPABILITY_REQUIRED` :

```bash
curl -H "X-Morpheus-Local-Capability: $(cat "$MORPHEUS_DATA_DIR/local-api-capability")" http://127.0.0.1:8765/api/v1/version
```

## 2. Position dans l’architecture

`morpheus-api` est un adapter sibling de CLI/MCP.

```mermaid
flowchart TB
    CLIENT[Client HTTP local] --> API[morpheus-api]
    API --> APP[morpheus-application]
    APP --> DOMAIN[morpheus-domain]
    APP --> PORTS[ports]
    PORTS --> SQL[morpheus-store-sqlite]
```

L’API ne dépend ni de `morpheus-cli`, ni de `morpheus-mcp`, ni des implémentations externes MINOS/NEXUS/JARVIS. Les providers ne fuient pas dans les contrats domaine/application.

## 3. Enveloppes JSON

Succès :

```json
{
  "apiVersion": "v1",
  "data": {}
}
```

Erreur transport/protocole :

```json
{
  "apiVersion": "v1",
  "error": {
    "code": "NOT_FOUND",
    "message": "...",
    "details": {}
  }
}
```

Réponses :

```text
encoding                 UTF-8
Cache-Control            no-store
X-Content-Type-Options   nosniff
```

Un client dépend de `apiVersion`, des champs documentés et des codes d’erreur, pas du texte libre du message.

## 4. Endpoints système

```text
GET /api/v1/
GET /api/v1/health
GET /api/v1/readiness
GET /api/v1/metrics
GET /api/v1/version
```

Le serveur local exige la capacité du processus (en-tête `X-Morpheus-Local-Capability`, valeur lue dans le fichier `local-api-capability` du répertoire de données) sur toute route sauf `health` et `readiness` : voir [`specifications/local-api-trust-boundary.md`](specifications/local-api-trust-boundary.md). `metrics` et `version` la demandent.

`health` prouve seulement la liveness. `readiness` sonde réellement SQLite et répond HTTP `503` avec `NOT_READY` si cette dépendance locale est indisponible. `metrics` expose uniquement des compteurs et agrégats de durée process-local, sans télémétrie réseau obligatoire.

## 5. Projets et synchronisation

```text
GET  /api/v1/projects
POST /api/v1/projects
GET  /api/v1/projects/{projectId}
POST /api/v1/projects/{projectId}/sync
GET  /api/v1/projects/{projectId}/sync-status
```

La synchronisation publie des snapshots. Un candidat ne devient `ACTIVE` qu’après validation et activation atomique.
La révision facultative du corps est attachée au snapshot publié. Cette route publie à chaque appel qu'elle accepte, donc le champ
`unattachedRevision` de son reçu, qui nomme une révision demandée mais non attachée, y vaut toujours `none`.

Elle refuse un projet dont l'`ACTIVE` est composé avec un autre provider que le sien : `409 STATE_CONFLICT`. Ne pas relancer : le
refus reste le même, et aucun champ de requête ne le lève
([`project-synchronization`, R6](specifications/project-synchronization.md#une-composition-nest-pas-remplacée-r6)).

```mermaid
sequenceDiagram
    actor Client
    participant API
    participant Provider
    participant App
    participant Store

    Client->>API: POST /projects/{id}/sync
    opt ACTIVE composé avec un autre provider
        API-->>Client: 409 STATE_CONFLICT, ne pas relancer
    end
    API->>Provider: lire workspace
    Provider-->>App: contenu normalisé
    App->>Store: BUILDING -> VALIDATING
    alt valide
        App->>Store: READY -> ACTIVE
        Store->>Store: ancien ACTIVE -> RETIRED
        App-->>API: nouveau snapshot
    else invalide
        App->>Store: FAILED
        Note over Store: ancien ACTIVE conservé
    end
```

`failure != partial ACTIVE exposure`.

## 6. Spécifications et requirements

```text
GET /api/v1/projects/{projectId}/specifications
GET /api/v1/projects/{projectId}/specifications/{specificationId}
GET /api/v1/projects/{projectId}/specifications/{specificationId}/context
GET /api/v1/projects/{projectId}/requirements
GET /api/v1/projects/{projectId}/requirements/{requirementId}
GET /api/v1/projects/{projectId}/requirements/{requirementId}/trace
GET /api/v1/projects/{projectId}/requirements/{requirementId}/history?offset=&limit=
```

`history` rend les écritures que l'archive déclare pour une exigence courante, et son changement d'origine quand
l'historique le prouve ([contrat](specifications/requirement-change-history.md)).

Contexte NEXUS live :

```text
POST /api/v1/projects/{projectId}/requirements/{requirementId}/augmented-context
```

## 7. Changements et artefacts

```text
GET /api/v1/projects/{projectId}/changes
GET /api/v1/projects/{projectId}/changes/{changeId}
GET /api/v1/projects/{projectId}/changes/{changeId}/constraints
GET /api/v1/projects/{projectId}/changes/{changeId}/acceptance-criteria
GET /api/v1/projects/{projectId}/changes/{changeId}/design-decisions
GET /api/v1/projects/{projectId}/changes/{changeId}/implementation-tasks
GET /api/v1/projects/{projectId}/changes/{changeId}/context
GET /api/v1/projects/{projectId}/changes/{changeId}/analysis?depth=
GET /api/v1/projects/{projectId}/changes/{changeId}/status
GET /api/v1/projects/{projectId}/changes/{changeId}/blocking-conditions
```

La liste des changements rend ceux qui sont en cours ; `archived=true` rend à la place ceux que la source range parmi ses
archives. Chaque changement porte `archived` et `archivedOn` (chaîne vide sans date). Une valeur autre que `true` ou
`false` est refusée (`400`) avant toute lecture. Avec `archived=true`, la page porte aussi `archivedChangesLeftOut`, le nombre de
changements archivés que le snapshot n'a pas parce que l'archive dépasse son budget de lecture ; `totalMatches` ne les compte
pas. Quand ce nombre n'est pas nul, le `404` d'un changement introuvable le dit dans son message.

`status` et `blocking-conditions` n'évaluent que le travail en cours : un changement archivé y reçoit `409 STATE_CONFLICT` avec
`change is archived: <id>; only changes in progress are assessed`. Les autres lectures de ce bloc, sauf `analysis`, rendent un changement archivé.

`analysis` compare un changement en cours, lu dans le workspace enregistré tel qu'il est, au snapshot `ACTIVE`. La réponse est celle
de `analyze-change --json` et de l'outil MCP `analyze_change` ; rien n'est écrit. `depth` va de 1 à 20 et vaut 2 par défaut. Un changement absent
du workspace ou archivé y reçoit `404 NOT_FOUND` avec `change not found in the workspace: <id>`. Sur le serveur distant, cette route demande le
rôle `WRITE`. Refus, bornes et mesures : [`http-change-analysis`](specifications/http-change-analysis.md).

Contexte NEXUS live :

```text
POST /api/v1/projects/{projectId}/changes/{changeId}/augmented-context
```

`Scenario != AcceptanceCriterion`. `Test existence != VERIFIED`. La sévérité d’une contrainte n’est pas une politique de blocage implicite.

## 8. Orchestration JARVIS read-only

État observable :

```text
GET /api/v1/projects/{projectId}/changes/{changeId}/orchestration
```

Évaluation pure :

```text
POST /api/v1/projects/{projectId}/changes/{changeId}/transition-check
```

Résultats :

```text
ALLOWED
BLOCKED
UNKNOWN
REQUIRES_INPUT
```

`ALLOWED != applied`. MORPHEUS ne déduit pas le lifecycle depuis les tâches, timestamps ou findings qualité.

## 9. M17 — mutation lifecycle contrôlée

Endpoint distinct :

```text
POST /api/v1/projects/{projectId}/changes/{changeId}/lifecycle-transitions
```

Body :

```json
{
  "mutationId": null,
  "idempotencyKey": "release-42-change-7-proposed",
  "expectedRevision": 0,
  "targetState": "PROPOSED",
  "abandonmentReason": null,
  "actor": "jarvis",
  "confirmed": true
}
```

Garde-fous :

```text
idempotency
  ↓
WRITE_CHANGE capability
  ↓
confirmation explicite
  ↓
expectedRevision / CAS
  ↓
transition evaluation M14-M16
  ↓
state + audit atomiques
```

Résultats métier :

```text
APPLIED
ALREADY_APPLIED
CONFLICT
NOT_AUTHORIZED
REQUIRES_CONFIRMATION
REJECTED
```

L’état lifecycle mutable est séparé de `KnowledgeSnapshot`.

## 10. Composition multi-provider

Endpoints read-only :

```text
GET /api/v1/projects/{projectId}/composition
GET /api/v1/projects/{projectId}/composition/conflicts
```

Ils exposent des projections **provider-neutral** et JSON-safe.

Le premier endpoint expose l’état de composition : providers observés, priorités, snapshot scope et informations de composition disponibles. `archivedChangesLeftOut`, toujours présent, dit combien de changements archivés le snapshot n’a pas.

Le second expose les conflits explicites et leurs candidats/provenances.

Invariants :

```text
provider identifier != DomainIdentity
source path != identity
provider ownership is explicit
same logical entity may have multiple provider observations
precedence != provenance erasure
ambiguous continuity must be surfaced
conflict != silent last-write-wins
optional provider absence != project failure when optional
```

Providers réels validés ensemble : **OpenSpec + Structured Markdown**.

Persistance : Memory et SQLite.

## 11. Versions, historique et diagnostics

```text
GET /api/v1/projects/{projectId}/versions
GET /api/v1/projects/{projectId}/versions/{snapshotId}/requirements
GET /api/v1/projects/{projectId}/versions/compare
GET /api/v1/projects/{projectId}/diagnostics
```

L’historique publié n’est réécrit ni par une mutation lifecycle opérationnelle ni par une observation live externe.

## 12. MINOS

```text
GET /api/v1/integrations/minos/status
GET /api/v1/projects/{projectId}/external-references?ownerId=<domainIdentity>
GET /api/v1/projects/{projectId}/external-references/{referenceId}/resolution
```

La résolution live expose une observation avec `persisted=false` et ne réécrit pas l’historique publié.

## 13. NEXUS

```text
GET  /api/v1/integrations/nexus/status
POST /api/v1/projects/{projectId}/requirements/{requirementId}/augmented-context
POST /api/v1/projects/{projectId}/changes/{changeId}/augmented-context
```

Le `ContextBundle` NEXUS reste live et non persisté. MORPHEUS ne réimplémente pas le ranking/fusion/compression de NEXUS.

## 14. Validation des bodies

Les POST JSON imposent :

```text
Content-Type: application/json
body <= 65536 octets
JSON valide
champs connus uniquement
aucun token supplémentaire
```

Un `expectedRevision`, `confirmed` ou autre garde-fou mal orthographié ne doit jamais être silencieusement ignoré.

## 15. Frontière d’écriture

M17 ajoute uniquement la transition lifecycle opérationnelle contrôlée. L’API n’expose pas de mutation implicite pour :

```text
RequirementDelta APPLY
PROMOTE
ACTIVATE direct
rollback mutation
write requirement/change content
persist external-reference live resolution
persist NEXUS ContextBundle
NEXUS project add/index/rebuild
JARVIS orchestration action
composition conflict silent resolution
```

La frontière reste :

```text
JARVIS chooses/sequences
MORPHEUS validates state invariants and may apply an explicit authorized command
```

## 16. Erreurs côté client

| Catégorie | Interprétation |
|---|---|
| argument/body invalide | corriger la requête |
| `NOT_FOUND` (404) | le projet, le changement, l'exigence ou la référence nommés n'existent pas ; le message nomme l'identifiant : le corriger |
| erreur HTTP `STATE_CONFLICT` (409) | projet enregistré sans snapshot `ACTIVE` : lancer `sync` ; projet composé de plusieurs providers : ne pas relancer, l'utilisateur lance `morpheus composition sync` sur la machine qui tient la base ; autre synchronisation refusée : lire le message ; validation du snapshot en échec : relancer, puis consulter le journal opérationnel si le refus revient ; état déplacé par une autre synchronisation : relire l'état, puis relancer ; refus d'identité : corriger la source ; tout autre conflit de stockage, d'historique publié ou d'état, rendu de même sur toutes les routes |
| `data.state=CONFLICT` | conflit métier/CAS/idempotency d’une commande valide |
| `data.state=NOT_AUTHORIZED` | aucun provider n’expose explicitement `WRITE_CHANGE` |
| `data.state=REQUIRES_CONFIRMATION` | confirmer explicitement avant retry |
| intégration/provider optionnel indisponible | capacité optionnelle absente, pas panne globale |
| erreur interne | conserver réponse + logs pour diagnostic |

Une réponse vide veut dire que ce que la route nomme existe et ne porte rien. `sync-status` rend l'état `UNKNOWN` en 200 pour un projet
enregistré, et un 404 pour un projet absent. Une requête, une vue ou un export à portée projet suit la même règle ; à portée portefeuille, un
membre sans snapshot ne compte aucune ligne. `policies/evaluate` et `policies/dry-run` rendent un 404 pour un projet absent, et leur rapport
pour un projet enregistré sans snapshot. `lifecycle-transitions` ne rend pas de 409 faute de snapshot : elle répond 200 avec son propre
`data.state`. Un policy pack, un portefeuille ou une vue inconnus restent un 400 `BAD_REQUEST`, sauf pour
`policies/evaluate` et `policies/dry-run`, qui ne vérifient pas qu'un portefeuille existe. Détail :
[`named-entity-resolution`](specifications/named-entity-resolution.md).

Ne pas convertir `UNAVAILABLE` ou `UNKNOWN` en `false`, ni `ALLOWED` en mutation implicite.

## 17. Validation M18

Gate réel :

```text
API tests          12/12 PASS
TOTAL              418/418 PASS
Architecture       170/170 PASS
Packaging/smokes   PASS
API health smoke   PASS
```

Code testé : `7e8caacff567f51354fcb88bd7505a6d135071c0`.  
OpenAPI M18 : **1.7.0**. La version du contrat servi est `info.version` de [`morpheus-v1.yaml`](reference/openapi/morpheus-v1.yaml).
Preuve : [`../project/validation/VALIDATION_M18.md`](../project/validation/VALIDATION_M18.md).

## 18. Voir aussi

- [Architecture](ARCHITECTURE.md)
- [Serveur MCP](MCP.md)
- [Intégrations](INTEGRATIONS.md)
- [OpenAPI](reference/openapi/morpheus-v1.yaml)
- [Référence CLI](../user/CLI.md)
- [ADR-0187](../architecture/adr/SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md)
- [ADR-0084](../architecture/adr/ARCH-0084-provider-neutral-multi-provider-composition.md)
