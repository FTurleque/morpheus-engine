## ADDED Requirements

### Requirement: Un test cité par une page de spécification DOIT exister avec la méthode nommée

Une page de `docs/developer/specifications/` qui cite en code une classe de test DOIT (MUST) citer une classe du dépôt, et la
méthode accolée à cette classe DOIT y être déclarée. Une méthode citée seule (`#méthode`) DOIT être déclarée par au moins un
test. Un écart DOIT faire échouer le build en nommant la page, la ligne et la citation. Un nom qui ne désigne pas un test
DOIT figurer dans une liste, avec sa raison. Un contrôle qui ne lit rien DOIT échouer.

#### Scenario: Les pages de la révision courante citent des tests qui existent

- **GIVEN** des pages dont chaque classe et chaque méthode citées sont déclarées
- **WHEN** le contrôle est exécuté
- **THEN** il réussit et a lu au moins une classe, une méthode accolée et une méthode seule

#### Scenario: Une méthode accolée à sa classe a été renommée

- **GIVEN** une page qui cite `KeptTest#renamed`, ou un lien vers `KeptTest` suivi de `#renamed`, et une classe `KeptTest` sans cette méthode
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne, la classe et la méthode

#### Scenario: Une méthode est écrite après un alias

- **GIVEN** une page qui écrit `` `K` = `KeptTest` `` puis `K#renamed`, et une classe `KeptTest` sans cette méthode
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et la citation
- **AND** un alias que la page ne déclare pas fait échouer le contrôle

#### Scenario: Une méthode citée seule n'existe nulle part

- **GIVEN** une page qui cite `#gone` et aucun test Java ni Python qui déclare `gone`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et la méthode

#### Scenario: Une classe de test citée a disparu

- **GIVEN** une page qui cite `RemovedTest`, absente du dépôt et de la liste des mentions
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et la classe

#### Scenario: Une page raconte un test supprimé

- **GIVEN** une page qui cite un test supprimé et une mention de cette citation avec sa raison
- **WHEN** le contrôle est exécuté
- **THEN** la citation est admise pour cette page seulement
- **AND** une mention sans raison, ou que plus aucune page ne porte, fait échouer le contrôle

#### Scenario: Un bloc de code n'est pas une citation

- **GIVEN** une page dont un bloc de code clôturé contient `RemovedTest#holds`
- **WHEN** le contrôle est exécuté
- **THEN** ce texte n'est pas lu et ne fait pas échouer le contrôle

#### Scenario: Rien n'est lu

- **GIVEN** un dossier de spécifications sans aucune citation de test
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a rien jugé

### Requirement: Une page de spécification DOIT nommer un changement qui existe

Une cellule de la colonne du changement, dans une table de traçabilité de `docs/developer/specifications/`, qui annonce un
changement actif DOIT (MUST) écrire son nom en code, et ce nom DOIT être celui d'un changement actif. Un nom daté cité dans une
page DOIT être celui d'un dossier de `openspec/changes/archive/`. Un écart DOIT faire échouer le build en nommant la page, la
ligne et la mention.

#### Scenario: Aucune colonne du changement n'est lue

- **GIVEN** un dossier de spécifications sans table qui ait une colonne du changement
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a jugé aucune colonne

#### Scenario: Un changement actif est nommé

- **GIVEN** une table qui écrit « changement actif » suivi du nom en code d'un dossier de `openspec/changes/`
- **WHEN** le contrôle est exécuté
- **THEN** la mention est admise

#### Scenario: Un changement actif est anonyme

- **GIVEN** une table de traçabilité dont une cellule dit seulement « changement actif »
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page et la ligne

#### Scenario: Le changement a été archivé depuis

- **GIVEN** une table qui dit actif un changement dont le dossier est passé sous `openspec/changes/archive/`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le nom du dossier d'archive

#### Scenario: Un changement archivé n'existe pas

- **GIVEN** une page qui cite un nom daté absent de `openspec/changes/archive/`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le nom
