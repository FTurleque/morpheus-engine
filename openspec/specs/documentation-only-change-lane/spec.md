# documentation-only-change-lane Specification

## Purpose

Définir quand la CI d'une pull request peut se limiter aux contrôles qui jugent la documentation, et ce qui la ramène à
la voie complète. Page durable : `/docs/developer/specifications/documentation-only-change-lane.md`.

## Requirements

### Requirement: Une pull request de documentation seule exécute la voie courte

Quand chaque fichier modifié par une pull request appartient à la liste déclarée des chemins documentaires, la CI DOIT
(MUST) exécuter le réacteur complet sur Linux et sur Windows, et PEUT ne pas exécuter le gate M28. Les contrôles requis par
la protection de branche DOIVENT garder leur nom et rendre un verdict.

#### Scenario: Une page de docs modifiée
- **GIVEN** une pull request qui ne modifie que `docs/user/CLI.md`
- **WHEN** la CI s'exécute
- **THEN** le gate M21 tourne sur Linux, `./mvnw clean verify` sur Windows, et le gate M28 ne tourne pas
- **AND** chaque contrôle requis porte son nom habituel et un verdict

#### Scenario: Un test d'architecture refuse la page
- **GIVEN** la même pull request, dont la page enfreint une règle documentaire
- **WHEN** la CI s'exécute
- **THEN** le contrôle échoue et la pull request ne peut pas être fusionnée

### Requirement: Le classement d'une pull request échoue fermé

La CI DOIT (MUST) exécuter la voie complète dès qu'un fichier modifié est hors de la liste déclarée, que la liste des
fichiers modifiés ne peut pas être établie ou est vide, ou que l'événement n'est pas une pull request. Un push sur `main` DOIT toujours
exécuter la voie complète.

#### Scenario: Un fichier Java parmi des pages
- **GIVEN** une pull request qui modifie dix pages et un fichier `.java`
- **WHEN** la CI s'exécute
- **THEN** la voie complète tourne

#### Scenario: Un workflow modifié
- **GIVEN** une pull request qui ne modifie que `.github/workflows/ci.yml`
- **WHEN** la CI s'exécute
- **THEN** la voie complète tourne

#### Scenario: Un script déplacé parmi les pages
- **GIVEN** une pull request qui ne fait que déplacer un fichier de `scripts/` vers `docs/`
- **WHEN** la CI s'exécute
- **THEN** la voie complète tourne, et le journal nomme l'ancien chemin

#### Scenario: Liste des fichiers indisponible
- **GIVEN** une pull request dont la comparaison avec sa base échoue
- **WHEN** la CI s'exécute
- **THEN** la voie complète tourne, et le journal dit pourquoi

#### Scenario: Fusion sur main
- **WHEN** une pull request de documentation seule est fusionnée et que le push sur `main` déclenche la CI
- **THEN** la voie complète tourne

### Requirement: La liste des chemins documentaires est déclarée une fois et gardée

La liste des chemins documentaires DOIT (MUST) être déclarée à un seul endroit, lu par le workflow. Elle NE DOIT PAS (MUST
NOT) contenir de chemin de source, de script, de configuration de build, de workflow, de contrat public ni de page lue par
le gate M28. Le build DOIT
échouer quand elle en contient un, en le nommant.

#### Scenario: Un chemin de source ajouté à la liste
- **GIVEN** la liste à laquelle `morpheus-cli/**` est ajouté
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme le chemin
- **AND** le contrôle, sans cette violation plantée, a lu une liste non vide

#### Scenario: Liste conforme
- **WHEN** la liste ne contient que des chemins de documentation
- **THEN** le build passe
