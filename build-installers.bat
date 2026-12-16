@echo off
setlocal

REM ---------------------------------------------------------------
REM SK Launch - build installers
REM
REM Usage:   build-installers.bat ^<AZURE_CLIENT_ID^> ^<MANIFEST_URL^>
REM
REM Example: build-installers.bat a1b2c3d4-e5f6-7890-abcd-ef1234567890 ^
REM                                https://raw.githubusercontent.com/you/sk-config/main/modpack.json
REM
REM Produces two .msi installers:
REM   launcher\target\dist\SK Launch-1.0.0.msi
REM   installer\target\dist\SK Mod Installer-1.0.0.msi
REM ---------------------------------------------------------------

if "%~1"=="" goto usage
if "%~2"=="" goto usage

set AZURE_CLIENT_ID=%~1
set MANIFEST_URL=%~2

echo.
echo === SK Launch installer build ===
echo   Azure client id : %AZURE_CLIENT_ID%
echo   Manifest URL    : %MANIFEST_URL%
echo.
echo (First build downloads ~200MB of Maven dependencies and JavaFX modules.
echo  Subsequent builds are much faster.)
echo.

REM 1. Compile + jar both modules with the right values baked in.
echo [1/3] Compiling...
call mvn -B clean package -Dsk.azure.clientId="%AZURE_CLIENT_ID%" -Dsk.manifest.url="%MANIFEST_URL%"
if errorlevel 1 goto fail

REM 2. Build the launcher .msi (jlink custom JRE + jpackage bundle).
echo.
echo [2/3] Bundling launcher .msi (this step takes longest)...
call mvn -B -pl launcher org.panteleyev:jpackage-maven-plugin:jlink -Dsk.azure.clientId="%AZURE_CLIENT_ID%"
if errorlevel 1 goto fail
call mvn -B -pl launcher org.panteleyev:jpackage-maven-plugin:jpackage -Dsk.azure.clientId="%AZURE_CLIENT_ID%"
if errorlevel 1 goto fail

REM 3. Build the installer .msi.
echo.
echo [3/3] Bundling installer .msi...
call mvn -B -pl installer org.panteleyev:jpackage-maven-plugin:jlink -Dsk.manifest.url="%MANIFEST_URL%"
if errorlevel 1 goto fail
call mvn -B -pl installer org.panteleyev:jpackage-maven-plugin:jpackage -Dsk.manifest.url="%MANIFEST_URL%"
if errorlevel 1 goto fail

echo.
echo === Done ===
echo.
echo Output files:
echo   launcher\target\dist\SK Launch-1.0.0.msi
echo   installer\target\dist\SK Mod Installer-1.0.0.msi
echo.
echo Upload these to wherever your players download from.
endlocal
exit /b 0

:usage
echo.
echo Usage:   build-installers.bat ^<AZURE_CLIENT_ID^> ^<MANIFEST_URL^>
echo.
echo Get the Azure client id from:
echo   https://portal.azure.com -^> Microsoft Entra ID -^> App registrations
echo.
echo The manifest URL must be reachable by players' machines.
echo GitHub raw URLs work great.
echo.
exit /b 1

:fail
echo.
echo *** BUILD FAILED ***
echo Check the Maven output above for the error.
echo Common causes:
echo   - Java 17+ not installed (run: java -version)
echo   - Maven not installed (run: mvn -version)
echo   - jpackage not on PATH (it ships with JDK 17+)
echo   - Firewall blocking Maven downloads
echo.
endlocal
exit /b 1
