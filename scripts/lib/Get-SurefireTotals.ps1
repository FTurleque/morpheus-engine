# Counts the executions the Maven build recorded, for the validators that compare them with a presence ratchet.
#
# Usage (dot-sourced): Get-SurefireTotals -Root <repository root> [-Module <declared module>]
#
# The only reports read are <Root>/<module>/target/surefire-reports/TEST-*.xml, for the modules the root POM declares in
# its <module> elements. A copy of the repository under .claude/worktrees/, an archive unpacked under the tree or any
# other directory that happens to hold surefire reports is never counted: a walk over the whole tree counted every one of
# them and made a total that no ratchet is calibrated on. A declared module that has no report contributes nothing.
#
# Surefire names each invocation of a test factory, of a parameterised or of a repeated test `method()[N]`; a declared
# test method keeps its bare name. Written and Generated are the two parts of Tests, which is the Surefire total.
# scripts/lib/surefire-totals.sh counts the same on the other platform; scripts/tests/test_surefire_totals.py replays
# the same cases against both.

function Get-DeclaredReactorModules([string]$Root) {
    $pomPath = Join-Path $Root 'pom.xml'
    if (-not (Test-Path -LiteralPath $pomPath -PathType Leaf)) {
        throw "Surefire totals: the root POM is missing: $pomPath"
    }
    [xml]$pom = Get-Content -LiteralPath $pomPath -Raw
    $namespace = New-Object System.Xml.XmlNamespaceManager($pom.NameTable)
    $namespace.AddNamespace('m', 'http://maven.apache.org/POM/4.0.0')
    $names = @($pom.SelectNodes('/m:project/m:modules/m:module', $namespace) |
        ForEach-Object { $_.InnerText.Trim() } |
        Where-Object { $_ -ne '' })
    if ($names.Count -eq 0) {
        throw "Surefire totals: the root POM declares no reactor module: $pomPath"
    }
    return $names
}

function Get-SurefireReportFiles([string]$Root, [string]$Module = '') {
    $modules = @(Get-DeclaredReactorModules $Root)
    if ($Module -ne '') {
        if ($modules -notcontains $Module) {
            throw "Surefire totals: $Module is not a module the root POM declares"
        }
        $modules = @($Module)
    }
    $reports = New-Object System.Collections.Generic.List[object]
    foreach ($name in $modules) {
        $directory = Join-Path (Join-Path (Join-Path $Root $name) 'target') 'surefire-reports'
        if (-not (Test-Path -LiteralPath $directory -PathType Container)) { continue }
        foreach ($report in @(Get-ChildItem -LiteralPath $directory -File -Filter 'TEST-*.xml')) {
            $reports.Add($report)
        }
    }
    return $reports.ToArray()
}

function Get-SurefireTotals([string]$Root, [string]$Module = '') {
    $result = [ordered]@{ Tests = 0; Written = 0; Generated = 0; Failures = 0; Errors = 0; Skipped = 0; Suites = 0 }
    foreach ($report in @(Get-SurefireReportFiles -Root $Root -Module $Module)) {
        [xml]$document = Get-Content -LiteralPath $report.FullName -Raw
        $suite = $document.testsuite
        if ($null -eq $suite) { continue }
        $invoked = @($suite.SelectNodes('testcase') | Where-Object { $_.GetAttribute('name') -match '\[[0-9]+\]$' }).Count
        $result.Tests += [int]$suite.tests
        $result.Generated += $invoked
        $result.Written += [int]$suite.tests - $invoked
        $result.Failures += [int]$suite.failures
        $result.Errors += [int]$suite.errors
        $result.Skipped += [int]$suite.skipped
        $result.Suites++
    }
    return [pscustomobject]$result
}
