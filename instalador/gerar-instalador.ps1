<#
.SYNOPSIS
  Gera o instalador Windows do ControlAR Monitor com o Java embutido (jpackage).

.DESCRIPTION
  1. Compila o projeto com Maven (e roda os testes, a não ser que use -PularTestes).
  2. Junta o jar do app e as dependências numa pasta de entrada.
  3. Chama o jpackage, que embute um runtime Java e gera o pacote em instalador\build\saida.

  Requisitos no PC que gera o instalador (não no PC do operador):
    - JDK 25 (Temurin) com JAVA_HOME apontando para ele
    - Maven 3.9
    - Para -Tipo msi ou exe: WiX Toolset 3.14, 4 ou 5 (veja o README)

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File instalador\gerar-instalador.ps1
  powershell -ExecutionPolicy Bypass -File instalador\gerar-instalador.ps1 -Tipo app-image
#>
param(
    [ValidateSet('msi', 'exe', 'app-image')]
    [string]$Tipo = 'msi',
    [switch]$PularTestes,
    [switch]$PularBuild
)

$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot
Set-Location $raiz

# Identificador fixo: faz uma versão nova do .msi substituir a antiga em vez de instalar duas.
$UpgradeUuid = 'c8e30355-9a83-46e1-a3fe-446db62feef2'
$Nome = 'ControlAR Monitor'

function Achar-Jpackage {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\jpackage.exe'))) {
        return (Join-Path $env:JAVA_HOME 'bin\jpackage.exe')
    }
    $cmd = Get-Command jpackage -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw 'jpackage não encontrado. Instale o JDK 25 e defina JAVA_HOME.'
}

# Versão do pom raiz, sem -SNAPSHOT (o instalador só aceita números: 0.1.0).
[xml]$pom = Get-Content (Join-Path $raiz 'pom.xml') -Encoding UTF8
$versaoPom = $pom.project.version
$versao = ($versaoPom -replace '-SNAPSHOT$', '')
if ($versao -notmatch '^\d+(\.\d+){0,2}$') { throw "Versão inválida para o instalador: $versaoPom" }
Write-Host "ControlAR Monitor $versao ($Tipo)"

if (-not $PularBuild) {
    $mvnArgs = @('-B', 'clean', 'package')
    if ($PularTestes) { $mvnArgs += '-DskipTests' }
    & mvn @mvnArgs
    if ($LASTEXITCODE -ne 0) { throw "Maven falhou (código $LASTEXITCODE)" }
}

$alvo = Join-Path $raiz 'controlar-app\target'
$jar = Get-ChildItem $alvo -Filter 'controlar-app-*.jar' | Where-Object { $_.Name -notmatch 'sources|javadoc' } | Select-Object -First 1
if (-not $jar) { throw 'Jar do app não encontrado. Rode sem -PularBuild.' }

$build = Join-Path $PSScriptRoot 'build'
$entrada = Join-Path $build 'entrada'
$saida = Join-Path $build 'saida'
if (Test-Path $entrada) { Remove-Item $entrada -Recurse -Force }
New-Item -ItemType Directory -Force -Path $entrada, $saida | Out-Null
Copy-Item $jar.FullName $entrada
Copy-Item (Join-Path $alvo 'lib\*.jar') $entrada

$jpackage = Achar-Jpackage
$opcoes = @(
    '--type', $Tipo,
    '--name', $Nome,
    '--app-version', $versao,
    '--vendor', 'WBM',
    '--description', 'Monitor somente leitura das válvulas ControlAR',
    '--copyright', 'WBM',
    '--input', $entrada,
    '--main-jar', $jar.Name,
    '--main-class', 'br.com.wbm.controlar.app.Principal',
    '--icon', (Join-Path $PSScriptRoot 'controlar.ico'),
    '--dest', $saida,
    '--java-options', '-Dfile.encoding=UTF-8',
    '--java-options', '--enable-native-access=ALL-UNNAMED'
)
if ($Tipo -ne 'app-image') {
    $opcoes += @(
        '--win-menu', '--win-menu-group', 'WBM',
        '--win-shortcut',
        '--win-dir-chooser',
        # Instala para o usuário atual: não pede senha de administrador.
        '--win-per-user-install',
        '--win-upgrade-uuid', $UpgradeUuid
    )
}

$destinoAntigo = Join-Path $saida $Nome
if ($Tipo -eq 'app-image' -and (Test-Path $destinoAntigo)) { Remove-Item $destinoAntigo -Recurse -Force }

& $jpackage @opcoes
if ($LASTEXITCODE -ne 0) { throw "jpackage falhou (código $LASTEXITCODE)" }

if ($Tipo -eq 'app-image') {
    # Versão portátil: zip da pasta do app, roda sem instalar (ControlAR Monitor.exe).
    $zip = Join-Path $saida ("ControlAR-Monitor-$versao-portatil.zip")
    if (Test-Path $zip) { Remove-Item $zip -Force }
    Compress-Archive -Path $destinoAntigo -DestinationPath $zip
    Write-Host "Gerado: $zip"
} else {
    Get-ChildItem $saida -Filter "*.$Tipo" | ForEach-Object { Write-Host "Gerado: $($_.FullName)" }
}
