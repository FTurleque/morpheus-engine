# public-surface-convergence Specification

## Purpose
Guarantee that every public HTTP route of MORPHEUS is served, declared in the convergence manifest and documented
in OpenAPI consistently, or explicitly excluded from one of them with a written reason.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/public-surface-convergence.md](../../../docs/developer/specifications/public-surface-convergence.md).

## Requirements

### Requirement: Served HTTP routes are documented

Every HTTP route registered by the local or remote server SHALL appear, with the same method and path, in an
OpenAPI document of `docs/developer/reference/openapi/`, unless it is listed as an explicit exclusion with a reason.

#### Scenario: The provider-plugin discovery route

- **WHEN** the remote server registers `GET /api/v1/provider-plugins/discover`
- **THEN** an OpenAPI document describes that method and path

#### Scenario: An undocumented route is refused

- **WHEN** a server registers a route that no OpenAPI document describes and no exclusion names
- **THEN** the build fails and names the route

### Requirement: Manifest, OpenAPI and code agree in both directions

The `http` column of the convergence manifest SHALL only name routes that a server registers and that an OpenAPI
document describes, and a documented route that a server does not register MUST fail the build.

#### Scenario: A manifest route that nothing serves

- **WHEN** the manifest names an HTTP route that no server registers
- **THEN** the build fails and names the manifest line

#### Scenario: Path parameter names differ

- **WHEN** the manifest writes `{id}` where the OpenAPI document writes `{savedViewId}` for the same route
- **THEN** the comparison treats them as the same route after normalising parameter names

### Requirement: The CLI SHALL serve exactly the command paths it declares

The CLI MUST hold one declaration of its command paths, MUST refuse as an unknown command any invocation whose path is
not declared, and every declared path MUST be routed to a behaviour.

#### Scenario: A declared path is routed

- **WHEN** the CLI is invoked with a declared command path and no option against an empty store
- **THEN** its answer is not the refusal of an unknown command or of an unknown action

#### Scenario: An undeclared path is refused before any sub-command is asked

- **WHEN** the CLI is invoked with a path that the declaration does not hold
- **THEN** it exits with the usage exit code and a message that names the unknown command

#### Scenario: A branch added without a declaration is not reachable

- **WHEN** a sub-command gains a new action in its routing and the declaration is not extended
- **THEN** invoking that action is refused as unknown, and the gate that runs the declared paths does not list it

#### Scenario: A declared path that nothing routes is refused by the build

- **WHEN** a path is added to the declaration and no sub-command routes it
- **THEN** the build fails and names the path

### Requirement: The `cli` column of the manifest and the served commands SHALL agree in both directions

Every cell of the `cli` column that is not a sentinel MUST name, by the words that precede its first option, one
declared command path; every declared command path MUST be named by exactly one row of the manifest or by one
exclusion that states its reason; and the build MUST fail otherwise.

#### Scenario: A manifest cell that names no served command

- **WHEN** a row names a CLI command that the declaration does not hold
- **THEN** the build fails and names the manifest line and the command

#### Scenario: A served command without a row

- **WHEN** a command path is declared and no row and no exclusion names it
- **THEN** the build fails and names the command path

#### Scenario: A sentinel does not hide a served command

- **WHEN** the row of a capability carries `EXPLICITLY_NOT_EXPOSED` in the `cli` column while the CLI serves the command
  of that capability
- **THEN** the build fails because that command path has no row, and the failure names it

#### Scenario: The portfolio reads are declared as served

- **WHEN** the gate runs on the corrected manifest
- **THEN** the rows `portfolio.list`, `portfolio.members` and `portfolio.conflicts` name `portfolio list`,
  `portfolio members` and `portfolio conflicts`

#### Scenario: A command named twice is refused

- **WHEN** two rows name the same command path
- **THEN** the build fails and names both lines

#### Scenario: A cell that carries an option is compared on its path

- **GIVEN** a declaration that holds the command path `server restore`
- **WHEN** a cell reads `server restore --confirm`
- **THEN** it is compared as the command path `server restore`

#### Scenario: An exclusion that excuses nothing is refused

- **WHEN** an exclusion names a path that the declaration does not hold, or a path that a row names
- **THEN** the build fails and names the exclusion

#### Scenario: An empty read is a failure

- **WHEN** the gate reads no row from the manifest or no path from the declaration
- **THEN** it fails instead of passing

### Requirement: The embedded help SHALL document every declared command path

Every declared command path MUST appear in a usage line of the embedded help, unless it is one of the forms the help
itself is reached by.

#### Scenario: A served action missing from the help

- **WHEN** a declared path such as `portfolio members` appears in no usage line of the help
- **THEN** the build fails and names the path

#### Scenario: The help and the parser still agree the other way

- **WHEN** the help documents an invocation
- **THEN** the parser accepts it, as before this change

### Requirement: Le module MCP NE DOIT déclarer aucun outil de plugin provider

Aucune classe de production du module `morpheus-mcp` NE DOIT (MUST NOT) déclarer un outil MCP qui sert une capacité
`provider.plugins.*` de `contracts/public-surfaces.tsv`, qu'un câblage le serve ou non : la colonne `mcp`
`EXPLICITLY_NOT_EXPOSED` de ces lignes DOIT (MUST) être vraie de tout serveur que le module peut construire. Le build
DOIT échouer en nommant la source et l'outil sinon.

#### Scenario: Le serveur MCP ne sert aucun outil de plugin

- **GIVEN** le serveur MCP construit par son câblage par défaut
- **WHEN** la liste de ses outils servis est lue
- **THEN** elle ne contient ni `discover_provider_plugins` ni `probe_provider_plugin`
- **AND** les lignes `provider.plugins.discover` et `provider.plugins.probe` du manifeste portent toujours
  `EXPLICITLY_NOT_EXPOSED` en colonne `mcp`

#### Scenario: Un outil de plugin déclaré mais non servi fait échouer le build

- **GIVEN** une classe de production de `morpheus-mcp` qui déclare l'outil `discover_provider_plugins` derrière un
  constructeur que le câblage par défaut n'appelle pas
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la source et le nom d'outil
- **AND** aucun fichier n'est réécrit : la déclaration reste à retirer par le contributeur

#### Scenario: Le contrôle voit les sources du module

- **GIVEN** les sources principales de `morpheus-mcp`
- **WHEN** le contrôle s'exécute
- **THEN** il a lu au moins une source, au lieu de passer sur un ensemble vide

### Requirement: Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour

Aucune source de production du module `morpheus-mcp` NE DOIT (MUST NOT) déclarer un outil MCP qui sert la capacité
`product.update-discovery` de `contracts/public-surfaces.tsv`, dont la colonne `mcp` DOIT (MUST) porter
`EXPLICITLY_NOT_EXPOSED`. Le build DOIT échouer quand une de ces sources nomme `check_product_update`. La commande `update-check` et l'outil
`get_product_info` DOIVENT rester servis.

#### Scenario: Le catalogue ne propose plus la recherche de mise à jour
- **GIVEN** le serveur MCP lancé avec le profil `core`, puis avec le profil `all`
- **WHEN** un client lit la liste des outils
- **THEN** aucune des deux listes ne contient `check_product_update`
- **AND** les deux contiennent `get_product_info`

#### Scenario: Un client appelle encore l'ancien nom
- **GIVEN** un client MCP configuré avant le retrait
- **WHEN** il appelle `check_product_update`
- **THEN** il reçoit la réponse d'un outil inconnu, qui nomme l'outil demandé
- **AND** la session reste ouverte et son appel suivant est servi

#### Scenario: La commande de la CLI reste servie
- **GIVEN** un manifeste de mise à jour lisible
- **WHEN** l'opérateur lance `update-check --manifest` avec son URI
- **THEN** la commande rend la même réponse qu'avant le retrait

#### Scenario: Un outil redéclaré fait échouer le build
- **GIVEN** une source de production de `morpheus-mcp` qui nomme l'outil `check_product_update`, qu'un câblage la serve ou non
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la source et l'outil
- **AND** un outil équivalent déclaré sous un autre nom n'est pas vu par ce contrôle

#### Scenario: Le contrôle prouve qu'il a lu des sources
- **GIVEN** un parcours qui ne trouve aucune source du module
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue au lieu de conclure sur un ensemble vide
