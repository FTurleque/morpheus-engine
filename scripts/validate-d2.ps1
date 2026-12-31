[CmdletBinding()]
param(
    [string]$Version = '1.2.6',
    [string]$BaseRef = 'origin/main',
    [switch]$SkipSecurityScan,
    [switch]$SkipPortable
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'lib\Read-QualityRatchets.ps1')
. (Join-Path $PSScriptRoot 'lib\Get-SurefireTotals.ps1')
. (Join-Path $PSScriptRoot 'lib\Test-PresenceFloor.ps1')
$ProgressPreference = 'SilentlyContinue'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location $repo
$outputRoot = Join-Path $repo 'validation-output\d2'
New-Item -ItemType Directory -Force -Path $outputRoot | Out-Null
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
Remove-Item -LiteralPath (Join-Path $outputRoot 'validation-summary.txt') -Force -ErrorAction SilentlyContinue
$validationSha = (git rev-parse HEAD).Trim()

# The presence minimums are the living ratchets, never a copy: D2 once compared against its own literals and passed a
# repository that had lost most of its tests. Read here, before the long build, so a missing key fails at once.
$ratchetsPath = Join-Path $repo 'config\m21-quality-ratchets.properties'
$testsMinimum = [int](Get-QualityRatchet -Path $ratchetsPath -Key 'testsMinimum' -Kind integer)
$generatedTestsMinimum = [int](Get-QualityRatchet -Path $ratchetsPath -Key 'generatedTestsMinimum' -Kind integer)
$architectureTestsMinimum = [int](Get-QualityRatchet -Path $ratchetsPath -Key 'architectureTestsMinimum' -Kind integer)
$presenceFloorMargin = [int](Get-QualityRatchet -Path $ratchetsPath -Key 'presenceFloorMarginMaximum' -Kind integer)

function Assert-NativeSuccess([string]$Label) {
    if ($LASTEXITCODE -ne 0) { throw "$Label failed with exit code $LASTEXITCODE" }
}

function Resolve-BaseRef([string]$Requested) {
    & git rev-parse --verify --quiet "$Requested^{commit}" *> $null
    if ($LASTEXITCODE -eq 0) { return $Requested }
    & git rev-parse --verify --quiet 'main^{commit}' *> $null
    if ($LASTEXITCODE -eq 0) { return 'main' }
    throw "D2 base ref not found: $Requested (fallback main also missing)"
}

function Assert-ReactorVersion([string]$ExpectedVersion) {
    $rootPomPath = Join-Path $repo 'pom.xml'
    [xml]$rootPomXml = Get-Content -LiteralPath $rootPomPath -Raw
    $namespace = New-Object System.Xml.XmlNamespaceManager($rootPomXml.NameTable)
    $namespace.AddNamespace('m', 'http://maven.apache.org/POM/4.0.0')
    $modules = @($rootPomXml.SelectNodes('/m:project/m:modules/m:module', $namespace))
    if ($modules.Count -eq 0) { throw 'D2 root POM declares no reactor modules' }

    $expectedPomPaths = @($rootPomPath)
    foreach ($module in $modules) {
        $moduleName = $module.InnerText.Trim()
        if ([string]::IsNullOrWhiteSpace($moduleName)) { throw 'D2 root POM contains an empty module declaration' }
        $expectedPomPaths += Join-Path (Join-Path $repo $moduleName) 'pom.xml'
    }
    $expectedPomPaths = @($expectedPomPaths | ForEach-Object { [IO.Path]::GetFullPath($_) } | Sort-Object -Unique)

    # The POMs a checkout holds are the ones Git lists, so a copy of the repository under .claude/worktrees is not counted.
    $listed = @(git ls-files --cached --others --exclude-standard -- '*pom.xml')
    if ($LASTEXITCODE -ne 0) { throw 'D2 could not list the POMs of the checkout' }
    $poms = @($listed | Where-Object { (Split-Path -Leaf $_) -eq 'pom.xml' } |
        ForEach-Object { Get-Item -LiteralPath (Join-Path $repo $_) -ErrorAction SilentlyContinue } |
        Where-Object { $null -ne $_ })
    $actualPomPaths = @($poms.FullName | ForEach-Object { [IO.Path]::GetFullPath($_) } | Sort-Object -Unique)
    if ($actualPomPaths.Count -ne $expectedPomPaths.Count) {
        throw "Unexpected Maven reactor POM count: $($actualPomPaths.Count), expected $($expectedPomPaths.Count) from root modules"
    }
    foreach ($expectedPom in $expectedPomPaths) {
        if ($actualPomPaths -notcontains $expectedPom) {
            throw "Expected Maven reactor POM missing or unexpected POM present: $expectedPom"
        }
    }
    foreach ($pom in $poms) {
        $content = Get-Content -LiteralPath $pom.FullName -Raw
        if (-not $content.Contains("<version>$ExpectedVersion</version>")) {
            throw "MORPHEUS $ExpectedVersion version missing from $($pom.FullName)"
        }
    }
    Write-Host "D2 reactor: PASS ($($modules.Count) modules / $($expectedPomPaths.Count) Maven projects)"
}

function Read-KeyValueFile([string]$Path) {
    $result = @{}
    Get-Content -LiteralPath $Path | ForEach-Object {
        if ($_ -match '^([^=]+)=(.*)$') { $result[$matches[1]] = $matches[2] }
    }
    return $result
}

$BaseRef = Resolve-BaseRef $BaseRef
Write-Host "D2 exact-head validation SHA: $validationSha"
Write-Host "D2 diff base: $BaseRef"

$initialTracked = @(git status --porcelain --untracked-files=no)
if ($initialTracked.Count -ne 0) {
    throw "D2 exact-head gate requires no tracked workspace delta before validation:`n$($initialTracked -join "`n")"
}

& git diff --check "$BaseRef...HEAD"
Assert-NativeSuccess 'D2 git diff check'

$changedFiles = @(git diff --name-only "$BaseRef...HEAD")
if ($changedFiles | Where-Object { $_ -like '.github/workflows/*' }) {
    throw 'D2 is local-only and must not modify GitHub Actions workflows'
}
Write-Host 'D2 no-CI scope: PASS (.github/workflows delta NONE)'

Assert-ReactorVersion $Version
$pom = Get-Content -LiteralPath (Join-Path $repo 'pom.xml') -Raw
foreach ($token in @(
    '<jackson.version>3.3.1</jackson.version>',
    '<sqlite-jdbc.version>3.55.0.0</sqlite-jdbc.version>',
    '<dependency-check.maven.plugin.version>13.1.0</dependency-check.maven.plugin.version>',
    '<failOnWarning>true</failOnWarning>',
    '<id>d2-security</id>',
    '<failBuildOnCVSS>7.0</failBuildOnCVSS>',
    '<failBuildOnUnusedSuppressionRule>true</failBuildOnUnusedSuppressionRule>',
    'config/dependency-check-suppressions.xml')) {
    if (-not $pom.Contains($token)) { throw "D2 dependency/quality token missing from pom.xml: $token" }
}
Write-Host 'D2 dependency baseline: PASS'

& .\mvnw.cmd clean verify
Assert-NativeSuccess 'D2 Maven clean verify'

$totals = Get-SurefireTotals $repo
$architecture = Get-SurefireTotals -Root $repo -Module 'morpheus-architecture-tests'
$writtenTests = $totals.Written
$generatedTests = $totals.Generated
$failures = $totals.Failures
$errors = $totals.Errors
$skipped = $totals.Skipped
$architectureTests = $architecture.Written
if ($failures -ne 0 -or $errors -ne 0) {
    throw "D2 Surefire failures=$failures errors=$errors"
}
if ($writtenTests -lt $testsMinimum) {
    throw "D2 test baseline regression: $writtenTests < $testsMinimum written executions (testsMinimum in $ratchetsPath)"
}
Write-Host "D2 written tests: PASS ($writtenTests >= $testsMinimum)"
if ($generatedTests -lt $generatedTestsMinimum) {
    throw "D2 generated test baseline regression: $generatedTests < $generatedTestsMinimum generated executions (generatedTestsMinimum in $ratchetsPath)"
}
if ($architectureTests -lt $architectureTestsMinimum) {
    throw "D2 architecture baseline regression: $architectureTests < $architectureTestsMinimum (architectureTestsMinimum in $ratchetsPath)"
}
Write-Host "D2 tests: PASS ($writtenTests written >= $testsMinimum, $generatedTests generated >= $generatedTestsMinimum, architecture=$architectureTests >= $architectureTestsMinimum, skipped=$skipped)"
$presenceFloorWarnings = @(Test-PresenceFloor -Margin $presenceFloorMargin -Floors @(
    @{ Key = 'testsMinimum'; Count = $writtenTests; Floor = $testsMinimum }
    @{ Key = 'generatedTestsMinimum'; Count = $generatedTests; Floor = $generatedTestsMinimum }
    @{ Key = 'architectureTestsMinimum'; Count = $architectureTests; Floor = $architectureTestsMinimum }))

$coveragePath = Join-Path $repo 'morpheus-architecture-tests\target\m21-aggregate-coverage-summary.txt'
& (Join-Path $PSScriptRoot 'lib\Require-AggregateCoverageEvidence.ps1') -EvidencePath $coveragePath
$coverage = Read-KeyValueFile $coveragePath
$lineCoverage = [double]::Parse($coverage.lineRatio, [Globalization.CultureInfo]::InvariantCulture)
$branchCoverage = [double]::Parse($coverage.branchRatio, [Globalization.CultureInfo]::InvariantCulture)
if ($lineCoverage -lt 0.40) { throw "D2 line coverage below 0.40: $lineCoverage" }
if ($branchCoverage -lt 0.35) { throw "D2 branch coverage below 0.35: $branchCoverage" }
Write-Host "D2 coverage: PASS (line=$lineCoverage branch=$branchCoverage, D2 floor 0.40/0.35)"

$sbomJson = Join-Path $repo 'target\m21-supply-chain\morpheus-sbom.json'
$sbomXml = Join-Path $repo 'target\m21-supply-chain\morpheus-sbom.xml'
if (-not (Test-Path -LiteralPath $sbomJson -PathType Leaf) -or -not (Test-Path -LiteralPath $sbomXml -PathType Leaf)) {
    throw 'D2 CycloneDX aggregate SBOM JSON/XML missing after clean verify'
}
Write-Host 'D2 SBOM: PASS'

$securityScan = 'SKIPPED'
if (-not $SkipSecurityScan) {
    # The refresh is apart from the scan, as in .github/workflows/security.yml: a failed refresh is never read as a
    # finding, and the scan never updates. The key is passed by the name of its variable, never by its value. Without a
    # key the anonymous NVD API update is not attempted: the key-less data feeds are used.
    $nvdDatafeedUrl = 'https://nvd.nist.gov/feeds/json/cve/2.0/nvdcve-2.0-{0}.json.gz'
    $refreshed = $false
    if (-not [string]::IsNullOrEmpty($env:NVD_API_KEY)) {
        & .\mvnw.cmd '-Pd2-security' '-DnvdApiKeyEnvironmentVariable=NVD_API_KEY' 'org.owasp:dependency-check-maven:13.1.0:update-only'
        if ($LASTEXITCODE -eq 0) {
            $refreshed = $true
        } else {
            Write-Host 'D2 SCA: the NVD API refresh failed with NVD_API_KEY defined; trying the NVD data feeds'
        }
    } else {
        Write-Host 'D2 SCA: NVD_API_KEY is not defined; refreshing from the NVD data feeds'
    }
    if (-not $refreshed) {
        & .\mvnw.cmd '-Pd2-security' "-DnvdDatafeedUrl=$nvdDatafeedUrl" 'org.owasp:dependency-check-maven:13.1.0:update-only'
        if ($LASTEXITCODE -ne 0) { throw 'D2 dependency-check database refresh failed: no source renewed it, so nothing is scanned' }
    }
    & .\mvnw.cmd '-Pd2-security' '-DautoUpdate=false' 'org.owasp:dependency-check-maven:13.1.0:aggregate'
    Assert-NativeSuccess 'D2 OWASP Dependency-Check aggregate'
    $securityReport = Join-Path $repo 'target\d2-security\dependency-check-report.json'
    if (-not (Test-Path -LiteralPath $securityReport -PathType Leaf)) {
        throw "D2 dependency-check JSON report missing: $securityReport"
    }
    $securityScan = 'PASS'
    Write-Host 'D2 SCA: PASS (OWASP Dependency-Check, CVSS >= 7 fails the gate)'
}

$portable = 'SKIPPED'
if (-not $SkipPortable) {
    $dist = 'validation-output\d2\dist'
    & .\distribution\build-portable.ps1 -Version $Version -OutputDirectory $dist
    Assert-NativeSuccess 'D2 Windows portable build'
    $launcher = Join-Path $repo "$dist\.m20-windows\image\morpheus\morpheus.exe"
    if (-not (Test-Path -LiteralPath $launcher -PathType Leaf)) {
        throw "D2 packaged launcher missing: $launcher"
    }
    $productInfoRaw = & $launcher --json product-info
    Assert-NativeSuccess 'D2 packaged product-info smoke'
    $productInfo = $productInfoRaw | ConvertFrom-Json
    if ($productInfo.version -ne $Version) {
        throw "D2 packaged version mismatch: $($productInfo.version) != $Version"
    }
    $portable = 'PASS'
    Write-Host 'D2 Windows portable: PASS'
}

$currentSha = (git rev-parse HEAD).Trim()
if ($currentSha -ne $validationSha) { throw "HEAD changed during D2 validation: $validationSha -> $currentSha" }
$finalTracked = @(git status --porcelain --untracked-files=no)
if ($finalTracked.Count -ne 0) {
    throw "Tracked workspace delta appeared during D2 validation:`n$($finalTracked -join "`n")"
}

$summary = @(
    'D2 VALIDATION PASS',
    "sha=$validationSha",
    "baseRef=$BaseRef",
    "version=$Version",
    "tests=$($writtenTests + $generatedTests)",
    "writtenTests=$writtenTests",
    "generatedTests=$generatedTests",
    "skippedTests=$skipped",
    "architectureTests=$architectureTests",
    "lineCoverage=$($coverage.lineRatio)",
    "branchCoverage=$($coverage.branchRatio)",
    'dependencyHygiene=PASS',
    "securityScan=$securityScan",
    'sbom=PASS',
    "portable=$portable",
    'ciUsed=false',
    'ciWorkflowDelta=NONE',
    'workspaceTrackedClean=PASS') + $presenceFloorWarnings
$summary | Set-Content -Encoding UTF8 (Join-Path $outputRoot 'validation-summary.txt')
$summary | ForEach-Object { Write-Host $_ }
