param([string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$src=Join-Path $project 'src\com\guardianvillager\combat'
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-local-smoke-'+[Guid]::NewGuid().ToString('N'))
$fakeApp=Join-Path $out 'isolated-appdata'
$profile=Join-Path $fakeApp '.minecraft\versions\dcmm'
$saves=Join-Path $profile 'saves'
$outside=Join-Path $out 'outside'
$inside=Join-Path $saves 'Arbitrary Local Save A'
New-Item -ItemType Directory -Path $outside,$inside -Force|Out-Null
$junction=Join-Path $saves 'synthetic-junction-escape'
$alias=Join-Path $saves 'synthetic-junction-alias'
New-Item -ItemType Junction -Path $junction -Target $outside|Out-Null
New-Item -ItemType Junction -Path $alias -Target $inside|Out-Null
$oldApp=$env:APPDATA;$oldTest=$env:SVBK_TEST_APPDATA;$oldLink=$env:SVBK_TEST_LINK;$oldAlias=$env:SVBK_TEST_ALIAS
try {
  # Child JVM fixture variables only, restored before the shell exits. No OS/global setting changes.
  $env:APPDATA=$fakeApp;$env:SVBK_TEST_APPDATA=$fakeApp;$env:SVBK_TEST_LINK=$junction;$env:SVBK_TEST_ALIAS=$alias
  $stubs=@(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'auto-sword-stubs') -Recurse -Filter '*.java'|ForEach-Object FullName)
  $files=@((Join-Path $src 'QaSwordScope.java'),(Join-Path $src 'QaSwordTypeData.java'),(Join-Path $src 'AutoSwordQueue.java'),(Join-Path $src 'RecoveryLedger.java'),(Join-Path $src 'QaSwordGate.java'),(Join-Path $PSScriptRoot 'LateLocalTestPaths.java'),(Join-Path $PSScriptRoot 'LateLocalScopeSmoke.java'),(Join-Path $PSScriptRoot 'AutoSwordQueueSmoke.java'),(Join-Path $PSScriptRoot 'AutoSwordPolicySmoke.java'),(Join-Path $PSScriptRoot 'AutoSwordGateSmoke.java'),(Join-Path $PSScriptRoot 'LateAgentDelayedDeathSmoke.java'),(Join-Path $PSScriptRoot 'RecoveryLedgerSmoke.java'),(Join-Path $PSScriptRoot 'RecoveryQueueSmoke.java'))
  $classDir=Join-Path $out 'classes';New-Item -ItemType Directory -Path $classDir|Out-Null
  & $Javac -encoding UTF-8 -d $classDir @stubs @files
  if($LASTEXITCODE -ne 0){throw 'local source test compile failed'}
  foreach($class in @('LateLocalScopeSmoke','AutoSwordPolicySmoke','AutoSwordQueueSmoke','AutoSwordGateSmoke','LateAgentDelayedDeathSmoke','RecoveryLedgerSmoke','RecoveryQueueSmoke')){
    & $Java -ea -cp $classDir $class
    if($LASTEXITCODE -ne 0){throw "$class failed"}
  }
  $attackDir=Join-Path $out 'attack-classes';New-Item -ItemType Directory -Path $attackDir|Out-Null
  $attackStubs=@($stubs|Where-Object {[IO.Path]::GetFileName($_) -ne 'AutoSwordAttack.java'})
  & $Javac -encoding UTF-8 -d $attackDir @attackStubs (Join-Path $src 'QaSwordScope.java') (Join-Path $src 'AutoSwordAttack.java') (Join-Path $PSScriptRoot 'LateLocalTestPaths.java') (Join-Path $PSScriptRoot 'AutoSwordAttackSmoke.java')
  if($LASTEXITCODE -ne 0){throw 'local attack test compile failed'}
  & $Java -ea -cp $attackDir AutoSwordAttackSmoke
  if($LASTEXITCODE -ne 0){throw 'local attack test failed'}
  $protectedDir=Join-Path $out 'protected-classes';New-Item -ItemType Directory -Path $protectedDir|Out-Null
  $protectedStubs=@($stubs|Where-Object {[IO.Path]::GetFileName($_) -notin @('ScopedPig2End.java','GenericRemovalFallback.java')})
  & $Javac -encoding UTF-8 -d $protectedDir @protectedStubs (Join-Path $src 'QaSwordScope.java') (Join-Path $src 'ScopedPig2End.java') (Join-Path $src 'RecoveryLedger.java') (Join-Path $src 'QaSwordTypeData.java') (Join-Path $src 'GenericRemovalFallback.java') (Join-Path $PSScriptRoot 'LateLocalTestPaths.java') (Join-Path $PSScriptRoot 'LateEmbeddedProtectedSmoke.java')
  if($LASTEXITCODE -ne 0){throw 'actual protected coordinator compile failed'}
  & $Java -ea -cp $protectedDir LateEmbeddedProtectedSmoke
  if($LASTEXITCODE -ne 0){throw 'actual protected coordinator test failed'}
  Write-Output "Independent 1.1.26 local source smoke PASS ($out)"
}finally{$env:APPDATA=$oldApp;$env:SVBK_TEST_APPDATA=$oldTest;$env:SVBK_TEST_LINK=$oldLink;$env:SVBK_TEST_ALIAS=$oldAlias}
