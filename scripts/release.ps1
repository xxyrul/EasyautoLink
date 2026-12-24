<#
.SYNOPSIS
    Builds a signed EasyautoLink release APK locally and publishes it to Gitea Releases (xvyrul/EasyautoLink) for in-app OTA updates.
.EXAMPLE
    .\scripts\release.ps1 -Version 2.1.3
    .\scripts\release.ps1 -Version 2.2.0-beta.1 -Prerelease
    .\scripts\release.ps1 -Version 2.1.2 -DryRun
#>
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?$')]
    [string]$Version,

    [string]$NotesFile,
    [switch]$Prerelease,
    [switch]$AlsoGitHub,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$GiteaHost = 'https://gitea.com'
$GiteaOwner = 'xvyrul'
$GiteaRepo = 'EasyautoLink'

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
        Write-Host "DryRun enabled: skipping git push and Gitea Release creation. Artifacts are in $distDir"
        return
    }

    $giteaToken = $env:GITEA_TOKEN
    $tokenFile = Join-Path $RepoRoot 'gitea.token'
    if (-not $giteaToken -and (Test-Path $tokenFile)) {
        $giteaToken = (Get-Content -Path $tokenFile -Raw).Trim()
    }
    if (-not $giteaToken) {
        throw "Missing Gitea token. Set `$env:GITEA_TOKEN or save your Gitea personal access token in gitignored $tokenFile (create one at $GiteaHost/user/settings/applications)."
    }

    # Commit version bump if app/build.gradle.kts has uncommitted changes.
    $gradleStatus = git status --porcelain app/build.gradle.kts
    if ($gradleStatus) {
        git add app/build.gradle.kts
        if ($LASTEXITCODE -ne 0) { throw 'git add failed' }
        git commit -m "release: $tag"
        if ($LASTEXITCODE -ne 0) { throw 'git commit failed' }
    }

    # Push main branch to Gitea (using token auth) and optionally GitHub origin.
    $giteaPushUrl = "https://${GiteaOwner}:${giteaToken}@gitea.com/${GiteaOwner}/${GiteaRepo}.git"
    git push $giteaPushUrl main
    if ($LASTEXITCODE -ne 0) { throw 'git push to Gitea main failed' }

    if ($AlsoGitHub) {
        git push origin main
        if ($LASTEXITCODE -ne 0) { throw 'git push origin main failed' }
    }

    $releaseNotes = if ($NotesFile -and (Test-Path $NotesFile)) {
        Get-Content -Path $NotesFile -Raw
    } else {
        "## EasyautoLink $tag`n`n### Verification`n- **APK Size:** $apkSizeMb MB`n- **APK SHA-256:** ``$apkSha``" + $(if ($certSha) { "`n- **Signing Certificate SHA-256:** ``$certSha``" } else { '' })
    }

    $notesTmp = Join-Path $distDir 'release-notes.txt'
    Set-Content -Path $notesTmp -Value $releaseNotes -Encoding UTF8

    Write-Host "Publishing Gitea Release $tag..."
    $env:GITEA_RELEASE_TOKEN = $giteaToken
    $env:GITEA_RELEASE_TAG = $tag
    $env:GITEA_RELEASE_PRERELEASE = if ($isPrerelease) { '1' } else { '0' }
    $env:GITEA_RELEASE_NOTES_FILE = $notesTmp
    $env:GITEA_RELEASE_APK = $distApk
    $env:GITEA_RELEASE_SHA = $distSha

    @'
import json, os, urllib.error, urllib.parse, urllib.request, uuid

base = "https://gitea.com/api/v1/repos/xvyrul/EasyautoLink/releases"
token = os.environ["GITEA_RELEASE_TOKEN"]
tag = os.environ["GITEA_RELEASE_TAG"]
prerelease = os.environ["GITEA_RELEASE_PRERELEASE"] == "1"
notes = open(os.environ["GITEA_RELEASE_NOTES_FILE"], "r", encoding="utf-8").read()
headers = {
    "Authorization": f"token {token}",
    "Accept": "application/json",
    "User-Agent": "EasyautoLink-Release",
}

def req(url, method="GET", data=None, content_type=None):
    h = dict(headers)
    if content_type:
        h["Content-Type"] = content_type
    r = urllib.request.Request(url, data=data, headers=h, method=method)
    with urllib.request.urlopen(r) as resp:
        raw = resp.read()
        return json.loads(raw.decode("utf-8")) if raw else None

try:
    rel = req(f"{base}/tags/{urllib.parse.quote(tag)}")
except urllib.error.HTTPError as e:
    if e.code != 404:
        raise
    payload = json.dumps({
        "tag_name": tag,
        "target_commitish": "main",
        "name": f"EasyautoLink {tag}",
        "body": notes,
        "draft": False,
        "prerelease": prerelease,
    }).encode("utf-8")
    rel = req(base, method="POST", data=payload, content_type="application/json")

rel_id = rel["id"]
existing = {a["name"]: a["id"] for a in (rel.get("assets") or [])}

for path, mime in [
    (os.environ["GITEA_RELEASE_APK"], "application/vnd.android.package-archive"),
    (os.environ["GITEA_RELEASE_SHA"], "text/plain"),
]:
    name = os.path.basename(path)
    if name in existing:
        req(f"{base}/{rel_id}/assets/{existing[name]}", method="DELETE")
    boundary = f"----EasyautoLink{uuid.uuid4().hex}"
    file_bytes = open(path, "rb").read()
    body = (
        f"--{boundary}\r\n"
        f'Content-Disposition: form-data; name="attachment"; filename="{name}"\r\n'
        f"Content-Type: {mime}\r\n\r\n"
    ).encode("utf-8") + file_bytes + f"\r\n--{boundary}--\r\n".encode("utf-8")
    url = f"{base}/{rel_id}/assets?name={urllib.parse.quote(name)}"
    req(url, method="POST", data=body, content_type=f"multipart/form-data; boundary={boundary}")
    print(f"Uploaded {name} ({len(file_bytes)} bytes) to Gitea release {tag}")

print("Release URL:", rel.get("html_url"))
'@ | python -
    if ($LASTEXITCODE -ne 0) { throw 'Gitea release publish failed' }

    if ($AlsoGitHub) {
        $ghArgs = @(
            'release', 'create', $tag,
            $distApk, $distSha,
            '--title', "EasyautoLink $tag",
            '--notes-file', $notesTmp
        )
        if ($isPrerelease) { $ghArgs += '--prerelease' }
        & gh @ghArgs
    }

    Write-Host "Published $tag to Gitea! Open EasyautoLink -> Settings -> Updates -> Check for updates."
} finally {
    Remove-Item Env:GITEA_RELEASE_TOKEN -ErrorAction SilentlyContinue
    Pop-Location
}
