# M25 — Policy Platform Architecture

M25 ajoute une plateforme de policy packs provider-neutral sans créer un moteur parallèle de vérité métier.

## Frontière

```text
CLI / MCP / HTTP
      |
      v
PolicyPackService ---------> PolicyPackStore ---------> Memory / SQLite V015
      |
      +-- configuration/versioning/CAS/audit

PolicyEvaluationService
      |
      v
PolicyFactResolver
      |
      +--> ConstraintEvaluationQueryService (M16)
      +--> ChangeTransitionEvaluationService (M14/M17 read-only)
      +--> QualityReportService
      +--> QueryExecutionService (M24)
```

Le moteur policy compose des services applicatifs existants. Il ne lit pas directement des tables métier et n’interprète pas le texte des contraintes.

## Packages

Application :

```text
com.morpheus.application.policy
  PolicyIds
  PolicyScope
  PolicyBudgets
  PolicyRule
  PolicyPack
  PolicyConfiguration
  PolicyEvaluation
  PolicyFactResolver
  DefaultPolicyFactResolver
  PolicyPackCodec
  PolicyPackService
  PolicyEvaluationService
  PolicyPublicViews
```

Port :

```text
com.morpheus.application.policy.PolicyPackStore
```

Adapters :

```text
MemoryPolicyPackStore
SqlitePolicyPackStore
MorpheusPolicyCli
MorpheusPolicyMcpTools
MorpheusPolicyApiService
MorpheusPolicyHttpRoutes
```

## Identités

```text
PolicyPackId        stable
PolicyPackVersionId immutable version occurrence
PolicyRuleId        stable rule identity
```

Les identités utilisent le `DomainIdentity` UUIDv7 canonique MORPHEUS.

`PolicyPackId != name`.

## Versioning

`PolicyPack.Definition` représente le head de configuration : nom, revision CAS, dernier numéro de version.

`PolicyPack.Version` est immuable :

```text
packId
versionId
versionNumber
name
rules[]
createdAt
```

Une update CAS réussie :

```text
revision n -> n+1
version  n -> n+1
```

et ajoute une version. Elle ne modifie aucune version historique.

## Règles

`PolicyRule.Config` est sealed :

```text
ConstraintGuard
LifecycleGuard
QualityThreshold
QueryAssertion
```

`PolicyRule.Kind` vérifie que le payload correspond exactement au kind.

Aucun :

```text
ScriptEngine
Class.forName
ProcessBuilder
Runtime.exec
SQL passthrough
provider-specific payload
```

n’appartient au modèle application policy.

## Fact resolver

`PolicyFactResolver` est read-only :

```java
PolicyEvaluation.Fact resolve(PolicyScope scope, PolicyRule rule);
```

`DefaultPolicyFactResolver` réutilise :

- M16 pour les contraintes ;
- M14/M17 pour transition-check ;
- les services qualité ;
- M24 pour `QUERY_ASSERTION`.

La métrique `FINDINGS` compte les constats du rapport qualité de gravité `WARNING` et au-delà
([constats comptés par une règle](specifications/policy-findings-metric.md)). Un code `INFO` ajouté au rapport ne change donc
le verdict d'aucune règle ; un code plus grave peut changer celui d'une règle `FINDINGS`. Les autres métriques nomment leur
population et n'en dépendent pas.

Il n’a pas de référence au `ChangeLifecycleMutationStore` ni au `ControlledChangeLifecycleMutationService`.

## Unknown semantics

```text
missing fact -> Fact.UNKNOWN
Fact.UNKNOWN -> Decision.UNKNOWN
```

Une garde (`CONSTRAINT_GUARD`, `LIFECYCLE_GUARD`) dont le changement est absent du snapshot `ACTIVE`, ou archivé par sa source, est un
fait manquant : `Fact.UNKNOWN`, sans preuve, avec la raison. Les autres règles sont évaluées ; seule une panne d'un store termine
l'évaluation. Détail : [`historical-change-reading`](specifications/historical-change-reading.md#une-garde-qui-nomme-un-changement-absent-ou-archivé-r6-r7).

Une règle qui lit le snapshot `ACTIVE` d'un projet qui n'en a pas est un fait manquant de même, `QUERY_ASSERTION` à portée projet comprise :
zéro ligne d'un projet jamais lu n'est pas une assertion tenue ([`named-entity-resolution`](specifications/named-entity-resolution.md)).

Un projet absent n'est pas un fait manquant : `PolicyEvaluationService` le refuse par `project not found` avant de lire les activations, pour
une évaluation comme pour un dry-run. Une portée portefeuille n'est pas vérifiée.

Aucun severity ne transforme UNKNOWN en BLOCK.

Un `FORCE_BLOCK` peut explicitement produire `effectiveDecision=BLOCK`, mais le résultat conserve :

```text
originalDecision=UNKNOWN
override.mode=FORCE_BLOCK
override.actor
override.reason
```

## Applicability

```text
APPLICABLE
NOT_APPLICABLE
UNKNOWN
```

Les guards contraintes/lifecycle/quality sont project-only en M25. Au scope portfolio, ils produisent `NOT_APPLICABLE`, donc n’inventent pas de fait agrégé.

Une QueryAssertion est applicable si le scope de sa `QueryDefinition` correspond exactement au `PolicyScope`.

## Evaluation

`PolicyEvaluationService` ne dépend que de :

```text
PolicyPackStore
PolicyFactResolver
```

Il ne possède aucune opération write.

Agrégation :

```text
BLOCK > UNKNOWN > WARN > PASS
```

Cette priorité rend un manque de preuve observable même si d’autres règles ne sont que warnings.

## Dry-run

`dryRun(scope, packId, versionId)` :

- charge une version immuable ;
- résout les faits ;
- applique les overrides correspondants lorsqu’ils existent ;
- produit un `Report(dryRun=true)` ;
- n’appelle aucune méthode de mutation du store.

Le test de contrat compare audit/activation/override avant/après pour verrouiller cette propriété.

## Overrides

Clé logique :

```text
scope + packId + ruleId
```

Configuration :

```text
mode
reason
actor
revision
updatedAt
```

CAS : la création attend revision `0`, les updates attendent la revision courante.

Un override n’efface jamais la décision source.

## Audit

`PolicyConfiguration.AuditRecord` est append-only et distinct de l’audit lifecycle M17.

Actions :

```text
CREATE
UPDATE
ACTIVATE
DEACTIVATE
PUT_OVERRIDE
REMOVE_OVERRIDE
```

L’audit décrit la configuration de gouvernance, pas une mutation métier.

Le journal ne fait que croître et n'est jamais lu en entier : `PolicyPackStore.listAudit(packId, PageRequest)` rend une
`PolicyAuditPage` (page, total, `hasMore`) dans l'ordre de `AuditRecord` — par instant, puis par identité — et le port
n'offre pas de lecture complète. HTTP, CLI et MCP rendent cette page avec le vocabulaire d'ADR-0151. Le magasin SQLite
suit `idx_policy_audit_pack_order (pack_id, at_key, id)` : `at_key` est l'instant en texte de largeur fixe (13 chiffres
de secondes, un point, 9 chiffres de nanosecondes), que la migration 21 calcule pour les lignes existantes, parce que
le texte de `at` (`Instant.toString()`) ne se trie pas par date quand la fraction varie en longueur. Aucune instruction
du produit ne supprime d'une table de journal.

## Persistence Memory

`MemoryPolicyPackStore` utilise des structures triées et des méthodes synchronisées. Versions et audit sont append-only.

## Persistence SQLite V015

Tables :

```text
policy_packs
policy_pack_versions
policy_pack_activations
policy_overrides
policy_audit
```

Migration 21 : `policy_audit.at_key` et `idx_policy_audit_pack_order`. Migration 27 : retrait de `idx_policy_audit_pack
(pack_id, at, id)`, que plus aucune lecture n'utilise ; `idx_policy_audit_pack_order` est le seul index du journal et sert
la page, le compte et la clé étrangère vers `policy_packs`.

Les payloads de versions sont encodés par `PolicyPackCodec`, codec binaire versionné + Base64. Il n’utilise ni Java serialization ni JSON arbitraire.

`QUERY_ASSERTION` délègue l’encodage de `QueryDefinition` au codec M24.

Chaque mutation SQLite :

1. mémorise `autoCommit` ;
2. ouvre une transaction ;
3. effectue le CAS ;
4. ajoute version/audit si CAS réussi ;
5. commit ou rollback ;
6. restaure `autoCommit`.

## Surface architecture

CLI : grammaire compacte vers les records typés.

MCP : JSON Schema 2020-12, `additionalProperties=false`, kinds/enums/budgets fermés.

HTTP : records request stricts Jackson, unknown/trailing tokens rejetés, CAS stale en HTTP 409.

Les trois adapters produisent `PolicyPublicViews`.

## Contrats machine

```text
contracts/public-surfaces.tsv
docs/developer/reference/openapi/morpheus-v1-policy-m25.yaml
```

Le manifeste définit READ/WRITE par intention. `policy.evaluate`, `policy.dry-run` et `policy.audit` sont READ.

## Budgets

```text
MAX_RULES_PER_PACK           128
MAX_ACTIVE_PACKS_PER_SCOPE    32
MAX_OVERRIDES_PER_SCOPE      256
MAX_PACK_NAME                160
MAX_RULE_DESCRIPTION         512
MAX_DRY_RUN_EVALUATIONS     4096
```

Les budgets sont vérifiés avant persistance/exécution partielle.

## Tests M25

Architecture module :

```text
PolicyPackContractTest
PolicyPersistenceParityTest
PolicyCodecAndBudgetContractTest
PolicyPlatformArchitectureTest
```

Adapters :

```text
MorpheusPolicyCliTest
MorpheusPolicyMcpToolsTest
MorpheusPolicyApiContractTest
```

Les tests couvrent versioning/CAS, UNKNOWN, overrides, dry-run no-write, codec déterministe, budget, Memory/SQLite parity/reopen, surface strictness et HTTP réel.

## Gate

Windows :

```powershell
scripts\validate.cmd m25 -Version <version>
```

Linux :

```bash
bash ./scripts/validate-m25.sh <version>
```

Le gate M25 compare à `origin/main` (repli `main`). Son acceptation, avec ADR-0093, a exigé le même SHA exécutable sur Windows + Linux.
