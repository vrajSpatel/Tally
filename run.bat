@echo off
cd /d "%~dp0"

docker info >nul 2>&1
if errorlevel 1 (
    echo Docker is not running. Install or start Docker Desktop, then try again.
    pause
    exit /b 1
)

if not exist .env copy .env.example .env >nul
for /f "tokens=2 delims==" %%p in ('findstr /b APP_PORT .env') do set PORT=%%p
echo Once it has started, open http://localhost:%PORT%/swagger-ui.html
docker compose up --build
pause
