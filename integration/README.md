# MORPHEUS MCP client integration

MORPHEUS exposes a native MCP server over STDIO:

```text
morpheus mcp --stdio
```

This command serves every tool, and it is the one the manager writes. To serve a shorter catalogue, add `--tools core`
to the arguments of the client entry yourself: the manager never adds it, and never replaces an entry completed this way. The
client guide, `docs/user/MCP_CLIENTS.md`, lists the tools this profile leaves out. The
profile only reduces what is offered to the model; it is not an access control.

## Windows

The portable archive and Windows setup include:

```text
integration/configure-mcp-clients.ps1
integration/configure-mcp-clients-setup.ps1
```

Manual opt-in configuration example:

```powershell
& .\integration\configure-mcp-clients.ps1 `
  -InstallRoot $PSScriptRoot\.. `
  -CopilotJetBrains `
  -CopilotCli `
  -ClaudeCode `
  -ClaudeDesktop `
  -Codex
```

Remove only integrations still owned by MORPHEUS:

```powershell
& .\integration\configure-mcp-clients.ps1 `
  -InstallRoot $PSScriptRoot\.. `
  -Action Uninstall
```

The manager preserves unrelated servers, backs up JSON files before writes, refuses to overwrite unmanaged entries named `morpheus`, and preserves entries modified after installation.

Configuring a client again updates an outdated entry that MORPHEUS wrote. For Copilot CLI and Claude Code, the entry is removed,
added and read again through the commands of the client, and the previous one is put back when that fails. The entry of Codex,
whose real behavior was not observed, is kept. Its public source hides the values of the variables: the entry is then said to be
accepted, not configured, and the uninstallation leaves it (`codex mcp remove morpheus`). An entry that differs from what MORPHEUS wrote, or that cannot be read, is kept
too. The log gives the command that updates it, to run in PowerShell.

## Linux

Client configuration is currently manual. Point the MCP client to:

```text
<install-root>/bin/morpheus
```

with arguments:

```text
mcp
--stdio
```

Use the same data and configuration roots for every client:

```text
MORPHEUS_DATA_DIR=$XDG_DATA_HOME/morpheus
MORPHEUS_CONFIG_DIR=$XDG_CONFIG_HOME/morpheus
```

When the XDG variables are unset, use the defaults documented in `docs/user/MCP_CLIENTS.md`.
