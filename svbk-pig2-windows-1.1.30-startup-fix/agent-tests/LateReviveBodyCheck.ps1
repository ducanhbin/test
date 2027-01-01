param([Parameter(Mandatory=$true)][string]$Pig2,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-revive-body-'+[Guid]::NewGuid().ToString('N'));New-Item -ItemType Directory -Path $out|Out-Null
& $Javac -encoding UTF-8 -cp $asm -d $out (Join-Path $project 'agent-src\svbk\agent\Pig2BodyPatcher.java') (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'LateReviveBodySmoke.java')
if($LASTEXITCODE-ne 0){throw 'Recovery source fixture compile failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateAgentBodyPatchSmoke $Pig2
if($LASTEXITCODE-ne 0){throw 'Exact 3-body verifier failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateReviveBodySmoke $Pig2 missing
if($LASTEXITCODE-ne 0){throw 'Missing recovery hook test failed'}
& $Javac -encoding UTF-8 -d $out (Join-Path $PSScriptRoot 'fixtures\revive-helper\com\guardianvillager\combat\LatePig2Hook.java')
if($LASTEXITCODE-ne 0){throw 'Synthetic recovery helper compile failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateReviveBodySmoke $Pig2 helper
if($LASTEXITCODE-ne 0){throw 'Synthetic recovery body test failed'}
