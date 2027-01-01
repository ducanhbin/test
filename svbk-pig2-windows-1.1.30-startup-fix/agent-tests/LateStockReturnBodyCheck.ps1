param([Parameter(Mandatory=$true)][string]$Pig2,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-analysis-9.7.1.jar')
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-stock-return-'+[Guid]::NewGuid().ToString('N'));New-Item -ItemType Directory -Path $out|Out-Null
$source=Join-Path $project 'agent-src\svbk\agent'
& $Javac -encoding UTF-8 -cp $asm -d $out (Join-Path $source 'Pig2BodyPatcher.java') (Join-Path $source 'Pig2StockReturnBodyPatcher.java') (Join-Path $PSScriptRoot 'LateAgentBodyPatchSmoke.java') (Join-Path $PSScriptRoot 'LateStockReturnBodySmoke.java')
if($LASTEXITCODE -ne 0){throw 'Stock-return body smoke compile failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateStockReturnBodySmoke $Pig2 missing
if($LASTEXITCODE -ne 0){throw 'Missing-helper wrapper smoke failed'}
& $Javac -encoding UTF-8 -d $out (Join-Path $PSScriptRoot 'fixtures\initial-helper\svbk\agent\SvbkLateAgent.java')
if($LASTEXITCODE -ne 0){throw 'Synthetic helper compile failed'}
& $Java -ea -cp ($out+';'+$asm) svbk.agent.LateStockReturnBodySmoke $Pig2 helper
if($LASTEXITCODE -ne 0){throw 'Stock return synthetic wrapper smoke failed'}
