# Spec delta : public-payload-convergence

## ADDED Requirements

### Requirement: Un résultat de l'application montré par deux transports a une seule projection

Pour chaque résultat calculé par l'application que HTTP et MCP montrent avec la même forme, les clés, les valeurs et l'écriture d'une
valeur absente DOIVENT (MUST) être définies une fois, dans `morpheus-application`. Un adaptateur NE DOIT PAS (MUST NOT) en déclarer
une projection, hors d'une liste nommée où chaque entrée dit en quoi sa forme diffère. La liste des résultats partagés DOIT être
explicite et comprendre la fraîcheur, la complétude d'un changement et le constat de qualité.

#### Scenario: Fraîcheur sur deux transports
- **GIVEN** un projet synchronisé, puis un projet enregistré jamais synchronisé
- **WHEN** sa fraîcheur est lue par `GET /api/v1/projects/{projectId}/sync-status` et par `get_sync_status`
- **THEN** les deux réponses portent les mêmes clés, avec les mêmes valeurs hors de l'âge, qui dépend de l'instant

#### Scenario: Un adaptateur projette lui-même un résultat partagé
- **GIVEN** une classe de `morpheus-api` ou de `morpheus-mcp` qui déclare une méthode prenant un `SyncFreshness` et rendant sa projection
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe et la méthode

#### Scenario: Un résultat partagé que personne ne compare
- **WHEN** un résultat est ajouté à la liste sans que la comparaison des réponses l'exerce
- **THEN** la suite d'architecture échoue et nomme le type

#### Scenario: Les réponses ne changent pas
- **WHEN** les suites des adaptateurs et les transcriptions MCP sont rejouées après le déplacement
- **THEN** elles passent sans qu'une réponse attendue, le manifeste ou un document OpenAPI soit modifié

### Requirement: L'état d'un changement et son snapshot viennent d'une seule lecture

La réponse qui donne la complétude ou les conditions bloquantes d'un changement DOIT (MUST) porter l'identifiant du snapshot sur
lequel elles ont été calculées. Elle NE DOIT PAS (MUST NOT) relire le snapshot `ACTIVE` pour obtenir cet identifiant.

#### Scenario: Publication pendant la lecture
- **GIVEN** un changement présent dans le snapshot `ACTIVE` S1
- **WHEN** S2 est publié entre le calcul de la complétude et l'écriture de la réponse
- **THEN** la réponse porte S1 et les constats calculés sur S1
