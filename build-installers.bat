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
REM Produces two Windows installer files:
REM   launcher\target\dist\SK Launch-1.0.0.msi
REM   installer\target\dist\SK Mod Installer-1.0.0.msi
REM
REM NOTE: Close any open SK Launch / SK Mod Installer windows before
REM       rebuilding, or mvn clean will fail to delete the old JAR.
REM ---------------------------------------------------------------

if "%~1"=="" goto usage
if "%~2"=="" goto usage

set AZURE_CLIENT_ID=%~1
set MANIFEST_URL=%~2

REM Verify JAVA_HOME (jlink + jpackage need the JDK, not JRE).
if "%JAVA_HOME%"=="" goto no_java
goto after_java_check
:no_java
echo.
echo JAVA_HOME is not set. The JDK installer usually sets this automatically.
echo If you installed via winget, reopen PowerShell. Otherwise:
echo   setx JAVA_HOME "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
echo.
exit /b 1
:after_java_check

REM Block the build if a previously-installed SK app is still running - it
REM holds the JAR open and mvn clean will fail to delete it. PowerShell is
REM the most reliable way to check; .bat errorlevel arithmetic is fragile.
powershell -NoProfile -Command "Get-Process -ErrorAction SilentlyContinue | Where-Object { $_.Name -match '^(SK Launch|SK Mod Installer|java)$' -and ($_.Path -like '*SK Launch*' -or $_.Path -like '*SK Mod Installer*' -or $_.MainModule.FileName -like '*target\sk-*') } | Select-Object -ExpandProperty Name" > "%TEMP%\sk_running.txt" 2>NUL
for /f %%i in ("%TEMP%\sk_running.txt") do set "SK_RUNNING=%%~i"
if defined SK_RUNNING (
    echo.
    echo A previously-installed SK app is still running: %SK_RUNNING%
    echo Close it (or end the process in Task Manager) before rebuilding.
    echo Otherwise mvn clean will fail to delete the old JAR.
    echo.
    del "%TEMP%\sk_running.txt" >NUL 2>NUL
    exit /b 1
)
del "%TEMP%\sk_running.txt" >NUL 2>NUL

echo.
echo === SK Launch installer build ===
echo   Azure client id : %AZURE_CLIENT_ID%
echo   Manifest URL    : %MANIFEST_URL%
echo   JAVA_HOME       : %JAVA_HOME%
echo.
echo (First build downloads ~200MB of Maven dependencies + ~120MB of OpenJFX.
echo  Subsequent builds are much faster.)
echo.

REM 1. Compile + jar both modules (also runs maven-dependency-plugin to copy
REM    JavaFX jars to target/dependency).
echo [1/5] Compiling + copying dependencies...
call mvn -B clean package -Dsk.azure.clientId="%AZURE_CLIENT_ID%" -Dsk.manifest.url="%MANIFEST_URL%" -q
if errorlevel 1 goto fail

REM 2. jlink builds the launcher's custom JRE (bundles JavaFX into a slim runtime).
echo.
echo [2/5] Building launcher custom JRE via jlink...
"%JAVA_HOME%\bin\jlink.exe" ^
    --module-path "%JAVA_HOME%\jmods;launcher\target\dependency" ^
    --add-modules java.base,java.net.http,jdk.crypto.ec,java.sql,javafx.controls,javafx.fxml,java.management ^
    --output launcher\target\jlink-runtime ^
    --strip-debug --no-man-pages --no-header-files
if errorlevel 1 goto fail

REM 3. jpackage wraps the launcher into a Windows installer.
echo.
echo [3/5] Bundling launcher installer...
call mvn -B -pl launcher org.panteleyev:jpackage-maven-plugin:jpackage -Dsk.azure.clientId="%AZURE_CLIENT_ID%" -q
if errorlevel 1 goto fail

REM 4. jlink for the installer tool.
echo.
echo [4/5] Building installer custom JRE via jlink...
"%JAVA_HOME%\bin\jlink.exe" ^
    --module-path "%JAVA_HOME%\jmods;installer\target\dependency" ^
    --add-modules java.base,java.net.http,jdk.crypto.ec,java.sql,javafx.controls,javafx.fxml ^
    --output installer\target\jlink-runtime ^
    --strip-debug --no-man-pages --no-header-files
if errorlevel 1 goto fail

REM 5. jpackage for the installer tool.
echo.
echo [5/5] Bundling installer installer...
call mvn -B -pl installer org.panteleyev:jpackage-maven-plugin:jpackage -Dsk.manifest.url="%MANIFEST_URL%" -q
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
echo   - JAVA_HOME not set (run: echo %%JAVA_HOME%%^)
echo   - jpackage not on PATH (it ships with JDK 17+)
echo   - Firewall blocking Maven downloads
echo.
endlocal
exit /b 1
