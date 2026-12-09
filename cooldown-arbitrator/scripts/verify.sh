#!/usr/bin/env bash
set -euo pipefail

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD_DIR="$MODULE_DIR/build/verify"
MAIN_OUT="$BUILD_DIR/main-classes"
TEST_OUT="$BUILD_DIR/test-classes"
MAIN_SOURCES="$BUILD_DIR/main-sources.txt"
TEST_SOURCES="$BUILD_DIR/test-sources.txt"

mkdir -p "$MAIN_OUT" "$TEST_OUT"
find "$MODULE_DIR/src/main/java" -name '*.java' -print > "$MAIN_SOURCES"
find "$MODULE_DIR/src/test/java" -name '*.java' -print > "$TEST_SOURCES"

echo "[1/4] Compiling main sources (Java 8 target)..."
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$MAIN_OUT" @"$MAIN_SOURCES"

echo "[2/4] Compiling verification sources..."
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$MAIN_OUT" -d "$TEST_OUT" @"$TEST_SOURCES"

CP="$MAIN_OUT:$TEST_OUT"

echo "[3/4] Running functional and edge-case tests..."
java -cp "$CP" com.feedback.cooldown.CooldownArbitratorTest

echo "[4/4] Running 100-player concurrency stress and overhead benchmark..."
java -cp "$CP" com.feedback.cooldown.CooldownConcurrencyStressTest
java -cp "$CP" com.feedback.cooldown.CooldownConcurrencyBenchmark

echo "Cooldown arbitrator verification completed successfully."
