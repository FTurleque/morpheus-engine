# Spec delta : http-failure-status-mapping

## MODIFIED Requirements

### Requirement: Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code

Le serveur local et chaque routeur qui enregistre son propre contexte DOIVENT (MUST) rendre : un refus nommé par
l'adaptateur avec son statut et son code ; une entité de projet introuvable en 404 `NOT_FOUND` ; une entrée invalide en 400
`BAD_REQUEST` ; un conflit d'état, de stockage ou d'historique publié en 409 `STATE_CONFLICT` ; tout autre échec en 500
`INTERNAL_ERROR`, sans texte de l'échec. Le corps est l'enveloppe d'erreur `v1`.

#### Scenario: Un conflit de stockage sous une route policy
- **GIVEN** un serveur local dont le store lève un conflit de stockage pendant une lecture de policy pack
- **WHEN** un client appelle `GET /api/v1/policy-packs`
- **THEN** la réponse est un 409 dont l'enveloppe porte le code `STATE_CONFLICT` et le texte filtré de l'échec
- **AND** rien n'est écrit dans la base par cette requête

#### Scenario: Un conflit d'historique publié sous un routeur
- **GIVEN** un routeur à contexte propre dont le service lève un conflit d'historique publié
- **WHEN** la requête échoue
- **THEN** la réponse est un 409 `STATE_CONFLICT`, comme sous une route du serveur local, et non un 500

#### Scenario: Un échec imprévu
- **GIVEN** un gestionnaire dont le service lève une exception d'exécution qu'aucune branche ne nomme
- **WHEN** la requête échoue
- **THEN** la réponse est un 500 `INTERNAL_ERROR` dont le texte ne contient ni le message ni le type de l'échec
- **AND** l'échec est compté une fois dans la famille de trace des erreurs internes HTTP

#### Scenario: Une méthode refusée
- **WHEN** un client appelle une route avec une méthode qu'elle ne sert pas
- **THEN** la réponse est un 405 `METHOD_NOT_ALLOWED` dont l'en-tête `Allow` égale les méthodes de la route

#### Scenario: Une entité de projet introuvable
- **GIVEN** un gestionnaire dont le service lève le refus applicatif d'un projet, d'un changement, d'une exigence ou d'une référence introuvable
- **WHEN** la requête échoue
- **THEN** la réponse est un 404 `NOT_FOUND` dont le texte nomme l'identifiant demandé

#### Scenario: Un policy pack inconnu garde sa réponse
- **WHEN** un client lit l'audit d'un policy pack inconnu
- **THEN** la réponse reste le 400 `BAD_REQUEST` que son document OpenAPI déclare
