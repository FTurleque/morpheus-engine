# Proposition : exécuter une voie courte pour les pull requests de documentation seule

## Why

Une pull request qui ne touche qu'un fichier Markdown paie la CI complète. `ci.yml` n'a qu'un job `verify`, sur Linux et
Windows, sans filtre de chemins : la jambe Linux exécute le gate M21 (`validate-m21.sh`), la jambe Windows le gate M28
complet, installeurs compris. Relevé du 25 décembre 2026 (`gh run list`) : la CI de la PR `docs/release-1.2.4-published` a
duré 27 minutes, celle des PR de code 40 à 42 minutes. Sur les 60 jours précédents, 105 des 529 commits sont de type
`docs`. Or ce qui juge un texte, ce sont les tests de `morpheus-architecture-tests`, qui lisent la documentation, les ADR
et les artefacts OpenSpec ; l'installeur Windows, lui, ne dépend pas d'une page de `docs/`.

## What Changes

- La CI classe chaque pull request : « documentation seule » quand tous ses fichiers modifiés appartiennent à une liste
  déclarée de chemins documentaires, « complète » sinon.
- Une pull request « documentation seule » garde la jambe Linux entière et, sur Windows, exécute les tests des scripts et
  `./mvnw clean verify` à la place du gate M28 et de ses deux installeurs.
- Le classement échoue fermé : un fichier hors liste, une liste de fichiers illisible ou vide, ou un événement autre
  qu'une pull request donnent la voie complète.
- Les noms des contrôles restent les mêmes, pour que la protection de branche continue de les exiger.
- Un push sur `main` exécute toujours la voie complète.

## Type et parties touchées

Type : outillage. Parties : Distribution et CI ; Gates et preuves.

## Capabilities

### New Capabilities
- `documentation-only-change-lane` : quand la CI d'une pull request peut se limiter aux contrôles qui jugent la
  documentation, et ce qui l'en empêche.

### Modified Capabilities

Aucune. `gate-reachability` exige que tout gate reste exécuté quelque part : il l'est, sur `main` et sur toute PR de code.

## Périmètre et exclusions

**Inclus :** `ci.yml`, la liste des chemins documentaires, le script de classement et ses tests, le contrat de build. Le
gain se limite au gate M28 de la jambe Windows ; sa mesure sur une vraie pull request se fait après la fusion.

**Exclus :**
- `MORPHEUS Security` et `MORPHEUS CodeQL`, workflows distincts, inchangés.
- La reprise automatique des échecs d'infrastructure de la lane nocturne : sujet distinct.
- Toute réduction de la CI d'une PR de code.

## Acteurs et surfaces concernés

Mainteneur ; CI ; protection de la branche `main`.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| `ci.yml` n'a aucun filtre de chemins | existant vérifié | `.github/workflows/ci.yml` |
| Une PR de documentation a duré 27 minutes | existant vérifié | `gh run list`, 25/12/2026 |
| 105 commits `docs` sur 529 en 60 jours | existant vérifié | `git log --since="60 days ago"`, 25/12/2026 |
| Des tests d'autres modules et des scripts lisent `docs/` | existant vérifié | tests Python de `scripts/tests/`, `morpheus-api` ; la voie courte exécute le réacteur entier |
| `validate-m28` lit `docs/user/MCP_CLIENTS.md` | existant vérifié | `scripts/validate-m28.sh` |
| La CI lance `./mvnw clean verify` sur Linux et Windows à chaque pull request | existant vérifié | GEN-0133, point 4 |
| La protection de branche exige les contrôles `exact-head` | existant vérifié | `docs/project/governance/ROADMAP.md`, « Politique de branches » ; noms énumérés par `AuditHardeningWorkflowContractTest` |
| Le classement échoue fermé | décision | un doute sur la nature d'une PR ne doit jamais alléger sa preuve |

## Impact

`.github/workflows/ci.yml` et les commentaires de `nightly.yml` et `release.yml` qui le décrivent,
`config/documentation-only-paths.txt`, `scripts/classify-pull-request-lane.py`, un test de contrat sous
`morpheus-architecture-tests`, `docs/developer/BUILD_AND_TEST.md`, `scripts/README.md`, `.claude/rules/build.md`. ADR : non concerné, GEN-0133
reste respecté sur les deux systèmes.

## Questions ouvertes

Aucune : les réponses sont dans `design.md`, rubrique Questions ouvertes.
