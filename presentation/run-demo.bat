@echo off
rem RentEase presentation mode: the API (Java) on :8000 and the website (React) on :5173,
rem using a separate demo database with the demo accounts. It never reads a .env file,
rem so it cannot reach the live Supabase database or send real emails.
rem
rem Demo accounts (password RentEase@2026): admin, owner, manager, tenant
rem To stop: close the two windows this opens.

setlocal
cd /d "%~dp0.."
set "ROOT=%CD%"

where java >nul 2>nul || (
  echo Java is not installed. Install Java 21 with: winget install EclipseAdoptium.Temurin.21.JDK
  goto :error
)
where node >nul 2>nul || (
  echo Node.js is not installed. Get version 22.13 or newer from https://nodejs.org/
  goto :error
)

rem Something already on the ports means an earlier copy is still running.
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

rem The API looks for .env files in RENTEASE_HOME and its parent folder. Pointing it at a folder
rem in here, where there are none, keeps the live settings out. The demo database and uploads
rem live in presentation\demo-data (delete that folder to start the demo fresh).
set "RENTEASE_HOME=%ROOT%\presentation\demo-data\home"
set "EMBEDDED_DB_DIR=%ROOT%\presentation\demo-data\postgres"
set "MEDIA_DIR=%ROOT%\presentation\demo-data\media"
set "SEED_DEMO_DATA=true"
set "DATABASE_URL="
set "SUPABASE_URL="
set "SUPABASE_SERVICE_KEY="
set "SUPABASE_SECRET_KEY="

echo Starting the RentEase API with demo data. The first start takes a minute or two.
rem /d sets each window's folder, so the commands need no nested quotes.
start "RentEase API (demo)" /d "%ROOT%\backend-java" cmd /k call .\mvnw.cmd -q spring-boot:run
start "RentEase website (demo)" /d "%ROOT%\frontend" cmd /k npm run dev

echo Waiting for the API to be ready...
:wait
rem A 2-second pause (ping works in any window). curl has a full path, so Git's curl,
rem if Git is on PATH, is never picked up instead.
"%SystemRoot%\System32\ping.exe" -n 3 127.0.0.1 >nul
"%SystemRoot%\System32\curl.exe" -s -o nul http://127.0.0.1:8000/api/ || goto :wait

echo Ready. Opening http://localhost:5173/
echo Demo accounts: admin, owner, manager, tenant (password RentEase@2026)
start "" http://localhost:5173/
exit /b 0

:error
pause
exit /b 1
