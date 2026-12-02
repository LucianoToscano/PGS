[CmdletBinding()]
param(
    [string]$StudioDirectory = (Join-Path $env:ProgramFiles 'Android\Android Studio')
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$studio = Join-Path $StudioDirectory 'bin\studio64.exe'
$info = Get-Content -LiteralPath (Join-Path $StudioDirectory 'product-info.json') -Raw | ConvertFrom-Json
if ($info.dataDirectoryName -notmatch '^AndroidStudio[\w.]+$' -or !(Test-Path -LiteralPath $studio)) {
    throw 'A instalação do Android Studio não foi reconhecida.'
}

$powerShell = (Get-Command powershell.exe).Source
$script = Join-Path $PSScriptRoot 'pgs-apk.ps1'
$actions = @(
    @{ Name = 'Gerar APK de teste'; Mode = 'Quick'; Description = 'Prepara ou baixa a candidata assinada da main.' },
    @{ Name = 'Gerar APK de teste com Root'; Mode = 'QuickRoot'; Description = 'Inclui o instalador e o módulo Root.' },
    @{ Name = 'Gerar prévia Android'; Mode = 'Preview'; Description = 'Compila e verifica a prévia de desenvolvimento.' },
    @{ Name = 'Preparar candidata assinada'; Mode = 'Candidate'; Description = 'Confere o GitHub e prepara o pedido desativado para revisão.' }
)
$toolsDir = Join-Path $env:APPDATA "Google\$($info.dataDirectoryName)\tools"
$null = New-Item -ItemType Directory -Force -Path $toolsDir
$toolsFile = Join-Path $toolsDir 'PGS APK.xml'
$existing = Test-Path -LiteralPath $toolsFile
if ($existing) {
    [xml]$prior = Get-Content -LiteralPath $toolsFile -Raw
    if ($prior.toolSet.name -ne 'PGS') { throw 'O arquivo de ferramentas existente não pertence à configuração esperada.' }
}

$config = [System.Xml.XmlDocument]::new()
$group = $config.CreateElement('toolSet')
$group.SetAttribute('name', 'PGS')
$null = $config.AppendChild($group)
foreach ($action in $actions) {
    $tool = $config.CreateElement('tool')
    $attributes = [ordered]@{
        name = $action.Name; description = $action.Description; showInMainMenu = 'true'
        showInEditor = 'false'; showInProject = 'true'; showInSearchPopup = 'true'; disabled = 'false'
        useConsole = 'true'; showConsoleOnStdOut = 'true'; showConsoleOnStdErr = 'true'; synchronizeAfterRun = 'true'
    }
    foreach ($field in $attributes.Keys) { $tool.SetAttribute($field, $attributes[$field]) }
    $execution = $config.CreateElement('exec')
    $args = '-NoLogo -NoProfile -File "{0}" -Mode {1}' -f $script, $action.Mode
    $options = [ordered]@{ COMMAND = $powerShell; PARAMETERS = $args; WORKING_DIRECTORY = $root }
    foreach ($field in $options.Keys) {
        $option = $config.CreateElement('option')
        $option.SetAttribute('name', $field)
        $option.SetAttribute('value', $options[$field])
        $null = $execution.AppendChild($option)
    }
    $null = $tool.AppendChild($execution)
    $null = $group.AppendChild($tool)
}
if ($existing -and !($prior.OuterXml -ceq $config.OuterXml)) {
    Copy-Item -LiteralPath $toolsFile -Destination "$toolsFile.$(Get-Date -Format 'yyyyMMdd-HHmmss').bak"
}
$config.Save($toolsFile)

$runDirectory = Join-Path $root '.idea\runConfigurations'
$null = New-Item -ItemType Directory -Force -Path $runDirectory
$interpreter = $powerShell.Replace('\', '/')
foreach ($action in $actions | Where-Object { $_.Mode -in 'Quick', 'QuickRoot' }) {
    $name = [Security.SecurityElement]::Escape("PGS - $($action.Name)")
    $runFile = Join-Path $runDirectory "PGS_$($action.Mode).xml"
    @"
<component name="ProjectRunConfigurationManager">
  <configuration default="false" name="$name" type="ShConfigurationType">
    <option name="SCRIPT_PATH" value="`$PROJECT_DIR`$/tools/pgs-apk.ps1" />
    <option name="SCRIPT_OPTIONS" value="-Mode $($action.Mode)" />
    <option name="SCRIPT_WORKING_DIRECTORY" value="`$PROJECT_DIR`$" />
    <option name="INTERPRETER_PATH" value="$interpreter" />
    <option name="INTERPRETER_OPTIONS" value="-NoLogo -NoProfile -File" />
    <option name="EXECUTE_IN_TERMINAL" value="false" />
    <option name="EXECUTE_SCRIPT_FILE" value="true" />
    <method v="2" />
  </configuration>
</component>
"@ | Set-Content -LiteralPath $runFile -Encoding UTF8
}

$shortcuts = Join-Path ([Environment]::GetFolderPath('Programs')) 'PGS'
$null = New-Item -ItemType Directory -Force -Path $shortcuts
$shortcutShell = New-Object -ComObject WScript.Shell
$open = $shortcutShell.CreateShortcut((Join-Path $shortcuts 'PGS no Android Studio.lnk'))
$open.TargetPath = $studio
$open.Arguments = '"{0}"' -f $root
$open.WorkingDirectory = $root
$open.Save()

foreach ($action in $actions) {
    $link = $shortcutShell.CreateShortcut((Join-Path $shortcuts "PGS - $($action.Name).lnk"))
    $link.TargetPath = $powerShell
    $link.Arguments = '-NoLogo -NoProfile -NoExit -File "{0}" -Mode {1}' -f $script, $action.Mode
    $link.WorkingDirectory = $root
    $link.Description = $action.Description
    $link.Save()
}
Write-Output 'Atalhos criados em Iniciar > PGS.'
Write-Output 'Ao reiniciar o Android Studio, abra o projeto pelo atalho e use Tools > PGS.'
