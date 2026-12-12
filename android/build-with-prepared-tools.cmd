@echo off
setlocal
pushd "%~dp0"
if not defined JAVA_HOME if exist ".gradle\config.properties" for /f "tokens=1,* delims==" %%A in ('findstr /b /c:"java.home=" ".gradle\config.properties"') do set "JAVA_HOME=%%B"
if not defined ANDROID_HOME if exist "local.properties" for /f "tokens=1,* delims==" %%A in ('findstr /b /c:"sdk.dir=" "local.properties"') do set "ANDROID_HOME=%%B"
if not defined JAVA_HOME (
  where java.exe >nul 2>&1 || goto :missing
) else if not exist "%JAVA_HOME%\bin\java.exe" goto :missing
if not exist "%ANDROID_HOME%\platforms\android-35\android.jar" goto :missing
if not exist "%ANDROID_HOME%\build-tools\35.0.0\aapt2.exe" goto :missing
if not exist "%ANDROID_HOME%\platform-tools\adb.exe" goto :missing
set "JAVA_TOOL_OPTIONS=%JAVA_TOOL_OPTIONS% -Djava.net.useSystemProxies=true"
if /I "%~1"=="--check-only" (
  call gradlew.bat --version
) else (
  call gradlew.bat --console=plain --max-workers=4 :app:assembleDebug %*
)
set "result=%ERRORLEVEL%"
popd
exit /b %result%
:missing
echo Set JAVA_HOME to JDK 17 and ANDROID_HOME to SDK 35. See README.md.
popd
exit /b 1
