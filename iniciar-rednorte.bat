@echo off
set "ROOT=%~dp0"
set "BACKEND=%ROOT%G-main\Proyecto\Stack\BackEnd"
set "FRONTEND=%ROOT%G-main\Proyecto\Stack\Frontend"

if not exist "%BACKEND%\mvnw.cmd" (
  echo No se encontro el backend:
  echo %BACKEND%
  pause
  exit /b 1
)

if not exist "%FRONTEND%\package.json" (
  echo No se encontro el frontend:
  echo %FRONTEND%
  pause
  exit /b 1
)

start "RedNorte - Backend" powershell -NoExit -ExecutionPolicy Bypass -Command "Set-Location -LiteralPath '%BACKEND%'; & '.\mvnw.cmd' spring-boot:run"
start "RedNorte - Frontend" powershell -NoExit -ExecutionPolicy Bypass -Command "npm --prefix '%FRONTEND%' start"

echo RedNorte se esta iniciando.
echo Frontend: http://localhost:4200/
echo Backend:  http://localhost:8080/
echo.
echo Puedes cerrar esta ventana; los servicios continuaran en sus propias ventanas.
pause
