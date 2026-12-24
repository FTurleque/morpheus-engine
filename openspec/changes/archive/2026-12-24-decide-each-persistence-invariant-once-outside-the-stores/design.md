# Conception : décider chaque invariant de persistance une seule fois, hors des stores (AUD-QUA-33)

Étiquettes : [EXISTANT VÉRIFIÉ], [DÉCISION]. Le mainteneur a répondu aux quatre questions de proposal.md, toutes par
l'option recommandée : elles sont les décisions D1 à D4. Aucun ADR n'est écrit (D4).

## Contexte

Motivation : voir proposal.md, section Why. État vérifié sur `1a539c22` :

- [EXISTANT VÉRIFIÉ] 66 littéraux d'au moins 25 caractères communs aux sources de `com.morpheus.store.memory` et de
  `com.morpheus.store.sqlite.adapter` (`grep -oE '"[^"\\]{25,}"' | sort -u` sur chaque côté, puis `comm -12`). Un
  littéral (`" + attempt.expectedRevision() + "`) est un fragment de concaténation : 65 messages réels.
- [EXISTANT VÉRIFIÉ] Relevé du lot, sur l'arbre qui suit `publish-a-project-through-the-provider-it-was-registered-with`
  (déjà livré) : 67 littéraux communs, dont le même fragment ; **66 messages réels**, un de plus que ne comptait l'audit
  (l'arbre a changé depuis `1a539c22` : sprints 1 à 9 et le changement de provider de projet). Le gate lit les littéraux
  des sources sans commentaires ni blocs de texte et ignore le fragment. Sur cet arbre, 35 messages sont propres au
  stockage et 31 sont remontés (table de D3).
- [EXISTANT VÉRIFIÉ] Répartition par store mémoire : `MemorySpecificationKnowledgeStore` 25,
  `MemoryPolicyPackStore` 13, `MemorySavedViewStore` 7, `MemoryChangeLifecycleMutationStore` 6,
  `MemorySnapshotBusinessContentStore` 4 (et 1 partagé avec la connaissance), `MemorySyncStateStore` 4,
  `MemoryPortfolioStore` 2, `MemoryExternalReferenceStore` 2, `MemoryTraceabilityStore` 2.
- [EXISTANT VÉRIFIÉ] Exemples de contrôles identiques : triple condition du pas de révision et de version des politiques
  (`MemoryPolicyPackStore.java:98-101`, `SqlitePolicyPackStore.java:751-754`) ; budgets `PolicyBudgets` et
  `QueryBudgets` ; monotonie de `PortfolioFreshness.observedAt` ; bornes `completedAt` / `attemptedAt` /
  `lastObservedChangeAt` de l'état de synchronisation ; cohérence d'identité et immuabilité de portée d'une vue.
- [EXISTANT VÉRIFIÉ] `PolicyPack` et `PolicyBudgets` vivent dans `com.morpheus.application.policy`, `QueryBudgets` dans
  `com.morpheus.application.query.dsl`, `PortfolioFreshness` dans `com.morpheus.domain.portfolio` ; les ports
  `PolicyPackStore`, `SavedViewStore`, `PortfolioStore`, `SyncStateStore` dans l'application.
- [EXISTANT VÉRIFIÉ] `policy-store-refusals` (spec en vigueur) impose aux deux stores de politiques un ordre de contrôle
  et la même refusal pour une écriture directe au store : un contrôle remonté reste donc appelé **par le store**.
- [EXISTANT VÉRIFIÉ] Parité tenue par `PolicyPersistenceParityTest`, `PortfolioPersistenceParityTest`,
  `SavedViewPersistenceParityTest`, `RequirementPagePersistenceParityTest`.
- [EXISTANT VÉRIFIÉ] `morpheus-application` ne peut pas dépendre en test de `morpheus-store-memory` (cycle du réacteur,
  `.claude/rules/testing.md`) : un contrôle remonté s'y teste directement, sans store.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `persistence-invariant-ownership` | A storage-independent invariant SHALL give the same refusal in both stores | D1, D3, §Traitements |
| `persistence-invariant-ownership` | A storage-independent refusal SHALL NOT be written in a store | D2, D3 |
| `persistence-invariant-ownership` | The refusals awaiting their move SHALL only decrease | D2, §Lots |

## Composants et frontières

Question : qui décide une règle, et qui ne fait que la demander ?

```mermaid
flowchart LR
    subgraph Existant
        MS1[MemoryPolicyPackStore] -->|réécrit| R1[pas de révision, budgets]
        SS1[SqlitePolicyPackStore] -->|réécrit| R2[pas de révision, budgets]
    end
    subgraph Cible
        T[PolicyPack.Definition et PolicyBudgets<br/>PortfolioFreshness, SavedView...] -->|décide| R[règle écrite une fois]
        MS2[store mémoire] -->|appelle| T
        SS2[store SQLite] -->|appelle| T
        MS2 -->|garde| E[existence, CAS, collision]
        SS2 -->|garde| E2[existence, CAS, collision]
    end
```

Exigence : `persistence-invariant-ownership` › A storage-independent invariant SHALL give the same refusal in both
stores. Frontières inchangées : les stores dépendent déjà de l'application et du domaine (`LayerDependencyTest`), aucune
nouvelle arête ; `com.morpheus.store.sqlite.adapter` reste sans moniteur (`SqliteStoreAdapterHoldsNoMonitorArchitectureTest`).

## Modèle de domaine et invariants

Les contrôles deviennent des méthodes des types qui portent la donnée (D1), par exemple
`PolicyPack.Definition.requireNextStepFrom(current, version)` (à écrire), `PortfolioFreshness.requireNotBefore(previous)`
(à écrire), une méthode de budget sur `PolicyBudgets` et `QueryBudgets`. Chaque méthode lève l'exception et le message
d'aujourd'hui, mot pour mot. Un contrôle qui exige une lecture (comptage d'une portée, ligne courante) reçoit la valeur
lue en argument : le store lit, le type décide.

## Traitements et interactions

Question : dans quel ordre une écriture est-elle contrôlée après le déplacement ?

```mermaid
sequenceDiagram
    participant A as service applicatif
    participant S as store (mémoire ou SQLite)
    participant T as type (règle)
    A->>S: update(packId, expectedRevision, replacement, version, audit)
    S->>T: cible de l'audit (indépendant)
    S->>S: lecture de la ligne courante
    alt ligne absente
        S-->>A: EntityNotFoundException (propre au stockage)
    else révision périmée
        S-->>A: conflit de révision (propre au stockage)
    else
        S->>T: requireNextStepFrom(current, version)
        alt pas différent de un
            T-->>A: IllegalArgumentException, message inchangé, rien écrit
        else
            S->>S: écriture
        end
    end
```

L'ordre de `policy-store-refusals` › A write is checked in one order est conservé : seul l'endroit où le contrôle est
écrit change.

## États et transitions

Sans objet : aucun cycle de vie ne change.

## Contrats d'interface

Sans objet : aucun port ne change de signature, aucune surface publique ni aucun message de refus ne change.

## Persistance et intégrité

Aucune migration. Les contraintes SQLite (unicité, clés étrangères) restent ; elles sont l'autre moitié des contrôles
propres au stockage.

## Transactions, concurrence et idempotence

Le CAS reste dans chaque store, dans sa transaction : un contrôle remonté ne lit rien lui-même, il ne peut donc ni
élargir ni réduire une fenêtre de concurrence.

## Sécurité et isolation

Sans objet : aucune frontière de confiance ne bouge.

## Gestion des erreurs et reprise

Même type d'exception, même message, même ordre, rien écrit en cas de refus. Les tests de parité existants le
vérifient ; les familles qui n'en ont pas en reçoivent un (tâches).

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Sans objet : un appel de méthode remplace un bloc en ligne ; aucun budget M19 n'est concerné.

## Compatibilité, migration et retour arrière

Aucune donnée ni aucun contrat touchés ; le retour arrière est un revert de code.

## Lots

Ordre proposé, chacun livrable seul et vert : (1) le gate avec la liste de dette complète ; (2) politiques ; (3) vues
enregistrées ; (4) portfolio et état de synchronisation ; (5) cycle de vie, références externes, traçabilité et contenu
métier ; (6) connaissance de spécification, le plus gros. Chaque lot retire ses messages de la liste et baisse son
plafond.

## Décisions

### D1 : où vit un contrôle remonté
- **Nature** : [DÉCISION] (Q1, répondue : option A)
- **Exigences servies** : `persistence-invariant-ownership` › A storage-independent invariant SHALL give the same
  refusal in both stores.
- **Options** : A — méthode du type qui porte la donnée (domaine ou application), appelée par les deux stores ; B —
  classe de garde de l'application par famille (`PolicyStoreRules`, à créer), appelée par les deux stores ; C —
  contrôle dans le service applicatif avant l'appel au store.
- **Choix** : A : la règle suit la donnée (`.claude/rules/code-style.md` : validation au plus près du type) ; B
  ajoute une classe par famille sans gain ; C laisse un store appelé directement — parité, store tiers — sans contrôle,
  contraire à `policy-store-refusals` (« removed directly from a store »).
- **Forme retenue** : un contrôle sur un type de l'application ou du domaine est une méthode de ce type (instance quand
  la donnée est le récepteur, statique quand elle est lue par le store et passée en argument : `Optional` de la ligne
  courante, compte d'une portée). Quand la donnée est un type du domaine et que le refus est une exception de
  l'application (`KnowledgeStoreException`, `SnapshotConflictException`), la méthode est une méthode statique du port
  (`SpecificationKnowledgeStore`, `VersionedRequirementStore`), sur le précédent de `requireValidPage`. Chaque méthode
  est appelée par les deux stores et par un test de son module.
- **ADR** : voir D4.

### D2 : la forme du gate
- **Nature** : [DÉCISION] (Q2, répondue : table de faits et liste de dette ; plafond voir ci-dessous)
- **Exigences servies** : › A storage-independent refusal SHALL NOT be written in a store, › The refusals awaiting
  their move SHALL only decrease.
- **Choix** : un test d'architecture `PersistenceInvariantOwnershipTest` (paquet racine du module de
  tests d'architecture), textuel par nature (il compare des littéraux, `.claude/rules/architecture.md` : un message n'a
  pas de prise sur le bytecode), qui mesure comme la preuve de l'audit et compare à deux listes : `STORAGE_OWNED`, table
  de faits des refus propres au stockage, chacun avec sa catégorie (existence, conflit, collision) ; `AWAITING_A_MOVE`,
  liste de dette exacte, de plafond déclaré qui ne fait que baisser. Les listes nomment des messages, pas des classes :
  `ProductionClassListsArchitectureTest` ne les régit pas.
- **Plafond** : le mainteneur a voulu la clé dans `config/debt-counter-ratchets.properties`. Cette clé n'a pas pu être
  ajoutée sans affaiblir un gate existant : `ProductionClassListsArchitectureTest#everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows`
  exige que les clés du fichier soient exactement les compteurs de dette que déclare `KINDS`, et qu'un compteur de `KINDS`
  nomme un ADR accepté qui le cite par `TestClass.CHAMP`. Or cette liste nomme des messages, pas des classes (D2, plus
  haut), et Q4 écarte l'ADR. [DÉCISION] par défaut, réversible : `AWAITING_A_MOVE_CEILING` est une constante du test,
  égale à la taille de la liste, que le test compare dans les deux sens ; elle vaut 0 à la livraison. Une hausse est un
  diff du test, revu comme un fichier de gouvernance (justification de PR). Si le mainteneur tient à la clé de
  propriétés, il faut modifier `ProductionClassListsArchitectureTest` pour qu'un compteur de messages y entre sans ADR :
  ce n'est pas fait ici.
- **Résultat** : la liste de dette est vide à la livraison : les 31 messages remontés l'ont été dans ce lot, jamais en
  plusieurs commits à plafond décroissant. `AWAITING_A_MOVE` reste dans le test pour qu'un message indépendant du
  stockage, écrit un jour dans les deux stores, ait une place pour être reconnu comme dette plutôt que de
  casser le build sans recours.
- **Alternatives écartées** : un compteur seul (ne dit pas quel message) ; la revue seule (la dérive constatée est
  justement passée en revue).
- **ADR** : voir D4.

### D3 : la frontière entre indépendant et propre au stockage
- **Nature** : [DÉCISION] (Q3, répondue : la frontière proposée)
- **Exigences servies** : les trois.
- **Choix** : propre au stockage : ligne absente (`not found`, `does not exist`, `is not a portfolio member`),
  révision périmée ou état concurrent (`stale ... revision`, `snapshot state changed`, `active snapshot changed before
  activation`), collision d'identité ou d'unicité (`identity collision`, `already exists`, `already registered`,
  `already belongs to`, `already bound`), épuisement de séquence. Indépendant : pas de révision et de version, budgets
  (avec le compte lu en argument), monotonie, bornes temporelles, cohérence d'identité d'un remplacement, cible et
  version d'audit, portée immuable, états réservés à l'activation (`ACTIVE/RETIRED ...`, `only READY snapshots ...`),
  appartenance d'un objet lié au même projet (`belongs to another project`, l'objet lu en argument).
- **Cas arbitrés** : `policy pack must be active before adding an override` (décidable sur la valeur lue) est remonté
  (`PolicyConfiguration.Activation.requireActiveForOverride(Optional, PackId)`), de même que « belongs to another
  project » ; les deux messages de résultat de cycle de vie (`Lifecycle mutation applied`, `Idempotent lifecycle
  mutation was already applied`), qui ne sont pas des refus, sont écrits par le type de résultat
  (`ChangeLifecycleMutationPersistenceResult.applied` et `.alreadyApplied`).
- **Classification mesurée sur l'arbre du lot** (35 propres au stockage, table de faits `STORAGE_OWNED`) :

| Catégorie | Messages (préfixe commun aux deux stores) |
|---|---|
| ligne absente (14) | `policy activation does not exist`, `policy override does not exist`, `project is not a portfolio member`, `project not found for lifecycle mutation`, `... for specification version sequence`, `... for specification version`, `... for synchronization state`, `snapshot not found for composition state`, `... for external reference`, `... for traceability link`, `snapshot predecessor not found`, `specification version not found`, `specification version predecessor not found`, `snapshot has no specification version binding` |
| révision périmée ou état concurrent (6) | `stale saved view revision: expected`, `snapshot state changed: expected`, `active snapshot changed before activation`, `active snapshot state is inconsistent for project`, `snapshot predecessor does not match expected active snapshot`, `Expected lifecycle state` |
| collision d'identité ou d'unicité (14) | `policy pack already exists`, `saved view already exists`, `project identity collision`, `project root already registered by another identity`, `snapshot identity collision`, `entity version identity collision`, `specification version identity collision`, `external identity key already belongs to another MORPHEUS identity`, `external reference identity collision in snapshot`, `traceability link identity collision`, `snapshot business content collision`, `Idempotency key already belongs to a different command`, `snapshot already bound to another specification version`, `multiple CURRENT requirement versions for the same identity in one snapshot` |
| séquence épuisée (1) | `specification version sequence exhausted for project` |

- **Remontés (31)** : politiques 10 (pas de révision et de version, budgets de paquets actifs et de surcharges, cible
  et version d'audit, identité d'un remplacement, paquet actif avant une surcharge), vues enregistrées 5 (budget, pas de
  révision, identité, portée immuable, version enregistrée), fraîcheur de portfolio 1, état de synchronisation 3 (bornes
  `completedAt`, `attemptedAt`, `lastObservedChangeAt`), résultat de cycle de vie 2, contenu métier 3 (liaison à une
  version de spécification, appartenance au projet), connaissance de spécification 7 (états réservés à l'activation,
  prédécesseur du même projet, version de spécification liée au snapshot, état cible). Les familles de références
  externes, de traçabilité et de composition n'ont que des messages propres au stockage : rien à y remonter.
- **Divergence entre stores** : aucun des 66 messages n'a un texte différent d'un store à l'autre (le gate ne compare
  que des littéraux identiques ; un message qui divergerait n'y est pas commun, et le test de parité de sa famille le
  prend). Les deux stores contrôlent encore dans des ordres différents pour la même opération (par exemple
  `SavedViewStore.compareAndSet`, où la mémoire cherche avant de contrôler l'identité et SQLite l'inverse) : c'est
  un écart d'ordre préexistant, hors périmètre ; chaque store garde son ordre et les contrôles remontés y sont
  appelés au même endroit qu'avant.
- **ADR** : non concerné.

### D4 : pas d'ADR
- **Nature** : [DÉCISION] (Q4, répondue : pas d'ADR)
- **Choix** : aucun ADR : la décision contraint plusieurs modules (question 2 du filtre de `.claude/rules/adr.md`),
  mais son retour arrière ne casse ni données, ni contrat, ni garantie (question 3). Elle est tenue par le test (D2) et
  une ligne de `.claude/rules/architecture.md`.
- **Alternative** : un ADR, si le mainteneur veut en faire un contrat pour les auteurs de stores tiers.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| L'audit compte 66 messages ; l'un est un fragment de concaténation | `AUD-QUA-33` | `comm -12` relancé | 66 messages réels sur l'arbre du lot ; le gate lit les littéraux hors code et ignore le fragment |
| Lignes SQLite citées par l'audit : 750-754 ; la condition occupe 751-754 | `AUD-QUA-33` | `SqlitePolicyPackStore.java` | sans effet |
| Deux littéraux communs ne sont pas des refus | `MemoryChangeLifecycleMutationStore` | `SqliteChangeLifecycleMutationStore` | D3 |
| Cinq familles sur neuf n'ont pas de test de parité | quatre `*PersistenceParityTest` | familles du Contexte | chaque contrôle remonté est testé dans son module ; les tests de store existants prennent la parité |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| A storage-independent invariant SHALL give the same refusal in both stores | les trois scénarios | `PortfolioPersistenceParityTest`, `SavedViewPersistenceParityTest`, `SyncStatePersistenceParityTest` (à écrire), et un test unitaire par méthode remontée dans son module | existant pour deux, à écrire pour le reste |
| A storage-independent refusal SHALL NOT be written in a store | A rule is copied into both stores ; A refusal only the storage can decide | `PersistenceInvariantOwnershipTest` (violation plantée) | à écrire |
| The refusals awaiting their move SHALL only decrease | les deux scénarios | `PersistenceInvariantOwnershipTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/persistence-invariant-ownership.md` (à créer, gabarit de
  `docs/developer/specifications/README.md`) et sa ligne d'index sous « Persistance SQLite et stores ».
- `docs/developer/specifications/policy-store-refusals.md` : où l'ordre de contrôle est écrit.
- `.claude/rules/architecture.md` : la ligne de la règle et le nom du test.

## Questions ouvertes

Aucune. Q1 à Q4 de proposal.md sont tranchées par le mainteneur (D1 à D4), toutes par l'option recommandée. L'écart sur
le plafond de D2 (clé de propriétés impossible sans modifier `ProductionClassListsArchitectureTest`) est une décision par
défaut, réversible, signalée au mainteneur.
