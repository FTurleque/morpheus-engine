# dead-code-refusal Specification

## Purpose
Define that the product carries no public type without a production caller or a written reason, no public method nothing
references and, on a security path, no branch that a constructor or a guard makes unreachable, and that the build refuses
all three.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/dead-code-refusal.md](../../../docs/developer/specifications/dead-code-refusal.md).

## Requirements

### Requirement: A source scan SHALL never follow symbolic links, and no parameter SHALL offer to

`SourceScanPolicy` MUST NOT carry a setting that enables symbolic-link traversal, and `LocalSourceInventoryScanner` MUST
refuse a symbolic root, directory or file unconditionally.

#### Scenario: The flag is gone

- **WHEN** the record and the scanner are read after this change
- **THEN** neither names `followSymbolicLinks` nor `FileVisitOption.FOLLOW_LINKS`

#### Scenario: Links are still refused

- **WHEN** a workspace contains a symbolic directory and a symbolic file
- **THEN** the existing scan tests refuse or skip them exactly as before, unmodified

### Requirement: An MCP peer SHALL be launched from the verified copy of its JAR or not at all

The MINOS and NEXUS gateways MUST launch the staged, verified copy of the configured JAR, and MUST NOT hold a code path
that names the original JAR as the launch target.

#### Scenario: The launch cannot name the unverified JAR

- **WHEN** the two gateways are read after this change
- **THEN** the launch target is obtained by `orElseThrow` on the staged copy, and no expression falls back to the
  configured path

#### Scenario: An unpinned JAR is still never executed

- **WHEN** `MinosUnpinnedExecutionTest#existingUnpinnedJarIsNeverExecutable` and its NEXUS counterpart run
- **THEN** they pass unmodified

### Requirement: A public method of a product module SHALL be referenced or excused by name

Every public method declared in a product module MUST be called by a production class of the repository, override a
supertype method, or be listed with the reason it is public without a production caller; a call written in a test
MUST NOT count as a reference; only the plugin-facing SPI of the published provider SDK is outside this rule, and the
plugin host is judged like any product module; and the build MUST fail otherwise.

#### Scenario: The sixteen methods are gone

- **WHEN** the gate runs after this change
- **THEN** none of the sixteen methods of the audit exists, and the gate passes

#### Scenario: A new uncalled public method fails the build

- **WHEN** a public method is added to an application service and nothing calls it
- **THEN** the gate fails and names the class and the method

#### Scenario: A public method called only by tests fails the build

- **GIVEN** a public method of an application service that a test calls and no production class calls
- **WHEN** the gate runs
- **THEN** the gate fails and names the class and the method
- **AND** the exception list is not modified by the run

#### Scenario: A static factory of a record called only by tests fails the build

- **GIVEN** a public static factory of a record of the domain that only tests call
- **WHEN** the gate runs
- **THEN** the gate fails and names the record and the factory, so that the tests use the canonical constructor

#### Scenario: The plugin SDK is not judged by MORPHEUS's own calls

- **WHEN** a public method of the plugin-facing SPI of `com.morpheus.sdk` has no caller in the repository
- **THEN** the gate reports nothing for it

#### Scenario: An uncalled public method of the plugin host fails the build

- **GIVEN** the plugin host separated from the SPI
- **WHEN** a public method of a discovery, probe, service or projection type of the host has no caller in the
  repository and no listed reason
- **THEN** the gate fails and names the class and the method

#### Scenario: An excuse without a reason, or for a method that is called, fails

- **WHEN** the list names a method with an empty reason, or a method that now has a caller or no longer exists
- **THEN** the gate fails and names the entry

#### Scenario: The misleading peer environment is gone

- **WHEN** `MinosIntegrationSettings` is read after this change
- **THEN** it has no `processEnvironment` method, as NEXUS never had

### Requirement: A public type of a product module SHALL have a production caller or a written reason
Every public top-level type declared under `src/main/java` of a product module MUST be named by another production source of the repository, be declared in a service registration file of a production module, or be listed with the reason it has none. Tests MUST NOT count as callers. Verification tooling modules and the plugin-facing SPI of the provider SDK are outside this rule; the plugin host is judged like any product module. The build MUST fail otherwise.

#### Scenario: A type named only by its tests fails the build
- **GIVEN** a public class of an application package that no other production source names, and that tests construct
- **WHEN** the architecture suite runs
- **THEN** the gate fails and names the file of the class, with the remedy: a production caller, its removal, or a listed reason
- **AND** no exception list is modified by the run

#### Scenario: A type loaded through a service registration is not reported
- **GIVEN** a public class of a production module named only by its own file and by a `META-INF/services` file of a production module
- **WHEN** the architecture suite runs
- **THEN** the gate reports nothing for it

#### Scenario: Verification tooling and the plugin SDK are not judged
- **GIVEN** a public class of the memory store, the synthetic provider, the provider testkit, the reference plugin or the plugin-facing SPI of the SDK that no production source names
- **WHEN** the architecture suite runs
- **THEN** the gate reports nothing for it

#### Scenario: An uncalled public type of the plugin host fails the build
- **GIVEN** a public class of the plugin host package that no other production source names
- **WHEN** the architecture suite runs
- **THEN** the gate fails and names the class
- **AND** no exception list is modified by the run

#### Scenario: An excuse without a reason, or for a type that has a caller, fails
- **GIVEN** the exception list names a type with an empty reason, or a type that a production source now names, or a type that no longer exists
- **WHEN** the architecture suite runs
- **THEN** the gate fails and names the entry

#### Scenario: No type of the audit remains without a production caller or a reason
- **GIVEN** the ten classes of `morpheus-application` that the audit of 17/11/2026 found without a production caller
- **WHEN** the gate runs after this change
- **THEN** each of them is either named by a production source, or removed with the types that only it named, and the gate passes
