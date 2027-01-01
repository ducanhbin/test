#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
if [ "$#" -lt 1 ]; then echo 'usage: sh tests/check-echo.sh /absolute/path/to/echo.jar' >&2; exit 2; fi
echo_jar="$1"
if [ ! -f "$echo_jar" ]; then echo 'Echo JAR not found' >&2; exit 2; fi
mkdir -p build
java -jar lib/ecj-3.38.0.jar -17 -cp "$echo_jar:lib/asm-9.7.1.jar:lib/asm-tree-9.7.1.jar:lib/asm-analysis-9.7.1.jar" -d build tests/EchoCompatibilitySmoke.java
java -Xverify:all -cp "build:$echo_jar:lib/asm-9.7.1.jar:lib/asm-tree-9.7.1.jar:lib/asm-analysis-9.7.1.jar" EchoCompatibilitySmoke dist/sinhvienbachkhoa-1.1.24-general-combat-WINDOWS.jar
