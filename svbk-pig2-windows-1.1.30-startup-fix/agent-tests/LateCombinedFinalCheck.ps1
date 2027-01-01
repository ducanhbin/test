param([Parameter(Mandatory=$true)][string]$Combined,[Parameter(Mandatory=$true)][string]$Pig2,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm1=Join-Path $project 'lib\asm-9.7.1.jar';$asm2=Join-Path $project 'lib\asm-tree-9.7.1.jar';$asm3=Join-Path $project 'lib\asm-analysis-9.7.1.jar'
$asm="$asm1;$asm2;$asm3"
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-combined-final-'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $out|Out-Null
$cp=$Combined+';'+$asm
& $Javac -encoding UTF-8 -cp $cp -d $out (Join-Path $PSScriptRoot 'LateCombinedJarContractSmoke.java') (Join-Path $PSScriptRoot 'LateCombinedLoaderSmoke.java') (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'LateAgentGuardSmoke.java') (Join-Path $PSScriptRoot 'LateRelaunchBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'LateRelaunchGuardSmoke.java') (Join-Path $PSScriptRoot 'LateRelaunchTransformerSmoke.java') (Join-Path $PSScriptRoot 'fixtures\cpw\mods\cl\ModuleClassLoader.java')
if($LASTEXITCODE -ne 0){throw 'Combined tests compile failed'}
$run=$out+';'+$cp
& $Java -ea -cp $run svbk.agent.LateCombinedJarContractSmoke $Combined (Join-Path $project 'build\svbk-mod-base.jar') (Join-Path $project 'agent-build\classes') $asm1 $asm2 $asm3 (Join-Path $project 'agent-tools\ASM-LICENSE.txt')
if($LASTEXITCODE -ne 0){throw 'Combined archive contract failed'}
& $Java -ea -cp $run svbk.agent.LateCombinedLoaderSmoke $Combined
if($LASTEXITCODE -ne 0){throw 'Combined loader fixture failed'}
& $Java -ea -cp $run svbk.agent.LateAgentBodyPatchSmoke $Pig2
if($LASTEXITCODE -ne 0){throw 'Embedded offline body patch failed'}
$pathRoot=Join-Path $out 'synthetic-local-save';$pathLink=Join-Path $out 'synthetic-redirect'
New-Item -ItemType Directory -Path $pathRoot|Out-Null;New-Item -ItemType Junction -Path $pathLink -Target $pathRoot|Out-Null
$oldRoot=$env:SVBK_AGENT_TEST_ROOT;$oldLink=$env:SVBK_AGENT_TEST_LINK
try {$env:SVBK_AGENT_TEST_ROOT=$pathRoot;$env:SVBK_AGENT_TEST_LINK=$pathLink;& $Java -ea -cp $run svbk.agent.LateAgentGuardSmoke $Pig2 $Combined;if($LASTEXITCODE -ne 0){throw 'Embedded agent pure guards failed'}} finally {$env:SVBK_AGENT_TEST_ROOT=$oldRoot;$env:SVBK_AGENT_TEST_LINK=$oldLink}
& $Java -ea -cp $run svbk.agent.LateRelaunchBodyPatchSmoke $Pig2
if($LASTEXITCODE -ne 0){throw 'Shaded exact f16 relaunch body fixture failed'}
& $Java -ea -cp $run svbk.agent.LateRelaunchGuardSmoke
if($LASTEXITCODE -ne 0){throw 'Shaded predecessor pure guard failed'}
$isolatedLocal=Join-Path $out 'localappdata-relaunch-fixture';New-Item -ItemType Directory -Path $isolatedLocal|Out-Null
$oldLocal=$env:LOCALAPPDATA
try{$env:LOCALAPPDATA=$isolatedLocal;& $Java -ea -cp $run svbk.agent.LateRelaunchTransformerSmoke $Pig2;if($LASTEXITCODE -ne 0){throw 'Shaded actual synthetic one-shot transformer failed'}}finally{$env:LOCALAPPDATA=$oldLocal}