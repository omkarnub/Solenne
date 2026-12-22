@echo off
title Solenne Face Maker — Local Server
cd /d "%~dp0"
echo Starting Solenne Face Maker on http://localhost:8765 ...
start "" "http://localhost:8765/index.html"
where python >nul 2>nul
if %errorlevel%==0 (
  python -m http.server 8765
  goto :eof
)
where py >nul 2>nul
if %errorlevel%==0 (
  py -3 -m http.server 8765
  goto :eof
)
where npx >nul 2>nul
if %errorlevel%==0 (
  npx --yes serve -l 8765 .
  goto :eof
)
echo Please install Python 3 or Node.js to run the local server.
pause
