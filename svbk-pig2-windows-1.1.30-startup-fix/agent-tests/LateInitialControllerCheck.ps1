param([Parameter(Mandatory=$true)][string]$Pig2,[string]$Combined,[switch]$Manager,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-initial-controller-'+[Guid]::NewGuid().ToString('N'));New-Item -ItemType Directory -Path $out|Out-Null
$src=@(Get-ChildItem -LiteralPath (Join-Path $project 'agent-src') -Recurse -Filter '*.java'|ForEach-Object FullName)
if($Manager){if(!$Combined){throw 'Manager fixture needs a final JAR'};$fakeApp=Join-Path $out 'test-appdata';$modDir=Join-Path $fakeApp '.minecraft\versions\dcmm\mods';New-Item -ItemType Directory -Path $modDir -Force|Out-Null;$copyCombined=Join-Path $modDir 'sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar';$copyPig=Join-Path $modDir 'pig2mod-1.20.1-2.8.3.jar';Copy-Item -LiteralPath $Combined -Destination $copyCombined;Copy-Item -LiteralPath $Pig2 -Destination $copyPig;$Combined=$copyCombined;$Pig2=$copyPig}
if($Combined){$cp=$Combined+';'+$asm;$sources=@()}else{$cp=$asm;$sources=$src}
& $Javac -encoding UTF-8 -cp $cp -d $out @sources (Join-Path $PSScriptRoot 'LateInitialControllerSmoke.java') (Join-Path $PSScriptRoot 'LateStockReturnBodySmoke.java') (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'fixtures\cpw\mods\cl\ModuleClassLoader.java') (Join-Path $PSScriptRoot 'fixtures\cpw\mods\modlauncher\TransformingClassLoader.java')
if($LASTEXITCODE -ne 0){throw 'Initial controller fixtures compile failed'}
if(!$Combined){$modDir=Join-Path $out '.minecraft\versions\dcmm\mods';New-Item -ItemType Directory -Path $modDir -Force|Out-Null;$Combined=Join-Path $modDir 'sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar';[IO.File]::WriteAllBytes($Combined,[byte[]](2,3,4,5))}
$isolatedLocal=Join-Path $out 'localappdata-fixture';New-Item -ItemType Directory -Path $isolatedLocal|Out-Null
$oldLocal=$env:LOCALAPPDATA;$oldApp=$env:APPDATA;$oldManager=$env:SVBK_INITIAL_MANAGER_APPDATA
try{$env:LOCALAPPDATA=$isolatedLocal;if($Manager){$env:APPDATA=$fakeApp;$env:SVBK_INITIAL_MANAGER_APPDATA=$fakeApp};& $Java -ea -cp ($out+';'+$cp) svbk.agent.LateInitialControllerSmoke $Pig2 $Combined;if($LASTEXITCODE -ne 0){throw 'Initial controller fixtures failed'}}finally{$env:LOCALAPPDATA=$oldLocal;$env:APPDATA=$oldApp;$env:SVBK_INITIAL_MANAGER_APPDATA=$oldManager}
