## ADDED Requirements

### Requirement: Un interdit d'appel sur le bytecode refuse aussi la référence

Une règle de la suite d'architecture qui interdit d'appeler une méthode ou un constructeur DOIT (MUST) refuser aussi sa
référence (`Type::methode`, `Type::new`). La suite DOIT échouer, en nommant le fichier et la ligne, quand un interdit
est écrit avec une condition qui n'examine que les appels, ou quand une condition écrite à la main lit les appels sans les
références et n'est pas nommée avec sa raison.

#### Scenario: Interdit écrit avec une condition limitée aux appels
- **GIVEN** une règle « aucune classe » ajoutée à la suite
- **WHEN** elle emploie une condition qui n'examine que les appels
- **THEN** la suite échoue, nomme le fichier et la ligne, et indique la condition sur les accès

#### Scenario: Obligation d'appeler
- **GIVEN** une règle qui exige qu'une classe appelle une méthode
- **WHEN** elle emploie une condition limitée aux appels
- **THEN** le contrôle l'accepte

#### Scenario: Forme seulement citée
- **WHEN** la condition limitée aux appels n'apparaît que dans un commentaire ou dans une chaîne
- **THEN** le contrôle ne la refuse pas

#### Scenario: Exception devenue inutile
- **GIVEN** une condition écrite à la main, nommée comme exception avec sa raison
- **WHEN** elle lit désormais les références, ou n'existe plus
- **THEN** la suite échoue et demande de retirer l'exception
