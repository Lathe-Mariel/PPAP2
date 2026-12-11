@echo off
setlocal
rem ============================================================
rem  PPAP2 launcher
rem  Double-click this file to start PPAP2.
rem  It uses the newest ppap2-*.jar in this folder.
rem  Requires Java 21 (JAVA_HOME or java/javaw on PATH).
rem ============================================================

set "APP_DIR=%~dp0"
set "JAR="

rem --- find the newest ppap2-*.jar next to this script ---
for /f "delims=" %%F in ('dir /b /a-d /o-d "%APP_DIR%ppap2-*.jar" 2^>nul') do (
    if not defined JAR set "JAR=%APP_DIR%%%F"
)

if not defined JAR (
    echo.
    echo [PPAP2] JAR not found.
    echo Put ppap2-*.jar in: "%APP_DIR%"
    echo.
    pause
    exit /b 1
)

rem --- locate a Java runtime (prefer javaw: no console window) ---
set "JAVA_EXE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javaw.exe" set "JAVA_EXE=%JAVA_HOME%\bin\javaw.exe"
if not defined JAVA_EXE if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_EXE (
    where javaw.exe >nul 2>&1
    if not errorlevel 1 set "JAVA_EXE=javaw"
)
if not defined JAVA_EXE (
    where java.exe >nul 2>&1
    if not errorlevel 1 set "JAVA_EXE=java"
)
if not defined JAVA_EXE (
    echo.
    echo [PPAP2] Java not found.
    echo Install Java 21 and set JAVA_HOME, or add java to PATH.
    echo.
    pause
    exit /b 1
)

rem --- require Java 21 or newer ---
"%JAVA_EXE%" -version 2>&1 | findstr /r /c:"version .2[1-9]\." /c:"version .[3-9][0-9]\." >nul
if errorlevel 1 (
    echo.
    echo [PPAP2] Java 21 or newer is required.
    "%JAVA_EXE%" -version
    echo.
    echo Set JAVA_HOME to a Java 21 JDK, or put Java 21 on PATH.
    echo.
    pause
    exit /b 1
)

start "" "%JAVA_EXE%" -jar "%JAR%" %*
exit /b 0
