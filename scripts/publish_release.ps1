param(
    [string]$Notes = "",
    [string]$NotesFile = "",
    [string]$Repo = "pryzo1/DiaryPhone",
    [switch]$SkipBuild
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8

$repoDir = Split-Path -Parent $PSScriptRoot
$workspace = Split-Path -Parent $repoDir
$gradle = Join-Path $repoDir 'gradlew.bat'
$gradleFile = Join-Path $repoDir 'app\build.gradle.kts'

$jdk = Join-Path $workspace 'toolchain\jdk17\jdk-17.0.21.1+2'
if (Test-Path $jdk) {
    $env:JAVA_HOME = $jdk
    $env:PATH = "$jdk\bin;$env:PATH"
}

# Где лежат свойства release-ключа (тот же порядок поиска, что в app/build.gradle.kts).
$keystorePropsCandidates = @()
if ($env:DIARYPHONE_KEYSTORE_PROPERTIES) { $keystorePropsCandidates += $env:DIARYPHONE_KEYSTORE_PROPERTIES }
$keystorePropsCandidates += (Join-Path $workspace 'backups\diaryphone-release.properties')
$keystorePropsCandidates += (Join-Path $repoDir 'keystore.properties')
$keystoreProps = $keystorePropsCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1

$gh = Join-Path $workspace 'toolchain\gh\bin\gh.exe'
if (-not (Test-Path $gh)) { $gh = (Get-Command gh -ErrorAction SilentlyContinue).Source }
if (-not $gh) { throw 'Не найден GitHub CLI (gh). Установите gh или добавьте его в PATH.' }

$gradleText = Get-Content $gradleFile -Raw -Encoding UTF8
$versionCode = [int]([regex]::Match($gradleText, 'versionCode\s*=\s*(\d+)').Groups[1].Value)
$versionName = [regex]::Match($gradleText, 'versionName\s*=\s*"([^"]+)"').Groups[1].Value
if ($versionCode -le 0 -or -not $versionName) { throw 'Не удалось прочитать версию из app/build.gradle.kts' }
$tag = "v$versionName"
Write-Host "Версия: $versionName (versionCode $versionCode), тег $tag"

if (-not $SkipBuild) {
    if (-not $keystoreProps) {
        throw 'Не найден файл свойств release-ключа (backups\diaryphone-release.properties) — release-сборка невозможна.'
    }
    & $gradle -p $repoDir assembleRelease --no-daemon
    if ($LASTEXITCODE -ne 0) { throw 'Сборка не удалась' }
}
$apkSrc = Join-Path $repoDir 'app\build\outputs\apk\release\app-release.apk'
if (-not (Test-Path $apkSrc)) { throw "APK не найден: $apkSrc" }

# Проверка, что APK не отладочный и подписан release-ключом DiaryPhone.
$buildTools = Join-Path $workspace 'toolchain\sdk\build-tools\35.0.0'
$aapt = Join-Path $buildTools 'aapt.exe'
if (Test-Path $aapt) {
    $badging = & $aapt dump badging $apkSrc 2>$null
    if ($badging -match 'application-debuggable') { throw 'APK помечен как application-debuggable — релиз не публикуется' }
}
$apksigner = Join-Path $buildTools 'apksigner.bat'
if (Test-Path $apksigner) {
    $prevSigPref = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $sigOut = & $apksigner verify --print-certs $apkSrc 2>&1 | ForEach-Object { "$_" }
    $sigCode = $LASTEXITCODE
    $ErrorActionPreference = $prevSigPref
    if ($sigCode -ne 0) { throw "Подпись APK не прошла проверку:`n$($sigOut -join "`n")" }
    $dn = $sigOut | Where-Object { $_ -match 'Signer #1 certificate DN:' } | Select-Object -First 1
    if ($dn -notmatch 'CN=DiaryPhone') { throw "APK подписан не release-ключом DiaryPhone: $dn" }
    Write-Host $dn.Trim()
}

# Папка для ассетов релиза.
$stage = Join-Path $env:TEMP "diaryphone-release-$tag"
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Path $stage | Out-Null
$apkAsset = Join-Path $stage 'DnevnikPhone.apk'
Copy-Item $apkSrc $apkAsset -Force
$workspaceApk = Join-Path $workspace 'DnevnikPhone.apk'
if ($workspace) { Copy-Item $apkSrc $workspaceApk -Force -ErrorAction SilentlyContinue }

$hash = (Get-FileHash $apkAsset -Algorithm SHA256).Hash.ToLowerInvariant()
$size = (Get-Item $apkAsset).Length
# -NotesFile (UTF-8) надёжнее для кириллицы, чем -Notes через командную строку.
if ($NotesFile) {
    if (-not (Test-Path $NotesFile)) { throw "Файл с описанием не найден: $NotesFile" }
    $Notes = [IO.File]::ReadAllText($NotesFile, [Text.Encoding]::UTF8).Trim()
}
# Описание не обязательно: если его не передали, оставляем пустым — ни в окне
# обновления, ни в «Что нового», ни на GitHub ничего лишнего не пишется.
$publishedAt = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ')
$update = [ordered]@{
    versionCode = $versionCode
    versionName = $versionName
    apkUrl = "https://github.com/$Repo/releases/latest/download/DnevnikPhone.apk"
    sha256 = $hash
    size = $size
    notes = $Notes
    publishedAt = $publishedAt
} | ConvertTo-Json
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $stage 'update.json'), $update, $utf8NoBom)
$notesAsset = Join-Path $stage 'notes.txt'
[IO.File]::WriteAllText($notesAsset, $Notes, $utf8NoBom)

# Публикация релиза на GitHub (обновляем ассеты, если релиз с таким тегом уже есть).
$prevPref = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
& $gh release view $tag --repo $Repo --json tagName 2>$null | Out-Null
$exists = ($LASTEXITCODE -eq 0)
$ErrorActionPreference = $prevPref
if ($exists) {
    & $gh release upload $tag --repo $Repo $apkAsset (Join-Path $stage 'update.json') --clobber
    if ($LASTEXITCODE -eq 0) {
        & $gh release edit $tag --repo $Repo --notes-file $notesAsset
    }
} else {
    & $gh release create $tag --repo $Repo $apkAsset (Join-Path $stage 'update.json') --title "Дневник $versionName" --notes-file $notesAsset --latest
}
if ($LASTEXITCODE -ne 0) { throw 'Не удалось опубликовать релиз' }
Write-Host "Готово: https://github.com/$Repo/releases/tag/$tag"
