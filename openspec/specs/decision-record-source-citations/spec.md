# decision-record-source-citations Specification

## Purpose

Garantir que les fichiers et les tests qu'un ADR en vigueur cite existent dans le dépôt, pour qu'un agent ou un relecteur qui suit la citation trouve la preuve annoncée. Page durable : [decision-record-source-citations](/docs/developer/specifications/decision-record-source-citations.md).

## Requirements

### Requirement: Un chemin cité par un ADR en vigueur existe dans le dépôt
Un chemin de fichier du dépôt écrit en span de code dans un ADR de `docs/architecture/adr/` DOIT (MUST) désigner un fichier ou un dossier existant. Un chemin sous `docs/project/` est un relevé daté et n'est pas jugé. Un écart DOIT faire échouer la suite d'architecture en nommant l'ADR, la ligne et le chemin.

#### Scenario: Le registre de la révision courante est admis
- **GIVEN** les ADR du registre de la révision courante
- **WHEN** la suite d'architecture les lit
- **THEN** chaque chemin cité se résout ou figure dans la liste des mentions avec sa raison, et le contrôle passe
- **AND** le nombre de citations examinées n'est pas nul

#### Scenario: Un fichier renommé sans l'ADR
- **GIVEN** un ADR qui cite un chemin de source qui n'existe plus
- **WHEN** la suite d'architecture lit le registre
- **THEN** elle échoue en nommant l'ADR, la ligne et le chemin
- **AND** aucun fichier n'est modifié

#### Scenario: Un chemin de relevé daté n'est pas jugé
- **GIVEN** un ADR qui cite un chemin sous `docs/project/` qui n'existe pas
- **WHEN** la suite d'architecture lit le registre
- **THEN** ce chemin n'est pas compté parmi les citations et ne fait pas échouer le contrôle

### Requirement: Un test cité par un ADR en vigueur existe avec la méthode nommée
Un nom de classe de test écrit en span de code dans un ADR de `docs/architecture/adr/` DOIT (MUST) être celui d'une classe de test du dépôt, et la méthode ou la constante qui le suit DOIT être déclarée dans cette classe. Un écart DOIT faire échouer la suite d'architecture en nommant l'ADR, la ligne et la citation.

#### Scenario: Une classe de test supprimée
- **GIVEN** un ADR qui cite une classe de test absente des sources de test
- **WHEN** la suite d'architecture lit le registre
- **THEN** elle échoue en nommant l'ADR, la ligne et la classe

#### Scenario: Une méthode de test renommée
- **GIVEN** un ADR qui cite une classe de test existante suivie d'une méthode qu'elle ne déclare pas
- **WHEN** la suite d'architecture lit le registre
- **THEN** elle échoue en nommant l'ADR, la ligne, la classe et la méthode

### Requirement: Une mention qui ne désigne pas une source est listée avec sa raison
Une citation non résolue mais légitime, un exemple de chemin ou une entrée d'archive, DOIT (MUST) figurer dans une liste exacte du contrôle avec une raison non vide. Une entrée sans raison, ou que plus aucun ADR ne porte, DOIT faire échouer la suite d'architecture.

#### Scenario: Une entrée périmée
- **GIVEN** la liste nomme une citation que son ADR ne porte plus, ou qui se résout désormais
- **WHEN** la suite d'architecture lit le registre
- **THEN** elle échoue en nommant l'entrée

#### Scenario: Une entrée sans raison
- **GIVEN** la liste nomme une citation avec une raison vide
- **WHEN** la suite d'architecture lit le registre
- **THEN** elle échoue en nommant l'entrée
