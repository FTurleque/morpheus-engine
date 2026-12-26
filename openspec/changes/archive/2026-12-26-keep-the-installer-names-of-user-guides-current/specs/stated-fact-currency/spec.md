## ADDED Requirements

### Requirement: Un nom d'installeur cité par un guide utilisateur actif DOIT porter la version du POM racine

Tout nom de fichier d'installeur ou d'archive de distribution de MORPHEUS cité par une page active de `docs/user/` DOIT
(MUST) porter la version que déclare le POM racine. Une page qui en cite un d'une autre version DOIT faire échouer le
build, qui nomme la page, la ligne et la version lue. Les guides de mise à niveau et les notes de version, exemptés par leur
nom, NE DOIVENT PAS (MUST NOT) être lus par ce contrôle.

#### Scenario: Guide à la version courante
- **GIVEN** un guide actif qui cite l'installeur Windows et l'archive Linux à la version du POM
- **WHEN** la suite de build s'exécute
- **THEN** elle passe

#### Scenario: Guide resté à une version passée
- **GIVEN** un guide actif qui cite `MORPHEUS-1.0.0-windows-x64-setup.exe` alors que le POM déclare une autre version
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme la page, la ligne et `1.0.0`

#### Scenario: Guide de mise à niveau
- **GIVEN** un guide de mise à niveau qui cite l'installeur de la version qu'il décrit
- **WHEN** la suite de build s'exécute
- **THEN** ce guide n'est pas lu, et le contrôle passe

#### Scenario: Aucun nom d'installeur trouvé
- **GIVEN** des pages actives dont aucune ne cite de nom d'installeur
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue : le contrôle ne passe pas sur un ensemble vide
