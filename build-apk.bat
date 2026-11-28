@echo off
rem Builds apk\YTLite.apk, to install by hand on the glasses.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-apk.ps1" %*
