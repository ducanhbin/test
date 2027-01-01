param([Parameter(Mandatory=$true)][string]$Candidate,[Parameter(Mandatory=$true)][string]$Pig2,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')
$out=Join-Path ([System.IO.Path]::GetTempPath()) ("svbk-pig2-access-contract-"+[Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $out|Out-Null
& $Javac -encoding UTF-8 -cp $asm -d $out (Join-Path $PSScriptRoot 'Pig2AccessContractSmoke.java')
if($LASTEXITCODE -ne 0){throw 'Pig2 binary contract compile failed'}
& $Java -ea -cp ($out+';'+$asm) Pig2AccessContractSmoke $Candidate (Join-Path $project 'input\original-1.0.4.jar') $Pig2
if($LASTEXITCODE -ne 0){throw 'Pig2 binary contract failed'}
