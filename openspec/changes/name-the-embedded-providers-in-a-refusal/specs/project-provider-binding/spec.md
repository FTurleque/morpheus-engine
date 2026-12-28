# Spec delta : project-provider-binding

## ADDED Requirements

### Requirement: A refusal of a provider the launcher does not package SHALL name the packaged providers

When the provider recorded for a project is not packaged by the running launcher, the refusal to read the project and the
denial of `WRITE_CHANGE` MUST name the recorded provider and every packaged provider, in the order of their identifiers,
or `none` when the launcher packages none. They MUST word this list as a refused registration does, and MUST NOT disclose
the workspace of the project.

#### Scenario: A synchronization names what the launcher packages
- **GIVEN** a project registered with provider `retired`, and a launcher that packages `structured-markdown` and `openspec`
- **WHEN** the project is synchronized through the CLI, MCP or HTTP
- **THEN** the refusal names `retired`, then `openspec` and `structured-markdown` in that order
- **AND** nothing is read from the workspace and the ACTIVE snapshot is unchanged

#### Scenario: A launcher that packages no provider
- **GIVEN** a registered project and a launcher that packages no provider
- **WHEN** the project is read through its provider
- **THEN** the refusal names the recorded provider and says `none` for the packaged ones

#### Scenario: The write capability is denied for the same cause
- **GIVEN** a project registered with a provider the launcher does not package
- **WHEN** its `WRITE_CHANGE` capability is resolved
- **THEN** the capability is denied, never unknown, with a reason that names the recorded and the packaged providers

#### Scenario: The refusal is relayed without a location
- **GIVEN** the same project, whose workspace is an absolute path of the server
- **WHEN** a remote caller or an MCP client receives the refusal
- **THEN** it receives the names of the providers and no path
