#!/bin/bash
# Compiles and runs a pure-Kotlin main() against the core folder with the compiler that ships inside Gradle. No Android SDK needed.
# ci/kt.sh <file.kt> <MainClass>
L=$(dirname "$(readlink -f "$(command -v gradle)")")/../lib; CP=$(ls $L/kotlin-{compiler-embeddable,stdlib,script-runtime,reflect,daemon-embeddable}-*.jar $L/kotlinx-coroutines-core-jvm-*.jar $L/annotations-*.jar $L/trove4j-*.jar 2>/dev/null | tr '\n' ':')
O=${OUT:-/tmp/ktout}; mkdir -p $O; cd "$(dirname "$0")/.."
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn -cp "$(ls $L/kotlin-stdlib-2*.jar)" -d $O app/src/main/java/com/ab0x/bearing/core "$1" 2>&1 | grep -v "Picked up"
java -cp "$O:$(ls $L/kotlin-stdlib-2*.jar)" "$2" 2>&1 | grep -v "Picked up"
