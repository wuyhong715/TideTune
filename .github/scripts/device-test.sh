#!/usr/bin/env bash
set -euo pipefail
mkdir -p device-checks
collect_diagnostics() {
  adb pull /sdcard/Pictures/TideTuneTests device-checks/screenshots >/dev/null || true
  adb logcat -d -b crash >device-checks/crash.log || true
  adb logcat -d -s AndroidRuntime TestRunner WM-WorkerWrapper FFmpegKit ffmpeg-kit >device-checks/instrumentation.log || true
}
trap collect_diagnostics EXIT
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell cmd uimode night no
./gradlew --no-parallel --max-workers=1 :app:connectedDebugAndroidTest
