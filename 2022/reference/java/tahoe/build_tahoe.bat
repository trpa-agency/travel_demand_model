@echo off
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0"
if errorlevel 1 exit /b 1

set "CODE_DIR=%CD%\..\..\code"
set "JDK=%CODE_DIR%\java\jdk1.8.0_73"
set "CLASSPATH=%CODE_DIR%\common-base.jar;%CODE_DIR%\censusdata.jar;%CODE_DIR%\synpop.jar;%CODE_DIR%\log4j-1.2.9.jar;%CODE_DIR%\jxl.jar"

for %%F in ("%JDK%\bin\javac.exe" "%JDK%\bin\jar.exe" "%CODE_DIR%\common-base.jar" "%CODE_DIR%\censusdata.jar" "%CODE_DIR%\synpop.jar" "%CODE_DIR%\log4j-1.2.9.jar" "%CODE_DIR%\jxl.jar") do (
    if not exist "%%~F" (
        echo ERROR: Missing required file: "%%~F" 1>&2
        goto :failed
    )
)
if not exist "src\java\*.java" (
    dir /s /b "src\java\*.java" >nul 2>&1
    if errorlevel 1 (
        echo ERROR: No Java sources found in src\java. 1>&2
        goto :failed
    )
)

if exist "build\classes" rmdir /s /q "build\classes"
if exist "build\classes" goto :failed
mkdir "build\classes"
if errorlevel 1 goto :failed
if not exist "release" mkdir "release"
if errorlevel 1 goto :failed

type nul >"build\sources.txt"
if errorlevel 1 goto :failed
for /r "src\java" %%F in (*.java) do (
    call :add_source "%%F"
    if errorlevel 1 goto :failed
)

echo Compiling with JDK 1.8.0_73...
"%JDK%\bin\javac.exe" -encoding UTF-8 -source 1.8 -target 1.8 -classpath "%CLASSPATH%" -d "build\classes" @"build\sources.txt"
if errorlevel 1 goto :failed

"%JDK%\bin\jar.exe" cf "build\tahoe.jar" -C "build\classes" .
if errorlevel 1 goto :failed
move /y "build\tahoe.jar" "release\tahoe.jar" >nul
if errorlevel 1 goto :failed

echo Built "%CD%\release\tahoe.jar"
popd
exit /b 0

:add_source
set "SOURCE=%~1"
>>"build\sources.txt" echo "%SOURCE:\=\\%"
exit /b %errorlevel%

:failed
echo ERROR: Build failed. The existing release JAR has not been replaced. 1>&2
popd
exit /b 1

pause