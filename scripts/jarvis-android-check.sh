#!/usr/bin/env bash
# Jarvis Android build/diagnostic runner.
# Run from any directory: bash scripts/jarvis-android-check.sh [build|device|all]
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

MODE="${1:-all}"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
OUT_DIR="${JARVIS_DIAGNOSTICS_DIR:-$ROOT_DIR/app/build/reports/jarvis-diagnostics}"
mkdir -p "$OUT_DIR"
SUMMARY="$OUT_DIR/summary-$STAMP.txt"
FAILURES=0

{
  echo "Jarvis Android diagnostics"
  echo "UTC: $STAMP"
  echo "Mode: $MODE"
  echo "Branch: ${GITHUB_REF_NAME:-local}"
  echo "Commit: ${GITHUB_SHA:-unknown}"
  echo "Java:"
  java -version 2>&1 || true
  echo "ANDROID_HOME=${ANDROID_HOME:-unset}"
  echo "ANDROID_SDK_ROOT=${ANDROID_SDK_ROOT:-unset}"
  echo "ADB:"
  command -v adb || true
  adb devices -l 2>&1 || true
  echo "Gradle:"
  ./gradlew --version 2>&1 || true
} > "$SUMMARY"

run_step() {
  local name="$1"
  shift
  local log="$OUT_DIR/$name-$STAMP.log"
  echo
  echo "===== $name ====="
  echo "Command: $*"
  "$@" 2>&1 | tee "$log"
  local result=${PIPESTATUS[0]}
  if [ "$result" -eq 0 ]; then
    echo "PASS: $name" | tee -a "$SUMMARY"
  else
    FAILURES=$((FAILURES + 1))
    {
      echo "FAIL: $name (exit $result)"
      echo "Relevant diagnostics:"
      grep -nE '(^e: | error:|FAILURE:|What went wrong:|Execution failed|Could not resolve|SDK location not found|No matching variant)' "$log" | tail -n 80 || true
      echo "Full log: $log"
    } | tee -a "$SUMMARY"
  fi
  return 0
}

run_build_checks() {
  run_step "gradle-lintDebug" ./gradlew --no-daemon --console=plain lintDebug
  run_step "gradle-testDebugUnitTest" ./gradlew --no-daemon --console=plain testDebugUnitTest
  run_step "gradle-assembleDebug" ./gradlew --no-daemon --console=plain assembleDebug
  if [ -s "$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk" ]; then
    echo "APK_PRESENT: app/build/outputs/apk/debug/app-debug.apk" | tee -a "$SUMMARY"
  else
    echo "APK_MISSING: debug APK was not produced" | tee -a "$SUMMARY"
    FAILURES=$((FAILURES + 1))
  fi
}

run_device_checks() {
  if ! command -v adb >/dev/null 2>&1; then
    echo "SKIP/FAIL: adb is unavailable; install Android platform-tools." | tee -a "$SUMMARY"
    FAILURES=$((FAILURES + 1))
    return
  fi
  if ! adb devices 2>/dev/null | awk 'NR>1 && $2=="device" {found=1} END {exit !found}'; then
    echo "SKIP/FAIL: no authorized Android device or running emulator is connected." | tee -a "$SUMMARY"
    echo "Start an emulator or connect the phone with USB debugging enabled, then rerun device mode." | tee -a "$SUMMARY"
    FAILURES=$((FAILURES + 1))
    return
  fi
  run_step "gradle-connectedDebugAndroidTest" ./gradlew --no-daemon --console=plain connectedDebugAndroidTest
  adb logcat -d -v threadtime > "$OUT_DIR/logcat-$STAMP.txt" 2>&1 || true
  adb shell dumpsys package com.openjarvis > "$OUT_DIR/package-$STAMP.txt" 2>&1 || true
  echo "DEVICE_LOGS: $OUT_DIR" | tee -a "$SUMMARY"
}

case "$MODE" in
  build) run_build_checks ;;
  device) run_device_checks ;;
  all)
    run_build_checks
    run_device_checks
    ;;
  *)
    echo "Usage: bash scripts/jarvis-android-check.sh [build|device|all]" >&2
    exit 2
    ;;
esac

echo
echo "Diagnostics summary: $SUMMARY"
echo "Failed checks: $FAILURES"
[ "$FAILURES" -eq 0 ]
