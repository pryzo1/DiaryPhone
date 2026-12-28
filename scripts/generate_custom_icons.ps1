# Generates the "build your own icon" assets for the DiaryPhone app:
#   - res/mipmap/ic_custom_<bg>_<symbol>.xml  (vector icons, bg x symbol combinations)
#   - java/ru/absol/diaryphone/CustomIconAssets.kt (resource id table)
#   - activity-alias entries in AndroidManifest.xml (between CUSTOM_ICONS markers)
#   - AppThemeIconCustom<Bg> styles in res/values/styles.xml and res/values-v31/styles.xml
#
# Pure ASCII on purpose: Windows PowerShell 5.1 reads BOM-less scripts as ANSI.
# Run:  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\generate_custom_icons.ps1

$ErrorActionPreference = 'Stop'

$repoDir = Split-Path -Parent $PSScriptRoot
$resDir = Join-Path $repoDir 'app\src\main\res'
$mipmapDir = Join-Path $resDir 'mipmap'
$javaDir = Join-Path $repoDir 'app\src\main\java\ru\absol\diaryphone'
$manifestPath = Join-Path $repoDir 'app\src\main\AndroidManifest.xml'
$stylesPath = Join-Path $resDir 'values\styles.xml'
$stylesV31Path = Join-Path $resDir 'values-v31\styles.xml'
$utf8 = New-Object System.Text.UTF8Encoding($false)

# id, icon background colour, window/splash background colour
$backgrounds = @(
    @{ id = 'violet';   bg = '#6A4CF0'; win = '#1B1042' },
    @{ id = 'crimson';  bg = '#D63A55'; win = '#2A070D' },
    @{ id = 'ocean';    bg = '#2B6FE8'; win = '#05101F' },
    @{ id = 'emerald';  bg = '#129C78'; win = '#071714' },
    @{ id = 'amber';    bg = '#C77A16'; win = '#161005' },
    @{ id = 'rose';     bg = '#D9468F'; win = '#1E0713' },
    @{ id = 'teal';     bg = '#0E9FB5'; win = '#041A1F' },
    @{ id = 'graphite'; bg = '#3C3C4C'; win = '#07070A' }
)

# id, 24x24 Material icon path
$symbols = @(
    @{ id = 'diary';    path = 'M19,3h-4.18C14.4,1.84 13.3,1 12,1c-1.3,0 -2.4,0.84 -2.82,2H5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM12,3c0.55,0 1,0.45 1,1s-0.45,1 -1,1 -1,-0.45 -1,-1 0.45,-1 1,-1zM14,17H7v-2h7v2zM17,13H7v-2h10v2zM17,9H7V7h10v2z' },
    @{ id = 'star';     path = 'M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z' },
    @{ id = 'bell';     path = 'M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.9,2 2,2zM18,16v-5c0,-3.07 -1.63,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68C7.64,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z' },
    @{ id = 'school';   path = 'M12,3L1,9l4,2.18v6L12,21l7,-3.82v-6l2,-1.09V17h2V9L12,3zM12,18.72l-5,-2.73v-4.77l5,2.73 5,-2.73v4.77L12,18.72zM12,11.91l-5,-2.73 5,-2.73 5,2.73L12,11.91z' },
    @{ id = 'chat';     path = 'M20,2H4C2.9,2 2,2.9 2,4v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM6,9h12v2H6V9zM14,14H6v-2h8v2zM18,8H6V6h12v2z' },
    @{ id = 'calendar'; path = 'M19,3h-1V1h-2v2H8V1H6v2H5c-1.11,0 -1.99,0.9 -1.99,2L3,19c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM19,19H5V8h14v11zM7,10h5v5H7z' },
    @{ id = 'search';   path = 'M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z' },
    @{ id = 'check';    path = 'M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z' }
)

function Capitalize([string]$text) {
    if (-not $text) { return $text }
    return $text.Substring(0, 1).ToUpperInvariant() + $text.Substring(1)
}

function Replace-Block([string]$text, [string]$startMarker, [string]$endMarker, [string]$block) {
    $start = $text.IndexOf($startMarker)
    $end = $text.IndexOf($endMarker)
    if ($start -lt 0 -or $end -lt 0 -or $end -lt $start) {
        throw "Markers not found: $startMarker / $endMarker"
    }
    $before = $text.Substring(0, $start + $startMarker.Length)
    $after = $text.Substring($end)
    return $before + "`n" + $block.TrimEnd() + "`n        " + $after
}

foreach ($bg in $backgrounds) {
    foreach ($sym in $symbols) {
        $name = "ic_custom_$($bg.id)_$($sym.id)"
        $vector = @"
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="48dp"
    android:height="48dp"
    android:viewportWidth="48"
    android:viewportHeight="48">
    <path
        android:pathData="M10,2h28a8,8 0 0 1 8,8v28a8,8 0 0 1 -8,8h-28a8,8 0 0 1 -8,-8v-28a8,8 0 0 1 8,-8z"
        android:fillColor="$($bg.bg)" />
    <path
        android:pathData="M8.5,24a15.5,15.5 0 1,0 31,0a15.5,15.5 0 1,0 -31,0z"
        android:fillColor="#33FFFFFF" />
    <group
        android:translateX="10.8"
        android:translateY="10.8"
        android:scaleX="1.1"
        android:scaleY="1.1">
        <path
            android:pathData="$($sym.path)"
            android:fillColor="#FFFFFF" />
    </group>
</vector>
"@
        [IO.File]::WriteAllText((Join-Path $mipmapDir "$name.xml"), $vector, $utf8)
    }
}

# Resource id table for Kotlin.
$kt = New-Object System.Text.StringBuilder
[void]$kt.AppendLine('package ru.absol.diaryphone')
[void]$kt.AppendLine()
[void]$kt.AppendLine('// Generated by scripts/generate_custom_icons.ps1 - do not edit manually.')
[void]$kt.AppendLine('// Format: background id, symbol id, vector icon resource.')
[void]$kt.AppendLine('object CustomIconAssets {')
[void]$kt.AppendLine('    val entries: List<Triple<String, String, Int>> = listOf(')
$rows = @()
foreach ($bg in $backgrounds) {
    foreach ($sym in $symbols) {
        $rows += "        Triple(`"$($bg.id)`", `"$($sym.id)`", R.mipmap.ic_custom_$($bg.id)_$($sym.id))"
    }
}
[void]$kt.AppendLine(($rows -join ",`r`n"))
[void]$kt.AppendLine('    )')
[void]$kt.AppendLine('}')
[IO.File]::WriteAllText((Join-Path $javaDir 'CustomIconAssets.kt'), $kt.ToString(), $utf8)

# Manifest aliases.
$aliases = @()
foreach ($bg in $backgrounds) {
    $theme = "AppThemeIconCustom" + (Capitalize $bg.id)
    foreach ($sym in $symbols) {
        $name = "IconCustom" + (Capitalize $bg.id) + (Capitalize $sym.id)
        $res = "@mipmap/ic_custom_$($bg.id)_$($sym.id)"
        $aliases += @"
        <activity-alias
            android:name=".$name"
            android:targetActivity=".MainActivity"
            android:enabled="false"
            android:exported="true"
            android:icon="$res"
            android:roundIcon="$res"
            android:label="@string/app_name"
            android:theme="@style/$theme">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <meta-data
                android:name="android.app.shortcuts"
                android:resource="@xml/shortcuts" />
        </activity-alias>

"@
    }
}
$manifest = [IO.File]::ReadAllText($manifestPath, $utf8)
$manifest = Replace-Block $manifest '<!-- CUSTOM_ICONS_START -->' '<!-- CUSTOM_ICONS_END -->' ($aliases -join "`r`n")
[IO.File]::WriteAllText($manifestPath, $manifest, $utf8)

# Style blocks (base and v31).
function Build-Styles([bool]$v31) {
    $css = @()
    foreach ($bg in $backgrounds) {
        $style = "AppThemeIconCustom" + (Capitalize $bg.id)
        if ($v31) {
            $css += @"
    <style name="$style" parent="@style/AppTheme">
        <item name="android:windowBackground">$($bg.win)</item>
        <item name="android:windowSplashScreenBackground">$($bg.win)</item>
        <item name="android:windowSplashScreenAnimatedIcon">@drawable/ic_splash_blank</item>
    </style>
"@
        } else {
            $css += @"
    <style name="$style" parent="@style/AppTheme">
        <item name="android:windowBackground">$($bg.win)</item>
    </style>
"@
        }
    }
    return ($css -join "`r`n")
}

$styles = [IO.File]::ReadAllText($stylesPath, $utf8)
$styles = Replace-Block $styles '<!-- CUSTOM_ICON_STYLES_START -->' '<!-- CUSTOM_ICON_STYLES_END -->' (Build-Styles $false)
[IO.File]::WriteAllText($stylesPath, $styles, $utf8)

$stylesV31 = [IO.File]::ReadAllText($stylesV31Path, $utf8)
$stylesV31 = Replace-Block $stylesV31 '<!-- CUSTOM_ICON_STYLES_START -->' '<!-- CUSTOM_ICON_STYLES_END -->' (Build-Styles $true)
[IO.File]::WriteAllText($stylesV31Path, $stylesV31, $utf8)

Write-Host ("Generated {0} icons ({1} backgrounds x {2} symbols)." -f ($backgrounds.Count * $symbols.Count), $backgrounds.Count, $symbols.Count)
