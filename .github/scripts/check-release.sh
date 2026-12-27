#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "$(adb get-serialno)" == emulator-* ]]
[[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == "$1" ]]
(cd dist && sha256sum -c SHA256SUMS.txt)
app=io.github.wuyhong715.tidetune
mkdir -p launch
capture() {
  adb exec-out screencap -p > launch/home.png || true
  adb logcat -d -b crash > launch/crash.log || true
}
trap capture EXIT
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell cmd uimode night no
adb shell am start -W -a android.settings.SETTINGS
adb shell am force-stop com.android.launcher3
adb install dist/TideTune-*.apk
adb shell am start -W -n "$app/.MainActivity" | tee launch/start.log
grep -q 'Status: ok' launch/start.log
# Wait for Compose to render the actual app, past the Android splash screen.
for attempt in {1..12}; do
  adb shell uiautomator dump /data/local/tmp/tidetune-ui.xml || true
  adb exec-out cat /data/local/tmp/tidetune-ui.xml > launch/ui.xml || true
  if grep -Fq "package=\"$app\"" launch/ui.xml &&
     grep -Fq "月光奏鸣曲" launch/ui.xml &&
     grep -Fq "转码" launch/ui.xml; then
    adb shell pidof "$app"
    echo "Signed release home screen ready on Android API $1"
    exit 0
  fi
  sleep 1
done
echo 'The signed APK did not show its expected home screen' >&2
exit 1
