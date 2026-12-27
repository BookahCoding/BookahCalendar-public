<#
Builds the Windows program and its installer: dist\BookahCalendar-<version>-setup.exe and its .sha256. Nothing is installed or published.
  tools\release-windows.ps1 -Version 1.5.0 -ReleasesRepo owner/name
Needs a full JDK 17 (jpackage) and NSIS. The installer is not signed: Windows shows a warning at the first start.
#>
param(
    [Parameter(Mandatory)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version,
    [string]$ReleasesRepo = '',
    [string]$Jdk = "$env:USERPROFILE\.jdks\jdk-17.0.19+10",
    [string]$Nsis = "$env:LOCALAPPDATA\tauri\NSIS\makensis.exe",
    [switch]$Trial      # an installer that leaves no shortcut and no entry in Windows, for tests
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
foreach ($p in $Jdk, $Nsis) { if (-not (Test-Path $p)) { throw "Not found: $p" } }
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr' }
# as environment variables: the "=" in a command-line argument can be split by cmd.exe when gradlew.bat is started
$env:ORG_GRADLE_PROJECT_jpackageJdk = $Jdk -replace '\\','/'
$env:ORG_GRADLE_PROJECT_releasesRepo = $ReleasesRepo
Push-Location "$root\android"
try {
    & .\gradlew.bat :desktop:createDistributable "-PappVersion=$Version" --console=plain
    if ($LASTEXITCODE) { throw 'The build failed' }
} finally { Pop-Location }
New-Item -ItemType Directory -Force "$root\dist" | Out-Null
$setup = "$root\dist\BookahCalendar-$Version-" + $(if ($Trial) { 'trial.exe' } else { 'setup.exe' })
$nsisArgs = @('/V2', "/DVERSION=$Version", "/DOUT=$setup", "/DAPP=$root\android\desktop\build\compose\binaries\main\app\BookahCalendar")
if ($Trial) { $nsisArgs += '/DTRIAL' }
& $Nsis @nsisArgs "$PSScriptRoot\windows.nsi"
if ($LASTEXITCODE) { throw 'The installer could not be made' }
$hash = (Get-FileHash $setup -Algorithm SHA256).Hash.ToLower()
[IO.File]::WriteAllText("$setup.sha256", "$hash  $(Split-Path $setup -Leaf)`n")
Get-Item $setup | Select-Object Name, Length
