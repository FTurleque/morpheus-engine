# Policy Packs & Governance Automation — guide utilisateur M25

M25 permet de définir, versionner, activer et évaluer des politiques de gouvernance sans transformer du texte libre en code exécutable et sans confondre recommandation avec mutation métier.

## Principes

```text
constraint text != executable policy
UNKNOWN != BLOCKED
severity != blocking policy
policy recommendation != applied mutation
policy version != mutable latest
policy override != provenance erasure
dry-run != mutation
```

Une policy MORPHEUS est une configuration déclarative provider-neutral. Elle consomme des faits déjà possédés par MORPHEUS : contraintes M16, transitions lifecycle read-only M14/M17, métriques qualité et Query DSL M24.

## Policy pack et versions

Un pack possède une identité stable `PolicyPackId`. Son nom peut changer sans changer son identité.

Chaque mise à jour produit une nouvelle version immuable :

```text
PolicyPackId
  ├── version 1 / PolicyPackVersionId A
  ├── version 2 / PolicyPackVersionId B
  └── version 3 / PolicyPackVersionId C
```

Une activation choisit explicitement une version pour un scope projet ou portfolio. Il n’existe pas de « latest mutable » implicitement appliqué.

## Types de règles

M25 accepte quatre types fermés :

| Kind | Source de faits | Effet |
|---|---|---|
| `CONSTRAINT_GUARD` | évaluations de contraintes M16 | observe blocking/unknown, sans lire le texte comme code ; au-delà de 1 024 contraintes observées sans blocage, le fait est `UNKNOWN` (`EVALUATION_BUDGET_REACHED:1024`), jamais `PASS` (ADR-0093) ; `UNKNOWN` si le changement nommé est absent ou archivé |
| `LIFECYCLE_GUARD` | transition-check read-only | observe ALLOWED/BLOCKED/UNKNOWN/REQUIRES_INPUT ; `UNKNOWN` si le changement nommé est absent ou archivé |
| `QUALITY_THRESHOLD` | métriques qualité | compare une métrique déclarée à un seuil ; un ratio de couverture sur une population vide (aucune exigence, aucune tâche) est `UNKNOWN`, un comptage reste mesuré (ADR-0124) |
| `QUERY_ASSERTION` | Query DSL M24 | compare `totalMatches` à un seuil ; `UNKNOWN` si le projet n’a jamais été synchronisé |

Il n’existe pas de règle JavaScript, Groovy, SQL, nom de classe ou script arbitraire.

## Severity et décision

Severity d’une règle :

```text
INFO
WARNING
BLOCKER
```

Résultat d’évaluation :

```text
PASS
WARN
BLOCK
UNKNOWN
```

Un manque d’information reste `UNKNOWN`. MORPHEUS ne le convertit pas automatiquement en `BLOCK`.

Un échec de règle `BLOCKER` produit `BLOCK`. Un échec de règle `INFO` ou `WARNING` produit `WARN`.

### Une garde dont le changement est absent ou archivé

`CONSTRAINT_GUARD` et `LIFECYCLE_GUARD` nomment un changement par son identifiant. Quand la dernière publication ne le contient pas, ou
le contient comme archivé, la règle rend `UNKNOWN` et sa raison le dit :

```text
change <changeId> is absent from the ACTIVE snapshot: its constraints were not observed
change <changeId> is absent from the ACTIVE snapshot: its transition was not evaluated
change <changeId> is archived in the ACTIVE snapshot: an archived change is not evaluated as current work
```

Quand la publication a laissé des changements archivés de côté, la raison `absent` finit par leur nombre : le changement nommé est
peut-être l'un d'eux.

```text
; archived changes left out of this snapshot: <n>
```

Les autres règles sont évaluées normalement. Sans override, la décision du pack ne peut plus être `PASS` tant que la garde y est.

Archiver un changement OpenSpec lui donne un nouvel identifiant : une garde créée avant l'archivage nomme donc un changement
**absent**. Que faire :

- **le travail est terminé** : la garde n'a plus d'objet. Publier une version du pack sans elle (`policy pack update`), puis
  activer cette version (`policy activate`). `--rules` attend la liste **complète** des règles à garder ; reprendre leur `ruleId`
  conserve leurs overrides. Un pack garde au moins une règle : si la garde est la seule, désactiver le pack (`policy deactivate`,
  avec la révision que donne `policy activations`) ;
- **la garde vise un autre changement**, ou l'identifiant est faux : prendre le bon dans `morpheus changes list --project <projectId>`,
  mettre le pack à jour et activer la nouvelle version ;
- **le projet a changé depuis la dernière publication** : l'identifiant d'un changement vient d'une publication, on ne peut donc pas
  nommer un changement jamais synchronisé. S'il a été retiré puis remis dans les sources, lancer `morpheus sync --project <projectId>`,
  relire son identifiant dans `morpheus changes list`, puis évaluer de nouveau ;
- **la garde doit rester en place pour l'instant** : poser un override explicite (`DISABLE`, `FORCE_WARN` ou `FORCE_BLOCK`), avec son
  acteur et sa raison. Le rapport garde `originalDecision=UNKNOWN`.

Une règle `QUERY_ASSERTION` n'a pas cette protection. Une requête filtrée sur `changeId` ne lit que les changements en cours : une
assertion « contraintes du changement X, total égal à 0 » rend `PASS` quand X est absent ou archivé. Pour bloquer sur les contraintes
d'un changement, employer `CONSTRAINT_GUARD`.

## Overrides

Un override est explicite, versionné par révision CAS et audité :

```text
DISABLE
FORCE_WARN
FORCE_BLOCK
```

Il exige un acteur et une raison. Le résultat conserve toujours :

```text
originalDecision
+ override appliqué
= effectiveDecision
```

Ainsi un `UNKNOWN` forcé en `BLOCK` reste visible comme `originalDecision=UNKNOWN`.

## Dry-run

`policy dry-run` évalue une version donnée sans l’activer.

Il ne modifie :

- aucun snapshot ;
- aucun lifecycle ;
- aucune saved view ;
- aucune activation policy ;
- aucun override ;
- aucun audit de configuration.

Le dry-run est donc adapté à la revue d’un pack avant activation.

## CLI

Créer un pack :

```bash
morpheus --json policy pack create \
  --name "Governance" \
  --rules "new|No findings|QUALITY_THRESHOLD|BLOCKER|FINDINGS|LTE|0" \
  --actor alice \
  --reason "initial governance"
```

Lister :

```bash
morpheus --json policy pack list
```

Versions :

```bash
morpheus --json policy pack versions --id <policyPackId>
```

Mettre à jour avec CAS :

```bash
morpheus --json policy pack update \
  --id <policyPackId> \
  --expected-revision 1 \
  --name "Governance v2" \
  --rules "<ruleId>|No findings|QUALITY_THRESHOLD|BLOCKER|FINDINGS|LTE|0" \
  --actor alice \
  --reason "tighten governance"
```

Une révision obsolète échoue explicitement. Il n’y a pas de last-write-wins silencieux.

Activer une version :

```bash
morpheus --json policy activate \
  --id <policyPackId> \
  --version <policyPackVersionId> \
  --project <projectId> \
  --expected-revision 0 \
  --actor alice \
  --reason "enable governance"
```

Lister les activations d’un scope (`--project` ou `--portfolio`) :

```bash
morpheus --json policy activations --project <projectId>
```

Évaluer :

```bash
morpheus --json policy evaluate --project <projectId>
```

Évaluer un seul pack actif :

```bash
morpheus --json policy evaluate --project <projectId> --id <policyPackId>
```

Le code de sortie porte la décision de `evaluate` et de `dry-run` : `PASS` et `WARN` rendent `0`, `BLOCK` et `UNKNOWN` rendent `4` (`STATE_ERROR`). Le JSON est imprimé avec chaque décision. `UNKNOWN` n'est jamais un succès : la règle n'a pas pu être évaluée.

Un projet qui n'existe pas est refusé, sans décision ni JSON : code `3`, `project not found: <projectId>`, HTTP 404, erreur d'outil MCP. Un projet enregistré jamais synchronisé est évalué. `policy activate` et les overrides ne vérifient pas que le projet existe : `policy evaluate` le refuse ensuite.

Dry-run :

```bash
morpheus --json policy dry-run \
  --id <policyPackId> \
  --version <policyPackVersionId> \
  --project <projectId>
```

Override :

```bash
morpheus --json policy override put \
  --id <policyPackId> \
  --rule <ruleId> \
  --mode FORCE_WARN \
  --project <projectId> \
  --expected-revision 0 \
  --actor security-owner \
  --reason "temporary waiver"
```

Lister les overrides d’un scope, puis en retirer un (la révision attendue est celle de l’override, un retrait périmé échoue) :

```bash
morpheus --json policy override list --project <projectId>
morpheus --json policy override remove \
  --id <policyPackId> \
  --rule <ruleId> \
  --project <projectId> \
  --expected-revision 1 \
  --actor security-owner \
  --reason "waiver expired"
```

Audit :

```bash
morpheus --json policy audit --id <policyPackId>
morpheus --json policy audit --id <policyPackId> --offset 50 --limit 50
```

Le journal d'audit d'un pack ne fait que croître : la commande rend une **page**, pas le journal entier. La réponse
porte `offset`, `limit` (de 1 à 100, 50 par défaut), `totalMatches`, `hasMore` et `items`, dans l'ordre par instant
puis par identité. Tant que `hasMore` vaut `true`, relancez avec `--offset` augmenté de `--limit`. La route HTTP
`GET /api/v1/policy-packs/{id}/audit` et l'outil MCP `get_policy_audit` rendent la même page avec les paramètres
`offset` et `limit`.

## Grammaire CLI des règles

Les règles CLI sont séparées par `;;`.

Préfixe commun :

```text
id-or-new|description|KIND|SEVERITY|...
```

Exemples :

```text
new|No blocker|CONSTRAINT_GUARD|BLOCKER|<changeId>|IMPLEMENTING
new|Valid transition|LIFECYCLE_GUARD|BLOCKER|<changeId>|PROPOSED|SPECIFIED
new|No findings|QUALITY_THRESHOLD|BLOCKER|FINDINGS|LTE|0
new|No unresolved query rows|QUERY_ASSERTION|WARNING|<encodedQueryDefinition>|EQ|0
```

`QUERY_ASSERTION` utilise une `QueryDefinition` M24 encodée de façon déterministe. Ce champ n’accepte pas de SQL.

`FINDINGS` compte les constats du rapport qualité de gravité `WARNING` et au-delà. Un constat d'information (`INFO`), comme
`REQUIREMENT_WITHOUT_SCENARIO`, reste dans le rapport et n'y compte pas : la règle « No findings » ne bloque pas un projet
dont le seul constat est une exigence sans scénario. La valeur observée peut donc être inférieure au total
qu'affiche `morpheus quality`. Pour ne juger que les exigences sans lien, prenez la métrique `ORPHAN_REQUIREMENTS`.

## Scopes

Une policy activation cible exactement :

```text
PROJECT(ProjectSpecificationId)
```

ou :

```text
PORTFOLIO(PortfolioId)
```

Les règles projet-only (`CONSTRAINT_GUARD`, `LIFECYCLE_GUARD`, `QUALITY_THRESHOLD`) deviennent `NOT_APPLICABLE` sur un scope portfolio. `QUERY_ASSERTION` peut être projet ou portfolio si sa QueryDefinition possède le même scope.

## Budgets

```text
rules per pack          <= 128
active packs per scope  <= 32
overrides per scope     <= 256
pack name               <= 160 chars
rule description        <= 512 chars
dry-run evaluations     <= 4096 rules
```

Tout dépassement est rejeté explicitement.

## Persistence

Les policy packs utilisent le même layout de données MORPHEUS. SQLite reçoit la migration additive V015.

Les versions et audits sont append-only ; activations et overrides utilisent une révision CAS.

## Surfaces

M25 expose les mêmes intentions via :

- CLI `policy ...` ;
- MCP tools `*_policy_*` / `evaluate_policies` ;
- HTTP `/api/v1/policy-packs`, `/api/v1/policies`, `/api/v1/policy-overrides`.

La forme transport peut différer, mais toutes les surfaces appellent les mêmes services applicatifs.

## Mutation lifecycle

Une policy `BLOCK` ou `PASS` n’applique jamais une transition.

Pour modifier réellement le lifecycle, il faut toujours passer par le contrat M17 séparé avec `WRITE_CHANGE`, confirmation, `expectedRevision`, `idempotencyKey` et audit de mutation.
