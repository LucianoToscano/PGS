[CmdletBinding()]
param(
    [string]$DataDir = (Join-Path $env:LOCALAPPDATA 'PGSDev\local-ai'),
    [switch]$Install
)

$ErrorActionPreference = 'Stop'
$archive = 'llama-b12924-bin-win-cpu-x64.zip'
$model = 'qwen2.5-coder-1.5b-instruct-q4_k_m.gguf'
$binary = Join-Path $DataDir 'llama-b12924\llama-server.exe'
$modelPath = Join-Path $DataDir $model
$assets = @(
    @{
        Name = $archive
        Url = "https://github.com/ggml-org/llama.cpp/releases/download/b12924/$archive"
        Sha256 = 'd2e3a1375f8471c4e9e79b401f28149b1d9dc5982d681e598c240482c728b834'
    },
    @{
        Name = $model
        Url = "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/f86cb2c1fa58255f8052cc32aeede1b7482d4361/$model"
        Sha256 = 'cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046'
    }
)

if ($Install) {
    $null = New-Item -ItemType Directory -Force -Path $DataDir
    foreach ($asset in $assets) {
        $path = Join-Path $DataDir $asset.Name
        if ((Test-Path -LiteralPath $path) -and
            (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -eq $asset.Sha256) {
            continue
        }
        $partialPath = "$path.$PID.part"
        try {
            curl.exe --fail --silent --show-error --location --retry 2 --output $partialPath $asset.Url
            if ($LASTEXITCODE -ne 0 -or
                (Get-FileHash -LiteralPath $partialPath -Algorithm SHA256).Hash -ne $asset.Sha256) {
                throw "Falha ao verificar $($asset.Name)."
            }
            Move-Item -LiteralPath $partialPath -Destination $path -Force
        } finally {
            if (Test-Path -LiteralPath $partialPath) { Remove-Item -LiteralPath $partialPath -Force }
        }
    }
    Expand-Archive -LiteralPath (Join-Path $DataDir $archive) -DestinationPath (Split-Path -Parent $binary) -Force
}

if (!(Test-Path -LiteralPath $binary) -or !(Test-Path -LiteralPath $modelPath)) {
    throw 'Execute novamente com -Install para obter o binário e o modelo verificados.'
}

$arguments = @('--model', $modelPath, '--alias', 'pgs-local', '--host', '127.0.0.1', '--port', '8787',
    '--cors-origins', 'localhost', '--no-cors-credentials', '--ctx-size', '4096',
    '--parallel', '1', '--threads', '4', '--n-gpu-layers', '0')
& $binary @arguments
exit $LASTEXITCODE
