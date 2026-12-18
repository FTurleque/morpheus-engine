# Spec delta : workspace-boundary-scan-cost

## ADDED Requirements

### Requirement: What a scan remembers MUST NOT outlive that scan

The directories a scan has validated MUST be forgotten when the scan ends.

#### Scenario: A second scan validates again

- **WHEN** a directory of the workspace is replaced by a symbolic link between two scans made by the same scanner
- **THEN** the second scan refuses it

## REMOVED Requirements

### Requirement: What a scan remembers MUST NOT outlive that scan nor reach the watcher

**Reason**: The source watcher (`LocalSourceWatcher`) and its memoryless boundary check (`WorkspacePathBoundary`) have no
production caller and are removed (AUD-QUA-27). The part about the scan is kept by the requirement added above.

**Migration**: No migration. The remembered-directories rule is unchanged; only the watcher clause and the scenario "A
watcher event is checked afresh" go with the removed classes.
