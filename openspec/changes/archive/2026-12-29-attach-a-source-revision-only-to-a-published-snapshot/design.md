# Conception : n'attacher une révision de source qu'à un snapshot publié

**Profil :** complet — l'état persisté après une synchronisation et un reçu public changent.

## Contexte

- [EXISTANT VÉRIFIÉ] Le scan fabrique un `SourceInventory` qui porte la révision demandée. Sans publication,
  `ProjectSynchronization#describeActive` appelle `IncrementalSyncService#complete`, qui enregistre cet inventaire tel quel.
- [EXISTANT VÉRIFIÉ] `SyncStateStore#commitSuccessfulSync` tire la révision de l'état de l'inventaire reçu ; le planificateur
  exige ensuite que les deux soient égales, sinon il dit `BASELINE_INCONSISTENT`.
- [EXISTANT VÉRIFIÉ] Une révision enregistrée puis omise donne `REVISION_SIGNAL_LOST` et une publication ; une révision identique
  avec une source modifiée donne `REVISION_INCONSISTENCY`, publication aussi.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `project-synchronization` | Une révision de source n'est attachée qu'à un snapshot publié | §Traitements, §Contrats, D1, D2 |

## Composants et frontières

`ProjectSynchronization` lit l'`ACTIVE` avant de clore le plan et remet au planificateur l'inventaire observé, porteur de la
révision de l'`ACTIVE`. `SyncPlan#withoutPublication` fabrique ce plan ; `IncrementalSyncService` clôt, réessaie et marque un échec sans changer, puisqu'il ne
lit que l'inventaire du plan reçu.
Aucun port, module ni sens de dépendance ne change.

## Modèle de domaine et invariants

- Après un succès, hors composition concurrente (§Transactions) : révision de l'état = révision de l'inventaire enregistré = révision de l'`ACTIVE`.
- `ProjectSynchronizationReceipt#unattachedRevision` est facultatif ; le constructeur refuse un reçu publié qui en porte un.

## Traitements et interactions

| État / `ACTIVE` | Demandée | Sources | Issue |
|---|---|---|---|
| A / A | A | inchangées | rien publié, rien à dire |
| A / A | B | inchangées | rien publié, A gardée, B non attachée |
| A / A | aucune | inchangées | `REVISION_SIGNAL_LOST`, publie sans révision (inchangé) |
| aucune / aucune | B | inchangées | rien publié, aucune gardée, B non attachée |
| A / A | B | modifiées | publie avec B |
| B / A (ancien écart) | toute | inchangées | rien publié, état ramené à A |
| B / A (ancien écart) | aucune | inchangées | `REVISION_SIGNAL_LOST`, publie sans révision ; l'écart disparaît |
| aucune / C (`composition sync --revision C`) | aucune | inchangées | rien publié, l'état prend C ; l'appel suivant sans révision publie (`REVISION_SIGNAL_LOST`) |
| A / C (`composition sync --revision C`) | aucune | inchangées | `REVISION_SIGNAL_LOST`, publie dès le premier appel (inchangé) |
| jamais synchronisé / C (`composition sync --revision C`) | aucune ou C | sans relevé précédent | `NO_BASELINE`, publie dès le premier appel (inchangé) |

Conséquence à connaître : une source modifiée puis synchronisée avec `A`, alors que `B` avait été demandée sans effet, est
désormais comparée à `A` et donne `REVISION_INCONSISTENCY`. C'est exact : les octets ont changé sous une même révision.

## États et transitions

Sans objet : les états du plan et du snapshot ne changent pas.

## Contrats d'interface

- CLI `sync` : ligne `unattachedRevision=<révision>`, `none` en son absence ; même clé en JSON, `null` si vide, comme
  `fullRebuildReason`.
- `ProjectSynchronizationPublicView` (HTTP et MCP) : clé `unattachedRevision`, `none` en son absence, comme `fullRebuildReason`.
- `SyncResult` (OpenAPI) : propriété obligatoire ajoutée, non vide et sans longueur maximale : la révision demandée n'en a pas non
  plus.
- `sync_project` : la description du paramètre dit que la révision est enregistrée si l'appel publie, et signalée sinon quand l'`ACTIVE`
  en porte une autre.

## Persistance et intégrité

Aucune colonne ne change. L'écart d'une base existante ne se répare pas par migration : la première synchronisation le résorbe,
et `sync-status` le montre d'ici là comme aujourd'hui.

## Transactions, concurrence et idempotence

L'`ACTIVE` est lu entre la tentative et la clôture. Une autre `sync` qui publierait entre-temps aurait déplacé la révision
attendue de `SyncStateStore` : la clôture est refusée comme conflit d'état. Rejouer `sync --revision B` rend le même reçu.

Exception : `composition sync` publie sans toucher `SyncStateStore`. Si elle active son snapshot entre la lecture de l'`ACTIVE` et la
clôture, rien n'est refusé : l'état garde la révision du snapshot précédent, que le reçu décrit, jusqu'à la `sync` suivante.

## Sécurité et isolation

La révision rendue est celle que l'appelant vient d'envoyer : rien n'est révélé.

## Gestion des erreurs et reprise

Inchangée : le réessai unique de la clôture et la vérification d'un succès déjà visible comparent l'inventaire effectivement
enregistré, donc celui qui porte la révision de l'`ACTIVE`.

## Observabilité

Sans objet : aucune métrique ni aucun événement nouveau.

## Performance et stratégie de mesure

Aucune lecture de store ajoutée : l'`ACTIVE` est déjà lu pour le reçu, avant la clôture au lieu d'après.

## Compatibilité, migration et retour arrière

Un script qui lisait dans `sync-status` la révision qu'il venait de demander lit maintenant celle du snapshot. Pour attacher une
révision sans changement : `sync --force --revision B`. Retour arrière sans effet sur les données.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui décide de la révision enregistrée ? | Ingestion et publication, surfaces | `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié | page durable `project-synchronization` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que devient la révision demandée quand rien n'a changé ? | surface, cas d'usage, planificateur, stores | `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié | page durable `project-synchronization` |
| Activité ou décision | flowchart (activité) | Non applicable : la décision est la table des cas de Traitements, sans autre branche | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : un champ facultatif s'ajoute à un record sans relation | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance n'est ajoutée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande ni option nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui décide de la révision enregistrée ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigences : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié

```mermaid
flowchart LR
    surfaces["CLI, serveur MCP, API HTTP"] -->|"révision demandée"| uc["ProjectSynchronization"]
    snapshots{{"port SpecificationKnowledgeStore"}} -.->|"révision de l'ACTIVE"| uc
    uc -->|"publication : révision demandée"| importer["ProjectSnapshotImportService"]
    uc -.->|"sans publication : inventaire à la révision de l'ACTIVE"| planner["IncrementalSyncService"]
    planner --> state{{"port SyncStateStore"}}
```

### Que devient la révision demandée quand rien n'a changé ?

Type : sequenceDiagram (UML) · Portée : cible · Exigences : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié

```mermaid
sequenceDiagram
    autonumber
    actor A as Appelant
    participant S as ProjectSynchronization
    participant P as IncrementalSyncService
    participant K as SpecificationKnowledgeStore
    participant Y as SyncStateStore
    A->>S: sync, révision B
    S->>P: prepare
    alt aucune source modifiée
        S->>K: snapshot ACTIVE, révision A
        S->>P: clôture sans publication, révision A
        P->>Y: inventaire et état à la révision A
        alt une autre synchronisation a déplacé l'état
            Y-->>P: SyncStateConflictException
            S-->>A: conflit d'état, rien d'écrit
        else
            S-->>A: published=false, unattachedRevision=B
        end
    else source modifiée ou publication forcée
        S->>K: publication à la révision B
        S->>P: complete, révision B
        S-->>A: published=true, unattachedRevision absente
    end
```

## Décisions

### D1 — L'état suit l'`ACTIVE`, pas l'état précédent

- **Nature :** [DÉCISION] mainteneur, 2026-12-27, pour ne pas enregistrer B ; [PROPOSITION] pour la source de vérité.
- **Exigences servies :** Une révision de source n'est attachée qu'à un snapshot publié.
- **Choix :** prendre la révision du snapshot `ACTIVE`.
- **Alternatives écartées :** garder celle de l'inventaire précédent (conserverait l'écart des bases existantes) ; publier (écarté
  par le mainteneur : un snapshot par commit sans changement).
- **Compromis :** aucun coût ; la clôture attend la lecture de l'`ACTIVE`.
- **ADR :** aucun.

### D2 — Dire la révision non attachée plutôt qu'un booléen

- **Nature :** [PROPOSITION].
- **Exigences servies :** Une révision de source n'est attachée qu'à un snapshot publié.
- **Choix :** `unattachedRevision` porte la valeur.
- **Alternatives écartées :** un booléen (impossible à distinguer de « aucune révision demandée ») ; un diagnostic (le reçu sans
  publication n'en porte aucun, invariant tenu par son constructeur).
- **Compromis :** un champ presque toujours vide, et toujours en HTTP. Limite acceptée : une révision nommée littéralement `none` ne se
  distingue pas de l'absence en CLI texte, en MCP et en HTTP ; le JSON de la CLI rend `null` en son absence.
- **ADR :** aucun.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| « recorded with the snapshot » est faux sans publication | `MorpheusProjectMcpTools` (description) | `ProjectSynchronization#describeActive` | texte et comportement corrigés |
| La page durable de l'outil reprend la même promesse | `docs/developer/specifications/mcp-project-bootstrap.md` | idem | page corrigée |

## Stratégie de vérification

| Exigence | Scénario | Preuve (test, validateur, relecture, mesure) | État |
|---|---|---|---|
| Une révision de source n'est attachée qu'à un snapshot publié | les six | `ProjectSynchronizationTest`, un test par ligne de la table des cas | écrit |
| Une révision de source n'est attachée qu'à un snapshot publié | révision différente, sur les surfaces | `SyncReceiptSaysWhatRanOnEverySurfaceTest` | complété |
| Une révision de source n'est attachée qu'à un snapshot publié | base en écart | test sur un store SQLite réel, dans `morpheus-architecture-tests` (`SyncReceiptSaysWhatRanOnEverySurfaceTest`) | écrit |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/project-synchronization.md` (exigence, reçu, les deux vues), `mcp-project-bootstrap.md`,
`docs/user/CLI.md` §6, `docs/user/QUICKSTART.md`, guide de mise à niveau de la version qui le portera.

## Questions ouvertes

Aucune.
