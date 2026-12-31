## ADDED Requirements

### Requirement: Une répétition demandée n'est ni annulée ni remplacée par une autre exécution

Une exécution de la répétition demandée à la main DOIT (MUST) avoir un groupe de concurrence qui n'appartient qu'à elle, y
compris quand elle est relancée. Les exécutions planifiées DOIVENT partager un groupe commun, sans annuler celle qui tourne. Le
build DOIT échouer quand le workflow donne le même groupe aux deux.

#### Scenario: Le cron arrive pendant une répétition
- **GIVEN** une répétition demandée pour le commit à taguer, en attente ou en cours
- **WHEN** l'exécution planifiée démarre
- **THEN** la répétition va à son terme et rend son verdict
- **AND** l'exécution planifiée s'exécute de son côté

#### Scenario: Deux répétitions demandées
- **GIVEN** une répétition demandée en cours
- **WHEN** une seconde est demandée sur un autre commit
- **THEN** aucune des deux n'est annulée ni remplacée

#### Scenario: Deux exécutions planifiées
- **GIVEN** une exécution planifiée encore en cours
- **WHEN** la suivante est déclenchée
- **THEN** la seconde attend la fin de la première, qui n'est pas annulée

#### Scenario: Groupe commun réintroduit
- **GIVEN** le workflow dont le groupe ne dépend plus de l'événement
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme le workflow, le groupe et les deux événements
