# A stand-in for the command line of an MCP client, for the scenarios that must never reach a real one.
#
# It answers as the real clients were seen to answer: Claude Code 2.1.337 and GitHub Copilot CLI 1.0.77, on Windows, with a
# throw-away configuration (docs/developer/specifications/installer-mcp-client-repair.md). It refuses what they refuse: a second
# entry of the same name, the removal of an absent entry, a server name written after --env, an option they do not have.
# OpenAI Codex was not observed: its answers here come from the reading of its public source (codex-rs/cli/src/mcp_cmd.rs), which
# prints '*****' for the value of a variable. With a codex.values file beside it, it prints them as 0.40 did, on one line.
# Neither was the health line of a Claude Code server that answers, for the trial program was no server.
#
# Beside the program, <name>.state holds the entry (one 'command=', 'arg=', 'env=', 'scope=' or 'timeout=' per line, UTF-8),
# <name>.calls the 'mcp' commands received, and <name>.faults what must go wrong: '<command> <fault> <calls to let through>
# <calls to affect>', where the fault is refuse, hang, act-then-hang, alter or strange. <name>.directory is where it was started.
# For Claude Code, <name>.local holds a second entry, private to the project, and <name>.status the health line to print.
$FakeMcpCliSource = @'
using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Threading;

static class FakeMcpCli {
    static readonly UTF8Encoding Utf8 = new UTF8Encoding(false);
    static string client;
    static string home;

    static string Beside(string extension) { return Path.Combine(home, client + extension); }

    static int Say(int code, string text) {
        byte[] bytes = Utf8.GetBytes(text + "\n");
        using (Stream stream = code == 0 ? Console.OpenStandardOutput() : Console.OpenStandardError()) { stream.Write(bytes, 0, bytes.Length); }
        return code;
    }

    static string Fault(string command) {
        string path = Beside(".faults");
        if (!File.Exists(path)) return "";
        string found = "";
        List<string> left = new List<string>();
        foreach (string line in File.ReadAllLines(path)) {
            string[] parts = line.Split(' ');
            if (found == "" && parts.Length == 4 && parts[0] == command) {
                int through = int.Parse(parts[2]);
                int affected = int.Parse(parts[3]);
                if (through > 0) { through--; }
                else if (affected > 0) { affected--; found = parts[1]; }
                left.Add(parts[0] + " " + parts[1] + " " + through + " " + affected);
            }
            else { left.Add(line); }
        }
        File.WriteAllLines(path, left.ToArray());
        return found;
    }

    static string Entry() { return File.Exists(Beside(".local")) ? Beside(".local") : Beside(".state"); }

    static List<string> Values(string key) {
        List<string> values = new List<string>();
        foreach (string line in File.ReadAllLines(Entry(), Utf8)) {
            if (line.StartsWith(key + "=", StringComparison.Ordinal)) values.Add(line.Substring(key.Length + 1));
        }
        return values;
    }

    static string First(string key, string otherwise) {
        List<string> values = Values(key);
        return values.Count == 0 ? otherwise : values[0];
    }

    static string Json(string value) { return "\"" + value.Replace("\\", "\\\\").Replace("\"", "\\\"") + "\""; }

    static int Get(bool json) {
        string fault = Fault("get");
        if (fault == "hang") Thread.Sleep(60000);
        if (fault == "refuse") return Say(1, "Error: Failed to read configuration");
        if (!File.Exists(Entry())) {
            if (client == "claude") return Say(1, "No MCP server named \"morpheus\". Run `claude mcp add` to add one.");
            if (client == "copilot") return Say(1, "Error: Server \"morpheus\" not found.\n\nAvailable servers:\n  (none)");
            return Say(1, "Error: No MCP server named 'morpheus' found.");
        }
        if (fault == "strange") return Say(0, "morpheus => " + First("command", ""));
        StringBuilder text = new StringBuilder();
        string timeout = First("timeout", "");
        if (client == "claude") {
            string scope = First("scope", "user");
            text.Append("morpheus:\n  Scope: ").Append(scope == "user" ? "User config (available in all your projects)" : "Local config (private to you in this project)");
            string status = File.Exists(Beside(".status")) ? File.ReadAllText(Beside(".status"), Utf8).Trim() : "\u2718 Failed to connect\n  Issue: CONNECTION_CLOSED: Connection closed";
            text.Append("\n  Status: ").Append(status).Append("\n  Type: stdio\n  Command: ").Append(First("command", ""));
            text.Append("\n  Args: ").Append(string.Join(" ", Values("arg").ToArray()));
            if (timeout != "") text.Append("\n  Timeout: ").Append(timeout).Append("ms");
            if (Values("env").Count > 0 || timeout == "") text.Append("\n  Environment:");
            foreach (string variable in Values("env")) text.Append("\n    ").Append(variable);
            text.Append("\n\nTo remove this server, run: claude mcp remove morpheus -s ").Append(scope);
            return Say(0, text.ToString());
        }
        if (client == "copilot") {
            if (!json) return Say(0, "morpheus\n  Status: Enabled\n  Type: local");
            List<string> arguments = new List<string>();
            foreach (string argument in Values("arg")) arguments.Add("      " + Json(argument));
            List<string> variables = new List<string>();
            foreach (string variable in Values("env")) {
                int split = variable.IndexOf('=');
                variables.Add("      " + Json(variable.Substring(0, split)) + ": " + Json(variable.Substring(split + 1)));
            }
            text.Append("{\n  \"morpheus\": {\n    \"tools\": [\n      \"*\"\n    ],\n");
            if (timeout != "") text.Append("    \"timeout\": ").Append(timeout).Append(",\n");
            text.Append("    \"type\": \"local\",\n    \"command\": ").Append(Json(First("command", "")));
            text.Append(",\n    \"args\": [\n").Append(string.Join(",\n", arguments.ToArray())).Append("\n    ],\n");
            if (variables.Count > 0) text.Append("    \"env\": {\n").Append(string.Join(",\n", variables.ToArray())).Append("\n    },\n");
            text.Append("    \"source\": \"user\",\n    \"enabled\": true\n  }\n}");
            return Say(0, text.ToString());
        }
        bool shown = File.Exists(Beside(".values"));
        List<string> pairs = Values("env");
        pairs.Sort(StringComparer.Ordinal);
        if (!shown) for (int next = 0; next < pairs.Count; next++) pairs[next] = pairs[next].Substring(0, pairs[next].IndexOf('=') + 1) + "*****";
        text.Append(shown ? "morpheus" : "morpheus\n  enabled: true\n  transport: stdio");
        text.Append("\n  command: ").Append(First("command", "")).Append("\n  args: ").Append(string.Join(" ", Values("arg").ToArray()));
        if (!shown) text.Append("\n  cwd: -");
        text.Append("\n  env: ").Append(pairs.Count == 0 ? "-" : string.Join(", ", pairs.ToArray()));
        if (timeout != "") text.Append("\n  startup_timeout_sec: ").Append(timeout);
        text.Append("\n  remove: codex mcp remove morpheus");
        return Say(0, text.ToString());
    }

    static int Add(string[] args) {
        string fault = Fault("add");
        if (fault == "hang") Thread.Sleep(60000);
        if (fault == "refuse") return Say(1, "Error: the configuration is read-only");
        if (args.Length < 3 || args[2] != "morpheus") return Say(1, "Invalid environment variable format: the server name must follow 'mcp add'");
        List<string> state = new List<string>();
        string scope = client == "claude" ? "local" : "user";
        int index = 3;
        for (; index < args.Length && args[index] != "--"; index += 2) {
            if (index + 1 >= args.Length) return Say(1, "error: option '" + args[index] + "' argument missing");
            if (args[index] == "--env" && args[index + 1].IndexOf('=') > 0) state.Add("env=" + args[index + 1]);
            else if (args[index] == "--scope" && client == "claude") scope = args[index + 1];
            else return Say(1, "error: unknown option '" + args[index] + "'");
        }
        if (index + 1 >= args.Length) return Say(1, "error: missing required argument 'commandOrUrl'");
        if (File.Exists(Beside(".state"))) {
            if (client == "claude") return Say(1, "MCP server morpheus already exists in user config");
            if (client == "copilot") return Say(1, "Error: Server \"morpheus\" already exists. To update it, remove it first:\n  copilot mcp remove morpheus");
        }
        state.Add("scope=" + scope);
        state.Add("command=" + args[index + 1]);
        for (int next = index + 2; next < args.Length; next++) state.Add("arg=" + args[next]);
        if (fault == "alter") state.Add("arg=--altered");
        File.WriteAllLines(Beside(".state"), state.ToArray(), Utf8);
        if (fault == "act-then-hang") Thread.Sleep(60000);
        return Say(0, "Added MCP server morpheus");
    }

    static int Remove(string[] args) {
        string fault = Fault("remove");
        if (fault == "hang") Thread.Sleep(60000);
        if (fault == "refuse") return Say(1, "Error: the configuration is read-only");
        if (args.Length != 3 || args[2] != "morpheus") return Say(1, "error: unexpected arguments");
        if (File.Exists(Beside(".local")) && File.Exists(Beside(".state"))) {
            return Say(1, "MCP server \"morpheus\" exists in multiple scopes:\n  - Local config (private to you in this project)\n  - User config (available in all your projects)");
        }
        if (!File.Exists(Entry()) && client == "codex") return Say(0, "No MCP server named 'morpheus' found.");
        if (!File.Exists(Entry())) return Say(1, "Error: Server \"morpheus\" not found.");
        File.Delete(Entry());
        if (fault == "act-then-hang") Thread.Sleep(60000);
        return Say(0, "Removed MCP server morpheus");
    }

    static int Main(string[] args) {
        string program = System.Reflection.Assembly.GetExecutingAssembly().Location;
        client = Path.GetFileNameWithoutExtension(program).ToLowerInvariant();
        home = Path.GetDirectoryName(program);
        if (args.Length == 1 && args[0] == "--version") return Say(0, client + " 0.0.0-test");
        if (args.Length < 2 || args[0] != "mcp") return Say(2, "error: unknown command");
        File.AppendAllText(Beside(".calls"), string.Join(" ", args) + "\n", Utf8);
        File.WriteAllText(Beside(".directory"), Environment.CurrentDirectory, Utf8);
        if (args[1] == "get" && args.Length >= 3 && args[2] == "morpheus") {
            bool json = args.Length == 4 && args[3] == "--json" && client == "copilot";
            if (args.Length > 3 && !json) return Say(1, "error: unknown option '" + args[3] + "'");
            return Get(json);
        }
        if (args[1] == "add") return Add(args);
        if (args[1] == "remove") return Remove(args);
        return Say(1, "error: unknown command '" + args[1] + "'");
    }
}
'@

# Compiled once per process by the compiler that every Windows carries: a program receives its arguments as the real clients
# do, where a .cmd file would read '%' and '&' in them.
$script:FakeMcpCliProgram = $null
function New-FakeMcpCli([string] $Directory, [string] $Name) {
    if ($null -eq $script:FakeMcpCliProgram) {
        $Compiler = Join-Path $env:SystemRoot 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
        $Build = Join-Path ([System.IO.Path]::GetTempPath()) ('morpheus-fake-mcp-cli-' + [Guid]::NewGuid())
        New-Item -ItemType Directory -Force -Path $Build | Out-Null
        try {
            $Source = Join-Path $Build 'fake.cs'
            $Program = Join-Path $Build 'fake.exe'
            [System.IO.File]::WriteAllText($Source, $FakeMcpCliSource, [System.Text.Encoding]::ASCII)
            $Said = & $Compiler /nologo /target:exe "/out:$Program" $Source 2>&1 | Out-String
            if ($LASTEXITCODE -ne 0) { throw "The fake MCP client did not compile: $Said" }
            $script:FakeMcpCliProgram = [System.IO.File]::ReadAllBytes($Program)
        }
        finally { Remove-Item -LiteralPath $Build -Recurse -Force -ErrorAction SilentlyContinue }
    }
    $Path = Join-Path $Directory "$Name.exe"
    [System.IO.File]::WriteAllBytes($Path, $script:FakeMcpCliProgram)
    return $Path
}
