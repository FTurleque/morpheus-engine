# Proposition : répéter avant le tag le gate d'installeur que le tag exécute

## Why

Deux tags ont été consommés sans produire de release. `docs/project/validation/VALIDATION_RELEASE_1.2.4.md` le consigne :
« Les tags `v1.2.2` et `v1.2.3` n'ont produit aucune release : le gate M28 du workflow a refusé l'installeur Windows. » La
lane nocturne, répétition de release comprise, était pourtant verte sur `main` avant `v1.2.3`. La raison se lit dans les
workflows : la répétition (`nightly.yml`, job `release-rehearsal`) exécute `validate-m20`, la CI (`ci.yml`) exécute
`validate-m28.ps1 -Version <version>`, et seul le workflow de release exécute
`validate-m28.ps1 -Version <version du tag> -BaseRef origin/main`. La commande qui décide d'une publication n'est donc
jamais exécutée avant que le tag existe. Un tag stable est immuable : chaque échec coûte un numéro de version.

## What Changes

- La répétition de release exécute, sur Windows, le gate M28 avec les arguments exacts du workflow de release.
- Un contrat de build compare l'invocation du gate dans `release.yml` et dans la répétition : elles ne peuvent plus diverger.
- La procédure de release exige une répétition verte sur le commit à taguer, lancée par `workflow_dispatch`.

## Type et parties touchées

Type : outillage. Parties : Distribution et CI ; Gates et preuves.

## Capabilities

### New Capabilities
- `release-gate-rehearsal` : ce qui doit avoir été exécuté sur un commit avant qu'il reçoive un tag de release.

### Modified Capabilities

Aucune. `gate-reachability` et `workflow-job-time-limit` s'appliquent au job modifié.

## Périmètre et exclusions

**Inclus :** `nightly.yml` (répétition), contrat de build, `docs/project/validation/RELEASE_QUALIFICATION.md`.

**Exclus :**
- L'installation de l'asset publié sur une machine propre et l'installeur lancé depuis PowerShell 7 : la validation 1.2.4
  les nomme comme non couverts ; ils demandent une machine ou un runner dédiés, à décider à part.
- La signature Authenticode : décision de licence ou de coût, hors spécification.
- L'immuabilité de la release côté GitHub : réglage du dépôt.

## Acteurs et surfaces concernés

Mainteneur ; CI.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Deux tags n'ont produit aucune release | existant vérifié | `VALIDATION_RELEASE_1.2.4.md`, « Chemin parcouru avant le tag » |
| La répétition exécute `validate-m20` | existant vérifié | `.github/workflows/nightly.yml`, job `release-rehearsal` |
| Le tag exécute le gate M28 avec `-BaseRef origin/main` | existant vérifié | `.github/workflows/release.yml`, étape « Run full M28 gate before release » |
| La CI exécute le gate M28 sans `-BaseRef` | existant vérifié | `.github/workflows/ci.yml`, étape « Run full M28 gate on Windows » |
| Ce que `-BaseRef` change dans le gate | question ouverte | à lire dans `scripts/validate-m28.ps1` avant les tâches |
| La cause exacte des deux refus | existant vérifié par leurs correctifs, non rejoué | commits de correction de l'installeur cités par la validation 1.2.4 |

## Impact

`.github/workflows/nightly.yml`, un test de contrat sous `morpheus-architecture-tests` (lecture par `WorkflowText`),
`RELEASE_QUALIFICATION.md`. Durée de la lane nocturne Windows allongée : `workflow-job-time-limit` à respecter.
ADR : non concerné.

## Questions ouvertes

- **`-BaseRef`** (à lever en tâche 1.1) : que compare le gate avec ce paramètre, et un commit de `main` non tagué peut-il
  l'exercer à l'identique ?
- **Coût** (mainteneur) : le gate M28 complet dure de l'ordre du quart d'heure d'après le commentaire de `ci.yml` ;
  l'ajouter à chaque nuit, ou seulement sur `workflow_dispatch` ?
