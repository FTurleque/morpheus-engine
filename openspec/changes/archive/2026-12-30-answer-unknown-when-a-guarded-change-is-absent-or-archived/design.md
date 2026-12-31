# Conception : une garde de politique rend UNKNOWN quand son changement est absent ou archivé

**Profil :** complet — le verdict de deux types de règles change, et le port `SnapshotBusinessContentStore` gagne une lecture.

## Contexte

- [EXISTANT VÉRIFIÉ] `DefaultPolicyFactResolver#constraint` parcourt les pages de
  `ConstraintEvaluationQueryService#activeEvaluations`. Seule l'absence de snapshot `ACTIVE` donne `UNKNOWN` ; zéro
  évaluation donne `Fact.pass`.
- [EXISTANT VÉRIFIÉ] `ConstraintEvaluationQueryService#evaluations` part de `findUnarchivedContent`, filtre par identité de
  changement et ne regarde pas si le changement existe.
- [EXISTANT VÉRIFIÉ] `SnapshotTransitionEvaluations#completenessOf` lève `KnowledgeStoreException` (« change lifecycle
  references a change absent from snapshot ») ; `PolicyEvaluationService#evaluateVersion` ne l'intercepte pas.
- [EXISTANT VÉRIFIÉ] `ArchivedChangesReaderArchitectureTest` réserve `findSnapshotContent` à trois lecteurs nommés ; une classe
  assignable au port est hors de la règle.
- [EXISTANT VÉRIFIÉ] `application.store` ne dépend d'aucun paquet applicatif qui dépend de lui (spec
  `application-package-cycles`).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `historical-change-reading` | Une garde de politique dont le changement est absent ou archivé rend UNKNOWN | §Modèle, §Traitements, D1, D2, D3 |
| `historical-change-reading` | Une garde dont le changement manque n'arrête pas l'évaluation des autres règles | §Gestion des erreurs, D3 |

## Composants et frontières

- **Socle applicatif**, paquet `com.morpheus.application.store` : `NamedChangeStanding` (à créer) et la méthode
  `SnapshotBusinessContentStore#standingOf(KnowledgeSnapshotId, ChangeId)` (à créer).
- **Requêtes et analyse** : `ConstraintEvaluationQueryService#activeEvaluations` rend `ChangeConstraintEvaluations`
  (à créer, paquet `com.morpheus.application.query`), qui joint le rangement du changement à la page.
- **Gouvernance et portefeuille** : `SnapshotTransitionEvaluations#standingOf(ChangeId)` (à créer) ;
  `DefaultPolicyFactResolver` traduit le rangement en fait.
- **Persistance** : `SqliteSnapshotBusinessContentStore` surcharge `standingOf` par une lecture ponctuelle ;
  `MemorySnapshotBusinessContentStore` garde l'implémentation du port.
- Frontières tenues par `LayerDependencyTest`, `ArchivedChangesReaderArchitectureTest` (liste inchangée) et la règle des
  cycles de paquets.

## Modèle de domaine et invariants

**`NamedChangeStanding` — le résultat que d'autres changes réutilisent.** Énumération du paquet
`com.morpheus.application.store`, à trois valeurs. Elle répond à « où en est, dans ce snapshot publié, le changement que l'appelant nomme ? ».

| Valeur | Sens | Ce qu'un lecteur peut en conclure |
|---|---|---|
| `UNARCHIVED` | le snapshot porte le changement et sa source ne l'archive pas | une absence de contrainte, de tâche ou de décision est un fait observé |
| `ARCHIVED` | le snapshot porte le changement et sa source l'archive | il existe, une lecture qui le désigne le rend ; aucune conclusion sur le travail en cours |
| `ABSENT` | le snapshot ne porte pas ce changement | l'identifiant est inconnu ici : faute de frappe, changement supprimé, ou identité d'avant l'archivage |

`UNARCHIVED` ne dit rien du cycle de vie : le rangement dans la source ne détermine ni l'état temporel ni l'état de cycle de
vie (ADR-0121, ADR-0136, ADR-0141). Un snapshot inconnu ou sans contenu métier est refusé par `KnowledgeStoreException` (ADR-0192,
décision 3), sur les deux stores.

**Règle d'emploi.** Un lecteur part de `findUnarchivedContent`. S'il y trouve le changement, le rangement est `UNARCHIVED` et
aucune lecture n'est ajoutée. Sinon, et seulement alors, `standingOf` est lu, dans le même snapshot, pour nommer la raison. La fabrique
`NamedChangeStanding.of(changement, contenu lu, store)` écrit cette règle une fois pour les deux gardes, et refuse un store qui répond
`UNARCHIVED` pour un changement absent du contenu lu. Un transport peut
appeler `standingOf` directement par son runtime (`runtime.content()`).

`ChangeConstraintEvaluations(NamedChangeStanding change, int archivedChangesLeftOut, SnapshotPage<ConstraintEvaluation> page)` : le constructeur compact
refuse une page non vide quand `change` n'est pas `UNARCHIVED`.

## Traitements et interactions

Voir l'activité et la séquence de la page durable. Toutes les pages d'une garde sont lues dans le snapshot que l'évaluation a trouvé `ACTIVE` :
une publication pendant le parcours ne déplace pas les pages et ne peut donc pas cacher une contrainte bloquante.

Raisons rendues, en anglais comme les raisons voisines :

- `change <id> is absent from the ACTIVE snapshot: its constraints were not observed` ;
- `change <id> is archived in the ACTIVE snapshot: an archived change is not evaluated as current work` ;
- pour une garde de cycle de vie, « its transition was not evaluated » remplace « its constraints were not observed » ;
- la raison `absent` finit par `; archived changes left out of this snapshot: <n>` quand ce décompte n'est pas nul.

## États et transitions

Sans objet : aucun cycle de vie ne change. `NamedChangeStanding` est lu dans un snapshot immuable et n'a pas de transition.

## Contrats d'interface

Lignes `policy.evaluate` et `policy.dry-run` de `contracts/public-surfaces.tsv`, inchangées. Forme du rapport inchangée :
`originalDecision`, `effectiveDecision`, `applicability` (`UNKNOWN`), `reason`, `evidence` (vide). Codes de la CLI inchangés dans leur
sens : `MorpheusPolicyCli#exitCodeOf` rend `STATE_ERROR` sur `UNKNOWN`. `constraints evaluate` garde sa sortie : la CLI
refuse déjà, avec le code 3, un changement absent d'un historique tronqué ; sinon elle imprime `page()` sans lire `change()`, et
le change `say-that-a-named-change-is-archived` lui donne un refus.

## Persistance et intégrité

Aucune table ni colonne. SQLite lit `archived_in_source` de `snapshot_changes` pour une paire (`snapshot_id`, `change_id`), clé
primaire de la table. Les deux stores répondent la même valeur (`BusinessContentQueryBackendParityTest`, à compléter).

## Transactions, concurrence et idempotence

Lecture seule. Un snapshot publié est immuable : la lecture du contenu et celle du rangement ne peuvent pas se contredire dans un
même snapshot.

## Sécurité et isolation

Sans objet : la raison ne porte que l'identifiant donné par l'auteur du pack, aucun chemin ni titre.

## Gestion des erreurs et reprise

`DefaultPolicyFactResolver` ne rattrape aucune exception : il demande le rangement avant d'évaluer. Une panne du store continue de
terminer l'évaluation, comme aujourd'hui. `SnapshotTransitionEvaluations#evaluate` garde son refus pour les autres appelants :
une transition demandée sur un changement archivé reste refusée.

## Observabilité

Sans objet : le rapport porte la raison ; aucun compteur n'est ajouté.

## Performance et stratégie de mesure

Le chemin nominal ne lit rien de plus. Sur SQLite, un changement archivé coûte une lecture ponctuelle et
un changement absent deux, la seconde pour distinguer un snapshot sans contenu. Pour les gardes de cycle de vie,
`SnapshotTransitionEvaluations` garde le rangement par changement : les lectures ne croissent pas avec le nombre de gardes sur un
même changement, comme l'exige `policy-evaluation-cost`. `PolicyEvaluationCostTest` compte ces lectures.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer : un pack existant s'évalue tel quel. Un pack dont une garde nomme un changement archivé passe de `PASS` à
`UNKNOWN` ; c'est la rupture annoncée. Retour arrière : revenir au code précédent, sans perte.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui dit le rangement d'un changement nommé, et qui le lit ? | Gouvernance et portefeuille ; Requêtes et analyse ; Socle applicatif ; Persistance | `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN | `docs/developer/specifications/historical-change-reading.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que lit une garde, du pack au rapport ? | Surfaces ; Gouvernance ; Requêtes ; Persistance | les deux exigences | `docs/developer/specifications/historical-change-reading.md` |
| Activité ou décision | flowchart (activité) | Comment une garde de contraintes conclut-elle ? | Gouvernance et portefeuille | `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN | `docs/developer/specifications/historical-change-reading.md` |
| Domaine et ports | classDiagram (UML) | Quel type porte le rangement d'un changement nommé, et avec quel invariant ? | Socle applicatif ; Requêtes et analyse ; Persistance | `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN | `docs/developer/specifications/historical-change-reading.md` |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état persisté ni transition | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : la ligne de `snapshot_changes` est déjà dessinée dans la page durable et ne change pas | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête nouvelle, `policy`, `query` et `orchestration` dépendent déjà de `store` | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, aucun outil ni aucune route | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui dit le rangement d'un changement nommé, et qui le lit ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN

```mermaid
flowchart TB
    subgraph gouvernance["Gouvernance et portefeuille"]
        evaluation["PolicyEvaluationService"]
        resolver["DefaultPolicyFactResolver"]
        transitions["SnapshotTransitionEvaluations"]
    end
    subgraph requetes["Requêtes et analyse"]
        contraintes["ConstraintEvaluationQueryService"]
        resultat["ChangeConstraintEvaluations (cible)"]
    end
    subgraph socle["Socle applicatif"]
        port{{"port SnapshotBusinessContentStore"}}
        rangement["NamedChangeStanding (cible)"]
    end
    subgraph persistance["Persistance"]
        sqlite["SqliteSnapshotBusinessContentStore"]
        memoire["MemorySnapshotBusinessContentStore"]
    end
    evaluation --> resolver
    resolver -->|"CONSTRAINT_GUARD"| contraintes
    resolver -->|"LIFECYCLE_GUARD"| transitions
    contraintes -->|"findUnarchivedContent"| port
    transitions -->|"findUnarchivedContent"| port
    contraintes -.->|"standingOf, si absent"| port
    transitions -.->|"standingOf, si absent"| port
    port -.-> rangement
    contraintes -.-> resultat
    resultat -.-> rangement
    sqlite -->|"implémente"| port
    memoire -->|"implémente"| port
```

Le rangement a un seul propriétaire, le port. Aucun lecteur nouveau du contenu complet n'apparaît hors du port.

### Que lit une garde, du pack au rapport ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : les deux exigences de `historical-change-reading` ajoutées

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant E as PolicyEvaluationService
    participant R as DefaultPolicyFactResolver
    participant C as ConstraintEvaluationQueryService
    participant T as SnapshotTransitionEvaluations
    participant S as SnapshotBusinessContentStore
    A->>E: evaluate(portée)
    loop chaque règle de chaque pack
        E->>R: resolve(portée, règle)
        alt CONSTRAINT_GUARD
            R->>C: evaluations(snapshot de l'évaluation, changement, cible, page)
            C->>S: findUnarchivedContent(snapshot)
            opt changement non trouvé
                C->>S: standingOf(snapshot, changement)
                S-->>C: ARCHIVED ou ABSENT
            end
            C-->>R: rangement et page
        else LIFECYCLE_GUARD
            R->>T: standingOf(changement)
            T->>S: findUnarchivedContent, puis standingOf si non trouvé
            T-->>R: rangement, gardé pour ce changement
        end
        alt ARCHIVED ou ABSENT
            R-->>E: Fact.unknown(raison), aucune preuve
        else UNARCHIVED
            R-->>E: fait évalué comme avant
        end
    end
    E-->>A: rapport complet, décision agrégée
```

La branche `ARCHIVED` ou `ABSENT` rend un fait et non une exception : la boucle continue avec la règle suivante.

### Comment une garde de contraintes conclut-elle ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN

```mermaid
flowchart TD
    debut(["Garde de contraintes sur un projet"]) --> actif{"Snapshot ACTIVE ?"}
    actif -->|"non"| u1["UNKNOWN : aucun snapshot"]
    actif -->|"oui, gardé pour l'évaluation"| page["Lire une page de ce snapshot"]
    page --> rang{"NamedChangeStanding"}
    rang -.->|"ABSENT (cible)"| u2["UNKNOWN : changement absent"]
    rang -.->|"ARCHIVED (cible)"| u3["UNKNOWN : changement archivé"]
    rang -->|"UNARCHIVED"| bloquante{"Contrainte BLOCKING vue ?"}
    bloquante -->|"oui"| echec["FAIL"]
    bloquante -->|"non"| budget{"Budget atteint ?"}
    budget -->|"oui"| u4["UNKNOWN : EVALUATION_BUDGET_REACHED"]
    budget -->|"non"| suite{"Autre page ?"}
    suite -->|"oui"| page
    suite -->|"non"| inconnue{"Évaluation UNKNOWN vue ?"}
    inconnue -->|"oui"| u5["UNKNOWN : sémantique inconnue"]
    inconnue -->|"non"| pass["PASS, preuves des contraintes lues"]
```

Les deux branches en pointillé sont nouvelles, comme la lecture de toutes les pages dans un seul snapshot. `PASS` n'est atteint qu'après avoir vu le changement en cours.

### Quel type porte le rangement d'un changement nommé, et avec quel invariant ?

Type : classDiagram (UML, classes) · Portée : cible · Exigences : `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN

```mermaid
classDiagram
    class NamedChangeStanding {
        <<enumeration>>
        UNARCHIVED
        ARCHIVED
        ABSENT
    }
    class SnapshotBusinessContentStore {
        <<interface>>
        +findSnapshotContent(snapshotId) Optional~SnapshotBusinessContent~
        +findUnarchivedContent(snapshotId) Optional~SnapshotBusinessContent~
        +standingOf(snapshotId, changeId) NamedChangeStanding
    }
    class SqliteSnapshotBusinessContentStore {
        +standingOf(snapshotId, changeId) NamedChangeStanding
    }
    class MemorySnapshotBusinessContentStore
    class ChangeConstraintEvaluations {
        <<record>>
        +NamedChangeStanding change
        +int archivedChangesLeftOut
        +SnapshotPage page
    }
    class ConstraintEvaluationQueryService {
        +activeEvaluations(projectId, changeId, targetState, page) Optional~ChangeConstraintEvaluations~
        +evaluations(snapshot, changeId, targetState, page) ChangeConstraintEvaluations
    }
    SnapshotBusinessContentStore ..> NamedChangeStanding
    SnapshotBusinessContentStore <|.. SqliteSnapshotBusinessContentStore
    SnapshotBusinessContentStore <|.. MemorySnapshotBusinessContentStore
    ChangeConstraintEvaluations --> "1" NamedChangeStanding
    ConstraintEvaluationQueryService ..> ChangeConstraintEvaluations
    ConstraintEvaluationQueryService --> SnapshotBusinessContentStore
```

Invariant de `ChangeConstraintEvaluations` : une page qui compte au moins une contrainte implique `UNARCHIVED`.

## Décisions

### D1 : un résultat à trois valeurs, porté par le port du contenu
- **Nature** : [PROPOSITION]
- **Exigences servies** : `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN
- **Choix** : `NamedChangeStanding` dans `application.store` ; `standingOf` a une implémentation par défaut sur
  `findSnapshotContent`, surchargée par SQLite.
- **Alternatives écartées** : un booléen « présent » (AUD-ARC-37 a besoin de distinguer archivé d'absent) ; une exception dédiée
  (elle ferait échouer toutes les règles) ; un service du paquet `query` (un quatrième lecteur nommé du contenu complet, et une
  arête de `quality` vers `query` pour ses futurs appelants) ; une méthode abstraite (chaque double de test du port devrait la
  coder sans la lire). Cherché dans l'existant : `BusinessContentQueryService#change` rend le changement entier et charge tout
  le contenu ; aucun type du dépôt ne porte ces trois valeurs.
- **Compromis** : une seconde façon, bornée au port, de lire l'archive.
- **ADR** : non concerné.

### D2 : le rangement accompagne la page des évaluations
- **Nature** : [PROPOSITION]
- **Exigences servies** : `historical-change-reading` › Une garde de politique dont le changement est absent ou archivé rend UNKNOWN
- **Choix** : `activeEvaluations` rend le rangement et la page ensemble ; l'appelant ne peut pas lire l'une en oubliant l'autre.
- **Alternatives écartées** : lever dans `ConstraintEvaluationQueryService` (même effet sur l'évaluation que
  `LIFECYCLE_GUARD`) ; un appel séparé fait par la garde (rien n'obligerait le prochain appelant à le faire, et l'`ACTIVE` pourrait
  changer entre les deux).
- **Compromis** : la CLI déplie un niveau de plus.
- **ADR** : non concerné.

### D3 : les deux gardes répondent de la même façon
- **Nature** : [PROPOSITION]
- **Exigences servies** : les deux exigences
- **Choix** : `LIFECYCLE_GUARD` demande le rangement avant l'évaluation et rend `UNKNOWN`. Le test
  `aLifecycleGuardOnAChangeAbsentFromTheSnapshotIsRefusedByName` change de nom et d'attente : aucune exigence ni aucun ADR ne
  demande ce refus, et ADR-0093 demande le contraire.
- **Alternatives écartées** : corriger la seule garde de contraintes (un pack qui porte les deux types, comme l'exemple de
  `docs/user/POLICY_PACKS.md`, resterait inévaluable après l'archivage de son changement) ; rattraper l'exception dans
  `PolicyEvaluationService` (elle masquerait une panne du store).
- **Compromis** : un client HTTP qui lisait `409` reçoit `200` et la décision `UNKNOWN`.
- **ADR** : ADR-0093, appliqué.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Information absente rendue `PASS` | `DefaultPolicyFactResolver#constraint` | ADR-0093, décision 4 | D1, D2 |
| Information absente levée en exception | `DefaultPolicyFactResolver.Evaluation#lifecycleFact` | ADR-0093, décision 4 | D3 |
| `constraints evaluate` rend une page vide en succès pour un changement archivé, ou absent d'un historique complet (absent d'un historique tronqué, il est refusé avec le code 3) | `MorpheusConstraintSemanticsCli` | `historical-change-reading` | hors périmètre : change `say-that-a-named-change-is-archived` |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une garde de politique dont le changement est absent ou archivé rend UNKNOWN | Garde de contraintes sur un changement absent | `DefaultPolicyFactResolverEvaluationTest` ; `MorpheusPolicyCliTest` pour le code 4 ; `MorpheusPolicyApiContractTest` et `MorpheusPolicyMcpToolsTest` | à écrire |
| idem | Garde de contraintes sur un changement archivé | `DefaultPolicyFactResolverEvaluationTest` ; `BusinessContentQueryBackendParityTest` pour `standingOf` sur les deux stores | à écrire |
| idem | Changement archivé après la création du pack | `MorpheusPolicyCliTest`, workspace OpenSpec réel resynchronisé | à écrire |
| idem | Garde de cycle de vie sur un changement absent ou archivé | `DefaultPolicyFactResolverEvaluationTest` | à écrire (remplace l'attente de refus) |
| idem | Changement en cours sans contrainte | `DefaultPolicyFactResolverEvaluationTest` | à écrire |
| idem | Override explicite sur une garde inconnue | `PolicyEvaluationServiceTest` | à écrire |
| Une garde dont le changement manque n'arrête pas l'évaluation des autres règles | Pack mixte ; Garde inconnue et règles tenues | `DefaultPolicyFactResolverEvaluationTest` avec `PolicyEvaluationService` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/historical-change-reading.md` : exigences R6 et R7 (R4 et R5 sont prises par un changement intégré depuis), les quatre vues, la traçabilité.
- `docs/developer/specifications/policy-evaluation-cost.md` : la séquence existante, dont la branche « inchangé » des gardes de
  contraintes, et la lecture du rangement.
- `docs/developer/POLICY_PLATFORM.md` (« Unknown semantics ») et `docs/user/POLICY_PACKS.md` (table des types, code de sortie).

## Questions ouvertes

Aucune.
