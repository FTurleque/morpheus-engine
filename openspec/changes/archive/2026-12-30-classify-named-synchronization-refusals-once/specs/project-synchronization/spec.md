# Spec delta : project-synchronization

## ADDED Requirements

### Requirement: Un refus nommé d'une synchronisation est un refus d'état sur chaque surface

Quand le cas d'usage de synchronisation refuse par une exception que l'application nomme, chaque surface DOIT (MUST) rendre un refus
d'état : code 4 `STATE_ERROR` par la CLI, 409 `STATE_CONFLICT` par HTTP, résultat d'outil en erreur par MCP, avec le message filtré
selon la surface. Aucune NE DOIT (MUST NOT) le compter comme erreur interne. Un refus antérieur à la publication DOIT laisser
l'`ACTIVE` en place ; un refus postérieur NE DOIT PAS la défaire.

#### Scenario: Collision d'identité par HTTP
- **GIVEN** un projet synchronisé dont le provider demande la continuité d'une identité vers une clé externe déjà liée à une autre
- **WHEN** `POST /api/v1/projects/{projectId}/sync` est appelé
- **THEN** la réponse est un 409 `STATE_CONFLICT` qui dit la collision, sans chemin du serveur
- **AND** le compteur d'erreurs internes HTTP n'augmente pas et le snapshot `ACTIVE` est inchangé

#### Scenario: Chaque refus sur les trois surfaces
- **GIVEN** la liste des refus nommés que la synchronisation peut lever : scan incomplet, lecture refusée, état dépassé par un autre écrivain, collision d'identité, continuité d'identité, validation du snapshot, provider non embarqué, baseline incohérente
- **WHEN** chacun survient pendant une synchronisation demandée par la CLI, par HTTP et par MCP
- **THEN** la CLI sort en 4, HTTP répond 409 et MCP rend un résultat d'outil en erreur, chacun avec le texte du refus

#### Scenario: Refus après la publication
- **GIVEN** une synchronisation qui publie un snapshot pendant qu'un autre écrivain déplace l'état
- **WHEN** l'écriture de l'état est refusée comme dépassée
- **THEN** la surface rend le refus d'état, et le snapshot publié par cet appel reste `ACTIVE`

#### Scenario: Échec imprévu
- **WHEN** une synchronisation échoue par une exception que l'application ne nomme pas
- **THEN** la CLI sort en 10 et HTTP répond 500, comme avant ce changement
