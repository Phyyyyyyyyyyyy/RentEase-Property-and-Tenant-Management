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
netstat -ano | findstr /r /c:":8000 .*LISTENING" >nul && (
  echo Port 8000 is already in use: the RentEase API is probably already running.
  echo Open http://localhost:8000/login or close the "RentEase API (Java)" window first.
  goto :error
)
netstat -ano | findstr /r /c:":5173 .*LISTENING" >nul && (
  echo Port 5173 is already in use: the website is probably already running.
  echo Open http://localhost:8000/login or close the "RentEase web (React)" window first.
  goto :error
)
if not exist "frontend\node_modules" (
  echo First-time setup: installing frontend packages...
  pushd frontend & call npm install & popd
)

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
exit /b 0

:error
pause
exit /b 1
