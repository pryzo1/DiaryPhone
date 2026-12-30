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
    $jdk = Join-Path $workspace 'toolchain\jdk17\jdk-17.0.21.1+2'
    if (Test-Path $jdk) {
        $env:JAVA_HOME = $jdk
        $env:PATH = "$jdk\bin;$env:PATH"
    }
    & $gradle -p $repoDir assembleDebug --no-daemon
    if ($LASTEXITCODE -ne 0) { throw 'Сборка не удалась' }
}
$apkSrc = Join-Path $repoDir 'app\build\outputs\apk\debug\app-debug.apk'
if (-not (Test-Path $apkSrc)) { throw "APK не найден: $apkSrc" }

# Папка для ассетов релиза.
$stage = Join-Path $env:TEMP "diaryphone-release-$tag"
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Path $stage | Out-Null
$apkAsset = Join-Path $stage 'DnevnikPhone.apk'
Copy-Item $apkSrc $apkAsset -Force
$workspaceApk = Join-Path $workspace 'DnevnikPhone-debug.apk'
if ($workspace) { Copy-Item $apkSrc $workspaceApk -Force -ErrorAction SilentlyContinue }

$hash = (Get-FileHash $apkAsset -Algorithm SHA256).Hash.ToLowerInvariant()
$size = (Get-Item $apkAsset).Length
# -NotesFile (UTF-8) надёжнее для кириллицы, чем -Notes через командную строку.
if ($NotesFile) {
    if (-not (Test-Path $NotesFile)) { throw "Файл с описанием не найден: $NotesFile" }
    $Notes = [IO.File]::ReadAllText($NotesFile, [Text.Encoding]::UTF8).Trim()
}
if (-not $Notes) { $Notes = "Обновление Дневника до версии $versionName." }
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
