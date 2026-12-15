[CmdletBinding()]
param(
    [string]$Version = '1.1.0',
    [string]$BaseRef = 'origin/main',
    [switch]$SkipPortable,
    [switch]$SkipInstaller
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'lib\Get-SurefireTotals.ps1')
$ProgressPreference = 'SilentlyContinue'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location $repo
$outputRoot = Join-Path $repo 'validation-output\r2'
New-Item -ItemType Directory -Force -Path $outputRoot | Out-Null
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
Remove-Item -LiteralPath (Join-Path $outputRoot 'validation-summary.txt') -Force -ErrorAction SilentlyContinue
$validationSha = (git rev-parse HEAD).Trim()

function Assert-NativeSuccess([string]$Label) {
    if ($LASTEXITCODE -ne 0) { throw "$Label failed with exit code $LASTEXITCODE" }
}

function Assert-ReactorVersion([string]$ExpectedVersion) {
    # The root POM plus one per declared module. A literal here counted the reactor of the release that wrote this
    # check; the POMs present are those Git lists, never a walk over the tree, which counted every copy of the repository.
    $moduleNames = @(Get-DeclaredReactorModules $repo)
    $expectedPoms = 1 + $moduleNames.Count
    $listed = @(git ls-files --cached --others --exclude-standard -- '*pom.xml')
    if ($LASTEXITCODE -ne 0) { throw 'Could not list the POMs of the checkout' }
    $poms = @($listed | Where-Object { (Split-Path -Leaf $_) -eq 'pom.xml' } |
        ForEach-Object { Get-Item -LiteralPath (Join-Path $repo $_) -ErrorAction SilentlyContinue } |
        Where-Object { $null -ne $_ })
    if ($poms.Count -ne $expectedPoms) {
        throw "Unexpected Maven reactor POM count: $($poms.Count), expected $expectedPoms"
    }
    foreach ($pom in $poms) {
        $content = Get-Content -LiteralPath $pom.FullName -Raw
        if (-not $content.Contains("<version>$ExpectedVersion</version>")) {
            throw "MORPHEUS $ExpectedVersion version missing from $($pom.FullName)"
        }
        if ($content.Contains('<version>1.0.0</version>')) {
            throw "Stale MORPHEUS 1.0.0 version remains in $($pom.FullName)"
        }
    }
    Write-Host "Maven reactor version: PASS ($ExpectedVersion across $expectedPoms POMs)"
}

function Assert-PackagedM25M26 {
    $launcher = Join-Path $repo 'validation-output\m27\dist\.m20-windows\image\morpheus\morpheus.exe'
    if (-not (Test-Path -LiteralPath $launcher)) { throw "R2 packaged launcher is missing: $launcher" }

    $jarTool = Join-Path $env:JAVA_HOME 'bin\jar.exe'
    if (-not (Test-Path -LiteralPath $jarTool)) { throw "jar tool not found under JAVA_HOME=$env:JAVA_HOME" }
    $shadedJar = Get-ChildItem (Join-Path $repo 'morpheus-cli\target') -Filter 'morpheus-cli-*-all.jar' |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($null -eq $shadedJar) { throw 'Shaded MORPHEUS CLI JAR not found' }
    $entries = & $jarTool tf $shadedJar.FullName
    Assert-NativeSuccess 'Inspect shaded MORPHEUS JAR'

    foreach ($entry in @(
        'com/morpheus/application/policy/PolicyPackService.class',
        'com/morpheus/application/policy/PolicyEvaluationService.class',
        'com/morpheus/store/sqlite/adapter/SqlitePolicyPackStore.class',
        'com/morpheus/cli/command/MorpheusPolicyCli.class',
        'com/morpheus/mcp/MorpheusPolicyMcpTools.class',
        'com/morpheus/api/MorpheusPolicyApiService.class',
        'com/morpheus/api/routes/owncontext/MorpheusPolicyHttpRoutes.class',
        'db/migration/V015__policy_packs.sql',
        'com/morpheus/api/remote/MorpheusRemoteHttpServer.class',
        'com/morpheus/api/remote/MorpheusRemoteIdentityFile.class',
        'com/morpheus/api/remote/MorpheusRemoteRole.class',
        'com/morpheus/store/sqlite/runtime/SqliteServerMaintenance.class',
        'com/morpheus/cli/launch/RemoteApiLaunchOptions.class',
        'com/morpheus/cli/command/MorpheusServerCli.class')) {
        if ($entries -notcontains $entry) { throw "R2 packaged runtime is missing $entry" }
    }

    $help = (& $launcher help) -join "`n"
    if ($LASTEXITCODE -ne 0 `
            -or $help -notmatch 'Policy packs / governance automation \(M25\)' `
            -or $help -notmatch 'Team / remote server \(M26, opt-in\)') {
        throw "R2 packaged M25/M26 CLI help smoke failed: $help"
    }
    Write-Host 'Packaged M25 policy + M26 remote classes, migration and CLI surfaces: PASS'
}

Write-Host "R2 exact-head validation SHA: $validationSha"
$initialTracked = @(git status --porcelain --untracked-files=no)
if ($initialTracked.Count -ne 0) {
    throw "R2 exact-head gate requires no tracked workspace delta before validation:`n$($initialTracked -join "`n")"
}

Assert-ReactorVersion $Version

& (Join-Path $PSScriptRoot 'validate-m27.ps1') -Version $Version -BaseRef $BaseRef -SkipPortable:$SkipPortable
Assert-NativeSuccess 'M27 inherited exact-head gate'

$upgradeReport = Join-Path $repo 'morpheus-store-sqlite\target\surefire-reports\TEST-com.morpheus.store.sqlite.runtime.ReleasedSchemaUpgradeTest.xml'
if (-not (Test-Path -LiteralPath $upgradeReport)) { throw "R2 upgrade report is missing: $upgradeReport" }
[xml]$upgrade = Get-Content -LiteralPath $upgradeReport -Raw
if ([int]$upgrade.testsuite.tests -lt 1 -or [int]$upgrade.testsuite.failures -ne 0 -or [int]$upgrade.testsuite.errors -ne 0) {
    throw "R2 upgrade compatibility test failed: tests=$($upgrade.testsuite.tests) failures=$($upgrade.testsuite.failures) errors=$($upgrade.testsuite.errors)"
}
# One case per distinct level the declaration names, read from the declaration: a level dropped from it, or a
# factory that stopped iterating over it, must not leave the gate green.
$releasedLevels = Join-Path $repo 'morpheus-store-sqlite\src\test\resources\released-schema-levels.properties'
if (-not (Test-Path -LiteralPath $releasedLevels)) { throw "R2 released schema levels are missing: $releasedLevels" }
$levels = @(Get-Content -LiteralPath $releasedLevels |
    ForEach-Object { $_.Trim() } |
    Where-Object { $_ -and -not $_.StartsWith('#') -and -not $_.StartsWith('!') } |
    ForEach-Object { [int](($_ -split '[=:]', 2)[1].Trim()) } |
    Sort-Object -Unique)
if ($levels.Count -eq 0) { throw 'R2 released schema levels declare no level' }
$expectedCases = (1..$levels.Count) -join ','
$factories = [ordered]@{}
foreach ($case in @($upgrade.testsuite.testcase)) {
    if ($null -ne $case -and $case.name -match '^(.+\(\))\[(\d+)\]$') {
        if (-not $factories.Contains($matches[1])) { $factories[$matches[1]] = @() }
        $factories[$matches[1]] += [int]$matches[2]
    }
}
if ($factories.Count -eq 0) { throw 'R2 upgrade compatibility test generated no case per released schema level' }
foreach ($factory in $factories.Keys) {
    $cases = @($factories[$factory] | Sort-Object -Unique)
    if (($cases -join ',') -ne $expectedCases -or $factories[$factory].Count -ne $cases.Count) {
        $ran = $factories[$factory].Count
        throw "R2 upgrade compatibility test $factory ran $ran cases, expected one per released schema level $($levels -join ',')"
    }
}
Write-Host "SQLite upgrade from every released schema level: PASS ($($levels.Count) levels x $($factories.Count) factories)"

$packagedM25M26 = 'SKIPPED'
if (-not $SkipPortable) {
    Assert-PackagedM25M26
    $packagedM25M26 = 'PASS'
}

$portableBuilt = -not $SkipPortable
$installerBuilt = $false
if (-not $SkipInstaller) {
    if ($SkipPortable) {
        & .\distribution\build-portable.ps1 -Version $Version -OutputDirectory 'validation-output\r2\dist'
        Assert-NativeSuccess 'R2 Windows portable build'
        $installerOutput = 'validation-output\r2\dist'
        $portableBuilt = $true
    } else {
        $installerOutput = 'validation-output\m27\dist'
    }

    & .\distribution\build-installer.ps1 -Version $Version -OutputDirectory $installerOutput -SkipPortable
    Assert-NativeSuccess 'R2 Windows installer build'
    $setup = Join-Path $repo "$installerOutput\MORPHEUS-$Version-windows-x64-setup.exe"
    $setupHash = $setup + '.sha256'
    if (-not (Test-Path -LiteralPath $setup) -or -not (Test-Path -LiteralPath $setupHash)) {
        throw "R2 setup or checksum is missing under $installerOutput"
    }
    $installerBuilt = $true
    Write-Host "Windows installer + checksum: PASS ($setup)"
}

$rootPom = Get-Content -LiteralPath (Join-Path $repo 'pom.xml') -Raw
if (-not $rootPom.Contains("<version>$Version</version>")) { throw "Root POM is not $Version" }
$windowsRelease = Get-Content -LiteralPath (Join-Path $repo 'distribution\build-release.ps1') -Raw
$linuxRelease = Get-Content -LiteralPath (Join-Path $repo 'distribution\build-release.sh') -Raw
if (-not $windowsRelease.Contains("[string]`$Version = '$Version'")) { throw 'Windows release default version is incoherent' }
if (-not $linuxRelease.Contains('VERSION="${1:-' + $Version + '}"')) { throw 'Linux release default version is incoherent' }
Write-Host 'Release script default versions: PASS'

$currentSha = (git rev-parse HEAD).Trim()
if ($currentSha -ne $validationSha) { throw "HEAD changed during R2 validation: $validationSha -> $currentSha" }
$finalTracked = @(git status --porcelain --untracked-files=no)
if ($finalTracked.Count -ne 0) {
    throw "Tracked workspace delta appeared during R2 validation:`n$($finalTracked -join "`n")"
}

$m27SummaryPath = Join-Path $repo 'validation-output\m27\validation-summary.txt'
if (-not (Test-Path -LiteralPath $m27SummaryPath)) { throw "Inherited M27 summary missing: $m27SummaryPath" }
$m27Summary = @{}
Get-Content -LiteralPath $m27SummaryPath | ForEach-Object {
    if ($_ -match '^([^=]+)=(.*)$') { $m27Summary[$matches[1]] = $matches[2] }
}

$summary = @(
    'R2 VALIDATION PASS',
    "sha=$validationSha",
    "baseRef=$BaseRef",
    "version=$Version",
    "tests=$($m27Summary.tests)",
    "architectureTests=$($m27Summary.architectureTests)",
    "lineCoverage=$($m27Summary.lineCoverage)",
    "branchCoverage=$($m27Summary.branchCoverage)",
    'reactorVersion=PASS',
    'sqliteV012ToV015Upgrade=PASS',
    'policyPacks=PASS',
    'remoteServer=PASS',
    'assistedReasoning=PASS',
    'surfaceConvergence=PASS',
    "packagedM25M26=$packagedM25M26",
    'sbom=PASS',
    'provenance=PASS',
    "portable=$portableBuilt",
    "installer=$installerBuilt",
    'postGateExecutableDelta=NONE')
$summary | Set-Content -Encoding UTF8 (Join-Path $outputRoot 'validation-summary.txt')
$summary | ForEach-Object { Write-Host $_ }