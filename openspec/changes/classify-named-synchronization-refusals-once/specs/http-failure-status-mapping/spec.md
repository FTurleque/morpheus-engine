# Spec delta : http-failure-status-mapping

## ADDED Requirements

### Requirement: Un refus nommé par l'application appartient à une famille que les transports classent déjà

Toute exception déclarée dans `morpheus-application` DOIT (MUST) descendre d'une entrée invalide (`IllegalArgumentException`), d'un
refus d'état (`IllegalStateException`) ou d'une panne du store (`KnowledgeStoreException`), hors d'une liste nommée où chaque entrée
dit sa raison. Un transport NE DOIT PAS (MUST NOT) énumérer des refus pour leur donner la réponse de leur famille. La suite
d'architecture DOIT échouer en nommant l'exception fautive.

#### Scenario: Un refus ajouté hors famille
- **GIVEN** une exception de `morpheus-application` qui étend directement `RuntimeException` et que la liste ne nomme pas
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue, nomme l'exception et rappelle les trois familles
- **AND** elle échoue aussi quand une entrée de la liste n'est plus nécessaire

#### Scenario: Un refus ajouté dans sa famille
- **GIVEN** un refus d'état nouveau, levé par la synchronisation d'un projet
- **WHEN** la CLI, HTTP et l'outil `sync_project` le reçoivent
- **THEN** il est rendu 4, 409 et résultat d'outil en erreur, sans modification d'un adaptateur

#### Scenario: Un code propre garde sa priorité
- **GIVEN** une mise à jour de policy pack dont la révision attendue est périmée
- **WHEN** un client l'envoie
- **THEN** la réponse reste un 409 `REVISION_CONFLICT`
