param([string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-late-hook-'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $out|Out-Null
$stubs=@(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'late-hook-stubs') -Recurse -Filter '*.java'|ForEach-Object FullName)
& $Javac -encoding UTF-8 -d $out @stubs (Join-Path $project 'src\com\guardianvillager\combat\LatePig2Hook.java') (Join-Path $project 'src\com\guardianvillager\combat\ScopedPig2Callback.java') (Join-Path $PSScriptRoot 'LateAgentHookSmoke.java')
if($LASTEXITCODE -ne 0){throw 'Late hook fixture compile failed'}
& $Java -ea -cp $out LateAgentHookSmoke
if($LASTEXITCODE -ne 0){throw 'Late hook fixture failed'}
