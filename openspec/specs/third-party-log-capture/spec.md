# third-party-log-capture Specification

## Purpose
Define what happens to what the libraries embedded in MORPHEUS log.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/third-party-log-capture.md](../../../docs/developer/specifications/third-party-log-capture.md).

## Requirements

### Requirement: Third-party warnings and errors SHALL reach the operational sink when one is active

When the operational log mode is active, a record logged at warning level or above by a library embedded in the product
MUST be emitted through the operational sink, redacted like any other event. When the mode is off, nothing MUST be
written.

#### Scenario: A failed MCP handshake is heard

- **GIVEN** the MCP client library embedded in the product, which logs through SLF4J
- **WHEN** the operational log mode is active and the MCP client reports a failure through its logger
- **THEN** one event carries the logger name, the level and the redacted message

#### Scenario: Off stays silent

- **GIVEN** an embedded library that logs a record at warning level or above
- **WHEN** the operational log mode is off
- **THEN** no third-party record is written anywhere, as before this change

#### Scenario: The protocol stream stays clean

- **GIVEN** an embedded library that logs a record at warning level or above while the server runs
- **WHEN** the product runs as an MCP STDIO server with logs active
- **THEN** standard output carries protocol frames only

### Requirement: The product SHALL ship exactly one logging binding

The distributed product MUST carry one SLF4J provider, and that provider MUST be the one that routes to the operational
sink.

#### Scenario: No second binding

- **WHEN** the packaged application's class path is listed
- **THEN** it contains one SLF4J provider and no `slf4j-nop`
