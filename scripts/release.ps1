<#
.SYNOPSIS
    Builds a signed EasyautoLink release APK locally and publishes it to GitHub Releases for in-app OTA updates.
.EXAMPLE
    .\scripts\release.ps1 -Version 2.0.2
    .\scripts\release.ps1 -Version 2.1.0-beta.1 -Prerelease
    .\scripts\release.ps1 -Version 2.0.2 -DryRun
#>
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?$')]
    [string]$Version,

    [switch]$Prerelease,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'

$RepoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $RepoRoot
try {
    if (-not (Test-Path 'keystore.properties')) {
        throw 'Missing keystore.properties in project root. Release builds require a signing keystore.'
    }

    if (-not $env:JAVA_HOME) {
        if (Test-Path 'C:\Program Files\Java\jdk-17') {
            $env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
        } else {
            throw 'JAVA_HOME is not set and C:\Program Files\Java\jdk-17 was not found.'
        }
    }

    if (-not $env:ANDROID_HOME) {
        $defaultSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
        if (Test-Path $defaultSdk) {
            $env:ANDROID_HOME = $defaultSdk
        } else {
            throw 'ANDROID_HOME is not set and default Android SDK folder was not found.'
        }
    }

    $tag = "v$Version"
    $isPrerelease = $Prerelease.IsPresent -or ($Version -like '*-*')

    # Update versionCode (+1) and versionName in app/build.gradle.kts if needed.
    $gradleFile = Join-Path $RepoRoot 'app\build.gradle.kts'
    $gradleText = Get-Content -Path $gradleFile -Raw
    $nameMatch = [regex]::Match($gradleText, 'versionName\s*=\s*"([^"]+)"')
    $codeMatch = [regex]::Match($gradleText, 'versionCode\s*=\s*(\d+)')
    if (-not $nameMatch.Success -or -not $codeMatch.Success) {
        throw 'Could not locate versionCode / versionName in app/build.gradle.kts.'
    }

    $currentVersion = $nameMatch.Groups[1].Value
    $currentCode = [int]$codeMatch.Groups[1].Value
    if ($currentVersion -ne $Version) {
        $nextCode = $currentCode + 1
        Write-Host "Bumping version: $currentVersion ($currentCode) -> $Version ($nextCode)"
        $gradleText = [regex]::Replace($gradleText, 'versionCode\s*=\s*\d+', "versionCode = $nextCode", 1)
        $gradleText = [regex]::Replace($gradleText, 'versionName\s*=\s*"[^"]+"', "versionName = `"$Version`"", 1)
        Set-Content -Path $gradleFile -Value $gradleText -NoNewline -Encoding UTF8
    } else {
        Write-Host "app/build.gradle.kts already set to version $Version (versionCode $currentCode)"
    }

    Write-Host 'Building signed release APK...'
    & .\gradlew.bat assembleRelease --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle assembleRelease failed with exit code $LASTEXITCODE" }

    $builtApk = Join-Path $RepoRoot 'app\build\outputs\apk\release\app-release.apk'
    if (-not (Test-Path $builtApk)) {
        throw "Release APK not found at $builtApk"
    }

    $distDir = Join-Path $RepoRoot 'app\build\release-dist'
    New-Item -ItemType Directory -Force -Path $distDir | Out-Null
    $distApk = Join-Path $distDir 'EasyautoLink.apk'
    $distSha = Join-Path $distDir 'EasyautoLink.apk.sha256'
    Copy-Item -Force $builtApk $distApk

    # Verify APK signature and capture certificate SHA-256.
    $apksigner = Get-ChildItem (Join-Path $env:ANDROID_HOME 'build-tools') -Directory |
        Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName 'apksigner.bat' } |
        Where-Object { Test-Path $_ } |
        Select-Object -First 1

    $certSha = $null
    if ($apksigner) {
        $sigOutput = & $apksigner verify --print-certs $distApk 2>&1
        if ($LASTEXITCODE -ne 0) {
            throw "APK signature verification failed:`n$sigOutput"
        }
        $certLine = $sigOutput | Select-String -Pattern 'certificate SHA-256 digest:\s*([0-9a-fA-F]+)' | Select-Object -First 1
        if ($certLine) {
            $certSha = $certLine.Matches[0].Groups[1].Value.ToLowerInvariant()
        }
    }

    $apkSha = (Get-FileHash -Path $distApk -Algorithm SHA256).Hash.ToLowerInvariant()
    "$apkSha  EasyautoLink.apk`n" | Set-Content -Path $distSha -NoNewline -Encoding ASCII
    $apkSizeMb = [math]::Round((Get-Item $distApk).Length / 1MB, 2)

    Write-Host "Built EasyautoLink.apk ($apkSizeMb MB)"
    Write-Host "APK SHA-256:  $apkSha"
    if ($certSha) { Write-Host "Cert SHA-256: $certSha" }

    if ($DryRun) {
        Write-Host "DryRun enabled: skipping git commit/push and GitHub Release creation. Artifacts are in $distDir"
        return
    }

    # Commit version bump if app/build.gradle.kts has uncommitted changes.
    $gradleStatus = git status --porcelain app/build.gradle.kts
    if ($gradleStatus) {
        git add app/build.gradle.kts
        if ($LASTEXITCODE -ne 0) { throw 'git add failed' }
        git commit -m "release: $tag"
        if ($LASTEXITCODE -ne 0) { throw 'git commit failed' }
    }

    git push origin main
    if ($LASTEXITCODE -ne 0) { throw 'git push origin main failed' }

    $ghArgs = @(
        'release', 'create', $tag,
        $distApk, $distSha,
        '--title', "EasyautoLink $tag",
        '--generate-notes'
    )
    if ($isPrerelease) { $ghArgs += '--prerelease' }

    Write-Host "Publishing GitHub Release $tag..."
    & gh @ghArgs
    if ($LASTEXITCODE -ne 0) { throw "gh release create failed with exit code $LASTEXITCODE" }

    Write-Host "Published $tag! Open EasyautoLink -> Settings -> Updates -> Check for updates."
} finally {
    Pop-Location
}
