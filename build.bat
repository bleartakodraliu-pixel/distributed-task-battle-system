@echo off
REM Kompajllon te gjitha sherbimet ne folderin "out" (Windows)
cd /d "%~dp0"
if exist out rmdir /s /q out
mkdir out
javac -encoding UTF-8 -d out src\common\*.java src\coordinator\*.java src\score\*.java src\solver\*.java src\task\*.java
echo Build finished. Classes are in the "out" folder.
