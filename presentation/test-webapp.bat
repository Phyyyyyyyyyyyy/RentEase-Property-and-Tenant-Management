@echo off
rem RentEase TEST mode: starts the API (Java, port 8000) and the website (React, port 5173)
rem with demo accounts, for trying out features, security and usability.
rem
rem It uses its own test database in presentation\test-data. It never reads a .env file,
rem so it cannot reach the live Supabase database, and test data never mixes with the
rem presentation demo (presentation\demo-data).
rem
rem Test accounts (all use the password RentEase@2026):
rem   admin    - Admin            (users, roles, referral codes)
rem   owner    - Property Owner   (owns the 3 demo properties)
rem   manager  - Property Manager (manages the properties the owner assigns)
rem   tenant   - Tenant           (browses, applies, pays)
rem   owner2   - a SECOND owner   (should NOT see owner's properties)
rem   tenant2  - a SECOND tenant  (should NOT see tenant's applications or payments)
rem
rem Skip the menu with: test-webapp.bat start | fresh | tests
rem (test-webapp.bat accounts only re-creates owner2 and tenant2 while the app is running)
rem To stop: close the two windows this opens.

setlocal
cd /d "%~dp0.."
set "ROOT=%CD%"
set "DATA=%ROOT%\presentation\test-data"
set "PASS=RentEase@2026"
set "API=http://127.0.0.1:8000"
set "CURL=%SystemRoot%\System32\curl.exe"

echo.
if /i "%~1"=="start" goto :checks
if /i "%~1"=="fresh" goto :fresh
if /i "%~1"=="tests" goto :tests
if /i "%~1"=="accounts" goto :accounts_only

echo  RentEase test mode
echo  ------------------
echo   [S] Start the web app for testing (keep the existing test data)
echo   [F] Fresh start: delete the test data first, then start
echo   [T] Run the automated backend tests (takes a few minutes)
echo   [Q] Quit
echo.
choice /c SFTQ /n /m "Choose S, F, T or Q: "
if errorlevel 4 exit /b 0
if errorlevel 3 goto :tests
if errorlevel 2 goto :fresh
goto :checks

:fresh
if exist "%DATA%" (
  echo Deleting old test data...
  rmdir /s /q "%DATA%"
)

:checks
where java >nul 2>nul || (
  echo Java is not installed. Install Java 21 with: winget install EclipseAdoptium.Temurin.21.JDK
  goto :error
)
where node >nul 2>nul || (
  echo Node.js is not installed. Get version 22.13 or newer from https://nodejs.org/
  goto :error
)
netstat -ano | findstr /r /c:":8000 .*LISTENING" >nul && (
  echo Port 8000 is already in use: another copy of the RentEase API is running. Close it first.
  goto :error
)
netstat -ano | findstr /r /c:":5173 .*LISTENING" >nul && (
  echo Port 5173 is already in use: another copy of the website is running. Close it first.
  goto :error
)
if not exist "frontend\node_modules" (
  echo First-time setup: installing website packages...
  pushd frontend & call npm install & popd
)

rem Settings for the API window. RENTEASE_HOME points at a folder with no .env file, and the
rem live settings are blanked, so only the local test database is used.
set "RENTEASE_HOME=%DATA%\home"
set "EMBEDDED_DB_DIR=%DATA%\postgres"
set "MEDIA_DIR=%DATA%\media"
set "SEED_DEMO_DATA=true"
set "DATABASE_URL="
set "SUPABASE_URL="
set "SUPABASE_SERVICE_KEY="
set "SUPABASE_SECRET_KEY="
set "ADMIN_USERNAME="
set "ADMIN_EMAIL="
set "ADMIN_PASSWORD="
set "DEMO_PASSWORD="
set "DEBUG=false"
if not exist "%RENTEASE_HOME%" mkdir "%RENTEASE_HOME%"

echo Starting the RentEase API with test data. The first start takes a minute or two.
start "RentEase API (test)" /d "%ROOT%\backend-java" cmd /k call .\mvnw.cmd -q spring-boot:run
start "RentEase website (test)" /d "%ROOT%\frontend" cmd /k npm run dev

echo Waiting for the API to be ready...
:wait
"%SystemRoot%\System32\ping.exe" -n 3 127.0.0.1 >nul
"%CURL%" -s -o nul %API%/api/ || goto :wait

call :extra_accounts

echo.
echo  ===============================================================
echo   RentEase is running:  http://localhost:5173/
echo  ===============================================================
echo   Username   Role               Use it to test
echo   --------   ----------------   ---------------------------------
echo   admin      Admin              users, roles, referral codes
echo   owner      Property Owner     properties, units, photos, reports
echo   manager    Property Manager   assigned properties, applications
echo   tenant     Tenant             browse, apply, lease, wallet, pay
echo   owner2     Property Owner     must NOT see owner's properties
echo   tenant2    Tenant             must NOT see tenant's records
echo.
echo   Password for every account:  %PASS%
echo  ===============================================================
echo   Tip: use a private/incognito window for a second account,
echo   so you can stay signed in as two users at once.
echo   To stop: close the two windows "RentEase API (test)" and
echo   "RentEase website (test)".
echo.
start "" http://localhost:5173/
pause
exit /b 0

:accounts_only
call :extra_accounts
exit /b 0

rem ---------------------------------------------------------------------------
rem Signs in as admin and creates owner2 and tenant2 (skipped if they exist).
:extra_accounts
set "JAR=%TEMP%\rentease-test-cookies.txt"
if exist "%JAR%" del "%JAR%"
"%CURL%" -s -o nul -c "%JAR%" %API%/api/auth/session/
call :read_csrf
"%CURL%" -s -o nul -b "%JAR%" -c "%JAR%" -H "X-CSRFToken: %CSRF%" -d "username=admin&password=%PASS%" %API%/api/auth/login/
call :read_csrf
call :make_user owner2 Pedro Ramos owner 09170000005
call :make_user tenant2 Liza Gomez tenant 09170000006
del "%JAR%" >nul 2>nul
exit /b 0

:read_csrf
set "CSRF="
for /f "tokens=7" %%t in ('findstr csrftoken "%JAR%"') do set "CSRF=%%t"
exit /b 0

:make_user
"%CURL%" -s -o nul -w "%%{http_code}" -b "%JAR%" -c "%JAR%" -H "X-CSRFToken: %CSRF%" ^
  -d "username=%1&email=%1@example.com&first_name=%2&last_name=%3&role=%4&phone=%5&password1=%PASS%&password2=%PASS%&is_active=true" ^
  %API%/api/admin/users/ > "%TEMP%\rentease-status.txt"
set /p STATUS=<"%TEMP%\rentease-status.txt"
if "%STATUS%"=="201" (echo   created test account %1) else (echo   test account %1 already exists)
exit /b 0

rem ---------------------------------------------------------------------------
:tests
echo Running the automated backend tests on a throwaway database (never the live one)...
set "DATABASE_URL="
set "SUPABASE_URL="
set "SUPABASE_SERVICE_KEY="
set "SUPABASE_SECRET_KEY="
set "DEBUG=false"
pushd "%ROOT%\backend-java"
call .\mvnw.cmd test
popd
echo.
echo Done. The summary above shows "Tests run", "Failures" and "Errors".
pause
exit /b 0

:error
pause
exit /b 1
