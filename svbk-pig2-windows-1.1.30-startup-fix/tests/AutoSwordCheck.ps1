param([string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference="Stop"
$project=Split-Path -Parent $PSScriptRoot
$src=Join-Path $project 'src\com\guardianvillager\combat'
# Independent temporary classes: never included in the deliverable JAR.
$out=Join-Path ([System.IO.Path]::GetTempPath()) ("svbk-auto-sword-smoke-"+[Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $out | Out-Null
$stubs=@(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'auto-sword-stubs') -Recurse -Filter '*.java' | ForEach-Object FullName)
$files=@((Join-Path $src 'QaSwordScope.java'),(Join-Path $src 'QaSwordTypeData.java'),(Join-Path $src 'AutoSwordQueue.java'),(Join-Path $src 'QaSwordGate.java'),(Join-Path $PSScriptRoot 'AutoSwordQueueSmoke.java'),(Join-Path $PSScriptRoot 'AutoSwordPolicySmoke.java'),(Join-Path $PSScriptRoot 'AutoSwordGateSmoke.java'),(Join-Path $PSScriptRoot 'LateAgentDelayedDeathSmoke.java'))
& $Javac -encoding UTF-8 -d $out @stubs @files
if($LASTEXITCODE -ne 0){throw "AutoSword smoke javac failed ($LASTEXITCODE)"}
foreach($class in @('AutoSwordPolicySmoke','AutoSwordQueueSmoke','AutoSwordGateSmoke','LateAgentDelayedDeathSmoke')){
  & $Java -ea -cp $out $class
  if($LASTEXITCODE -ne 0){throw "$class failed ($LASTEXITCODE)"}
}
Write-Output "Independent AutoSword source smoke PASS ($out)"
# Independently compile actual attack pipeline (replace queue attack double, no production removal fallback execution).
$attackOut=Join-Path ([System.IO.Path]::GetTempPath()) ("svbk-auto-sword-attack-smoke-"+[Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $attackOut | Out-Null
$attackStubs=@($stubs | Where-Object { [IO.Path]::GetFileName($_) -ne 'AutoSwordAttack.java' })
$attackFiles=@((Join-Path $src 'QaSwordScope.java'),(Join-Path $src 'AutoSwordAttack.java'),(Join-Path $PSScriptRoot 'AutoSwordAttackSmoke.java'))
& $Javac -encoding UTF-8 -d $attackOut @attackStubs @attackFiles
if($LASTEXITCODE -ne 0){throw "AutoSword attack smoke javac failed ($LASTEXITCODE)"}
& $Java -ea -cp $attackOut AutoSwordAttackSmoke
if($LASTEXITCODE -ne 0){throw "AutoSwordAttackSmoke failed ($LASTEXITCODE)"}
Write-Output "Independent AutoSword attack smoke PASS ($attackOut)"