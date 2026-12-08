@echo off
rem Start RentEase for development: the API (Java, Spring Boot) on :8000 and the React dev server on :5173.
cd /d "%~dp0"
where java >nul 2>nul || (
  echo Java is not installed. Install Java 21 with: winget install EclipseAdoptium.Temurin.21.JDK
  goto :error
)
where node >nul 2>nul || (
  echo Node.js is not installed ^(needed for the React dev server^). Get version 22.13 or newer from https://nodejs.org/
  goto :error
)
rem Ports 8000 and 5173 must be free. Another program on them (an older copy of RentEase,
rem or the old Django project, which also uses 8000) would show its own pages instead.
call :freeport 8000 || goto :error
call :freeport 5173 || goto :error
if not exist "frontend\node_modules" (
  echo First-time setup: installing frontend packages...
  pushd frontend & call npm install & popd
)

rem Port 8000 serves the BUILT website (frontend\dist), so build it now. Otherwise
rem http://localhost:8000 would show an old copy, or nothing on a fresh clone.
echo Building the website...
pushd frontend
call npm run build || (
  popd
  echo The website failed to build. See the errors above.
  goto :error
)
popd

rem Always use the LOCAL database in backend-java\data, with the demo accounts, never the live
rem one. RENTEASE_HOME points at a folder with no .env file, so the live settings in
rem backend-java\.env are not read. Demo accounts: admin, owner, manager, tenant
rem (password RentEase@2026).
set "RENTEASE_HOME=%CD%\backend-java\data\home"
set "EMBEDDED_DB_DIR=%CD%\backend-java\data\postgres"
set "MEDIA_DIR=%CD%\backend-java\media"
set "FRONTEND_DIST=%CD%\frontend\dist"
set "SEED_DEMO_DATA=true"
set "DATABASE_URL="
set "SUPABASE_URL="
set "SUPABASE_SERVICE_KEY="
set "SUPABASE_SECRET_KEY="
set "ADMIN_USERNAME="
set "ADMIN_EMAIL="
set "ADMIN_PASSWORD="
set "DEMO_PASSWORD="
if not exist "%RENTEASE_HOME%" mkdir "%RENTEASE_HOME%"

echo Starting the API. The first start downloads Maven and the libraries it needs, which takes a few minutes.
start "RentEase API (Java)" cmd /k "cd backend-java && call .\mvnw.cmd -q spring-boot:run"
start "RentEase web (React)" cmd /k "cd frontend && npm run dev"
echo Waiting for the API to be ready...
:wait
"%SystemRoot%\System32\ping.exe" -n 3 127.0.0.1 >nul
"%SystemRoot%\System32\curl.exe" -s -o nul http://127.0.0.1:8000/api/ || goto :wait
echo Opening RentEase at http://localhost:8000/login ...
start "" http://localhost:8000/login
echo.
echo Demo accounts: admin, owner, manager, tenant   Password: RentEase@2026
echo While editing code, use http://localhost:5173/ instead: it updates as you save.
echo http://localhost:8000 shows the copy built when run.bat started.
exit /b 0

:error
pause
exit /b 1

rem ---------------------------------------------------------------------------
rem If a program is listening on port %1, say which one and offer to stop it.
rem Exits with 1 if the port is still busy.
:freeport
set "PID="
for /f "tokens=5" %%p in ('netstat -ano ^| findstr /r /c:":%1 .*LISTENING"') do set "PID=%%p"
if not defined PID exit /b 0
set "PNAME=a program"
for /f "tokens=1 delims=," %%n in ('tasklist /fi "PID eq %PID%" /fo csv /nh') do set "PNAME=%%~n"
echo.
echo Port %1 is being used by %PNAME% (process %PID%).
echo It may be an older RentEase window, or the old Django project (manage.py runserver).
echo RentEase needs this port. Stopping it closes that program.
choice /c YN /m "Stop it now"
if errorlevel 2 (
  echo Close that program yourself, then run run.bat again.
  exit /b 1
)
taskkill /pid %PID% /t /f >nul 2>nul
"%SystemRoot%\System32\ping.exe" -n 3 127.0.0.1 >nul
rem Check again: Django's auto-reloader, for example, has a second process.
netstat -ano | findstr /r /c:":%1 .*LISTENING" >nul && goto :freeport
echo Port %1 is free now.
exit /b 0
