# Security Policy

MORPHEUS treats its local API, remote HTTPS facade, provider plugins, MCP processes, filesystem boundaries, SQLite state, and release supply chain as security-sensitive surfaces.

## Supported code

Security fixes are merged into `main` through pull requests qualified by the repository CI gates, and reach users through published releases, which are tags on `main`. Users should run the latest published release for production use. An unreleased commit of `main` or of any other branch is not a supported deployment target.

## Reporting a vulnerability

Do not publish exploit details, credentials, tokens, private paths, or other sensitive reproduction material in a public issue.

Prefer GitHub private vulnerability reporting from the repository **Security** tab when that facility is available. If private reporting is unavailable, open a minimal public issue stating that you need a secure reporting channel, without including exploit details or secrets.

A useful report includes the affected version or commit, impacted component, expected security boundary, reproducible preconditions, and the observed impact. Redact all credentials and private data.

## Remote server security

The remote API must be exposed only through `MorpheusRemoteHttpServer` with TLS and Bearer authentication. Authorization is fail-closed through an explicit `(HTTP method, route) -> minimum role` registry. Unknown remote routes are denied rather than inheriting authority from their HTTP verb.

Remote identity tokens contain 256 bits of random material and only their SHA-256 hashes are persisted. Identity records may optionally carry an ISO-8601 expiration instant. Expired credentials are rejected during authentication. Legacy three-field records remain supported and are intentionally non-expiring; operators should rotate them to expiring credentials when automatic lifetime bounds are required.

Credential material printed by `server identity create` or `server identity rotate` must be captured once into an appropriate secret store. Never commit generated tokens, keystore passwords, or authentication files containing operational credential hashes. The repository ignores identity files and key material by name (`remote-auth*.txt`, `*.p12`, `*.jks`, `*.pfx`, `*.pem`, `*.key`), and its build refuses a tracked file that matches one; that guard covers a mistake, not a decision to bypass it.

The remote identity file and the TLS keystore are read only when no other account of the host can write them: a regular file, owned by the account running MORPHEUS or by a trusted administrator, with no group or other write bit on a POSIX file system and no allow entry granting a write right to another principal on an ACL file system. The check runs at start and at every reload of the identity file, and it only verifies: it never changes a permission, because hardening at read time would accept whatever another account had already written, a line granting itself the ADMIN role included. A file that fails the check is refused by name without being read, and a running server stops authenticating against a reloaded identity file that fails it. The remedy is to restore owner-only permissions (`rw-------` or an ACL granting the owner alone) or to rewrite the file with `server identity rotate`.

MORPHEUS integrates no secret vault and persists no reusable secret: tokens are stored as SHA-256 hashes only, and the TLS keystore password is read from the `MORPHEUS_SERVER_TLS_PASSWORD` environment variable alone — never from a command-line argument or a `-D` JVM property, both of which other local accounts can read. The protection is bounded to other accounts of the host; it does not extend to a compromise of the account running MORPHEUS, to an administrator, or to unencrypted backups. The full threat model and the conditions that would reopen the decision are in [ADR-0105](docs/architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md).

Before it advances the schema of an existing database, MORPHEUS writes a copy of that database beside it (`<database>.pre-migration-v<NNN>-<timestamp>-<id>.db`, [ADR-0184](docs/architecture/adr/DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md)). The copy holds everything the database held, is unencrypted like any backup, is private from the moment it exists like the database (see [Files that hold the state](#files-that-hold-the-state)), and is never removed automatically: it falls under the same handling rules as a backup. If it cannot be written, the upgrade is refused rather than performed without a way back.

### Two records: what happens to credentials, and what they are used for

The remote server keeps two records, and they answer different questions.

The **credential audit** is held inside the identity file: each creation, revocation, rotation or expiry migration of
an identity, without a secret, as a rolling window of the most recent events. It says what happened to a credential.

The **access journal** is two files of their own beside the identity file, `morpheus-remote-access.jsonl` for reads
and refusals and `morpheus-remote-access-writes.jsonl` for what changed something
([ADR-0188](docs/architecture/adr/SEC-0188-tracer-les-identites-et-les-acces-distants.md)). It says what a
credential was used for: for every request the server authorizes, the time, the request identifier returned in
`X-Request-Id`, the principal, the role it holds, the role the route requires, the method, the route template and the
status. A request refused for want of a role (403) is recorded with its principal. A record never holds a token, a
fingerprint of one, a path, a query string, a header or a body.

A request that fails authentication (401) is not recorded: it has no principal, and a journal an unauthenticated caller
could fill is one it could rotate. It remains a counter of the server status.

A request that changes something - any call of a write route, and any call of an administration route other than
a `GET` - is recorded before it is served and again with its outcome. Consulting an administration route, such as the
metrics, counts as a read. If that first record
cannot be written the request is refused with `503 ACCESS_JOURNAL_UNAVAILABLE`; a read is still served; the lost record
is counted either way. A full disk therefore refuses remote writes rather than letting one go unattributed.

Each file is bounded - 4 MiB per file, four older files kept - so the oldest records of each are lost on rotation.
The two retentions are separate on purpose. The records of a request that changes something, and that its principal was
allowed to make, both phases, go to the writes file; everything else goes to the other file, a request refused for want
of a role included. A principal with the `READ` role, however many reads it makes, rotates only the reads file and
cannot remove the record of a write or of an administration action. A principal allowed to write can rotate the writes
file by writing, and every one of those writes is attributed to it. Neither retention guarantees a record beyond its
bound: collect both files continuously, under the account that runs MORPHEUS, if a trace must outlive them. Treat them as sensitive: they name principals and
what they did.

### Response lifetime and abandoned clients

Concurrency permits, the proxied-response memory budget and the request-body deadline are all taken before a
response is written and released after it. An authenticated client that stops reading therefore holds every one
of them for as long as it keeps the socket full, without sending anything malformed; bounding the response size
does not help, because the cost is time rather than memory.

Responses are written under two budgets: a stall budget rearmed by each block that reaches the client, and a
total budget for the whole response. `jdk.httpserver` exposes no write timeout, and its only response deadline is
the undocumented `sun.net.httpserver.maxRspTime` system property, which MORPHEUS deliberately does not rely on.
The deadline is enforced instead by interrupting the blocked writer: a thread blocked on a
`java.nio.channels.InterruptibleChannel` closes that channel and receives `ClosedByInterruptException`, which is
specified behaviour rather than an implementation detail.

**Residual limitation.** An abandoned response is aborted, not completed: the client sees a truncated body on a
closed connection and receives no error envelope, because the connection that would carry it is the resource
being reclaimed. The event is counted separately from a request-body timeout in `GET /api/v1/server/status`
(`responseWriteTimeouts`), since only a client that stopped receiving holds a slot for as long as it stays
connected.

### Connections that stall before their request

The budgets above start once `jdk.httpserver` has read the request headers. A client with mere network access that
stops in the middle of its TLS handshake, or in the middle of its headers, is not yet a request: it holds a
descriptor, an SSL engine and a virtual thread, and nothing the facade does applies to it. Left to its defaults the
JDK closes a silent connection only after about thirty seconds and keeps a connection that sends a few bytes at a
time, and it bounds the number of open connections by nothing.

`morpheus api --remote` therefore sets four `jdk.httpserver` system properties before the first server of the process
starts, because the module reads them once: `jdk.httpserver.maxConnections` (four times the concurrent-request limit),
`sun.net.httpserver.maxReqTime` and `sun.net.httpserver.idleInterval` (20 seconds) and `sun.net.httpserver.clockTick`
(1 second). A value an operator gave with `-D` is kept when it is stricter and refused by name when it is looser or not
a number: the server does not start without its bounds. The two `sun.net.httpserver` properties are internal and
undocumented, which is why the launch verifies them instead of trusting a deployment to set them
([ADR-0170](docs/architecture/adr/SEC-0170-the-remote-server-bounds-a-connection-before-and-after-its-request.md)).

**Residual limitation.** The bounds are per process, not per address: a client can keep the connection limit occupied
for the length of the time bound, during which new connections are refused. Put a TLS terminator or a reverse proxy
that applies per-address limits and its own handshake and header timeouts in front of the server when it is exposed
beyond a network you control.

## Files that hold the state

The database, the copy kept before a migration, a backup, the working copy of a restore, the identity file, the
operational log and the access journal are reserved for the account that runs MORPHEUS **from the moment each file
exists**, before anything is written into it. Permissions are checked when a file is opened: restricting a file after
writing it would leave a descriptor opened meanwhile able to read all of it. A data, backup or identity directory that
MORPHEUS creates is private the same way, with each missing parent. A location where the file does not come out private
is refused, and the file is removed.

The database, its `-journal` file, the operational log and the access journal are restricted when they are opened if they
exist already, then their permissions are read back. A log or journal file found open to other accounts, its older
generations included, is restricted before anything is added to it and keeps its records; one that cannot be restricted
refuses the start. The identity file is checked and never repaired: one another account can write is refused. An existing
backup is only read, and keeps its permissions.

What this does not cover:

- a descriptor another account opened before a restriction keeps reading: on a log or journal file until its next
  rotation, on a database or its `-journal` file found open to others for as long as it is held;
- on Windows, SQLite writes the first pages of a new database through a temporary journal that has the permissions the
  directory hands down. It holds no project data and is gone before the lasting `-journal` file is created private;
- on Windows, the access goes to the account that runs MORPHEUS, elevated or not. When a trusted principal owns the file,
  as the Administrators group does for one an elevated process created, that owner keeps the right to change its
  permissions;
- a directory that exists already keeps its permissions: other accounts may see the names of the files, not their
  content. One another account can write in is refused;
- a copy the operator makes has the permissions the operator gives it.

## Local API

`morpheus api` (local mode) serves the **account that runs it, and no other account of the host**. Binding to the loopback address says where a request comes from, not which account sent it: any process of the machine can reach the port, and the `Host`, `Origin` and `Sec-Fetch-Site` checks defend the browser, not a process that forges its headers. The database and its backups are hardened against the other accounts of the host; the local API holds the same boundary, which is the one of [ADR-0105](docs/architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md): other accounts are inside the threat model, the account running MORPHEUS, an administrator and a compromise of either are not.

Every start of the local server draws a new capability (32 random bytes) and writes it to the file `local-api-capability` of the data directory. The file is created empty with access for its owner alone from the moment it exists, verified, and only then filled: no other account can open it at any time, even when it can browse the data directory. It is removed when the server that wrote it stops, and a server that cannot create it this way does not start. Two servers that share a data directory share this file: the last one started owns it, so give each server its own data directory. On Windows the file stays readable by the account that runs the server even when the server is elevated: an elevated server therefore also serves the non-elevated processes of that account. A client of the same account reads the file and sends its content in the `X-Morpheus-Local-Capability` header. A request without it, or with a stale one from a previous run, receives `401 LOCAL_CAPABILITY_REQUIRED` before any route runs: nothing is served and the database is unchanged. Only `GET /api/v1/health` and `GET /api/v1/readiness` answer without it, so that a supervisor can ask whether the server lives. The remote server is a separate surface with its own authentication; its private hop to the local server uses a different header and a different refusal code.

What this does not cover: a process of the same account, which can read the file as the operator can; an administrator; a copy of the file taken while the server runs (its content is worth nothing after the stop); a client that logs the header. The capability is a secret that lives as long as the process, written to a file only the owner can read and never kept across a restart. Treat the file as you treat the database: do not copy it, do not back it up, do not pass its content on a command line. The decision is [ADR-0171](docs/architecture/adr/SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md); how a client reads the file is in the user guide of `morpheus api`.

## External code trust boundary

Provider plugins and configured MCP peers execute in child processes/classloaders with integrity checks, bounded resources, minimized inherited environment, and lifecycle cleanup. These controls are **not an operating-system sandbox**. Approved plugins and MCP peers execute with the filesystem and network permissions of the MORPHEUS operating-system account and must therefore be treated as trusted code.

For deployments that require execution of untrusted third-party code, isolate MORPHEUS or the external process with operating-system/container controls and a dedicated least-privilege account.

### Process-tree termination

The two external-code boundaries give different guarantees, because only one of them has a MORPHEUS-controlled root process.

**Provider plugin probes are guaranteed.** The probe runs under `ProviderPluginProbeWorker`, which is MORPHEUS code. It terminates its own process subtree before it exits, and it does so while that subtree is still enumerable. A plugin therefore cannot leave a process behind by spawning one and returning immediately. The parent additionally terminates every descendant it observed, which covers the worker being killed on timeout. The residual gap is a worker killed by `SIGKILL`/`TerminateProcess` or lost to a JVM crash in the same instant it spawned a process; that path falls back to parent-side observation and is best-effort.

**MCP peer descendants are best-effort.** A configured MCP peer is not MORPHEUS code, so nothing inside it can be required to clean up. MORPHEUS observes the peer's process tree continuously, retains every `ProcessHandle` it sees for as long as that process is alive (a handle is released only once its process is dead, since a dead process cannot be terminated; the peer's own handle is never released), and force-terminates all of them on shutdown — including descendants that outlived the peer. The peer process itself is always terminated. What is **not** guaranteed is a descendant that is spawned and orphaned inside a single observation interval: once the peer exits the operating system re-parents that process, and no portable Java API can still attribute it to the peer. Closing this window requires an OS containment object created at spawn time (a Windows Job Object, a POSIX process group, or a cgroup); Java 21 exposes none of these, and MORPHEUS does not currently take a native dependency to obtain them.

Neither guarantee is a sandbox. Operators who need a hard bound on what an external process can leave running must run MORPHEUS under an OS-level container or job/cgroup that owns the whole tree.

### Plugin directory resolution and the remote view

A plugin directory that is itself a symbolic link is refused, but a linked *ancestor* — an installation directory mounted elsewhere — is followed: discovery scans the directory's real path and declares it with the `PLUGIN_DIRECTORY_PATH_RESOLVED` diagnostic, whose details carry the configured path (`directory`) and the real path (`resolvedDirectory`). Those two pathnames are local only. The remote view learns **that** a resolution happened — the diagnostic's code and its `pathResolved` detail cross the boundary — and never **towards what**: server pathnames reveal the host's layout, so both are withheld by the detail allowlist and would be refused by the value policy (`ServerLocationDisclosure`) even if a key were admitted. A remote operator who sees the signal checks the deployment on the host; the CLI shows both paths.

### Verified staging copies

A pinned JAR — a provider plugin, or a MINOS/NEXUS gateway JAR — is never loaded from its configured path. It is copied to a private temporary file named `morpheus-trusted-plugin-*.jar`, created empty so that only the MORPHEUS account can open it from the moment it exists (`LocalWritePermissionHardener`), filled without being created again, then verified against its pin; only that copy is ever loaded or launched. The name carries no part of the pin. Each user deletes its copy explicitly once it no longer needs it, and the copy is also marked for deletion when the JVM exits, so a JVM that ends before that explicit deletion runs does not leave it behind.

When no such private copy can be made, nothing is loaded or launched, and a MINOS or NEXUS status says so apart from an integrity failure: the JAR is not in question. The usual cause is a temporary directory another account can write in, such as `C:\Windows\Temp`, which is refused. The remedy is a directory reserved for the account that runs MORPHEUS, which must exist before MORPHEUS starts:

- on Windows, name it in `TMP` and `TEMP` (`TMP` is read first);
- on Linux the JVM reads no such variable, `TMPDIR` included: set `JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=<directory>` in the environment of the MORPHEUS process. The JVM announces it on the error output (`Picked up JAVA_TOOL_OPTIONS`). This works on Windows too;
- the installed launcher does not take `-Djava.io.tmpdir` as an argument: it hands its arguments to the MORPHEUS command line, which refuses it as an unknown command.

The worker of a plugin probe receives the same directory from MORPHEUS, as an argument, and never `JAVA_TOOL_OPTIONS`. An account the system cannot resolve and an input/output failure each have their own reason. For a plugin the operator does not read any of these reasons: the output of the worker is discarded, and the probe reports only that the worker exited with an error code. When a probe fails that way, check the temporary directory first.

The residue is **not** guaranteed away. A JVM killed by `SIGKILL`/`TerminateProcess` — which on Windows is also how a timed-out probe worker ends — lost to a crash, or ended by a plugin that calls `Runtime.halt`, leaves its copy in the temporary directory, and on Windows a copy still open when the JVM exits — held by a class loader, for instance when a plugin calls `System.exit` during its probe, or by a peer process still running it — cannot be deleted then either. What remains is an inert, owner-writable copy of a JAR whose SHA-256 already matched a pin; it is never used again, since every activation or launch stages a fresh copy. MORPHEUS does not sweep the temporary directory at startup: telling a residue apart from the live copy of another running instance is not possible from its name alone, and a concurrent deletion would be worse than an inert file.

## Supply chain

Repository CI includes dependency convergence checks, OWASP Dependency-Check, CodeQL, CycloneDX SBOM generation, exact-head qualification, and Linux/Windows release provenance. GitHub Actions used by release workflows are pinned to immutable commit SHAs.

### Windows publisher signature

The Windows installer, the uninstaller it deploys and the launcher are signed with Authenticode only when the build is
asked to, through one entry point (`distribution/windows/sign-windows-binary.ps1`) that receives a file path and reads
the signing identity from the process environment, never from an argument. The release signing identity is reachable
only from the release workflow on a version tag; no workflow a pull request or a schedule can trigger names it. The
nightly rehearsal signs with a self-signed identity created for the run and removed with it, and never adds it to a
trust store.

The expected publisher and the first signed version are declared once, in
`distribution/windows/authenticode-signing.properties`. Until they are, releases are built unsigned and their
manifest says so: Windows presents them as coming from an unknown publisher, and the published SHA-256 and provenance
attestation are the available checks. The release qualification (`scripts/verify-release-provenance.ps1`) refuses a
Windows binary whose signature is invalid, untrusted, issued to another subject than the declared publisher or not
timestamped, at any version, and an unsigned one from the declared version on.

What a signature guarantees: that the publisher named by a certificate authority signed these exact bytes, and that
they were not modified since. What it does not: that the code is free of defects, that SmartScreen raises no prompt for
a new release, or anything about releases published before the declared version, which stay as published.

A release should not be considered provenance-qualified until the actual tagged release workflow has completed successfully and its expected checksums and attestation bundles have been published.
