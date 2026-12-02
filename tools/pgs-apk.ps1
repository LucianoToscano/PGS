[CmdletBinding()]
param(
    [ValidateSet('Preview', 'Candidate', 'Quick', 'QuickRoot')]
    [string]$Mode = 'Preview'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$python = $env:PGS_PYTHON
if (!$python -and $env:LOCALAPPDATA) {
    $managedPython = Join-Path $env:LOCALAPPDATA 'Python\pythoncore-3.13-64\python.exe'
    if (Test-Path -LiteralPath $managedPython) { $python = $managedPython }
}
if (!$python) { $python = (Get-Command python.exe -ErrorAction Stop).Source }
& $python -c "import sys; assert sys.version_info >= (3, 12), 'Python 3.12+ required'"
if ($LASTEXITCODE -ne 0) { throw 'Configure PGS_PYTHON para apontar para o Python 3.12 ou superior.' }

Push-Location -LiteralPath $root
try {
    if ($Mode -in 'Quick', 'QuickRoot') {
        $options = @('--open-folder')
        if ($Mode -eq 'QuickRoot') { $options += '--root' }
        & $python -X utf8 -B (Join-Path $PSScriptRoot 'pgs_quick_build.py') @options
        exit $LASTEXITCODE
    }

    if ($Mode -eq 'Candidate') {
        & $python -B (Join-Path $PSScriptRoot 'pgs_candidate_plan.py')
        exit $LASTEXITCODE
    }

    $sdk = $env:ANDROID_SDK_ROOT
    if (!$sdk) { $sdk = $env:ANDROID_HOME }
    if (!$sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $platform = 'android-36'
    $buildTools = '36.0.0'
    if (!(Test-Path -LiteralPath (Join-Path $sdk "platforms\$platform\android.jar")) -or
        !(Test-Path -LiteralPath (Join-Path $sdk "build-tools\$buildTools\apksigner.bat"))) {
        throw 'No SDK Manager do Android Studio, instale Android 16 (API 36) e Build-Tools 36.0.0.'
    }
    $env:ANDROID_HOME = $sdk
    $env:ANDROID_SDK_ROOT = $sdk
    $env:PGS_ANDROID_PLATFORM = $platform
    $env:PGS_BUILD_TOOLS = $buildTools
    foreach ($name in 'PGS_KEYSTORE', 'PGS_KEY_ALIAS', 'PGS_STORE_PASSWORD', 'PGS_KEY_PASSWORD', 'PGS_VERSION') {
        [Environment]::SetEnvironmentVariable($name, $null, 'Process')
    }
    $lockPath = Join-Path $root 'pgs\build\studio-preview.lock'
    $null = New-Item -ItemType Directory -Force -Path (Split-Path -Parent $lockPath)
    try { $lock = [IO.File]::Open($lockPath, 'OpenOrCreate', 'ReadWrite', 'None') }
    catch [IO.IOException] { throw 'Uma compilação da prévia já está em andamento nesta pasta.' }
    try {
        & $python -B (Join-Path $root 'pgs\build.py')
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        $apk = Join-Path $root 'pgs\build\pgs-preview.apk'
        & (Join-Path $sdk "build-tools\$buildTools\apksigner.bat") verify $apk
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao verificar a assinatura de desenvolvimento.' }
        $digest = [Security.Cryptography.SHA256]::Create()
        $stream = [IO.File]::OpenRead($apk)
        try {
            $sha = [BitConverter]::ToString($digest.ComputeHash($stream)).Replace('-', '').ToLowerInvariant()
        } finally {
            $stream.Dispose()
            $digest.Dispose()
        }
        Write-Output "Prévia Android: $apk"
        Write-Output "SHA-256: $sha"
    } finally {
        $lock.Dispose()
    }
} finally {
    Pop-Location
}
