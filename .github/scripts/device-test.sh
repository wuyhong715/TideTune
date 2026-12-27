#!/usr/bin/env bash
set -euo pipefail
sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
[[ "$sdk" == "$1" ]] || { echo "Expected API $1, found API $sdk" >&2; exit 1; }
dest="device-checks/api-$sdk"
mkdir -p "$dest"
collect_diagnostics() {
  adb pull /sdcard/Pictures/TideTuneTests "$dest/screenshots" >/dev/null || true
  adb logcat -d -b crash >"$dest/crash.log" || true
  adb logcat -d -s AndroidRuntime TestRunner WM-WorkerWrapper TideTest FFmpegKit ffmpeg-kit >"$dest/instrumentation.log" || true
  if [[ -d app/build/outputs/androidTest-results ]]; then
    cp -a app/build/outputs/androidTest-results "$dest/"
  fi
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
