# Proposition : garder une répétition de release demandée à l'abri des autres exécutions

## Why

La procédure de release exige une répétition verte du commit à taguer, lancée à la main sur `nightly.yml`. Toutes les exécutions de
ce workflow partagent un seul groupe de concurrence. GitHub n'y garde qu'une exécution en attente : une répétition qui attend est
annulée dès qu'un cron ou un autre lancement arrive (AUD-DEP-47). Aucun tag ne part à tort, mais la publication perd le temps
d'une répétition, dont la jambe Windows a une limite de 150 minutes.

## What Changes

- Une exécution demandée à la main a un groupe de concurrence à elle : elle démarre sans attendre et rien ne la remplace.
- Les exécutions planifiées gardent un groupe commun : deux nocturnes ne se chevauchent pas.
- Un test de contrat tient cette clé.

## Type et parties touchées

Type : outillage (CI). Parties : Distribution et CI ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `release-gate-rehearsal` : une répétition demandée n'est ni annulée ni remplacée par une autre exécution (ADDED).

## Périmètre et exclusions

**Inclus :** le bloc `concurrency` de `.github/workflows/nightly.yml`, son contrat, la procédure de release.

**Exclus :**
- La reprise d'une exécution après une panne d'infrastructure : changement `retry-a-nightly-lane-that-failed-on-infrastructure`, qui
  touche le même workflow. Les deux sont indépendants et s'archivent dans n'importe quel ordre.
- Les groupes de `ci.yml`, `codeql.yml` et `security.yml`, déjà tenus par commit ou par exécution.
- Le contenu des jobs de la répétition.

## Acteurs et surfaces concernés

La personne qui publie une release. Aucune surface CLI, MCP ou HTTP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Un seul groupe pour toutes les exécutions, sans annulation de celle qui tourne | existant vérifié | `.github/workflows/nightly.yml`, bloc `concurrency` |
| Une seule exécution en attente par groupe | existant vérifié | commentaire de `ci.yml` ; documentation de GitHub Actions sur la concurrence |
| La procédure demande une exécution lancée à la main sur le commit exact | existant vérifié | `docs/project/validation/RELEASE_QUALIFICATION.md`, « Avant le tag » |
| Aucun test ne fixe ce groupe | existant vérifié | recherche dans `morpheus-architecture-tests` |
| Un groupe par exécution demandée, un groupe commun pour le cron | proposition à valider | action de l'audit |

## Impact

- `nightly.yml`, `ReleaseGateRehearsalContractTest`, page durable et procédure de release.
- Une nocturne et une répétition peuvent tourner ensemble : plus de runners occupés et plus de téléchargements Maven simultanés.
- Aucun contrat public, aucune rupture du produit. ADR : non concerné.

## Questions ouvertes

Aucune.
