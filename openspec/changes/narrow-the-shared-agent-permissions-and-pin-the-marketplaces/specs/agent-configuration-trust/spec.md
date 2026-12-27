# Spec delta : agent-configuration-trust

## Purpose

Borner ce que la configuration d'agent versionnée approuve sans question sur le poste d'un contributeur, et fixer le code tiers qu'elle
fait installer. Page durable : `/docs/developer/specifications/agent-configuration-trust.md`.

## ADDED Requirements

### Requirement: Une autorisation partagée nomme exactement la commande qu'elle approuve

Dans `.claude/settings.json`, une règle `allow` d'un outil shell NE DOIT PAS (MUST NOT) porter de joker ailleurs qu'en dernier mot, après
une espace. Une règle qui nomme un script DOIT (MUST) nommer un fichier présent dans le dépôt. Le build DOIT échouer et citer la règle
fautive sinon.

#### Scenario: Un joker placé avant le nom du script
- **GIVEN** la règle `Bash(powershell * scripts/*.ps1*)` dans `permissions.allow`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et cite cette règle

#### Scenario: Un joker collé au nom du script
- **GIVEN** la règle `Bash(bash scripts/validate-m21.sh*)`, sans espace avant le joker
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et cite cette règle

#### Scenario: Un script retiré du dépôt
- **GIVEN** une règle qui nomme un script absent du dépôt
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la règle et le script

#### Scenario: Une commande arbitraire qui cite un script autorisé
- **GIVEN** les autorisations partagées, et aucune autre
- **WHEN** un agent demande `powershell -Command "Get-Date" scripts/validate-m21.ps1`
- **THEN** Claude Code demande une confirmation

#### Scenario: Un validateur lancé sous sa forme documentée
- **GIVEN** les autorisations partagées, et aucune autre
- **WHEN** un agent lance un validateur autorisé sous la forme écrite dans la configuration, avec la version en argument
- **THEN** Claude Code l'exécute sans question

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
