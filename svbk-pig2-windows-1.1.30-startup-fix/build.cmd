@echo off
setlocal
cd /d "%~dp0"
set "game_lib=%APPDATA%\.minecraft\libraries\net\minecraft\client\1.20.1-20230612.114412\client-1.20.1-20230612.114412-srg.jar;%APPDATA%\.minecraft\libraries\org\spongepowered\mixin\0.8.5\mixin-0.8.5.jar"
set "forge_lib=%APPDATA%\.minecraft\libraries\net\minecraftforge\forge\1.20.1-47.4.28\forge-1.20.1-47.4.28-universal.jar;%APPDATA%\.minecraft\libraries\net\minecraftforge\eventbus\6.2.33\eventbus-6.2.33.jar;%APPDATA%\.minecraft\libraries\net\minecraftforge\fmlloader\1.20.1-47.4.28\fmlloader-1.20.1-47.4.28.jar;%APPDATA%\.minecraft\libraries\net\minecraftforge\fmlcore\1.20.1-47.4.28\fmlcore-1.20.1-47.4.28.jar"
set "cp_lib=input\original-1.0.4.jar;lib\asm-9.7.1.jar;lib\asm-tree-9.7.1.jar;lib\asm-analysis-9.7.1.jar;lib\lwjgl-3.3.1.jar;lib\lwjgl-opengl-3.3.1.jar;lib\joml-1.10.5.jar;lib\jna-5.12.1.jar;lib\jna-platform-5.12.1.jar"
if not exist build mkdir build
if not exist dist mkdir dist
java -jar lib\ecj-3.38.0.jar -proc:none -17 -cp "%cp_lib%;%game_lib%;%forge_lib%" -d build src\com\guardianvillager\ProjectionControl.java src\com\guardianvillager\PackRules.java src\com\guardianvillager\client\SwapFrameGate.java src\com\guardianvillager\client\ProjectionResilience.java src\com\guardianvillager\client\ProjectionContinuity.java src\com\guardianvillager\client\ProjectionDraw.java src\com\guardianvillager\client\ExternalBridge.java src\com\guardianvillager\bootstrap\StandaloneBootstrap.java src\com\guardianvillager\bootstrap\ConstructorBootstrap.java src\com\guardianvillager\combat\GenericRemovalFallback.java src\com\guardianvillager\combat\ScopedPig2End.java src\com\guardianvillager\combat\ScopedPig2Callback.java src\com\guardianvillager\combat\LatePig2Bridge.java src\com\guardianvillager\combat\LatePig2Hook.java src\com\guardianvillager\combat\QaSwordScope.java src\com\guardianvillager\combat\QaSwordGate.java src\com\guardianvillager\combat\QaSwordTypeData.java src\com\guardianvillager\combat\AutoSwordAttack.java src\com\guardianvillager\combat\AutoSwordQueue.java src\com\guardianvillager\combat\RecoveryLedger.java src\com\guardianvillager\mixin\QaSwordSpawnMixin.java src\com\guardianvillager\mixin\ScopedPig2ClientRemovalMixin.java src\com\guardianvillager\combat\VanillaStorageEvictor.java src\com\guardianvillager\combat\TargetDiagnostics.java src\com\guardianvillager\hybrion\HybrionBundle.java src\patch\Patch.java tests\Smoke.java
if errorlevel 1 exit /b 1
java -cp "build;%cp_lib%" patch.Patch input\original-1.0.4.jar build build\svbk-mod-base.jar
if errorlevel 1 exit /b 1
call build-agent.cmd
if errorlevel 1 exit /b 1
java -Xverify:all -cp "build;%cp_lib%" Smoke dist\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar build\harness
if errorlevel 1 exit /b 1
java -jar lib\ecj-3.38.0.jar -17 -cp "build;%cp_lib%" -d build\policy-harness @tests\policy-sources.txt
if errorlevel 1 exit /b 1
java -Xverify:all -cp "build\policy-harness;build;%cp_lib%" PolicySmoke
if errorlevel 1 exit /b 1

java -jar lib\ecj-3.38.0.jar -17 -cp "build;%cp_lib%" -d build tests\BridgeSmoke.java
if errorlevel 1 exit /b 1
java -Xverify:all -cp "build;%cp_lib%" BridgeSmoke
if errorlevel 1 exit /b 1
java -Xverify:all -Dsvbk.overlay.directStateWrite=true -cp "build;%cp_lib%" BridgeSmoke
if errorlevel 1 exit /b 1
java -jar lib\ecj-3.38.0.jar -17 -cp "build;%cp_lib%" -d build tests\BootstrapSmoke.java
if errorlevel 1 exit /b 1
java -Xverify:all -cp "dist\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar;build;%cp_lib%" BootstrapSmoke
if errorlevel 1 exit /b 1
java -jar lib\ecj-3.38.0.jar -17 -cp "build;%cp_lib%" -d build tests\ConstructorSmoke.java
if errorlevel 1 exit /b 1
java -Xverify:all -cp "dist\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar;build;%cp_lib%" ConstructorSmoke
if errorlevel 1 exit /b 1
java -jar lib\ecj-3.38.0.jar -17 -cp "build;%cp_lib%" -d build tests\HeartbeatSmoke.java
if errorlevel 1 exit /b 1
java -Xverify:all -cp "dist\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar;build;%cp_lib%" HeartbeatSmoke
if errorlevel 1 exit /b 1
java -jar lib\ecj-3.38.0.jar -17 -cp "build;%cp_lib%" -d build tests\ExtractionSmoke.java
if errorlevel 1 exit /b 1
java -Xverify:all -cp "dist\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar;build;%cp_lib%" com.guardianvillager.client.ExtractionSmoke
if errorlevel 1 exit /b 1

java -jar lib\ecj-3.38.0.jar -17 -cp "build;%cp_lib%" -d build\storage-harness tests\StorageSmoke.java tests\kakiku\pig2mod\map\MySet.java
if errorlevel 1 exit /b 1
java -Xverify:all -cp "build\storage-harness;build;%cp_lib%" StorageSmoke
if errorlevel 1 exit /b 1
