## ADDED Requirements

### Requirement: Un test propre à un système le déclare par une condition, jamais par un retour anticipé

Un test propre à un système d'exploitation DOIT (MUST) le déclarer par une condition de système et sa raison, pour que le rapport
le montre sauté ailleurs. La suite d'architecture DOIT échouer, en nommant le fichier et la ligne, quand un `if` d'une source de
test nomme le système et qu'une de ses branches finit par quitter la méthode sans valeur, ou qu'il termine une méthode de test sans
autre branche. Le reste, dont la présence de la raison, relève de la revue.

#### Scenario: Retour anticipé hors de Windows
- **GIVEN** une méthode de test dont la première instruction sort quand le système n'est pas Windows
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue, nomme le fichier et la ligne, et demande une condition de système

#### Scenario: Preuve enfermée dans une condition
- **GIVEN** une méthode de test qui se termine par un `if` nommant Windows, sans autre branche
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le fichier et la ligne

#### Scenario: Test déclaré pour Windows, exécuté sous Linux
- **GIVEN** un test qui déclare par une condition ne valoir que sous Windows, avec sa raison
- **WHEN** le réacteur est vérifié sous Linux
- **THEN** le rapport le montre sauté avec cette raison, et le saut est accepté

#### Scenario: Test déclaré pour Windows, exécuté sous Windows
- **GIVEN** le même test
- **WHEN** le réacteur est vérifié sous Windows
- **THEN** il s'exécute, et un hook qui laisse passer une commande destructive le fait échouer

#### Scenario: Choix d'une valeur selon le système
- **GIVEN** une aide de test qui rend un interpréteur différent selon le système
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle est acceptée : elle rend une valeur et n'interrompt aucune preuve
