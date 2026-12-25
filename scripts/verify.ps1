#requires -Version 7.0
<#
    Verificacion unica del nucleo (WF-01).

    Corre en marketplace-core:
      mvn -B verify        compila, ejecuta unitarias, arquitectura (ArchUnit), contrato OpenAPI y
                           las pruebas de integracion que usan PostgreSQL 16 via Testcontainers
                           (se omiten solas si el daemon de Docker no esta disponible).
      mvn -B -Ppitest verify   ademas mide mutacion del dominio (no corre por defecto).

    Uso:
      pwsh scripts/verify.ps1
      pwsh scripts/verify.ps1 -Pitest
#>
param(
    [switch]$Pitest,
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$module = Join-Path $root 'marketplace-core'

$mvn = Join-Path $root '.tools\apache-maven-3.10.3\bin\mvn.cmd'
if (-not (Test-Path $mvn)) {
    $mvn = 'mvn'
}

$mvnArgs = @('-B')
if ($Pitest) { $mvnArgs += '-Ppitest' }
$mvnArgs += 'verify'
if ($SkipTests) { $mvnArgs += '-DskipTests' }

Push-Location $module
try {
    Write-Host "==> $mvn $($mvnArgs -join ' ')  ($module)"
    & $mvn @mvnArgs
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Fallo la verificacion (codigo $LASTEXITCODE)"
        exit $LASTEXITCODE
    }
    Write-Host '==> Verificacion verde'
}
finally {
    Pop-Location
}
