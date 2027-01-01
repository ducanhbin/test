param([Parameter(Mandatory=$true)][string]$Pig2,[Parameter(Mandatory=$true)][string]$Candidate,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-late-agent-guard-'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $out|Out-Null
$src=@(Get-ChildItem -LiteralPath (Join-Path $project 'agent-src') -Recurse -Filter '*.java' | ForEach-Object FullName)
& $Javac -encoding UTF-8 -cp $asm -d $out @src (Join-Path $PSScriptRoot 'LateAgentGuardSmoke.java')
if($LASTEXITCODE -ne 0){throw 'LateAgentGuardSmoke compilation failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateAgentGuardSmoke $Pig2 $Candidate
if($LASTEXITCODE -ne 0){throw 'LateAgentGuardSmoke failed'}
