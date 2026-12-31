# Conception : enregistrer les identités neuves d'une lecture en une seule transaction

**Profil :** complet — un port change, avec l'atomicité et la concurrence d'une écriture.

## Contexte

État du code avant ce changement.

- [EXISTANT VÉRIFIÉ] `PersistentEntityIdentityResolver#resolve` cherche la clé, génère une identité, l'écrit aussitôt ; sur
  collision, il relit et rend la liaison gagnante.
- [EXISTANT VÉRIFIÉ] `SqliteEntityIdentityStore#put` cherche une seconde fois puis insère, en validation automatique.
- [EXISTANT VÉRIFIÉ] `SqliteTransactionRunner` ouvre une transaction, la valide ou l'annule, et refuse l'imbrication.
- [EXISTANT VÉRIFIÉ] Une clé est faite du provider, du type et de l'identifiant externe, sans projet : deux projets peuvent la
  partager (`change:<nom>`). Une course entre deux projets est donc possible ; l'état de synchronisation, propre à un projet, ne
  l'arbitre pas.
- [EXISTANT VÉRIFIÉ] `EntityIdentityResolver` est l'interface que reçoit un plugin : elle rend l'identité immédiatement.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `entity-identity-persistence` | Les identités neuves d'une lecture sont enregistrées en une transaction | §Traitements, D1 |
| `entity-identity-persistence` | Une lecture refusée n'enregistre aucune identité | §Transactions, D1 |
| `entity-identity-persistence` | La liaison enregistrée la première fait autorité | §Transactions, D2 |

## Composants et frontières

- `PersistentEntityIdentityResolver` exécute une lecture (`readAndRecord`) : il remet au lecteur un résolveur qui retient les
  identités neuves, enregistre le lot quand la lecture aboutit et refait la lecture une fois sur collision. C'est sa seule
  entrée.
- Le port `EntityIdentityStore` porte `find` et `putAll`, tout ou rien ; `put` disparaît avec l'écriture immédiate.
- `morpheus-store-sqlite` l'écrit par `SqliteTransactionRunner` et un lot JDBC ; `morpheus-store-memory` contrôle tout le lot sous
  son moniteur avant d'écrire.
- Modèle existant suivi : l'écriture par lot de `TraceabilityStore`, tout ou rien et sans implémentation par défaut, que
  `SqliteTraceabilityStore` exécute par le même `SqliteTransactionRunner`.
- Consommateurs cherchés : `ProjectSynchronization` et `ProjectCompositionSynchronization` seuls en production ; les autres appels sont des
  tests. Aucune frontière ne bouge.

## Modèle de domaine et invariants

- Une clé a au plus une liaison ; une liaison écrite n'est jamais remplacée.
- Dans une lecture, une clé rend toujours la même identité.
- Un contenu n'est publié que si chacune de ses identités est enregistrée.

## Traitements et interactions

Pour chaque clé : mémoire de la lecture, puis store, puis génération, retenue en mémoire. L'ordre de génération est celui de la
lecture, donc l'ordre des identités ne change pas (`domain-identity-generation`). Le lot est écrit après le jugement de la lecture
et avant `publishFull`. Un lot vide n'ouvre aucune transaction. Sa taille est bornée par les budgets de lecture du provider.

## États et transitions

Sans objet : aucun cycle de vie ne change.

## Contrats d'interface

Aucune surface publique ne change. `EntityIdentityStore#putAll(Collection<EntityIdentityBinding>)` lève
`IdentityCollisionException` quand une clé du lot appartient à une autre identité, `KnowledgeStoreException` sur une panne.

## Persistance et intégrité

La table `entity_identity_bindings` et sa clé primaire ne changent pas. La clé primaire reste le dernier arbitre : une insertion
qu'elle écarte est relue, acceptée si l'identité est la même, sinon le lot entier est annulé.

## Transactions, concurrence et idempotence

| Interruption | Identités | Snapshot |
|---|---|---|
| lecture refusée | aucune du lot | `ACTIVE` précédent |
| enregistrement en échec | aucune du lot | `ACTIVE` précédent, plan clos en échec |
| après l'enregistrement, avant ou pendant la publication | toutes, reprises au prochain essai | `ACTIVE` précédent |

Des identités enregistrées sans contenu publié restent possibles dans le dernier cas, comme aujourd'hui, et sont réemployées.
Rejouer un lot déjà écrit est sans effet.

## Sécurité et isolation

Le message d'une collision nomme la clé externe, comme aujourd'hui ; les transports filtrent déjà ce qu'ils relaient. Les
identifiants externes viennent d'une source non fiable et restent des paramètres liés.

## Gestion des erreurs et reprise

Le conflit d'identité est un refus nommé de l'application. Les trois surfaces le traduisent en refus d'état, HTTP en
`409 STATE_CONFLICT` (changement archivé `2026-12-30-classify-named-synchronization-refusals-once`).

## Observabilité

Les compteurs de transaction de `SqliteTransactionRunner` voient désormais l'écriture des identités, qui leur échappait.

## Performance et stratégie de mesure

- **Invariant** : nombre de transactions indépendant du nombre d'identités, tenu à chaque build par un test de coût.
- **Budget** : une ligne M19 « première publication avec identités persistantes », ajoutée avant la correction et mesurée sur le
  code non corrigé (`performance-budget-coverage`). Sa borne se fixe sur ces mesures, avec la fixture existante ; aucune ligne
  existante ne bouge.
- L'audit a mesuré SQLite hors JDBC : le gain annoncé est un ordre de grandeur à confirmer.

## Compatibilité, migration et retour arrière

Les identités d'une base existante sont reprises telles quelles. Une première synchronisation interrompue pendant la lecture
recommence sans liaison, là où elle en gardait une partie : seul du travail est refait. Retour arrière sans effet sur les données.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui retient et qui écrit les identités ? | Ingestion et publication, Providers et plugins, Persistance | `entity-identity-persistence` › Les identités neuves d'une lecture sont enregistrées en une transaction | page durable `entity-identity-persistence` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il de la lecture à l'enregistrement, et sur une course perdue ? | cas d'usage, résolveur, provider, store | `entity-identity-persistence` › La liaison enregistrée la première fait autorité | page durable `entity-identity-persistence` |
| Activité ou décision | flowchart (activité) | Non applicable : les branches sont celles de la séquence | | | |
| Domaine et ports | classDiagram (UML) | Quelle opération le port porte-t-il ? | Ingestion et publication, Persistance | `entity-identity-persistence` › Une lecture refusée n'enregistre aucune identité | page durable `entity-identity-persistence` |
| États | stateDiagram-v2 (UML) | Non applicable : une liaison n'a pas de cycle de vie | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance n'est ajoutée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande ni aucun acteur nouveau | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui retient et qui écrit les identités ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigences : `entity-identity-persistence` › Les identités neuves d'une lecture sont enregistrées en une transaction

```mermaid
flowchart LR
    uc["ProjectSynchronization et ProjectCompositionSynchronization"] --> resolver["PersistentEntityIdentityResolver"]
    resolver -->|"remet au provider"| reading["résolveur d'une lecture"]
    provider["SpecificationContentReader du provider"] -->|"resolve, continueIdentity"| reading
    reading -->|"find, par clé"| port{{"port EntityIdentityStore"}}
    reading -.->|"putAll, une fois"| port
    port --> sqlite["SqliteEntityIdentityStore"]
    port --> memory["store mémoire"]
    sqlite -.-> runner["SqliteTransactionRunner"]
```

### Que se passe-t-il de la lecture à l'enregistrement, et sur une course perdue ?

Type : sequenceDiagram (UML) · Portée : cible · Exigences : `entity-identity-persistence` › La liaison enregistrée la première fait autorité

```mermaid
sequenceDiagram
    autonumber
    participant S as ProjectSynchronization
    participant R as PersistentEntityIdentityResolver
    participant P as Provider
    participant I as EntityIdentityStore
    S->>R: exécuter la lecture
    loop une lecture, puis une relecture au plus
        R->>P: lecture, avec le résolveur d'une lecture
        P->>R: résolution de chaque clé
        R->>I: find, puis identité retenue si absente
        break lecture refusée
            P-->>R: refus nommé, rien d'enregistré
            R-->>S: le même refus
        end
        P-->>R: contenu lu
        R->>I: putAll du lot
        break lot accepté
            R-->>S: contenu, puis publication
        end
        I-->>R: IdentityCollisionException, lot annulé
    end
    opt les deux lots refusés
        R-->>S: conflit d'identité, rien publié
    end
```

### Quelle opération le port porte-t-il ?

Type : classDiagram (UML) · Portée : existant et cible · Exigences : `entity-identity-persistence` › Une lecture refusée n'enregistre aucune identité

```mermaid
classDiagram
    class EntityIdentityResolver {
        <<interface>>
        +resolve(ProviderId, String, String) DomainIdentity
    }
    class EntityIdentityStore {
        <<interface>>
        +find(EntityIdentityKey) Optional
        +putAll(Collection)
    }
    PendingIdentities ..|> EntityIdentityResolver
    PersistentEntityIdentityResolver ..> PendingIdentities
    PendingIdentities --> EntityIdentityStore
    SqliteEntityIdentityStore ..|> EntityIdentityStore
```

`putAll` remplace `put`.

## Décisions

### D1 — Retenir pendant la lecture, enregistrer après

- **Nature :** [PROPOSITION], action de l'audit.
- **Exigences servies :** Les identités neuves d'une lecture sont enregistrées en une transaction ; Une lecture refusée
  n'enregistre aucune identité.
- **Choix :** un lot par lecture, écrit avant la publication.
- **Alternatives écartées :** une transaction ouverte pendant toute la lecture (tient le verrou d'écriture le temps de lire des
  fichiers) ; une liste de clés demandée d'avance au provider (change le SDK) ; `synchronous = OFF` (perd la durabilité).
- **Compromis :** les identités neuves tiennent en mémoire, dans la limite des budgets de lecture.
- **ADR :** aucun.

### D2 — Refaire la lecture une fois sur une course perdue

- **Nature :** [PROPOSITION].
- **Exigences servies :** La liaison enregistrée la première fait autorité.
- **Choix :** le contenu déjà construit porte l'identité perdante ; il est jeté et relu.
- **Alternatives écartées :** remplacer les identités dans le contenu (tout record les porte) ; publier avec l'identité perdante
  (deux identités pour une clé) ; refuser dès la première course (régression, elle est aujourd'hui absorbée).
- **Compromis :** une lecture de plus dans un cas rare.
- **ADR :** aucun.

### D3 — Retirer l'écriture immédiate

- **Nature :** [PROPOSITION], demandée à la relecture.
- **Exigences servies :** Les identités neuves d'une lecture sont enregistrées en une transaction.
- **Choix :** le constructeur public de `PersistentEntityIdentityResolver`, ses `resolve` et `continueIdentity` d'instance et
  `EntityIdentityStore#put` sont retirés. La continuité n'est écrite qu'une fois, dans le résolveur d'une lecture ; les tests
  passent par `readAndRecord` et `putAll`.
- **Alternatives écartées :** les garder pour les seuls tests (code mort en production, logique de continuité en double).
- **Compromis :** les tests qui construisaient ce résolveur sont portés.
- **ADR :** aucun.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| L'action demande de « relire les liaisons connues » par lot | AUD-PRF-32, action | sa mesure : 0,08 s pour toutes les relectures | non fait ; seule l'écriture est groupée |
| Une clé n'est pas propre à un projet | `EntityIdentityKey` | l'état de synchronisation arbitre par projet | course traitée par D2 ; portée de la clé inchangée |

## Stratégie de vérification

| Exigence | Scénario | Preuve (test, validateur, relecture, mesure) | État |
|---|---|---|---|
| Les identités neuves d'une lecture sont enregistrées en une transaction | première synchronisation, aucune neuve | nouveau test de coût `SqliteEntityIdentityBatchCostTest` | à écrire |
| Les identités neuves d'une lecture sont enregistrées en une transaction | seconde synchronisation, clé répétée | `PersistentEntityIdentityResolverTest`, `PersistentIdentityOpenSpecIntegrationTest` | existant, à compléter |
| Une lecture refusée n'enregistre aucune identité | les deux | `ProjectSynchronizationTest`, `EntityIdentityStoreContractTest` | existant, à compléter |
| La liaison enregistrée la première fait autorité | course perdue une fois | `EntityIdentityStoreContractTest`, deux connexions SQLite | existant, à compléter |
| La liaison enregistrée la première fait autorité | course perdue deux fois | `PersistentEntityIdentityResolverTest` | existant, à compléter |

## Documentation durable et diagrammes à mettre à jour

Créer `docs/developer/specifications/entity-identity-persistence.md` (les trois vues) et l'indexer ;
`docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md` ; renvoi depuis `project-synchronization.md`.

## Questions ouvertes

Aucune.
