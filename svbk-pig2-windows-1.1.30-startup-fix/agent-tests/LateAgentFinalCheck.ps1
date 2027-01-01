param([Parameter(Mandatory=$true)][string]$Agent,[Parameter(Mandatory=$true)][string]$Pig2,[Parameter(Mandatory=$true)][string]$Candidate,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-late-agent-final-'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $out|Out-Null
$cp=$Agent+';'+$asm
& $Javac -encoding UTF-8 -cp $cp -d $out (Join-Path $PSScriptRoot 'LateAgentJarContractSmoke.java') (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'LateAgentGuardSmoke.java')
if($LASTEXITCODE -ne 0){throw 'Final agent tests compile failed'}
$run=$out+';'+$cp
& $Java -ea -cp $run svbk.agent.LateAgentJarContractSmoke $Agent
if($LASTEXITCODE -ne 0){throw 'Agent binary contract failed'}
& $Java -ea -cp $run svbk.agent.LateAgentBodyPatchSmoke $Pig2
if($LASTEXITCODE -ne 0){throw 'Shaded agent body test failed'}
$pathRoot=Join-Path $out 'synthetic-local-save';$pathLink=Join-Path $out 'synthetic-redirect';New-Item -ItemType Directory -Path $pathRoot|Out-Null
New-Item -ItemType Junction -Path $pathLink -Target $pathRoot|Out-Null
$oldRoot=$env:SVBK_AGENT_TEST_ROOT;$oldLink=$env:SVBK_AGENT_TEST_LINK
try {$env:SVBK_AGENT_TEST_ROOT=$pathRoot;$env:SVBK_AGENT_TEST_LINK=$pathLink;& $Java -ea -cp $run svbk.agent.LateAgentGuardSmoke $Pig2 $Candidate} finally {$env:SVBK_AGENT_TEST_ROOT=$oldRoot;$env:SVBK_AGENT_TEST_LINK=$oldLink}
if($LASTEXITCODE -ne 0){throw 'Shaded agent guard/companion test failed'}
