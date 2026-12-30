# Spec delta : agent-configuration-trust

## Purpose

Borner ce que la configuration d'agent versionnée approuve sans question sur le poste d'un contributeur. Page durable : `/docs/developer/specifications/agent-configuration-trust.md`.

## ADDED Requirements

### Requirement: Une autorisation partagée nomme exactement la commande qu'elle approuve

Dans `.claude/settings.json`, une règle `allow` d'un outil shell NE DOIT PAS (MUST NOT) porter de joker ailleurs qu'en dernier mot, après
une espace et le nom d'un script du dépôt. Une règle qui nomme un script DOIT (MUST) nommer un fichier présent dans le dépôt. Le build DOIT échouer et citer la règle
fautive sinon.

#### Scenario: Un joker placé avant le nom du script
- **GIVEN** la règle `Bash(powershell * scripts/*.ps1*)` dans `permissions.allow`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et cite cette règle

#### Scenario: Un joker collé au nom du script
- **GIVEN** la règle `Bash(bash scripts/validate-m21.sh*)`, sans espace avant le joker
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et cite cette règle

#### Scenario: Un joker qui ne suit pas un script
- **GIVEN** la règle `Bash(powershell -Command *)`, dont le joker est le dernier mot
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
