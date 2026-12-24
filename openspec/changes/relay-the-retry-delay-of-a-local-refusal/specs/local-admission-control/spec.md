## MODIFIED Requirements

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
