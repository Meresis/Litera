# Construit et contrôle la livraison locale. Aucune opération Git ni publication.
[CmdletBinding()]
param([switch]$VerifyOnly)

$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $gradle = Get-Content -LiteralPath 'app/build.gradle.kts' -Raw -Encoding UTF8
    $version = [regex]::Match($gradle, '(?m)^\s*versionName\s*=\s*"(\d+\.\d+)"').Groups[1].Value
    $code = [regex]::Match($gradle, '(?m)^\s*versionCode\s*=\s*(\d+)').Groups[1].Value
    if (!$version -or !$code) { throw 'Version Android introuvable.' }
    $resource = 'changelog_v' + $version.Replace('.', '_')
    $locales = 'values','values-fr','values-en','values-de','values-es','values-pt','values-it','values-ru','values-zh-rCN','values-ja','values-tr','values-ar'
    foreach ($locale in $locales) {
        [xml]$strings = Get-Content -LiteralPath "app/src/main/res/$locale/strings.xml" -Raw -Encoding UTF8
        $items = $strings.SelectNodes("/resources/string-array[@name='$resource']/item")
        if (!$items.Count -or @($items | Where-Object { !$_.InnerText.Trim() }).Count) {
            throw "Journal $version incomplet dans $locale"
        }
    }

    $sdk = $env:ANDROID_HOME
    if (!$sdk) { $sdk = $env:ANDROID_SDK_ROOT }
    if (!$sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
    $tools = Get-ChildItem -LiteralPath "$sdk/build-tools" -Directory |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
        Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
    if (!$tools) { throw 'Android SDK Build Tools introuvables.' }
    if (!$VerifyOnly) {
        .\gradlew.bat lintDebug testDebugUnitTest compileDebugAndroidTestKotlin assembleRelease exportVersionedApk --no-daemon --no-parallel --no-watch-fs
        if ($LASTEXITCODE -ne 0) { throw "Échec de Gradle ($LASTEXITCODE)" }
    }

    $total = 0
    foreach ($report in Get-ChildItem -Path 'app/build/test-results/testDebugUnitTest/TEST-*.xml') {
        [xml]$junit = Get-Content -LiteralPath $report.FullName -Raw -Encoding UTF8
        $suite = $junit.testsuite
        if ([int]$suite.failures + [int]$suite.errors + [int]$suite.skipped -ne 0) {
            throw "Tests en échec ou ignorés dans $($suite.name)"
        }
        $total += [int]$suite.tests
    }
    if (!$total) { throw 'Aucun résultat JUnit.' }
    [xml]$lint = Get-Content -LiteralPath 'app/build/reports/lint-results-debug.xml' -Raw -Encoding UTF8
    $issues = $lint.SelectNodes('/issues/issue')
    $blocking = $issues | Where-Object {
        $_.severity -in 'Fatal','Error' -or $_.id -match '^(MissingTranslation$|ExtraTranslation$|Rtl)'
    }
    if ($blocking) { throw "Lint bloquant : $($blocking.id -join ', ')" }

    $apk = "dist/Litera_v$version.apk"
    $digest = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash
    if ($digest -ne (Get-FileHash -LiteralPath 'app/build/outputs/apk/release/app-release.apk' -Algorithm SHA256).Hash) {
        throw "L’APK exporté diffère du build release."
    }
    $badging = & "$($tools.FullName)/aapt.exe" dump badging $apk
    if ($LASTEXITCODE -ne 0 -or !$badging[0].StartsWith("package: name='com.litera.app' versionCode='$code' versionName='$version'") -or
        $badging -match '^application-debuggable') { throw 'Paquet, version ou mode release incorrect.' }
    $manifestPath = 'app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
    [xml]$merged = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8
    $permissions = $merged.SelectNodes('/manifest/uses-permission') | ForEach-Object {
        $_.GetAttribute('name', 'http://schemas.android.com/apk/res/android')
    }
    if ($permissions -contains 'android.permission.REQUEST_INSTALL_PACKAGES' -or
        $permissions -notcontains 'android.permission.FOREGROUND_SERVICE_DATA_SYNC') {
        throw 'Permissions inattendues dans le manifeste release.'
    }
    $signatures = & "$($tools.FullName)/apksigner.bat" verify --verbose --print-certs $apk
    if ($LASTEXITCODE -ne 0 -or !($signatures -match '^Verified using v2 scheme .*: true$') -or
        !($signatures -match '^Verified using v3 scheme .*: true$') -or
        !($signatures -match '^Signer #1 certificate SHA-1 digest: f29a28e54aa70983a1711f9461a75df08126eafa$')) {
        throw 'Vérification de la signature officielle v2 et v3 impossible.'
    }
    [pscustomobject]@{
        Version = $version
        VersionCode = $code
        Tests = $total
        LintWarnings = @($issues | Where-Object { $_.severity -eq 'Warning' }).Count
        Apk = $apk
        SHA256 = $digest
    }
} finally {
    Pop-Location
}
