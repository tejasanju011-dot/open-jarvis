# Jarvis Android Build & Diagnostics Loop

Jarvis uses the same Gradle/ADB checks locally and in GitHub Actions so build failures are reproducible.

## Run from the repository root

```bash
# Compile checks, lint, unit tests, and debug APK
bash scripts/jarvis-android-check.sh build

# Run Android instrumentation tests on a connected emulator/device
bash scripts/jarvis-android-check.sh device

# Run both stages
bash scripts/jarvis-android-check.sh all
```

The script writes timestamped command logs and a summary under
`app/build/reports/jarvis-diagnostics/`. Device mode also captures logcat and
installed-package details. On a physical phone, enable Developer options and USB
debugging, authorize the host, and confirm `adb devices` lists the device as
`device`. On a hosted runner, the workflow boots its Android emulator first.

## Automated GitHub loop

Pushes to `jarvis/complete-launcher-build` run the Android Test Lab workflow.
Pull requests targeting `jarvis-self-evolution` run the PR validation workflow.
The Test Lab installs Java 17 and Android SDK 34, runs lint/unit/build checks,
boots an Android 14 emulator, installs the APK, checks the accessibility-service
registration, runs instrumentation tests, and uploads APKs plus diagnostic logs
as a 30-day artifact.

See **Actions → Build OpenJarvis APK** for live progress and downloadable
artifacts. A failed step is retained in the run logs; use the timestamped
diagnostic summary to identify the Gradle/ADB command and error output.

## Safe repair boundary

The pipeline automatically detects and records errors; it does not silently
rewrite source code, grant new Android permissions, or install a release on a
personal phone. Jarvis can use the diagnostic report to prepare a source-code
repair proposal. Review and approve a proposed change before it is committed,
then the next push automatically runs the checks again. This keeps the
self-improvement loop auditable and prevents an unreviewed code change from
altering device behavior.
