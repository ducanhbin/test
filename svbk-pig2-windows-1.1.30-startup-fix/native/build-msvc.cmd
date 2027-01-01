@echo off
setlocal
cd /d "%~dp0\.."
if not exist native\prebuilt mkdir native\prebuilt
cl /nologo /std:c++20 /EHsc /O2 /W4 /DUNICODE /D_UNICODE native\core.cpp native\renderer3d.cpp native\overlay.cpp /link /SUBSYSTEM:WINDOWS /OUT:native\prebuilt\SVBK-Overlay-Windows-x64.exe user32.lib gdi32.lib shell32.lib winmm.lib
if errorlevel 1 exit /b 1
