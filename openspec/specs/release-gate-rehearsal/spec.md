# release-gate-rehearsal Specification

## Purpose

Définir ce qui doit avoir été exécuté sur un commit avant qu'il reçoive un tag de release, pour qu'un tag ne soit plus
consommé par un refus évitable. Page durable : `/docs/developer/specifications/release-gate-rehearsal.md`.

## Requirements

### Requirement: La répétition de release exécute le gate d'installeur du tag

La répétition de release DOIT (MUST) exécuter, sur Windows, le gate d'installeur que le workflow de release exécute avant
de construire, avec les mêmes arguments, la version exceptée : la répétition passe la version que déclare le POM. Un échec
de ce gate DOIT faire échouer la répétition.

#### Scenario: Répétition sur un commit de main
- **GIVEN** un commit de `main` dont l'installeur est refusé par le gate du tag
- **WHEN** la répétition est lancée sur ce commit
- **THEN** elle échoue, et son journal porte le refus du gate

#### Scenario: Répétition verte
- **GIVEN** un commit que le gate accepte
- **WHEN** la répétition est lancée
- **THEN** elle passe, et son relevé nomme le gate exécuté et ses arguments

### Requirement: L'invocation du gate ne diverge pas entre la répétition et la release

Le build DOIT (MUST) comparer l'invocation du gate d'installeur, interpréteur compris, dans le workflow de release et dans
la répétition. Une différence autre que l'origine de la version DOIT faire échouer le build, qui nomme les deux fichiers et
ce qui diffère.

#### Scenario: Argument ajouté à la release seule
- **GIVEN** un argument ajouté à l'invocation du gate dans le workflow de release et pas dans la répétition
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme l'argument et les deux workflows
- **AND** le contrôle, sans cette violation plantée, a trouvé l'invocation dans chacun des deux fichiers

#### Scenario: Interpréteur différent
- **GIVEN** la répétition qui lance le gate par `pwsh` quand la release le lance par `powershell`
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme les deux interpréteurs

#### Scenario: Invocations alignées
- **WHEN** les deux invocations ne diffèrent que par l'origine de la version
- **THEN** le build passe

### Requirement: Un tag de release suit une répétition verte du même commit

La procédure de release DOIT (MUST) exiger, avant la création d'un tag `vX.Y.Z`, une répétition verte lancée sur le commit
exact à taguer, et le relevé de qualification de la release DOIT nommer cette exécution.

#### Scenario: Relevé de qualification
- **WHEN** le relevé de qualification d'une release est écrit
- **THEN** il nomme l'exécution de la répétition et le commit sur lequel elle a tourné, égal au commit tagué

#### Scenario: Commit différent
- **GIVEN** une répétition verte sur un commit antérieur à celui qui est tagué
- **WHEN** le relevé est relu
- **THEN** l'écart est visible, les deux identifiants de commit étant écrits
