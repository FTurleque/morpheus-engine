# remote-access-journal Specification

## Purpose
Define the record the remote server keeps of who was authorized to do what.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/remote-access-journal.md](../../../docs/developer/specifications/remote-access-journal.md).

## Requirements

### Requirement: Every authorized remote request SHALL leave a record that attributes it

The remote server MUST record, for each request it authorizes, the time, the request identifier it returns, the
principal, the role held and the role required, the method, the route template and the status.

#### Scenario: A write is attributed

- **WHEN** a principal with the WRITE role registers a project
- **THEN** the journal holds a record with that principal, `POST`, the template `projects`, the status and the
  identifier returned in `X-Request-Id`

#### Scenario: The request identifier joins the two sides

- **GIVEN** an access journal that holds the records of several requests
- **WHEN** a client reports the `X-Request-Id` of a response
- **THEN** exactly the records of that request carry it

### Requirement: A refused authorization SHALL be recorded and a failed authentication SHALL NOT

A request refused for want of a role MUST be recorded with its principal. A request that fails authentication MUST NOT
create a record.

#### Scenario: A reader who tries to write is recorded

- **WHEN** a principal with the READ role calls a WRITE route
- **THEN** the journal holds a record with that principal and the status 403

#### Scenario: An unauthenticated caller cannot fill the journal

- **GIVEN** a running remote server and the number of records its access journal holds
- **WHEN** requests arrive without a valid token
- **THEN** the journal does not grow

### Requirement: A record SHALL carry no secret and no caller-chosen text

A record MUST NOT contain a token, a token fingerprint, a path parameter, a query string, a header or a body.

#### Scenario: The template, not the path

- **GIVEN** an authorized principal and a route whose template has a path parameter
- **WHEN** a request is made on a path containing identifiers
- **THEN** the record contains the route template and none of the identifiers

#### Scenario: No token in any form

- **WHEN** the journal is read after authenticated traffic
- **THEN** it contains neither a token nor a fingerprint of one

### Requirement: The journal SHALL be bounded, private and separate from the identity file

The journal MUST be a file of its own, bounded in size and in generations, created with the permissions of a private
file, and MUST NOT be written into the identity file or its credential audit. Each file MUST be private from the moment
it exists, rotations included. When the journal is opened, a file found open to another account MUST be restricted to
the account that runs MORPHEUS before any record is written, or the opening refused.

#### Scenario: Rotation at the bound

- **GIVEN** a journal that already keeps as many generations as its bound allows
- **WHEN** the journal reaches its size bound
- **THEN** it is rotated and the number of generations kept does not exceed its bound

#### Scenario: A rotation in a directory other accounts can traverse

- **GIVEN** a POSIX file system, a umask of `022` and an identity file directory that exists as `rwxr-xr-x`
- **WHEN** the journal is rotated and a new file is created
- **THEN** the new file is `rw-------` before any record is written to it

#### Scenario: A journal restored with wider permissions

- **GIVEN** a stopped server, and a current journal file and an older generation that are both `rw-r--r--`
- **WHEN** the remote server starts
- **THEN** both files are `rw-------` before the server accepts a request, and their records are unchanged

#### Scenario: A journal that cannot be restricted

- **GIVEN** a journal file that belongs to another account
- **WHEN** the remote server starts
- **THEN** the start fails with a message that begins with `ACCESS_JOURNAL_UNAVAILABLE` and names no path

### Requirement: A record that cannot be written SHALL have a decided outcome

When a record cannot be written, the server MUST apply the policy the decision record states, MUST count the lost
record, and MUST NOT continue as if it had been written.

#### Scenario: The loss is visible

- **GIVEN** a running remote server whose journal was opened at start and can no longer be written
- **WHEN** the journal cannot be written
- **THEN** the counter of lost records moves, and the request is refused or served as the policy says

### Requirement: Une écriture est consignée avant d'être servie

Le serveur distant DOIT (MUST) écrire un enregistrement de phase `accepted` pour toute requête autorisée sur une route
`WRITE`, ou sur une route `ADMIN` avec une méthode autre que `GET` et `HEAD`, avant de la servir, puis un
enregistrement de phase `completed` qui porte son statut. Une lecture DOIT (MUST) ne laisser que l'enregistrement
`completed`.

#### Scenario: Une écriture laisse deux enregistrements

- **GIVEN** un principal de rôle `WRITE` et un journal accessible en écriture
- **WHEN** il enregistre un projet par `POST` sur la route `projects`
- **THEN** le journal contient un enregistrement `accepted` puis un enregistrement `completed` pour le même
  identifiant de requête
- **AND** l'enregistrement `completed` porte le statut renvoyé

#### Scenario: Une lecture laisse un seul enregistrement

- **GIVEN** un principal de rôle `READ` et un journal accessible en écriture
- **WHEN** il lit une route `READ`
- **THEN** le journal contient un seul enregistrement pour cette requête, de phase `completed`

#### Scenario: La consultation d'une route d'administration est une lecture

- **GIVEN** un principal de rôle `ADMIN`
- **WHEN** il consulte une route `ADMIN` par `GET`
- **THEN** le journal contient un seul enregistrement pour cette requête, de phase `completed`

### Requirement: Une écriture dont l'acceptation ne peut être consignée est refusée

Quand l'enregistrement `accepted` d'une requête d'écriture ou d'administration ne peut pas être écrit, le serveur
distant DOIT (MUST) la refuser par un 503 `ACCESS_JOURNAL_UNAVAILABLE` sans la servir, DOIT (MUST) servir une lecture
dans la même situation, et DOIT (MUST) incrémenter le compteur `remote.access.journal.lost` à chaque enregistrement perdu.

#### Scenario: Une écriture n'est pas servie sans son enregistrement

- **GIVEN** un journal qui ne peut plus être écrit
- **WHEN** un principal de rôle `WRITE` envoie une requête d'écriture
- **THEN** la réponse est 503, code `ACCESS_JOURNAL_UNAVAILABLE`
- **AND** la requête n'est pas relayée au serveur local et aucun état n'est modifié
- **AND** le compteur `remote.access.journal.lost` augmente

#### Scenario: Une lecture reste servie

- **GIVEN** un journal qui ne peut plus être écrit
- **WHEN** un principal de rôle `READ` lit une route `READ`
- **THEN** la lecture est servie avec son statut habituel
- **AND** le compteur `remote.access.journal.lost` augmente pour l'enregistrement `completed` perdu

### Requirement: Le serveur distant ne démarre pas sans son journal

Le serveur distant DOIT (MUST) refuser de démarrer quand le journal d'accès ne peut pas être ouvert à côté du fichier
d'identités, avec un refus dont le message commence par `ACCESS_JOURNAL_UNAVAILABLE` et NE DOIT PAS (MUST NOT) nommer
le chemin du fichier.

#### Scenario: Un répertoire inutilisable empêche le démarrage

- **GIVEN** un fichier d'identités dont le répertoire ne permet pas d'écrire le journal
- **WHEN** le serveur distant démarre
- **THEN** le démarrage échoue avec un message qui commence par `ACCESS_JOURNAL_UNAVAILABLE`
- **AND** le message ne contient aucun chemin du serveur

### Requirement: Un flot de lectures ne chasse pas l'enregistrement d'une écriture
Les enregistrements d'une requête qui modifie quelque chose (route `WRITE`, ou route `ADMIN` hors `GET` et `HEAD`) DOIVENT (MUST) être gardés dans une rétention bornée que les enregistrements des lectures ne consomment pas. Aucun volume de lectures autorisées NE DOIT (MUST NOT) faire supprimer par rotation l'enregistrement d'une écriture tant que la rétention des écritures n'est pas elle-même pleine d'écritures.

#### Scenario: Des lectures en masse après une écriture
- **GIVEN** un serveur distant dont le journal a consigné une écriture d'un principal de rôle `WRITE`
- **WHEN** un principal de rôle `READ` enchaîne assez de lectures pour faire tourner plusieurs fois la rétention des lectures
- **THEN** les enregistrements `accepted` et `completed` de l'écriture sont encore présents dans le journal
- **AND** la rétention des lectures reste bornée en taille et en générations

#### Scenario: La rétention des écritures reste bornée
- **GIVEN** un serveur distant qui reçoit des écritures au-delà de la borne de leur rétention
- **WHEN** la rétention des écritures est pleine
- **THEN** elle tourne à son tour, et le nombre de générations gardées ne dépasse pas sa borne

### Requirement: Le risque de rotation du journal par un principal authentifié est écrit
`SECURITY.md` et le guide du serveur distant DOIVENT (MUST) dire quels principaux peuvent faire tourner chaque rétention du journal d'accès, ce qui reste garanti malgré cette rotation, et que la collecte continue du journal est ce qui garde une trace au-delà de sa borne.

#### Scenario: L'opérateur lit la politique de sécurité
- **GIVEN** `SECURITY.md` et le guide du serveur distant
- **WHEN** un opérateur cherche combien de temps une écriture reste attribuable
- **THEN** les deux pages nomment les rétentions, ce qui les fait tourner et la collecte continue comme garantie au-delà
