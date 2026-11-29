@echo off
REM Build Minecraft 1.8.9 Ornithe (Fabric / OneClient) (requires JDK 21 — set JAVA_HOME or use gradle.properties)
cd /d "%~dp0ornithe-1.8"
call gradlew.bat build %*
cd /d "%~dp0"
