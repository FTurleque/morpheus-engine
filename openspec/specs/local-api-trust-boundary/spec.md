# local-api-trust-boundary Specification

## Purpose

State which callers the local HTTP API trusts, how it tells them from other accounts of the host, and what the operator is told about that boundary. Durable page: `docs/developer/specifications/local-api-trust-boundary.md`.

## Requirements

### Requirement: The trust boundary of the local API is stated to the operator
`SECURITY.md` and the user guide of `morpheus api` MUST state which accounts of the host the local API trusts, what an untrusted local account can and cannot do through it, and how this boundary relates to the protection of the database against other accounts.

#### Scenario: The operator reads the security policy
- **GIVEN** `SECURITY.md` and the user guide of `morpheus api`
- **WHEN** an operator looks for who may call the local API
- **THEN** both state the boundary decided for the local API and name what it protects

### Requirement: The local API refuses a request that does not carry the local capability
The local server MUST refuse, before any route is served, a request that does not carry the capability of the running process, with a named error code and no change to the database. The capability MUST be written to a file of the data directory readable by the account running MORPHEUS alone, and MUST change at every start.

#### Scenario: A request from another account without the capability
- **GIVEN** a running local server and a client that does not hold the capability file
- **WHEN** the client sends `POST /api/v1/projects` with a workspace path
- **THEN** the server answers with a named refusal and no project is registered
- **AND** the database is unchanged

#### Scenario: A request from the operator's client with the capability
- **GIVEN** a running local server and a client of the operator account that reads the capability file
- **WHEN** it sends the same request with the capability
- **THEN** the request is served as before

#### Scenario: The capability file is private and renewed
- **GIVEN** the local server has started twice in a row
- **WHEN** the capability file is inspected after each start
- **THEN** it is readable by the running account alone and its content differs between the two starts

#### Scenario: The probes stay reachable
- **GIVEN** a running local server
- **WHEN** a client without the capability calls `GET /api/v1/health`
- **THEN** the probe answers, and no other route is served without the capability

### Requirement: The capability file is never open to another account, not even while it is created
Le serveur local DOIT (MUST) créer le fichier `local-api-capability` avec un accès réservé au compte qui exécute MORPHEUS, dès l'instant où le fichier existe. Il NE DOIT PAS (MUST NOT) le créer avec des droits plus larges pour les restreindre ensuite. S'il ne peut pas le créer ainsi, il DOIT (MUST) refuser de démarrer.

#### Scenario: Un répertoire de données existant que les autres comptes peuvent traverser
- **GIVEN** un système de fichiers POSIX, un répertoire de données existant en `rwxr-xr-x` et un umask de `022`
- **WHEN** le serveur local crée son fichier de capacité
- **THEN** le fichier porte les droits `rw-------` dès sa création, avant toute autre opération sur lui
- **AND** les droits du répertoire de données ne sont pas modifiés

#### Scenario: Un répertoire de données Windows dont les droits hérités ouvrent la lecture
- **GIVEN** un système de fichiers à ACL et un répertoire de données dont une entrée héritable donne la lecture à un autre compte
- **WHEN** le serveur local crée son fichier de capacité
- **THEN** l'ACL du fichier, lue dès sa création, n'accorde aucun droit à cet autre compte

#### Scenario: Le fichier ne peut pas être créé privé
- **GIVEN** un emplacement où le fichier ne peut pas être créé avec un accès réservé à son propriétaire
- **WHEN** l'opérateur lance `morpheus api`
- **THEN** le serveur refuse de démarrer avec le message `local API capability file cannot be written with owner-only permissions`
- **AND** aucun fichier de capacité ne subsiste
