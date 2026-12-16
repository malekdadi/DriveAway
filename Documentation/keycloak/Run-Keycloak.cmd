@echo off
setlocal
set "SCRIPT_DIR=%~dp0"
for %%I in ("%SCRIPT_DIR%..\..\..") do set "ROOT_DIR=%%~fI"
if not defined KEYCLOAK_HOME set "KEYCLOAK_HOME=%ROOT_DIR%\keycloak-26.8.2"

if not defined JAVA_HOME (
  if exist "%USERPROFILE%\.jdks\jbr-21.0.10\bin\java.exe" set "JAVA_HOME=%USERPROFILE%\.jdks\jbr-21.0.10"
)
if not defined JAVA_HOME (
  if exist "%USERPROFILE%\.jdks\jbr-21.0.8\bin\java.exe" set "JAVA_HOME=%USERPROFILE%\.jdks\jbr-21.0.8"
)
if not defined JAVA_HOME (
  if exist "C:\Program Files\JetBrains\IntelliJ IDEA 2025.2.1\jbr\bin\java.exe" set "JAVA_HOME=C:\Program Files\JetBrains\IntelliJ IDEA 2025.2.1\jbr"
)
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"

set "KC_BIN=%KEYCLOAK_HOME%\bin\kc.bat"
set "REALM_FILE=%SCRIPT_DIR%driveaway-realm.json"
set "REALM_IMPORT_DIR=%KEYCLOAK_HOME%\data\import"

if not exist "%KC_BIN%" (
  echo Keycloak introuvable : "%KC_BIN%"
  echo Definir KEYCLOAK_HOME si installe ailleurs.
  exit /b 1
)
if not defined JAVA_HOME (
  where java >nul 2>nul
  if errorlevel 1 (
    echo ERROR: JAVA_HOME is not set and java was not found on PATH.
    exit /b 1
  )
)

if not exist "%REALM_IMPORT_DIR%" mkdir "%REALM_IMPORT_DIR%"
copy /Y "%REALM_FILE%" "%REALM_IMPORT_DIR%\driveaway-realm.json" >nul

set KC_BOOTSTRAP_ADMIN_USERNAME=admin
set KC_BOOTSTRAP_ADMIN_PASSWORD=admin

echo Starting Keycloak 26.8.2 on http://0.0.0.0:8089 (realm: driveaway)...
if "%1"=="--check" (
  call "%KC_BIN%" --version
  exit /b %errorlevel%
)
call "%KC_BIN%" start-dev --http-port=8089 --http-host=0.0.0.0 --hostname-strict=false --import-realm
