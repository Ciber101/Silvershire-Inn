@echo off
title Silvershire Inn - vault check
cd /d "%~dp0"
REM Checks the master password / recovery key step by step without changing anything.
node tools\check-vault.js
pause
