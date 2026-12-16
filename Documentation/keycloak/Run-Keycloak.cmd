@echo off
setlocal
set KC_BIN=c:\Users\achre\Downloads\projet web distrubué\keycloak-26.8.2\bin\kc.bat
set REALM_FILE=c:\Users\achre\Downloads\projet web distrubué\DriveAway\Documentation\keycloak\driveaway-realm.json
set REALM_IMPORT_DIR=c:\Users\achre\Downloads\projet web distrubué\keycloak-26.8.2\data\import

if not exist "%REALM_IMPORT_DIR%" mkdir "%REALM_IMPORT_DIR%"
copy /Y "%REALM_FILE%" "%REALM_IMPORT_DIR%\driveaway-realm.json" >nul

set KC_BOOTSTRAP_ADMIN_USERNAME=admin
set KC_BOOTSTRAP_ADMIN_PASSWORD=admin

echo Starting Keycloak 26.8.2 on http://localhost:8089 (realm: driveaway)...
call "%KC_BIN%" start-dev --http-port=8089 --import-realm
