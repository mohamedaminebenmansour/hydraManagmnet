@echo off
rem HYDRA on this PC: stops HYDRA and keeps what you did. The work is in files\hydra.ps1.
title HYDRA
if not exist "%~dp0files\hydra.ps1" (
  echo.
  echo   The files of HYDRA are not here.
  echo   Right-click the zip, choose "Extract All", then open the new folder and try again.
  echo.
  if not defined HYDRA_NO_WAIT pause
  exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0files\hydra.ps1" stop
set RESULT=%ERRORLEVEL%
echo.
if not defined HYDRA_NO_WAIT pause
exit /b %RESULT%
