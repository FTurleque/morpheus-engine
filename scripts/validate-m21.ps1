[CmdletBinding()]
param(
    [string]$Version = '1.2.2',
    [string]$BaseRef = 'origin/main',
    [switch]$SkipPortable
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'lib\Read-QualityRatchets.ps1')
$ProgressPreference = 'SilentlyContinue'

$repo = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location $repo
$outputRoot = Join-Path $repo 'validation-output\m21'
New-Item -ItemType Directory -Force -Path $outputRoot | Out-Null
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
Remove-Item -LiteralPath (Join-Path $outputRoot 'validation-summary.txt') -Force -ErrorAction SilentlyContinue
$validationSha = (git rev-parse HEAD).Trim()

function Show-NativeStep([string]$Label, [scriptblock]$Command) {
    Write-Host ''
    Write-Host ('=' * 78)
    Write-Host $Label
    Write-Host ('=' * 78)
    & $Command
    if ($LASTEXITCODE -ne 0) {
        throw "$Label failed with exit code $LASTEXITCODE"
    }
}

function Get-SurefireTotals([string]$Root) {
    # Surefire names each invocation of a test factory, of a parameterised or of a repeated test `method()[N]`; a declared
    # test method keeps its bare name. Tests is the total, Generated the part of it a factory or a template yielded.
    $result = [ordered]@{ Tests = 0; Generated = 0; Failures = 0; Errors = 0; Skipped = 0; Suites = 0 }
    $reports = @(Get-ChildItem -Path $Root -Recurse -File -Filter 'TEST-*.xml' -ErrorAction SilentlyContinue |
        Where-Object { $_.FullName -match '[\\/]target[\\/]surefire-reports[\\/]' })
    foreach ($report in $reports) {
        [xml]$document = Get-Content -LiteralPath $report.FullName -Raw
        $suite = $document.testsuite
        if ($null -eq $suite) { continue }
        $result.Tests += [int]$suite.tests
        $result.Generated += @($suite.SelectNodes('testcase') | Where-Object { $_.GetAttribute('name') -match '\[[0-9]+\]$' }).Count
        $result.Failures += [int]$suite.failures
        $result.Errors += [int]$suite.errors
        $result.Skipped += [int]$suite.skipped
        $result.Suites++
    }
    return [pscustomobject]$result
}

function Get-M21QualityRatchets([string]$Path) {
    # The path and the key names stay here, so a reader of this script sees which ratchets it enforces. Both scales are
    # read so that a missing key fails here rather than in whichever gate happens to run first; only the aggregate pair
    # is compared below, because this validator concludes on the canonical measurement.
    $tests = Get-QualityRatchet -Path $Path -Key 'testsMinimum' -Kind integer
    $generatedTests = Get-QualityRatchet -Path $Path -Key 'generatedTestsMinimum' -Kind integer
    $architectureTests = Get-QualityRatchet -Path $Path -Key 'architectureTestsMinimum' -Kind integer
    $perModuleLine = Get-QualityRatchet -Path $Path -Key 'perModuleLineCoverageMinimum' -Kind ratio
    $perModuleBranch = Get-QualityRatchet -Path $Path -Key 'perModuleBranchCoverageMinimum' -Kind ratio
    $aggregateLine = Get-QualityRatchet -Path $Path -Key 'aggregateLineCoverageMinimum' -Kind ratio
    $aggregateBranch = Get-QualityRatchet -Path $Path -Key 'aggregateBranchCoverageMinimum' -Kind ratio
    $invariant = [Globalization.CultureInfo]::InvariantCulture
    return [pscustomobject]@{
        Tests = [int]$tests
        GeneratedTests = [int]$generatedTests
        ArchitectureTests = [int]$architectureTests
        LineCoverage = [double]::Parse($aggregateLine, $invariant)
        BranchCoverage = [double]::Parse($aggregateBranch, $invariant)
        LineCoverageText = [string]$aggregateLine
        BranchCoverageText = [string]$aggregateBranch
        PerModuleLineCoverage = [double]::Parse($perModuleLine, $invariant)
        PerModuleBranchCoverage = [double]::Parse($perModuleBranch, $invariant)
    }
}

function Get-FreeLoopbackPort {
    $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
    $listener.Start()
    try { return ([System.Net.IPEndPoint]$listener.LocalEndpoint).Port } finally { $listener.Stop() }
}

function Get-PackagedApiVersionAttempt([int]$Port, [string]$DataDirectory) {
    try {
        $capabilityHeaders = @{ 'X-Morpheus-Local-Capability' = (Get-Content -LiteralPath (Join-Path $DataDirectory 'local-api-capability') -Raw).Trim() }
        $response = Invoke-WebRequest -Uri "http://127.0.0.1:$Port/api/v1/version" -Headers $capabilityHeaders -UseBasicParsing -TimeoutSec 2
        if ($response.StatusCode -ne 200) { return $null }
        $payload = $response.Content | ConvertFrom-Json
        return [string]$payload.data.version
    } catch {
        return $null
    }
}

function Wait-PackagedApiVersion([System.Diagnostics.Process]$Process, [int]$Port, [string]$StderrPath, [string]$DataDirectory) {
    for ($attempt = 1; $attempt -le 60; $attempt++) {
        if ($Process.HasExited) {
            $diagnostic = if (Test-Path $StderrPath) { Get-Content $StderrPath -Raw } else { '' }
            throw "Packaged API exited before version check: $diagnostic"
        }
        $actualVersion = Get-PackagedApiVersionAttempt -Port $Port -DataDirectory $DataDirectory
        if (-not [string]::IsNullOrWhiteSpace($actualVersion)) {
            return $actualVersion
        }
        Start-Sleep -Milliseconds 100
    }
    throw 'Packaged API version check timed out'
}

function Assert-PackagedApiVersion([string]$Launcher) {
    $port = Get-FreeLoopbackPort
    # The portable smoke must exercise the same secure storage contract as a real Windows user. GitHub's checkout
    # tree can intentionally inherit broad build ACLs, so using it as MORPHEUS data storage would now (correctly)
    # fail closed. Keep logs/proofs in validation-output, but place sensitive API data under the user's temp root.
    $apiData = Join-Path ([IO.Path]::GetTempPath()) ('morpheus-m21-api-' + [Guid]::NewGuid().ToString('N'))
    $stdout = Join-Path $outputRoot 'api.stdout.log'
    $stderr = Join-Path $outputRoot 'api.stderr.log'
    Remove-Item $stdout, $stderr -Force -ErrorAction SilentlyContinue
    $process = Start-Process -FilePath $Launcher `
        -ArgumentList @('--data-dir', $apiData, 'api', '--host', '127.0.0.1', '--port', "$port") `
        -RedirectStandardOutput $stdout -RedirectStandardError $stderr -WindowStyle Hidden -PassThru
    try {
        $actualVersion = Wait-PackagedApiVersion -Process $process -Port $port -StderrPath $stderr -DataDirectory $apiData
        if ($actualVersion -ne $Version) {
            throw "HTTP product version is $actualVersion; expected $Version"
        }
        Write-Output "HTTP product version convergence: PASS ($Version)"
    } finally {
        if (-not $process.HasExited) { Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue }
        try {
            $process.WaitForExit(5000) | Out-Null
        } catch {
            Write-Verbose "Packaged API process wait failed during cleanup: $($_.Exception.Message)"
        }
        Remove-Item -LiteralPath $apiData -Recurse -Force -ErrorAction SilentlyContinue
    }
}

$ratchetsPath = Join-Path $repo 'config\m21-quality-ratchets.properties'
$ratchets = Get-M21QualityRatchets $ratchetsPath

Write-Host "M21 exact-head validation SHA: $validationSha"
$initialTracked = @(git status --porcelain --untracked-files=no)
if ($initialTracked.Count -ne 0) {
    throw "M21 exact-head gate requires no tracked workspace delta before validation:`n$($initialTracked -join "`n")"
}

git rev-parse --verify --quiet "$BaseRef`^{commit}" *> $null
if ($LASTEXITCODE -ne 0) {
    $BaseRef = 'main'
    git rev-parse --verify --quiet "$BaseRef`^{commit}" *> $null
    if ($LASTEXITCODE -ne 0) {
        throw 'M21 base ref not found: origin/main (fallback main also missing)'
    }
}
Write-Host "M21 diff base: $BaseRef"
Show-NativeStep 'git diff --check' { git diff --check "$BaseRef...HEAD" }
Show-NativeStep 'Maven clean verify' { & .\mvnw.cmd 'clean' 'verify' }

$totals = Get-SurefireTotals $repo
if ($totals.Failures -ne 0 -or $totals.Errors -ne 0) {
    throw "Surefire failures=$($totals.Failures) errors=$($totals.Errors)"
}
$writtenTests = $totals.Tests - $totals.Generated
if ($writtenTests -lt $ratchets.Tests) {
    throw "M21 test baseline regression: $writtenTests < $($ratchets.Tests) written executions (testsMinimum in $ratchetsPath)"
}
Write-Host "Tests: PASS ($writtenTests written, baseline >= $($ratchets.Tests))"
if ($totals.Generated -lt $ratchets.GeneratedTests) {
    throw "M21 generated test baseline regression: $($totals.Generated) < $($ratchets.GeneratedTests) generated executions (generatedTestsMinimum in $ratchetsPath)"
}
Write-Host "Generated tests: PASS ($($totals.Generated), baseline >= $($ratchets.GeneratedTests))"
$architecture = Get-SurefireTotals (Join-Path $repo 'morpheus-architecture-tests')
$architectureWritten = $architecture.Tests - $architecture.Generated
if ($architectureWritten -lt $ratchets.ArchitectureTests) {
    throw "M21 architecture baseline regression: $architectureWritten < $($ratchets.ArchitectureTests) (architectureTestsMinimum in $ratchetsPath)"
}
Write-Host "Architecture: PASS ($architectureWritten written, baseline >= $($ratchets.ArchitectureTests))"

$coverageSummary = Join-Path $repo 'morpheus-architecture-tests\target\m21-aggregate-coverage-summary.txt'
& (Join-Path $PSScriptRoot 'lib\Require-AggregateCoverageEvidence.ps1') -EvidencePath $coverageSummary
$coverage = @{}
Get-Content $coverageSummary | ForEach-Object {
    if ($_ -match '^([^=]+)=(.*)$') { $coverage[$matches[1]] = $matches[2] }
}
$lineRatio = [double]::Parse($coverage.lineRatio, [Globalization.CultureInfo]::InvariantCulture)
$branchRatio = [double]::Parse($coverage.branchRatio, [Globalization.CultureInfo]::InvariantCulture)
if ($lineRatio -lt $ratchets.LineCoverage) {
    throw "M21 line coverage below $($ratchets.LineCoverageText) ratchet: $($coverage.lineRatio)"
}
if ($branchRatio -lt $ratchets.BranchCoverage) {
    throw "M21 branch coverage below $($ratchets.BranchCoverageText) ratchet: $($coverage.branchRatio)"
}
Write-Host "JaCoCo: PASS (scope=aggregate, line=$($coverage.lineRatio), branch=$($coverage.branchRatio), ratchet=$($ratchets.LineCoverageText)/$($ratchets.BranchCoverageText))"

$sbomJson = Join-Path $repo 'target\m21-supply-chain\morpheus-sbom.json'
$sbomXml = Join-Path $repo 'target\m21-supply-chain\morpheus-sbom.xml'
if (-not (Test-Path $sbomJson) -or -not (Test-Path $sbomXml)) {
    throw 'M21 CycloneDX JSON/XML SBOM is missing'
}
& .\scripts\write-build-provenance.ps1
if ($LASTEXITCODE -ne 0) { throw "M21 provenance writer failed with exit code $LASTEXITCODE" }
$provenance = Join-Path $repo 'target\m21-supply-chain\build-provenance.properties'
if (-not (Test-Path $provenance)) { throw 'M21 build provenance is missing' }
Write-Host 'Supply chain: PASS (CycloneDX JSON/XML + provenance)'

if (-not $SkipPortable) {
    & .\distribution\build-portable.ps1 -Version $Version -OutputDirectory 'validation-output\m21\dist'
    if ($LASTEXITCODE -ne 0) { throw "Portable Windows build failed with exit code $LASTEXITCODE" }
    $launcher = Join-Path $repo 'validation-output\m21\dist\.m20-windows\image\morpheus\morpheus.exe'
    if (-not (Test-Path $launcher)) { throw "Packaged launcher not found: $launcher" }

    $productInfoText = (& $launcher --json product-info) -join "`n"
    if ($LASTEXITCODE -ne 0) { throw "Packaged product-info smoke failed: $productInfoText" }
    $productInfo = $productInfoText | ConvertFrom-Json
    if ([string]$productInfo.version -ne $Version -or [string]$productInfo.updateChannel -ne 'stable') {
        throw "Packaged product metadata mismatch: $productInfoText"
    }

    $manifest = Join-Path $outputRoot 'update.properties'
    @(
        "version=$Version"
        'channel=stable'
        'artifactUri=https://example.invalid/morpheus.zip'
        'sha256=dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd'
    ) | Set-Content -Encoding ASCII $manifest
    $updateText = (& $launcher --json update-check --manifest $manifest) -join "`n"
    if ($LASTEXITCODE -ne 0) { throw "Packaged update-check smoke failed: $updateText" }
    $update = $updateText | ConvertFrom-Json
    if ([bool]$update.updateAvailable) { throw "Same-version manifest must not report an update: $updateText" }
    Assert-PackagedApiVersion $launcher
    Write-Host 'Packaged CLI/update/API convergence: PASS'
}

$currentSha = (git rev-parse HEAD).Trim()
if ($currentSha -ne $validationSha) { throw "HEAD changed during M21 validation: $validationSha -> $currentSha" }
$finalTracked = @(git status --porcelain --untracked-files=no)
if ($finalTracked.Count -ne 0) {
    throw "Tracked workspace delta appeared during M21 validation:`n$($finalTracked -join "`n")"
}

$summary = @(
    'M21 VALIDATION PASS'
    "sha=$validationSha"
    "baseRef=$BaseRef"
    "version=$Version"
    "tests=$($totals.Tests)"
    "writtenTests=$writtenTests"
    "generatedTests=$($totals.Generated)"
    "architectureTests=$architectureWritten"
    'coverageScope=aggregate'
    "lineCoverage=$($coverage.lineRatio)"
    "branchCoverage=$($coverage.branchRatio)"
    "qualityRatchets=$($ratchets.Tests)/$($ratchets.GeneratedTests)/$($ratchets.ArchitectureTests)/$($ratchets.LineCoverageText)/$($ratchets.BranchCoverageText)"
    'sbom=PASS'
    'provenance=PASS'
    "portable=$(-not $SkipPortable)"
    'postGateExecutableDelta=NONE'
)
$summary | Set-Content -Encoding UTF8 (Join-Path $outputRoot 'validation-summary.txt')
$summary | ForEach-Object { Write-Host $_ }
