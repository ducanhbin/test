param([Parameter(Mandatory=$true)][string]$Pig2,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-late-agent-test-'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $out|Out-Null
$src=@((Join-Path $project 'agent-src\svbk\agent\Pig2BodyPatcher.java'))
& $Javac -encoding UTF-8 -cp $asm -d $out @src (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java')
if($LASTEXITCODE -ne 0){throw 'LateAgentBodyPatchSmoke compilation failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateAgentBodyPatchSmoke $Pig2
if($LASTEXITCODE -ne 0){throw 'LateAgentBodyPatchSmoke failed'}
