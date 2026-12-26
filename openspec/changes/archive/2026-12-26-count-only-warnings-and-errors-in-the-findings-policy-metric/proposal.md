# Proposition : ne compter que les avertissements et les erreurs dans la métrique de règle FINDINGS

## Why

La métrique `FINDINGS` d'une règle `QUALITY_THRESHOLD` compte `totalFindings`, donc aussi les constats de gravité `INFO`.
La règle d'exemple « No findings » (`FINDINGS LTE 0`) bloque alors un projet pour un constat qui informe seulement :
`REQUIREMENT_WITHOUT_SCENARIO`, mais aussi `DECISION_JUSTIFICATION_UNAVAILABLE`, émis pour toute décision de conception, et
`CHANGE_COMPLETENESS_PARTIALLY_OBSERVABLE`. Chaque code `INFO` ajouté au rapport peut faire passer une règle existante de
`PASS` à `BLOCK`. Le mainteneur a décidé le 2026-12-26 que les informations ne comptent plus.

## What Changes

- **Changement visible** : `FINDINGS` compte les constats de gravité `WARNING` et au-delà. Une règle existante peut passer de
  `BLOCK` à `PASS` ; une règle qui exigeait un minimum de constats peut faire l'inverse.
- `totalFindings` du rapport qualité, ses constats et ses répartitions ne changent pas.

## Type et parties touchées

Type : fonctionnel. Parties : Gouvernance et portefeuille ; Requêtes et analyse.

## Capabilities

### New Capabilities
- `policy-findings-metric` : quels constats du rapport qualité la métrique `FINDINGS` d'une règle compte.

### Modified Capabilities

Aucune. Aucune exigence de `openspec/specs/` ne nomme `FINDINGS` ; `requirement-scenario-coverage` fixe le constat et non
son effet sur une règle.

## Périmètre et exclusions

**Inclus :** la valeur observée de `FINDINGS`, le guide des packs, le guide de mise à niveau 1.2.5, la description OpenAPI.

**Exclus :**
- Les autres métriques de règle : elles nomment leur population et ne dépendent pas de la gravité.
- La gravité d'un code de constat, et un seuil de gravité réglable par règle.
- Les audits de politique déjà enregistrés : ils gardent la valeur observée à leur date.

## Acteurs et surfaces concernés

L'auteur d'un pack de règles, par la CLI, MCP, HTTP local et distant. Les quatre passent par `DefaultPolicyFactResolver` :
aucun argument, champ ni ligne de `contracts/public-surfaces.tsv` ne change.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| `FINDINGS` vaut `totalFindings` | existant vérifié | `DefaultPolicyFactResolver#quality` ; `QualityThresholdFactTest` |
| Le rapport porte la répartition par gravité, dont la somme est le total | existant vérifié | `QualityReportMetrics#findingsBySeverity` et son constructeur |
| Aucun ADR ni spec consolidée ne fixe l'ancien comportement | existant vérifié | recherche de `FINDINGS` dans `docs/architecture` et `openspec/specs`, 26/12/2026 : aucune occurrence ; ARCH-0124 fixe les constats, pas leur compte par une règle |
| Les informations ne comptent plus, celles des autres codes comprises | décision | mainteneur, 26/12/2026 |

## Impact

- `morpheus-application` : `QualityReportMetrics`, `DefaultPolicyFactResolver`.
- `docs/user/POLICY_PACKS.md`, `docs/developer/POLICY_PLATFORM.md`, `docs/user/UPGRADE_1_2_5.md`, OpenAPI M25 (description).
- ADR : non concerné, le filtre de `.claude/rules/adr.md` répond non à la troisième question (aucune donnée à migrer).

## Questions ouvertes

Aucune.
