@echo off
setlocal

REM ---------------------------------------------------------------
REM SK Launch - dev launcher
REM
REM Usage:   start.bat launcher
REM          start.bat installer
REM
REM Runs the chosen tool in dev mode (no .msi needed). Requires
REM Java 17+ and Maven on PATH. See CHECKLIST.md for setup.
REM ---------------------------------------------------------------

if "%~1"=="" goto usage
if /I "%~1"=="launcher"  goto launcher
if /I "%~1"=="installer" goto installer
goto usage

:launcher
echo Starting SK Launch launcher (dev mode)...
echo Close the window with the X button to exit.
echo.
mvn -B -pl launcher -am javafx:run
goto done

:installer
echo Starting SK Mod Installer (dev mode)...
echo Close the window with the X button to exit.
echo.
mvn -B -pl installer -am javafx:run
goto done

:usage
echo.
echo Usage:   start.bat launcher
echo          start.bat installer
echo.
echo First time?  See CHECKLIST.md to install Java + Maven.
echo.
exit /b 1

:done
endlocal
