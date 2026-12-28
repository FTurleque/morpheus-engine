## ADDED Requirements

### Requirement: Un lecteur du contenu archivé est nommé avec sa raison

Les classes qui lisent le contenu entier d'un snapshot, changements archivés compris, DOIVENT (MUST) être nommées avec la raison de
chacune. Une classe non nommée qui appelle cette lecture, ou la transmet en référence de méthode, DOIT faire échouer le build.
Une classe nommée qui ne l'emploie plus DOIT le faire échouer jusqu'à son retrait de la liste.

#### Scenario: Lecture transmise en référence de méthode
- **GIVEN** une classe de production absente de la liste
- **WHEN** elle transmet la lecture du contenu entier en référence de méthode, sans l'appeler
- **THEN** la suite d'architecture échoue et nomme la classe

#### Scenario: Lecture appelée directement
- **GIVEN** une classe de production absente de la liste
- **WHEN** elle appelle la lecture du contenu entier
- **THEN** la suite d'architecture échoue et nomme la classe

#### Scenario: Lecteur nommé qui emploie une référence
- **GIVEN** une classe nommée dont le seul usage de cette lecture est une référence de méthode
- **WHEN** la suite vérifie que chaque classe nommée lit encore le contenu entier
- **THEN** la classe est acceptée

#### Scenario: Lecteur nommé devenu inutile
- **GIVEN** une classe nommée qui n'emploie plus cette lecture
- **WHEN** la suite s'exécute
- **THEN** elle échoue et demande de retirer la classe de la liste
