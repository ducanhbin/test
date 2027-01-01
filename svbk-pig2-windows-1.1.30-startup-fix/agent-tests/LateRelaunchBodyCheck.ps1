param([Parameter(Mandatory=$true)][string]$Pig2,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-relaunch-body-'+[Guid]::NewGuid().ToString('N'));New-Item -ItemType Directory -Path $out|Out-Null
$source=Join-Path $project 'agent-src\svbk\agent'
& $Javac -encoding UTF-8 -cp $asm -d $out (Join-Path $source 'Pig2BodyPatcher.java') (Join-Path $source 'Pig2RelaunchBodyPatcher.java') (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'LateRelaunchBodyPatchSmoke.java')
if($LASTEXITCODE -ne 0){throw 'Relaunch body smoke compile failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateRelaunchBodyPatchSmoke $Pig2
if($LASTEXITCODE -ne 0){throw 'Relaunch body smoke failed'}
