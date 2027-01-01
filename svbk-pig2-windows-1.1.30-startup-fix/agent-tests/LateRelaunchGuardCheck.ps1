param([Parameter(Mandatory=$true)][string]$Pig2,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-relaunch-guard-'+[Guid]::NewGuid().ToString('N'));New-Item -ItemType Directory -Path $out|Out-Null
$src=@(Get-ChildItem -LiteralPath (Join-Path $project 'agent-src') -Recurse -Filter '*.java'|ForEach-Object FullName)
& $Javac -encoding UTF-8 -cp $asm -d $out @src (Join-Path $PSScriptRoot 'LateRelaunchGuardSmoke.java') (Join-Path $PSScriptRoot 'LateRelaunchTransformerSmoke.java') (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'fixtures\cpw\mods\cl\ModuleClassLoader.java')
if($LASTEXITCODE -ne 0){throw 'Relaunch guard smoke compile failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateRelaunchGuardSmoke
if($LASTEXITCODE -ne 0){throw 'Relaunch guard smoke failed'}
$isolatedLocal=Join-Path $out 'localappdata-fixture';New-Item -ItemType Directory -Path $isolatedLocal|Out-Null
$oldLocal=$env:LOCALAPPDATA
try{$env:LOCALAPPDATA=$isolatedLocal;& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateRelaunchTransformerSmoke $Pig2;if($LASTEXITCODE -ne 0){throw 'Synthetic one-shot transformer failed'}}finally{$env:LOCALAPPDATA=$oldLocal}