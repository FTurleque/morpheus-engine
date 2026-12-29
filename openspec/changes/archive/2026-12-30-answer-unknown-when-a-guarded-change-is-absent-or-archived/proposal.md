# Proposition : une garde de politique rend UNKNOWN quand son changement est absent ou archivé

## Why

Une règle `CONSTRAINT_GUARD` rend `PASS` quand le changement qu'elle nomme n'est pas dans le snapshot `ACTIVE`, ou quand
sa source l'a archivé (AUD-QUA-42, sévérité Élevée). `DefaultPolicyFactResolver#constraint` ne distingue pas « ce
changement n'a aucune contrainte » de « ce changement n'a pas été observé » : une page vide donne
`no explicit blocking constraint observed`, sans preuve. `policy evaluate` sort alors en 0. L'archivage d'un changement
lui donne une identité nouvelle : une garde bloquante s'ouvre donc d'elle-même au premier archivage normal. ADR-0093
(décision 4) exige `UNKNOWN` quand l'information manque.

La règle `LIFECYCLE_GUARD` a le défaut inverse : elle lève une exception pour le même changement, et aucune règle d'aucun
pack de la portée n'est plus évaluée.

## What Changes

- **BREAKING** : `CONSTRAINT_GUARD` rend `UNKNOWN`, avec une raison qui dit si le changement est absent ou archivé, au lieu de
  `PASS`. `policy evaluate` et `policy dry-run` sortent en 4 (`STATE_ERROR`) au lieu de 0 dans ce cas, sauf override.
- `LIFECYCLE_GUARD` rend le même `UNKNOWN` au lieu de lever ; les autres règles de l'évaluation gardent leur résultat. En
  HTTP, la réponse passe de `409` à `200` avec la décision `UNKNOWN` ; en MCP, d'une erreur d'outil à un rapport.
- Ajout du résultat nommé `NamedChangeStanding` (`UNARCHIVED`, `ARCHIVED`, `ABSENT`) dans `morpheus-application`, lu par une
  méthode du port `SnapshotBusinessContentStore`. Le change `say-that-a-named-change-is-archived` (AUD-ARC-37) le réutilise.
- Un changement en cours sans contrainte garde `PASS`.

## Type et parties touchées

Type : fonctionnel.
Parties : Gouvernance et portefeuille ; Requêtes et analyse ; Socle applicatif ; Persistance ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `historical-change-reading` : deux exigences ajoutées, sur la réponse d'une garde qui nomme un changement absent ou
  archivé, et sur les autres règles de la même évaluation. Aucune exigence existante ne change.

## Périmètre et exclusions

**Inclus :** les règles `CONSTRAINT_GUARD` et `LIFECYCLE_GUARD`, évaluées par `evaluate`, `evaluatePack` et `dryRun`, sur les
trois surfaces ; le résultat `NamedChangeStanding` et sa lecture dans les deux stores.

**Exclus :**
- la réponse de `constraints evaluate`, `get_change_status` et `get_blocking_conditions` pour un changement archivé :
  change `say-that-a-named-change-is-archived`, qui dépend de celui-ci ;
- le refus d'une transition de cycle de vie demandée sur un changement archivé : inchangé, déjà exigé par
  `historical-change-reading` ;
- le refus d'un pack à sa création quand le changement nommé n'existe pas : un pack se définit avant ou sans projet
  (ADR-0093, scope posé à l'activation) ;
- la règle `QUERY_ASSERTION`. Elle peut nommer un changement, `changeId` étant un champ de requête : « contraintes de X, total = 0 »
  rend encore `PASS` quand X est absent ou archivé. Son résultat est celui d'une requête quelconque, sans changement désigné comme tel ;
  la limite est écrite dans `POLICY_PACKS.md` et dans les écarts de la page durable.

## Acteurs et surfaces concernés

| Surface | Lecture | Effet visible |
|---|---|---|
| CLI | `policy evaluate`, `policy dry-run` | décision `UNKNOWN`, code 4 |
| MCP | `evaluate_policies`, `dry_run_policy_pack` | décision `UNKNOWN` dans le rapport |
| HTTP local et distant | `POST /api/v1/policies/evaluate`, `POST /api/v1/policies/dry-run` | `200`, décision `UNKNOWN` |

Un pipeline qui s'appuyait sur le `PASS` d'une garde devenue caduque s'arrête : l'opérateur retire la règle, vise le bon
changement ou pose un override explicite.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Une page vide donne `PASS`, quel que soit le motif | existant vérifié | `DefaultPolicyFactResolver#constraint` |
| Les contraintes sont lues sur le contenu non archivé, sans vérifier que le changement existe | existant vérifié | `ConstraintEvaluationQueryService#evaluations` |
| `LIFECYCLE_GUARD` lève `KnowledgeStoreException` sur un changement absent | existant vérifié | `DefaultPolicyFactResolverEvaluationTest#aLifecycleGuardOnAChangeAbsentFromTheSnapshotIsRefusedByName` |
| L'exception d'une règle termine toute l'évaluation | existant vérifié | `PolicyEvaluationService#evaluateVersion`, sans interception |
| Information absente : `UNKNOWN` | exigence | ADR-0093, décision 4 et section Do |
| Un changement archivé reçoit une identité nouvelle | existant vérifié | `docs/developer/specifications/historical-change-reading.md`, Écarts connus |
| Étendre la réponse à `LIFECYCLE_GUARD` | proposition | le constat la cite comme le contre-exemple à ne pas suivre ; même ADR, même information manquante |

## Impact

- `morpheus-application` : `NamedChangeStanding` et `SnapshotBusinessContentStore` (paquet `store`),
  `ConstraintEvaluationQueryService` et son résultat (paquet `query`), `SnapshotTransitionEvaluations` (paquet
  `orchestration`), `DefaultPolicyFactResolver` (paquet `policy`).
- `morpheus-store-sqlite` : lecture ponctuelle d'une ligne de `snapshot_changes`, puis de `snapshot_business_content` si elle manque. Aucune migration.
- `morpheus-cli` : `MorpheusConstraintSemanticsCli` lit la page dans le nouveau résultat, sans changer sa sortie.
- Contrats : aucune ligne de `contracts/public-surfaces.tsv` ni d'OpenAPI ne change ; `UNKNOWN` et `reason` y existent.
- ADR : ADR-0093 est appliqué, pas modifié. Aucun ADR nouveau.
- Documentation : pages durables `historical-change-reading.md` et `policy-evaluation-cost.md`, `POLICY_PLATFORM.md`,
  `docs/user/POLICY_PACKS.md`, notes de version.

## Questions ouvertes

Aucune.
