# Rebuilds package "04 - Aplicación móvil y UML" of the Enterprise Architect project
# from the code-aligned model (issue #3). Requires Enterprise Architect 16+ (trial works)
# and Python 3 for the return-message step. Run from any folder:
#   powershell -ExecutionPolicy Bypass -File uml\ea\scripts\build_all.ps1
param(
    [string]$ModelPath = (Join-Path $PSScriptRoot "..\ProyectoFinalCASE.qea"),
    [string]$OutDir = (Join-Path $PSScriptRoot "..")
)
$ErrorActionPreference = 'Stop'
$ModelPath = [IO.Path]::GetFullPath($ModelPath)
$OutDir = [IO.Path]::GetFullPath($OutDir)
$tmp = Join-Path ([IO.Path]::GetTempPath()) "ea_build_04"
New-Item -ItemType Directory -Force $tmp | Out-Null

foreach ($step in @("build_01_use_cases.ps1", "build_02_classes.ps1", "build_03_sequence.ps1", "build_04_activity.ps1")) {
    Write-Host "== $step"
    & (Join-Path $PSScriptRoot $step) -ModelPath $ModelPath -OutDir $tmp
}
Write-Host "== mark return messages"
python (Join-Path $PSScriptRoot "mark_returns.py") $ModelPath (Join-Path $tmp "sequence_returns.txt")
Write-Host "== export PNG and XMI"
& (Join-Path $PSScriptRoot "finalize.ps1") -ModelPath $ModelPath -OutDir $OutDir
