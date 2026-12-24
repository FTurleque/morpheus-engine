## RENAMED Requirements

- FROM: `### Requirement: The probes SHALL answer under saturation`
- TO: `### Requirement: The routes that need no database SHALL answer under saturation`

## MODIFIED Requirements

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

## REMOVED Requirements

### Requirement: The local and remote ceilings SHALL be consistent

**Reason**: ADR-0159 decides that the local ceiling follows the database and not the setting of the facade: a local
ceiling as high as the facade's would bring back the contention that the admission avoids.
**Migration**: None. The behaviour of the servers does not change; the requirement below states it.

## ADDED Requirements

### Requirement: The local ceiling SHALL follow the database and not the setting of the facade

The number of requests that need the database and that the local server handles at once MUST be the number of its workers, whatever number the
remote facade admits. A request the facade has relayed MUST wait for a worker within the same bound as a local request,
and MUST receive the same named refusal beyond it.

#### Scenario: A relayed request waits and is served

- **GIVEN** a remote facade with places left and a local server whose workers are all held
- **WHEN** the facade relays another request and a worker is given back within the admission wait
- **THEN** the request is served by that worker

#### Scenario: A relayed request finds no worker in time

- **GIVEN** a remote facade with places left and a local server whose workers are all held
- **WHEN** the facade relays another request and no worker is given back within the admission wait
- **THEN** the remote caller receives `429 LOCAL_SERVER_BUSY` and the handler never runs
