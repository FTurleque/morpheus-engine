# Refus d'écriture du store de policies (`policy-store-refusals`)

Spec de référence : [`openspec/specs/policy-store-refusals/spec.md`](../../../openspec/specs/policy-store-refusals/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Une écriture invalide sur un pack de policies (ligne absente, révision périmée ou sautée, audit qui ne correspond pas) est
refusée de la même façon, avec le même type et le même message, par le store mémoire et par le store SQLite, sans rien écrire.

- **Acteur** : `PolicyPackService`, et tout appelant direct du port `PolicyPackStore`.
- **Inclus** : retrait d'une activation ou d'un override absent, ordre des contrôles, saut de révision.
- **Exclus** : l'ordre de lecture de l'audit ([`policy-audit-order.md`](policy-audit-order.md)), l'atomicité des écritures
  (tests d'atomicité propres à chaque store).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Removing a missing row is refused as not found | retrait d'une activation ou d'un override absent : refus « not found » nommant la ligne | `[EXIGENCE]` |
| R2 | A write is checked in one order | cible de l'audit, puis état stocké (existence avant révision), puis version de l'audit ; la version fournie par l'appelant est contrôlée avec la cible | `[EXIGENCE]` |
| R3 | A skipped revision step is refused before anything is written | un remplacement qui n'avance pas d'exactement un est refusé avant toute écriture | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Refus produits par les deux stores
([mémoire](../../../morpheus-store-memory/src/main/java/com/morpheus/store/memory/MemoryPolicyPackStore.java),
[SQLite](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqlitePolicyPackStore.java)) :

| Cas | Type | Message |
|---|---|---|
| activation absente | `EntityNotFoundException` | `policy activation does not exist: <pack>` |
| override absent | `EntityNotFoundException` | `policy override does not exist: <règle>` |
| cible de l'audit incohérente | `IllegalArgumentException` | `policy audit target mismatch for <action>` |
| version de l'audit incohérente | `IllegalArgumentException` | `policy audit version mismatch for <action>` |
| révision périmée | `PolicyConflictException` | `stale policy <pack, activation ou override> revision: expected N but current is M` |
| saut de révision ou de version | `IllegalArgumentException` | `policy update must advance revision and version by exactly one` |

Ordre effectif des contrôles, identique dans les deux stores :

| Écriture | Ordre |
|---|---|
| mise à jour d'un pack (`compareAndSetDefinition`) | identité du remplacement ; cible de l'audit ; version de l'audit (la version nouvelle, fournie par l'appelant) ; pack existant ; révision attendue ; avance d'exactement un |
| retrait d'une activation | cible ; activation existante ; révision ; version de l'audit contre l'activation stockée |
| écriture d'un override | cohérence du remplacement ; cible ; pack actif (`EntityStateException`) ; version de l'audit contre l'activation ; révision de l'override ; budget d'overrides |
| retrait d'un override | cible ; version de l'audit (vide) ; override existant ; révision |

`[EXISTANT VÉRIFIÉ]` Dans le store SQLite, la révision de l'override écrit est constatée dans la transaction (zéro ligne
modifiée), après les contrôles ci-dessus ; l'ordre observable est le même.

`[EXISTANT VÉRIFIÉ]` Les contrôles qui ne lisent pas le stockage (identité d'un remplacement, cible et version d'audit,
avance d'exactement un, budgets, pack actif avant un override) sont écrits une fois, par `PolicyPack`, `PolicyBudgets` et
`PolicyConfiguration`, et appelés par les deux stores à la place qu'indique ce tableau ; un test d'architecture refuse
qu'un store les réécrive ([`persistence-invariant-ownership.md`](persistence-invariant-ownership.md)).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Par où une écriture de policy atteint-elle un store ? | Gouvernance et portefeuille ; Persistance ; transports | R1, R2, R3 | [ci-dessous](#par-où-une-écriture-de-policy-atteint-elle-un-store-) |
| Activité | flowchart (activité, adaptation UML) | Dans quel ordre le retrait d'une activation est-il refusé ? | Gouvernance et portefeuille ; Persistance | R1, R2 | [ci-dessous](#dans-quel-ordre-le-retrait-dune-activation-est-il-refusé-) |
| Séquence | sequenceDiagram | Que fait le remplacement d'un pack avant d'écrire ? | Gouvernance et portefeuille ; Persistance | R2, R3 | [ci-dessous](#que-fait-le-remplacement-dun-pack-avant-décrire-) |
| Classes | classDiagram | Quel type porte chaque contrôle partagé par les deux stores ? | Gouvernance et portefeuille ; Persistance | R1, R2, R3 | [ci-dessous](#quel-type-porte-chaque-contrôle-partagé-par-les-deux-stores-) |
| Persistance | erDiagram | Quelles tables une écriture de policy touche-t-elle dans une transaction ? | Persistance | R1, R3 | [ci-dessous](#quelles-tables-une-écriture-de-policy-touche-t-elle-dans-une-transaction-) |

Non applicables : états (une activation est présente ou absente ; ses refus sont dans la vue d'activité) ; paquets (aucune frontière
touchée) ; cas d'utilisation (la capacité décrit le port, pas un parcours) ; déploiement et contexte (aucun nœud ni système
externe).

### Dans quel ordre le retrait d'une activation est-il refusé ?

Type : flowchart (activité, adaptation UML) · Existant vérifié, identique sur les deux stores · Exigences R1, R2.

```mermaid
flowchart TD
    A["removeActivation(scope, pack, révision attendue, audit)"] --> T{"cible de l'audit<br/>conforme ? action, pack, règle, scope"}
    T -- non --> RT["refus : policy audit target mismatch"]
    T -- oui --> E{"activation existante ?"}
    E -- non --> RE["refus not found : policy activation does not exist"]
    E -- oui --> V{"révision égale<br/>à la révision attendue ?"}
    V -- non --> RV["conflit : stale policy activation revision"]
    V -- oui --> AV{"version de l'audit égale<br/>à celle de l'activation stockée ?"}
    AV -- non --> RA["refus : policy audit version mismatch"]
    AV -- oui --> OK["activation retirée et audit enregistré"]
```

### Par où une écriture de policy atteint-elle un store ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    T["MorpheusPolicyApiService<br/>MorpheusPolicyCli<br/>MorpheusPolicyMcpTools"]
    subgraph application["Application : cas d'usage et ports"]
        S["PolicyPackService<br/>premier contrôle, sur l'état lu"]
        C["PolicyConfiguration, PolicyPack<br/>contrôles sans stockage"]
        P{{"port PolicyPackStore"}}
    end
    subgraph persistance["Persistance"]
        M["MemoryPolicyPackStore"]
        Q["SqlitePolicyPackStore<br/>transaction par SqliteTransactionRunner"]
    end
    T --> S --> P
    M -->|"implémente"| P
    Q -->|"implémente"| P
    M --> C
    Q --> C
```

Le service lit l'état et refuse d'abord ; le store refait les contrôles au moment d'écrire, parce que l'état peut avoir
changé entre les deux. Les règles décidables sans stockage sont écrites une fois, sur les types, et appelées par les deux
stores.

### Que fait le remplacement d'un pack avant d'écrire ?

Type : sequenceDiagram · Existant vérifié (`compareAndSetDefinition`) · Exigences R2, R3.

```mermaid
sequenceDiagram
    participant A as Appelant du store
    participant St as SqlitePolicyPackStore
    participant D as PolicyPack.Definition
    participant DB as SQLite
    A->>St: compareAndSetDefinition(pack, révision attendue, remplacement, version, audit)
    St->>St: identité du remplacement, cible et version de l'audit
    St->>DB: lire la définition stockée
    alt pack absent
        St-->>A: refus not found « unknown policy pack »
    else révision périmée
        St-->>A: PolicyConflictException « stale policy pack revision »
    else révision ou version qui n'avance pas d'exactement un
        St->>D: requireNextStep(remplacement, version)
        D-->>St: IllegalArgumentException
        St-->>A: « policy update must advance revision and version by exactly one »
    else étape suivante
        St->>DB: transaction (définition, version, audit)
        St-->>A: définition remplacée
    end
```

Le pas d'exactement un est contrôlé avant la transaction : rien n'est écrit quand il est refusé. Une écriture à la fois
périmée et sautée est refusée comme conflit, parce que la révision est comparée d'abord.

### Quel type porte chaque contrôle partagé par les deux stores ?

Type : classDiagram · Existant vérifié · Exigences R1, R2, R3.

```mermaid
classDiagram
    class PolicyPackStore {
        <<interface>>
        +compareAndSetDefinition(...)
        +compareAndSetActivation(...)
        +removeActivation(...)
        +compareAndSetOverride(...)
        +removeOverride(...)
    }
    class MemoryPolicyPackStore
    class SqlitePolicyPackStore
    class Definition {
        <<record>>
        +long revision
        +long latestVersionNumber
        +requireReplacementOf(packId, version)
        +requireNextStep(replacement, version)
    }
    class PolicyConfiguration {
        +requireAuditTarget(...)$
        +requireAuditVersion(...)$
    }
    class Activation {
        <<record>>
        +long revision
        +requireReplacementOf(scope, packId, expectedRevision)
        +requireActiveForOverride(...)$
    }
    class Override {
        <<record>>
        +long revision
        +requireReplacementOf(scope, packId, ruleId, expectedRevision)
    }
    PolicyPackStore <|.. MemoryPolicyPackStore
    PolicyPackStore <|.. SqlitePolicyPackStore
    PolicyPackStore ..> Definition
    PolicyPackStore ..> Activation
    PolicyPackStore ..> Override
    MemoryPolicyPackStore ..> PolicyConfiguration
    SqlitePolicyPackStore ..> PolicyConfiguration
```

`Definition` est `PolicyPack.Definition` ; `Activation` et `Override` sont des records de `PolicyConfiguration`. Un message
de refus partagé vient du type, ce qui rend les deux stores identiques ; un store ne garde que la ligne absente et la
révision périmée.

### Quelles tables une écriture de policy touche-t-elle dans une transaction ?

Type : erDiagram · Existant vérifié (migration V015) · Exigences R1, R3.

```mermaid
erDiagram
    policy_packs ||--|{ policy_pack_versions : "pack_id"
    policy_pack_versions ||--o{ policy_pack_activations : "version_id"
    policy_packs ||--o{ policy_overrides : "pack_id"
    policy_packs ||--o{ policy_audit : "pack_id"
    policy_packs {
        TEXT id PK
        INTEGER revision
        INTEGER latest_version_number
    }
    policy_pack_versions {
        TEXT version_id PK
        TEXT pack_id FK
        INTEGER version_number
    }
    policy_pack_activations {
        TEXT scope_kind PK
        TEXT scope_id PK
        TEXT pack_id PK
        TEXT version_id FK
        INTEGER revision
    }
    policy_overrides {
        TEXT scope_kind PK
        TEXT scope_id PK
        TEXT pack_id PK
        TEXT rule_id PK
        INTEGER revision
    }
    policy_audit {
        TEXT id PK
        TEXT pack_id FK
        TEXT action
    }
```

La ligne d'audit est insérée dans la même transaction que l'écriture qu'elle décrit : un refus ne laisse ni l'une ni l'autre.

## Écarts et questions ouvertes

- `[QUESTION]` La spec place la version de l'audit après l'état stocké « when it must match a stored row (deactivation,
  override write) ». Pour le retrait d'une activation c'est le cas. Pour l'écriture d'un override, les deux stores comparent
  la version de l'audit à l'activation avant de contrôler la révision de l'override ; la révision de l'override est un autre
  état stocké. La spec ne tranche pas laquelle des deux lectures est visée.
- `[EXISTANT VÉRIFIÉ]` Comportements vérifiés absents de la spec : refus d'un override sur un pack inactif
  (`EntityStateException`, test `anOverrideOnAnInactivePackIsRefusedByBothStores`), refus d'une activation périmée, budget
  d'overrides par scope, refus d'un remplacement dont l'identité diffère. Ce ne sont pas des exigences de cette capacité.
- `[EXISTANT VÉRIFIÉ]` Pour une mise à jour, la révision périmée est contrôlée avant l'avance d'exactement un : une écriture
  à la fois périmée et sautée est refusée comme conflit. La spec ne l'écrit pas.
- Preuve manquante : R2, « a version the caller supplies itself … checked with the target, before any state is read » :
  aucun test ne combine un audit de version incohérente avec une révision périmée ou un pack absent, donc l'ordre n'est
  pas discriminé.
- Preuve manquante : R2, troisième contrôle (version de l'audit contre la ligne stockée pour un retrait d'activation ou une
  écriture d'override) : aucun test n'exerce `policy audit version mismatch` sur ces deux écritures.
- Preuve partielle : R2, « existence before revision » n'est prouvée que pour l'activation et l'override absents avec une
  révision attendue égale à 1 (ligne absente de révision 0) ; la mise à jour d'un pack absent n'est pas exercée par cette suite.
- Preuve partielle : le scénario R1 « writes nothing » est vérifié par la révision et le nombre de versions du pack et le
  nombre d'enregistrements d'audit ; le nombre d'activations et d'overrides n'est pas relu après le refus.
- Preuve partielle : le scénario « mismatched audit on a missing row » n'est exercé que pour le retrait d'une activation,
  pas pour celui d'un override.

## Traçabilité

Archive : `2026-10-09-align-store-refusal-parity`. Tous les tests sont dans
[`PolicyPersistenceParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m25/PolicyPersistenceParityTest.java)
(chaque cas s'exécute sur les deux stores et compare les refus).

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | An activation that does not exist | activité | archive citée | `#removingAMissingActivationIsRefusedAsNotFoundByBothStores` |
| R1 | An override that does not exist | classes | idem | `#removingAMissingOverrideIsRefusedAsNotFoundByBothStores` |
| R2 | A mismatched audit on a missing row | activité | idem | `#aMismatchedAuditIsRefusedBeforeTheMissingRowByBothStores` |
| R2 | A stale revision with a well-formed audit | activité, séquence | idem | `#aStaleRevisionIsAConflictInBothStores` ; aussi `#aStaleDefinitionRevisionIsAConflictInBothStores`, `#aStaleOverrideRevisionIsAConflictInBothStores` |
| R3 | An update that skips a revision | séquence, classes | idem | `#anUpdateThatSkipsAStepIsRefusedBeforeAnythingIsWrittenByBothStores` (saut de révision, de version la plus récente et de numéro de version) |
| R3 | An update that skips the latest version | séquence, classes | idem | `#anUpdateThatSkipsAStepIsRefusedBeforeAnythingIsWrittenByBothStores` (cas `skipped-latest-version`) |

Tests associés non rattachés à un scénario : `#reactivatingAPackThatIsNotActiveIsAConflictInBothStores`,
`#anOverrideOnAnInactivePackIsRefusedByBothStores`.

## Sources

- Archive OpenSpec : `2026-10-09-align-store-refusal-parity`.
- Port : [`PolicyPackStore`](../../../morpheus-application/src/main/java/com/morpheus/application/policy/PolicyPackStore.java).
- Page liée : [`policy-audit-order.md`](policy-audit-order.md).
