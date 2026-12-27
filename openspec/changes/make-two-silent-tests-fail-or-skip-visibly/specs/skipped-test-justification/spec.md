## ADDED Requirements

### Requirement: Un test propre à un système le déclare par une condition, jamais par un retour anticipé

Un test qui ne prouve quelque chose que sur un système d'exploitation DOIT (MUST) le déclarer par une condition de système
accompagnée de sa raison, pour que le rapport le montre sauté ailleurs. La suite d'architecture DOIT échouer, en nommant le
fichier et la ligne, quand une source de test quitte une méthode sans valeur sous une condition qui porte sur le système.

#### Scenario: Retour anticipé hors de Windows
- **GIVEN** une méthode de test dont la première instruction sort quand le système n'est pas Windows
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue, nomme le fichier et la ligne, et demande une condition de système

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
