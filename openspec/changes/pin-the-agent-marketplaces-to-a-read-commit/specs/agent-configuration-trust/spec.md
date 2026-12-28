# Spec delta : agent-configuration-trust

## Purpose

Fixer le code tiers que la configuration d'agent versionnée
fait installer. Page durable : `/docs/developer/specifications/agent-configuration-trust.md`.

## ADDED Requirements

### Requirement: Un marketplace déclaré par le dépôt est fixé à un commit relu

Chaque marketplace `git` ou `github` de `.claude/settings.json` DOIT (MUST) porter `ref`, le SHA complet en 40 chiffres hexadécimaux
minuscules d'un commit relu. Chaque plugin activé DOIT venir d'un marketplace déclaré. Le build DOIT échouer sinon. La page de
gouvernance DOIT dire la version minimale de Claude Code et, par marketplace, la date de la relecture.

#### Scenario: Un marketplace sans `ref`
- **GIVEN** un marketplace déclaré sans `ref`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le marketplace

#### Scenario: Une branche, une étiquette ou un SHA abrégé
- **GIVEN** un marketplace dont `ref` vaut `main`, une étiquette ou un SHA de 12 caractères
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le marketplace et la valeur

#### Scenario: Un plugin d'un marketplace non déclaré
- **GIVEN** un plugin activé dont le marketplace n'est pas déclaré
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le plugin

#### Scenario: La branche du marketplace avance
- **GIVEN** un marketplace fixé à un commit et une version de Claude Code qui accepte un SHA
- **WHEN** le propriétaire pousse un nouveau commit et le contributeur met ses marketplaces à jour
- **THEN** le contenu chargé reste celui du commit fixé
