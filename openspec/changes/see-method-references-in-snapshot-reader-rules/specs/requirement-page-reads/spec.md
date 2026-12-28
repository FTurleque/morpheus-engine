## MODIFIED Requirements

### Requirement: A reader of every CURRENT requirement SHALL be named with its reason

The classes that load the whole CURRENT population of a snapshot MUST be listed by name with the reason each needs
every requirement. A class that calls the unbounded read, or hands it on as a method reference, without being listed
MUST fail the build, and a listed class that neither calls nor references it any more MUST fail the build until it is
removed from the list.

#### Scenario: A new unbounded reader is refused

- **WHEN** a class that is not listed calls the unbounded read of CURRENT requirements
- **THEN** the architecture suite fails, names the class and says to page, to count or to state its reason

#### Scenario: The paged services are not in the list

- **WHEN** the list is read after the change
- **THEN** it names neither the requirement search, nor the specification context, nor the historical requirement
  read, nor the MCP tool service

#### Scenario: An unbounded read handed on as a method reference is refused

- **GIVEN** a class that is not listed
- **WHEN** it passes the unbounded read as a method reference instead of calling it
- **THEN** the architecture suite fails and names the class, as it does for a call

#### Scenario: A listed reader rewritten with a method reference stays listed

- **GIVEN** a listed class whose only use of the unbounded read is a method reference
- **WHEN** the architecture suite checks that every listed class still reads the whole population
- **THEN** the class is accepted
