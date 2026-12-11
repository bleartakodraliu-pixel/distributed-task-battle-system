#!/bin/bash
# Kompajllon te gjitha sherbimet ne folderin "out" (Mac / Linux)
cd "$(dirname "$0")"
rm -rf out
mkdir -p out
javac -encoding UTF-8 -d out src/common/*.java src/coordinator/*.java src/score/*.java src/solver/*.java src/task/*.java
echo "Build finished. Classes are in the 'out' folder."
