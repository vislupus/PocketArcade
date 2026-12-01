# Prepares release signing for build-release.bat. Runs without questions:
#  - uses signing\ (release key + keystore.properties) when it is there;
#  - otherwise moves the files of older versions (release.jks and keystore.properties in the
#    project root, the certificate fingerprint in build-local.bat) into signing\;
#  - creates a new key with a random password only when this project has never had one
#    (no key anywhere and no scripts\release-cert.sha256).
# The signing folder ends up with everything about signing: release.jks, keystore.properties,
# a copy of the certificate fingerprint (release-cert.sha256) and a README.txt.
# scripts\release-cert.sha256 is the same fingerprint kept in Git: it is public, and it stops the
# script from making a second key when the signing folder is missing.
# It never overwrites or replaces an existing key and never prints a password.
# Writes build\release-env.bat with EXPECTED_CERT_SHA256 and APP_VERSION for the caller.

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2

# Environment values are read this way so that a missing one is simply empty.
function Get-Env([string]$Name) {
    $v = [System.Environment]::GetEnvironmentVariable($Name)
    if ($null -eq $v) { return '' }
    return $v.Trim()
}

$Root = Split-Path -Parent $PSScriptRoot
$Alias = 'pocketarcade'
$PinFile = Join-Path $Root 'scripts\release-cert.sha256'
$OldPinFile = Join-Path $Root 'release-cert.sha256'
$EnvFile = Join-Path $Root 'build\release-env.bat'
$SignDir = Join-Path $Root 'signing'
if (Get-Env 'POCKETARCADE_SIGNING_DIR') { $SignDir = Get-Env 'POCKETARCADE_SIGNING_DIR' }
$Props = Join-Path $SignDir 'keystore.properties'
$SignPinFile = Join-Path $SignDir 'release-cert.sha256'
$LegacyProps = Join-Path $Root 'keystore.properties'
$PassVar = 'POCKETARCADE_STOREPASS'
# Java reads .properties as ISO-8859-1; using the same keeps every byte (and password) as it is.
$Latin1 = [System.Text.Encoding]::GetEncoding(28591)

function Stop-Setup([string]$Message) {
    Write-Host "ERROR: $Message"
    exit 1
}

$JavaHome = Get-Env 'JAVA_HOME'
if (-not $JavaHome) { Stop-Setup 'JAVA_HOME is not set (scripts\env.bat sets it).' }
$Keytool = Join-Path $JavaHome 'bin\keytool.exe'
if (-not (Test-Path -LiteralPath $Keytool)) { Stop-Setup "keytool.exe not found in $JavaHome\bin." }

# Java .properties reader: key=value or key:value, # and ! comments, backslash escapes.
function Read-Properties([string]$Path) {
    $map = @{}
    foreach ($line in [System.IO.File]::ReadAllLines($Path, $Latin1)) {
        # Like Java: leading blanks are skipped, trailing ones belong to the value.
        $t = $line.TrimStart()
        if ($t.Length -eq 0 -or $t.StartsWith('#') -or $t.StartsWith('!')) { continue }
        $m = [regex]::Match($t, '^([^=:\s]+)\s*[=:]\s*(.*)$')
        if (-not $m.Success) { continue }
        $map[$m.Groups[1].Value] = Expand-Escapes $m.Groups[2].Value
    }
    return $map
}

function Expand-Escapes([string]$Value) {
    $sb = New-Object System.Text.StringBuilder
    $i = 0
    while ($i -lt $Value.Length) {
        $c = $Value[$i]
        if ($c -eq '\' -and $i + 1 -lt $Value.Length) {
            $n = $Value[$i + 1]
            if ($n -ceq 'u' -and $i + 5 -lt $Value.Length) {
                [void]$sb.Append([char][Convert]::ToInt32($Value.Substring($i + 2, 4), 16))
                $i += 6
                continue
            }
            switch -CaseSensitive ($n) {
                't' { [void]$sb.Append("`t") }
                'n' { [void]$sb.Append("`n") }
                'r' { [void]$sb.Append("`r") }
                'f' { [void]$sb.Append("`f") }
                default { [void]$sb.Append($n) }
            }
            $i += 2
            continue
        }
        [void]$sb.Append($c)
        $i++
    }
    return $sb.ToString()
}

# Runs keytool. Its messages go to the console (or nowhere with -Quiet); the exit code is returned.
# Native output on stderr must not stop the script, hence 'Continue' while it runs.
function Invoke-Keytool([string[]]$Arguments, [switch]$Quiet) {
    $saved = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if ($Quiet) { & $Keytool @Arguments 2>&1 | Out-Null } else { & $Keytool @Arguments | Out-Host }
        return $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $saved
    }
}

function Resolve-StoreFile([string]$PropsPath, [string]$StoreFile) {
    $sf = $StoreFile.Replace('/', '\')
    if ([System.IO.Path]::IsPathRooted($sf)) { return $sf }
    return Join-Path (Split-Path -Parent $PropsPath) $sf
}

function Write-Lines([string]$Path, [string[]]$Lines, [System.Text.Encoding]$Encoding = $Latin1) {
    # No byte order mark, CRLF: readable by Java and by cmd.
    [System.IO.File]::WriteAllLines($Path, $Lines, $Encoding)
}

function Write-SigningReadme {
    $readme = Join-Path $SignDir 'README.txt'
    Write-Lines $readme @(
        'Pocket Arcade release signing',
        '',
        'This folder holds the release key (release.jks), its passwords (keystore.properties) and the',
        'SHA-256 fingerprint of its certificate (release-cert.sha256, not secret).',
        'Every update of the app must be signed with this key, otherwise Android refuses to install',
        'it over the installed app. Keep at least one backup of this whole folder somewhere safe.',
        '',
        'The folder is ignored by Git and is never uploaded.',
        'To build on another computer or in a fresh copy of the project, copy this folder into the',
        'project folder (next to build-release.bat), or set POCKETARCADE_SIGNING_DIR in',
        'build-local.bat to wherever it lives.'
    )
}

function Test-InsideRoot([string]$Path) {
    $full = [System.IO.Path]::GetFullPath($Path)
    $base = [System.IO.Path]::GetFullPath($Root).TrimEnd('\') + '\'
    return $full.StartsWith($base, [System.StringComparison]::OrdinalIgnoreCase)
}

if (-not (Test-Path -LiteralPath $SignDir)) { [void](New-Item -ItemType Directory -Path $SignDir) }

# Version 1.3.0 kept the fingerprint in the project root; it now lives in scripts\.
if (Test-Path -LiteralPath $OldPinFile) {
    $oldText = ([System.IO.File]::ReadAllText($OldPinFile)).Trim().ToUpperInvariant()
    if (-not (Test-Path -LiteralPath $PinFile)) {
        Move-Item -LiteralPath $OldPinFile -Destination $PinFile
    } elseif (([System.IO.File]::ReadAllText($PinFile)).Trim().ToUpperInvariant() -eq $oldText) {
        Remove-Item -LiteralPath $OldPinFile
    } else {
        Stop-Setup 'release-cert.sha256 and scripts\release-cert.sha256 hold different fingerprints. Keep the right one in scripts\ and delete the other.'
    }
}

# ---- 1. Make sure signing\keystore.properties exists ------------------------------------------
if (Test-Path -LiteralPath $Props) {
    if (Test-Path -LiteralPath $LegacyProps) {
        Write-Host "NOTE: Both signing\keystore.properties and an old keystore.properties in the project root exist."
        Write-Host "      signing\keystore.properties is used; the old file was left untouched."
    }
} elseif (Test-Path -LiteralPath $LegacyProps) {
    # Older versions kept the key and its passwords in the project root: move them.
    $old = Read-Properties $LegacyProps
    if (-not $old.ContainsKey('storeFile') -or -not $old['storeFile']) { Stop-Setup 'The old keystore.properties has no storeFile entry.' }
    $src = Resolve-StoreFile $LegacyProps $old['storeFile']
    if (-not (Test-Path -LiteralPath $src)) { Stop-Setup "The old keystore.properties points to a key that does not exist: $src" }
    $name = Split-Path -Leaf $src
    $dest = Join-Path $SignDir $name
    if (Test-Path -LiteralPath $dest) {
        if ((Get-FileHash -LiteralPath $dest).Hash -ne (Get-FileHash -LiteralPath $src).Hash) {
            Stop-Setup "signing\$name already exists and differs from $src. Nothing was moved; sort this out by hand."
        }
        if (Test-InsideRoot $src) { Remove-Item -LiteralPath $src }
    } elseif (Test-InsideRoot $src) {
        Move-Item -LiteralPath $src -Destination $dest
    } else {
        # A key outside the project may be used by other projects: copy it, leave the original.
        Copy-Item -LiteralPath $src -Destination $dest
    }
    # Same file, only storeFile now points next to it. Passwords are copied as they are.
    $lines = foreach ($line in [System.IO.File]::ReadAllLines($LegacyProps, $Latin1)) {
        if ($line -match '^\s*storeFile\s*[=:]') { "storeFile=$name" } else { $line }
    }
    Write-Lines $Props $lines
    Remove-Item -LiteralPath $LegacyProps
    Write-SigningReadme
    Write-Host "Moved the release key and keystore.properties into the signing folder."
} else {
    $looseKey = Join-Path $Root 'release.jks'
    if (Test-Path -LiteralPath $looseKey) {
        Move-Item -LiteralPath $looseKey -Destination (Join-Path $SignDir 'release.jks')
        Write-Lines $Props @(
            '# Release signing. Fill in the two passwords of release.jks (same folder). Never commit this file.',
            'storeFile=release.jks',
            'storePassword=CHANGE_ME',
            "keyAlias=$Alias",
            'keyPassword=CHANGE_ME'
        )
        Write-SigningReadme
        Stop-Setup 'release.jks was moved into the signing folder, but its password is unknown. Put it into signing\keystore.properties (replace both CHANGE_ME) and run build-release.bat again.'
    }
    if (Test-Path -LiteralPath $PinFile) {
        Stop-Setup ('The signing folder is missing. This app already has a release key (its fingerprint is in ' +
            'scripts\release-cert.sha256), so no new key is created: a new key could never update the installed app. ' +
            'Copy your signing folder into the project folder and run build-release.bat again. ' +
            '(Building your own copy with your own key? Delete scripts\release-cert.sha256 first.)')
    }
    # First release of this project: create the key with a random password.
    $chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes)
    $rng.Dispose()
    $password = -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
    $store = Join-Path $SignDir 'release.jks'
    Set-Item -Path "Env:$PassVar" -Value $password
    try {
        $code = Invoke-Keytool @('-genkeypair', '-keystore', $store, '-storetype', 'PKCS12', '-alias', $Alias,
            '-keyalg', 'RSA', '-keysize', '2048', '-validity', '36500', '-dname', 'CN=VisLupus, O=VisLupus, C=BG',
            '-storepass:env', $PassVar, '-keypass:env', $PassVar, '-noprompt')
        if ($code -ne 0 -or -not (Test-Path -LiteralPath $store)) { Stop-Setup 'keytool could not create the release key.' }
    } finally {
        Remove-Item -Path "Env:$PassVar" -ErrorAction SilentlyContinue
    }
    Write-Lines $Props @(
        '# Release signing, created by build-release.bat. Never commit this file. Keep a backup of this folder.',
        'storeFile=release.jks',
        "storePassword=$password",
        "keyAlias=$Alias",
        "keyPassword=$password"
    )
    Write-SigningReadme
    Write-Host ''
    Write-Host '*** A new release key was created in the signing folder. ***'
    Write-Host '*** Back up the whole signing folder now: without it no update can be installed. ***'
    Write-Host ''
}

# ---- 2. Check the properties and read the certificate fingerprint ------------------------------
$p = Read-Properties $Props
foreach ($k in 'storeFile', 'storePassword', 'keyAlias', 'keyPassword') {
    if (-not $p.ContainsKey($k) -or -not $p[$k] -or $p[$k] -eq 'CHANGE_ME') {
        Stop-Setup "signing\keystore.properties has no value for $k. Fill it in and run build-release.bat again."
    }
}
$storePath = Resolve-StoreFile $Props $p['storeFile']
if (-not (Test-Path -LiteralPath $storePath)) { Stop-Setup "The release key does not exist: $storePath" }

$der = Join-Path ([System.IO.Path]::GetTempPath()) ('pocketarcade-cert-' + [guid]::NewGuid().ToString('N') + '.der')
$ok = $false
Set-Item -Path "Env:$PassVar" -Value $p['storePassword']
try {
    $code = Invoke-Keytool @('-exportcert', '-keystore', $storePath, '-alias', $p['keyAlias'], '-storepass:env', $PassVar, '-file', $der) -Quiet
    $ok = ($code -eq 0) -and (Test-Path -LiteralPath $der)
} finally {
    Remove-Item -Path "Env:$PassVar" -ErrorAction SilentlyContinue
}
if (-not $ok) { Stop-Setup 'Could not open the release key. Check the passwords and keyAlias in signing\keystore.properties.' }
$fingerprint = (Get-FileHash -LiteralPath $der -Algorithm SHA256).Hash.ToUpperInvariant()
Remove-Item -LiteralPath $der

# ---- 3. The pin: scripts\release-cert.sha256 (not secret, kept in Git) -------------------------
if (Test-Path -LiteralPath $PinFile) {
    $pin = ([System.IO.File]::ReadAllText($PinFile)).Trim().ToUpperInvariant()
    if ($pin -notmatch '^[0-9A-F]{64}$') { Stop-Setup 'scripts\release-cert.sha256 must hold exactly 64 hex digits.' }
    if ($pin -ne $fingerprint) {
        Stop-Setup ("The key in the signing folder is not the key this app is released with.`n" +
            "       Expected certificate: $pin`n       Found:                $fingerprint`n" +
            '       An APK signed with it could not update the installed app. Nothing was built.')
    }
} else {
    Write-Lines $PinFile @($fingerprint)
    Write-Host 'Saved the certificate fingerprint to scripts\release-cert.sha256 (not secret; keep it in Git).'
}

# The signing folder keeps its own copy, so it describes itself wherever it is moved.
$signPin = ''
if (Test-Path -LiteralPath $SignPinFile) { $signPin = ([System.IO.File]::ReadAllText($SignPinFile)).Trim().ToUpperInvariant() }
if ($signPin -ne $fingerprint) {
    if ($signPin) { Write-Host 'NOTE: signing\release-cert.sha256 did not match the key in the folder; it was rewritten.' }
    Write-Lines $SignPinFile @($fingerprint)
}
Write-SigningReadme

# Older versions kept the fingerprint in build-local.bat: check it once more, then drop that line.
$localBat = Join-Path $Root 'build-local.bat'
$oldPin = (Get-Env 'EXPECTED_CERT_SHA256').ToUpperInvariant()
if ($oldPin -and $oldPin -ne $fingerprint) {
    Stop-Setup 'EXPECTED_CERT_SHA256 in build-local.bat does not match the key in the signing folder.'
}
if (Test-Path -LiteralPath $localBat) {
    $all = [System.IO.File]::ReadAllLines($localBat, $Latin1)
    $keep = @($all | Where-Object { $_ -notmatch 'EXPECTED_CERT_SHA256' })
    if ($keep.Count -ne $all.Count) {
        $useful = @($keep | Where-Object { $_.Trim() -and $_.Trim() -notmatch '^(@echo off|rem\b|::)' })
        if ($useful.Count -eq 0) {
            Remove-Item -LiteralPath $localBat
        } else {
            Write-Lines $localBat $keep
        }
        Write-Host 'The certificate fingerprint now lives in scripts\release-cert.sha256 and signing\ (removed from build-local.bat).'
    }
}

# ---- 4. Version for the APK name ---------------------------------------------------------------
$gradle = [System.IO.File]::ReadAllText((Join-Path $Root 'app\build.gradle.kts'))
$vn = [regex]::Match($gradle, 'versionName\s*=\s*"([0-9A-Za-z._-]+)"')
$vc = [regex]::Match($gradle, 'versionCode\s*=\s*([0-9]+)')
if (-not $vn.Success -or -not $vc.Success) { Stop-Setup 'Could not read versionName and versionCode from app\build.gradle.kts.' }

$buildDir = Split-Path -Parent $EnvFile
if (-not (Test-Path -LiteralPath $buildDir)) { [void](New-Item -ItemType Directory -Path $buildDir) }
Write-Lines $EnvFile @(
    '@echo off',
    "set ""EXPECTED_CERT_SHA256=$fingerprint""",
    "set ""APP_VERSION=$($vn.Groups[1].Value)""",
    "set ""APP_VERSION_CODE=$($vc.Groups[1].Value)"""
)
Write-Host "Signing ready: certificate $fingerprint, version $($vn.Groups[1].Value) ($($vc.Groups[1].Value))."
exit 0
