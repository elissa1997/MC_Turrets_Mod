@echo off
setlocal
set "JAVA_HOME=D:\Java\jdk-25"
set "PATH=%JAVA_HOME%\bin;%PATH%"
set "GRADLE_USER_HOME=%~dp0.gradle-user-home"

if not exist "%JAVA_HOME%\bin\javac.exe" (
    echo JDK 25 compiler not found: %JAVA_HOME%
    exit /b 1
)

pushd "%~dp0" || exit /b 1
call gradlew.bat %*
set "EXIT_CODE=%ERRORLEVEL%"
popd
endlocal & exit /b %EXIT_CODE%
