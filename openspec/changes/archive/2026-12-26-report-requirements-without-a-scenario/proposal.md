# Proposition : signaler les exigences sans scénario dans le rapport qualité

## Why

Sur un projet OpenSpec, le rapport qualité ne dit presque rien. Relevé du 25 décembre 2026 sur le dépôt MORPHEUS (jar
1.2.4, 471 exigences, 1 277 scénarios) : `findings=0 … tasks=0 taskCoverage=UNDEFINED_EMPTY_POPULATION acceptance=NO_CRITERIA`.
La raison est juste : le provider OpenSpec déclare les critères d'acceptation non supportés (« OpenSpec scenarios are not
automatically acceptance criteria »), et MORPHEUS ne convertit jamais un scénario en critère. Mais il existe un fait
observable, que le snapshot porte déjà et que le rapport ignore : chaque scénario référence son exigence
(`snapshot_scenarios.requirement_id`). Une exigence qu'aucun scénario ne référence est une exigence qu'on ne sait pas
vérifier ; c'est la première chose qu'un auteur de specs veut savoir. `QualityFindingCode` n'a aucun code pour cela.

## What Changes

- Le rapport qualité émet un constat `REQUIREMENT_WITHOUT_SCENARIO` pour chaque exigence courante sans scénario.
- Ses métriques portent la couverture des exigences par les scénarios, avec le même statut de mesure que les autres ratios.
- `quality` (CLI) et la route de diagnostics (HTTP) le rendent ; aucun scénario n'est présenté comme critère d'acceptation.

## Type et parties touchées

Type : fonctionnel. Parties : Requêtes et analyse ; CLI et câblage ; API HTTP locale et distante.

## Capabilities

### New Capabilities
- `requirement-scenario-coverage` : ce que le rapport qualité dit du lien entre exigences et scénarios, et ce qu'il s'interdit d'en déduire.

### Modified Capabilities

Aucune. `quality-report-traceability-cost` borne le coût du rapport ; ce changement doit le tenir sans le modifier.

## Périmètre et exclusions

**Inclus :** constat, métrique, sortie texte et JSON, OpenAPI.

**Exclus :**
- Toute conversion d'un scénario en critère d'acceptation : l'invariant reste entier.
- La qualité du scénario lui-même (étapes manquantes) : le provider la rapporte déjà par ses diagnostics.
- Une sévérité bloquante : le constat informe, il n'entre dans aucune décision de cycle de vie.

## Acteurs et surfaces concernés

Utilisateur de la CLI ; client HTTP ; packs de règles qui lisent le rapport (`PolicyRuntimeServices`).

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Aucun code de constat ne porte sur les scénarios | existant vérifié | `QualityFindingCode` |
| Un scénario référence son exigence | existant vérifié | colonne `requirement_id` de `snapshot_scenarios` |
| Un scénario n'est jamais un critère d'acceptation | exigence | README, « Ce que MORPHEUS ne confond jamais » ; `OpenSpecSpecificationContentReader#report` |
| Le rapport de ce dépôt ne porte aucun constat | existant vérifié | `quality`, jar 1.2.4, 25/12/2026 |
| OpenAPI n'énumère pas les codes de constat | existant vérifié | `getDiagnostics` répond par l'enveloppe `Success`, sans schéma ; seule la métrique de règle `ORPHAN_REQUIREMENTS` y figure |
| Le constat n'est pas bloquant | décision | invariant « UNKNOWN n'est jamais converti en BLOCKED » |

## Impact

- `morpheus-application` (paquet `quality`), `morpheus-cli` (`MorpheusQualityCli`), `morpheus-api`, OpenAPI.
- La métrique de règle `FINDINGS` compte tout constat : une règle existante sur elle peut changer de verdict (`design.md`, D2).
  Les autres métriques de règle ne bougent pas.
- ADR : non concerné (une valeur d'énumération ajoutée à un contrat de lecture).

## Questions ouvertes

Aucune : les réponses sont dans `design.md`, rubrique Questions ouvertes.
