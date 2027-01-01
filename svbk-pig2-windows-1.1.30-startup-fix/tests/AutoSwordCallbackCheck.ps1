param([string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$out=Join-Path ([IO.Path]::GetTempPath()) ("svbk-callback-smoke-"+[Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $out | Out-Null
$stubs=@(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'auto-sword-callback-stubs') -Recurse -Filter '*.java' | ForEach-Object FullName)
& $Javac -encoding UTF-8 -d $out @stubs (Join-Path $project 'src\com\guardianvillager\combat\ScopedPig2Callback.java') (Join-Path $PSScriptRoot 'AutoSwordCallbackSmoke.java')
if($LASTEXITCODE -ne 0){throw 'Callback smoke compile failed'}
& $Java -ea -cp $out AutoSwordCallbackSmoke
if($LASTEXITCODE -ne 0){throw 'Callback smoke failed'}
