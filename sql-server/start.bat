@echo off
chcp 65001 >nul
cd /d "%~dp0"

where node >nul 2>nul
if errorlevel 1 (
  echo Chua cai Node.js. Cai ban 18 tro len tai https://nodejs.org roi chay lai.
  pause
  exit /b 1
)

if not exist node_modules (
  echo Dang cai thu vien...
  call npm install
  if errorlevel 1 (
    echo npm install that bai.
    pause
    exit /b 1
  )
)

if not exist .env (
  copy .env.example .env >nul
  echo Da tao file .env tu .env.example. Hay dien thong tin roi chay lai start.bat.
  pause
  exit /b 1
)

node src\index.js
pause
