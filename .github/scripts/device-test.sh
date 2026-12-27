#!/usr/bin/env bash
set -euo pipefail
mkdir -p device-checks
collect_diagnostics() {
  adb pull /sdcard/Pictures/TideTuneTests device-checks/screenshots >/dev/null || true
  adb logcat -d -b crash >device-checks/crash.log || true
  adb logcat -d -s AndroidRuntime TestRunner WM-WorkerWrapper TideTest FFmpegKit ffmpeg-kit >device-checks/instrumentation.log || true
}
trap collect_diagnostics EXIT
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell cmd uimode night no
# A cold emulator can leave its desktop startup dialog over every test activity.
# Move to Settings and stop just that desktop on the disposable Actions emulator.
if [[ "${GITHUB_ACTIONS:-}" == true && "$(adb get-serialno)" == emulator-* ]]; then
  adb shell am start -W -a android.settings.SETTINGS
  adb shell am force-stop com.android.launcher3
  adb shell dumpsys window | grep -m 2 'mCurrentFocus' || true
fi
./gradlew --no-parallel --max-workers=1 :app:connectedDebugAndroidTest
