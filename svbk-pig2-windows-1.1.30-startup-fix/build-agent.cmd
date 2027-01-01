@echo off
setlocal
cd /d "%~dp0"
if not exist agent-build\classes mkdir agent-build\classes
if not exist agent-build\tools mkdir agent-build\tools
if not exist dist mkdir dist
set "agent_cp=lib\asm-9.7.1.jar;lib\asm-tree-9.7.1.jar;lib\asm-analysis-9.7.1.jar"
javac -encoding UTF-8 --release 17 -cp "%agent_cp%" -d agent-build\classes agent-src\svbk\agent\SvbkLateAgent.java agent-src\svbk\agent\Pig2BodyPatcher.java agent-src\svbk\agent\AgentCompanion.java agent-src\svbk\agent\Pig2RelaunchPropagation.java agent-src\svbk\agent\Pig2RelaunchBodyPatcher.java agent-src\svbk\agent\Pig2InitialLoad.java agent-src\svbk\agent\Pig2StockReturnBodyPatcher.java
if errorlevel 1 exit /b 1
javac -encoding UTF-8 --release 17 -d agent-build\tools agent-tools\PackAgent.java
if errorlevel 1 exit /b 1
java -Xverify:all -cp agent-build\tools PackAgent agent-build\classes dist\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar lib\asm-9.7.1.jar lib\asm-tree-9.7.1.jar lib\asm-analysis-9.7.1.jar agent-tools\ASM-LICENSE.txt build\svbk-mod-base.jar
if errorlevel 1 exit /b 1