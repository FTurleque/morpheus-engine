# local-admission-control Specification

## Purpose
Define what the local server does with more simultaneous requests than the database can serve.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/local-admission-control.md](../../../docs/developer/specifications/local-admission-control.md).

## Requirements

### Requirement: The local server SHALL admit a bounded number of requests at once

The local server MUST serve at most a stated number of requests concurrently, and MUST make a request beyond that number
wait for at most a stated time before refusing it.

#### Scenario: A burst queues

- **GIVEN** a started local server whose workers are all free
- **WHEN** more requests arrive at once than the ceiling and each completes quickly
- **THEN** all of them are answered, none with a database contention failure

#### Scenario: A request that waited too long is refused by name

- **GIVEN** a local server whose workers are all held for longer than the stated bound
- **WHEN** a request has waited for the stated bound without being admitted
- **THEN** it is answered `429` with a named code and a `Retry-After`

#### Scenario: A peak does not become contention failures

- **WHEN** the ceiling is reached while a writer holds the database
- **THEN** no request fails with a database busy failure that admission would have prevented

### Requirement: The routes that need no database SHALL answer under saturation

The health, metrics and version routes MUST be admitted apart from the main ceiling. The readiness route reads the
database: it MUST wait for a worker like any other request and be refused by the same named code.

#### Scenario: Health under a saturated ceiling

- **WHEN** the main ceiling is saturated and requests are waiting
- **THEN** a health request is answered without waiting for a permit

#### Scenario: Readiness finds no worker in time

- **GIVEN** a local server whose workers are all held beyond the admission wait
- **WHEN** a readiness request arrives
- **THEN** it is answered `429 LOCAL_SERVER_BUSY`
- **AND** it is answered `200` once a worker is free

### Requirement: The local ceiling SHALL follow the database and not the setting of the facade

The number of requests that need the database and that the local server handles at once MUST be the number of its workers, whatever number the
remote facade admits. A request the facade has relayed MUST wait for a worker within the same bound as a local request,
and MUST receive the same named refusal beyond it, with the `Retry-After` the local server gave.

#### Scenario: A relayed request waits and is served

- **GIVEN** a remote facade with places left and a local server whose workers are all held
- **WHEN** the facade relays another request and a worker is given back within the admission wait
- **THEN** the request is served by that worker

#### Scenario: A relayed request finds no worker in time

- **GIVEN** a remote facade with places left and a local server whose workers are all held
- **WHEN** the facade relays another request and no worker is given back within the admission wait
- **THEN** the remote caller receives `429 LOCAL_SERVER_BUSY` and the handler never runs
- **AND** the answer carries the `Retry-After` of the local server
