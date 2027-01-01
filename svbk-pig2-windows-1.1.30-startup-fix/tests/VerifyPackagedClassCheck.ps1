param([Parameter(Mandatory=$true)][string]$Old,[string]$New,[string]$Javac="javac",[string]$Java="java")
$ErrorActionPreference='Stop'
$mcRoot=Join-Path $env:APPDATA '.minecraft';$lib=Join-Path $mcRoot 'libraries';$profile=Join-Path $mcRoot 'versions\dcmm\dcmm.json'
$x=Get-Content -LiteralPath $profile -Raw|ConvertFrom-Json
$paths=@();foreach($e in $x.libraries){$rel=$e.downloads.artifact.path;if(!$rel-and$e.name){$parts=($e.name -split ':' );if($parts.Count-ge 3){$group=$parts[0].Replace('.','/');$artifact=$parts[1];$ver=$parts[2];$classifier=if($parts.Count-ge 4){'-'+$parts[3]}else{''};$rel="$group/$artifact/$ver/$artifact-$ver$classifier.jar"}};if($rel){$p=Join-Path $lib $rel;if(Test-Path -LiteralPath $p -PathType Leaf){$paths+=$p}}};$gecko=@(Get-ChildItem -LiteralPath (Join-Path $mcRoot 'versions\dcmm\mods') -File|Where-Object {$_.Name -match '(?i)^geckolib.*\.jar(?:\.deactivation)?$'});if($gecko.Count-eq 1){$paths+=$gecko[0].FullName}
$client=Join-Path $lib 'net\minecraft\client\1.20.1-20230612.114412\client-1.20.1-20230612.114412-srg.jar'
if(!(Test-Path -LiteralPath $client -PathType Leaf)){throw 'Exact installed SRG client jar missing'}
$forge=Join-Path $lib 'net\minecraftforge\forge\1.20.1-47.4.28\forge-1.20.1-47.4.28-universal.jar'
$paths=@($client)+$paths;if(Test-Path -LiteralPath $forge -PathType Leaf){$paths+=@($forge)}
foreach($artifact in @('fmlcore','javafmllanguage','lowcodelanguage','mclanguage')){$p=Join-Path $lib "net\minecraftforge\$artifact\1.20.1-47.4.28\$artifact-1.20.1-47.4.28.jar";if(Test-Path -LiteralPath $p -PathType Leaf){$paths+=$p}};$paths=@($paths|Select-Object -Unique)
$out=Join-Path ([IO.Path]::GetTempPath()) ('svbk-actual-verifier-'+[Guid]::NewGuid().ToString('N'));New-Item -ItemType Directory -Path $out|Out-Null
& $Javac -encoding UTF-8 -d $out (Join-Path $PSScriptRoot 'VerifyPackagedClassSmoke.java')
if($LASTEXITCODE-ne 0){throw 'Verifier fixture compile failed'}
$cp=$paths -join ';'
$project=Split-Path -Parent $PSScriptRoot
$asm=(Join-Path $project 'lib\asm-9.7.1.jar')+';'+(Join-Path $project 'lib\asm-tree-9.7.1.jar')
& $Javac -encoding UTF-8 -cp $asm -d $out (Join-Path $PSScriptRoot 'FrameTargetAudit.java')
if($LASTEXITCODE-ne 0){throw 'Frame audit compile failed'}
& $Java -ea -cp ($out+';'+$asm) FrameTargetAudit $Old old
if($LASTEXITCODE-ne 0){throw 'Old frame target audit failed'}
& $Java -Xverify:all -cp ($out+';'+$Old+';'+$cp) VerifyPackagedClassSmoke $Old old
if($LASTEXITCODE-ne 0){throw 'Exact old VM reproduction failed'}
if($New){& $Java -ea -cp ($out+';'+$asm) FrameTargetAudit $New new;if($LASTEXITCODE-ne 0){throw 'New frame target audit failed'};& $Java -Xverify:all -cp ($out+';'+$New+';'+$cp) VerifyPackagedClassSmoke $New new;if($LASTEXITCODE-ne 0){throw 'New packaged ContactPurge JVM verification failed'}}
